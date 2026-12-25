package io.github.ttha53777.montecore.engine.simulation;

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
    if (!portfolio.assets().equals(model.assets())) {
      throw new IllegalArgumentException(
          "Portfolio and model must have the same assets in the same order: "
              + portfolio.assets()
              + " and "
              + model.assets());
    }
    if (!(horizonYears > 0 && Double.isFinite(horizonYears))) {
      throw new IllegalArgumentException("Horizon must be positive and finite: " + horizonYears);
    }
    portfolio.requireNoExpiryBefore(horizonYears);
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

  /** Returns the index of a block's first path. */
  public long firstPath(int block) {
    return (long) block * blockSize;
  }

  int pathsInBlock(int block) {
    return (int) Math.min(blockSize, pathCount - firstPath(block));
  }

  /** Returns how many of a block's paths are in its result: those that could affect the job's. */
  public int resultPathsInBlock(int block) {
    return Math.min(pathsInBlock(block), tailRanks().lower());
  }

  TailRanks tailRanks() {
    return TailRanks.of(pathCount, confidence);
  }
}
