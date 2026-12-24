package io.github.ttha53777.montecore.engine.montecarlo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class RiskAggregatorTest {

  /**
   * The losses are 1 to 105 at 90% confidence, so the tail is 10.5 paths: 96 to 105 in full, and
   * half of 95. Expected shortfall is (1005 + 47.5) / 10.5.
   */
  @Test
  void computesMeasuresFromKnownLosses() {
    SimulationJob job = job(105, 60);
    RiskAggregator aggregator = new RiskAggregator(job);
    aggregator.add(new BlockResult(1, losses(1, 45)));
    aggregator.add(new BlockResult(0, losses(46, 105)));

    RiskReport report = aggregator.report();

    // Margin: 1.96 * sqrt(105 * 0.1 * 0.9) = 6.03 ranks, giving ranks 4 and 18.
    assertEquals(95, report.valueAtRisk());
    assertEquals(88, report.valueAtRiskLower());
    assertEquals(102, report.valueAtRiskUpper());
    assertEquals(1052.5 / 10.5, report.expectedShortfall(), 1e-12);
  }

  @Test
  void refusesToReportUntilEveryBlockIsAdded() {
    SimulationJob job = job(105, 60);
    RiskAggregator aggregator = new RiskAggregator(job);
    aggregator.add(BlockSimulator.simulate(job, 1));

    assertThrows(IllegalStateException.class, aggregator::report);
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
    GbmModel model = new GbmModel(new double[] {0}, new double[] {0.2}, new double[][] {{1}});
    return new SimulationJob(model, new Portfolio(100), 1, 0.9, 1, paths, blockSize);
  }

  private static double[] losses(int first, int last) {
    return IntStream.rangeClosed(first, last).asDoubleStream().toArray();
  }
}
