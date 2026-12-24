package io.github.ttha53777.montecore.engine.portfolio;

import java.util.List;

/**
 * A holding whose value moves in proportion to the asset's price, such as a stock.
 *
 * @param marketValue current value in the portfolio's currency; negative for a short position
 */
public record LinearPosition(String name, String asset, double marketValue) implements Position {

  /** Validates the position. */
  public LinearPosition {
    if (!Double.isFinite(marketValue)) {
      throw new IllegalArgumentException(
          "Market value of " + name + " must be finite: " + marketValue);
    }
  }

  /** Creates a position that is named after its asset. */
  public LinearPosition(String asset, double marketValue) {
    this(asset, asset, marketValue);
  }

  @Override
  public List<String> assets() {
    return List.of(asset);
  }
}
