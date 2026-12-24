package io.github.ttha53777.montecore.engine.market;

import io.github.ttha53777.montecore.engine.portfolio.AssetNames;
import java.time.LocalDate;
import java.util.List;

/**
 * Past prices of a set of assets on the same dates.
 *
 * <p>Prices must already be adjusted for splits and dividends. An unadjusted split looks like a
 * crash.
 */
public final class PriceHistory {

  private final List<String> assets;
  private final List<LocalDate> dates;
  private final double[][] prices;

  /**
   * Creates a history.
   *
   * @param dates at least two dates, in ascending order
   * @param prices one row per date, each with one positive price per asset
   */
  public PriceHistory(List<String> assets, List<LocalDate> dates, double[][] prices) {
    this.assets = AssetNames.copyOf(assets);
    this.dates = List.copyOf(dates);
    if (dates.size() < 2) {
      throw new IllegalArgumentException("At least two dates are required: " + dates.size());
    }
    if (prices.length != dates.size()) {
      throw new IllegalArgumentException(
          "Expected one row of prices per date: " + prices.length + " rows, " + dates.size());
    }
    this.prices = new double[prices.length][];
    for (int row = 0; row < prices.length; row++) {
      LocalDate date = dates.get(row);
      if (row > 0 && !date.isAfter(dates.get(row - 1))) {
        throw new IllegalArgumentException(
            "Dates must be in ascending order without repeats: "
                + dates.get(row - 1)
                + ", "
                + date);
      }
      if (prices[row].length != assets.size()) {
        throw new IllegalArgumentException(
            "Expected " + assets.size() + " prices on " + date + ": " + prices[row].length);
      }
      for (int asset = 0; asset < assets.size(); asset++) {
        double price = prices[row][asset];
        if (!(price > 0 && Double.isFinite(price))) {
          throw new IllegalArgumentException(
              "Price of " + assets.get(asset) + " on " + date + " must be positive: " + price);
        }
      }
      this.prices[row] = prices[row].clone();
    }
  }

  /** Returns the asset names, in column order. */
  public List<String> assets() {
    return assets;
  }

  /** Returns the dates, in ascending order. */
  public List<LocalDate> dates() {
    return dates;
  }

  /** Returns the price in the given row and column. */
  public double price(int date, int asset) {
    return prices[date][asset];
  }

  /**
   * Returns the history of the named assets only, in the given order.
   *
   * @throws IllegalArgumentException if any asset is missing from this history
   */
  public PriceHistory select(List<String> names) {
    int[] columns = new int[names.size()];
    for (int i = 0; i < columns.length; i++) {
      columns[i] = assets.indexOf(names.get(i));
      if (columns[i] < 0) {
        throw new IllegalArgumentException("Price history has no asset named " + names.get(i));
      }
    }
    double[][] selected = new double[prices.length][columns.length];
    for (int row = 0; row < selected.length; row++) {
      for (int i = 0; i < columns.length; i++) {
        selected[row][i] = prices[row][columns[i]];
      }
    }
    return new PriceHistory(names, dates, selected);
  }
}
