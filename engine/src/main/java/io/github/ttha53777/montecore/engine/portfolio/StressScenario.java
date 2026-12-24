package io.github.ttha53777.montecore.engine.portfolio;

import java.util.ArrayList;
import java.util.List;

/**
 * A named, hypothetical market move, such as a 30% fall in equities.
 *
 * <p>A scenario says what would be lost if the move happened. It says nothing about how likely the
 * move is, and does not adjust assets that the caller leaves unchanged.
 */
public final class StressScenario {

  private final String name;
  private final double[] returns;

  /**
   * Creates a scenario.
   *
   * @param returns the price change of each asset, in the portfolio's order, as a fraction: -0.3 is
   *     a 30% fall. No price can fall by more than 100%.
   */
  public StressScenario(String name, double... returns) {
    for (int i = 0; i < returns.length; i++) {
      if (!(returns[i] >= -1 && Double.isFinite(returns[i]))) {
        throw new IllegalArgumentException(
            "Return of asset " + i + " must be finite and at least -1: " + returns[i]);
      }
    }
    this.name = name;
    this.returns = returns.clone();
  }

  /**
   * Computes what the portfolio would lose.
   *
   * @throws IllegalArgumentException if the portfolio does not have one position per scenario
   *     return
   * @throws ArithmeticException if the inputs are so extreme that the loss is not finite
   */
  public StressResult applyTo(Portfolio portfolio) {
    if (portfolio.size() != returns.length) {
      throw new IllegalArgumentException(
          "Scenario \""
              + name
              + "\" covers "
              + returns.length
              + " assets but the portfolio has "
              + portfolio.size());
    }
    List<Double> positionLosses = new ArrayList<>(returns.length);
    double total = 0;
    for (int i = 0; i < returns.length; i++) {
      double loss = 0 - portfolio.marketValue(i) * returns[i]; // Subtracting avoids reporting -0.0.
      positionLosses.add(loss);
      total += loss;
    }
    if (!Double.isFinite(total)) {
      throw new ArithmeticException("Loss is not finite in scenario \"" + name + "\"");
    }
    return new StressResult(name, total, List.copyOf(positionLosses));
  }
}
