package io.github.ttha53777.montecore.engine.simulation;

import io.github.ttha53777.montecore.engine.portfolio.Names;
import io.github.ttha53777.montecore.engine.random.Cholesky;
import java.util.Arrays;
import java.util.List;

/**
 * Correlated geometric Brownian motion with constant parameters.
 *
 * <p>An asset's expected growth over {@code t} years is {@code exp(drift * t)}. The model assumes
 * normally distributed log returns and so understates extreme market moves.
 */
public final class GbmModel {

  private final List<String> assets;
  private final double[] drifts;
  private final double[] volatilities;
  private final double[][] correlation;
  private final Cholesky factor;

  /**
   * Creates a model in which index {@code i} of every argument describes the same asset.
   *
   * @param drifts annual, continuously compounded expected growth rates
   * @param volatilities annual volatilities of log returns, for example 0.2 for 20%
   * @param correlation correlations of log returns; may be singular, but must be consistent
   */
  public GbmModel(
      List<String> assets, double[] drifts, double[] volatilities, double[][] correlation) {
    this.assets = Names.copyOf(assets, "asset");
    int count = assets.size();
    if (drifts.length != count || volatilities.length != count || correlation.length != count) {
      throw new IllegalArgumentException(
          "Drifts, volatilities, and correlations must cover all "
              + count
              + " assets: "
              + drifts.length
              + ", "
              + volatilities.length
              + ", "
              + correlation.length);
    }
    for (int i = 0; i < count; i++) {
      if (!Double.isFinite(drifts[i])) {
        throw new IllegalArgumentException(
            "Drift of " + assets.get(i) + " must be finite: " + drifts[i]);
      }
      if (!(volatilities[i] >= 0 && Double.isFinite(volatilities[i]))) {
        throw new IllegalArgumentException(
            "Volatility of "
                + assets.get(i)
                + " must be finite and not negative: "
                + volatilities[i]);
      }
    }
    this.drifts = drifts.clone();
    this.volatilities = volatilities.clone();
    this.correlation = Arrays.stream(correlation).map(double[]::clone).toArray(double[][]::new);
    this.factor = Cholesky.ofCorrelation(this.correlation);
  }

  /** Returns the asset names, in the order of the model's parameters. */
  public List<String> assets() {
    return assets;
  }

  /** Returns an asset's annual expected growth rate. */
  public double drift(int asset) {
    return drifts[asset];
  }

  /** Returns an asset's annual volatility. */
  public double volatility(int asset) {
    return volatilities[asset];
  }

  /** Returns the correlation of two assets' log returns. */
  public double correlation(int first, int second) {
    return correlation[first][second];
  }

  /** Returns each asset's mean log return over the horizon. */
  double[] meanLogReturns(double years) {
    double[] means = new double[drifts.length];
    for (int i = 0; i < means.length; i++) {
      means[i] = (drifts[i] - 0.5 * volatilities[i] * volatilities[i]) * years;
    }
    return means;
  }

  /** Returns the standard deviation of each asset's log return over the horizon. */
  double[] logReturnDeviations(double years) {
    double[] deviations = new double[volatilities.length];
    for (int i = 0; i < deviations.length; i++) {
      deviations[i] = volatilities[i] * Math.sqrt(years);
    }
    return deviations;
  }

  Cholesky factor() {
    return factor;
  }
}
