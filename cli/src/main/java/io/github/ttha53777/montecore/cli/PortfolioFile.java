package io.github.ttha53777.montecore.cli;

import io.github.ttha53777.montecore.engine.market.PriceHistory;
import io.github.ttha53777.montecore.engine.portfolio.EuropeanOption;
import io.github.ttha53777.montecore.engine.portfolio.LinearPosition;
import io.github.ttha53777.montecore.engine.portfolio.Market;
import io.github.ttha53777.montecore.engine.portfolio.Portfolio;
import io.github.ttha53777.montecore.engine.portfolio.Position;
import io.github.ttha53777.montecore.engine.portfolio.PricingSettings;
import io.github.ttha53777.montecore.engine.portfolio.StressScenario;
import io.github.ttha53777.montecore.engine.portfolio.Underlying;
import io.github.ttha53777.montecore.engine.portfolio.WorstOfOption;
import io.github.ttha53777.montecore.engine.pricing.OptionType;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A portfolio and scenarios, read from a JSON file and valued at the last prices of a history.
 *
 * <p>Time to expiry is counted from the last price and never from today, because the same files
 * must always give the same result.
 */
record PortfolioFile(Portfolio portfolio, List<StressScenario> scenarios) {

  private static final double CALENDAR_DAYS_PER_YEAR = 365;

  private static final JsonMapper MAPPER =
      JsonMapper.builder()
          .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
          .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
          .build();

  /**
   * Reads a file.
   *
   * @param pricing how to value options that have no formula
   */
  static PortfolioFile read(Path file, PriceHistory history, PricingSettings pricing)
      throws IOException, InputException {
    return new Reader(file, history).read(pricing);
  }

  private static final class Reader {
    private final Path file;
    private final Map<String, Double> prices = new HashMap<>();
    private final LocalDate today;

    Reader(Path file, PriceHistory history) {
      this.file = file;
      int last = history.dates().size() - 1;
      this.today = history.dates().get(last);
      for (int i = 0; i < history.assets().size(); i++) {
        prices.put(history.assets().get(i), history.price(last, i));
      }
    }

    PortfolioFile read(PricingSettings pricing) throws IOException, InputException {
      Fields root =
          new Fields(parse(), file.toString(), Set.of("riskFreeRate", "positions", "scenarios"));
      List<Position> positions = new ArrayList<>();
      for (JsonNode node : root.list("positions")) {
        positions.add(position(node, positions.size() + 1));
      }
      if (positions.isEmpty()) {
        throw root.problem("there are no positions");
      }
      boolean options = positions.stream().anyMatch(p -> !(p instanceof LinearPosition));
      double rate = options ? root.number("riskFreeRate") : root.number("riskFreeRate", 0);
      try {
        Portfolio portfolio = new Portfolio(positions, new Market(prices, rate), pricing);
        return new PortfolioFile(portfolio, scenarios(root));
      } catch (IllegalArgumentException e) {
        throw new InputException(file + ": " + e.getMessage(), e);
      }
    }

    private JsonNode parse() throws IOException, InputException {
      byte[] bytes = Files.readAllBytes(file);
      try {
        return MAPPER.readTree(bytes);
      } catch (JacksonException e) {
        String line = e.getLocation() == null ? "" : ", line " + e.getLocation().getLineNr();
        throw new InputException(file + line + ": " + e.getOriginalMessage(), e);
      }
    }

