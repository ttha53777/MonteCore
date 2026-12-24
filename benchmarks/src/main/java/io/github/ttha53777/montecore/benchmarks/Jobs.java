package io.github.ttha53777.montecore.benchmarks;

import io.github.ttha53777.montecore.engine.portfolio.LinearPosition;
import io.github.ttha53777.montecore.engine.portfolio.Market;
import io.github.ttha53777.montecore.engine.portfolio.Portfolio;
import io.github.ttha53777.montecore.engine.portfolio.Position;
import io.github.ttha53777.montecore.engine.portfolio.PricingSettings;
import io.github.ttha53777.montecore.engine.portfolio.Underlying;
import io.github.ttha53777.montecore.engine.portfolio.WorstOfOption;
import io.github.ttha53777.montecore.engine.pricing.OptionType;
import io.github.ttha53777.montecore.engine.simulation.GbmModel;
import io.github.ttha53777.montecore.engine.simulation.SimulationJob;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Synthetic jobs with every pair of assets correlated, so no work can be skipped. */
final class Jobs {

  private Jobs() {}

  /** A portfolio without options. */
  static SimulationJob create(int assets, long paths, int blockSize) {
    return job(new Portfolio(linearPositions(assets)), paths, blockSize);
  }

  /**
   * Sold puts on the worst of 5 assets, with strikes from 70% to 95% and expiries from 3 months to
   * 2 years, and a holding in each of 20 assets.
   */
  static SimulationJob worstOf(int options, int pricingPaths, long paths, int blockSize) {
    int assets = 20;
    List<Position> positions = linearPositions(assets);
    Map<String, Double> prices = new HashMap<>();
    for (int i = 0; i < assets; i++) {
      prices.put(name(i), 100.0);
    }
    for (int option = 0; option < options; option++) {
      List<Underlying> underlyings = new ArrayList<>();
      for (int i = 0; i < 5; i++) {
        int asset = (option + i * (1 + option % 3)) % assets;
        underlyings.add(new Underlying(name(asset), 100, volatility(asset, assets) + 0.05));
      }
      double strike = 0.7 + 0.05 * (option % 6);
      double years = 0.25 * (1 + option % 8);
      positions.add(
          new WorstOfOption(
              "WORST_OF_" + option,
              OptionType.PUT,
              -1000,
              strike,
              years,
              underlyings,
              correlation(5)));
    }
    Portfolio portfolio =
        new Portfolio(positions, new Market(prices, 0.03), new PricingSettings(pricingPaths, 1));
    return job(portfolio, paths, blockSize);
  }

  private static SimulationJob job(Portfolio portfolio, long paths, int blockSize) {
    int assets = portfolio.assets().size();
    double[] drifts = new double[assets];
    double[] volatilities = new double[assets];
    for (int i = 0; i < assets; i++) {
      drifts[i] = 0.05;
      volatilities[i] = volatility(i, assets);
    }
    GbmModel model = new GbmModel(portfolio.assets(), drifts, volatilities, correlation(assets));
    return new SimulationJob(model, portfolio, 10.0 / 252, 0.99, 1, paths, blockSize);
  }

  private static List<Position> linearPositions(int assets) {
    List<Position> positions = new ArrayList<>();
    for (int i = 0; i < assets; i++) {
      positions.add(new LinearPosition(name(i), i % 4 == 3 ? -500 : 1000));
    }
    return positions;
  }

  private static String name(int asset) {
    return "ASSET_" + asset;
  }

  private static double volatility(int asset, int assets) {
    return 0.1 + 0.3 * asset / assets;
  }

  private static double[][] correlation(int assets) {
    double[][] correlation = new double[assets][assets];
    for (int i = 0; i < assets; i++) {
      Arrays.fill(correlation[i], 0.3);
      correlation[i][i] = 1;
    }
    return correlation;
  }
}
