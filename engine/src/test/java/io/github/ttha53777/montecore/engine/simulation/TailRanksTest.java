package io.github.ttha53777.montecore.engine.simulation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class TailRanksTest {

  /** With 100 paths beyond VaR, VaR itself is the 101st worst loss, whatever the confidence. */
  @ParameterizedTest
  @CsvSource({"1000, 0.9", "2000, 0.95", "10000, 0.99", "100000, 0.999"})
  void wholeTailsAreNotShiftedByBinaryRounding(long paths, double confidence) {
    TailRanks ranks = TailRanks.of(paths, confidence);

    assertEquals(100, ranks.tailPaths());
    assertEquals(100, ranks.wholeTailPaths());
    assertEquals(101, ranks.valueAtRisk());
  }

  @Test
  void fractionalTailsKeepTheirFraction() {
    TailRanks ranks = TailRanks.of(1050, 0.99);

    assertEquals(10.5, ranks.tailPaths());
    assertEquals(10, ranks.wholeTailPaths());
    assertEquals(11, ranks.valueAtRisk());
  }

  /** The margin is 1.96 * sqrt(10000 * 0.01 * 0.99) = 19.50 ranks. */
  @Test
  void intervalRanksAreRoundedOutward() {
    TailRanks ranks = TailRanks.of(10_000, 0.99);

    assertEquals(80, ranks.upper());
    assertEquals(121, ranks.lower());
  }

  @ParameterizedTest
  @ValueSource(doubles = {0.01, 0.5, 0.95, 0.975, 0.99, 0.999})
  void findsTheSmallestPathCountForAnInterval(double confidence) {
    int minimum = TailRanks.minimumPaths(confidence);

    TailRanks unused = TailRanks.of(minimum, confidence);
    assertThrows(IllegalArgumentException.class, () -> TailRanks.of(minimum - 1, confidence));
  }

  @Test
  void rejectsPathCountsTooSmallForAnInterval() {
    assertThrows(IllegalArgumentException.class, () -> TailRanks.of(100, 0.99));
    assertThrows(IllegalArgumentException.class, () -> TailRanks.of(100, 0.01));
  }
}
