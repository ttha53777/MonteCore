package io.github.ttha53777.montecore.engine.random;

/**
 * Random numbers addressed by simulation path.
 *
 * <p>The values for a path depend only on the seed, stream, and path index. Philox is keyed by
 * (seed, stream), and its counter is (block of draws within the path, path index, 0, 0). Changing
 * this layout changes every simulation result.
 *
 * <p>Instances hold a reusable buffer and are not safe for use by multiple threads.
 */
public final class RandomStream {

  private static final double TWO_POW_MINUS_52 = 0x1.0p-52;

  private final long seed;
  private final long stream;
  private final long[] block = new long[Philox4x64.BLOCK_WORDS];

  /**
   * Creates a view of one stream.
   *
   * @param stream separates independent uses of randomness that share a seed
   */
  public RandomStream(long seed, long stream) {
    this.seed = seed;
    this.stream = stream;
  }

  /** Fills {@code out} with the path's first {@code out.length} standard normal values. */
  public void fillNormals(long path, double[] out) {
    for (int i = 0; i < out.length; i++) {
      int word = i % Philox4x64.BLOCK_WORDS;
      if (word == 0) {
        Philox4x64.generate(seed, stream, i / Philox4x64.BLOCK_WORDS, path, 0, 0, block, 0);
      }
      out[i] = NormalDistribution.inverseCdf(toOpenUnitInterval(block[word]));
    }
  }

  /**
   * Maps a random word to one of 2^52 evenly spaced values strictly between 0 and 1.
   *
   * <p>The values are cell midpoints, so they are symmetric about 0.5 and need no special case for
   * 0 or 1. The arithmetic is exact.
   */
  static double toOpenUnitInterval(long word) {
    return ((word >>> 12) + 0.5) * TWO_POW_MINUS_52;
  }
}
