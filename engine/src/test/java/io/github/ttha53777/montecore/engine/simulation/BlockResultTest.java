package io.github.ttha53777.montecore.engine.simulation;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.ttha53777.montecore.engine.GoldenJob;
import org.junit.jupiter.api.Test;

class BlockResultTest {

  private static final SimulationJob JOB = GoldenJob.LINEAR.job();
  private static final int BLOCK = 1;

  private final BlockResult result = BlockSimulator.simulate(JOB, BLOCK);
  private final long[] paths = result.paths();
  private final double[] losses = result.losses();

  @Test
  void rebuildsAResultFromItsParts() {
    BlockResult rebuilt = BlockResult.of(JOB, BLOCK, paths, losses);

    assertEquals(BLOCK, rebuilt.block());
    assertArrayEquals(paths, rebuilt.paths());
    assertArrayEquals(losses, rebuilt.losses());
  }

  /** The last block has 32 paths, fewer than the number of worst paths that a job keeps. */
  @Test
  void rebuildsABlockThatKeepsEveryPath() {
    int last = JOB.blockCount() - 1;
    BlockResult small = BlockSimulator.simulate(JOB, last);

    assertEquals(32, small.paths().length);
    assertArrayEquals(
        small.losses(), BlockResult.of(JOB, last, small.paths(), small.losses()).losses());
  }

  @Test
  void rejectsBlocksThatDoNotExist() {
    assertInvalid(-1);
    assertInvalid(JOB.blockCount());
  }

  @Test
  void rejectsTheWrongNumberOfPaths() {
    assertThrows(
        IllegalArgumentException.class,
        () -> BlockResult.of(JOB, BLOCK, new long[0], new double[0]));
    assertThrows(
        IllegalArgumentException.class, () -> BlockResult.of(JOB, BLOCK, paths, new double[1]));
    assertThrows(
        IllegalArgumentException.class, () -> BlockResult.of(JOB, BLOCK, new long[1], losses));
  }

  @Test
  void rejectsPathsOutsideTheBlock() {
    paths[0] = JOB.firstPath(BLOCK) - 1;
    assertInvalid(BLOCK);

    paths[0] = result.paths()[0];
    paths[paths.length - 1] = JOB.firstPath(BLOCK + 1);
    assertInvalid(BLOCK);
  }

  @Test
  void rejectsRepeatedPaths() {
    paths[1] = paths[0];

    assertInvalid(BLOCK);
  }

  @Test
  void rejectsLossesThatAreNotFinite() {
    losses[0] = Double.NaN;

    assertInvalid(BLOCK);
  }

  private void assertInvalid(int block) {
    assertThrows(IllegalArgumentException.class, () -> BlockResult.of(JOB, block, paths, losses));
  }
}
