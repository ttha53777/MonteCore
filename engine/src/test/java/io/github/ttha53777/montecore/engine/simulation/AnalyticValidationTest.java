package io.github.ttha53777.montecore.engine.simulation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.ttha53777.montecore.engine.TestAssets;
import io.github.ttha53777.montecore.engine.portfolio.EuropeanOption;
import io.github.ttha53777.montecore.engine.portfolio.Market;
import io.github.ttha53777.montecore.engine.portfolio.Portfolio;
import io.github.ttha53777.montecore.engine.portfolio.PricingSettings;
import io.github.ttha53777.montecore.engine.portfolio.Underlying;
import io.github.ttha53777.montecore.engine.portfolio.WorstOfOption;
import io.github.ttha53777.montecore.engine.pricing.OptionType;
import java.util.List;
import java.util.Map;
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
    GbmModel model =
        new GbmModel(
            TestAssets.names(1), new double[] {0.05}, new double[] {0.2}, new double[][] {{1}});

    RiskReport report = run(model, TestAssets.portfolio(1000), 1).risk();

    assertClose(exactVar, report.valueAtRisk(), quantileError(densityAtVar));
    assertClose(
        exactShortfall, report.expectedShortfall(), report.expectedShortfallStandardError());
  }

  /**
   * A sold put loses more the further its asset falls, so its value at risk is the loss at a
   * quantile of the asset price. The constants come from {@code
   * src/test/reference/option_values.py}.
   */
  @Test
  void soldPutMatchesTheExactSolution() throws InterruptedException {
    double exactVar = 346.0096980100799;
    double exactShortfall = 420.3266324748492;
    double densityAtVar = 1.2716670956919342e-4;
    GbmModel model =
        new GbmModel(
            TestAssets.names(1), new double[] {0.05}, new double[] {0.2}, new double[][] {{1}});
    Portfolio portfolio =
        new Portfolio(
            List.of(new EuropeanOption("PUT", "A0", OptionType.PUT, -100, 95, 0.25, 0.3)),
            new Market(Map.of("A0", 100.0), 0.02));

    RiskReport report = run(model, portfolio, 10.0 / 252).risk();

    assertClose(exactVar, report.valueAtRisk(), quantileError(densityAtVar));
    assertClose(
        exactShortfall, report.expectedShortfall(), report.expectedShortfallStandardError());
  }

  /**
   * The same sold put, written as a worst-of option on one asset. The simulated asset prices are
   * the same too, so the results differ only by the error of pricing by simulation.
   */
  @Test
  void worstOfPutOnOneAssetMatchesTheExactSolution() throws InterruptedException {
    GbmModel model =
        new GbmModel(
            TestAssets.names(1), new double[] {0.05}, new double[] {0.2}, new double[][] {{1}});
    Market market = new Market(Map.of("A0", 100.0), 0.02);
    WorstOfOption worstOf =
        new WorstOfOption(
            "PUT",
            OptionType.PUT,
            -10_000,
            0.95,
            0.25,
            List.of(new Underlying("A0", 100, 0.3)),
            new double[][] {{1}});
    EuropeanOption european = new EuropeanOption("PUT", "A0", OptionType.PUT, -100, 95, 0.25, 0.3);

    RiskReport simulated =
        LocalRunner.run(
                pricedJob(
                    model,
                    new Portfolio(List.of(worstOf), market, new PricingSettings(100_000, 1))),
                4)
            .risk();
    RiskReport exact =
        LocalRunner.run(pricedJob(model, new Portfolio(List.of(european), market)), 4).risk();

    assertEquals(exact.valueAtRisk(), simulated.valueAtRisk(), 0.01 * exact.valueAtRisk());
    assertEquals(
        exact.expectedShortfall(), simulated.expectedShortfall(), 0.01 * exact.expectedShortfall());
  }

  private static SimulationJob pricedJob(GbmModel model, Portfolio portfolio) {
    return new SimulationJob(model, portfolio, 10.0 / 252, CONFIDENCE, 42, 5_000, 500);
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
            TestAssets.names(3),
            new double[3],
            new double[] {1e-5, 2e-5, 3e-5},
            new double[][] {{1, 0.5, -0.25}, {0.5, 1, 0.125}, {-0.25, 0.125, 1}});

    SimulationResult result = run(model, TestAssets.portfolio(1e6, -2e6, 1.5e6), 1);
    RiskReport report = result.risk();

    assertClose(Z_99 * deviation, report.valueAtRisk(), quantileError(densityAtVar));
    assertClose(
        exactShortfall, report.expectedShortfall(), report.expectedShortfallStandardError());

    // Position i contributes the fraction w[i] (C w)[i] / (w' C w) of expected shortfall. The first
    // position is long but reduces risk, because it offsets the others.
    double[] exactContributions = {-11.00191079259553, 60.83409497082234, 87.36811511767038};
    List<RiskContribution> contributions = result.contributions(1);
    double sum = 0;
    for (int i = 0; i < exactContributions.length; i++) {
      RiskContribution contribution = contributions.get(i);
      assertClose(
          exactContributions[i], contribution.expectedShortfall(), contribution.standardError());
      sum += contribution.expectedShortfall();
    }
    assertEquals(report.expectedShortfall(), sum, 1e-10);
  }

  /** Repeats a small job with many seeds and counts how often the interval contains the truth. */
  @Test
  void confidenceIntervalsHaveTheirStatedCoverage() {
    double exactVar = 352.9097956539917;
    double exactShortfall = 394.1772138653272;
    GbmModel model =
        new GbmModel(
            TestAssets.names(1), new double[] {0.05}, new double[] {0.2}, new double[][] {{1}});
    int jobs = 500;
    int varCovered = 0;
    int shortfallCovered = 0;
    for (int seed = 0; seed < jobs; seed++) {
      SimulationJob job =
          new SimulationJob(model, TestAssets.portfolio(1000), 1, CONFIDENCE, seed, 10_000, 10_000);
      RiskAggregator aggregator = new RiskAggregator(job);
      aggregator.add(BlockSimulator.simulate(job, 0));
      RiskReport report = aggregator.result().risk();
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

  /** The same check for contributions, in the normal limit, where the exact values are known. */
  @Test
  void contributionErrorsHaveTheirStatedCoverage() throws InterruptedException {
    double[] exact = {-11.00191079259553, 60.83409497082234, 87.36811511767038};
    GbmModel model =
        new GbmModel(
            TestAssets.names(3),
            new double[3],
            new double[] {1e-5, 2e-5, 3e-5},
            new double[][] {{1, 0.5, -0.25}, {0.5, 1, 0.125}, {-0.25, 0.125, 1}});
    Portfolio portfolio = TestAssets.portfolio(1e6, -2e6, 1.5e6);
    int jobs = 500;
    int[] covered = new int[exact.length];
    for (int seed = 0; seed < jobs; seed++) {
      SimulationJob job = new SimulationJob(model, portfolio, 1, CONFIDENCE, seed, 10_000, 10_000);
      RiskAggregator aggregator = new RiskAggregator(job);
      aggregator.add(BlockSimulator.simulate(job, 0));
      List<RiskContribution> contributions = aggregator.result().contributions(1);
      for (int i = 0; i < exact.length; i++) {
        RiskContribution contribution = contributions.get(i);
        double error = Math.abs(contribution.expectedShortfall() - exact[i]);
        if (error <= 1.96 * contribution.standardError()) {
          covered[i]++;
        }
      }
    }

    // Three standard errors of a 95% proportion over 500 jobs is 0.029.
    for (int count : covered) {
      assertEquals(0.95, count / (double) jobs, 0.029);
    }
  }

  private static SimulationResult run(GbmModel model, Portfolio portfolio, double years)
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
