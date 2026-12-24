package io.github.ttha53777.montecore.engine.portfolio;

/** Linear positions, held unchanged while risk is measured. */
public final class Portfolio {

  private final double[] marketValues;

  /**
   * Creates a portfolio from the current market value of each position, in one currency. Models and
   * scenarios identify assets by their position in this order. Short positions are negative.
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

  /** Returns the market value of a position, which is negative if it is short. */
  public double marketValue(int asset) {
    return marketValues[asset];
  }
}
