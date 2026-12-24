package io.github.ttha53777.montecore.engine.simulation;

/** The outcome of one block: the paths that could be among the worst of the whole job. */
public final class BlockResult {

  private final int block;
  private final WorstPaths worstPaths;

  /** Takes ownership of {@code worstPaths}. */
  BlockResult(int block, WorstPaths worstPaths) {
    this.block = block;
    this.worstPaths = worstPaths;
  }

  /**
   * Rebuilds a result from its parts, for example after it was sent from another machine. This
   * checks that the parts could be a result of the job, but not that the losses are right.
   *
   * @param paths indexes of the worst paths, in ascending order
   * @param losses the loss on each of those paths
   * @throws IllegalArgumentException if this cannot be a result of the job
   */
  public static BlockResult of(SimulationJob job, int block, long[] paths, double[] losses) {
    if (block < 0 || block >= job.blockCount()) {
      throw new IllegalArgumentException(
          "Block " + block + " is not one of the job's " + job.blockCount() + " blocks");
    }
    int limit = job.tailRanks().lower();
    int expected = Math.min(job.pathsInBlock(block), limit);
    if (paths.length != expected || losses.length != expected) {
      throw new IllegalArgumentException(
          "Block "
              + block
              + " must have "
              + expected
              + " paths and losses: "
              + paths.length
              + " and "
              + losses.length);
    }
    long end = job.firstPath(block) + job.pathsInBlock(block);
    long lowest = job.firstPath(block);
    WorstPaths worst = new WorstPaths(limit);
    for (int i = 0; i < expected; i++) {
      if (paths[i] < lowest || paths[i] >= end) {
        throw new IllegalArgumentException(
            "Path " + paths[i] + " is repeated, out of order, or not in block " + block);
      }
      if (!Double.isFinite(losses[i])) {
        throw new IllegalArgumentException(
            "Loss on path " + paths[i] + " must be finite: " + losses[i]);
      }
      worst.add(paths[i], losses[i]);
      lowest = paths[i] + 1;
    }
    return new BlockResult(block, worst);
  }

  /** Returns the indexes of the worst paths, in ascending order. */
  public long[] paths() {
    return worstPaths.paths();
  }

  /** Returns the loss on each of {@link #paths()}. */
  public double[] losses() {
    return worstPaths.losses();
  }

  /** Returns the index of the block. */
  public int block() {
    return block;
  }

  /** Returns the internal collection. Callers must not modify it. */
  WorstPaths worstPaths() {
    return worstPaths;
  }
}
