package io.github.ttha53777.montecore.engine.simulation;

import io.github.ttha53777.montecore.engine.portfolio.Portfolio;
import io.github.ttha53777.montecore.engine.portfolio.WorstOfOption;

/**
 * Estimates the losses of worst-of options from a fit to exact prices. Other positions have cheap
 * formulas, so their losses are exact.
 *
 * <p>Each option's loss is fitted to its assets' returns, their squares and products, and the
 * option's formula price on one asset alone. That price follows the sharp bend at the strike when
 * the option is close to expiry, which the other terms cannot.
 */
final class FittedLossEstimator implements LossEstimator {

  /** Paths that are priced exactly for the fit, in addition to the job's own. */
  static final int FIT_PATHS = 2_000;

  /** With more assets, there would be fewer than ten paths for each term. */
  private static final int MAX_ASSETS = 18;

  /** Negative, because the streams of pricers count up from 1. */
  private static final long FIT_STREAM = -1;

  /** Makes the paths of the fit cover the tail, where estimates matter most. */
  private static final double SHOCK_SCALE = 1.5;

  private static final int PATHS_PER_TASK = 50;

  private final Portfolio portfolio;
  private final double horizonYears;

  /** Puts returns on a similar scale. Zero for an asset that does not move. */
  private final double[] returnScales;

  /** By position, the indexes of a worst-of option's assets in the portfolio, or null. */
  private final int[][] assetIndexes;

  /** By position, null unless it is a worst-of option. */
  private final double[][] coefficients;

  private FittedLossEstimator(SimulationJob job) {
    portfolio = job.portfolio();
    horizonYears = job.horizonYears();
    returnScales = job.model().logReturnDeviations(horizonYears);
    for (int i = 0; i < returnScales.length; i++) {
      returnScales[i] = returnScales[i] > 0 ? 1 / returnScales[i] : 0;
    }
    assetIndexes = new int[portfolio.size()][];
    coefficients = new double[portfolio.size()][];
    for (int i = 0; i < assetIndexes.length; i++) {
      if (portfolio.positions().get(i) instanceof WorstOfOption option) {
        assetIndexes[i] = option.assets().stream().mapToInt(portfolio.assets()::indexOf).toArray();
      }
    }
  }

  /** Returns whether there is anything to estimate, and enough paths to fit every option. */
  static boolean suits(Portfolio portfolio) {
    int mostAssets =
        portfolio.positions().stream()
            .filter(WorstOfOption.class::isInstance)
            .mapToInt(position -> position.assets().size())
            .max()
            .orElse(0);
    return mostAssets > 0 && mostAssets <= MAX_ASSETS;
  }

  /** Fits an estimator to a job. The result does not depend on the number of threads. */
  static FittedLossEstimator fit(SimulationJob job, int threads) throws InterruptedException {
    FittedLossEstimator estimator = new FittedLossEstimator(job);
    double[][] returns = new double[FIT_PATHS][];
    double[][] losses = new double[estimator.assetIndexes.length][FIT_PATHS];
    Parallel.run(
        FIT_PATHS / PATHS_PER_TASK,
        threads,
        task -> {
          PathSimulator paths = new PathSimulator(job, FIT_STREAM, SHOCK_SCALE);
          for (int path = task * PATHS_PER_TASK; path < (task + 1) * PATHS_PER_TASK; path++) {
            returns[path] = paths.returns(path).clone();
            for (int i = 0; i < losses.length; i++) {
              if (estimator.assetIndexes[i] != null) {
                losses[i][path] = job.portfolio().loss(i, returns[path], estimator.horizonYears, 0);
              }
            }
          }
        });
    Parallel.run(
        losses.length,
        threads,
        position -> {
          if (estimator.assetIndexes[position] != null) {
            estimator.fitPosition(position, returns, losses[position]);
          }
        });
    return estimator;
  }

  private void fitPosition(int position, double[][] returns, double[] losses) {
    double[][] terms = new double[termCount(assetIndexes[position].length)][losses.length];
    for (int path = 0; path < losses.length; path++) {
      double[] values = terms(position, returns[path]);
      for (int term = 0; term < values.length; term++) {
        terms[term][path] = values[term];
      }
    }
    coefficients[position] = LeastSquares.fit(terms, losses);
  }

  /** A constant, each return, each product of two returns, and the formula price. */
  private static int termCount(int assets) {
    return 1 + assets + assets * (assets + 1) / 2 + 1;
  }

  private double[] terms(int position, double[] returns) {
    int[] assets = assetIndexes[position];
    double[] terms = new double[termCount(assets.length)];
    int next = 0;
    terms[next++] = 1;
    for (int asset : assets) {
      terms[next++] = returns[asset] * returnScales[asset];
    }
    for (int i = 1; i <= assets.length; i++) {
      for (int j = i; j <= assets.length; j++) {
        terms[next++] = terms[i] * terms[j];
      }
    }
    terms[next] = portfolio.singleAssetValue(position, returns, horizonYears);
    return terms;
  }

  @Override
  public double estimate(double[] returns) {
    double loss = 0;
    for (int i = 0; i < coefficients.length; i++) {
      if (coefficients[i] == null) {
        loss += portfolio.loss(i, returns, horizonYears, 0);
        continue;
      }
      double[] terms = terms(i, returns);
      for (int term = 0; term < terms.length; term++) {
        loss += coefficients[i][term] * terms[term];
      }
    }
    return loss;
  }
}
