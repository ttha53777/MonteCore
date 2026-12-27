package io.github.ttha53777.montecore.engine.simulation;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** The risk measured over a set of outcomes, either simulated or historical. */
public final class SimulationResult {

  private static final int OUTCOMES_PER_TASK = 64;

  private final List<String> positions;
  private final double confidence;
  private final TailRanks ranks;
  private final WorstPaths worstPaths;
  private final Supplier<OutcomeSource> source;
  private final long outcomesPriced;
  private final double[] ascendingLosses;
  private final RiskReport risk;

  /**
   * Creates a result.
   *
   * @param source creates a source that can compute the worst outcomes again
   * @param outcomesPriced number of outcomes whose loss was computed exactly
   */
  SimulationResult(
      List<String> positions,
      double confidence,
      TailRanks ranks,
      WorstPaths worstPaths,
      Supplier<OutcomeSource> source,
      long outcomesPriced) {
    this.positions = positions;
    this.confidence = confidence;
    this.ranks = ranks;
    this.worstPaths = worstPaths;
    this.source = source;
    this.outcomesPriced = outcomesPriced;
    this.ascendingLosses = worstPaths.sortedLosses();
    this.risk = computeRisk();
  }

  /** Returns the risk of the whole portfolio. */
  public RiskReport risk() {
    return risk;
  }

  /**
   * Returns how many outcomes had their loss computed exactly. This is all of them, unless {@link
   * ScreenedRunner} found that some could be skipped.
   */
  public long outcomesPriced() {
    return outcomesPriced;
  }

  private RiskReport computeRisk() {
    double valueAtRisk = loss(ranks.valueAtRisk());
    double sum = 0;
    for (int rank = 1; rank <= ranks.wholeTailPaths(); rank++) {
      sum += loss(rank);
    }
    double expectedShortfall = tailMean(sum, valueAtRisk);

    double squares = 0;
    for (int rank = 1; rank <= ranks.wholeTailPaths(); rank++) {
      double deviation = loss(rank) - expectedShortfall;
      squares += deviation * deviation;
    }
    return new RiskReport(
        valueAtRisk,
        loss(ranks.lower()),
        loss(ranks.upper()),
        expectedShortfall,
        tailMeanStandardError(squares, expectedShortfall, valueAtRisk));
  }

  /** Returns the loss with the given rank, where 1 is the worst. */
  private double loss(int rank) {
    return ascendingLosses[ascendingLosses.length - rank];
  }

  /**
   * Splits expected shortfall between the positions, in the portfolio's order. A position's
   * contribution is its mean loss over the same worst outcomes, so contributions add up to the
   * portfolio's expected shortfall, apart from rounding. A negative contribution means the position
   * acts as a hedge in those outcomes.
   *
   * <p>This computes the worst outcomes again each time it is called. At 99% confidence that costs
   * about 1% of the original processor time.
   *
   * @param threads number of threads to use, which affects speed only
   * @throws InterruptedException if interrupted while waiting
   */
  public List<RiskContribution> contributions(int threads) throws InterruptedException {
    double[][] outcomes = worstOutcomes(threads);
    int count = positions.size();
    double[] sums = new double[count];
    double[] atValueAtRisk = new double[count];
    double[] nearValueAtRisk = new double[count];
    for (int rank = 1; rank <= ranks.lower(); rank++) {
      double[] losses = outcomes[rank - 1];
      for (int i = 0; i < count; i++) {
        if (rank <= ranks.wholeTailPaths()) {
          sums[i] += losses[i];
        } else if (rank == ranks.valueAtRisk()) {
          atValueAtRisk[i] = losses[i];
        }
        if (rank >= ranks.upper()) {
          nearValueAtRisk[i] += losses[i];
        }
      }
    }

    double[] means = new double[count];
    for (int i = 0; i < count; i++) {
      means[i] = tailMean(sums[i], atValueAtRisk[i]);
      nearValueAtRisk[i] /= ranks.lower() - ranks.upper() + 1;
    }

    double[] squares = new double[count];
    for (int rank = 1; rank <= ranks.wholeTailPaths(); rank++) {
      double[] losses = outcomes[rank - 1];
      for (int i = 0; i < count; i++) {
        double deviation = losses[i] - means[i];
        squares[i] += deviation * deviation;
      }
    }

    List<RiskContribution> contributions = new ArrayList<>(count);
    for (int i = 0; i < count; i++) {
      contributions.add(
          new RiskContribution(
              positions.get(i),
              means[i],
              tailMeanStandardError(squares[i], means[i], nearValueAtRisk[i])));
    }
    return List.copyOf(contributions);
  }

  /** Returns the position losses of each of the worst outcomes, from the worst to the least bad. */
  private double[][] worstOutcomes(int threads) throws InterruptedException {
    long[] paths = worstPaths.pathsWorstFirst();
    double[][] losses = new double[ranks.lower()][positions.size()];
    Parallel.run(
        Math.ceilDiv(losses.length, OUTCOMES_PER_TASK),
        threads,
        task -> {
          OutcomeSource outcomes = source.get();
          int first = task * OUTCOMES_PER_TASK;
          int end = Math.min(first + OUTCOMES_PER_TASK, losses.length);
          for (int i = first; i < end; i++) {
            outcomes.positionLosses(paths[i], losses[i]);
          }
        });
    return losses;
  }

  /** When the tail is not a whole number of paths, the path at VaR supplies the fraction. */
  private double tailMean(double wholePathSum, double atValueAtRisk) {
    double fraction = ranks.tailPaths() - ranks.wholeTailPaths();
    return (wholePathSum + fraction * atValueAtRisk) / ranks.tailPaths();
  }

  /**
   * Uses the asymptotic variance of a tail mean: the variance within the tail, plus a term for not
   * knowing where the tail begins. That term depends on the expected value at the boundary. For the
   * portfolio this is VaR itself. For one position it varies from path to path, so the caller
   * passes the mean over the paths within VaR's confidence interval.
   */
  private double tailMeanStandardError(double squares, double mean, double atBoundary) {
    double tailVariance = squares / ranks.wholeTailPaths();
    double excess = mean - atBoundary;
    return Math.sqrt((tailVariance + confidence * excess * excess) / ranks.tailPaths());
  }
}
