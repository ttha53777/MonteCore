package io.github.ttha53777.montecore.engine.montecarlo;

import io.github.ttha53777.montecore.engine.portfolio.Portfolio;

/**
 * Everything that determines a simulation's result. Equal inputs give bit-identical results on any
 * machine and any number of threads.
 *
 * @param horizonYears length of the holding period, for example {@code 10.0 / 252} for ten trading
 *     days
 * @param confidence confidence level of the risk measures, for example 0.99
 * @param seed selects the random numbers
 * @param pathCount number of outcomes to simulate
 * @param blockSize number of paths per unit of work; the last block may be smaller
 */
public record SimulationJob(
    GbmModel model,
    Portfolio portfolio,
    double horizonYears,
    double confidence,
    long seed,
    long pathCount,
    int blockSize) {

  /** Validates the job, including that it has enough paths for the requested confidence level. */
  public SimulationJob {
    if (portfolio.size() != model.assetCount()) {
      throw new IllegalArgumentException(
          "Portfolio has "
              + portfolio.size()
              + " positions but the model has "
              + model.assetCount()
              + " assets");
    }
    if (!(horizonYears > 0 && Double.isFinite(horizonYears))) {
      throw new IllegalArgumentException("Horizon must be positive and finite: " + horizonYears);
    }
    if (!(confidence > 0 && confidence < 1)) {
      throw new IllegalArgumentException(
          "Confidence must be strictly between 0 and 1: " + confidence);
    }
    if (pathCount <= 0) {
      throw new IllegalArgumentException("Path count must be positive: " + pathCount);
    }
    if (blockSize <= 0) {
      throw new IllegalArgumentException("Block size must be positive: " + blockSize);
    }
    if (Math.ceilDiv(pathCount, blockSize) > Integer.MAX_VALUE) {
      throw new IllegalArgumentException(
          "Block size " + blockSize + " gives too many blocks for " + pathCount + " paths");
    }
    TailRanks unused = TailRanks.of(pathCount, confidence);
  }

  /** Returns the number of blocks, which are indexed from 0. */
  public int blockCount() {
    return Math.toIntExact(Math.ceilDiv(pathCount, blockSize));
  }

  long firstPath(int block) {
    return (long) block * blockSize;
  }

  int pathsInBlock(int block) {
    return (int) Math.min(blockSize, pathCount - firstPath(block));
  }

  TailRanks tailRanks() {
    return TailRanks.of(pathCount, confidence);
  }
}