    private Position position(JsonNode node, int number) throws InputException {
      String place = file + ": position " + number;
      Fields.requireObject(node, place);
      JsonNode label = node.has("name") ? node.get("name") : node.get("asset");
      if (label != null && label.isString()) {
        place += " (" + label.stringValue() + ")";
      }
      String type = node.path("type").asString("");
      try {
        return switch (type) {
          case "holding" ->
              holding(new Fields(node, place, Set.of("type", "name", "asset", "quantity")));
          case "european-option" ->
              europeanOption(
                  new Fields(
                      node,
                      place,
                      Set.of(
                          "type",
                          "name",
                          "asset",
                          "option",
                          "quantity",
                          "strike",
                          "expiry",
                          "impliedVolatility")));
          case "worst-of-option" ->
              worstOfOption(
                  new Fields(
                      node,
                      place,
                      Set.of(
                          "type",
                          "name",
                          "option",
                          "notional",
                          "strike",
                          "expiry",
                          "underlyings",
                          "correlation")),
                  place);
          default ->
              throw new InputException(
                  place + ": type must be holding, european-option, or worst-of-option");
        };
      } catch (IllegalArgumentException e) {
        throw new InputException(place + ": " + e.getMessage(), e);
      }
    }

    private Position holding(Fields fields) throws InputException {
      String asset = asset(fields);
      return new LinearPosition(
          name(fields, asset), asset, fields.number("quantity") * prices.get(asset));
    }

    private Position europeanOption(Fields fields) throws InputException {
      String asset = asset(fields);
      return new EuropeanOption(
          name(fields, asset),
          asset,
          optionType(fields),
          fields.number("quantity"),
          fields.number("strike"),
          yearsToExpiry(fields),
          fields.number("impliedVolatility"));
    }

    private Position worstOfOption(Fields fields, String place) throws InputException {
      List<Underlying> underlyings = new ArrayList<>();
      for (JsonNode node : fields.list("underlyings")) {
        Fields underlying =
            new Fields(
                node,
                place + ": underlying " + (underlyings.size() + 1),
                Set.of("asset", "referencePrice", "impliedVolatility"));
        underlyings.add(
            new Underlying(
                asset(underlying),
                underlying.number("referencePrice"),
                underlying.number("impliedVolatility")));
      }
      return new WorstOfOption(
          fields.text("name"),
          optionType(fields),
          fields.number("notional"),
          fields.number("strike"),
          yearsToExpiry(fields),
          underlyings,
          fields.matrix("correlation"));
    }

    private static String name(Fields fields, String asset) throws InputException {
      return fields.has("name") ? fields.text("name") : asset;
    }

    private String asset(Fields fields) throws InputException {
      String asset = fields.text("asset");
      if (!prices.containsKey(asset)) {
        throw fields.problem("the price file has no column named " + asset);
      }
      return asset;
    }

    private static OptionType optionType(Fields fields) throws InputException {
      return switch (fields.text("option")) {
        case "call" -> OptionType.CALL;
        case "put" -> OptionType.PUT;
        default -> throw fields.problem("option must be call or put");
      };
    }

    private double yearsToExpiry(Fields fields) throws InputException {
      LocalDate expiry = fields.date("expiry");
      if (!expiry.isAfter(today)) {
        throw fields.problem("expiry " + expiry + " is not after the last price, " + today);
      }
      return ChronoUnit.DAYS.between(today, expiry) / CALENDAR_DAYS_PER_YEAR;
    }

    private List<StressScenario> scenarios(Fields root) throws InputException {
      List<StressScenario> scenarios = new ArrayList<>();
      if (!root.has("scenarios")) {
        return scenarios;
      }
      for (JsonNode node : root.list("scenarios")) {
        String place = file + ": scenario " + (scenarios.size() + 1);
        Fields fields = new Fields(node, place, Set.of("name", "changes", "volatilityChange"));
        JsonNode changes = fields.required("changes");
        Fields.requireObject(changes, place + ": changes");
        Fields byAsset = new Fields(changes, place, Set.copyOf(changes.propertyNames()));
        Map<String, Double> returns = new HashMap<>();
        for (String asset : changes.propertyNames()) {
          returns.put(asset, byAsset.number(asset));
        }
        scenarios.add(
            new StressScenario(fields.text("name"), returns, fields.number("volatilityChange", 0)));
      }
      return scenarios;
    }
  }
}
