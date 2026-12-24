package io.github.ttha53777.montecore.engine.montecarlo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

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

  @ParameterizedTest
  @ValueSource(ints = {1, 2, 8})
  void matchesTheGoldenResultWithAnyThreadCount(int threads) throws InterruptedException {
    assertEquals(GOLDEN, LocalRunner.run(goldenJob(), threads));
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

    assertEquals(GOLDEN, aggregator.report());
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

    assertNotEquals(GOLDEN, LocalRunner.run(reseeded, 1));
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
            new double[] {0.05, 0.02, 0.08, 0.03, 0.06},
            new double[] {0.2, 0.15, 0.35, 0.1, 0.25},
            correlation);
    Portfolio portfolio = new Portfolio(500, -300, 200, 150, 250);
    return new SimulationJob(model, portfolio, 10.0 / 252, 0.99, 20260101, 20_000, 768);
  }
}
