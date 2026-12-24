package io.github.ttha53777.montecore.benchmarks;

import io.github.ttha53777.montecore.engine.montecarlo.GbmModel;
import io.github.ttha53777.montecore.engine.montecarlo.Portfolio;
import io.github.ttha53777.montecore.engine.montecarlo.SimulationJob;
import java.util.Arrays;

/** Synthetic jobs with every pair of assets correlated, so no work can be skipped. */
final class Jobs {

  private Jobs() {}

  static SimulationJob create(int assets, long paths, int blockSize) {
    double[] drifts = new double[assets];
    double[] volatilities = new double[assets];
    double[] marketValues = new double[assets];
    double[][] correlation = new double[assets][assets];
    for (int i = 0; i < assets; i++) {
      drifts[i] = 0.05;
      volatilities[i] = 0.1 + 0.3 * i / assets;
      marketValues[i] = i % 4 == 3 ? -500 : 1000;
      Arrays.fill(correlation[i], 0.3);
      correlation[i][i] = 1;
    }
    GbmModel model = new GbmModel(drifts, volatilities, correlation);
    return new SimulationJob(
        model, new Portfolio(marketValues), 10.0 / 252, 0.99, 1, paths, blockSize);
  }
}
