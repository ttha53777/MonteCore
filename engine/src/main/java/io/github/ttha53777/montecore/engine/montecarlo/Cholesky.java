package io.github.ttha53777.montecore.engine.montecarlo;

/** Lower-triangular factor of a correlation matrix, used to correlate independent normals. */
final class Cholesky {

  private final double[][] lower;

  private Cholesky(double[][] lower) {
    this.lower = lower;
  }

  /**
   * Factors a correlation matrix.
   *
   * @throws IllegalArgumentException if the matrix is not square and symmetric with a unit
   *     diagonal, or is not positive definite to working precision
   */
  static Cholesky ofCorrelation(double[][] matrix) {
    validate(matrix);
    int size = matrix.length;
    double smallestPivot = size * Math.ulp(1.0);
    double[][] lower = new double[size][];
    for (int row = 0; row < size; row++) {
      lower[row] = new double[row + 1];
      for (int column = 0; column <= row; column++) {
        double remainder = matrix[row][column];
        for (int k = 0; k < column; k++) {
          remainder -= lower[row][k] * lower[column][k];
        }
        if (column < row) {
          lower[row][column] = remainder / lower[column][column];
        } else if (remainder > smallestPivot) {
          lower[row][row] = Math.sqrt(remainder);
        } else {
          throw new IllegalArgumentException(
              "Correlation matrix is not positive definite: asset "
                  + row
                  + " is determined by the assets before it, or the correlations are inconsistent");
        }
      }
    }
    return new Cholesky(lower);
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

  /** Replaces independent standard normals with correlated ones. */
  void correlate(double[] normals) {
    // Working from the last row up means each row still sees its original inputs.
    for (int row = lower.length - 1; row >= 0; row--) {
      double sum = 0;
      for (int column = 0; column <= row; column++) {
        sum += lower[row][column] * normals[column];
      }
      normals[row] = sum;
    }
  }
}
