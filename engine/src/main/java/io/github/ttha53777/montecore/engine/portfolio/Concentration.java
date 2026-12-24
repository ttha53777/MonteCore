package io.github.ttha53777.montecore.engine.portfolio;

/**
 * How unevenly a portfolio is spread over its assets, ignoring how the assets move together. See
 * risk contributions in the {@code simulation} package to find risk that is concentrated even
 * though the portfolio looks spread out.
 *
 * <p>Weights are based on each asset's total {@link Portfolio#assetExposures exposure}, so an
 * option counts as the holding it currently behaves like, and offsets other positions in the same
 * asset. A net short exposure counts as much as a long one. Exposure describes small price moves
 * only: a portfolio can have none and still lose heavily in a large move.
 *
 * @param herfindahlIndex sum of squared weights, from {@code 1 / assets} when evenly spread to 1
 *     when everything is in one asset
 * @param effectiveAssets number of equal exposures that would give the same index
 * @param largestWeight weight of the largest exposure
 */
public record Concentration(double herfindahlIndex, double effectiveAssets, double largestWeight) {

  /**
   * Measures a portfolio.
   *
   * @throws IllegalArgumentException if no asset has any exposure, because weights are then
   *     undefined
   */
  public static Concentration of(Portfolio portfolio) {
    double[] exposures = portfolio.assetExposures();
    double largest = 0;
    for (double exposure : exposures) {
      largest = Math.max(largest, Math.abs(exposure));
    }
    if (largest == 0) {
      throw new IllegalArgumentException("Portfolio has no exposure to any asset");
    }
    // Dividing by the largest first means that extreme values cannot overflow.
    double sum = 0;
    double squares = 0;
    for (double exposure : exposures) {
      double relative = Math.abs(exposure) / largest;
      sum += relative;
      squares += relative * relative;
    }
    return new Concentration(squares / (sum * sum), sum * sum / squares, 1 / sum);
  }
}
