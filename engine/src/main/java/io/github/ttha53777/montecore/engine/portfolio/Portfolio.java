package io.github.ttha53777.montecore.engine.portfolio;

import io.github.ttha53777.montecore.engine.pricing.BlackScholes;
import java.util.List;
import java.util.Map;

/** Positions in one currency, held unchanged while risk is measured. */
public final class Portfolio {

  private final List<Position> positions;
  private final List<String> positionNames;
  private final List<String> assets;
  private final double riskFreeRate;

  // Per position, so that valuing a path does not look anything up by name.
  private final int[] assetIndexes;
  private final double[] assetPrices;
  private final double[] currentValues;

  /** Creates a portfolio without options. */
  public Portfolio(List<? extends Position> positions) {
    this(positions, new Market(Map.of(), 0));
  }

  /**
   * Creates a portfolio.
   *
   * @param market must include the price of every asset that has an option
   */
  public Portfolio(List<? extends Position> positions, Market market) {
    this.positions = List.copyOf(positions);
    this.positionNames = Names.copyOf(positions.stream().map(Position::name).toList(), "position");
    this.assets =
        Names.copyOf(positions.stream().map(Position::asset).distinct().toList(), "asset");
    this.riskFreeRate = market.riskFreeRate();
    this.assetIndexes = positions.stream().mapToInt(p -> assets.indexOf(p.asset())).toArray();
    this.assetPrices = new double[positions.size()];
    this.currentValues = new double[positions.size()];
    for (int i = 0; i < currentValues.length; i++) {
      switch (positions.get(i)) {
        case LinearPosition linear -> currentValues[i] = linear.marketValue();
        case EuropeanOption option -> {
          Double price = market.prices().get(option.asset());
          if (price == null) {
            throw new IllegalArgumentException(
                "Market has no price for "
                    + option.asset()
                    + ", which "
                    + option.name()
                    + " needs");
          }
          assetPrices[i] = price;
          currentValues[i] = value(option, price, 0, 0);
        }
      }
    }
  }

  private double value(
      EuropeanOption option, double assetPrice, double elapsedYears, double volatilityChange) {
    return option.quantity()
        * BlackScholes.value(
            option.type(),
            assetPrice,
            option.strike(),
            option.yearsToExpiry() - elapsedYears,
            option.impliedVolatility() + volatilityChange,
            riskFreeRate);
  }

  /** Returns the position names, in the order the positions were given. */
  public List<String> positionNames() {
    return positionNames;
  }

  /** Returns the assets that the positions depend on, in the order they first appear. */
  public List<String> assets() {
    return assets;
  }

  /** Returns the number of positions. */
  public int size() {
    return positions.size();
  }

  /** Returns a position's current value, which is negative if it is short. */
  public double currentValue(int position) {
    return currentValues[position];
  }

  /**
   * Returns the value of the asset holding that a position currently behaves like. For an option,
   * that is its delta times its quantity and the asset's price.
   */
  public double exposure(int position) {
    return switch (positions.get(position)) {
      case LinearPosition linear -> linear.marketValue();
      case EuropeanOption option ->
          option.quantity()
              * assetPrices[position]
              * BlackScholes.delta(
                  option.type(),
                  assetPrices[position],
                  option.strike(),
                  option.yearsToExpiry(),
                  option.impliedVolatility(),
                  riskFreeRate);
    };
  }

  /** Returns the total exposure to each asset, in the order of {@link #assets()}. */
  double[] assetExposures() {
    double[] exposures = new double[assets.size()];
    for (int i = 0; i < positions.size(); i++) {
      exposures[assetIndexes[i]] += exposure(i);
    }
    return exposures;
  }

  /**
   * Checks that no option expires before the given time, because the asset's price at an earlier
   * expiry is not known.
   *
   * @throws IllegalArgumentException if any does
   */
  public void requireNoExpiryBefore(double years) {
    for (Position position : positions) {
      if (position instanceof EuropeanOption option && option.yearsToExpiry() < years) {
        throw new IllegalArgumentException(
            option.name()
                + " expires in "
                + option.yearsToExpiry()
                + " years, before the end of the period of "
                + years);
      }
    }
  }

  /** Checks that a change would leave every option with a volatility that can be used. */
  void requirePositiveVolatilityAfter(double volatilityChange) {
    for (Position position : positions) {
      if (position instanceof EuropeanOption option
          && !(option.impliedVolatility() + volatilityChange > 0)) {
        throw new IllegalArgumentException(
            "Implied volatility of "
                + option.name()
                + " would not be positive: "
                + option.impliedVolatility()
                + " changed by "
                + volatilityChange);
      }
    }
  }

  /**
   * Computes each position's loss after a change in the market. Losses are positive and gains are
   * negative.
   *
   * @param returns the price change of each asset as a fraction, in the order of {@link #assets()}
   * @param elapsedYears time that passes, which brings options closer to expiry; see {@link
   *     #requireNoExpiryBefore}
   * @param volatilityChange amount added to every implied volatility
   * @param losses receives one loss per position
   */
  public void computeLosses(
      double[] returns, double elapsedYears, double volatilityChange, double[] losses) {
    for (int i = 0; i < losses.length; i++) {
      double assetReturn = returns[assetIndexes[i]];
      // Subtracting a linear position's gain from zero avoids reporting -0.0.
      losses[i] =
          positions.get(i) instanceof EuropeanOption option
              ? currentValues[i]
                  - value(
                      option, assetPrices[i] * (1 + assetReturn), elapsedYears, volatilityChange)
              : 0 - currentValues[i] * assetReturn;
    }
  }
}
