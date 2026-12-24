package io.github.ttha53777.montecore.data;

import io.github.ttha53777.montecore.engine.market.PriceHistory;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Reads price histories from CSV files.
 *
 * <p>The first line is {@code date} followed by the asset names. Every other line has an ISO date,
 * such as 2024-01-31, and one price per asset, with the oldest date first. Files are UTF-8, and
 * quoted fields are not supported.
 *
 * <p>A missing price is an error. Filling gaps would invent a day without risk, so that choice is
 * left to whoever prepares the data.
 */
public final class PriceCsv {

  private static final String BYTE_ORDER_MARK = "﻿";

  private PriceCsv() {}

  /**
   * Reads a file.
   *
   * @throws IOException if the file cannot be read or is not valid; the message names the line
   *     where possible
   */
  public static PriceHistory read(Path file) throws IOException {
    List<String> lines = Files.readAllLines(file);
    if (lines.isEmpty()) {
      throw new IOException(file + " is empty");
    }
    // Spreadsheet programs often add a byte order mark.
    String[] header = split(lines.get(0).replaceFirst("^" + BYTE_ORDER_MARK, ""), file, 1);
    if (!header[0].equals("date")) {
      throw invalid(file, 1, "the first column must be named date, not \"" + header[0] + "\"");
    }

    List<LocalDate> dates = new ArrayList<>();
    double[][] prices = new double[lines.size() - 1][header.length - 1];
    for (int row = 0; row < prices.length; row++) {
      int lineNumber = row + 2;
      String[] fields = split(lines.get(row + 1), file, lineNumber);
      if (fields.length != header.length) {
        throw invalid(
            file, lineNumber, "expected " + header.length + " columns, found " + fields.length);
      }
      try {
        dates.add(LocalDate.parse(fields[0]));
      } catch (DateTimeException e) {
        throw invalid(file, lineNumber, "invalid date \"" + fields[0] + "\"");
      }
      for (int column = 1; column < fields.length; column++) {
        prices[row][column - 1] = parsePrice(fields[column], header[column], file, lineNumber);
      }
    }

    try {
      return new PriceHistory(Arrays.asList(header).subList(1, header.length), dates, prices);
    } catch (IllegalArgumentException e) {
      throw new IOException(file + ": " + e.getMessage(), e);
    }
  }

  private static String[] split(String line, Path file, int lineNumber) throws IOException {
    if (line.contains("\"")) {
      throw invalid(file, lineNumber, "quoted fields are not supported");
    }
    return line.split(",", -1);
  }

  private static double parsePrice(String text, String asset, Path file, int lineNumber)
      throws IOException {
    try {
      // BigDecimal accepts only plain decimal numbers. Double.parseDouble would also accept "NaN".
      double price = new BigDecimal(text).doubleValue();
      if (price > 0 && Double.isFinite(price)) {
        return price;
      }
    } catch (NumberFormatException e) {
      // Reported below, together with prices that are out of range.
    }
    throw invalid(file, lineNumber, "invalid price for " + asset + ": \"" + text + "\"");
  }

  private static IOException invalid(Path file, int lineNumber, String problem) {
    return new IOException(file + ", line " + lineNumber + ": " + problem);
  }
}
