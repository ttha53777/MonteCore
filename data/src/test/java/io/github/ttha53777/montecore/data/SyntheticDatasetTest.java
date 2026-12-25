package io.github.ttha53777.montecore.data;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.ttha53777.montecore.engine.market.PriceHistory;
import io.github.ttha53777.montecore.engine.portfolio.LinearPosition;
import io.github.ttha53777.montecore.engine.portfolio.Portfolio;
import io.github.ttha53777.montecore.engine.simulation.GbmEstimator;
import io.github.ttha53777.montecore.engine.simulation.GbmModel;
import io.github.ttha53777.montecore.engine.simulation.HistoricalSimulation;
import io.github.ttha53777.montecore.engine.simulation.SimulationResult;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Runs the included dataset from file to result, and compares with separate implementations. */
class SyntheticDatasetTest {

  /**
   * The expected values come from {@code src/test/reference/historical_result.py}, which computes
   * them separately with exact fractions.
   */
  @Test
  void historicalSimulationMatchesTheReference() throws IOException, InterruptedException {
    PriceHistory history = readDataset();
    Portfolio portfolio =
        new Portfolio(
            List.of(
                new LinearPosition("BOND", 40_000),
                new LinearPosition("TECH_A", 25_000),
                new LinearPosition("TECH_C", -10_000)));

    SimulationResult result = HistoricalSimulation.run(portfolio, history, 252, 0.99);

    assertEquals(1085.0839103233184, result.risk().valueAtRisk(), 1e-8);
    assertEquals(952.7919276616918, result.risk().valueAtRiskLower(), 1e-8);
    assertEquals(1277.568252348353, result.risk().valueAtRiskUpper(), 1e-8);
    assertEquals(1463.861463821931, result.risk().expectedShortfall(), 1e-8);
    double[] contributions = {269.0426945865967, 1702.0761727235288, -507.2574034881945};
    for (int i = 0; i < contributions.length; i++) {
      assertEquals(contributions[i], result.contributions(1).get(i).expectedShortfall(), 1e-8);
    }
  }

  /**
   * The expected values come from {@code src/test/reference/current_volatility_result.py}, which
   * weights past days directly instead of updating an estimate.
   */
  @Test
  void resultAtCurrentVolatilityMatchesTheReference() throws IOException, InterruptedException {
    Portfolio portfolio =
        new Portfolio(
            List.of(
                new LinearPosition("BOND", 40_000),
                new LinearPosition("TECH_A", 25_000),
                new LinearPosition("TECH_C", -10_000)));

    SimulationResult result =
        HistoricalSimulation.runAtCurrentVolatility(portfolio, readDataset(), 252, 0.99);

    assertEquals(927.7130101951935, result.risk().valueAtRisk(), 1e-8);
    assertEquals(822.6901818871302, result.risk().valueAtRiskLower(), 1e-8);
    assertEquals(1141.2936367789443, result.risk().valueAtRiskUpper(), 1e-8);
    assertEquals(1172.5764506568567, result.risk().expectedShortfall(), 1e-8);
    double[] contributions = {298.4608457594108, 1233.4479109324811, -359.33230603503523};
    for (int i = 0; i < contributions.length; i++) {
      assertEquals(contributions[i], result.contributions(1).get(i).expectedShortfall(), 1e-8);
    }
  }

  /**
   * The expected values come from {@code src/test/reference/estimated_model.py}, which computes
   * them separately at 40 digits.
   */
  @Test
  void estimatedModelMatchesTheReference() throws IOException {
    double[] volatilities = {
      0.37690019849153006, 0.4447606668289903, 0.411131970232721, 0.05485614741667078
    };
    double[][] correlations = {
      {},
      {0.8184680022574877},
      {0.8339733263215695, 0.8216771558313937},
      {0.06512443638102892, 0.05591279081939069, 0.04763987153681308}
    };

    GbmModel model = GbmEstimator.estimate(readDataset(), 252);

    for (int i = 0; i < volatilities.length; i++) {
      assertEquals(volatilities[i], model.volatility(i), 1e-13);
      for (int j = 0; j < i; j++) {
        assertEquals(correlations[i][j], model.correlation(i, j), 1e-13);
      }
    }
  }

  private static PriceHistory readDataset() throws IOException {
    return PriceCsv.read(Path.of(System.getProperty("montecore.datasets"), "synthetic-prices.csv"));
  }
}
