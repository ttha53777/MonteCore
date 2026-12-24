package io.github.ttha53777.montecore.engine.montecarlo;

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
  private double[] worstLosses = {};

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
    worstLosses = mergeLargest(worstLosses, result.worstLosses(), ranks.lower());
  }

  /** Merges two ascending arrays, keeping at most {@code limit} of the largest values. */
  private static double[] mergeLargest(double[] a, double[] b, int limit) {
    double[] merged = new double[(int) Math.min(limit, (long) a.length + b.length)];
    int i = a.length - 1;
    int j = b.length - 1;
    for (int out = merged.length - 1; out >= 0; out--) {
      // Double.compare orders -0.0 before 0.0, as Arrays.sort does.
      if (j < 0 || (i >= 0 && Double.compare(a[i], b[j]) >= 0)) {
        merged[out] = a[i--];
      } else {
        merged[out] = b[j--];
      }
    }
    return merged;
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
    return worstLosses[worstLosses.length - rank];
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
