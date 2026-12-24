package io.github.ttha53777.montecore.engine.random;

import java.util.Objects;

/**
 * The Philox4x64-10 counter-based random number generator.
 *
 * <p>Output is a pure function of a 128-bit key and a 256-bit counter. There is no state to advance
 * or hand over, so any worker can produce the random numbers for any simulation path directly from
 * the path's index, in any order.
 *
 * <p>For a fixed key the mapping from counter to output is a bijection: distinct counters never
 * produce the same block. This generator is not cryptographically secure.
 *
 * @see <a href="https://doi.org/10.1145/2063384.2063405">Salmon et al., "Parallel random numbers:
 *     as easy as 1, 2, 3" (SC11)</a>
 */
public final class Philox4x64 {

  /** Number of 64-bit words produced per counter value. */
  public static final int BLOCK_WORDS = 4;

  private static final int ROUNDS = 10;

  // Constants from the reference implementation (Random123). Changing them changes every result.
  private static final long MULTIPLIER_0 = 0xD2E7470EE14C6C93L;
  private static final long MULTIPLIER_1 = 0xCA5A826395121157L;
  private static final long KEY_INCREMENT_0 = 0x9E3779B97F4A7C15L;
  private static final long KEY_INCREMENT_1 = 0xBB67AE8584CAA73BL;

  private Philox4x64() {}

  /**
   * Writes the {@value #BLOCK_WORDS} random words for one key and counter to {@code out}, starting
   * at {@code offset}. Counter and key words are in the reference implementation's order.
   *
   * @throws IndexOutOfBoundsException if the block does not fit; {@code out} is then unchanged
   */
  public static void generate(
      long key0,
      long key1,
      long counter0,
      long counter1,
      long counter2,
      long counter3,
      long[] out,
      int offset) {
    Objects.checkFromIndexSize(offset, BLOCK_WORDS, out.length);

    long k0 = key0;
    long k1 = key1;
    long x0 = counter0;
    long x1 = counter1;
    long x2 = counter2;
    long x3 = counter3;

    for (int round = 0; round < ROUNDS; round++) {
      long high0 = Math.unsignedMultiplyHigh(MULTIPLIER_0, x0);
      long low0 = MULTIPLIER_0 * x0;
      long high1 = Math.unsignedMultiplyHigh(MULTIPLIER_1, x2);
      long low1 = MULTIPLIER_1 * x2;

      x0 = high1 ^ x1 ^ k0;
      x1 = low1;
      x2 = high0 ^ x3 ^ k1;
      x3 = low0;

      k0 += KEY_INCREMENT_0;
      k1 += KEY_INCREMENT_1;
    }

    out[offset] = x0;
    out[offset + 1] = x1;
    out[offset + 2] = x2;
    out[offset + 3] = x3;
  }
}
