package io.github.ttha53777.montecore.worker;

import io.github.ttha53777.montecore.engine.simulation.BlockSimulator;
import io.github.ttha53777.montecore.engine.simulation.SimulationJob;
import io.github.ttha53777.montecore.protocol.BlockResultCodec;
import io.github.ttha53777.montecore.protocol.JobCodec;
import io.github.ttha53777.montecore.protocol.MessageLimits;
import io.github.ttha53777.montecore.protocol.SourceDigest;
import io.github.ttha53777.montecore.protocol.message.CoordinatorGrpc;
import io.github.ttha53777.montecore.protocol.message.CoordinatorGrpc.CoordinatorBlockingStub;
import io.github.ttha53777.montecore.protocol.message.GetBlockRequest;
import io.github.ttha53777.montecore.protocol.message.GetBlockResponse;
import io.github.ttha53777.montecore.protocol.message.GetJobRequest;
import io.github.ttha53777.montecore.protocol.message.GetJobResponse;
import io.github.ttha53777.montecore.protocol.message.PutResultRequest;
import io.grpc.ManagedChannel;
import io.grpc.StatusRuntimeException;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.util.Collections;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Simulates blocks for whichever coordinator is at an address, one job after another. */
public final class Worker {

  private static final Logger LOG = System.getLogger(Worker.class.getName());

  private static final int RETRY_MILLIS = 200;

  /** Long enough to send the largest message. Without a limit, a lost network would hang calls. */
  private static final int CALL_SECONDS = 60;

  private final String host;
  private final int port;
  private final int threads;

  /** Creates a worker that simulates one block at a time on each thread. */
  public Worker(String host, int port, int threads) {
    if (threads <= 0) {
      throw new IllegalArgumentException("Thread count must be positive: " + threads);
    }
    this.host = host;
    this.port = port;
    this.threads = threads;
  }

  /**
   * Works until interrupted. While there is no coordinator, this keeps trying to connect.
   *
   * @throws InterruptedException when interrupted; blocks already running are finished first
   * @throws IllegalStateException if the coordinator refuses this worker, or a block fails in a way
   *     that may be specific to this machine
   */
  public void run() throws InterruptedException {
    ManagedChannel channel =
        NettyChannelBuilder.forAddress(host, port)
            .usePlaintext()
            .maxInboundMessageSize(MessageLimits.MAX_BYTES)
            .build();
    try {
      LOG.log(Level.INFO, "Looking for a coordinator at {0}:{1,number,#}", host, port);
      while (true) {
        try {
          work(channel);
        } catch (StatusRuntimeException e) {
          requireTemporary(e);
        }
        Thread.sleep(RETRY_MILLIS);
        channel.resetConnectBackoff(); // By default, gRPC waits longer after each failure.
      }
    } finally {
      channel.shutdownNow();
    }
  }

  /** Takes part in the coordinator's current job until it is over or the connection is lost. */
  private void work(ManagedChannel channel) throws InterruptedException {
    GetJobRequest request =
        GetJobRequest.newBuilder().setSourceDigest(SourceDigest.value()).build();
    GetJobResponse response = stub(channel).getJob(request);
    SimulationJob job = JobCodec.decode(response.getJob());
    LOG.log(Level.INFO, "Started job {0}", response.getJobId());

    AtomicBoolean stopped = new AtomicBoolean();
    Callable<Void> loop =
        () -> {
          try {
            while (!stopped.get() && simulateNext(channel, response.getJobId(), job)) {}
            return null;
          } finally {
            stopped.set(true); // Threads stop together, so that all of them join the next job.
          }
        };
    try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
      try {
        for (Future<Void> finished : executor.invokeAll(Collections.nCopies(threads, loop))) {
          finished.get();
        }
      } catch (ExecutionException e) {
        if (e.getCause() instanceof StatusRuntimeException status) {
          throw status;
        }
        throw new IllegalStateException("Worker failed", e.getCause());
      } finally {
        stopped.set(true);
      }
    }
    LOG.log(Level.INFO, "Job {0} is over", response.getJobId());
  }

  /** Simulates one block and returns true, or returns false if the job is over. */
  private static boolean simulateNext(ManagedChannel channel, String jobId, SimulationJob job) {
    GetBlockResponse next =
        stub(channel).getBlock(GetBlockRequest.newBuilder().setJobId(jobId).build());
    if (!next.hasBlock()) {
      return false;
    }
    PutResultRequest.Builder outcome = PutResultRequest.newBuilder().setJobId(jobId);
    try {
      outcome.setResult(
          BlockResultCodec.encode(job, BlockSimulator.simulate(job, next.getBlock())));
    } catch (ArithmeticException e) {
      // Caused by the job itself, so it would happen on every machine.
      outcome.setError(String.valueOf(e.getMessage()));
    }
    var unused = stub(channel).putResult(outcome.build());
    return true;
  }

  private static CoordinatorBlockingStub stub(ManagedChannel channel) {
    return CoordinatorGrpc.newBlockingStub(channel)
        .withDeadlineAfter(CALL_SECONDS, TimeUnit.SECONDS);
  }

  /** Returns if it makes sense to try again later. */
  private static void requireTemporary(StatusRuntimeException e) throws InterruptedException {
    if (Thread.interrupted()) {
      throw new InterruptedException();
    }
    switch (e.getStatus().getCode()) {
      case UNAVAILABLE, DEADLINE_EXCEEDED, CANCELLED ->
          LOG.log(Level.DEBUG, "Coordinator is not available: {0}", e.getStatus());
      default -> throw new IllegalStateException("Coordinator refused a call", e);
    }
  }
}
