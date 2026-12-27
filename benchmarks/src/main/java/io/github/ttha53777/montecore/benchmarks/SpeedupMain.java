package io.github.ttha53777.montecore.benchmarks;

import io.github.ttha53777.montecore.coordinator.ClusterRunner;
import io.github.ttha53777.montecore.engine.simulation.LocalRunner;
import io.github.ttha53777.montecore.engine.simulation.ScreenedRunner;
import io.github.ttha53777.montecore.engine.simulation.SimulationJob;
import io.github.ttha53777.montecore.engine.simulation.SimulationResult;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Times whole jobs on this machine's threads, or on workers on other machines. JMH cannot start
 * those workers, so {@code cluster/speedup.sh} does. Prints one line of comma-separated values for
 * each run: the job, the seconds it took, and a digest of its result.
 */
public final class SpeedupMain {

  private static final int THREADS = Runtime.getRuntime().availableProcessors();

  /** In this order, so that the short jobs warm up the JVMs for the long one. */
  private enum Workload {
    LINEAR(Jobs.create(10, 1_000_000, 10_000), 5, 5),
    WORST_OF_SHORT(Jobs.worstOf(50, 1_000, 20_000, 100), 2, 5),
    WORST_OF_LONG(Jobs.worstOf(50, 1_000, 1_000_000, 500), 0, 1);

    @SuppressWarnings("ImmutableEnumChecker") // Jobs cannot change, but Error Prone cannot tell.
    final SimulationJob job;

    final int warmups;
    final int runs;

    Workload(SimulationJob job, int warmups, int runs) {
      this.job = job;
      this.warmups = warmups;
      this.runs = runs;
    }
  }

  /** A way to run a job. */
  private interface Runner {
    SimulationResult run(SimulationJob job) throws IOException, InterruptedException;
  }

  private SpeedupMain() {}

  /**
   * Expects the port where workers connect, or nothing to use this machine's threads, or {@code
   * screened} to use them to price only the paths that could be among the worst.
   */
  public static void main(String[] args) throws IOException, InterruptedException {
    Runner runner = runner(args);
    for (Workload workload : Workload.values()) {
      for (int i = 0; i < workload.warmups; i++) {
        SimulationResult unused = runner.run(workload.job);
      }
      System.err.println("Measuring " + workload);
      for (int i = 0; i < workload.runs; i++) {
        long start = System.nanoTime();
        SimulationResult result = runner.run(workload.job);
        double seconds = (System.nanoTime() - start) / 1e9;
        System.out.printf("%s,%.3f,%s%n", workload, seconds, digest(result));
      }
    }
  }

  private static Runner runner(String[] args) {
    if (args.length == 0) {
      return job -> LocalRunner.run(job, THREADS);
    }
    if (args[0].equals("screened")) {
      return job -> ScreenedRunner.run(job, THREADS);
    }
    InetSocketAddress address = new InetSocketAddress(Integer.parseInt(args[0]));
    return job -> ClusterRunner.run(job, address);
  }

  /** Text holds every bit of a number, because Java prints enough digits to tell it from others. */
  private static String digest(SimulationResult result) throws InterruptedException {
    String text = result.risk() + "\n" + result.contributions(THREADS);
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("Every Java platform has SHA-256", e);
    }
  }
}
