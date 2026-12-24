package io.github.ttha53777.montecore.engine.pricing;

import io.github.ttha53777.montecore.engine.random.Cholesky;
import io.github.ttha53777.montecore.engine.random.RandomStream;
import java.util.Arrays;

/**
 * Values an option on the worst performer of several assets by simulating their prices at expiry.
 *
 * <p>Every price uses the same random numbers. Two prices therefore have similar errors, which
 * largely cancel in the difference between them, and a difference is what a loss is. It also means
 * that the numbers are generated only once.
 *
 * <p>Instances are immutable and may be shared between threads.
 */
public final class WorstOfPricer {

  /** Paths handled at a time, few enough for their values to stay in the fastest cache. */
  private static final int CHUNK = 256;

  private final OptionType type;
  private final double strike;
  private final double[] volatilities;
  private final int paths;

  /** Correlated standard normals, by asset and then path. */
  private final double[][] shocks;

  /**
   * Creates a pricer.
   *
   * @param strike performance at which the option starts to pay
   * @param volatilities annual volatility of each asset
   * @param factor correlates the assets
   * @param paths number of simulated paths per price
   * @param stream separates this pricer's random numbers from others with the same seed
   */
  public WorstOfPricer(
      OptionType type,
      double strike,
      double[] volatilities,
      Cholesky factor,
      int paths,
      long seed,
      long stream) {
    this.type = type;
    this.strike = strike;
    this.volatilities = volatilities.clone();
    this.paths = paths;
    int assets = volatilities.length;
    this.shocks = new double[assets][paths];
    RandomStream random = new RandomStream(seed, stream);
    double[] normals = new double[assets];
    double[] correlated = new double[assets];
    for (int path = 0; path < paths; path++) {
      random.fillNormals(path, normals);
      factor.correlate(normals, correlated);
      for (int i = 0; i < assets; i++) {
        shocks[i][path] = correlated[i];
      }
    }
  }

  /**
   * Returns the value for one unit of notional.
   *
   * @param performances each asset's price divided by its reference price; may be zero
   * @param years time to expiry; at zero, the value is what the option pays
   * @param volatilityChange amount added to every volatility
   * @param rate annual, continuously compounded risk-free rate
   */
  public double value(double[] performances, double years, double volatilityChange, double rate) {
    int assets = performances.length;
    double[] means = meanLogPerformances(performances, years, volatilityChange, rate);
    double[] deviations = deviations(years, volatilityChange);
    int sign = type == OptionType.CALL ? 1 : -1;
    double logStrike = StrictMath.log(strike);
    double sum = 0;
    double[] worst = new double[Math.min(CHUNK, paths)];
    for (int first = 0; first < paths; first += CHUNK) {
      int count = Math.min(CHUNK, paths - first);
      // Assets are compared by the logarithm of performance, so that only the worst needs an exp.
      Arrays.fill(worst, Double.POSITIVE_INFINITY);
      for (int i = 0; i < assets; i++) {
        lowerTo(worst, means[i], deviations[i], shocks[i], first, count);
      }
      for (int path = 0; path < count; path++) {
        if (sign * (worst[path] - logStrike) > 0) {
          sum += sign * (StrictMath.exp(worst[path]) - strike);
        }
      }
    }
    return sum * StrictMath.exp(-rate * years) / paths;
  }

  /**
   * Lowers each entry to the asset's log performance if that is worse. The JVM can vectorize this.
   */
  private static void lowerTo(
      double[] worst, double mean, double deviation, double[] shocks, int first, int count) {
    for (int path = 0; path < count; path++) {
      worst[path] = Math.min(worst[path], mean + deviation * shocks[first + path]);
    }
  }

  /**
   * Returns, for each asset, the change in value per unit of notional for a small relative change
   * in its price: delta times price.
   */
  public double[] exposures(double[] performances, double years, double rate) {
    int assets = performances.length;
    double[] means = meanLogPerformances(performances, years, 0, rate);
    double[] deviations = deviations(years, 0);
    int sign = type == OptionType.CALL ? 1 : -1;
    double logStrike = StrictMath.log(strike);
    double[] exposures = new double[assets];
    for (int path = 0; path < paths; path++) {
      double worst = Double.POSITIVE_INFINITY;
      int worstAsset = 0;
      for (int i = 0; i < assets; i++) {
        double performance = means[i] + deviations[i] * shocks[i][path];
        if (performance < worst) {
          worst = performance;
          worstAsset = i;
        }
      }
      // Only the worst asset affects what the option pays, in proportion to its performance.
      if (sign * (worst - logStrike) > 0) {
        exposures[worstAsset] += sign * StrictMath.exp(worst);
      }
    }
    for (int i = 0; i < assets; i++) {
      exposures[i] *= StrictMath.exp(-rate * years) / paths;
    }
    return exposures;
  }

  private double[] meanLogPerformances(
      double[] performances, double years, double volatilityChange, double rate) {
    double[] means = new double[performances.length];
    for (int i = 0; i < means.length; i++) {
      double volatility = volatilities[i] + volatilityChange;
      means[i] = StrictMath.log(performances[i]) + (rate - 0.5 * volatility * volatility) * years;
    }
    return means;
  }

  private double[] deviations(double years, double volatilityChange) {
    double[] deviations = new double[volatilities.length];
    for (int i = 0; i < deviations.length; i++) {
      deviations[i] = (volatilities[i] + volatilityChange) * Math.sqrt(years);
    }
    return deviations;
  }
}
