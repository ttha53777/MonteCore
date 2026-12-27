package io.github.ttha53777.montecore.engine.simulation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Collects the paths with the largest losses, up to a fixed number.
 *
 * <p>Equal losses are ranked by path index, lowest first. Which paths are kept therefore never
 * depends on the order in which they were added.
 */
final class WorstPaths {

  private static final int INITIAL_CAPACITY = 64;

  private final int limit;
  private double[] losses = {};
  private long[] paths = {};
  private int size;

  /** The least bad path that can still matter, once {@code limit} paths are known. */
  private double floorLoss = Double.NEGATIVE_INFINITY;

  private long floorPath = -1;

  WorstPaths(int limit) {
    this.limit = limit;
  }

  /**
   * Computes a range of outcomes and keeps the worst.
   *
   * @throws ArithmeticException if a loss is not finite
   */
  static WorstPaths of(OutcomeSource source, int positions, long first, long end, int limit) {
    WorstPaths worst = new WorstPaths(limit);
    double[] positionLosses = new double[positions];
    for (long path = first; path < end; path++) {
      worst.add(path, loss(source, path, positionLosses));
    }
    worst.trim();
    return worst;
  }

  /**
   * Returns the whole portfolio's loss in one outcome.
   *
   * @param positionLosses a buffer with an entry for each position
   * @throws ArithmeticException if the loss is not finite
   */
  static double loss(OutcomeSource source, long outcome, double[] positionLosses) {
    source.positionLosses(outcome, positionLosses);
    double loss = 0;
    for (double positionLoss : positionLosses) {
      loss += positionLoss;
    }
    if (!Double.isFinite(loss)) {
      throw new ArithmeticException("Loss is not finite in outcome " + outcome);
    }
    return loss;
  }

  void add(long path, double loss) {
    if (!isWorse(path, loss, floorPath, floorLoss)) {
      return;
    }
    if (size == losses.length) {
      makeRoom();
    }
    losses[size] = loss;
    paths[size] = path;
    size++;
  }

  void addAll(WorstPaths other) {
    for (int i = 0; i < other.size; i++) {
      add(other.paths[i], other.losses[i]);
    }
  }

  /** Double.compare ranks 0.0 above -0.0, as Arrays.sort does. */
  private static boolean isWorse(long path, double loss, long otherPath, double otherLoss) {
    int comparison = Double.compare(loss, otherLoss);
    return comparison > 0 || (comparison == 0 && path < otherPath);
  }

  /**
   * Lets the buffer grow to twice the limit, and after that discards the paths that are not kept.
   */
  private void makeRoom() {
    int maximum = 2 * limit;
    if (size == maximum) {
      trim();
    } else {
      int capacity = (int) Math.min(maximum, Math.max(INITIAL_CAPACITY, 2L * size));
      losses = Arrays.copyOf(losses, capacity);
      paths = Arrays.copyOf(paths, capacity);
    }
  }

  /** Discards all but the worst paths, if there are more than the limit. */
  void trim() {
    if (size <= limit) {
      return;
    }
    double[] sorted = sortedLosses();
    floorLoss = sorted[size - limit];
    floorPath = lastPathKeptAt(floorLoss, sorted);
    int kept = 0;
    for (int i = 0; i < size; i++) {
      if (!isWorse(floorPath, floorLoss, paths[i], losses[i])) {
        losses[kept] = losses[i];
        paths[kept] = paths[i];
        kept++;
      }
    }
    size = kept;
  }

  /** Several paths may share the smallest kept loss. Returns the highest index that is kept. */
  private long lastPathKeptAt(double loss, double[] sorted) {
    int places = 0;
    for (int i = size - limit; i < size && Double.compare(sorted[i], loss) == 0; i++) {
      places++;
    }
    long[] tied = new long[size];
    int count = 0;
    for (int i = 0; i < size; i++) {
      if (Double.compare(losses[i], loss) == 0) {
        tied[count++] = paths[i];
      }
    }
    Arrays.sort(tied, 0, count);
    return tied[places - 1];
  }

  /** Returns the path indexes, in the order they were added. */
  long[] paths() {
    return Arrays.copyOf(paths, size);
  }

  /** Returns the losses, in the order they were added. */
  double[] losses() {
    return Arrays.copyOf(losses, size);
  }

  /** Returns the losses in ascending order. */
  double[] sortedLosses() {
    double[] sorted = Arrays.copyOf(losses, size);
    Arrays.sort(sorted);
    return sorted;
  }

  /** Returns path indexes from the worst loss to the least bad. */
  long[] pathsWorstFirst() {
    List<Integer> order = new ArrayList<>(size);
    for (int i = 0; i < size; i++) {
      order.add(i);
    }
    order.sort((a, b) -> isWorse(paths[a], losses[a], paths[b], losses[b]) ? -1 : 1);
    return order.stream().mapToLong(i -> paths[i]).toArray();
  }
}
