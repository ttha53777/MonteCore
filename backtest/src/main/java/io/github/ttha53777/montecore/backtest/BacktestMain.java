package io.github.ttha53777.montecore.backtest;

import io.github.ttha53777.montecore.engine.market.PriceHistory;
import io.github.ttha53777.montecore.engine.portfolio.LinearPosition;
import io.github.ttha53777.montecore.engine.portfolio.Portfolio;
import io.github.ttha53777.montecore.engine.simulation.GbmEstimator;
import io.github.ttha53777.montecore.engine.simulation.HistoricalSimulation;
import io.github.ttha53777.montecore.engine.simulation.LocalRunner;
import io.github.ttha53777.montecore.engine.simulation.RiskReport;
import io.github.ttha53777.montecore.engine.simulation.SimulationJob;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Estimates risk on each day of a long history from the days before it only, and counts how often
 * the loss that followed was larger. See {@code docs/backtest.md}.
 */
public final class BacktestMain {

  private static final double CONFIDENCE = 0.99;
  private static final double DAYS_PER_YEAR = 252;

  /** Price changes that each estimate uses. */
  private static final int WINDOW = 1_000;

  /** The first estimate is made after this many, leaving room to try longer windows. */
  private static final int FIRST_DAY = 2_000;

  private static final int PATHS = 100_000;

  private enum Method {
    HISTORICAL("Past price changes", 1),
    CURRENT_VOLATILITY("Past price changes at current volatility", 1),
    NORMAL("Normal model", 1),
    NORMAL_10_DAYS("Normal model, over 10 days", 10);

    final String title;
    final int days;

    Method(String title, int days) {
      this.title = title;
      this.days = days;
    }

    /** Uses past prices only, and the date of the next. */
    RiskReport estimate(Portfolio portfolio, PriceHistory past, LocalDate nextDate)
        throws InterruptedException {
      return switch (this) {
        case HISTORICAL ->
            HistoricalSimulation.run(portfolio, past, DAYS_PER_YEAR, CONFIDENCE).risk();
        case CURRENT_VOLATILITY ->
            HistoricalSimulation.runAtCurrentVolatility(
                    portfolio, past, nextDate, DAYS_PER_YEAR, CONFIDENCE)
                .risk();
        case NORMAL, NORMAL_10_DAYS -> {
          var model = GbmEstimator.estimate(past.select(portfolio.assets()), DAYS_PER_YEAR);
          double years = days / DAYS_PER_YEAR;
          yield LocalRunner.run(
                  new SimulationJob(model, portfolio, years, CONFIDENCE, 1, PATHS, PATHS), 1)
              .risk();
        }
      };
    }
  }

  /**
   * One estimate, and the loss that followed it.
   *
   * @param made date of the last price that the estimate used
   * @param date date of the price that decided the loss
   */
  private record Outcome(LocalDate made, LocalDate date, RiskReport estimate, double loss) {

    /** Whether markets were closed in between, as at a weekend. For estimates over one day. */
    boolean afterBreak() {
      return ChronoUnit.DAYS.between(made, date) > 1;
    }

    boolean exceeded() {
      return loss > estimate.valueAtRisk();
    }
  }

  private BacktestMain() {}

  /** Expects a file of daily returns from Kenneth French's data library. */
  public static void main(String[] args) throws IOException {
    if (args.length != 1) {
      System.err.println("Usage: backtest <10_Industry_Portfolios_Daily.csv>");
      System.exit(2);
    }
    PriceHistory history = IndustryReturns.read(Path.of(args[0]));
    int changes = history.dates().size() - 1;
    System.out.printf(
        Locale.ROOT,
        "Estimates from %s to %s%n%n",
        history.dates().get(FIRST_DAY + 1),
        history.dates().get(changes));
    System.out.println(
        "| Method | Portfolio | Estimates | Loss exceeded value at risk"
            + " | Loss / expected shortfall on those days | In 2008 | Most in a year |");
    System.out.println("|---|---|---:|---:|---:|---:|---:|");
    List<String> breaks = new ArrayList<>();
    for (Method method : Method.values()) {
      portfolios(history.assets())
          .forEach((name, portfolio) -> {
            // Periods do not overlap, so that the same loss is not counted more than once.
            List<Outcome> outcomes =
                IntStream.iterate(
                        FIRST_DAY, day -> day + method.days <= changes, day -> day + method.days)
                    .parallel()
                    .mapToObj(day -> outcome(method, portfolio, history, day))
                    .toList();
            print(method, name, outcomes);
            if (method.days == 1) {
              breaks.add(compareBreaks(method, name, outcomes));
            }
          });
    }
    System.out.println();
    System.out.println("| Method | Portfolio | Price one day later | Price after a break |");
    System.out.println("|---|---|---:|---:|");
    breaks.forEach(System.out::println);
  }

