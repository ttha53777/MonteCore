package io.github.ttha53777.montecore.engine.montecarlo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Compares estimates with closed-form results. Seeds are fixed, so these tests cannot fail at
 * random.
 */
class AnalyticValidationTest {

  private static final long PATHS = 1_000_000;
  private static final double CONFIDENCE = 0.99;
  private static final double Z_99 = 2.326347874040841;

  /** Largest accepted distance from the exact value, in standard errors. */
  private static final double MAX_STANDARD_ERRORS = 3;

  /**
   * For one long asset, the loss is lognormal: {@code VaR = v (1 - exp(m - b z))} and {@code ES = v
   * (1 - exp(mu T) N(-z - b) / (1 - confidence))}, where {@code m = (mu - sigma^2 / 2) T} and
   * {@code b = sigma sqrt(T)}. The constants are these formulas evaluated with mpmath.
   */
  @Test
  void singleAssetMatchesTheLognormalSolution() throws InterruptedException {
    double exactVar = 352.9097956539917;
    double exactShortfall = 394.1772138653272;
    double densityAtVar = 2.059383840495194e-4;
    GbmModel model = new GbmModel(new double[] {0.05}, new double[] {0.2}, new double[][] {{1}});

    RiskReport report = run(model, new Portfolio(1000), 1);

    assertClose(exactVar, report.valueAtRisk(), quantileError(densityAtVar));
    assertClose(
        exactShortfall, report.expectedShortfall(), report.expectedShortfallStandardError());
  }

  /**
   * When volatility is tiny, returns are normal to within a negligible error, so the loss has
   * variance {@code w' C w}, where {@code w} is market value times volatility. This checks
   * correlations and short positions, which have no exact solution at normal volatilities.
   */
  @Test
  void correlatedLongAndShortPositionsMatchTheNormalLimit() throws InterruptedException {
    double deviation = 51.47815070493500;
    double exactShortfall = 137.2002992958972;
    double densityAtVar = Math.exp(-Z_99 * Z_99 / 2) / Math.sqrt(2 * Math.PI) / deviation;
    GbmModel model =
        new GbmModel(
            new double[3],
            new double[] {1e-5, 2e-5, 3e-5},
            new double[][] {{1, 0.5, -0.25}, {0.5, 1, 0.125}, {-0.25, 0.125, 1}});

    RiskReport report = run(model, new Portfolio(1e6, -2e6, 1.5e6), 1);

    assertClose(Z_99 * deviation, report.valueAtRisk(), quantileError(densityAtVar));
    assertClose(
        exactShortfall, report.expectedShortfall(), report.expectedShortfallStandardError());
  }

  /** Repeats a small job with many seeds and counts how often the interval contains the truth. */
  @Test
  void confidenceIntervalsHaveTheirStatedCoverage() {
    double exactVar = 352.9097956539917;
    double exactShortfall = 394.1772138653272;
    GbmModel model = new GbmModel(new double[] {0.05}, new double[] {0.2}, new double[][] {{1}});
    int jobs = 500;
    int varCovered = 0;
    int shortfallCovered = 0;
    for (int seed = 0; seed < jobs; seed++) {
      SimulationJob job =
          new SimulationJob(model, new Portfolio(1000), 1, CONFIDENCE, seed, 10_000, 10_000);
      RiskAggregator aggregator = new RiskAggregator(job);
      aggregator.add(BlockSimulator.simulate(job, 0));
      RiskReport report = aggregator.report();
      if (report.valueAtRiskLower() <= exactVar && exactVar <= report.valueAtRiskUpper()) {
        varCovered++;
      }
      double error = Math.abs(report.expectedShortfall() - exactShortfall);
      if (error <= 1.96 * report.expectedShortfallStandardError()) {
        shortfallCovered++;
      }
    }

    // Three standard errors of a 95% proportion over 500 jobs is 0.029.
    assertEquals(0.95, varCovered / (double) jobs, 0.029);
    assertEquals(0.95, shortfallCovered / (double) jobs, 0.029);
  }

  private static RiskReport run(GbmModel model, Portfolio portfolio, double years)
      throws InterruptedException {
    return LocalRunner.run(
        new SimulationJob(model, portfolio, years, CONFIDENCE, 42, PATHS, 10_000), 4);
  }

  /** Standard error of a sample quantile, from the density of losses at that quantile. */
  private static double quantileError(double density) {
    return Math.sqrt(CONFIDENCE * (1 - CONFIDENCE) / PATHS) / density;
  }

  private static void assertClose(double expected, double actual, double standardError) {
    double distance = Math.abs(actual - expected) / standardError;
    assertTrue(
        distance <= MAX_STANDARD_ERRORS,
        () -> actual + " is " + distance + " standard errors from " + expected);
  }
}
