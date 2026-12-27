package io.github.ttha53777.montecore.engine.simulation;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Random;
import org.junit.jupiter.api.Test;

class LeastSquaresTest {

  /** By hand: the line closest to (1, 1), (2, 2), and (3, 2) is 2/3 + x/2. */
  @Test
  void matchesALineFittedByHand() {
    double[][] terms = {{1, 1, 1}, {1, 2, 3}};

    assertArrayEquals(
        new double[] {2.0 / 3, 0.5}, LeastSquares.fit(terms, new double[] {1, 2, 2}), 1e-14);
  }

  @Test
  void findsTheCoefficientsThatMadeTheValues() {
    Random random = new Random(1);
    double[] expected = {3, -2, 0.5, 1e-3};
    double[][] terms = new double[4][100];
    double[] values = new double[100];
    for (int i = 0; i < 100; i++) {
      double x = random.nextGaussian();
      double[] row = {1, x, x * x, 1000 * random.nextGaussian()};
      for (int j = 0; j < 4; j++) {
        terms[j][i] = row[j];
        values[i] += expected[j] * row[j];
      }
    }

    assertArrayEquals(expected, LeastSquares.fit(terms, values), 1e-12);
  }

  /** The third term is the sum of the others, the fourth repeats the second, and the last is 0. */
  @Test
  void ignoresTermsThatOthersDetermine() {
    double[][] terms = {{1, 1, 1}, {0.1, 0.2, 0.3}, {1.1, 1.2, 1.3}, {0.1, 0.2, 0.3}, {0, 0, 0}};

    double[] coefficients = LeastSquares.fit(terms, new double[] {5.1, 5.2, 5.3});

    assertArrayEquals(new double[] {5, 1, 0, 0, 0}, coefficients, 1e-12);
    assertEquals(0, coefficients[2]);
  }
}
