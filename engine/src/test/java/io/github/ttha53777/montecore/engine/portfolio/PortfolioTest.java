package io.github.ttha53777.montecore.engine.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.ttha53777.montecore.engine.pricing.OptionType;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PortfolioTest {

  @Test
  void rejectsEmptyPortfoliosAndRepeatedNames() {
    assertThrows(IllegalArgumentException.class, () -> new Portfolio(List.of()));
    assertThrows(
        IllegalArgumentException.class,
        () -> new Portfolio(List.of(new LinearPosition("A", 1), new LinearPosition("A", 2))));
  }

  /** Names with stray spaces look right when printed but would never match another source. */
  @ParameterizedTest
  @ValueSource(strings = {"", " ", " A", "A "})
  void rejectsNamesThatCouldNotBeMatched(String name) {
    assertThrows(
        IllegalArgumentException.class, () -> new Portfolio(List.of(new LinearPosition(name, 1))));
  }

  @Test
  void listsEachAssetOnceWhenItHasSeveralPositions() {
    Portfolio portfolio =
        new Portfolio(
            List.of(new LinearPosition("B", 1), put("P1", "A"), put("P2", "B")),
            new Market(Map.of("A", 100.0, "B", 50.0), 0));

    assertEquals(List.of("B", "A"), portfolio.assets());
    assertEquals(List.of("B", "P1", "P2"), portfolio.positionNames());
  }

  @Test
  void rejectsOptionsWithoutAPrice() {
    Market market = new Market(Map.of("OTHER", 1.0), 0);

    assertThrows(
        IllegalArgumentException.class, () -> new Portfolio(List.of(put("P", "A")), market));
    assertThrows(IllegalArgumentException.class, () -> new Portfolio(List.of(put("P", "A"))));
  }

  @ParameterizedTest
  @ValueSource(doubles = {0, -1, Double.NaN, Double.POSITIVE_INFINITY})
  void rejectsInvalidOptionTermsAndPrices(double value) {
    assertThrows(IllegalArgumentException.class, () -> option(1, value, 1, 0.2));
    assertThrows(IllegalArgumentException.class, () -> option(1, 100, value, 0.2));
    assertThrows(IllegalArgumentException.class, () -> option(1, 100, 1, value));
    assertThrows(IllegalArgumentException.class, () -> new Market(Map.of("A", value), 0));
  }

  @Test
  void rejectsQuantitiesAndRatesThatAreNotFinite() {
    assertThrows(IllegalArgumentException.class, () -> option(Double.NaN, 100, 1, 0.2));
    assertThrows(IllegalArgumentException.class, () -> new Market(Map.of(), Double.NaN));
  }

  private static EuropeanOption put(String name, String asset) {
    return new EuropeanOption(name, asset, OptionType.PUT, 1, 100, 1, 0.2);
  }

  private static EuropeanOption option(
      double quantity, double strike, double years, double volatility) {
    return new EuropeanOption("P", "A", OptionType.PUT, quantity, strike, years, volatility);
  }
}
