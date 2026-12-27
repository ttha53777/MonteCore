package io.github.ttha53777.montecore.engine.simulation;

/** Fits a linear combination of terms to observed values. */
final class LeastSquares {

  /**
   * A term is redundant if removing what earlier terms explain leaves less than this fraction of
   * it. What is left is then mostly rounding error.
   */
  private static final double REDUNDANT = 1e-8;

  private LeastSquares() {}

  /**
   * Returns the coefficient of each term that minimizes the sum of squared errors. Terms that
   * earlier ones already determine get a coefficient of zero.
   *
   * <p>Uses the modified Gram-Schmidt method, on one thread and in a fixed order, so the result is
   * bit-identical everywhere.
   *
   * @param terms the value of each term, by term and then observation; overwritten
   * @param values the observed values; overwritten
   */
  static double[] fit(double[][] terms, double[] values) {
    int count = terms.length;
    // Entry [j][k] is how much of the direction found from term j is in term k.
    double[][] triangle = new double[count][count];
    double[] projections = new double[count];
    double[] originalNorms = new double[count];
    for (int j = 0; j < count; j++) {
      originalNorms[j] = norm(terms[j]);
    }
    for (int j = 0; j < count; j++) {
      double[] direction = terms[j];
      double norm = norm(direction);
      if (!(norm > REDUNDANT * originalNorms[j])) {
        continue; // Leaves triangle[j][j] at zero.
      }
      for (int i = 0; i < direction.length; i++) {
        direction[i] /= norm;
      }
      triangle[j][j] = norm;
      for (int k = j + 1; k < count; k++) {
        triangle[j][k] = removeComponent(direction, terms[k]);
      }
      projections[j] = removeComponent(direction, values);
    }

    double[] coefficients = new double[count];
    for (int j = count - 1; j >= 0; j--) {
      if (triangle[j][j] == 0) {
        continue;
      }
      double remainder = projections[j];
      for (int k = j + 1; k < count; k++) {
        remainder -= triangle[j][k] * coefficients[k];
      }
      coefficients[j] = remainder / triangle[j][j];
    }
    return coefficients;
  }

  private static double norm(double[] vector) {
    return Math.sqrt(dot(vector, vector));
  }

  private static double dot(double[] first, double[] second) {
    double sum = 0;
    for (int i = 0; i < first.length; i++) {
      sum += first[i] * second[i];
    }
    return sum;
  }

  /** Subtracts the part of {@code vector} along {@code direction}, and returns its length. */
  private static double removeComponent(double[] direction, double[] vector) {
    double length = dot(direction, vector);
    for (int i = 0; i < vector.length; i++) {
      vector[i] -= length * direction[i];
    }
    return length;
  }
}
