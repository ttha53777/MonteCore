package io.github.ttha53777.montecore.engine.portfolio;

/**
 * A holding whose value moves in proportion to the asset's price.
 *
 * @param marketValue current value in the portfolio's currency; negative for a short position
 */
public record Position(String asset, double marketValue) {

  /** Validates the position. */
  public Position {
    if (!Double.isFinite(marketValue)) {
      throw new IllegalArgumentException(
          "Market value of " + asset + " must be finite: " + marketValue);
    }
  }
}
