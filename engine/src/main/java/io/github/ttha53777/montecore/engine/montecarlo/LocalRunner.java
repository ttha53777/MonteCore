package io.github.ttha53777.montecore.engine.montecarlo;

import java.util.Collections;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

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
    if (threads <= 0) {
      throw new IllegalArgumentException("Thread count must be positive: " + threads);
    }
    int blockCount = job.blockCount();
    AtomicInteger nextBlock = new AtomicInteger();
    RiskAggregator aggregator = new RiskAggregator(job);

    Callable<Void> worker =
        () -> {
          try {
            int block;
            while ((block = nextBlock.getAndIncrement()) < blockCount) {
              BlockResult result = BlockSimulator.simulate(job, block);
              synchronized (aggregator) {
                aggregator.add(result);
              }
            }
            return null;
          } catch (Throwable failure) {
            nextBlock.set(blockCount); // Stop the other workers from starting more blocks.
            throw failure;
          }
        };

    try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
      try {
        for (Future<Void> finished : executor.invokeAll(Collections.nCopies(threads, worker))) {
          finished.get();
        }
      } catch (ExecutionException e) {
        throw new IllegalStateException("Simulation failed", e.getCause());
      } finally {
        nextBlock.set(blockCount);
      }
    }
    synchronized (aggregator) {
      return aggregator.result();
    }
  }
}
