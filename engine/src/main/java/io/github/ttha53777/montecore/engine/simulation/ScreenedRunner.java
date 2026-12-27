package io.github.ttha53777.montecore.engine.simulation;

import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Runs a whole job on threads of the current machine, and prices worst-of options only on paths
 * that could be among the worst.
 *
 * <p>Every path's loss is first estimated cheaply. Paths with large estimates are then priced
 * exactly, and only exact losses are reported. The result is bit-identical to that of {@link
 * LocalRunner}, unless the loss on a skipped path was underestimated by more than a safety margin.
 * That is not proven to be impossible, and would make risk look smaller than it is. The margin is
 * twice the largest underestimate found on a sample of paths.
 *
 * <p>See {@code docs/design/tail-screening.md}.
 */
public final class ScreenedRunner {

  /** With fewer, the extra paths needed for estimates would cost too much. */
  private static final int MIN_PATHS = 10_000;

  /** Paths used only to check estimates, in addition to the job's own. */
  private static final int CHECK_PATHS = 1_000;

  /** Separate from the paths of the fit, on which the estimates look better than they are. */
  private static final long CHECK_STREAM = -2;

  private static final double MARGIN_FACTOR = 2;

  private static final int PATHS_PER_TASK = 50;

  private ScreenedRunner() {}

  /**
   * Runs the job. The thread count affects speed only, never the result. Prices every path if the
   * job has no worst-of options, is small, or cannot be estimated.
   *
   * @throws InterruptedException if interrupted while waiting; tasks already running are finished
   *     first and the rest are abandoned
   * @throws IllegalStateException if the job fails; its cause is the failure
   */
  public static SimulationResult run(SimulationJob job, int threads) throws InterruptedException {
    if (job.pathCount() < MIN_PATHS || !FittedLossEstimator.suits(job.portfolio())) {
      return LocalRunner.run(job, threads);
    }
    long pricedFirst = pricedFirst(job);
    if (pricedFirst >= job.pathCount() || pricedFirst > TailRanks.MAX_KEPT_LOSSES) {
      return LocalRunner.run(job, threads);
    }
    return run(job, threads, FittedLossEstimator.fit(job, threads));
  }

  /** Returns how many paths are always priced: twice as many as the result needs. */
  private static long pricedFirst(SimulationJob job) {
    return 2L * job.tailRanks().lower();
  }

  /** Runs a job that has more paths than are always priced. */
  static SimulationResult run(SimulationJob job, int threads, LossEstimator estimator)
      throws InterruptedException {
    Optional<WorstPaths> estimated = worstEstimates(job, threads, estimator);
    if (estimated.isEmpty()) {
      return LocalRunner.run(job, threads);
    }
    long[] paths = estimated.get().paths();
    double[] estimates = estimated.get().losses();
    double[] losses = new double[paths.length];
    Parallel.run(
        Math.ceilDiv(paths.length, PATHS_PER_TASK),
        threads,
        task -> {
          PathSimulator simulator = new PathSimulator(job);
          double[] positionLosses = new double[job.portfolio().size()];
          int first = task * PATHS_PER_TASK;
          int end = Math.min(first + PATHS_PER_TASK, paths.length);
          for (int i = first; i < end; i++) {
            losses[i] = WorstPaths.loss(simulator, paths[i], positionLosses);
          }
        });

    WorstPaths worst = new WorstPaths(job.tailRanks().lower());
    double underestimate = largestUnderestimate(job, threads, estimator);
    for (int i = 0; i < paths.length; i++) {
      worst.add(paths[i], losses[i]);
      underestimate = Math.max(underestimate, losses[i] - estimates[i]);
    }
    worst.trim();

    // The smallest loss kept so far cannot exceed the smallest that will be kept in the end. So a
    // path can be skipped if even its estimate plus the margin is below this.
    double limit = worst.sortedLosses()[0] - MARGIN_FACTOR * underestimate;
    long priced = paths.length;
    double smallestEstimatePriced = estimated.get().sortedLosses()[0];
    if (!(limit > smallestEstimatePriced)) {
      Arrays.sort(paths);
      priced += addRemaining(job, threads, estimator, limit, paths, worst);
    }
    return new SimulationResult(
        job.portfolio().positionNames(),
        job.confidence(),
        job.tailRanks(),
        worst,
        () -> new PathSimulator(job),
        priced);
  }

