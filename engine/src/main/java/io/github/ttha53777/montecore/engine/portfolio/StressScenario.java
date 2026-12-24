package io.github.ttha53777.montecore.engine.portfolio;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A named, hypothetical market move, such as a 30% fall in equities.
 *
 * <p>A scenario says what would be lost if the move happened. It says nothing about how likely the
 * move is, and assumes that assets it does not mention stay unchanged. The move is instantaneous,
 * so options come no closer to expiry.
 */
public final class StressScenario {

  private final String name;
  private final Map<String, Double> returns;
  private final double volatilityChange;

  /** Creates a scenario in which implied volatilities do not change. */
  public StressScenario(String name, Map<String, Double> returns) {
    this(name, returns, 0);
  }

  /**
   * Creates a scenario.
   *
   * @param returns the price change of each affected asset as a fraction: -0.3 is a 30% fall. No
   *     price can fall by more than 100%.
   * @param volatilityChange amount added to the implied volatility of every option: 0.15 turns 20%
   *     into 35%. Volatility usually rises when prices fall.
   */
  public StressScenario(String name, Map<String, Double> returns, double volatilityChange) {
    if (!Double.isFinite(volatilityChange)) {
      throw new IllegalArgumentException("Volatility change must be finite: " + volatilityChange);
    }
    this.name = name;
    this.volatilityChange = volatilityChange;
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
   *     hold, because a misspelled name would otherwise hide a loss, or if it would leave an option
   *     without a positive volatility
   * @throws ArithmeticException if the inputs are so extreme that the loss is not finite
   */
  public StressResult applyTo(Portfolio portfolio) {
    for (String asset : returns.keySet()) {
      if (!portfolio.assets().contains(asset)) {
        throw new IllegalArgumentException(
            "Scenario \"" + name + "\" changes " + asset + ", which the portfolio does not hold");
      }
    }
    portfolio.requirePositiveVolatilityAfter(volatilityChange);
    double[] assetReturns =
        portfolio.assets().stream().mapToDouble(a -> returns.getOrDefault(a, 0.0)).toArray();
    double[] losses = new double[portfolio.size()];
    portfolio.computeLosses(assetReturns, 0, volatilityChange, losses);

    List<PositionLoss> positionLosses = new ArrayList<>(losses.length);
    double total = 0;
    for (int i = 0; i < losses.length; i++) {
      positionLosses.add(new PositionLoss(portfolio.positionNames().get(i), losses[i]));
      total += losses[i];
    }
    if (!Double.isFinite(total)) {
      throw new ArithmeticException("Loss is not finite in scenario \"" + name + "\"");
    }
    return new StressResult(name, total, List.copyOf(positionLosses));
  }
}
