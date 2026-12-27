package io.github.ttha53777.montecore.engine.portfolio;

import io.github.ttha53777.montecore.engine.pricing.BlackScholes;
import io.github.ttha53777.montecore.engine.pricing.OptionType;
import io.github.ttha53777.montecore.engine.pricing.WorstOfPricer;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Positions in one currency, held unchanged while risk is measured. */
public final class Portfolio {

  private final List<Position> positions;
  private final List<String> positionNames;
  private final List<String> assets;
  private final Market market;
  private final Optional<PricingSettings> pricing;

  /** Current price of each asset, or NaN if it is not known because no option needs it. */
  private final double[] prices;

  // Per position, so that valuing a path does not look anything up by name.
  private final int[][] assetIndexes;
  private final WorstOfPricer[] pricers;
  private final double[] currentValues;

  /** Creates a portfolio without options. */
  public Portfolio(List<? extends Position> positions) {
    this(positions, new Market(Map.of(), 0));
  }

  /**
   * Creates a portfolio in which every option can be valued by a formula.
   *
   * @param market must include the price of every asset that has an option
   */
  public Portfolio(List<? extends Position> positions, Market market) {
    this(positions, market, Optional.empty());
  }

  /**
   * Creates a portfolio that may include positions that are valued by simulation.
   *
   * @param market must include the price of every asset that has an option
   */
  public Portfolio(List<? extends Position> positions, Market market, PricingSettings pricing) {
    this(positions, market, Optional.of(pricing));
  }

  private Portfolio(
      List<? extends Position> positions, Market market, Optional<PricingSettings> pricing) {
    this.positions = List.copyOf(positions);
    this.positionNames = Names.copyOf(positions.stream().map(Position::name).toList(), "position");
    this.assets =
        Names.copyOf(
            positions.stream().flatMap(p -> p.assets().stream()).distinct().toList(), "asset");
    this.market = market;
    this.pricing = pricing;
    this.prices =
        assets.stream().mapToDouble(a -> market.prices().getOrDefault(a, Double.NaN)).toArray();
    this.assetIndexes =
        positions.stream()
            .map(p -> p.assets().stream().mapToInt(assets::indexOf).toArray())
            .toArray(int[][]::new);
    this.pricers = new WorstOfPricer[positions.size()];
    this.currentValues = new double[positions.size()];
    double[] unchanged = new double[assets.size()];
    for (int i = 0; i < currentValues.length; i++) {
      Position position = positions.get(i);
      if (position instanceof LinearPosition linear) {
        currentValues[i] = linear.marketValue();
        continue;
      }
      requirePrices(position, market);
      if (position instanceof WorstOfOption option) {
        PricingSettings settings =
            pricing.orElseThrow(() ->
                new IllegalArgumentException(
                    option.name() + " is valued by simulation, which needs pricing settings"));
        // Streams start at 1, because stream 0 of a seed drives the simulated asset returns.
        pricers[i] = option.pricer(settings, i + 1L);
      }
      currentValues[i] = optionValue(i, unchanged, 0, 0);
    }
  }

  private static void requirePrices(Position position, Market market) {
    for (String asset : position.assets()) {
      if (!market.prices().containsKey(asset)) {
        throw new IllegalArgumentException(
            "Market has no price for " + asset + ", which " + position.name() + " needs");
      }
    }
  }

  private double optionValue(
      int position, double[] returns, double elapsedYears, double volatilityChange) {
    return switch (positions.get(position)) {
      case EuropeanOption option -> {
        int asset = assetIndexes[position][0];
        yield option.quantity()
            * BlackScholes.value(
                option.type(),
                prices[asset] * (1 + returns[asset]),
                option.strike(),
                option.yearsToExpiry() - elapsedYears,
                option.impliedVolatility() + volatilityChange,
                market.riskFreeRate());
      }
      case WorstOfOption option ->
          option.notional()
              * pricers[position].value(
                  performances(position, option, returns),
                  option.yearsToExpiry() - elapsedYears,
                  volatilityChange,
                  market.riskFreeRate());
      case LinearPosition linear ->
          throw new IllegalArgumentException(linear.name() + " is not an option");
    };
  }

  private double[] performances(int position, WorstOfOption option, double[] returns) {
    int[] indexes = assetIndexes[position];
    double[] performances = new double[indexes.length];
    for (int i = 0; i < indexes.length; i++) {
      performances[i] =
          prices[indexes[i]]
              * (1 + returns[indexes[i]])
              / option.underlyings().get(i).referencePrice();
    }
    return performances;
  }