  /** Each has 1,000 in long positions, except that the last also has 1,000 in short ones. */
  private static Map<String, Portfolio> portfolios(List<String> industries) {
    List<LinearPosition> all = new ArrayList<>();
    List<LinearPosition> longShort = new ArrayList<>();
    for (int i = 0; i < industries.size(); i++) {
      all.add(new LinearPosition(industries.get(i), 100));
      longShort.add(new LinearPosition(industries.get(i), i % 2 == 0 ? 200 : -200));
    }
    Map<String, Portfolio> portfolios = new TreeMap<>();
    portfolios.put("All 10 industries", new Portfolio(all));
    portfolios.put("Long 5, short 5", new Portfolio(longShort));
    portfolios.put("Technology only", new Portfolio(List.of(new LinearPosition("HiTec", 1_000))));
    return portfolios;
  }

  /** Uses prices up to and including {@code day}, and the loss from then on. */
  private static Outcome outcome(
      Method method, Portfolio portfolio, PriceHistory history, int day) {
    try {
      RiskReport estimate =
          method.estimate(
              portfolio, window(history, day - WINDOW, day), history.dates().get(day + 1));
      int end = day + method.days;
      double[] returns =
          portfolio.assets().stream()
              .mapToInt(history.assets()::indexOf)
              .mapToDouble(i -> history.price(end, i) / history.price(day, i) - 1)
              .toArray();
      double[] losses = new double[portfolio.size()];
      portfolio.computeLosses(returns, 0, 0, losses);
      return new Outcome(
          history.dates().get(day),
          history.dates().get(end),
          estimate,
          IntStream.range(0, losses.length).mapToDouble(i -> losses[i]).sum());
    } catch (InterruptedException e) {
      throw new IllegalStateException("Nothing interrupts these threads", e);
    }
  }

  private static PriceHistory window(PriceHistory history, int first, int last) {
    double[][] prices = new double[last - first + 1][history.assets().size()];
    for (int row = 0; row < prices.length; row++) {
      for (int asset = 0; asset < prices[row].length; asset++) {
        prices[row][asset] = history.price(first + row, asset);
      }
    }
    return new PriceHistory(history.assets(), history.dates().subList(first, last + 1), prices);
  }

  private static void print(Method method, String portfolio, List<Outcome> outcomes) {
    Map<Integer, Integer> byYear = new TreeMap<>();
    double ratios = 0;
    int exceeded = 0;
    for (Outcome outcome : outcomes) {
      if (outcome.exceeded()) {
        exceeded++;
        ratios += outcome.loss() / outcome.estimate().expectedShortfall();
        byYear.merge(outcome.date().getYear(), 1, Integer::sum);
      }
    }
    var worst = byYear.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow();
    System.out.printf(
        Locale.ROOT,
        "| %s | %s | %,d | %.2f%% | %.2f | %d | %d (%d) |%n",
        method.title,
        portfolio,
        outcomes.size(),
        100.0 * exceeded / outcomes.size(),
        ratios / exceeded,
        byYear.getOrDefault(2008, 0),
        worst.getValue(),
        worst.getKey());
  }

  /** Returns a table row with how often losses exceeded value at risk, with and without a break. */
  private static String compareBreaks(Method method, String portfolio, List<Outcome> outcomes) {
    Map<Boolean, List<Outcome>> byBreak =
        outcomes.stream().collect(Collectors.partitioningBy(Outcome::afterBreak));
    return String.format(
        Locale.ROOT,
        "| %s | %s | %s | %s |",
        method.title,
        portfolio,
        exceeded(byBreak.get(false)),
        exceeded(byBreak.get(true)));
  }

  private static String exceeded(List<Outcome> outcomes) {
    long exceeded = outcomes.stream().filter(Outcome::exceeded).count();
    return String.format(
        Locale.ROOT, "%.2f%% of %,d", 100.0 * exceeded / outcomes.size(), outcomes.size());
  }
}
