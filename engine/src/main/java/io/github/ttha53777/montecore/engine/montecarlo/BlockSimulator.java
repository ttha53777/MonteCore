package io.github.ttha53777.montecore.engine.montecarlo;

import java.util.Objects;

/** Simulates blocks of paths. */
public final class BlockSimulator {

  private BlockSimulator() {}

  /**
   * Simulates one block. The result depends only on the arguments, so a block can be run on any
   * machine, in any order, and more than once.
   *
   * @throws ArithmeticException if the inputs are so extreme that a loss is not finite
   */
  public static BlockResult simulate(SimulationJob job, int block) {
    Objects.checkIndex(block, job.blockCount());
    PathSimulator simulator = new PathSimulator(job);
    WorstPaths worst = new WorstPaths(job.tailRanks().lower());
    double[] positionLosses = new double[job.model().assetCount()];
    long firstPath = job.firstPath(block);
    long endPath = firstPath + job.pathsInBlock(block);

    for (long path = firstPath; path < endPath; path++) {
      simulator.simulate(path, positionLosses);
      double loss = 0;
      for (double positionLoss : positionLosses) {
        loss += positionLoss;
      }
      if (!Double.isFinite(loss)) {
        throw new ArithmeticException("Loss is not finite on path " + path);
      }
      worst.add(path, loss);
    }
    worst.trim();
    return new BlockResult(block, worst);
  }
}
