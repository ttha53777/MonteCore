package io.github.ttha53777.montecore.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.ttha53777.montecore.engine.market.PriceHistory;
import io.github.ttha53777.montecore.engine.portfolio.Portfolio;
import io.github.ttha53777.montecore.engine.portfolio.Position;
import io.github.ttha53777.montecore.engine.simulation.HistoricalSimulation;
import io.github.ttha53777.montecore.engine.simulation.SimulationResult;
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

  /**
   * Runs the whole path from file to risk. The expected values come from {@code
   * src/test/reference/historical_result.py}, which computes them separately with exact fractions.
   */
  @Test
  void historicalSimulationOfTheSyntheticDatasetMatchesTheReference() throws IOException {
    PriceHistory history =
        PriceCsv.read(Path.of(System.getProperty("montecore.datasets"), "synthetic-prices.csv"));
    Portfolio portfolio =
        new Portfolio(
            List.of(
                new Position("BOND", 40_000),
                new Position("TECH_A", 25_000),
                new Position("TECH_C", -10_000)));

    SimulationResult result = HistoricalSimulation.run(portfolio, history, 0.99);

    assertEquals(1085.0839103233184, result.risk().valueAtRisk(), 1e-8);
    assertEquals(952.7919276616918, result.risk().valueAtRiskLower(), 1e-8);
    assertEquals(1277.568252348353, result.risk().valueAtRiskUpper(), 1e-8);
    assertEquals(1463.861463821931, result.risk().expectedShortfall(), 1e-8);
    double[] contributions = {269.0426945865967, 1702.0761727235288, -507.2574034881945};
    for (int i = 0; i < contributions.length; i++) {
      assertEquals(contributions[i], result.contributions().get(i).expectedShortfall(), 1e-8);
    }
  }

  private PriceHistory read(String content) throws IOException {
    return PriceCsv.read(Files.writeString(directory.resolve("prices.csv"), content));
  }
}
