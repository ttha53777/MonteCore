package io.github.ttha53777.montecore.engine.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
              new Position("STOCK", 1000), new Position("SHORT", -300), new Position("CASH", 400)));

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
    Portfolio huge = new Portfolio(List.of(new Position("STOCK", Double.MAX_VALUE)));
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
}
