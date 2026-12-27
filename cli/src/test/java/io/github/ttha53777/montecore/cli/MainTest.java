package io.github.ttha53777.montecore.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.ttha53777.montecore.data.PriceCsv;
import io.github.ttha53777.montecore.engine.market.PriceHistory;
import io.github.ttha53777.montecore.engine.portfolio.EuropeanOption;
import io.github.ttha53777.montecore.engine.portfolio.LinearPosition;
import io.github.ttha53777.montecore.engine.portfolio.Market;
import io.github.ttha53777.montecore.engine.portfolio.Portfolio;
import io.github.ttha53777.montecore.engine.portfolio.PricingSettings;
import io.github.ttha53777.montecore.engine.portfolio.Underlying;
import io.github.ttha53777.montecore.engine.portfolio.WorstOfOption;
import io.github.ttha53777.montecore.engine.pricing.OptionType;
import io.github.ttha53777.montecore.engine.simulation.GbmEstimator;
import io.github.ttha53777.montecore.engine.simulation.HistoricalSimulation;
import io.github.ttha53777.montecore.engine.simulation.LocalRunner;
import io.github.ttha53777.montecore.engine.simulation.RiskReport;
import io.github.ttha53777.montecore.engine.simulation.SimulationJob;
import io.github.ttha53777.montecore.engine.simulation.SimulationResult;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class MainTest {

  private static final Path ROOT = Path.of(System.getProperty("montecore.root"));
  private static final Path EXAMPLE = ROOT.resolve("examples/portfolio.json");
  private static final Path PRICES = ROOT.resolve("datasets/synthetic-prices.csv");

  /** One sold option that is priced by simulation. */
  private static final String WORST_OF =
      """
      {"riskFreeRate": 0.03, "positions": [{
        "type": "worst-of-option", "name": "WORST", "option": "put", "notional": -50000,
        "strike": 0.9, "expiry": "2026-10-01",
        "underlyings": [
          {"asset": "TECH_A", "referencePrice": 150, "impliedVolatility": 0.38},
          {"asset": "TECH_B", "referencePrice": 160, "impliedVolatility": 0.44}],
        "correlation": [[1, 0.8], [0.8, 1]]}]}
      """;

  @TempDir private Path directory;

  private record Output(int status, String out, String err) {}

  /** CI runs this on x86-64 and ARM64, so it also shows that they print the same text. */
  @Test
  void printsTheReportInTheReadme() throws Exception {
    String readme = Files.readString(ROOT.resolve("README.md"));
    int start = readme.indexOf("Portfolio on 2025-10-01");
    String report = readme.substring(start, readme.indexOf("```", start));

    assertEquals(new Output(0, report, ""), risk(EXAMPLE, PRICES));
  }

  @Test
  void jsonHasTheEnginesExactFigures() throws Exception {
    JsonNode json = json(risk(EXAMPLE, PRICES, "--json", "--paths", "20000", "--seed", "7"));

    PriceHistory history = PriceCsv.read(PRICES);
    int last = history.dates().size() - 1;
    double a = history.price(last, 0);
    Portfolio portfolio =
        new Portfolio(
            List.of(
                new LinearPosition("TECH_A", 200 * a),
                new LinearPosition("TECH_B", 190 * history.price(last, 1)),
                new LinearPosition("TECH_C", 75 * history.price(last, 2)),
                new LinearPosition("BOND", 400 * history.price(last, 3)),
                // 1 October to 19 December is 79 days.
                new EuropeanOption(
                    "TECH_A_PUT", "TECH_A", OptionType.PUT, -300, 145, 79 / 365.0, 0.38)),
            new Market(Map.of("TECH_A", a), 0.03));
    assertRisk(HistoricalSimulation.run(portfolio, history, 252, 0.99), json.get("historical"));
    assertRisk(
        HistoricalSimulation.runAtCurrentVolatility(
            portfolio, history, LocalDate.of(2025, 10, 2), 252, 0.99),
        json.get("historicalAtCurrentVolatility"));
    assertRisk(simulate(portfolio, history, 20_000, 7), json.get("model"));
    assertEquals(portfolio.currentValue(4), json.at("/positions/4/value").doubleValue());
    assertEquals(20_000, json.at("/settings/paths").intValue());
    assertEquals("2025-10-02", json.at("/prices/nextDate").stringValue());
    assertEquals(37_347.721902388286, json.at("/scenarios/0/loss").doubleValue());
  }

  /** The last prices are from Friday, 26 September 2025. */
  @Test
  void allowsForAWeekend() throws Exception {
    List<String> lines = Files.readAllLines(PRICES);
    int friday = 0;
    while (!lines.get(friday).startsWith("2025-09-26")) {
      friday++;
    }
    Path prices = Files.write(directory.resolve("prices.csv"), lines.subList(0, friday + 1));
    Path portfolio = write(holding("TECH_A", 100));

    String text = risk(portfolio, prices, "--paths", "2000").out();
    JsonNode json = json(risk(portfolio, prices, "--json", "--paths", "2000"));

    assertTrue(text.contains("allows for the 3 days until the next prices, on 2025-09-29"), text);
    PriceHistory history = PriceCsv.read(prices);
    double price = history.price(history.dates().size() - 1, 0);
    assertRisk(
        HistoricalSimulation.runAtCurrentVolatility(
            new Portfolio(List.of(new LinearPosition("TECH_A", 100 * price))),
            history,
            LocalDate.of(2025, 9, 29),
            252,
            0.99),
        json.get("historicalAtCurrentVolatility"));
  }

  @ParameterizedTest
  @CsvSource({
    "MONDAY TUESDAY WEDNESDAY THURSDAY FRIDAY, 2024-03-01, 2024-03-04",
    "MONDAY TUESDAY WEDNESDAY THURSDAY FRIDAY, 2024-02-29, 2024-03-01",
    "SUNDAY MONDAY TUESDAY WEDNESDAY THURSDAY, 2024-02-29, 2024-03-03",
    "MONDAY TUESDAY WEDNESDAY THURSDAY FRIDAY SATURDAY SUNDAY, 2024-03-01, 2024-03-02"
  })
  void nextPricesAreOnAUsualDay(String days, LocalDate last, LocalDate next) {
    List<LocalDate> dates =
        LocalDate.of(2024, 1, 4)
            .datesUntil(last.plusDays(1))
            // The market also opens on one Saturday.
            .filter(date ->
                days.contains(date.getDayOfWeek().name()) || date.equals(LocalDate.of(2024, 1, 20)))
            .toList();

    assertEquals(next, Analysis.nextDate(dates));
  }

  /** Enough paths for some to be skipped, unlike in the test below. */
  @Test
  void skippingPathsDoesNotChangeTheReport() throws Exception {
    Path portfolio = write(WORST_OF);
    String[] arguments = {"--paths", "20000", "--pricing-paths", "50"};
    String[] everyPath = {"--paths", "20000", "--pricing-paths", "50", "--price-every-path"};

    String text = risk(portfolio, PRICES, arguments).out();
    String everyPathText = risk(portfolio, PRICES, everyPath).out();
    JsonNode json = json(risk(portfolio, PRICES, withJson(arguments)));
    JsonNode everyPathJson = json(risk(portfolio, PRICES, withJson(everyPath)));

    long priced = json.at("/model/pathsPriced").longValue();
    assertTrue(priced < 10_000, "Priced " + priced);
    assertEquals(20_000, everyPathJson.at("/model/pathsPriced").longValue());
    assertTrue(everyPathJson.at("/settings/priceEveryPath").booleanValue());
    String line =
        String.format(
            Locale.ROOT,
            "  Worst-of options were priced on %,d of 20,000 paths: those that could be among the worst.\n",
            priced);
    assertTrue(text.contains(line), text);
    assertEquals(everyPathText, text.replace(line, ""));
    for (String figures : List.of("valueAtRiskLower", "expectedShortfall", "contributions")) {
      assertEquals(everyPathJson.get("model").get(figures), json.get("model").get(figures));
    }
  }

  private static String[] withJson(String... arguments) {
    List<String> all = new ArrayList<>(List.of(arguments));
    all.add("--json");
    return all.toArray(String[]::new);
  }

  @Test
  void valuesWorstOfOptions() throws Exception {
    Path portfolio = write(WORST_OF);

    JsonNode json =
        json(risk(portfolio, PRICES, "--json", "--paths", "2000", "--pricing-paths", "50"));

    String text = risk(portfolio, PRICES, "--paths", "2000", "--pricing-paths", "50").out();
    assertTrue(text.contains("does not include the error of pricing worst-of options"), text);
    PriceHistory history = PriceCsv.read(PRICES);
    int last = history.dates().size() - 1;
    Portfolio expected =
        new Portfolio(
            List.of(
                new WorstOfOption(
                    "WORST",
                    OptionType.PUT,
                    -50_000,
                    0.9,
                    1,
                    List.of(
                        new Underlying("TECH_A", 150, 0.38), new Underlying("TECH_B", 160, 0.44)),
                    new double[][] {{1, 0.8}, {0.8, 1}})),
            new Market(
                Map.of("TECH_A", history.price(last, 0), "TECH_B", history.price(last, 1)), 0.03),
            new PricingSettings(50, 1));
    assertRisk(simulate(expected, history, 2_000, 1), json.get("model"));
  }

  @Test
  void holdingsNeedNoRateScenariosOrOptions() throws Exception {
    Output output = risk(write(holding("TECH_A", 1)), PRICES);

    assertEquals(0, output.status(), output.err());
    assertTrue(output.out().contains("TECH_A          152.98"), output.out());
    assertTrue(!output.out().contains("Scenario"), output.out());
    assertTrue(!output.out().contains("Implied volatility"), output.out());
  }

  /** The engine needs 563 changes at 99% confidence, and a history has one more date than that. */
  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      quoteCharacter = '`',
      textBlock =
          """
          563 | 1 | Past price changes                        Not available: needs 563 daily changes, not 562
          564 | 1 | All assume
          613 | 1 | Past price changes at current volatility  Not available: needs 613 daily changes, not 612
          614 | 1 | Past price changes at current volatility
          200 | 1 | the model's volatilities are uncertain by 5% or more
          564 | 2 | Past price changes                        Not available: measured over 1 day only
          """)
  void saysWhyPastPriceChangesAreNotMeasured(int dates, String days, String expected)
      throws Exception {
    Path prices = directory.resolve("short.csv");
    Files.write(prices, Files.readAllLines(PRICES).subList(0, dates + 1));

    Output output = risk(write(holding("TECH_A", 1)), prices, "--days", days);

    assertEquals(0, output.status(), output.err());
    assertTrue(output.out().contains(expected), output.out());
  }

  /** Each case makes one change to the example. The message must say what to fix, and where. */
  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      quoteCharacter = '`',
      textBlock =
          """
          "strike": 145            | "strik": 145             | position 5 (TECH_A_PUT): unknown field "strik"
          "strike": 145,           |                          | position 5 (TECH_A_PUT): strike is missing
          "strike": 145            | "strike": "145"          | position 5 (TECH_A_PUT): strike must be a number, not "145"
          "strike": 145            | "strike": -145           | position 5 (TECH_A_PUT): Strike of TECH_A_PUT must be positive
          "strike": 145            | "strike": 1e999          | position 5 (TECH_A_PUT): strike must be a number
          "strike": 145            | "strike": 145, "strike": 1 | , line 14: Duplicate Object property "strike"
          "strike": 145,           | "strike": 145            | , line 15: Unexpected character
          "2025-12-19"             | "2025-10-01"             | position 5 (TECH_A_PUT): expiry 2025-10-01 is not after the last price, 2025-10-01
          "2025-12-19"             | "2025-10-02"             | TECH_A_PUT expires within the period being measured
          "2025-12-19"             | "19/12/2025"             | position 5 (TECH_A_PUT): expiry must be a date such as 2026-01-31, not "19/12/2025"
          "option": "put"          | "option": "sell"         | position 5 (TECH_A_PUT): option must be call or put
          "name": "TECH_A_PUT",    |                          | Name of position is listed more than once: TECH_A
          european-option          | american-option          | position 5 (TECH_A_PUT): type must be holding, european-option, or worst-of-option
          "asset": "BOND"          | "asset": "BONDS"         | position 4 (BONDS): the price file has no column named BONDS
          "riskFreeRate": 0.03,    |                          | portfolio.json: riskFreeRate is missing
          "riskFreeRate": 0.03,    | "rate": 0.03,            | portfolio.json: unknown field "rate"
          "volatilityChange"       | "volatilitychange"       | scenario 1: unknown field "volatilitychange"
          "volatilityChange": 0.2  | "volatilityChange": -0.5 | Implied volatility of TECH_A_PUT would not be positive
          {"TECH_A": -0.3          | {"TECH_X": -0.3          | changes TECH_X, which the portfolio does not hold
          {"TECH_A": -0.3          | {"TECH_A": -30           | Return of TECH_A must be finite and at least -1
          """)
  void explainsMistakesInThePortfolio(String original, String changed, String expected)
      throws Exception {
    String example = Files.readString(EXAMPLE);
    assertTrue(example.contains(original), original);

    Output output = risk(write(example.replace(original, changed == null ? "" : changed)), PRICES);

    assertProblem(expected, output);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          --confidence 99    | --confidence must be between 0 and 1, such as 0.99, not "99"
          --confidence x     | --confidence must be between 0 and 1
          --confidence NaN   | --confidence must be between 0 and 1
          --days 0           | --days must be a whole number from 1
          --days 1.5         | --days must be a whole number from 1
          --paths 10         | 10 outcomes are too few
          --seed             | --seed needs a value
          --seed 1 --seed 2  | --seed was given twice
          --sed 1            | unknown option --sed
          other.json         | expected one portfolio file
          """)
  void explainsMistakesInTheCommand(String arguments, String expected) throws Exception {
    assertProblem(expected, risk(EXAMPLE, PRICES, arguments.split(" ")));
  }

  @Test
  void explainsMistakesInOtherFiles() throws Exception {
    Path missing = directory.resolve("missing");
    assertProblem("there is no file " + missing, risk(missing, PRICES));
    assertProblem("there is no file " + missing, risk(EXAMPLE, missing));
    assertProblem("is a folder, not a file", risk(directory, PRICES));
    assertProblem("expected an object in braces", risk(write("[]"), PRICES));
    assertProblem("there are no positions", risk(write("{\"positions\": []}"), PRICES));
    assertProblem("no price file was given", run("risk", EXAMPLE.toString()));
    assertProblem("no portfolio file was given", run("risk"));

    Path weekly = directory.resolve("weekly.csv");
    Files.writeString(weekly, "date,A\n2025-01-01,1\n2025-01-08,2\n2025-01-15,1\n");
    assertProblem("prices must be daily", risk(write(holding("A", 1)), weekly));

    Path latin = directory.resolve("latin.csv");
    Files.write(latin, "date,É\n".getBytes(StandardCharsets.ISO_8859_1));
    assertProblem("not UTF-8", risk(EXAMPLE, latin));
  }

  @Test
  void explainsItself() throws Exception {
    assertTrue(run("--help").out().startsWith("Usage: montecore risk"));
    assertTrue(run("--version").out().matches("montecore \\d.*\\R"));
    assertEquals(2, run().status());
    assertTrue(run("rsk").err().startsWith("Usage: "));
  }

  private static SimulationResult simulate(
      Portfolio portfolio, PriceHistory history, long paths, long seed)
      throws InterruptedException {
    var model = GbmEstimator.estimate(history.select(portfolio.assets()), 252);
    return LocalRunner.run(
        new SimulationJob(model, portfolio, 1.0 / 252, 0.99, seed, paths, 10_000), 2);
  }

  private static void assertRisk(SimulationResult expected, JsonNode actual)
      throws InterruptedException {
    assertEquals(
        expected.risk(),
        new RiskReport(
            actual.get("valueAtRisk").doubleValue(),
            actual.get("valueAtRiskLower").doubleValue(),
            actual.get("valueAtRiskUpper").doubleValue(),
            actual.get("expectedShortfall").doubleValue(),
            actual.get("expectedShortfallStandardError").doubleValue()));
    List<Double> contributions = new ArrayList<>();
    actual
        .get("contributions")
        .forEach(node -> contributions.add(node.get("expectedShortfall").doubleValue()));
    assertEquals(
        expected.contributions(2).stream().map(c -> c.expectedShortfall()).toList(), contributions);
  }

  private static void assertProblem(String expected, Output output) {
    assertEquals(2, output.status(), output.out());
    assertEquals("", output.out());
    assertTrue(output.err().startsWith("montecore: "), output.err());
    assertTrue(output.err().contains(expected), output.err());
  }

  private static JsonNode json(Output output) {
    assertEquals(0, output.status(), output.err());
    return new JsonMapper().readTree(output.out());
  }

  private static String holding(String asset, double quantity) {
    return "{\"positions\": [{\"type\": \"holding\", \"asset\": \"%s\", \"quantity\": %s}]}"
        .formatted(asset, quantity);
  }

  private Path write(String portfolio) throws IOException {
    return Files.writeString(directory.resolve("portfolio.json"), portfolio);
  }

  private static Output risk(Path portfolio, Path prices, String... more)
      throws InterruptedException {
    List<String> arguments =
        new ArrayList<>(List.of("risk", portfolio.toString(), "--prices", prices.toString()));
    arguments.addAll(List.of(more));
    return run(arguments.toArray(String[]::new));
  }

  private static Output run(String... arguments) throws InterruptedException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ByteArrayOutputStream err = new ByteArrayOutputStream();
    int status =
        Main.run(
            List.of(arguments),
            new PrintStream(out, true, StandardCharsets.UTF_8),
            new PrintStream(err, true, StandardCharsets.UTF_8));
    return new Output(
        status, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
  }
}
