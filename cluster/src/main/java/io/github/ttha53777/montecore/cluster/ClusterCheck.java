package io.github.ttha53777.montecore.cluster;

import io.github.ttha53777.montecore.coordinator.ClusterRunner;
import io.github.ttha53777.montecore.engine.GoldenJob;
import io.github.ttha53777.montecore.engine.portfolio.Portfolio;
import io.github.ttha53777.montecore.engine.portfolio.PricingSettings;
import io.github.ttha53777.montecore.engine.simulation.LocalRunner;
import io.github.ttha53777.montecore.engine.simulation.SimulationJob;
import io.github.ttha53777.montecore.engine.simulation.SimulationResult;
import java.io.IOException;
import java.net.InetSocketAddress;

/**
 * Runs jobs on a cluster and fails unless every bit of their results is right. {@code test.sh}
 * kills a worker during the first job, so the others also show that the cluster still works.
 */
public final class ClusterCheck {

  private ClusterCheck() {}

  /** Expects the port where workers connect. */
  public static void main(String[] args) throws IOException, InterruptedException {
    InetSocketAddress address = new InetSocketAddress(Integer.parseInt(args[0]));
    int threads = Runtime.getRuntime().availableProcessors();

    SimulationJob longJob = longJob();
    long start = System.nanoTime();
    SimulationResult result = ClusterRunner.run(longJob, address);
    // The script requires the worker to have been killed before this line appears.
    System.out.printf("Long job finished after %.1f s%n", (System.nanoTime() - start) / 1e9);
    SimulationResult expected = LocalRunner.run(longJob, threads);
    requireEqual("Long job", expected.risk(), result.risk());
    requireEqual("Long job", expected.contributions(threads), result.contributions(threads));

    for (GoldenJob golden : GoldenJob.values()) {
      SimulationResult goldenResult = ClusterRunner.run(golden.job(), address);
      requireEqual(golden.name(), golden.risk(), goldenResult.risk());
      requireEqual(golden.name(), golden.contributions(), goldenResult.contributions(threads));
    }
    System.out.println("All results are bit-identical");
  }

  /** Takes long enough, on any likely machine, to kill a worker while it runs. */
  private static SimulationJob longJob() {
    SimulationJob job = GoldenJob.WORST_OF_OPTION.job();
    Portfolio portfolio =
        new Portfolio(
            job.portfolio().positions(), job.portfolio().market(), new PricingSettings(5_000, 1));
    return new SimulationJob(
        job.model(), portfolio, job.horizonYears(), job.confidence(), job.seed(), 1_000_000, 1_000);
  }

  private static void requireEqual(String job, Object expected, Object actual) {
    if (!expected.equals(actual)) {
      throw new IllegalStateException(
          "%s: expected %s but the cluster gave %s".formatted(job, expected, actual));
    }
  }
}
