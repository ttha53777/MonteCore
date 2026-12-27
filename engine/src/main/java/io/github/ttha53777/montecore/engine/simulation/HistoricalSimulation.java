package io.github.ttha53777.montecore.engine.simulation;

import io.github.ttha53777.montecore.engine.market.PriceHistory;
import io.github.ttha53777.montecore.engine.portfolio.Portfolio;
import java.time.LocalDate;

/**
 * Measures risk by applying past price changes to today's portfolio.
 *
 * <p>Unlike {@link GbmModel}, this assumes no distribution, so it includes the extreme moves and
 * changing correlations that actually occurred. It cannot include anything worse than what the
 * history contains.
 */
public final class HistoricalSimulation {

  private HistoricalSimulation() {}

  /**
   * Measures risk over one period of the history: one day for daily prices, one week for weekly.
   *
   * <p>The reported sampling error assumes that periods are independent. Real markets have calm and
   * turbulent spells, so the true error is usually larger.
   *
   * <p>Options are repriced with one period less to expiry and an unchanged implied volatility.
   *
   * @param history prices for at least the portfolio's assets, matched by name
   * @param periodsPerYear how many price intervals make a year, for example 252 for daily prices
   * @param confidence confidence level of the risk measures, for example 0.95
   * @throws IllegalArgumentException if an asset has no history, an option expires within one
   *     period, or there are too few periods for the confidence level
   */
  public static SimulationResult run(
      Portfolio portfolio, PriceHistory history, double periodsPerYear, double confidence) {
    return run(portfolio, returns(history.select(portfolio.assets())), periodsPerYear, confidence);
  }

  /**
   * Measures risk over one day, after scaling past price changes to each asset's current
   * volatility. This is more accurate than {@link #run} when markets have become calmer or more
   * turbulent than they were on average, and rises and falls with them.
   *
   * <p>The volatility of a day is estimated from the days before it, with weights that fall by 6% a
   * day. The first 50 periods only start that estimate, and are not used as outcomes.
   *
   * <p>If the next date is more than a day after the last price, as before a weekend, the day is
   * expected to be as much more volatile as past changes after such breaks were.
   *
   * <p>In other respects this is like {@link #run}.
   *
   * @param history daily prices for at least the portfolio's assets, matched by name
   * @param nextDate when the next prices are due, which is the end of the day being measured
   * @param periodsPerYear trading days in a year, for example 252
   * @throws IllegalArgumentException as for {@link #run}, but 50 more periods are needed; or if the
   *     next date is not after the last in the history
   */
  public static SimulationResult runAtCurrentVolatility(
      Portfolio portfolio,
      PriceHistory history,
      LocalDate nextDate,
      double periodsPerYear,
      double confidence) {
    PriceHistory prices = history.select(portfolio.assets());
    int periods = prices.dates().size() - 1;
    LocalDate last = prices.dates().get(periods);
    if (!nextDate.isAfter(last)) {
      throw new IllegalArgumentException(
          "The next date must be after the last price, " + last + ": " + nextDate);
    }
    if (periods <= VolatilityAdjustment.WARMUP) {
      throw new IllegalArgumentException(
          periods + " periods are too few to estimate current volatility");
    }
    return run(
        portfolio, VolatilityAdjustment.returns(prices, nextDate), periodsPerYear, confidence);
  }

  private static SimulationResult run(
      Portfolio portfolio, double[][] returns, double periodsPerYear, double confidence) {
    if (!(periodsPerYear > 0 && Double.isFinite(periodsPerYear))) {
      throw new IllegalArgumentException("Periods per year must be positive: " + periodsPerYear);
    }
    double periodYears = 1 / periodsPerYear;
    portfolio.requireNoExpiryBefore(periodYears);
    TailRanks ranks = TailRanks.of(returns.length, confidence);
    OutcomeSource outcomes =
        (period, positionLosses) ->
            portfolio.computeLosses(returns[(int) period], periodYears, 0, positionLosses);
    WorstPaths worst = WorstPaths.of(outcomes, portfolio.size(), 0, returns.length, ranks.lower());
    return new SimulationResult(
        portfolio.positionNames(), confidence, ranks, worst, () -> outcomes, returns.length);
  }

  /**
   * Returns the fewest periods that are enough to measure risk at a confidence level. A history has
   * one period fewer than it has dates.
   */
  public static int minimumPeriods(double confidence) {
    return TailRanks.minimumPaths(confidence);
  }

  /** Returns the fewest periods that are enough for {@link #runAtCurrentVolatility}. */
  public static int minimumPeriodsAtCurrentVolatility(double confidence) {
    long periods = (long) TailRanks.minimumPaths(confidence) + VolatilityAdjustment.WARMUP;
    return (int) Math.min(periods, Integer.MAX_VALUE);
  }

  /** Returns price changes as fractions, by period and then asset. */
  private static double[][] returns(PriceHistory prices) {
    double[][] returns = new double[prices.dates().size() - 1][prices.assets().size()];
    for (int period = 0; period < returns.length; period++) {
      for (int asset = 0; asset < returns[period].length; asset++) {
        returns[period][asset] = prices.price(period + 1, asset) / prices.price(period, asset) - 1;
      }
    }
    return returns;
  }
}
