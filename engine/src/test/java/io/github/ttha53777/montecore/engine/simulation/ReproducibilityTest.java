package io.github.ttha53777.montecore.engine.simulation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import io.github.ttha53777.montecore.engine.TestAssets;
import io.github.ttha53777.montecore.engine.portfolio.EuropeanOption;
import io.github.ttha53777.montecore.engine.portfolio.LinearPosition;
import io.github.ttha53777.montecore.engine.portfolio.Market;
import io.github.ttha53777.montecore.engine.portfolio.Portfolio;
import io.github.ttha53777.montecore.engine.pricing.OptionType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Results must be bit-identical however a job is executed, so nothing here uses a tolerance. */
class ReproducibilityTest {

  /**
   * The exact expected result on every platform. A change here means published results change,
   * which must be deliberate and stated in the pull request.
   *
   * <p>{@code src/test/reference/golden_result.py}, a separate high-precision implementation, gives
   * the same values to at least 12 significant digits.
   */
  private static final RiskReport GOLDEN =
      new RiskReport(
          62.949459279132434,
          61.51032578668904,
          64.87301645322992,
          72.026466202132,
          0.8572907617447754);

  /** The exact expected contributions, in the portfolio's order. */
  private static final List<RiskContribution> GOLDEN_CONTRIBUTIONS =
      List.of(
          new RiskContribution("A0", 35.081263396939626, 1.1206864669823735),
          new RiskContribution("A1", -0.2373182745581219, 0.6488960788411658),
          new RiskContribution("A2", 19.706395158127915, 0.6955292851232447),
          new RiskContribution("A3", 2.591132709329379, 0.1855955183409217),
          new RiskContribution("A4", 14.884993212293205, 0.6713618559710987));

  /** The same job with a sold put, and a bought call that expires at the horizon. */
  private static final RiskReport OPTIONS_GOLDEN =
      new RiskReport(
          77.6295312010837,
          75.62281530509162,
          79.86517651420525,
          89.65240867975777,
          1.1432165884590637);

  private static final List<RiskContribution> OPTIONS_GOLDEN_CONTRIBUTIONS =
      List.of(
          new RiskContribution("A0", 41.74223619308477, 0.8866484867912914),
          new RiskContribution("A1", -2.386160598829338, 0.6260793807685895),
          new RiskContribution("A2", 17.146064320055306, 0.7560928116545265),
          new RiskContribution("A3", 2.2607190683922425, 0.19470073549574599),
          new RiskContribution("A4", 11.861477967471629, 0.7126121797616876),
          new RiskContribution("SOLD_PUT", 16.58239167302235, 0.5002165999726212),
          new RiskContribution("BOUGHT_CALL", 2.4456800565608487, 0.01942282679256447));

  @ParameterizedTest
  @ValueSource(ints = {1, 2, 8})
  void matchesTheGoldenResultWithAnyThreadCount(int threads) throws InterruptedException {
    SimulationResult result = LocalRunner.run(goldenJob(), threads);

    assertEquals(GOLDEN, result.risk());
    assertEquals(GOLDEN_CONTRIBUTIONS, result.contributions());
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 2, 8})
  void matchesTheGoldenResultWithOptions(int threads) throws InterruptedException {
    SimulationResult result = LocalRunner.run(goldenJobWithOptions(), threads);

    assertEquals(OPTIONS_GOLDEN, result.risk());
    assertEquals(OPTIONS_GOLDEN_CONTRIBUTIONS, result.contributions());
  }

  @ParameterizedTest
  @ValueSource(longs = {1, 2, 3})
  void matchesTheGoldenResultWhenBlocksFinishInShuffledOrder(long shuffleSeed) {
    SimulationJob job = goldenJob();
    List<Integer> blocks = new ArrayList<>(IntStream.range(0, job.blockCount()).boxed().toList());
    Collections.shuffle(blocks, new Random(shuffleSeed));

    RiskAggregator aggregator = new RiskAggregator(job);
    for (int block : blocks) {
      aggregator.add(BlockSimulator.simulate(job, block));
    }

    assertEquals(GOLDEN, aggregator.result().risk());
    assertEquals(GOLDEN_CONTRIBUTIONS, aggregator.result().contributions());
  }

  @Test
  void seedChangesTheResult() throws InterruptedException {
    SimulationJob job = goldenJob();
    SimulationJob reseeded =
        new SimulationJob(
            job.model(),
            job.portfolio(),
            job.horizonYears(),
            job.confidence(),
            job.seed() + 1,
            job.pathCount(),
            job.blockSize());

    assertNotEquals(GOLDEN, LocalRunner.run(reseeded, 1).risk());
  }

  /** Five correlated long and short positions, with a last block smaller than the others. */
  private static SimulationJob goldenJob() {
    return goldenJob(TestAssets.portfolio(500, -300, 200, 150, 250));
  }

  private static SimulationJob goldenJobWithOptions() {
    return goldenJob(
        new Portfolio(
            List.of(
                new LinearPosition("A0", 500),
                new LinearPosition("A1", -300),
                new LinearPosition("A2", 200),
                new LinearPosition("A3", 150),
                new LinearPosition("A4", 250),
                new EuropeanOption("SOLD_PUT", "A0", OptionType.PUT, -5, 95, 0.25, 0.3),
                new EuropeanOption("BOUGHT_CALL", "A2", OptionType.CALL, 3, 52, 10.0 / 252, 0.4)),
            new Market(Map.of("A0", 100.0, "A2", 50.0), 0.02)));
  }

  private static SimulationJob goldenJob(Portfolio portfolio) {
    double[][] correlation = new double[5][5];
    for (int i = 0; i < 5; i++) {
      for (int j = 0; j < 5; j++) {
        correlation[i][j] = i == j ? 1 : Math.scalb(1.0, -Math.abs(i - j) - 1);
      }
    }
    GbmModel model =
        new GbmModel(
            TestAssets.names(5),
            new double[] {0.05, 0.02, 0.08, 0.03, 0.06},
            new double[] {0.2, 0.15, 0.35, 0.1, 0.25},
            correlation);
    return new SimulationJob(model, portfolio, 10.0 / 252, 0.99, 20260101, 20_000, 768);
  }
}
