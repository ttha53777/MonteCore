package io.github.ttha53777.montecore.engine.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.ttha53777.montecore.engine.TestAssets;
import io.github.ttha53777.montecore.engine.pricing.OptionType;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ConcentrationTest {

  /** Weights are 0.5, 0.3, and 0.2, so the index is 0.25 + 0.09 + 0.04. */
  @Test
  void measuresGrossWeights() {
    Concentration concentration = Concentration.of(TestAssets.portfolio(500, -300, 200));

    assertEquals(0.38, concentration.herfindahlIndex(), 1e-15);
    assertEquals(1 / 0.38, concentration.effectiveAssets(), 1e-14);
    assertEquals(0.5, concentration.largestWeight(), 1e-15);
  }

  @Test
  void evenlySpreadPortfolioHasAsManyEffectiveAssetsAsAssets() {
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
  void rejectsPortfoliosWithoutExposure() {
    assertThrows(
        IllegalArgumentException.class, () -> Concentration.of(TestAssets.portfolio(0, 0)));
  }

  /**
   * The put's delta is -0.46017216272297102, so ten of them at a price of 100 act like a short
   * holding of 460.17, although they are worth only 37.33.
   */
  @Test
  void countsAnOptionAsTheHoldingItBehavesLike() {
    EuropeanOption puts = new EuropeanOption("PUTS", "STOCK", OptionType.PUT, 10, 100, 0.25, 0.2);
    Market market = new Market(Map.of("STOCK", 100.0), 0.02);
    LinearPosition other = new LinearPosition("OTHER", 460.172162722971);

    Portfolio unhedged = new Portfolio(List.of(puts, other), market);
    Portfolio hedged =
        new Portfolio(
            List.of(puts, new LinearPosition("STOCK", 460.172162722971 * 1.25), other), market);

    assertEquals(0.5, Concentration.of(unhedged).largestWeight(), 1e-14);
    assertEquals(0.8, Concentration.of(hedged).largestWeight(), 1e-14);
  }
}
