package io.github.ttha53777.montecore.engine.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.ttha53777.montecore.engine.pricing.OptionType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class StressScenarioTest {

  private static final Portfolio PORTFOLIO =
      new Portfolio(
          List.of(
              new LinearPosition("STOCK", 1000),
              new LinearPosition("SHORT", -300),
              new LinearPosition("CASH", 400)));

  /** Worked by hand, with returns that are exact in binary. The short position gains. */
  @Test
  void computesTheLossOfEachPositionAndLeavesOthersUnchanged() {
    StressScenario scenario = new StressScenario("Crash", Map.of("SHORT", -0.5, "STOCK", -0.25));

    assertEquals(
        new StressResult(
            "Crash",
            100,
            List.of(
                new PositionLoss("STOCK", 250),
                new PositionLoss("SHORT", -150),
                new PositionLoss("CASH", 0))),
        scenario.applyTo(PORTFOLIO));
  }

  @Test
  void aTotalCollapseLosesTheWholeLongPosition() {
    assertEquals(
        1000, new StressScenario("Default", Map.of("STOCK", -1.0)).applyTo(PORTFOLIO).loss());
  }

  @ParameterizedTest
  @ValueSource(doubles = {-1.01, -30, Double.NaN, Double.POSITIVE_INFINITY})
  void rejectsImpossibleReturns(double value) {
    Map<String, Double> returns = Map.of("STOCK", value);

    assertThrows(IllegalArgumentException.class, () -> new StressScenario("Bad", returns));
  }

  @Test
  void rejectsAssetsThatThePortfolioDoesNotHold() {
    StressScenario misspelled = new StressScenario("Crash", Map.of("STOKC", -0.3));

    String message =
        assertThrows(IllegalArgumentException.class, () -> misspelled.applyTo(PORTFOLIO))
            .getMessage();
    assertTrue(message.contains("STOKC"), message);
  }

  @Test
  void rejectsLossesThatOverflow() {
    Portfolio huge = new Portfolio(List.of(new LinearPosition("STOCK", Double.MAX_VALUE)));
    StressScenario scenario = new StressScenario("Spike", Map.of("STOCK", 10.0));

    assertThrows(ArithmeticException.class, () -> scenario.applyTo(huge));
  }

  @Test
  void isNotAffectedByLaterChangesToTheInput() {
    Map<String, Double> returns = new HashMap<>(Map.of("STOCK", -0.5));
    StressScenario scenario = new StressScenario("Crash", returns);
    returns.put("STOCK", 0.0);

    assertEquals(500, scenario.applyTo(PORTFOLIO).loss());
  }

  /** Expected values come from {@code src/test/reference/option_values.py}. */
  @Test
  void repricesOptionsAfterPriceAndVolatilityChange() {
    double before = 3.733407687337014;
    double after = 20.294739772539;
    StressScenario crash = new StressScenario("Crash", Map.of("STOCK", -0.2), 0.15);

    StressResult result = crash.applyTo(stockAndSoldPuts());

    assertEquals(200, result.positionLosses().get(0).loss(), 1e-12);
    assertEquals("PUTS", result.positionLosses().get(1).position());
    assertEquals(10 * (after - before), result.positionLosses().get(1).loss(), 1e-12);
    assertEquals(200 + 10 * (after - before), result.loss(), 1e-12);
  }

  @Test
  void nothingIsLostWhenNothingChanges() {
    assertEquals(0, new StressScenario("Calm", Map.of()).applyTo(stockAndSoldPuts()).loss());
  }

  /** A worthless asset makes a put worth its discounted strike. */
  @Test
  void repricesOptionsOnAnAssetThatCollapses() {
    double after = 100 * Math.exp(-0.02 * 0.25);

    StressResult result =
        new StressScenario("Default", Map.of("STOCK", -1.0)).applyTo(stockAndSoldPuts());

    assertEquals(10 * (after - 3.733407687337014), result.positionLosses().get(1).loss(), 1e-11);
  }

  @Test
  void rejectsVolatilityChangesThatCannotBeUsed() {
    StressScenario tooLow = new StressScenario("Calm", Map.of(), -0.2);

    assertThrows(IllegalArgumentException.class, () -> tooLow.applyTo(stockAndSoldPuts()));
    assertThrows(
        IllegalArgumentException.class, () -> new StressScenario("Bad", Map.of(), Double.NaN));
  }

  private static Portfolio stockAndSoldPuts() {
    return new Portfolio(
        List.of(
            new LinearPosition("STOCK", 1000),
            new EuropeanOption("PUTS", "STOCK", OptionType.PUT, -10, 100, 0.25, 0.2)),
        new Market(Map.of("STOCK", 100.0), 0.02));
  }
}
