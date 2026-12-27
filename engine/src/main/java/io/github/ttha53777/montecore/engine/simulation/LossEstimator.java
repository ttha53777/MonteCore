package io.github.ttha53777.montecore.engine.simulation;

/** Approximates a portfolio's loss cheaply. Implementations may be shared between threads. */
interface LossEstimator {

  /**
   * Returns the approximate loss, which need not be finite.
   *
   * @param returns the price change of each asset as a fraction, in the portfolio's order
   */
  double estimate(double[] returns);
}
