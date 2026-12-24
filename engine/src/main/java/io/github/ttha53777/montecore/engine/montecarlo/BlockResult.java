package io.github.ttha53777.montecore.engine.montecarlo;

/** The outcome of one block: the losses that could be among the worst of the whole job. */
public final class BlockResult {

  private final int block;
  private final double[] worstLosses;

  /** Takes ownership of {@code worstLosses}, which must be in ascending order. */
  BlockResult(int block, double[] worstLosses) {
    this.block = block;
    this.worstLosses = worstLosses;
  }

  /** Returns the index of the block. */
  public int block() {
    return block;
  }

  /** Returns the internal array, in ascending order. Callers must not modify it. */
  double[] worstLosses() {
    return worstLosses;
  }
}
