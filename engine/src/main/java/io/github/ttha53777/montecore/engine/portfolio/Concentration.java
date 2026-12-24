package io.github.ttha53777.montecore.engine.portfolio;

/**
 * How unevenly a portfolio's money is spread, ignoring how its assets move together. See risk
 * contributions in the {@code montecarlo} package to find risk that is concentrated even though the
 * money is not.
 *
 * <p>Weights are shares of gross market value, so a short position counts as much as a long one.
 *
 * @param herfindahlIndex sum of squared weights, from {@code 1 / positions} when evenly spread to 1
 *     when everything is in one position
 * @param effectivePositions number of equal positions that would give the same index
 * @param largestWeight weight of the largest position
 */
public record Concentration(
    double herfindahlIndex, double effectivePositions, double largestWeight) {

  /**
   * Measures a portfolio.
   *
   * @throws IllegalArgumentException if every position is zero, because weights are then undefined
   */
  public static Concentration of(Portfolio portfolio) {
    double largest = 0;
    for (int i = 0; i < portfolio.size(); i++) {
      largest = Math.max(largest, Math.abs(portfolio.marketValue(i)));
    }
    if (largest == 0) {
      throw new IllegalArgumentException("Portfolio has no market value");
    }
    // Dividing by the largest first means that extreme values cannot overflow.
    double sum = 0;
    double squares = 0;
    for (int i = 0; i < portfolio.size(); i++) {
      double relative = Math.abs(portfolio.marketValue(i)) / largest;
      sum += relative;
      squares += relative * relative;
    }
    return new Concentration(squares / (sum * sum), sum * sum / squares, 1 / sum);
  }
}
