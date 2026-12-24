package io.github.ttha53777.montecore.engine.montecarlo;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Which of the ordered losses determine the risk measures. Rank 1 is the worst loss.
 *
 * @param tailPaths expected number of paths beyond VaR: {@code pathCount * (1 - confidence)}
 * @param wholeTailPaths {@code tailPaths} rounded down
 * @param upper rank of the upper end of the VaR confidence interval
 * @param lower rank of the lower end, and the number of worst losses that must be kept
 */
record TailRanks(double tailPaths, int wholeTailPaths, int upper, int lower) {

  /** Two-sided 95% quantile of the standard normal distribution. */
  private static final double Z_95 = 1.959963984540054;

  /** Half the largest array, because {@link RiskAggregator} buffers up to twice this many. */
  private static final int MAX_KEPT_LOSSES = (Integer.MAX_VALUE - 8) / 2;

  static TailRanks of(long pathCount, double confidence) {
    // Decimal arithmetic, because in binary 1 - 0.99 is slightly off and can shift a rank by one.
    BigDecimal exactTailPaths =
        BigDecimal.ONE
            .subtract(BigDecimal.valueOf(confidence))
            .multiply(BigDecimal.valueOf(pathCount));
    double tailPaths = exactTailPaths.doubleValue();

    // The number of paths beyond the true VaR is binomial, approximated here as normal. Rounding
    // outward keeps the interval conservative.
    double margin = Z_95 * Math.sqrt(tailPaths * confidence);
    double upper = Math.floor(tailPaths - margin);
    double lower = Math.ceil(tailPaths + margin) + 1;
    if (upper < 1 || lower > pathCount) {
      throw new IllegalArgumentException(
          pathCount
              + " paths are too few to estimate risk at confidence "
              + confidence
              + " with a 95% confidence interval");
    }
    if (lower > MAX_KEPT_LOSSES) {
      throw new IllegalArgumentException(
          "Too many tail losses to hold in memory: " + pathCount + " paths at " + confidence);
    }
    int whole = exactTailPaths.setScale(0, RoundingMode.FLOOR).intValueExact();
    return new TailRanks(tailPaths, whole, (int) upper, (int) lower);
  }

  /** Returns the rank of VaR: the smallest loss not exceeded with the required probability. */
  int valueAtRisk() {
    return wholeTailPaths + 1;
  }
}
