package io.github.ttha53777.montecore.engine.random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class RandomStreamTest {

  @Test
  void unitIntervalExcludesBothEndsAndIsSymmetric() {
    assertEquals(0x1.0p-53, RandomStream.toOpenUnitInterval(0));
    assertEquals(1 - 0x1.0p-53, RandomStream.toOpenUnitInterval(-1));
  }

  @Test
  void drawsFollowTheDocumentedCounterLayout() {
    double[] actual = new double[6];
    new RandomStream(11, 22).fillNormals(33, actual);

    long[] words = new long[8];
    Philox4x64.generate(11, 22, 0, 33, 0, 0, words, 0);
    Philox4x64.generate(11, 22, 1, 33, 0, 0, words, 4);
    double[] expected = new double[6];
    for (int i = 0; i < expected.length; i++) {
      expected[i] = NormalDistribution.inverseCdf(RandomStream.toOpenUnitInterval(words[i]));
    }
    assertArrayEquals(expected, actual);
  }

  @Test
  void valuesDoNotDependOnWhichPathsWereReadBefore() {
    double[] fresh = normals(new RandomStream(1, 0), 7);

    RandomStream used = new RandomStream(1, 0);
    normals(used, 100);
    normals(used, 3);

    assertArrayEquals(fresh, normals(used, 7));
  }

  @Test
  void seedStreamAndPathEachChangeTheValues() {
    String base = Arrays.toString(normals(new RandomStream(1, 0), 7));

    assertNotEquals(base, Arrays.toString(normals(new RandomStream(2, 0), 7)));
    assertNotEquals(base, Arrays.toString(normals(new RandomStream(1, 1), 7)));
    assertNotEquals(base, Arrays.toString(normals(new RandomStream(1, 0), 8)));
  }

  private static double[] normals(RandomStream random, long path) {
    double[] out = new double[5];
    random.fillNormals(path, out);
    return out;
  }
}
