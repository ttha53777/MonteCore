package io.github.ttha53777.montecore.coordinator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.ttha53777.montecore.engine.GoldenJob;
import io.github.ttha53777.montecore.engine.portfolio.LinearPosition;
import io.github.ttha53777.montecore.engine.portfolio.Portfolio;
import io.github.ttha53777.montecore.engine.simulation.BlockSimulator;
import io.github.ttha53777.montecore.engine.simulation.GbmModel;
import io.github.ttha53777.montecore.engine.simulation.LocalRunner;
import io.github.ttha53777.montecore.engine.simulation.SimulationJob;
import io.github.ttha53777.montecore.engine.simulation.SimulationResult;
import io.github.ttha53777.montecore.protocol.BlockResultCodec;
import io.github.ttha53777.montecore.protocol.SourceDigest;
import io.github.ttha53777.montecore.protocol.message.BlockResultMessage;
import io.github.ttha53777.montecore.protocol.message.CoordinatorGrpc;
import io.github.ttha53777.montecore.protocol.message.CoordinatorGrpc.CoordinatorBlockingStub;
import io.github.ttha53777.montecore.protocol.message.GetBlockRequest;
import io.github.ttha53777.montecore.protocol.message.GetBlockResponse;
import io.github.ttha53777.montecore.protocol.message.GetJobRequest;
import io.github.ttha53777.montecore.protocol.message.GetJobResponse;
import io.github.ttha53777.montecore.protocol.message.PutResultRequest;
import io.github.ttha53777.montecore.worker.Worker;
import io.github.ttha53777.montecore.worker.WorkerMain;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import io.grpc.stub.StreamObserver;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Runs jobs over real network connections, with workers that behave and workers that do not. */
@Timeout(60)
class ClusterTest {

  private final List<Thread> workers = new ArrayList<>();
  private final List<Process> processes = new ArrayList<>();
  private final List<ManagedChannel> channels = new ArrayList<>();

  @AfterEach
  void stopWorkers() throws InterruptedException {
    for (Thread worker : workers) {
      worker.interrupt();
      worker.join();
    }
    processes.forEach(Process::destroyForcibly);
    channels.forEach(ManagedChannel::shutdownNow);
  }

  @ParameterizedTest
  @EnumSource
  void givesTheGoldenResultWithSeveralWorkers(GoldenJob golden) throws Exception {
    try (ClusterRunner runner = start(golden.job(), 0)) {
      startWorker(runner.port(), 1);
      startWorker(runner.port(), 3);

      assertGolden(golden, runner.await());
    }
  }

  @Test
  void workersServeOneJobAfterAnother() throws Exception {
    int port;
    try (ClusterRunner runner = start(GoldenJob.LINEAR.job(), 0)) {
      port = runner.port();
      startWorker(port, 2);
      assertGolden(GoldenJob.LINEAR, runner.await());
    }

    // The next coordinator uses the same address, as a program that runs several jobs would.
    assertGolden(
        GoldenJob.EUROPEAN_OPTIONS, ClusterRunner.run(GoldenJob.EUROPEAN_OPTIONS.job(), at(port)));
  }

  /** This worker behaves like one that hangs, or whose network fails, after it was given blocks. */
  @Test
  void repeatsBlocksOfAWorkerThatNeverAnswers() throws Exception {
    try (ClusterRunner runner = start(GoldenJob.LINEAR.job(), 0)) {
      CoordinatorBlockingStub silent = connect(runner);
      String jobId = getJobId(silent);
      assertEquals(0, getBlock(silent, jobId));
      assertEquals(1, getBlock(silent, jobId));

      startWorker(runner.port(), 2);

      assertGolden(GoldenJob.LINEAR, runner.await());
    }
  }

  /** Kills a real process while the job runs, before any other worker exists. */
  @Test
  void survivesAWorkerThatIsKilled() throws Exception {
    SimulationJob job = slowJob();
    try (ClusterRunner runner = start(job, 0)) {
      Process process = startWorkerProcess(runner.port());
      CoordinatorBlockingStub observer = connect(runner);
      String jobId = getJobId(observer);
      int calls = 1;
      while (getBlock(observer, jobId) < calls + 5) { // Until the process has taken some blocks.
        Thread.sleep(20);
        calls++;
      }
      process.destroyForcibly().waitFor();
      getBlock(observer, jobId); // Fails if the job is already over.

      startWorker(runner.port(), 4);

      assertEquals(LocalRunner.run(job, 4).risk(), runner.await().risk());
    }
  }