  /** Returns the paths with the largest estimates, or nothing if any estimate is not finite. */
  private static Optional<WorstPaths> worstEstimates(
      SimulationJob job, int threads, LossEstimator estimator) throws InterruptedException {
    int limit = Math.toIntExact(pricedFirst(job));
    WorstPaths worst = new WorstPaths(limit);
    AtomicBoolean unusable = new AtomicBoolean();
    Parallel.run(
        job.blockCount(),
        threads,
        block -> {
          PathSimulator simulator = new PathSimulator(job);
          WorstPaths worstInBlock = new WorstPaths(limit);
          long end = job.firstPath(block) + job.pathsInBlock(block);
          for (long path = job.firstPath(block); path < end && !unusable.get(); path++) {
            double estimate = estimator.estimate(simulator.returns(path));
            if (!Double.isFinite(estimate)) {
              unusable.set(true);
              return;
            }
            worstInBlock.add(path, estimate);
          }
          synchronized (worst) {
            worst.addAll(worstInBlock);
          }
        });
    if (unusable.get()) {
      return Optional.empty();
    }
    worst.trim();
    return Optional.of(worst);
  }

  /**
   * Returns the most by which an estimate is too low on paths that the job does not use, or zero if
   * none is. The result is infinite or NaN if a loss is, which leads to every path being priced.
   */
  private static double largestUnderestimate(
      SimulationJob job, int threads, LossEstimator estimator) throws InterruptedException {
    double[] underestimates = new double[CHECK_PATHS];
    Parallel.run(
        CHECK_PATHS / PATHS_PER_TASK,
        threads,
        task -> {
          PathSimulator simulator = new PathSimulator(job, CHECK_STREAM, 1);
          for (int path = task * PATHS_PER_TASK; path < (task + 1) * PATHS_PER_TASK; path++) {
            double[] returns = simulator.returns(path);
            double loss = 0;
            for (int i = 0; i < job.portfolio().size(); i++) {
              loss += job.portfolio().loss(i, returns, job.horizonYears(), 0);
            }
            underestimates[path] = loss - estimator.estimate(returns);
          }
        });
    double largest = 0;
    for (double underestimate : underestimates) {
      largest = Math.max(largest, underestimate); // NaN if either is.
    }
    return largest;
  }

  /**
   * Prices every path that is not yet priced and whose estimate is not below the limit.
   *
   * @param priced paths that are already priced, in ascending order
   * @param worst receives the losses
   * @return the number of paths priced here
   */
  private static long addRemaining(
      SimulationJob job,
      int threads,
      LossEstimator estimator,
      double limit,
      long[] priced,
      WorstPaths worst)
      throws InterruptedException {
    AtomicLong added = new AtomicLong();
    Parallel.run(
        job.blockCount(),
        threads,
        block -> {
          PathSimulator simulator = new PathSimulator(job);
          double[] positionLosses = new double[job.portfolio().size()];
          WorstPaths worstInBlock = new WorstPaths(job.tailRanks().lower());
          long end = job.firstPath(block) + job.pathsInBlock(block);
          for (long path = job.firstPath(block); path < end; path++) {
            // Written so that a limit of NaN skips nothing.
            if (estimator.estimate(simulator.returns(path)) < limit
                || Arrays.binarySearch(priced, path) >= 0) {
              continue;
            }
            worstInBlock.add(path, WorstPaths.loss(simulator, path, positionLosses));
            added.incrementAndGet();
          }
          synchronized (worst) {
            worst.addAll(worstInBlock);
          }
        });
    worst.trim();
    return added.get();
  }
}
