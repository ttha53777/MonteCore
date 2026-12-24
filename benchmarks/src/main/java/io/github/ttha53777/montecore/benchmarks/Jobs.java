package io.github.ttha53777.montecore.benchmarks;

import io.github.ttha53777.montecore.engine.portfolio.LinearPosition;
import io.github.ttha53777.montecore.engine.portfolio.Portfolio;
import io.github.ttha53777.montecore.engine.portfolio.Position;
import io.github.ttha53777.montecore.engine.simulation.GbmModel;
import io.github.ttha53777.montecore.engine.simulation.SimulationJob;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Synthetic jobs with every pair of assets correlated, so no work can be skipped. */
final class Jobs {

  private Jobs() {}

  static SimulationJob create(int assets, long paths, int blockSize) {
    double[] drifts = new double[assets];
    double[] volatilities = new double[assets];
    List<String> names = new ArrayList<>();
    List<Position> positions = new ArrayList<>();
    double[][] correlation = new double[assets][assets];
    for (int i = 0; i < assets; i++) {
      drifts[i] = 0.05;
      volatilities[i] = 0.1 + 0.3 * i / assets;
      names.add("ASSET_" + i);
      positions.add(new LinearPosition(names.get(i), i % 4 == 3 ? -500 : 1000));
      Arrays.fill(correlation[i], 0.3);
      correlation[i][i] = 1;
    }
    GbmModel model = new GbmModel(names, drifts, volatilities, correlation);
    return new SimulationJob(
        model, new Portfolio(positions), 10.0 / 252, 0.99, 1, paths, blockSize);
  }
}
