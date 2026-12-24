package io.github.ttha53777.montecore.engine.portfolio;

/**
 * One of the assets that a {@link WorstOfOption} depends on.
 *
 * @param referencePrice price that the asset's performance is measured from, usually its price when
 *     the option was agreed
 * @param impliedVolatility annual volatility used to value the option, for example 0.2 for 20%
 */
public record Underlying(String asset, double referencePrice, double impliedVolatility) {

  /** Validates the values. */
  public Underlying {
    Checks.requirePositive(referencePrice, "Reference price", asset);
    Checks.requirePositive(impliedVolatility, "Implied volatility", asset);
  }
}
