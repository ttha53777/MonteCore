package io.github.ttha53777.montecore.engine.montecarlo;

/**
 * Correlated geometric Brownian motion with constant parameters.
 *
 * <p>An asset's expected growth over {@code t} years is {@code exp(drift * t)}. The model assumes
 * normally distributed log returns and so understates extreme market moves.
 */
public final class GbmModel {

  private final double[] drifts;
  private final double[] volatilities;
  private final Cholesky correlation;

  /**
   * Creates a model in which index {@code i} of every argument describes the same asset.
   *
   * @param drifts annual, continuously compounded expected growth rates
   * @param volatilities annual volatilities of log returns, for example 0.2 for 20%
   * @param correlation correlations of log returns; must be positive definite
   */
  public GbmModel(double[] drifts, double[] volatilities, double[][] correlation) {
    int assets = drifts.length;
    if (assets == 0) {
      throw new IllegalArgumentException("Model must have at least one asset");
    }
    if (volatilities.length != assets || correlation.length != assets) {
      throw new IllegalArgumentException(
          "Drifts, volatilities, and correlations must cover the same assets: "
              + assets
              + ", "
              + volatilities.length
              + ", "
              + correlation.length);
    }
    for (int i = 0; i < assets; i++) {
      if (!Double.isFinite(drifts[i])) {
        throw new IllegalArgumentException("Drift of asset " + i + " must be finite: " + drifts[i]);
      }
      if (!(volatilities[i] >= 0 && Double.isFinite(volatilities[i]))) {
        throw new IllegalArgumentException(
            "Volatility of asset " + i + " must be finite and not negative: " + volatilities[i]);
      }
    }
    this.drifts = drifts.clone();
    this.volatilities = volatilities.clone();
    this.correlation = Cholesky.ofCorrelation(correlation);
  }

  /** Returns the number of assets. */
  public int assetCount() {
    return drifts.length;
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

  Cholesky correlation() {
    return correlation;
  }
}
