package io.github.ttha53777.montecore.engine.portfolio;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.ttha53777.montecore.engine.pricing.BlackScholes;
import io.github.ttha53777.montecore.engine.pricing.OptionType;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class WorstOfOptionTest {

  private static final Market MARKET = new Market(Map.of("A", 80.0, "B", 60.0), 0.02);
  private static final double[][] CORRELATION = {{1, 0.5}, {0.5, 1}};

  /** One asset makes this ten European puts, with a strike of 0.9 times the reference price. */
  @Test
  void withOneAssetActsLikeAEuropeanOption() {
    Portfolio portfolio =
        new Portfolio(
            List.of(
                new WorstOfOption(
                    "W",
                    OptionType.PUT,
                    1000,
                    0.9,
                    0.5,
                    List.of(new Underlying("A", 100, 0.3)),
                    new double[][] {{1}})),
            MARKET,
            new PricingSettings(1_000_000, 1));

    double value = 10 * BlackScholes.value(OptionType.PUT, 80, 90, 0.5, 0.3, 0.02);
    double delta = 10 * BlackScholes.delta(OptionType.PUT, 80, 90, 0.5, 0.3, 0.02);
    assertEquals(value, portfolio.currentValue(0), 0.4);
    assertEquals(delta * 80, portfolio.assetExposures()[0], 1.5);

    StressResult crash = new StressScenario("Crash", Map.of("A", -0.25), 0.1).applyTo(portfolio);
    double after = 10 * BlackScholes.value(OptionType.PUT, 60, 90, 0.5, 0.4, 0.02);
    assertEquals(value - after, crash.loss(), 0.4);
  }

  /** The asset order differs between the option and the portfolio, and so do reference prices. */
  @Test
  void matchesAssetsByName() {
    Portfolio portfolio =
        new Portfolio(
            List.of(
                new LinearPosition("B", 100),
                option(OptionType.PUT, 0.5, new Underlying("A", 100, 0.2), underlying("B", 0.2))),
            MARKET,
            new PricingSettings(100, 1));
    double[] losses = new double[2];

    // At expiry A stands at 40 of 100 and B at 60 of 50, so the put pays 0.9 - 0.4.
    assertEquals(List.of("B", "A"), portfolio.assets());
    portfolio.computeLosses(new double[] {0, -0.5}, 0.5, 0, losses);
    assertEquals(portfolio.currentValue(1) - 500, losses[1], 1e-10);
  }

  /** A is at 0.72 of its reference price after its fall, and B at 1.2. */
  @Test
  void valuesTheAssetThatMattersMostByFormula() {
    double[] returns = {-0.1, 0};
    for (OptionType type : OptionType.values()) {
      Portfolio portfolio =
          new Portfolio(
              List.of(option(type, 0.5, new Underlying("A", 100, 0.3), underlying("B", 0.2))),
              MARKET,
              new PricingSettings(100_000, 1));

      double value = portfolio.singleAssetValue(0, returns, 0.25);

      assertEquals(BlackScholes.value(type, 0.72, 0.9, 0.25, 0.3, 0.02), value, 1e-15);
      // The pricing error is far smaller than the difference that the second asset makes.
      double worstOf = (portfolio.currentValue(0) - portfolio.loss(0, returns, 0.25, 0)) / 1000;
      assertTrue(type == OptionType.PUT ? worstOf > value - 1e-3 : worstOf < value + 1e-3);
    }
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new Portfolio(List.of(new LinearPosition("A", 1)))
                .singleAssetValue(0, new double[1], 0));
  }

  @Test
  void nothingIsLostWhenNothingChanges() {
    assertEquals(0, new StressScenario("Calm", Map.of()).applyTo(portfolio(1)).loss());
  }

  @Test
  void theSeedSelectsTheRandomNumbers() {
    assertEquals(portfolio(1).currentValue(0), portfolio(1).currentValue(0));
    assertNotEquals(portfolio(1).currentValue(0), portfolio(2).currentValue(0));
  }

  @Test
  void needsPricingSettingsAndEveryPrice() {
    List<Position> positions =
        List.of(option(OptionType.PUT, 0.5, underlying("A", 0.2), underlying("B", 0.2)));

    String message =
        assertThrows(IllegalArgumentException.class, () -> new Portfolio(positions, MARKET))
            .getMessage();
    assertTrue(message.contains("pricing settings"), message);
    Market incomplete = new Market(Map.of("A", 80.0), 0.02);
    assertThrows(
        IllegalArgumentException.class,
        () -> new Portfolio(positions, incomplete, new PricingSettings(100, 1)));
    assertThrows(IllegalArgumentException.class, () -> new PricingSettings(0, 1));
  }

  @Test
  void checksExpiryAndEveryVolatility() {
    Portfolio portfolio = portfolio(1);
    StressScenario tooLow = new StressScenario("Calm", Map.of(), -0.2);

    assertThrows(IllegalArgumentException.class, () -> portfolio.requireNoExpiryBefore(0.51));
    assertThrows(IllegalArgumentException.class, () -> tooLow.applyTo(portfolio));
  }

  @ParameterizedTest
  @ValueSource(doubles = {0, -1, Double.NaN, Double.POSITIVE_INFINITY})
  void rejectsInvalidTerms(double value) {
    assertThrows(IllegalArgumentException.class, () -> new Underlying("A", value, 0.2));
    assertThrows(IllegalArgumentException.class, () -> new Underlying("A", 100, value));
    assertThrows(
        IllegalArgumentException.class, () -> option(OptionType.PUT, value, underlying("A", 0.2)));
  }

  @Test
  void rejectsRepeatedAssetsAndInvalidCorrelations() {
    assertThrows(
        IllegalArgumentException.class,
        () -> option(OptionType.PUT, 1, underlying("A", 0.2), underlying("A", 0.3)));
    assertThrows(
        IllegalArgumentException.class, () -> option(OptionType.PUT, 1, underlying("A", 0.2)));
  }

  /**
   * The option lists A before B, and the portfolio's assets are in the order given by the stock.
   */
  @Test
  void countsTowardsTheExposureOfEachAsset() {
    double[] sameOrder = exposuresWithStock("A", 0);
    double[] otherOrder = exposuresWithStock("B", 100);

    assertArrayEquals(new double[] {sameOrder[1] + 100, sameOrder[0]}, otherOrder, 1e-12);
  }

  private static double[] exposuresWithStock(String asset, double marketValue) {
    return new Portfolio(
            List.of(
                new LinearPosition(asset, marketValue),
                option(OptionType.PUT, 0.5, underlying("A", 0.3), underlying("B", 0.2))),
            MARKET,
            new PricingSettings(1000, 1))
        .assetExposures();
  }

  private static Portfolio portfolio(long seed) {
    return new Portfolio(
        List.of(option(OptionType.PUT, 0.5, underlying("A", 0.3), underlying("B", 0.2))),
        MARKET,
        new PricingSettings(1000, seed));
  }

  private static Underlying underlying(String asset, double volatility) {
    return new Underlying(asset, 50, volatility);
  }

  private static WorstOfOption option(OptionType type, double years, Underlying... underlyings) {
    return new WorstOfOption("W", type, 1000, 0.9, years, List.of(underlyings), CORRELATION);
  }
}
