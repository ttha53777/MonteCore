package io.github.ttha53777.montecore.engine.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class StressScenarioTest {

  /**
   * Worked by hand, with returns that are exact in binary: the short position gains as prices fall.
   */
  @Test
  void computesTheLossOfEachPosition() {
    StressScenario scenario = new StressScenario("Crash", -0.25, -0.5, 0.125, 0);

    StressResult result = scenario.applyTo(new Portfolio(1000, -300, 200, 400));

    assertEquals(new StressResult("Crash", 75, List.of(250.0, -150.0, -25.0, 0.0)), result);
  }

  @Test
  void aTotalCollapseLosesTheWholeLongPosition() {
    assertEquals(500, new StressScenario("Default", -1).applyTo(new Portfolio(500)).loss());
  }

  @ParameterizedTest
  @ValueSource(doubles = {-1.01, -30, Double.NaN, Double.POSITIVE_INFINITY})
  void rejectsImpossibleReturns(double value) {
    assertThrows(IllegalArgumentException.class, () -> new StressScenario("Bad", 0, value));
  }

  @Test
  void rejectsPortfoliosOfAnotherSize() {
    StressScenario scenario = new StressScenario("Crash", -0.25, -0.5);

    assertThrows(IllegalArgumentException.class, () -> scenario.applyTo(new Portfolio(1000)));
  }

  @Test
  void rejectsLossesThatOverflow() {
    StressScenario scenario = new StressScenario("Spike", 10);

    assertThrows(
        ArithmeticException.class, () -> scenario.applyTo(new Portfolio(Double.MAX_VALUE)));
  }

  @Test
  void isNotAffectedByLaterChangesToTheInput() {
    double[] returns = {-0.5};
    StressScenario scenario = new StressScenario("Crash", returns);
    returns[0] = 0;

    assertEquals(50, scenario.applyTo(new Portfolio(100)).loss());
  }
}
