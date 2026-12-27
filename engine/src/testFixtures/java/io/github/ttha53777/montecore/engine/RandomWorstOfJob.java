package io.github.ttha53777.montecore.engine;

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
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.IntStream;

/**
 * Jobs with varied worst-of options, to compare ways of running a job on portfolios that nobody
 * picked.
 *
 * <p>Each has holdings in 5 to 10 assets, long and short, and 1 to 10 worst-of options on 2 to 5 of
 * them. The options are puts and calls, bought and sold, and expire from half a day after the
 * horizon to about two years. The horizon is 1 or 10 days, and confidence 97.5% or 99%.
 */
public final class RandomWorstOfJob {

  private static final double DAYS_PER_YEAR = 252;
  private static final double PRICE = 100;

  private RandomWorstOfJob() {}

  /**
   * Creates a job.
   *
   * @param id selects the job; the same one always gives the same job
   */
  public static SimulationJob create(int id, long paths, int pricingPaths) {
    Random random = new Random(id);
    int assets = 5 + random.nextInt(6);
    int options = 1 + random.nextInt(10);
    double horizonYears = (random.nextBoolean() ? 1 : 10) / DAYS_PER_YEAR;
    double correlation = 0.8 * random.nextDouble();

    List<Position> positions = new ArrayList<>();
    Map<String, Double> prices = new HashMap<>();
    double[] volatilities = new double[assets];
    for (int i = 0; i < assets; i++) {
      volatilities[i] = 0.1 + 0.6 * random.nextDouble();
      positions.add(new LinearPosition("A" + i, 500 * random.nextGaussian()));
      prices.put("A" + i, PRICE);
    }
    for (int i = 0; i < options; i++) {
      positions.add(option("W" + i, random, volatilities, horizonYears, correlation));
    }
    Portfolio portfolio =
        new Portfolio(positions, new Market(prices, 0.03), new PricingSettings(pricingPaths, 1));
    GbmModel model =
        new GbmModel(
            portfolio.assets(),
            new double[assets],
            volatilities,
            equalCorrelations(assets, correlation));
    double confidence = random.nextBoolean() ? 0.99 : 0.975;
    return new SimulationJob(model, portfolio, horizonYears, confidence, id, paths, 1_000);
  }

  private static WorstOfOption option(
      String name, Random random, double[] volatilities, double horizonYears, double correlation) {
    int count = 2 + random.nextInt(4);
    List<Integer> assets =
        new ArrayList<>(IntStream.range(0, volatilities.length).boxed().toList());
    Collections.shuffle(assets, random);
    List<Underlying> underlyings = new ArrayList<>();
    for (int asset : assets.subList(0, count)) {
      double referencePrice = PRICE * (0.8 + 0.4 * random.nextDouble());
      underlyings.add(new Underlying("A" + asset, referencePrice, volatilities[asset] + 0.03));
    }
    // Evenly spread on a logarithmic scale, so that many expire soon after the horizon.
    double soonest = 0.5 / DAYS_PER_YEAR;
    double years = horizonYears + soonest * StrictMath.pow(2 / soonest, random.nextDouble());
    return new WorstOfOption(
        name,
        random.nextInt(3) == 0 ? OptionType.CALL : OptionType.PUT,
        2_000 * random.nextGaussian(),
        0.7 + 0.4 * random.nextDouble(),
        years,
        underlyings,
        equalCorrelations(count, correlation));
  }

  private static double[][] equalCorrelations(int assets, double correlation) {
    double[][] correlations = new double[assets][assets];
    for (int i = 0; i < assets; i++) {
      for (int j = 0; j < assets; j++) {
        correlations[i][j] = i == j ? 1 : correlation;
      }
    }
    return correlations;
  }
}
