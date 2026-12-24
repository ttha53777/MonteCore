package io.github.ttha53777.montecore.engine.montecarlo;

/** The outcome of one block: the paths that could be among the worst of the whole job. */
public final class BlockResult {

  private final int block;
  private final WorstPaths worstPaths;

  /** Takes ownership of {@code worstPaths}. */
  BlockResult(int block, WorstPaths worstPaths) {
    this.block = block;
    this.worstPaths = worstPaths;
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
