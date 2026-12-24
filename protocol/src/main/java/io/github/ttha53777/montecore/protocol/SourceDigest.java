package io.github.ttha53777.montecore.protocol;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * Identifies the source code of the engine and the protocol.
 *
 * <p>Different versions of the engine may give results that differ in a few bits and look just as
 * plausible. A coordinator and its workers must therefore have the same digest.
 */
public final class SourceDigest {

  private static final String VALUE = read();

  private SourceDigest() {}

  /** Returns the digest that was computed when this code was built. */
  public static String value() {
    return VALUE;
  }

  private static String read() {
    try (InputStream file = SourceDigest.class.getResourceAsStream("source-digest.txt")) {
      if (file == null) {
        throw new IllegalStateException("The build did not include a source digest");
      }
      return new String(file.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