  @Test
  void acceptsTheSameResultTwice() throws Exception {
    SimulationJob job = GoldenJob.LINEAR.job();
    try (ClusterRunner runner = start(job, 0)) {
      CoordinatorBlockingStub stub = connect(runner);
      String jobId = getJobId(stub);
      putResult(stub, jobId, result(job, 0));
      putResult(stub, jobId, result(job, 0));

      startWorker(runner.port(), 2);

      assertGolden(GoldenJob.LINEAR, runner.await());
    }
  }

  @Test
  void failsWhenTwoResultsForABlockDiffer() throws Exception {
    SimulationJob job = GoldenJob.LINEAR.job();
    try (ClusterRunner runner = start(job, 0)) {
      CoordinatorBlockingStub stub = connect(runner);
      String jobId = getJobId(stub);
      BlockResultMessage correct = result(job, 0);
      double almost = Math.nextUp(correct.getLosses(0));
      putResult(stub, jobId, correct);
      putResult(stub, jobId, correct.toBuilder().setLosses(0, almost).build());

      assertFailure(runner, IllegalStateException.class, "different results for block 0");
    }
  }

  @Test
  void failsWhenAResultIsMalformed() throws Exception {
    try (ClusterRunner runner = start(GoldenJob.LINEAR.job(), 0)) {
      CoordinatorBlockingStub stub = connect(runner);
      putResult(stub, getJobId(stub), BlockResultMessage.getDefaultInstance());

      assertFailure(runner, IllegalArgumentException.class, "must have");
    }
  }

  @Test
  void failsWhenALossIsNotFinite() throws Exception {
    GbmModel model =
        new GbmModel(List.of("A"), new double[] {1e6}, new double[] {0.2}, new double[][] {{1}});
    Portfolio portfolio = new Portfolio(List.of(new LinearPosition("A", 100)));
    SimulationJob job = new SimulationJob(model, portfolio, 1, 0.9, 1, 1000, 100);
    try (ClusterRunner runner = start(job, 0)) {
      startWorker(runner.port(), 2);

      assertFailure(runner, ArithmeticException.class, "Loss is not finite");
    }
  }

  /** Workers of an earlier job may still send results when the next one has started. */
  @Test
  void ignoresOtherJobs() throws Exception {
    try (ClusterRunner runner = start(GoldenJob.LINEAR.job(), 0)) {
      CoordinatorBlockingStub stub = connect(runner);
      GetBlockRequest request = GetBlockRequest.newBuilder().setJobId("another").build();
      assertFalse(stub.getBlock(request).hasBlock());
      putResult(stub, "another", BlockResultMessage.getDefaultInstance());

      startWorker(runner.port(), 2);

      assertGolden(GoldenJob.LINEAR, runner.await());
    }
  }

  @Test
  void refusesWorkersBuiltFromOtherSourceCode() throws Exception {
    try (ClusterRunner runner = start(GoldenJob.LINEAR.job(), 0)) {
      GetJobRequest request = GetJobRequest.newBuilder().setSourceDigest("other").build();

      StatusRuntimeException refusal =
          assertThrows(StatusRuntimeException.class, () -> connect(runner).getJob(request));

      assertEquals(Status.Code.FAILED_PRECONDITION, refusal.getStatus().getCode());
    }
  }

  /** This server does not know the call, which stands for any refusal. */
  @Test
  void workerStopsWhenItIsRefused() throws Exception {
    Server server = NettyServerBuilder.forAddress(at(0)).build().start();
    try {
      Worker worker = new Worker("localhost", server.getPort(), 1);

      assertThrows(IllegalStateException.class, worker::run);
    } finally {
      server.shutdownNow();
    }
  }

