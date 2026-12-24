package io.github.ttha53777.montecore.engine.market;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class PriceHistoryTest {

  private static final LocalDate MONDAY = LocalDate.of(2024, 1, 1);
  private static final List<LocalDate> DATES = List.of(MONDAY, MONDAY.plusDays(1));

  @Test
  void selectsAssetsByNameInTheRequestedOrder() {
    PriceHistory history =
        new PriceHistory(List.of("A", "B", "C"), DATES, new double[][] {{1, 2, 3}, {4, 5, 6}});

    PriceHistory selected = history.select(List.of("C", "A"));

    assertEquals(List.of("C", "A"), selected.assets());
    assertEquals(DATES, selected.dates());
    assertEquals(3, selected.price(0, 0));
    assertEquals(4, selected.price(1, 1));
    assertThrows(IllegalArgumentException.class, () -> history.select(List.of("A", "D")));
  }

  @Test
  void rejectsInvalidHistories() {
    double[][] prices = {{1}, {2}};
    assertRejected(List.of(MONDAY), new double[][] {{1}});
    assertRejected(DATES, new double[][] {{1}});
    assertRejected(DATES, new double[][] {{1}, {1, 2}});
    assertRejected(DATES, new double[][] {{1}, {0}});
    assertRejected(DATES, new double[][] {{1}, {Double.NaN}});
    assertRejected(List.of(MONDAY, MONDAY), prices);
    assertRejected(DATES.reversed(), prices);
  }

  private static void assertRejected(List<LocalDate> dates, double[][] prices) {
    assertThrows(
        IllegalArgumentException.class, () -> new PriceHistory(List.of("A"), dates, prices));
  }
}
