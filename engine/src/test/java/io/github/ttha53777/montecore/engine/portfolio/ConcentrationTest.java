package io.github.ttha53777.montecore.engine.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.ttha53777.montecore.engine.TestAssets;
import org.junit.jupiter.api.Test;

class ConcentrationTest {

  /** Weights are 0.5, 0.3, and 0.2, so the index is 0.25 + 0.09 + 0.04. */
  @Test
  void measuresGrossWeights() {
    Concentration concentration = Concentration.of(TestAssets.portfolio(500, -300, 200));

    assertEquals(0.38, concentration.herfindahlIndex(), 1e-15);
    assertEquals(1 / 0.38, concentration.effectivePositions(), 1e-14);
    assertEquals(0.5, concentration.largestWeight(), 1e-15);
  }

  @Test
  void evenlySpreadPortfolioHasAsManyEffectivePositionsAsPositions() {
    assertEquals(
        new Concentration(0.25, 4, 0.25), Concentration.of(TestAssets.portfolio(10, 10, -10, 10)));
  }

  @Test
  void handlesExtremeValuesWithoutOverflow() {
    assertEquals(
        new Concentration(0.5, 2, 0.5),
        Concentration.of(TestAssets.portfolio(Double.MAX_VALUE, Double.MAX_VALUE)));
  }

  @Test
  void rejectsPortfoliosWithoutValue() {
    assertThrows(
        IllegalArgumentException.class, () -> Concentration.of(TestAssets.portfolio(0, 0)));
  }
}
