package io.github.ttha53777.montecore.engine.portfolio;

import java.util.Map;

/**
 * Current market conditions, which are needed to value options.
 *
 * @param prices current price of each asset, in the portfolio's currency
 * @param riskFreeRate annual, continuously compounded interest rate, used for all maturities
 */
public record Market(Map<String, Double> prices, double riskFreeRate) {

  /** Copies and validates the values. */
  public Market {
    prices = Map.copyOf(prices);
    prices.forEach((asset, price) -> {
      if (!(price > 0 && Double.isFinite(price))) {
        throw new IllegalArgumentException("Price of " + asset + " must be positive: " + price);
      }
    });
    if (!Double.isFinite(riskFreeRate)) {
      throw new IllegalArgumentException("Risk-free rate must be finite: " + riskFreeRate);
    }
  }
}
