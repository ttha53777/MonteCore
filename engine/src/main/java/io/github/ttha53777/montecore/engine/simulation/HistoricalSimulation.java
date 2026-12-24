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
   * @param history prices for at least the portfolio's assets, matched by name
   * @param confidence confidence level of the risk measures, for example 0.95
   * @throws IllegalArgumentException if an asset has no history, or there are too few periods for
   *     the confidence level
   */
  public static SimulationResult run(Portfolio portfolio, PriceHistory history, double confidence) {
    PriceHistory prices = history.select(portfolio.assets());
    int periods = prices.dates().size() - 1;
    TailRanks ranks = TailRanks.of(periods, confidence);
    OutcomeSource source =
        (period, positionLosses) -> {
          int start = (int) period;
          for (int i = 0; i < positionLosses.length; i++) {
            double simpleReturn = prices.price(start + 1, i) / prices.price(start, i) - 1;
            positionLosses[i] = -(portfolio.marketValue(i) * simpleReturn);
          }
        };
    WorstPaths worst = WorstPaths.of(source, portfolio.size(), 0, periods, ranks.lower());
    return new SimulationResult(portfolio.assets(), confidence, ranks, worst, () -> source);
  }
}
