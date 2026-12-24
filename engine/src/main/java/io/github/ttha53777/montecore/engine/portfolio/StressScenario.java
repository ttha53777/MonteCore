package io.github.ttha53777.montecore.engine.portfolio;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A named, hypothetical market move, such as a 30% fall in equities.
 *
 * <p>A scenario says what would be lost if the move happened. It says nothing about how likely the
 * move is, and assumes that assets it does not mention stay unchanged.
 */
public final class StressScenario {

  private final String name;
  private final Map<String, Double> returns;

  /**
   * Creates a scenario.
   *
   * @param returns the price change of each affected asset as a fraction: -0.3 is a 30% fall. No
   *     price can fall by more than 100%.
   */
  public StressScenario(String name, Map<String, Double> returns) {
    this.name = name;
    this.returns = new TreeMap<>(returns);
    this.returns.forEach((asset, change) -> {
      if (!(change >= -1 && Double.isFinite(change))) {
        throw new IllegalArgumentException(
            "Return of " + asset + " must be finite and at least -1: " + change);
      }
    });
  }

  /**
   * Computes what the portfolio would lose.
   *
   * @throws IllegalArgumentException if the scenario mentions an asset that the portfolio does not
   *     hold, because a misspelled name would otherwise hide a loss
   * @throws ArithmeticException if the inputs are so extreme that the loss is not finite
   */
  public StressResult applyTo(Portfolio portfolio) {
    for (String asset : returns.keySet()) {
      if (!portfolio.assets().contains(asset)) {
        throw new IllegalArgumentException(
            "Scenario \"" + name + "\" changes " + asset + ", which the portfolio does not hold");
      }
    }
    List<PositionLoss> positionLosses = new ArrayList<>(portfolio.size());
    double total = 0;
    for (int i = 0; i < portfolio.size(); i++) {
      String asset = portfolio.assets().get(i);
      // Subtracting from zero avoids reporting -0.0.
      double loss = 0 - portfolio.marketValue(i) * returns.getOrDefault(asset, 0.0);
      positionLosses.add(new PositionLoss(asset, loss));
      total += loss;
    }
    if (!Double.isFinite(total)) {
      throw new ArithmeticException("Loss is not finite in scenario \"" + name + "\"");
    }
    return new StressResult(name, total, List.copyOf(positionLosses));
  }
}
