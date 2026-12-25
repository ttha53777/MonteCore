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
import io.github.ttha53777.montecore.engine.simulation.SimulationJob;
import io.github.ttha53777.montecore.engine.simulation.SimulationResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Everything that a report contains.
 *
 * @param changes number of daily price changes
 * @param historical risk from past price changes, unless there is a reason not to measure it
 * @param historicalProblem that reason, or empty
 */
record Analysis(
    Arguments arguments,
    Portfolio portfolio,
    LocalDate firstDate,
    LocalDate lastDate,
    int changes,
    Optional<Risk> historical,
    String historicalProblem,
    Risk model,
    List<StressResult> scenarios) {

  private static final double TRADING_DAYS_PER_YEAR = 252;

  /** Does not affect results. Small enough to share work evenly when prices are simulated. */
  private static final int BLOCK_SIZE = 1_000;

  /** Trading days are 1.4 calendar days apart on average, and weeks 7. */
  private static final double LONGEST_AVERAGE_GAP = 3;

  /** What one method measured. Contributions are in the portfolio's order. */
  record Risk(RiskReport report, List<RiskContribution> contributions) {

    private static Risk of(SimulationResult result, int threads) throws InterruptedException {
      return new Risk(result.risk(), result.contributions(threads));
    }
  }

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
    String problem = historicalProblem(arguments, changes);
    Optional<Risk> historical =
        problem.isEmpty()
            ? Optional.of(
                Risk.of(
                    HistoricalSimulation.run(
                        portfolio, history, TRADING_DAYS_PER_YEAR, arguments.confidence()),
                    threads))
            : Optional.empty();
    GbmModel model =
        GbmEstimator.estimate(history.select(portfolio.assets()), TRADING_DAYS_PER_YEAR);
    SimulationJob job =
        new SimulationJob(
            model,
            portfolio,
            horizon,
            arguments.confidence(),
            arguments.seed(),
            arguments.paths(),
            BLOCK_SIZE);
    return new Analysis(
        arguments,
        portfolio,
        first,
        last,
        changes,
        historical,
        problem,
        Risk.of(LocalRunner.run(job, threads), threads),
        List.copyOf(scenarios));
  }

  private static void requireFile(Path file) throws InputException {
    if (Files.notExists(file)) {
      throw new InputException("there is no file " + file);
    }
    if (Files.isDirectory(file)) {
      throw new InputException(file + " is a folder, not a file");
    }
  }

  private static String historicalProblem(Arguments arguments, int changes) {
    if (arguments.days() != 1) {
      return "measured over 1 day only";
    }
    int needed = HistoricalSimulation.minimumPeriods(arguments.confidence());
    return changes < needed
        ? String.format("needs %,d daily changes, not %,d", needed, changes)
        : "";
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
