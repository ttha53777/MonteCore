package io.github.ttha53777.montecore.engine.random;

import java.util.Arrays;

/** Lower-triangular factor of a correlation matrix, used to correlate independent normals. */
public final class Cholesky {

  /**
   * Pivots up to this size count as zero. Rounding makes the zero pivots of a singular matrix come
   * out slightly positive or negative.
   */
  private static final double ZERO_PIVOT = 1e-12;

  /**
   * The largest error in a correlation that treating a pivot as zero may cause. In a valid matrix
   * it cannot exceed the square root of the pivot, so anything larger means that the matrix is
   * invalid.
   */
  private static final double MAX_CORRELATION_ERROR = 1e-6;

  /** Entry {@code [c][i]} is the factor's entry at row {@code c + i}, column {@code c}. */
  private final double[][] columns;

  private Cholesky(double[][] columns) {
    this.columns = columns;
  }

  /**
   * Factors a correlation matrix, which may be singular. Matrices estimated from fewer periods than
   * assets always are, and so is any matrix with perfectly correlated assets.
   *
   * @throws IllegalArgumentException if the matrix is not square and symmetric with a unit
   *     diagonal, or if no set of assets could have these correlations
   */
  public static Cholesky ofCorrelation(double[][] matrix) {
    validate(matrix);
    int size = matrix.length;
    double[][] lower = new double[size][];
    for (int row = 0; row < size; row++) {
      lower[row] = new double[row + 1];
      for (int column = 0; column <= row; column++) {
        double remainder = matrix[row][column];
        for (int k = 0; k < column; k++) {
          remainder -= lower[row][k] * lower[column][k];
        }
        if (column == row && remainder > ZERO_PIVOT) {
          lower[row][row] = Math.sqrt(remainder);
        } else if (column < row && lower[column][column] > 0) {
          lower[row][column] = remainder / lower[column][column];
        } else if (Math.abs(remainder) > MAX_CORRELATION_ERROR) {
          throw new IllegalArgumentException(
              "Correlations are inconsistent: no assets could have the correlations given for the"
                  + " first "
                  + (row + 1));
        }
        // Otherwise the entry stays zero: earlier assets fully determine this one.
      }
    }
    return new Cholesky(toColumns(lower));
  }

  private static void validate(double[][] matrix) {
    for (int row = 0; row < matrix.length; row++) {
      if (matrix[row].length != matrix.length) {
        throw new IllegalArgumentException(
            "Correlation matrix must be square: row "
                + row
                + " has "
                + matrix[row].length
                + " entries, expected "
                + matrix.length);
      }
    }
    for (int row = 0; row < matrix.length; row++) {
      if (matrix[row][row] != 1) {
        throw new IllegalArgumentException(
            "Correlation of asset " + row + " with itself must be 1: " + matrix[row][row]);
      }
      for (int column = 0; column < row; column++) {
        double value = matrix[row][column];
        if (!(Math.abs(value) <= 1)) {
          throw new IllegalArgumentException(
              "Correlation of assets "
                  + row
                  + " and "
                  + column
                  + " must be between -1 and 1: "
                  + value);
        }
        if (value != matrix[column][row]) {
          throw new IllegalArgumentException(
              "Correlation matrix must be symmetric: entries for assets "
                  + row
                  + " and "
                  + column
                  + " differ");
        }
      }
    }
  }

  private static double[][] toColumns(double[][] lower) {
    double[][] columns = new double[lower.length][];
    for (int column = 0; column < columns.length; column++) {
      columns[column] = new double[lower.length - column];
      for (int i = 0; i < columns[column].length; i++) {
        columns[column][i] = lower[column + i][column];
      }
    }
    return columns;
  }

  /**
   * Turns independent standard normals into correlated ones.
   *
   * <p>Works a column at a time, which the JVM can vectorize. Each output still adds its terms in
   * column order, so the result is bit-identical to multiplying row by row.
   */
  public void correlate(double[] independent, double[] correlated) {
    Arrays.fill(correlated, 0);
    for (int column = 0; column < columns.length; column++) {
      double[] factors = columns[column];
      double normal = independent[column];
      for (int i = 0; i < factors.length; i++) {
        correlated[column + i] += factors[i] * normal;
      }
    }
  }
}
