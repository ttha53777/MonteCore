package io.github.ttha53777.montecore.engine.simulation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import io.github.ttha53777.montecore.engine.TestAssets;
import io.github.ttha53777.montecore.engine.portfolio.Portfolio;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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

  @ParameterizedTest
  @ValueSource(ints = {1, 2, 8})
  void matchesTheGoldenResultWithAnyThreadCount(int threads) throws InterruptedException {
    SimulationResult result = LocalRunner.run(goldenJob(), threads);

    assertEquals(GOLDEN, result.risk());
    assertEquals(GOLDEN_CONTRIBUTIONS, result.contributions());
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
    Portfolio portfolio = TestAssets.portfolio(500, -300, 200, 150, 250);
    return new SimulationJob(model, portfolio, 10.0 / 252, 0.99, 20260101, 20_000, 768);
  }
}
