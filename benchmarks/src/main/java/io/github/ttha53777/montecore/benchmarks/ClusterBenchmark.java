package io.github.ttha53777.montecore.benchmarks;

import io.github.ttha53777.montecore.coordinator.ClusterRunner;
import io.github.ttha53777.montecore.engine.simulation.LocalRunner;
import io.github.ttha53777.montecore.engine.simulation.SimulationJob;
import io.github.ttha53777.montecore.engine.simulation.SimulationResult;
import io.github.ttha53777.montecore.worker.WorkerMain;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;

/**
 * What it costs to run a job on worker processes instead of threads. Everything runs on this
 * machine with the same number of simulation threads, so this cannot show a speedup.
 */
@BenchmarkMode(Mode.SingleShotTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Fork(2)
@Warmup(iterations = 5)
@Measurement(iterations = 10)
@State(Scope.Benchmark)
public class ClusterBenchmark {

  private static final int THREADS = 4;

  /** The jobs to run. */
  public enum Workload {
    /** One million paths over 10 assets. */
    LINEAR(Jobs.create(10, 1_000_000, 10_000)),
    /** The same with 10 times as many blocks, and so 10 times as many messages. */
    LINEAR_SMALL_BLOCKS(Jobs.create(10, 1_000_000, 1_000)),
    /** 20,000 paths with 50 options that are each priced by simulation. */
    WORST_OF(Jobs.worstOf(50, 1_000, 20_000, 100));

    @SuppressWarnings("ImmutableEnumChecker") // Jobs cannot change, but Error Prone cannot tell.
    final SimulationJob job;

    Workload(SimulationJob job) {
      this.job = job;
    }
  }

  /** Worker processes, which stay up and serve one job after another. */
  @State(Scope.Benchmark)
  public static class Cluster {
    /** They share the simulation threads equally. */
    @Param({"1", "4"})
    int workers;

    private final List<Process> processes = new ArrayList<>();
    InetSocketAddress address;

    @Setup(Level.Trial)
    public void start() throws IOException {
      InetAddress loopback = InetAddress.getLoopbackAddress();
      try (ServerSocket socket = new ServerSocket(0, 1, loopback)) {
        address = new InetSocketAddress(loopback, socket.getLocalPort());
      }
      for (int i = 0; i < workers; i++) {
        processes.add(
            new ProcessBuilder(
                    Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                    "-cp",
                    System.getProperty("java.class.path"),
                    WorkerMain.class.getName(),
                    loopback.getHostAddress(),
                    Integer.toString(address.getPort()),
                    Integer.toString(THREADS / workers))
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start());
      }
    }

    @TearDown(Level.Trial)
    public void stop() {
      processes.forEach(Process::destroyForcibly);
    }
  }

  @Param Workload workload;

  @Benchmark
  public SimulationResult local() throws InterruptedException {
    return LocalRunner.run(workload.job, THREADS);
  }

  /** Includes the time until the workers have joined, which is part of every job. */
  @Benchmark
  public SimulationResult cluster(Cluster cluster) throws IOException, InterruptedException {
    return ClusterRunner.run(workload.job, cluster.address);
  }
}
