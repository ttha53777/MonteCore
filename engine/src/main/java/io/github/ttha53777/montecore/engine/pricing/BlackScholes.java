package io.github.ttha53777.montecore.engine.pricing;

import io.github.ttha53777.montecore.engine.random.NormalDistribution;

/**
 * Values European options with the Black-Scholes formula, for assets that pay no dividends.
 *
 * <p>Arguments are not validated, because this is called for every option on every path. Prices may
 * be zero, and so may the time to expiry. The strike and volatility must be positive.
 */
public final class BlackScholes {

  private BlackScholes() {}

  /**
   * Returns the value of an option on one unit of the asset.
   *
   * @param years time to expiry; at zero, the value is what the option pays
   * @param volatility annual volatility, for example 0.2 for 20%
   * @param rate annual, continuously compounded risk-free rate
   */
  public static double value(
      OptionType type, double price, double strike, double years, double volatility, double rate) {
    if (years == 0) {
      return Math.max(type == OptionType.CALL ? price - strike : strike - price, 0);
    }
    double deviation = volatility * Math.sqrt(years);
    double d1 = d1(price, strike, years, volatility, rate);
    double d2 = d1 - deviation;
    double discountedStrike = strike * StrictMath.exp(-rate * years);
    return type == OptionType.CALL
        ? price * NormalDistribution.cdf(d1) - discountedStrike * NormalDistribution.cdf(d2)
        : discountedStrike * NormalDistribution.cdf(-d2) - price * NormalDistribution.cdf(-d1);
  }

  /**
   * Returns the option's delta: the units of the asset whose value would change by the same amount
   * for a small price move. It is positive for a call and negative for a put.
   */
  public static double delta(
      OptionType type, double price, double strike, double years, double volatility, double rate) {
    if (years == 0) {
      boolean pays = type == OptionType.CALL ? price > strike : price < strike;
      return !pays ? 0 : type == OptionType.CALL ? 1 : -1;
    }
    double d1 = d1(price, strike, years, volatility, rate);
    return type == OptionType.CALL ? NormalDistribution.cdf(d1) : -NormalDistribution.cdf(-d1);
  }

  private static double d1(
      double price, double strike, double years, double volatility, double rate) {
    double drift = (rate + 0.5 * volatility * volatility) * years;
    return (StrictMath.log(price / strike) + drift) / (volatility * Math.sqrt(years));
  }
}
