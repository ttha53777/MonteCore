package io.github.ttha53777.montecore.engine.portfolio;

import io.github.ttha53777.montecore.engine.pricing.OptionType;

/**
 * A holding of options that can be exercised only at expiry.
 *
 * @param quantity units of the asset covered, which is contracts times contract size; negative if
 *     the options were sold
 * @param strike price at which the asset can be bought or sold
 * @param yearsToExpiry time from now to expiry
 * @param impliedVolatility annual volatility implied by the option's current market price, for
 *     example 0.2 for 20%
 */
public record EuropeanOption(
    String name,
    String asset,
    OptionType type,
    double quantity,
    double strike,
    double yearsToExpiry,
    double impliedVolatility)
    implements Position {

  /** Validates the position. */
  public EuropeanOption {
    if (!Double.isFinite(quantity)) {
      throw new IllegalArgumentException("Quantity of " + name + " must be finite: " + quantity);
    }
    requirePositive(strike, "Strike", name);
    requirePositive(yearsToExpiry, "Time to expiry", name);
    requirePositive(impliedVolatility, "Implied volatility", name);
  }

  private static void requirePositive(double value, String description, String name) {
    if (!(value > 0 && Double.isFinite(value))) {
      throw new IllegalArgumentException(
          description + " of " + name + " must be positive and finite: " + value);
    }
  }
}
