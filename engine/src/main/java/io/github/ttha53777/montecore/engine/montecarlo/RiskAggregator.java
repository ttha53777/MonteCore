package io.github.ttha53777.montecore.engine.montecarlo;

import java.util.Arrays;
import java.util.BitSet;

/**
 * Combines block results into risk measures for the whole job.
 *
 * <p>Blocks may be added in any order. Only the worst losses are kept, and which losses those are
 * does not depend on the order. Not safe for use by multiple threads.
 */
public final class RiskAggregator {

  private final SimulationJob job;
  private final TailRanks ranks;
  private final BitSet added = new BitSet();

  /** Candidates for the worst losses, in no particular order until they are sorted. */
  private double[] losses = {};

  private int size;

  /** Losses at or below this cannot affect the result, because enough others are as bad. */
  private double floor = Double.NEGATIVE_INFINITY;

  /** Creates an aggregator that has no results yet. */
  public RiskAggregator(SimulationJob job) {
    this.job = job;
    this.ranks = job.tailRanks();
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
    append(result.worstLosses());
  }

  private void append(double[] ascending) {
    int smallestIndex = Math.max(0, ascending.length - ranks.lower());
    int first = ascending.length;
    while (first > smallestIndex && Double.compare(ascending[first - 1], floor) > 0) {
      first--;
    }
    int count = ascending.length - first;
    makeRoom(count);
    System.arraycopy(ascending, first, losses, size, count);
    size += count;
  }

  /** Discards losses once the buffer holds twice what is needed, and otherwise lets it grow. */
  private void makeRoom(int count) {
    int limit = 2 * ranks.lower();
    if ((long) size + count > limit) {
      discardExcess();
    }
    int needed = size + count;
    if (needed > losses.length) {
      losses = Arrays.copyOf(losses, (int) Math.min(limit, Math.max(needed, 2L * losses.length)));
    }
  }

  /** Sorts the buffer and keeps only as many of the worst losses as the job needs. */
  private void discardExcess() {
    Arrays.sort(losses, 0, size);
    int kept = Math.min(size, ranks.lower());
    System.arraycopy(losses, size - kept, losses, 0, kept);
    size = kept;
    if (kept == ranks.lower()) {
      floor = losses[0];
    }
  }

  /**
   * Computes the risk measures.
   *
   * @throws IllegalStateException if any block is missing
   */
  public RiskReport report() {
    if (added.cardinality() != job.blockCount()) {
      throw new IllegalStateException(
          "Only " + added.cardinality() + " of " + job.blockCount() + " blocks have been added");
    }
    discardExcess();
    double valueAtRisk = loss(ranks.valueAtRisk());
    double expectedShortfall = expectedShortfall(valueAtRisk);
    return new RiskReport(
        valueAtRisk,
        loss(ranks.lower()),
        loss(ranks.upper()),
        expectedShortfall,
        expectedShortfallStandardError(valueAtRisk, expectedShortfall));
  }

  /** Returns the loss with the given rank, where 1 is the worst. */
  private double loss(int rank) {
    return losses[size - rank];
  }

  private double expectedShortfall(double valueAtRisk) {
    double sum = 0;
    for (int rank = 1; rank <= ranks.wholeTailPaths(); rank++) {
      sum += loss(rank);
    }
    // When the tail is not a whole number of paths, VaR supplies the remaining fraction.
    sum += (ranks.tailPaths() - ranks.wholeTailPaths()) * valueAtRisk;
    return sum / ranks.tailPaths();
  }

  /**
   * Uses the asymptotic variance of the estimator: the variance of losses beyond VaR, plus a term
   * for not knowing where the tail begins.
   */
  private double expectedShortfallStandardError(double valueAtRisk, double expectedShortfall) {
    double squares = 0;
    for (int rank = 1; rank <= ranks.wholeTailPaths(); rank++) {
      double deviation = loss(rank) - expectedShortfall;
      squares += deviation * deviation;
    }
    double tailVariance = squares / ranks.wholeTailPaths();
    double excess = expectedShortfall - valueAtRisk;
    return Math.sqrt((tailVariance + job.confidence() * excess * excess) / ranks.tailPaths());
  }
}
