package io.github.ttha53777.montecore.engine.montecarlo;

/** Linear positions, held unchanged over the simulation horizon. */
public final class Portfolio {

  private final double[] marketValues;

  /**
   * Creates a portfolio from the current market value of each position, in one currency and in the
   * model's asset order. Short positions are negative.
   */
  public Portfolio(double... marketValues) {
    for (int i = 0; i < marketValues.length; i++) {
      if (!Double.isFinite(marketValues[i])) {
        throw new IllegalArgumentException(
            "Market value of asset " + i + " must be finite: " + marketValues[i]);
      }
    }
    this.marketValues = marketValues.clone();
  }

  /** Returns the number of positions. */
  public int size() {
    return marketValues.length;
  }

  double marketValue(int asset) {
    return marketValues[asset];
  }
}
