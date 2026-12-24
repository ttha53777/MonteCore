package io.github.ttha53777.montecore.engine.montecarlo;

import io.github.ttha53777.montecore.engine.random.RandomStream;
import java.util.Arrays;
import java.util.Objects;

/** Simulates blocks of paths. */
public final class BlockSimulator {

  private static final long ASSET_RETURNS_STREAM = 0;

  private BlockSimulator() {}

  /**
   * Simulates one block. The result depends only on the arguments, so a block can be run on any
   * machine, in any order, and more than once.
   *
   * <p>Prices are sampled directly at the horizon. For this model that is exact, so there is no
   * time-step error.
   *
   * @throws ArithmeticException if the inputs are so extreme that a loss is not finite
   */
  public static BlockResult simulate(SimulationJob job, int block) {
    Objects.checkIndex(block, job.blockCount());
    GbmModel model = job.model();
    double[] means = model.meanLogReturns(job.horizonYears());
    double[] deviations = model.logReturnDeviations(job.horizonYears());
    RandomStream random = new RandomStream(job.seed(), ASSET_RETURNS_STREAM);
    double[] normals = new double[model.assetCount()];
    double[] shocks = new double[model.assetCount()];
    double[] losses = new double[job.pathsInBlock(block)];
    long firstPath = job.firstPath(block);

    for (int i = 0; i < losses.length; i++) {
      random.fillNormals(firstPath + i, normals);
      model.correlation().correlate(normals, shocks);
      double loss = 0;
      for (int asset = 0; asset < shocks.length; asset++) {
        // StrictMath, because Math.expm1 may differ between platforms.
        double simpleReturn = StrictMath.expm1(means[asset] + deviations[asset] * shocks[asset]);
        loss -= job.portfolio().marketValue(asset) * simpleReturn;
      }
      if (!Double.isFinite(loss)) {
        throw new ArithmeticException("Loss is not finite on path " + (firstPath + i));
      }
      losses[i] = loss;
    }

    Arrays.sort(losses);
    int kept = Math.min(losses.length, job.tailRanks().lower());
    return new BlockResult(block, Arrays.copyOfRange(losses, losses.length - kept, losses.length));
  }
}
