package io.github.ttha53777.montecore.engine.simulation;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Which of the ordered losses determine the risk measures. Rank 1 is the worst loss.
 *
 * @param tailPaths expected number of paths beyond VaR: {@code pathCount * (1 - confidence)}
 * @param wholeTailPaths {@code tailPaths} rounded down
 * @param upper rank of the upper end of the VaR confidence interval
 * @param lower rank of the lower end, and the number of worst paths that must be kept
 */
record TailRanks(double tailPaths, int wholeTailPaths, int upper, int lower) {

  /** Two-sided 95% quantile of the standard normal distribution. */
  private static final double Z_95 = 1.959963984540054;

  /** Half the largest array, because {@link WorstPaths} buffers up to twice this many. */
  private static final int MAX_KEPT_LOSSES = (Integer.MAX_VALUE - 8) / 2;

  static TailRanks of(long pathCount, double confidence) {
    if (!(confidence > 0 && confidence < 1)) {
      throw new IllegalArgumentException(
          "Confidence must be strictly between 0 and 1: " + confidence);
    }
    BigDecimal exactTailPaths = tailPaths(pathCount, confidence);
    double tailPaths = exactTailPaths.doubleValue();
    double upper = upper(tailPaths, confidence);
    double lower = lower(tailPaths, confidence);
    if (upper < 1 || lower > pathCount) {
      throw new IllegalArgumentException(
          pathCount
              + " outcomes are too few to estimate risk at confidence "
              + confidence
              + " with a 95% confidence interval");
    }
    if (lower > MAX_KEPT_LOSSES) {
      throw new IllegalArgumentException(
          "Too many tail losses to hold in memory: " + pathCount + " outcomes at " + confidence);
    }
    int whole = exactTailPaths.setScale(0, RoundingMode.FLOOR).intValueExact();
    return new TailRanks(tailPaths, whole, (int) upper, (int) lower);
  }

  /** Decimal, because in binary 1 - 0.99 is slightly off and can shift a rank by one. */
  private static BigDecimal tailPaths(long pathCount, double confidence) {
    return BigDecimal.ONE
        .subtract(BigDecimal.valueOf(confidence))
        .multiply(BigDecimal.valueOf(pathCount));
  }

  // The number of paths beyond the true VaR is binomial, approximated here as normal. Rounding
  // outward keeps the interval conservative.

  private static double upper(double tailPaths, double confidence) {
    return Math.floor(tailPaths - Z_95 * Math.sqrt(tailPaths * confidence));
  }

  private static double lower(double tailPaths, double confidence) {
    return Math.ceil(tailPaths + Z_95 * Math.sqrt(tailPaths * confidence)) + 1;
  }

  /** Returns the fewest paths that are enough for {@link #of}, or the largest int if more are. */
  static int minimumPaths(double confidence) {
    // Once there are enough paths, more are also enough, so halving finds the first such count.
    int tooFew = 0;
    int enough = Integer.MAX_VALUE;
    while (enough - tooFew > 1) {
      int middle = tooFew + (enough - tooFew) / 2;
      double tailPaths = tailPaths(middle, confidence).doubleValue();
      if (upper(tailPaths, confidence) >= 1 && lower(tailPaths, confidence) <= middle) {
        enough = middle;
      } else {
        tooFew = middle;
      }
    }
    return enough;
  }

  /** Returns the rank of VaR: the smallest loss not exceeded with the required probability. */
  int valueAtRisk() {
    return wholeTailPaths + 1;
  }
}
