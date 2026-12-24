package io.github.ttha53777.montecore.engine.simulation;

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
    long firstPath = job.firstPath(block);
    WorstPaths worst =
        WorstPaths.of(
            new PathSimulator(job),
            job.portfolio().size(),
            firstPath,
            firstPath + job.pathsInBlock(block),
            job.tailRanks().lower());
    return new BlockResult(block, worst);
  }
}
