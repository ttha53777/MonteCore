package io.github.ttha53777.montecore.engine.simulation;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class WorstPathsTest {

  private record Path(long index, double loss) {}

  /** Uses only six distinct losses, so almost every decision about what to keep is a tie. */
  @ParameterizedTest
  @ValueSource(ints = {1, 3, 50, 199, 200, 1000})
  void keepsTheSamePathsAsSortingThemAllInAnyOrder(int limit) {
    Random random = new Random(1);
    double[] values = {-2, -1, -0.0, 0.0, 1, 2};
    List<Path> all = new ArrayList<>();
    for (int i = 0; i < 1000; i++) {
      all.add(new Path(i, values[random.nextInt(values.length)]));
    }
    long[] expected =
        all.stream()
            .sorted(
                Comparator.comparingDouble(Path::loss).reversed().thenComparingLong(Path::index))
            .limit(limit)
            .mapToLong(Path::index)
            .toArray();

    for (int order = 0; order < 50; order++) {
      Collections.shuffle(all, random);
      WorstPaths worst = new WorstPaths(limit);
      all.forEach(path -> worst.add(path.index(), path.loss()));
      worst.trim();

      assertArrayEquals(expected, worst.pathsWorstFirst());
    }
  }

  @Test
  void keepsEverythingBelowTheLimit() {
    WorstPaths worst = new WorstPaths(10);
    worst.add(5, -1);
    worst.add(6, 3);
    worst.trim();

    assertArrayEquals(new double[] {-1, 3}, worst.sortedLosses());
    assertArrayEquals(new long[] {6, 5}, worst.pathsWorstFirst());
  }
}
