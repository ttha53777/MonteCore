package io.github.ttha53777.montecore.engine.portfolio;

import java.util.List;

/** Positions in one currency, held unchanged while risk is measured. */
public final class Portfolio {

  private final List<String> assets;
  private final double[] marketValues;

  /** Creates a portfolio with at most one position in each asset. */
  public Portfolio(List<Position> positions) {
    this.assets = AssetNames.copyOf(positions.stream().map(Position::asset).toList());
    this.marketValues = positions.stream().mapToDouble(Position::marketValue).toArray();
  }

  /** Returns the asset names, in the order the positions were given. */
  public List<String> assets() {
    return assets;
  }

  /** Returns the number of positions. */
  public int size() {
    return marketValues.length;
  }

  /** Returns a position's market value, which is negative if it is short. */
  public double marketValue(int position) {
    return marketValues[position];
  }
}
