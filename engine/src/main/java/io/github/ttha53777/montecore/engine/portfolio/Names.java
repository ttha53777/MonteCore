package io.github.ttha53777.montecore.engine.portfolio;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Rules for the names of assets and positions, which connect portfolios, models, and prices. */
public final class Names {

  private Names() {}

  /**
   * Returns an unmodifiable copy of the names.
   *
   * @param kind what the names identify, for error messages
   * @throws IllegalArgumentException if there are none, if any is blank or has surrounding spaces,
   *     or if any is repeated
   */
  public static List<String> copyOf(List<String> names, String kind) {
    if (names.isEmpty()) {
      throw new IllegalArgumentException("At least one " + kind + " is required");
    }
    Set<String> seen = new HashSet<>();
    for (String name : names) {
      if (name.isBlank() || !name.equals(name.strip())) {
        throw new IllegalArgumentException(
            "Name of " + kind + " must not be blank or have surrounding spaces: \"" + name + "\"");
      }
      if (!seen.add(name)) {
        throw new IllegalArgumentException(
            "Name of " + kind + " is listed more than once: " + name);
      }
    }
    return List.copyOf(names);
  }
}
