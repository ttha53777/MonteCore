package io.github.ttha53777.montecore.engine.portfolio;

/**
 * How to value positions that have no formula and are priced by simulation. Both settings affect
 * results.
 *
 * @param paths simulated paths per price; the pricing error falls with the square root of this
 *     number, and the cost is proportional to it
 * @param seed selects the random numbers; running again with another seed shows how large the
 *     pricing error is, which the standard errors in results do not include
 */
public record PricingSettings(int paths, long seed) {

  /** Validates the settings. */
  public PricingSettings {
    if (paths <= 0) {
      throw new IllegalArgumentException("Pricing paths must be positive: " + paths);
    }
  }
}
