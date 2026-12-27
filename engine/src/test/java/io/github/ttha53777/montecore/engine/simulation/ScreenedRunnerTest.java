package io.github.ttha53777.montecore.engine.simulation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.ttha53777.montecore.engine.GoldenJob;
import io.github.ttha53777.montecore.engine.RandomWorstOfJob;
import io.github.ttha53777.montecore.engine.portfolio.LinearPosition;
import io.github.ttha53777.montecore.engine.portfolio.Market;
import io.github.ttha53777.montecore.engine.portfolio.Portfolio;
import io.github.ttha53777.montecore.engine.portfolio.Position;
import io.github.ttha53777.montecore.engine.portfolio.PricingSettings;
import io.github.ttha53777.montecore.engine.portfolio.Underlying;
import io.github.ttha53777.montecore.engine.portfolio.WorstOfOption;
import io.github.ttha53777.montecore.engine.pricing.OptionType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Pricing every path is the reference, so nothing here uses a tolerance. The report includes the
 * least bad loss that is kept, so it differs if even one of the worst paths was missed.
 */
class ScreenedRunnerTest {

  private static final double HORIZON = 10.0 / 252;

  @Test
  void matchesTheGoldenResultWithAnyThreadCount() throws InterruptedException {
    GoldenJob golden = GoldenJob.WORST_OF_OPTION;
    long priced = ScreenedRunner.run(golden.job(), 1).outcomesPriced();
    assertTrue(priced < golden.job().pathCount() / 10, "Priced " + priced);

    for (int threads : new int[] {1, 2, 8}) {
      SimulationResult result = ScreenedRunner.run(golden.job(), threads);

      assertEquals(golden.risk(), result.risk());
      assertEquals(golden.contributions(), result.contributions(threads));
      assertEquals(priced, result.outcomesPriced());
    }
  }

  @Test
  void matchesPricingEveryPathOnRandomPortfolios() throws InterruptedException {
    for (int id = 0; id < 20; id++) {
      SimulationJob job = RandomWorstOfJob.create(id, 20_000, 100);
      SimulationResult result = ScreenedRunner.run(job, 4);

      assertEquals(LocalRunner.run(job, 4).risk(), result.risk(), "Job " + id);
      assertTrue(result.outcomesPriced() < job.pathCount(), "Job " + id);
    }
  }

  /** The option's value bends most sharply at the strike when it expires at the horizon. */
  @ParameterizedTest
  @ValueSource(doubles = {0, 0.5, 1, 5})
  void matchesPricingEveryPathCloseToExpiry(double daysLeft) throws InterruptedException {
    for (OptionType type : OptionType.values()) {
      SimulationJob job = job(3, 0.35, 0.8, type, HORIZON + daysLeft / 252);
      SimulationResult result = ScreenedRunner.run(job, 4);

      assertEquals(LocalRunner.run(job, 4).risk(), result.risk());
      assertTrue(result.outcomesPriced() < job.pathCount() / 2);
    }
  }

  private enum BadEstimator implements LossEstimator {
    ALWAYS_ZERO {
      @Override
      public double estimate(double[] returns) {
        return 0;
      }
    },
    /** Ranks every path the wrong way round. */
    BACKWARDS {
      @Override
      public double estimate(double[] returns) {
        return 1000 * Arrays.stream(returns).sum();
      }
    },
    /** Fails only on a few of the worst paths, and in the way that would hide them. */
    RARELY_MINUS_INFINITY {
      @Override
      public double estimate(double[] returns) {
        return returns[0] < -0.14 ? Double.NEGATIVE_INFINITY : -500 * returns[0];
      }
    }
  }

  /** The margin must make up for estimates that are wrong. */
  @ParameterizedTest
  @EnumSource
  void badEstimatesCostTimeAndNotAccuracy(BadEstimator estimator) throws InterruptedException {
    GoldenJob golden = GoldenJob.WORST_OF_OPTION;

    SimulationResult result = ScreenedRunner.run(golden.job(), 4, estimator);

    assertEquals(golden.risk(), result.risk());
    assertEquals(golden.job().pathCount(), result.outcomesPriced());
  }

