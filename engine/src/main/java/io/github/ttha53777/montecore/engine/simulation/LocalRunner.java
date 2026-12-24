package io.github.ttha53777.montecore.engine.simulation;

/** Runs a whole job on threads of the current machine. */
public final class LocalRunner {

  private LocalRunner() {}

  /**
   * Runs the job. The thread count affects speed only, never the result.
   *
   * @throws InterruptedException if interrupted while waiting; blocks already running are finished
   *     first and the rest are abandoned
   */
  public static SimulationResult run(SimulationJob job, int threads) throws InterruptedException {
    RiskAggregator aggregator = new RiskAggregator(job);
    Parallel.run(
        job.blockCount(),
        threads,
        block -> {
          BlockResult result = BlockSimulator.simulate(job, block);
          synchronized (aggregator) {
            aggregator.add(result);
          }
        });
    synchronized (aggregator) {
      return aggregator.result();
    }
  }
}
