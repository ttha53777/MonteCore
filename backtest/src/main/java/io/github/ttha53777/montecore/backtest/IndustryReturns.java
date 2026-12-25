package io.github.ttha53777.montecore.backtest;

import io.github.ttha53777.montecore.engine.market.PriceHistory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Reads daily returns in the format of Kenneth French's data library. */
final class IndustryReturns {

  private static final String TABLE = "Average Value Weighted Returns -- Daily";

  private IndustryReturns() {}

  /**
   * Returns prices that start at 100 and have the returns in the file's first table, which are in
   * percent. The day before the first return is made up, because the file does not name it.
   */
  static PriceHistory read(Path file) throws IOException {
    List<String> lines = Files.readAllLines(file);
    int title = 0;
    while (title < lines.size() && !lines.get(title).contains(TABLE)) {
      title++;
    }
    if (title + 2 >= lines.size()) {
      throw new IOException(file + " has no table named \"" + TABLE + "\"");
    }
    String[] header = lines.get(title + 1).split(",", -1);
    List<String> industries = Arrays.stream(header).skip(1).map(String::strip).toList();

    List<LocalDate> dates = new ArrayList<>();
    List<double[]> prices = new ArrayList<>();
    double[] price = new double[industries.size()];
    Arrays.fill(price, 100);
    prices.add(price);
    for (String line : lines.subList(title + 2, lines.size())) {
      if (line.isBlank()) {
        break;
      }
      String[] fields = line.split(",", -1);
      if (fields.length != header.length) {
        throw new IOException(file + ": expected " + header.length + " columns: " + line);
      }
      LocalDate date = LocalDate.parse(fields[0].strip(), DateTimeFormatter.BASIC_ISO_DATE);
      price = price.clone();
      for (int i = 0; i < price.length; i++) {
        double percent = Double.parseDouble(fields[i + 1].strip());
        if (percent < -99) { // The library's code for missing data.
          throw new IOException(file + ": a return is missing on " + date);
        }
        price[i] *= 1 + percent / 100;
      }
      if (dates.isEmpty()) {
        dates.add(date.minusDays(1));
      }
      dates.add(date);
      prices.add(price);
    }
    return new PriceHistory(industries, dates, prices.toArray(double[][]::new));
  }
}
