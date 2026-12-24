package io.github.ttha53777.montecore.protocol;

import java.util.List;

/**
 * Converts correlation matrices to and from a list.
 *
 * <p>Only the entries below the diagonal are sent, row by row, because the engine accepts only
 * symmetric matrices with a unit diagonal. That halves the size of large jobs.
 */
final class CorrelationCodec {

  private CorrelationCodec() {}

  /** One entry of a correlation matrix. */
  @FunctionalInterface
  interface Correlation {
    double get(int row, int column);
  }

  /** Receives the entries to send. */
  @FunctionalInterface
  interface Sink {
    void add(double correlation);
  }

  static void encode(int size, Correlation correlation, Sink sink) {
    for (int row = 1; row < size; row++) {
      for (int column = 0; column < row; column++) {
        sink.add(correlation.get(row, column));
      }
    }
  }

  static double[][] decode(int size, List<Double> entries) {
    long expected = (long) size * (size - 1) / 2;
    if (entries.size() != expected) {
      throw new IllegalArgumentException(
          size + " assets need " + expected + " correlations: " + entries.size());
    }
    double[][] matrix = new double[size][size];
    int next = 0;
    for (int row = 0; row < size; row++) {
      matrix[row][row] = 1;
      for (int column = 0; column < row; column++) {
        matrix[row][column] = entries.get(next++);
        matrix[column][row] = matrix[row][column];
      }
    }
    return matrix;
  }
}
