package io.github.ttha53777.montecore.cli;

import io.github.ttha53777.montecore.data.PriceCsv;
import io.github.ttha53777.montecore.engine.market.PriceHistory;
import io.github.ttha53777.montecore.engine.portfolio.EuropeanOption;
import io.github.ttha53777.montecore.engine.portfolio.LinearPosition;
import io.github.ttha53777.montecore.engine.portfolio.Portfolio;
import io.github.ttha53777.montecore.engine.portfolio.Position;
import io.github.ttha53777.montecore.engine.portfolio.PricingSettings;
import io.github.ttha53777.montecore.engine.portfolio.StressResult;
import io.github.ttha53777.montecore.engine.portfolio.StressScenario;
import io.github.ttha53777.montecore.engine.portfolio.WorstOfOption;
import io.github.ttha53777.montecore.engine.simulation.GbmEstimator;
import io.github.ttha53777.montecore.engine.simulation.GbmModel;
import io.github.ttha53777.montecore.engine.simulation.HistoricalSimulation;
import io.github.ttha53777.montecore.engine.simulation.LocalRunner;
import io.github.ttha53777.montecore.engine.simulation.RiskContribution;
import io.github.ttha53777.montecore.engine.simulation.RiskReport;
import io.github.ttha53777.montecore.engine.simulation.ScreenedRunner;
import io.github.ttha53777.montecore.engine.simulation.SimulationJob;
import io.github.ttha53777.montecore.engine.simulation.SimulationResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Everything that a report contains.
 *
 * @param nextDate when the next prices are expected
 * @param changes number of daily price changes
 * @param historical risk from past price changes
 * @param currentVolatility risk from past price changes, scaled to each asset's current volatility
 */
