package io.github.ttha53777.montecore.engine.simulation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.ttha53777.montecore.engine.TestAssets;
import io.github.ttha53777.montecore.engine.portfolio.EuropeanOption;
import io.github.ttha53777.montecore.engine.portfolio.LinearPosition;
import io.github.ttha53777.montecore.engine.portfolio.Market;
import io.github.ttha53777.montecore.engine.portfolio.Portfolio;
import io.github.ttha53777.montecore.engine.pricing.OptionType;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SimulationJobTest {

  private static final GbmModel MODEL =
      new GbmModel(TestAssets.names(1), new double[] {0}, new double[] {0.2}, new double[][] {{1}});

  @Test
  void blocksCoverEveryPathOnce() {
    SimulationJob job = job(1, 0.99, 10_500, 1_000);

    assertEquals(11, job.blockCount());
    assertEquals(10_000, job.firstPath(10));
    assertEquals(1_000, job.pathsInBlock(9));
    assertEquals(500, job.pathsInBlock(10));
  }

  @Test
  void rejectsInvalidJobs() {
    assertThrows(IllegalArgumentException.class, () -> job(0, 0.99, 10_000, 1_000));
    assertThrows(IllegalArgumentException.class, () -> job(Double.NaN, 0.99, 10_000, 1_000));
    assertThrows(IllegalArgumentException.class, () -> job(1, 1, 10_000, 1_000));
    assertThrows(IllegalArgumentException.class, () -> job(1, 0.99, 0, 1_000));
    assertThrows(IllegalArgumentException.class, () -> job(1, 0.99, 10_000, 0));
    assertThrows(IllegalArgumentException.class, () -> job(1, 0.99, 1L << 40, 1));
    assertThrows(
        IllegalArgumentException.class,
        () -> new SimulationJob(MODEL, TestAssets.portfolio(1, 2), 1, 0.99, 1, 10_000, 1_000));
  }

  /** Different orders would silently apply one asset's volatility to another's position. */
  @Test
  void rejectsPortfoliosWhoseAssetsDoNotMatchTheModel() {
    GbmModel model =
        new GbmModel(
            List.of("A", "B"), new double[2], new double[2], new double[][] {{1, 0}, {0, 1}});
    Portfolio reversed =
        new Portfolio(List.of(new LinearPosition("B", 1), new LinearPosition("A", 1)));

    assertThrows(
        IllegalArgumentException.class,
        () -> new SimulationJob(model, reversed, 1, 0.99, 1, 10_000, 1_000));
  }

  @Test
  void rejectsInvalidModelsAndPortfolios() {
    double[][] one = {{1}};
    assertThrows(
        IllegalArgumentException.class,
        () -> new GbmModel(TestAssets.names(0), new double[0], new double[0], new double[0][]));
    assertThrows(
        IllegalArgumentException.class,
        () -> new GbmModel(TestAssets.names(1), new double[] {0}, new double[2], one));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new GbmModel(TestAssets.names(1), new double[] {Double.NaN}, new double[] {0.2}, one));
    assertThrows(
        IllegalArgumentException.class,
        () -> new GbmModel(TestAssets.names(1), new double[] {0}, new double[] {-0.2}, one));
    assertThrows(
        IllegalArgumentException.class, () -> TestAssets.portfolio(1, Double.POSITIVE_INFINITY));
  }

  private static SimulationJob job(double years, double confidence, long paths, int blockSize) {
    return new SimulationJob(
        MODEL, TestAssets.portfolio(100), years, confidence, 1, paths, blockSize);
  }

  /** The asset's price is simulated at the horizon only, so an earlier payoff would be unknown. */
  @Test
  void rejectsOptionsThatExpireBeforeTheHorizon() {
    Portfolio portfolio =
        new Portfolio(
            List.of(new EuropeanOption("PUT", "A0", OptionType.PUT, 1, 100, 0.5, 0.2)),
            new Market(Map.of("A0", 100.0), 0));

    assertEquals(10, new SimulationJob(MODEL, portfolio, 0.5, 0.99, 1, 10_000, 1_000).blockCount());
    assertThrows(
        IllegalArgumentException.class,
        () -> new SimulationJob(MODEL, portfolio, 0.51, 0.99, 1, 10_000, 1_000));
  }
}
