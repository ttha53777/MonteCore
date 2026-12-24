package io.github.ttha53777.montecore.engine.simulation;

import io.github.ttha53777.montecore.engine.random.RandomStream;

/**
 * Computes each position's loss on individual paths of a job.
 *
 * <p>Instances hold reusable buffers and are not safe for use by multiple threads.
 */
final class PathSimulator implements OutcomeSource {

  private static final long ASSET_RETURNS_STREAM = 0;

  private final SimulationJob job;
  private final double[] means;
  private final double[] deviations;
  private final RandomStream random;
  private final double[] normals;
  private final double[] shocks;
  private final double[] returns;

  PathSimulator(SimulationJob job) {
    this.job = job;
    int assets = job.model().assets().size();
    means = job.model().meanLogReturns(job.horizonYears());
    deviations = job.model().logReturnDeviations(job.horizonYears());
    random = new RandomStream(job.seed(), ASSET_RETURNS_STREAM);
    normals = new double[assets];
    shocks = new double[assets];
    returns = new double[assets];
  }

  /**
   * Writes each position's loss to {@code positionLosses}.
   *
   * <p>Implied volatilities stay constant. Prices are sampled directly at the horizon. For this
   * model that is exact, so there is no time-step error.
   */
  @Override
  public void positionLosses(long path, double[] positionLosses) {
    random.fillNormals(path, normals);
    job.model().factor().correlate(normals, shocks);
    for (int asset = 0; asset < shocks.length; asset++) {
      // StrictMath, because Math.expm1 may differ between platforms.
      returns[asset] = StrictMath.expm1(means[asset] + deviations[asset] * shocks[asset]);
    }
    job.portfolio().computeLosses(returns, job.horizonYears(), 0, positionLosses);
  }
}
