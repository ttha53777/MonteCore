package io.github.ttha53777.montecore.engine.montecarlo;

import java.util.ArrayList;
import java.util.List;

/** The result of a completed job. */
public final class SimulationResult {

  private final SimulationJob job;
  private final TailRanks ranks;
  private final double[] ascendingLosses;
  private final WorstPaths worstPaths;
  private final RiskReport risk;

  SimulationResult(SimulationJob job, WorstPaths worstPaths) {
    this.job = job;
    this.ranks = job.tailRanks();
    this.worstPaths = worstPaths;
    this.ascendingLosses = worstPaths.sortedLosses();
    this.risk = computeRisk();
  }

  /** Returns the risk of the whole portfolio. */
  public RiskReport risk() {
    return risk;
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
   * <p>This replays the worst paths twice, on the calling thread, each time it is called. At 99%
   * confidence that costs about 2% of the original simulation's processor time.
   */
  public List<RiskContribution> contributions() {
    long[] paths = worstPaths.pathsWorstFirst();
    int assets = job.model().assetCount();
    PathSimulator simulator = new PathSimulator(job);
    double[] losses = new double[assets];
    double[] sums = new double[assets];
    double[] atValueAtRisk = new double[assets];
    double[] nearValueAtRisk = new double[assets];
    for (int rank = 1; rank <= ranks.lower(); rank++) {
      simulator.simulate(paths[rank - 1], losses);
      for (int asset = 0; asset < assets; asset++) {
        if (rank <= ranks.wholeTailPaths()) {
          sums[asset] += losses[asset];
        } else if (rank == ranks.valueAtRisk()) {
          atValueAtRisk[asset] = losses[asset];
        }
        if (rank >= ranks.upper()) {
          nearValueAtRisk[asset] += losses[asset];
        }
      }
    }

    double[] means = new double[assets];
    for (int asset = 0; asset < assets; asset++) {
      means[asset] = tailMean(sums[asset], atValueAtRisk[asset]);
      nearValueAtRisk[asset] /= ranks.lower() - ranks.upper() + 1;
    }

    double[] squares = new double[assets];
    for (int rank = 1; rank <= ranks.wholeTailPaths(); rank++) {
      simulator.simulate(paths[rank - 1], losses);
      for (int asset = 0; asset < assets; asset++) {
        double deviation = losses[asset] - means[asset];
        squares[asset] += deviation * deviation;
      }
    }

    List<RiskContribution> contributions = new ArrayList<>(assets);
    for (int asset = 0; asset < assets; asset++) {
      contributions.add(
          new RiskContribution(
              means[asset],
              tailMeanStandardError(squares[asset], means[asset], nearValueAtRisk[asset])));
    }
    return List.copyOf(contributions);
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
    return Math.sqrt((tailVariance + job.confidence() * excess * excess) / ranks.tailPaths());
  }
}
