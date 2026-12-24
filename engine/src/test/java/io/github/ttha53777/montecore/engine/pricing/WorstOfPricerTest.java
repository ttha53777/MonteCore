package io.github.ttha53777.montecore.engine.pricing;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.ttha53777.montecore.engine.random.Cholesky;
import org.junit.jupiter.api.Test;

class WorstOfPricerTest {

  private static final int PATHS = 1_000_000;

  /** Simulated prices may be this many standard errors from the exact value. Seeds are fixed. */
  private static final double MAX_STANDARD_ERRORS = 3;

  /** Expected values come from {@code src/test/reference/worst_of_values.py}. */
  @Test
  void putOnFiveAssetsMatchesIntegration() {
    double[] loadings = {0.9, 0.8, 0.7, 0.6, 0.5};
    double[] volatilities = {0.2, 0.25, 0.3, 0.35, 0.4};
    double[] performances = {1, 0.95, 1.1, 1, 0.9};
    WorstOfPricer pricer = pricer(OptionType.PUT, 0.9, volatilities, oneFactor(loadings), PATHS);

    double value = pricer.value(performances, 0.5, 0, 0.02);

    assertEquals(0.130255915, value, MAX_STANDARD_ERRORS * 0.122567 / Math.sqrt(PATHS));
    double[] exposures = pricer.exposures(performances, 0.5, 0.02);
    double[] expected = {-0.012155, -0.090597, -0.028491, -0.122742, -0.279156};
    for (int i = 0; i < expected.length; i++) {
      assertEquals(expected[i], exposures[i], 0.0015);
    }
  }

  @Test
  void callOnTwoAssetsMatchesIntegration() {
    double[] performances = {1.05, 1.1};
    WorstOfPricer pricer =
        pricer(
            OptionType.CALL, 1, new double[] {0.2, 0.3}, oneFactor(new double[] {0.8, 0.5}), PATHS);

    double value = pricer.value(performances, 1, 0, 0.03);

    assertEquals(0.074355297, value, MAX_STANDARD_ERRORS * 0.127280 / Math.sqrt(PATHS));
    double[] exposures = pricer.exposures(performances, 1, 0.03);
    assertEquals(0.325787, exposures[0], 0.0015);
    assertEquals(0.169796, exposures[1], 0.0015);
  }

  /** The payoff of one asset has a standard deviation below the strike. */
  @Test
  void withOneAssetMatchesTheFormulaForAEuropeanOption() {
    for (OptionType type : OptionType.values()) {
      WorstOfPricer pricer = pricer(type, 0.95, new double[] {0.2}, new double[][] {{1}}, PATHS);

      double value = pricer.value(new double[] {1}, 0.25, 0.1, 0.02);

      assertEquals(BlackScholes.value(type, 1, 0.95, 0.25, 0.3, 0.02), value, 0.0004);
    }
  }

  /** Perfectly correlated assets with equal terms always perform equally, so they act as one. */
  @Test
  void acceptsPerfectCorrelation() {
    double[][] perfect = {{1, 1}, {1, 1}};
    WorstOfPricer pricer = pricer(OptionType.PUT, 1, new double[] {0.3, 0.3}, perfect, PATHS);

    double value = pricer.value(new double[] {1, 1}, 1, 0, 0);

    assertEquals(BlackScholes.value(OptionType.PUT, 1, 1, 1, 0.3, 0), value, 0.0006);
  }

  @Test
  void paysOnTheWorstPerformanceAtExpiry() {
    double[][] correlation = {{1, 0.5}, {0.5, 1}};
    double[] volatilities = {0.2, 0.3};
    WorstOfPricer put = pricer(OptionType.PUT, 0.9, volatilities, correlation, 10);
    WorstOfPricer call = pricer(OptionType.CALL, 0.9, volatilities, correlation, 10);

    assertEquals(0.2, put.value(new double[] {1.5, 0.7}, 0, 0, 0.02), 1e-15);
    assertEquals(0, call.value(new double[] {1.5, 0.7}, 0, 0, 0.02));
    assertEquals(0.3, call.value(new double[] {1.5, 1.2}, 0, 0, 0.02), 1e-15);
    assertEquals(0, put.value(new double[] {1.5, 1.2}, 0, 0, 0.02));
  }

  @Test
  void handlesAWorthlessAsset() {
    WorstOfPricer put =
        pricer(
            OptionType.PUT, 0.9, new double[] {0.2, 0.3}, new double[][] {{1, 0.5}, {0.5, 1}}, 10);

    assertEquals(0.9 * Math.exp(-0.02), put.value(new double[] {0, 1}, 1, 0, 0.02), 1e-15);
  }

  private static WorstOfPricer pricer(
      OptionType type, double strike, double[] volatilities, double[][] correlation, int paths) {
    return new WorstOfPricer(
        type, strike, volatilities, Cholesky.ofCorrelation(correlation), paths, 1, 1);
  }

  private static double[][] oneFactor(double[] loadings) {
    double[][] correlation = new double[loadings.length][loadings.length];
    for (int i = 0; i < loadings.length; i++) {
      for (int j = 0; j < loadings.length; j++) {
        correlation[i][j] = i == j ? 1 : loadings[i] * loadings[j];
      }
    }
    return correlation;
  }
}
