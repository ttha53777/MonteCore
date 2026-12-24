package io.github.ttha53777.montecore.engine.portfolio;

/** Argument checks shared by the positions. */
final class Checks {

  private Checks() {}

  static void requirePositive(double value, String description, String name) {
    if (!(value > 0 && Double.isFinite(value))) {
      throw new IllegalArgumentException(
          description + " of " + name + " must be positive and finite: " + value);
    }
  }
}
