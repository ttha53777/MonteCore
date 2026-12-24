package io.github.ttha53777.montecore.engine.portfolio;

import io.github.ttha53777.montecore.engine.pricing.OptionType;
import io.github.ttha53777.montecore.engine.pricing.WorstOfPricer;
import io.github.ttha53777.montecore.engine.random.Cholesky;
import java.util.Arrays;
import java.util.List;

/**
 * An option on whichever of several assets has performed worst, exercised only at expiry.
 *
 * <p>An asset's performance is its price divided by its reference price. For each unit of notional,
 * a put pays the amount by which the worst performance is below the strike, and a call the amount
 * by which it is above.
 */
public final class WorstOfOption implements Position {

  private final String name;
  private final OptionType type;
  private final double notional;
  private final double strike;
  private final double yearsToExpiry;
  private final List<Underlying> underlyings;
  private final List<String> assets;
  private final double[][] correlation;
  private final Cholesky factor;

  /**
   * Creates a position.
   *
   * @param notional amount that performance is multiplied by, in the portfolio's currency; negative
   *     if the option was sold
   * @param strike performance at which the option starts to pay, for example 0.9 for 90%
   * @param yearsToExpiry time from now to expiry
   * @param correlation correlations used to value the option, in the order of {@code underlyings}
   */
  public WorstOfOption(
      String name,
      OptionType type,
      double notional,
      double strike,
      double yearsToExpiry,
      List<Underlying> underlyings,
      double[][] correlation) {
    if (!Double.isFinite(notional)) {
      throw new IllegalArgumentException("Notional of " + name + " must be finite: " + notional);
    }
    Checks.requirePositive(strike, "Strike", name);
    Checks.requirePositive(yearsToExpiry, "Time to expiry", name);
    this.name = name;
    this.type = type;
    this.notional = notional;
    this.strike = strike;
    this.yearsToExpiry = yearsToExpiry;
    this.underlyings = List.copyOf(underlyings);
    this.assets = Names.copyOf(underlyings.stream().map(Underlying::asset).toList(), "asset");
    if (correlation.length != assets.size()) {
      throw new IllegalArgumentException(
          "Correlations of "
              + name
              + " must cover all "
              + assets.size()
              + " assets: "
              + correlation.length);
    }
    this.correlation = Arrays.stream(correlation).map(double[]::clone).toArray(double[][]::new);
    this.factor = Cholesky.ofCorrelation(this.correlation);
  }

  @Override
  public String name() {
    return name;
  }

  @Override
  public List<String> assets() {
    return assets;
  }

  /** Returns whether the option is a call or a put. */
  public OptionType type() {
    return type;
  }

  /** Returns the performance at which the option starts to pay. */
  public double strike() {
    return strike;
  }

  /** Returns the correlation used to value the option, by position in {@link #underlyings()}. */
  public double correlation(int first, int second) {
    return correlation[first][second];
  }

  /** Returns the amount that performance is multiplied by. */
  public double notional() {
    return notional;
  }

  /** Returns the time from now to expiry. */
  public double yearsToExpiry() {
    return yearsToExpiry;
  }

  /** Returns the assets with their terms. */
  public List<Underlying> underlyings() {
    return underlyings;
  }

  /** Creates a pricer for one unit of notional. */
  WorstOfPricer pricer(PricingSettings settings, long stream) {
    double[] volatilities =
        underlyings.stream().mapToDouble(Underlying::impliedVolatility).toArray();
    return new WorstOfPricer(
        type, strike, volatilities, factor, settings.paths(), settings.seed(), stream);
  }
}
