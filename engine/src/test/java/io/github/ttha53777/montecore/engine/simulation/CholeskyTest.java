package io.github.ttha53777.montecore.engine.simulation;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CholeskyTest {

  /** Worked by hand: the factor is {{1, 0, 0}, {0.6, 0.8, 0}, {0, 0.6, 0.8}}. */
  @Test
  void correlatesUsingTheLowerFactor() {
    Cholesky cholesky =
        Cholesky.ofCorrelation(new double[][] {{1, 0.6, 0}, {0.6, 1, 0.48}, {0, 0.48, 1}});
    double[] values = new double[3];

    cholesky.correlate(new double[] {1, 10, 100}, values);

    assertArrayEquals(new double[] {1, 8.6, 86}, values, 1e-13);
  }

  @Test
  void rejectsInvalidMatrices() {
    assertRejected("square", new double[][] {{1, 0}, {0}});
    assertRejected("itself", new double[][] {{2}});
    assertRejected("between -1 and 1", new double[][] {{1, 1.5}, {1.5, 1}});
    assertRejected("between -1 and 1", new double[][] {{1, Double.NaN}, {Double.NaN, 1}});
    assertRejected("symmetric", new double[][] {{1, 0.5}, {0.4, 1}});
  }

  @Test
  void rejectsMatricesThatAreNotPositiveDefinite() {
    assertRejected("positive definite", new double[][] {{1, 1}, {1, 1}});
    // A moves with B and with C, but B and C move in opposite directions.
    assertRejected(
        "positive definite", new double[][] {{1, 0.9, 0.9}, {0.9, 1, -0.9}, {0.9, -0.9, 1}});
  }

  private static void assertRejected(String reason, double[][] matrix) {
    String message =
        assertThrows(IllegalArgumentException.class, () -> Cholesky.ofCorrelation(matrix))
            .getMessage();
    assertTrue(message.contains(reason), message);
  }
}
