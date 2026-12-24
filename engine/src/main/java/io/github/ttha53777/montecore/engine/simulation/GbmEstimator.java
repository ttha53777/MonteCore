package io.github.ttha53777.montecore.engine.simulation;

import io.github.ttha53777.montecore.engine.market.PriceHistory;

/** Estimates a {@link GbmModel} from past prices. */
public final class GbmEstimator {

  private GbmEstimator() {}

  /**
   * Estimates volatilities and correlations from log returns, giving every period equal weight.
   *
   * <p>Expected growth is set to zero, not estimated. Even years of prices say very little about
   * it: for an asset with a volatility of 30%, five years give a standard error of 13% a year.
   *
   * <p>Correlations are not shrunk towards a target. Shrinkage helps when choosing a portfolio, but
   * it biases the measured risk of a given one.
   *
   * <p>With few periods the estimates are poor, and the sampling error in a {@link RiskReport} does
   * not include that. The standard error of a volatility is at least its value divided by {@code
   * sqrt(2 * periods)}.
   *
   * @param history prices for exactly the assets the model should have, in the same order; use
   *     {@link PriceHistory#select} to choose them
   * @param periodsPerYear how many price intervals make a year, for example 252 for daily prices
   * @throws IllegalArgumentException if the history has fewer than two periods
   */
  public static GbmModel estimate(PriceHistory history, double periodsPerYear) {
    if (!(periodsPerYear > 0 && Double.isFinite(periodsPerYear))) {
      throw new IllegalArgumentException("Periods per year must be positive: " + periodsPerYear);
    }
    int periods = history.dates().size() - 1;
    if (periods < 2) {
      throw new IllegalArgumentException("At least three dates are needed to estimate volatility");
    }
    int assets = history.assets().size();
    double[] volatilities = new double[assets];
    double[][] standardized = new double[assets][];
    for (int asset = 0; asset < assets; asset++) {
      double[] deviations = logReturnDeviations(history, asset, periods);
      double squares = dot(deviations, deviations);
      volatilities[asset] = Math.sqrt(squares / (periods - 1) * periodsPerYear);
      double length = Math.sqrt(squares);
      for (int period = 0; period < periods; period++) {
        // An asset whose price never moves is unrelated to the others.
        deviations[period] = length > 0 ? deviations[period] / length : 0;
      }
      standardized[asset] = deviations;
    }

    double[][] correlation = new double[assets][assets];
    for (int row = 0; row < assets; row++) {
      correlation[row][row] = 1;
      for (int column = 0; column < row; column++) {
        // Rounding can take a perfect correlation just past 1.
        double value = Math.clamp(dot(standardized[row], standardized[column]), -1.0, 1.0);
        correlation[row][column] = value;
        correlation[column][row] = value;
      }
    }
    return new GbmModel(history.assets(), new double[assets], volatilities, correlation);
  }

  /** Returns each period's log return minus the mean log return. */
  private static double[] logReturnDeviations(PriceHistory history, int asset, int periods) {
    double[] values = new double[periods];
    double sum = 0;
    for (int period = 0; period < periods; period++) {
      double growth = history.price(period + 1, asset) / history.price(period, asset);
      values[period] = StrictMath.log(growth);
      sum += values[period];
    }
    double mean = sum / periods;
    for (int period = 0; period < periods; period++) {
      values[period] -= mean;
    }
    return values;
  }

  private static double dot(double[] a, double[] b) {
    double sum = 0;
    for (int i = 0; i < a.length; i++) {
      sum += a[i] * b[i];
    }
    return sum;
  }
}