  /** Ignores the option, so the estimates are roughly right and often too low. */
  @Test
  void theMarginRecoversPathsThatEstimatesRankTooLow() throws InterruptedException {
    GoldenJob golden = GoldenJob.WORST_OF_OPTION;
    SimulationJob job = golden.job();
    Portfolio portfolio = job.portfolio();
    LossEstimator holdingsOnly =
        returns -> {
          double loss = 0;
          for (int i = 0; i < portfolio.size() - 1; i++) {
            loss += portfolio.loss(i, returns, job.horizonYears(), 0);
          }
          return loss;
        };

    SimulationResult result = ScreenedRunner.run(job, 4, holdingsOnly);

    assertEquals(golden.risk(), result.risk());
    assertTrue(result.outcomesPriced() > 2L * job.tailRanks().lower());
    assertTrue(result.outcomesPriced() < job.pathCount());
  }

  /** These make some terms of the fit redundant. */
  @Test
  void handlesAssetsThatDoNotMoveOrMoveTogether() throws InterruptedException {
    for (SimulationJob job :
        List.of(
            job(3, 0, 0.8, OptionType.PUT, 0.5), // the first asset does not move
            job(3, 0.35, 1, OptionType.PUT, 0.5))) {
      SimulationResult result = ScreenedRunner.run(job, 4);

      assertEquals(LocalRunner.run(job, 4).risk(), result.risk());
      assertTrue(result.outcomesPriced() < job.pathCount() / 2);
    }
  }

  @Test
  void pricesEveryPathWhenEstimatesWouldNotHelp() throws InterruptedException {
    SimulationJob worstOf = GoldenJob.WORST_OF_OPTION.job();
    for (SimulationJob job :
        List.of(
            GoldenJob.EUROPEAN_OPTIONS.job(),
            job(19, 0.35, 0.5, OptionType.PUT, 0.5),
            resized(worstOf, 9_999, 0.99),
            resized(worstOf, 10_000, 0.4))) {
      SimulationResult result = ScreenedRunner.run(job, 4);

      assertEquals(LocalRunner.run(job, 4).risk(), result.risk());
      assertEquals(job.pathCount(), result.outcomesPriced());
    }
  }

  /** At this drift every price overflows. */
  @Test
  void reportsLossesThatAreNotFinite() {
    SimulationJob job = job(2, 0.35, 0.5, OptionType.CALL, 0.5);
    GbmModel model =
        new GbmModel(
            job.model().assets(),
            new double[] {1e6, 1e6},
            new double[] {0.35, 0.35},
            new double[][] {{1, 0.5}, {0.5, 1}});
    SimulationJob overflowing =
        new SimulationJob(model, job.portfolio(), HORIZON, 0.99, 1, 20_000, 1_000);

    IllegalStateException failure =
        assertThrows(IllegalStateException.class, () -> ScreenedRunner.run(overflowing, 4));

    assertInstanceOf(ArithmeticException.class, failure.getCause());
  }

  @Test
  void stopsWhenInterrupted() {
    Thread.currentThread().interrupt();

    assertThrows(
        InterruptedException.class, () -> ScreenedRunner.run(GoldenJob.WORST_OF_OPTION.job(), 2));
  }

  private static SimulationJob resized(SimulationJob job, long paths, double confidence) {
    return new SimulationJob(
        job.model(),
        job.portfolio(),
        job.horizonYears(),
        confidence,
        job.seed(),
        paths,
        job.blockSize());
  }

  /** Holdings in every asset, and one sold option on all of them. */
  private static SimulationJob job(
      int assets, double firstVolatility, double correlation, OptionType type, double years) {
    List<Position> positions = new ArrayList<>();
    List<Underlying> underlyings = new ArrayList<>();
    Map<String, Double> prices = new HashMap<>();
    double[] volatilities = new double[assets];
    double[][] correlations = new double[assets][assets];
    for (int i = 0; i < assets; i++) {
      positions.add(new LinearPosition("A" + i, type == OptionType.PUT ? 1_000 : -1_000));
      underlyings.add(new Underlying("A" + i, 100, 0.38));
      prices.put("A" + i, 100.0);
      volatilities[i] = i == 0 ? firstVolatility : 0.35;
      Arrays.fill(correlations[i], correlation);
      correlations[i][i] = 1;
    }
    double strike = type == OptionType.PUT ? 0.9 : 1.02;
    positions.add(new WorstOfOption("W", type, -50_000, strike, years, underlyings, correlations));
    Portfolio portfolio =
        new Portfolio(positions, new Market(prices, 0.03), new PricingSettings(200, 1));
    GbmModel model =
        new GbmModel(portfolio.assets(), new double[assets], volatilities, correlations);
    return new SimulationJob(model, portfolio, HORIZON, 0.99, 1, 20_000, 1_000);
  }
}