  /** Returns the positions, in the order they were given. */
  public List<Position> positions() {
    return positions;
  }

  /** Returns the market that the portfolio was created with. */
  public Market market() {
    return market;
  }

  /** Returns the settings for positions that are valued by simulation, if they were given. */
  public Optional<PricingSettings> pricingSettings() {
    return pricing;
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
   * Returns the size of the holding in each asset that the portfolio currently behaves like, in the
   * order of {@link #assets()}. An option counts as its delta times its quantity and the asset's
   * price.
   */
  public double[] assetExposures() {
    double[] exposures = new double[assets.size()];
    for (int position = 0; position < positions.size(); position++) {
      int[] indexes = assetIndexes[position];
      switch (positions.get(position)) {
        case LinearPosition linear -> exposures[indexes[0]] += linear.marketValue();
        case EuropeanOption option ->
            exposures[indexes[0]] +=
                option.quantity()
                    * prices[indexes[0]]
                    * BlackScholes.delta(
                        option.type(),
                        prices[indexes[0]],
                        option.strike(),
                        option.yearsToExpiry(),
                        option.impliedVolatility(),
                        market.riskFreeRate());
        case WorstOfOption option -> {
          double[] performances = performances(position, option, new double[assets.size()]);
          double[] perUnit =
              pricers[position].exposures(
                  performances, option.yearsToExpiry(), market.riskFreeRate());
          for (int i = 0; i < indexes.length; i++) {
            exposures[indexes[i]] += option.notional() * perUnit[i];
          }
        }
      }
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
      double expiry =
          switch (position) {
            case LinearPosition linear -> Double.POSITIVE_INFINITY;
            case EuropeanOption option -> option.yearsToExpiry();
            case WorstOfOption option -> option.yearsToExpiry();
          };
      if (expiry < years) {
        throw new IllegalArgumentException(
            position.name()
                + " expires in "
                + expiry
                + " years, before the end of the period of "
                + years);
      }
    }
  }

  /** Checks that a change would leave every option with volatilities that can be used. */
  void requirePositiveVolatilityAfter(double volatilityChange) {
    for (Position position : positions) {
      double lowest =
          switch (position) {
            case LinearPosition linear -> Double.POSITIVE_INFINITY;
            case EuropeanOption option -> option.impliedVolatility();
            case WorstOfOption option ->
                option.underlyings().stream()
                    .mapToDouble(Underlying::impliedVolatility)
                    .min()
                    .orElseThrow();
          };
      if (!(lowest + volatilityChange > 0)) {
        throw new IllegalArgumentException(
            "Implied volatility of "
                + position.name()
                + " would not be positive: "
                + lowest
                + " changed by "
                + volatilityChange);
      }
    }
  }

  /**
   * Computes each position's loss after a change in the market. Losses are positive and gains are
   * negative. May be called by several threads at once.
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
      losses[i] = loss(i, returns, elapsedYears, volatilityChange);
    }
  }

  /** Returns one position's loss, as {@link #computeLosses} does for all of them. */
  public double loss(int position, double[] returns, double elapsedYears, double volatilityChange) {
    // Subtracting a linear position's gain from zero avoids reporting -0.0.
    return positions.get(position) instanceof LinearPosition
        ? 0 - currentValues[position] * returns[assetIndexes[position][0]]
        : currentValues[position] - optionValue(position, returns, elapsedYears, volatilityChange);
  }

  /**
   * Values one unit of notional of a worst-of option by formula, as if it depended on only one of
   * its assets: the one that gives the largest value for a put, or the smallest for a call. A put
   * on the worst of several assets is worth at least this, and a call at most.
   *
   * @param returns the price change of each asset as a fraction, in the order of {@link #assets()}
   * @throws IllegalArgumentException if the position is not a worst-of option
   */
  public double singleAssetValue(int position, double[] returns, double elapsedYears) {
    if (!(positions.get(position) instanceof WorstOfOption option)) {
      throw new IllegalArgumentException(positionNames.get(position) + " is not a worst-of option");
    }
    boolean put = option.type() == OptionType.PUT;
    double[] performances = performances(position, option, returns);
    double extreme = put ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
    for (int i = 0; i < performances.length; i++) {
      double value =
          BlackScholes.value(
              option.type(),
              performances[i],
              option.strike(),
              option.yearsToExpiry() - elapsedYears,
              option.underlyings().get(i).impliedVolatility(),
              market.riskFreeRate());
      extreme = put ? Math.max(extreme, value) : Math.min(extreme, value);
    }
    return extreme;
  }
}