  /** Otherwise the worker would go on with fewer threads for the rest of the job. */
  @Test
  void allThreadsRejoinWhenOneLosesItsConnection() throws Exception {
    CountDownLatch joined = new CountDownLatch(2);
    AtomicBoolean lost = new AtomicBoolean();
    CoordinatorService endless =
        new CoordinatorService(GoldenJob.LINEAR.job()) {
          @Override
          public void getJob(GetJobRequest request, StreamObserver<GetJobResponse> response) {
            joined.countDown();
            super.getJob(request, response);
          }

          @Override
          public void getBlock(GetBlockRequest request, StreamObserver<GetBlockResponse> response) {
            if (lost.compareAndSet(false, true)) {
              response.onError(Status.UNAVAILABLE.asRuntimeException());
              return;
            }
            response.onNext(GetBlockResponse.newBuilder().setBlock(0).build());
            response.onCompleted();
          }
        };
    Server server = NettyServerBuilder.forAddress(at(0)).addService(endless).build().start();
    try {
      startWorker(server.getPort(), 2);

      assertTrue(joined.await(20, TimeUnit.SECONDS));
    } finally {
      server.shutdownNow();
    }
  }

  @Test
  void rejectsJobsWhoseResultsCouldNotBeSent() {
    SimulationJob linear = GoldenJob.LINEAR.job();
    SimulationJob job = resized(linear, 1_000_000_000L, 1_000_000_000);

    assertThrows(IllegalArgumentException.class, () -> start(job, 0));
  }

  private static ClusterRunner start(SimulationJob job, int port) throws IOException {
    return ClusterRunner.start(job, at(port));
  }

  private static InetSocketAddress at(int port) {
    return new InetSocketAddress(InetAddress.getLoopbackAddress(), port);
  }

  /** Enough blocks that the job cannot finish before a test has done something to it. */
  private static SimulationJob slowJob() {
    return resized(GoldenJob.WORST_OF_OPTION.job(), 2_000_000, 1000);
  }

  private static SimulationJob resized(SimulationJob job, long pathCount, int blockSize) {
    return new SimulationJob(
        job.model(),
        job.portfolio(),
        job.horizonYears(),
        job.confidence(),
        job.seed(),
        pathCount,
        blockSize);
  }

  private void startWorker(int port, int threads) {
    Thread worker =
        new Thread(() -> {
          try {
            new Worker("localhost", port, threads).run();
          } catch (InterruptedException e) {
            // The test is over.
          }
        });
    worker.start();
    workers.add(worker);
  }

  private Process startWorkerProcess(int port) throws IOException {
    Process process =
        new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp",
                System.getProperty("java.class.path"),
                WorkerMain.class.getName(),
                "localhost",
                Integer.toString(port),
                "2")
            .inheritIO()
            .start();
    processes.add(process);
    return process;
  }

  private CoordinatorBlockingStub connect(ClusterRunner runner) {
    ManagedChannel channel =
        NettyChannelBuilder.forAddress("localhost", runner.port()).usePlaintext().build();
    channels.add(channel);
    return CoordinatorGrpc.newBlockingStub(channel).withDeadlineAfter(30, TimeUnit.SECONDS);
  }

  private static String getJobId(CoordinatorBlockingStub stub) {
    return stub.getJob(GetJobRequest.newBuilder().setSourceDigest(SourceDigest.value()).build())
        .getJobId();
  }

  private static int getBlock(CoordinatorBlockingStub stub, String jobId) {
    var response = stub.getBlock(GetBlockRequest.newBuilder().setJobId(jobId).build());
    assertTrue(response.hasBlock());
    return response.getBlock();
  }

  private static BlockResultMessage result(SimulationJob job, int block) {
    return BlockResultCodec.encode(job, BlockSimulator.simulate(job, block));
  }

  private static void putResult(
      CoordinatorBlockingStub stub, String jobId, BlockResultMessage result) {
    var unused =
        stub.putResult(PutResultRequest.newBuilder().setJobId(jobId).setResult(result).build());
  }

  private static void assertGolden(GoldenJob golden, SimulationResult result)
      throws InterruptedException {
    assertEquals(golden.risk(), result.risk());
    assertEquals(golden.contributions(), result.contributions(2));
  }

  private static void assertFailure(
      ClusterRunner runner, Class<? extends Exception> type, String message) {
    Exception failure = assertThrows(IllegalStateException.class, runner::await);
    assertInstanceOf(type, failure.getCause());
    assertTrue(failure.getCause().getMessage().contains(message), failure.getCause().getMessage());
  }
}
