package io.github.ttha53777.montecore.engine.simulation;

import java.util.BitSet;

/**
 * Combines block results into the result of the whole job.
 *
 * <p>Blocks may be added in any order. Only the worst paths are kept, and which paths those are
 * does not depend on the order. Not safe for use by multiple threads.
 */
public final class RiskAggregator {

  private final SimulationJob job;
  private final BitSet added = new BitSet();
  private final WorstPaths worstPaths;

  /** Creates an aggregator that has no results yet. */
  public RiskAggregator(SimulationJob job) {
    this.job = job;
    this.worstPaths = new WorstPaths(job.tailRanks().lower());
  }

  /**
   * Adds a block computed for this aggregator's job.
   *
   * @throws IllegalArgumentException if the block was already added
   */
  public void add(BlockResult result) {
    if (added.get(result.block())) {
      throw new IllegalArgumentException("Block " + result.block() + " was already added");
    }
    added.set(result.block());
    worstPaths.addAll(result.worstPaths());
  }

  /**
   * Returns the job's result.
   *
   * @throws IllegalStateException if any block is missing
   */
  public SimulationResult result() {
    if (added.cardinality() != job.blockCount()) {
      throw new IllegalStateException(
          "Only " + added.cardinality() + " of " + job.blockCount() + " blocks have been added");
    }
    worstPaths.trim();
    return new SimulationResult(
        job.portfolio().positionNames(),
        job.confidence(),
        job.tailRanks(),
        worstPaths,
        () -> new PathSimulator(job),
        job.pathCount());
  }
}
