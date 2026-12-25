package io.github.ttha53777.montecore.engine.simulation;

import io.github.ttha53777.montecore.engine.market.PriceHistory;
import io.github.ttha53777.montecore.engine.portfolio.Portfolio;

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
    if (!(periodsPerYear > 0 && Double.isFinite(periodsPerYear))) {
      throw new IllegalArgumentException("Periods per year must be positive: " + periodsPerYear);
    }
    double periodYears = 1 / periodsPerYear;
    portfolio.requireNoExpiryBefore(periodYears);
    PriceHistory prices = history.select(portfolio.assets());
    int periods = prices.dates().size() - 1;
    TailRanks ranks = TailRanks.of(periods, confidence);
    WorstPaths worst =
        WorstPaths.of(
            outcomes(portfolio, prices, periodYears), portfolio.size(), 0, periods, ranks.lower());
    return new SimulationResult(
        portfolio.positionNames(),
        confidence,
        ranks,
        worst,
        () -> outcomes(portfolio, prices, periodYears));
  }

  /**
   * Returns the fewest periods that are enough to measure risk at a confidence level. A history has
   * one period fewer than it has dates.
   */
  public static int minimumPeriods(double confidence) {
    return TailRanks.minimumPaths(confidence);
  }

  /** Returns a source that holds a buffer, so it must not be shared between threads. */
  private static OutcomeSource outcomes(
      Portfolio portfolio, PriceHistory prices, double periodYears) {
    double[] returns = new double[portfolio.assets().size()];
    return (period, positionLosses) -> {
      int start = (int) period;
      for (int asset = 0; asset < returns.length; asset++) {
        returns[asset] = prices.price(start + 1, asset) / prices.price(start, asset) - 1;
      }
      portfolio.computeLosses(returns, periodYears, 0, positionLosses);
    };
  }
}
