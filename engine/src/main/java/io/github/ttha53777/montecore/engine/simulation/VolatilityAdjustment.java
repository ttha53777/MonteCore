package io.github.ttha53777.montecore.engine.simulation;

import io.github.ttha53777.montecore.engine.market.PriceHistory;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Scales past price changes by how volatile each asset is now, compared with how volatile it was
 * then. A fall on a calm day therefore counts for more than an equal fall in a turbulent spell.
 *
 * <p>A price change after a break, such as a weekend, covers several days and is usually larger.
 * Its expected variance is multiplied by how much larger such changes have been for the asset.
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

  /** Fewest changes with a break, and without, that are enough to compare the two. */
  private static final int FEWEST_TO_COMPARE = 50;

  private VolatilityAdjustment() {}

  /**
   * Returns adjusted price changes as fractions, by period and then asset, for every period after
   * the first {@link #WARMUP}.
   *
   * @param nextDate the date that the risk is measured to, after the last in the history
   */
  static double[][] returns(PriceHistory history, LocalDate nextDate) {
    int periods = history.dates().size() - 1;
    boolean[] breaks = breaks(history.dates(), nextDate);
    double[][] returns = new double[periods - WARMUP][history.assets().size()];
    double[] logReturns = new double[periods];
    double[] variances = new double[periods + 1];
    for (int asset = 0; asset < history.assets().size(); asset++) {
      double squares = 0;
      for (int period = 0; period < periods; period++) {
        double growth = history.price(period + 1, asset) / history.price(period, asset);
        logReturns[period] = StrictMath.log(growth);
      }
      double breakFactor = breakFactor(logReturns, breaks);
      // Variances are those of a period without a break, until they are used.
      for (int period = 0; period < periods; period++) {
        squares += square(logReturns[period]) / (breaks[period] ? breakFactor : 1);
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
        double recent = (1 - DECAY) * logReturns[period] * logReturns[period];
        variances[period + 1] =
            DECAY * variances[period] + recent / (breaks[period] ? breakFactor : 1);
      }
      double now = Math.max(variances[periods], floor) * (breaks[periods] ? breakFactor : 1);
      for (int period = WARMUP; period < periods; period++) {
        double then = Math.max(variances[period], floor) * (breaks[period] ? breakFactor : 1);
        double scale = Math.sqrt(now / then);
        returns[period - WARMUP][asset] = StrictMath.expm1(logReturns[period] * scale);
      }
    }
    return returns;
  }

  /** Returns whether each period, and then the one that ends on the next date, spans a break. */
  private static boolean[] breaks(List<LocalDate> dates, LocalDate nextDate) {
    boolean[] breaks = new boolean[dates.size()];
    for (int period = 0; period < breaks.length; period++) {
      LocalDate end = period + 1 < dates.size() ? dates.get(period + 1) : nextDate;
      breaks[period] = ChronoUnit.DAYS.between(dates.get(period), end) > 1;
    }
    return breaks;
  }

  /**
   * Returns the mean square of changes after a break, as a multiple of that of other changes. It is
   * at least 1, and exactly 1 if there is too little to compare.
   */
  private static double breakFactor(double[] logReturns, boolean[] breaks) {
    double breakSquares = 0;
    double otherSquares = 0;
    int breakCount = 0;
    for (int period = 0; period < logReturns.length; period++) {
      if (breaks[period]) {
        breakSquares += square(logReturns[period]);
        breakCount++;
      } else {
        otherSquares += square(logReturns[period]);
      }
    }
    int otherCount = logReturns.length - breakCount;
    if (Math.min(breakCount, otherCount) < FEWEST_TO_COMPARE || otherSquares == 0) {
      return 1;
    }
    return Math.max(1, (breakSquares / breakCount) / (otherSquares / otherCount));
  }

  private static double square(double value) {
    return value * value;
  }
}
