package io.github.ttha53777.montecore.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.ttha53777.montecore.engine.market.PriceHistory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PriceCsvTest {

  @TempDir private Path directory;

  @Test
  void readsDatesNamesAndPrices() throws IOException {
    PriceHistory history = read("date,A,B\n2024-01-31,1.5,20\n2024-02-01,1.25,2e1\n");

    assertEquals(List.of("A", "B"), history.assets());
    assertEquals(List.of(LocalDate.of(2024, 1, 31), LocalDate.of(2024, 2, 1)), history.dates());
    assertEquals(1.25, history.price(1, 0));
    assertEquals(20, history.price(1, 1));
  }

  @Test
  void readsFilesSavedBySpreadsheetPrograms() throws IOException {
    PriceHistory history = read("﻿date,A\r\n2024-01-31,1\r\n2024-02-01,2\r\n");

    assertEquals(List.of("A"), history.assets());
    assertEquals(2, history.price(1, 0));
  }

  /** Each case breaks one thing in a valid file. The message must say where the problem is. */
  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          Date,A;2024-01-01,1;2024-01-02,2 | line 1
          date,"A";2024-01-01,1;2024-01-02,2 | line 1
          date,A;2024-01-01,1;2024-01-02 | line 3
          date,A;2024-01-01,1;2024-01-02,2,3 | line 3
          date,A;2024-01-01,1;;2024-01-02,2 | line 3
          date,A;2024-01-01,1;01/02/2024,2 | line 3
          date,A;2024-01-01,1;2024-02-30,2 | line 3
          date,A;2024-01-01,;2024-01-02,2 | line 2
          date,A;2024-01-01,0;2024-01-02,2 | line 2
          date,A;2024-01-01,-1;2024-01-02,2 | line 2
          date,A;2024-01-01,NaN;2024-01-02,2 | line 2
          date,A;2024-01-01,1e999;2024-01-02,2 | line 2
          date,A;2024-01-02,1;2024-01-01,2 | ascending
          date,A,A;2024-01-01,1,1;2024-01-02,2,2 | more than once
          date,A;2024-01-01,1 | two dates
          date;2024-01-01;2024-01-02 | one asset
          """)
  void rejectsInvalidFiles(String content, String expectedInMessage) {
    String message =
        assertThrows(IOException.class, () -> read(content.replace(';', '\n'))).getMessage();
    assertTrue(message.contains(expectedInMessage), message);
    assertTrue(message.contains("prices.csv"), message);
  }

  @Test
  void rejectsEmptyFiles() {
    assertThrows(IOException.class, () -> read(""));
  }

  private PriceHistory read(String content) throws IOException {
    return PriceCsv.read(Files.writeString(directory.resolve("prices.csv"), content));
  }
}
