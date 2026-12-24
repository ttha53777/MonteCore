package io.github.ttha53777.montecore.engine.simulation;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Random;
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
  void rejectsInconsistentCorrelations() {
    // A moves with B and with C, but B and C move in opposite directions.
    assertRejected("inconsistent", new double[][] {{1, 0.9, 0.9}, {0.9, 1, -0.9}, {0.9, -0.9, 1}});
    // A and B are identical, but C is related to them differently.
    assertRejected("inconsistent", new double[][] {{1, 1, 0.5}, {1, 1, 0.2}, {0.5, 0.2, 1}});
  }

  @Test
  void acceptsPerfectlyCorrelatedAssets() {
    Cholesky cholesky =
        Cholesky.ofCorrelation(new double[][] {{1, 1, -1}, {1, 1, -1}, {-1, -1, 1}});
    double[] values = new double[3];

    cholesky.correlate(new double[] {2, 10, 100}, values);

    assertArrayEquals(new double[] {2, 2, -2}, values);
  }

  /**
   * The first two assets are identical except for rounding, so the second pivot is about 2e-16.
   * Dividing by its square root would turn a difference of 5e-7 into a factor of more than 30, and
   * the matrix would look inconsistent.
   */
  @Test
  void ignoresPivotsThatAreOnlyRoundingError() {
    double almostOne = Math.nextDown(1.0);
    double[][] matrix = {{1, almostOne, 0.5}, {almostOne, 1, 0.5000005}, {0.5, 0.5000005, 1}};
    double[] values = new double[3];

    Cholesky.ofCorrelation(matrix).correlate(new double[] {1, 1, 0}, values);

    assertArrayEquals(new double[] {1, 1, 0.5}, values, 1e-6);
  }

  /** With 20 periods and 50 assets, the matrix has rank 19. The factor must still reproduce it. */
  @Test
  void reproducesMatricesEstimatedFromFewPeriods() {
    int assets = 50;
    Random random = new Random(1);
    double[][] returns = new double[assets][];
    for (int i = 0; i < assets; i++) {
      double[] values = random.doubles(20, -1, 1).toArray();
      double mean = Arrays.stream(values).average().orElseThrow();
      double length = Math.sqrt(Arrays.stream(values).map(v -> (v - mean) * (v - mean)).sum());
      returns[i] = Arrays.stream(values).map(v -> (v - mean) / length).toArray();
    }
    double[][] matrix = new double[assets][assets];
    for (int i = 0; i < assets; i++) {
      for (int j = 0; j < assets; j++) {
        matrix[i][j] = i == j ? 1 : dot(returns[i], returns[j]);
      }
    }
    Cholesky cholesky = Cholesky.ofCorrelation(matrix);

    // Correlating the unit vectors gives the factor's columns, whose products must sum to the
    // matrix.
    double[][] product = new double[assets][assets];
    for (int column = 0; column < assets; column++) {
      double[] unit = new double[assets];
      unit[column] = 1;
      double[] factor = new double[assets];
      cholesky.correlate(unit, factor);
      for (int i = 0; i < assets; i++) {
        for (int j = 0; j < assets; j++) {
          product[i][j] += factor[i] * factor[j];
        }
      }
    }
    for (int i = 0; i < assets; i++) {
      assertArrayEquals(matrix[i], product[i], 1e-9);
    }
  }

  private static double dot(double[] a, double[] b) {
    double sum = 0;
    for (int i = 0; i < a.length; i++) {
      sum += a[i] * b[i];
    }
    return sum;
  }

  private static void assertRejected(String reason, double[][] matrix) {
    String message =
        assertThrows(IllegalArgumentException.class, () -> Cholesky.ofCorrelation(matrix))
            .getMessage();
    assertTrue(message.contains(reason), message);
  }
}
