package io.github.ttha53777.montecore.engine.simulation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.ttha53777.montecore.engine.TestAssets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RiskAggregatorTest {

  /**
   * The losses are 1 to 105 at 90% confidence, so the tail is 10.5 paths: 96 to 105 in full, and
   * half of 95. Expected shortfall is (1005 + 47.5) / 10.5.
   */
  @Test
  void computesMeasuresFromKnownLosses() {
    SimulationJob job = job(105, 60);
    RiskAggregator aggregator = new RiskAggregator(job);
    aggregator.add(block(1, 60, losses(1, 45)));
    aggregator.add(block(0, 0, losses(46, 105)));

    RiskReport report = aggregator.result().risk();

    // Margin: 1.96 * sqrt(105 * 0.1 * 0.9) = 6.03 ranks, giving ranks 4 and 18.
    assertEquals(95, report.valueAtRisk());
    assertEquals(88, report.valueAtRiskLower());
    assertEquals(102, report.valueAtRiskUpper());
    assertEquals(1052.5 / 10.5, report.expectedShortfall(), 1e-12);
  }

  /**
   * Uses many repeated values and both signed zeros, so that a mistake in discarding losses, or in
   * handling ties, changes the result.
   */
  @ParameterizedTest
  @ValueSource(ints = {1, 7, 100, 5000})
  void keepsTheSameLossesAsSortingThemAll(int blockSize) {
    SimulationJob job = job(5000, blockSize);
    Random random = new Random(1);
    double[] values = {-1, -0.0, 0.0, 1};
    double[] all =
        random.ints(5000, 0, 1000).mapToDouble(i -> i < 800 ? -2 : values[i % 4]).toArray();
    List<BlockResult> blocks = new ArrayList<>();
    for (int block = 0; block < job.blockCount(); block++) {
      int first = block * blockSize;
      double[] losses = Arrays.copyOfRange(all, first, Math.min(all.length, first + blockSize));
      blocks.add(block(block, first, losses));
    }
    Arrays.sort(all);

    for (int order = 0; order < 20; order++) {
      Collections.shuffle(blocks, random);
      RiskAggregator aggregator = new RiskAggregator(job);
      blocks.forEach(aggregator::add);
      RiskReport report = aggregator.result().risk();

      TailRanks ranks = job.tailRanks();
      // assertEquals distinguishes 0.0 from -0.0.
      assertEquals(all[all.length - ranks.valueAtRisk()], report.valueAtRisk());
      assertEquals(all[all.length - ranks.lower()], report.valueAtRiskLower());
      assertEquals(all[all.length - ranks.upper()], report.valueAtRiskUpper());
      assertEquals(
          Arrays.stream(all, all.length - 500, all.length).sum() / 500, report.expectedShortfall());
    }
  }

  @Test
  void refusesToReportUntilEveryBlockIsAdded() {
    SimulationJob job = job(105, 60);
    RiskAggregator aggregator = new RiskAggregator(job);
    aggregator.add(BlockSimulator.simulate(job, 1));

    assertThrows(IllegalStateException.class, aggregator::result);
  }

  @Test
  void rejectsDuplicateBlocks() {
    SimulationJob job = job(105, 60);
    RiskAggregator aggregator = new RiskAggregator(job);
    BlockResult result = BlockSimulator.simulate(job, 0);
    aggregator.add(result);

    assertThrows(IllegalArgumentException.class, () -> aggregator.add(result));
  }

  private static SimulationJob job(long paths, int blockSize) {
    GbmModel model =
        new GbmModel(
            TestAssets.names(1), new double[] {0}, new double[] {0.2}, new double[][] {{1}});
    return new SimulationJob(model, TestAssets.portfolio(100), 1, 0.9, 1, paths, blockSize);
  }

  private static BlockResult block(int block, long firstPath, double[] losses) {
    WorstPaths worst = new WorstPaths(losses.length);
    for (int i = 0; i < losses.length; i++) {
      worst.add(firstPath + i, losses[i]);
    }
    return new BlockResult(block, worst);
  }

  private static double[] losses(int first, int last) {
    return IntStream.rangeClosed(first, last).asDoubleStream().toArray();
  }
}
