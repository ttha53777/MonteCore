package io.github.ttha53777.montecore.benchmarks;

import io.github.ttha53777.montecore.engine.RandomWorstOfJob;
import io.github.ttha53777.montecore.engine.simulation.LocalRunner;
import io.github.ttha53777.montecore.engine.simulation.RiskReport;
import io.github.ttha53777.montecore.engine.simulation.ScreenedRunner;
import io.github.ttha53777.montecore.engine.simulation.SimulationJob;
import io.github.ttha53777.montecore.engine.simulation.SimulationResult;
import java.util.Arrays;

/**
 * Counts how often pricing only some paths gives a different result from pricing all of them, over
 * many random portfolios. See {@code docs/design/tail-screening.md}.
 */
public final class ScreeningStudyMain {

  private static final int THREADS = Runtime.getRuntime().availableProcessors();
  private static final int PATHS = 100_000;
  private static final int PRICING_PATHS = 1_000;

  private ScreeningStudyMain() {}

  /** Expects the number of the first random portfolio, and how many to try. */
  public static void main(String[] args) throws InterruptedException {
    if (args.length != 2) {
      throw new IllegalArgumentException("Expected the first portfolio and the number to try");
    }
    int first = Integer.parseInt(args[0]);
    int count = Integer.parseInt(args[1]);
    if (count < 1) {
      throw new IllegalArgumentException("At least one portfolio is needed: " + count);
    }
    double[] priced = new double[count];
    int different = 0;
    for (int i = 0; i < count; i++) {
      SimulationJob job = RandomWorstOfJob.create(first + i, PATHS, PRICING_PATHS);
      SimulationResult screened = ScreenedRunner.run(job, THREADS);
      RiskReport expected = LocalRunner.run(job, THREADS).risk();
      priced[i] = 100.0 * screened.outcomesPriced() / PATHS;
      // The report includes the least bad loss that is kept, so one missed path changes it.
      if (!screened.risk().equals(expected)) {
        different++;
        System.out.printf(
            "Portfolio %d differs, with %.1f%% of paths priced:%n  screened   %s%n  every path %s%n",
            first + i, priced[i], screened.risk(), expected);
      }
      if ((i + 1) % 50 == 0) {
        System.err.printf("%d of %d done%n", i + 1, count);
      }
    }
    Arrays.sort(priced);
    System.out.printf("Portfolios %d to %d%n", first, first + count - 1);
    System.out.printf("Different results: %d of %d%n", different, count);
    System.out.printf(
        "Paths priced: median %.1f%%, 90th percentile %.1f%%, most %.1f%%%n",
        priced[(count - 1) / 2], priced[(count - 1) * 9 / 10], priced[count - 1]);
  }
}
