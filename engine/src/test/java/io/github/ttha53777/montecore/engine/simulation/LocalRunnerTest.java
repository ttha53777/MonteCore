package io.github.ttha53777.montecore.engine.simulation;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.ttha53777.montecore.engine.TestAssets;
import org.junit.jupiter.api.Test;

class LocalRunnerTest {

  /**
   * At this drift every price overflows. The failure must reach the caller, not hang or be lost.
   */
  @Test
  void reportsFailuresFromWorkerThreads() {
    GbmModel model =
        new GbmModel(
            TestAssets.names(1), new double[] {1e6}, new double[] {0.2}, new double[][] {{1}});
    SimulationJob job =
        new SimulationJob(model, TestAssets.portfolio(100), 1, 0.99, 1, 10_000, 100);

    IllegalStateException failure =
        assertThrows(IllegalStateException.class, () -> LocalRunner.run(job, 4));

    assertInstanceOf(ArithmeticException.class, failure.getCause());
  }

  @Test
  void stopsWhenInterrupted() {
    GbmModel model =
        new GbmModel(
            TestAssets.names(1), new double[] {0}, new double[] {0.2}, new double[][] {{1}});
    // Far too many paths to finish during a test unless interruption works.
    SimulationJob job =
        new SimulationJob(model, TestAssets.portfolio(100), 1, 0.99, 1, 10_000_000_000L, 10_000);

    Thread.currentThread().interrupt();

    assertThrows(InterruptedException.class, () -> LocalRunner.run(job, 2));
  }
}
