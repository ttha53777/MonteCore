package io.github.ttha53777.montecore.engine.random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class Philox4x64Test {

  /**
   * Known-answer vectors published with the reference implementation:
   * https://github.com/DEShawResearch/random123/blob/main/tests/kat_vectors
   */
  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          # counter | key | expected
          0000000000000000 0000000000000000 0000000000000000 0000000000000000 | 0000000000000000 0000000000000000 | 16554d9eca36314c db20fe9d672d0fdc d7e772cee186176b 7e68b68aec7ba23b
          ffffffffffffffff ffffffffffffffff ffffffffffffffff ffffffffffffffff | ffffffffffffffff ffffffffffffffff | 87b092c3013fe90b 438c3c67be8d0224 9cc7d7c69cd777b6 a09caebf594f0ba0
          243f6a8885a308d3 13198a2e03707344 a4093822299f31d0 082efa98ec4e6c89 | 452821e638d01377 be5466cf34e90c6c | a528f45403e61d95 38c72dbd566e9788 a5a1610e72fd18b5 57bd43b5e52b7fe6
          """)
  void matchesReferenceVectors(String counter, String key, String expected) {
    long[] c = words(counter);
    long[] k = words(key);
    long[] actual = new long[Philox4x64.BLOCK_WORDS];

    Philox4x64.generate(k[0], k[1], c[0], c[1], c[2], c[3], actual, 0);

    assertArrayEquals(words(expected), actual);
  }

  @Test
  void writesOnlyTheRequestedBlock() {
    long[] expected = new long[Philox4x64.BLOCK_WORDS + 2];
    long[] block = new long[Philox4x64.BLOCK_WORDS];
    Philox4x64.generate(1, 2, 3, 4, 5, 6, block, 0);
    System.arraycopy(block, 0, expected, 1, block.length);

    long[] actual = new long[Philox4x64.BLOCK_WORDS + 2];
    Philox4x64.generate(1, 2, 3, 4, 5, 6, actual, 1);

    assertArrayEquals(expected, actual);
  }

  @Test
  void leavesOutputUnchangedWhenBlockDoesNotFit() {
    long[] out = new long[Philox4x64.BLOCK_WORDS];

    assertThrows(
        IndexOutOfBoundsException.class, () -> Philox4x64.generate(1, 2, 3, 4, 5, 6, out, 1));

    assertArrayEquals(new long[Philox4x64.BLOCK_WORDS], out);
  }

  private static long[] words(String hex) {
    String[] parts = hex.split(" ", -1);
    long[] result = new long[parts.length];
    for (int i = 0; i < parts.length; i++) {
      result[i] = HexFormat.fromHexDigitsToLong(parts[i]);
    }
    return result;
  }
}
