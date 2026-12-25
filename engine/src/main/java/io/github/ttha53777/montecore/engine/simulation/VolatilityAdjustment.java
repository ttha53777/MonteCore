package io.github.ttha53777.montecore.engine.simulation;

import io.github.ttha53777.montecore.engine.market.PriceHistory;

/**
 * Scales past price changes by how volatile each asset is now, compared with how volatile it was
 * then. A fall on a calm day therefore counts for more than an equal fall in a turbulent spell.
 *
 * @see <a href="https://doi.org/10.21314/JOR.1998.001">Hull and White, "Incorporating volatility
 *     updating into the historical simulation method for value-at-risk" (1998)</a>
 */
final class VolatilityAdjustment {

  /** Periods that only serve to estimate the first variance, and are then left out. */
  static final int WARMUP = 50;

  /** Weight of the previous variance: the usual choice for daily prices. */
  private static final double DECAY = 0.94;

  /**
   * Lowest variance to assume, as a fraction of the asset's average. Otherwise the first move after
   * a long time without any, as when prices are pegged or not updated, would be scaled up without
   * limit.
   */
  private static final double FLOOR = 0.01;

  private VolatilityAdjustment() {}

  /**
   * Returns adjusted price changes as fractions, by period and then asset, for every period after
   * the first {@link #WARMUP}.
   */
  static double[][] returns(PriceHistory history) {
    int periods = history.dates().size() - 1;
    double[][] returns = new double[periods - WARMUP][history.assets().size()];
    double[] logReturns = new double[periods];
    double[] variances = new double[periods + 1];
    for (int asset = 0; asset < history.assets().size(); asset++) {
      double squares = 0;
      for (int period = 0; period < periods; period++) {
        double growth = history.price(period + 1, asset) / history.price(period, asset);
        logReturns[period] = StrictMath.log(growth);
        squares += logReturns[period] * logReturns[period];
        if (period == WARMUP - 1) {
          variances[WARMUP] = squares / WARMUP;
        }
      }
      if (squares == 0) {
        continue; // The price never changed, so the returns stay zero.
      }
      double floor = FLOOR * squares / periods;
      // variances[period] is what was expected before the period, so it does not use its return.
      for (int period = WARMUP; period < periods; period++) {
        variances[period + 1] =
            DECAY * variances[period] + (1 - DECAY) * logReturns[period] * logReturns[period];
      }
      double now = Math.max(variances[periods], floor);
      for (int period = WARMUP; period < periods; period++) {
        double scale = Math.sqrt(now / Math.max(variances[period], floor));
        returns[period - WARMUP][asset] = StrictMath.expm1(logReturns[period] * scale);
      }
    }
    return returns;
  }
}