record Analysis(
    Arguments arguments,
    Portfolio portfolio,
    LocalDate firstDate,
    LocalDate lastDate,
    LocalDate nextDate,
    int changes,
    Measurement historical,
    Measurement currentVolatility,
    Risk model,
    List<StressResult> scenarios) {

  private static final double TRADING_DAYS_PER_YEAR = 252;

  /** Does not affect results. Small enough to share work evenly when prices are simulated. */
  private static final int BLOCK_SIZE = 1_000;

  /** Trading days are 1.4 calendar days apart on average, and weeks 7. */
  private static final double LONGEST_AVERAGE_GAP = 3;

  /**
   * What one method measured.
   *
   * @param contributions in the portfolio's order
   * @param outcomesPriced how many outcomes had their loss computed exactly
   */
  record Risk(RiskReport report, List<RiskContribution> contributions, long outcomesPriced) {

    private static Risk of(SimulationResult result, int threads) throws InterruptedException {
      return new Risk(result.risk(), result.contributions(threads), result.outcomesPriced());
    }
  }

  /** Either a risk, or the problem that prevented measuring it. */
  record Measurement(Optional<Risk> risk, String problem) {}

  static Analysis run(Arguments arguments)
      throws IOException, InputException, InterruptedException {
    requireFile(arguments.portfolio());
    requireFile(arguments.prices());
    PriceHistory history = PriceCsv.read(arguments.prices());
    int changes = history.dates().size() - 1;
    LocalDate first = history.dates().get(0);
    LocalDate last = history.dates().get(changes);
    if (ChronoUnit.DAYS.between(first, last) > LONGEST_AVERAGE_GAP * changes) {
      throw new InputException(
          arguments.prices() + ": prices must be daily, but these are further apart");
    }

    PortfolioFile file =
        PortfolioFile.read(
            arguments.portfolio(),
            history,
            new PricingSettings(arguments.pricingPaths(), arguments.seed()));
    Portfolio portfolio = file.portfolio();
    double horizon = arguments.days() / TRADING_DAYS_PER_YEAR;
    requireNoExpiry(arguments, portfolio, horizon);

    // Scenarios come first, because they are quick and may show a mistake.
    List<StressResult> scenarios = new ArrayList<>();
    for (StressScenario scenario : file.scenarios()) {
      scenarios.add(scenario.applyTo(portfolio));
    }

    int threads = Runtime.getRuntime().availableProcessors();
    double confidence = arguments.confidence();
    Measurement historical =
        measure(
            arguments,
            changes,
            HistoricalSimulation.minimumPeriods(confidence),
            () -> HistoricalSimulation.run(portfolio, history, TRADING_DAYS_PER_YEAR, confidence));
    LocalDate nextDate = nextDate(history.dates());
    Measurement currentVolatility =
        measure(
            arguments,
            changes,
            HistoricalSimulation.minimumPeriodsAtCurrentVolatility(confidence),
            () ->
                HistoricalSimulation.runAtCurrentVolatility(
                    portfolio, history, nextDate, TRADING_DAYS_PER_YEAR, confidence));
    GbmModel model =
        GbmEstimator.estimate(history.select(portfolio.assets()), TRADING_DAYS_PER_YEAR);
    SimulationJob job =
        new SimulationJob(
            model, portfolio, horizon, confidence, arguments.seed(), arguments.paths(), BLOCK_SIZE);
    SimulationResult simulated =
        arguments.priceEveryPath()
            ? LocalRunner.run(job, threads)
            : ScreenedRunner.run(job, threads);
    return new Analysis(
        arguments,
        portfolio,
        first,
        last,
        nextDate,
        changes,
        historical,
        currentVolatility,
        Risk.of(simulated, threads),
        List.copyOf(scenarios));
  }

  /**
   * Returns the first day after the last that is a usual one for prices, judging by the history.
   * This skips weekends if the file does, but does not know about public holidays.
   */
  static LocalDate nextDate(List<LocalDate> dates) {
    Map<DayOfWeek, Long> counts =
        dates.stream()
            .collect(Collectors.groupingBy(LocalDate::getDayOfWeek, Collectors.counting()));
    // Some markets open on a few Saturdays, which does not make them usual.
    double usual = Collections.max(counts.values()) / 2.0;
    LocalDate next = dates.get(dates.size() - 1).plusDays(1);
    while (counts.getOrDefault(next.getDayOfWeek(), 0L) < usual) {
      next = next.plusDays(1);
    }
    return next;
  }

  /** Returns how many calendar days the next price change covers. */
  long daysToNextDate() {
    return ChronoUnit.DAYS.between(lastDate, nextDate);
  }

  private static void requireFile(Path file) throws InputException {
    if (Files.notExists(file)) {
      throw new InputException("there is no file " + file);
    }
    if (Files.isDirectory(file)) {
      throw new InputException(file + " is a folder, not a file");
    }
  }

  /** Uses past price changes, which are over one day, if there are enough. */
  private static Measurement measure(
      Arguments arguments, int changes, int needed, Supplier<SimulationResult> method)
      throws InterruptedException {
    if (arguments.days() != 1) {
      return new Measurement(Optional.empty(), "measured over 1 day only");
    }
    if (changes < needed) {
      return new Measurement(
          Optional.empty(),
          String.format(Locale.ROOT, "needs %,d daily changes, not %,d", needed, changes));
    }
    return new Measurement(Optional.of(Risk.of(method.get(), 1)), "");
  }

  /** The engine checks this too, but its message is in years. */
  private static void requireNoExpiry(Arguments arguments, Portfolio portfolio, double horizon)
      throws InputException {
    for (Position position : portfolio.positions()) {
      double years =
          switch (position) {
            case LinearPosition holding -> Double.POSITIVE_INFINITY;
            case EuropeanOption option -> option.yearsToExpiry();
            case WorstOfOption option -> option.yearsToExpiry();
          };
      if (years < horizon) {
        throw new InputException(
            arguments.portfolio()
                + ": "
                + position.name()
                + " expires within the period being measured; remove it or use fewer --days");
      }
    }
  }

  /**
   * Returns the least possible standard error of the model's volatilities, as a fraction of them.
   * The errors in the reports do not include this.
   */
  double volatilityError() {
    return 1 / Math.sqrt(2.0 * changes);
  }

  boolean hasOptionsPricedBySimulation() {
    return portfolio.positions().stream().anyMatch(WorstOfOption.class::isInstance);
  }

  boolean hasOptions() {
    return portfolio.positions().stream().anyMatch(p -> !(p instanceof LinearPosition));
  }

  double totalValue() {
    double total = 0;
    for (int i = 0; i < portfolio.size(); i++) {
      total += portfolio.currentValue(i);
    }
    return total;
  }
}
