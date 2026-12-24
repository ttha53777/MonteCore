package io.github.ttha53777.montecore.engine.portfolio;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Rules for the names that connect positions, models, scenarios, and price histories. */
public final class AssetNames {

  private AssetNames() {}

  /**
   * Returns an unmodifiable copy of the names.
   *
   * @throws IllegalArgumentException if there are none, if any is blank or has surrounding spaces,
   *     or if any is repeated
   */
  public static List<String> copyOf(List<String> names) {
    if (names.isEmpty()) {
      throw new IllegalArgumentException("At least one asset is required");
    }
    Set<String> seen = new HashSet<>();
    for (String name : names) {
      if (name.isBlank() || !name.equals(name.strip())) {
        throw new IllegalArgumentException(
            "Asset name must not be blank or have surrounding spaces: \"" + name + "\"");
      }
      if (!seen.add(name)) {
        throw new IllegalArgumentException("Asset is listed more than once: " + name);
      }
    }
    return List.copyOf(names);
  }
}
