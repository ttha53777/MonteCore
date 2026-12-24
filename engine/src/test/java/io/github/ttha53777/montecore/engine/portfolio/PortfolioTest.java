package io.github.ttha53777.montecore.engine.portfolio;

import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PortfolioTest {

  @Test
  void rejectsEmptyPortfoliosAndRepeatedAssets() {
    assertThrows(IllegalArgumentException.class, () -> new Portfolio(List.of()));
    assertThrows(
        IllegalArgumentException.class,
        () -> new Portfolio(List.of(new Position("A", 1), new Position("A", 2))));
  }

  /** Names with stray spaces look right when printed but would never match another source. */
  @ParameterizedTest
  @ValueSource(strings = {"", " ", " A", "A "})
  void rejectsNamesThatCouldNotBeMatched(String name) {
    assertThrows(
        IllegalArgumentException.class, () -> new Portfolio(List.of(new Position(name, 1))));
  }
}
