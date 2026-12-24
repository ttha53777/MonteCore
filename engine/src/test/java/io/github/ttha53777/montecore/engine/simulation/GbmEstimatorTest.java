package io.github.ttha53777.montecore.engine.simulation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.ttha53777.montecore.engine.TestAssets;
import io.github.ttha53777.montecore.engine.market.PriceHistory;
import io.github.ttha53777.montecore.engine.portfolio.Portfolio;
import io.github.ttha53777.montecore.engine.random.Cholesky;
import io.github.ttha53777.montecore.engine.random.RandomStream;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class GbmEstimatorTest {

  /**
   * Worked by hand. The first asset's log returns are 1% above and below its mean of 3%, so its
   * variance is 4 * 0.01^2 / 3 per period and its volatility over 3 periods is 0.02. The second
   * asset moves twice as far in the opposite direction, the third is unrelated, and the fourth
   * never moves.
   */
  @Test
  void estimatesKnownValues() {
    double[][] logReturns = {
      {0.04, -0.02, 0.01, 0},
      {0.02, 0.02, 0.01, 0},
      {0.04, -0.02, -0.01, 0},
      {0.02, 0.02, -0.01, 0}
    };

    GbmModel model = GbmEstimator.estimate(history(logReturns), 3);

    double[] volatilities = {0.02, 0.04, 0.02, 0};
    double[][] correlations = {{1, -1, 0, 0}, {-1, 1, 0, 0}, {0, 0, 1, 0}, {0, 0, 0, 1}};
    for (int i = 0; i < 4; i++) {
      assertEquals(0, model.drift(i));
      assertEquals(volatilities[i], model.volatility(i), 1e-15);
      for (int j = 0; j < 4; j++) {
        assertEquals(correlations[i][j], model.correlation(i, j), 1e-13);
      }
    }
  }

  /** Simulates 20,000 days from a known model, whose parameters must be recovered. */
  @Test
  void recoversTheModelThatGeneratedThePrices() {
    int periods = 20_000;
    double[] volatilities = {0.2, 0.4, 0.1};
    double[][] correlation = {{1, 0.7, -0.3}, {0.7, 1, 0}, {-0.3, 0, 1}};
    double[][] logReturns = simulate(volatilities, correlation, periods);

    GbmModel model = GbmEstimator.estimate(history(logReturns), 252);

    for (int i = 0; i < 3; i++) {
      double volatilityError = volatilities[i] / Math.sqrt(2.0 * periods);
      assertEquals(volatilities[i], model.volatility(i), 3 * volatilityError);
      for (int j = 0; j < i; j++) {
        double rho = correlation[i][j];
        double correlationError = (1 - rho * rho) / Math.sqrt(periods);
        assertEquals(rho, model.correlation(i, j), 3 * correlationError);
      }
    }
  }

  /**
   * With 30 periods and 60 assets, single correlations are poorly known and the matrix is singular.
   * The portfolio's own variance is still reproduced: it must equal the variance of the portfolio's
   * past returns. Volatility is tiny, so that returns are normal and VaR is 2.326 deviations.
   */
  @Test
  void keepsPortfolioRiskWhenThereAreFewerPeriodsThanAssets() throws InterruptedException {
    int assets = 60;
    int periods = 30;
    double[] volatilities = new double[assets];
    double[][] correlation = new double[assets][assets];
    double[] marketValues = new double[assets];
    for (int i = 0; i < assets; i++) {
      volatilities[i] = 1e-4 * (1 + i % 3);
      marketValues[i] = i % 4 == 0 ? -1e6 : 1e6;
      for (int j = 0; j < assets; j++) {
        correlation[i][j] = i == j ? 1 : 0.4;
      }
    }
    double[][] logReturns = simulate(volatilities, correlation, periods);
    Portfolio portfolio = TestAssets.portfolio(marketValues);

    GbmModel model = GbmEstimator.estimate(history(logReturns), 252);
    RiskReport risk =
        LocalRunner.run(new SimulationJob(model, portfolio, 1.0 / 252, 0.99, 1, 200_000, 10_000), 4)
            .risk();

    double expected = 2.326347874040841 * deviation(logReturns, marketValues);
    // The interval's half-width is 1.96 standard errors, so this allows about 3.
    double tolerance = 0.75 * (risk.valueAtRiskUpper() - risk.valueAtRiskLower());
    assertEquals(expected, risk.valueAtRisk(), tolerance);
  }

  @Test
  void rejectsInvalidInput() {
    PriceHistory onePeriod = history(new double[][] {{0.01}});
    PriceHistory enough = history(new double[][] {{0.01}, {0.02}});

    assertThrows(IllegalArgumentException.class, () -> GbmEstimator.estimate(onePeriod, 252));
    assertThrows(IllegalArgumentException.class, () -> GbmEstimator.estimate(enough, 0));
    assertThrows(IllegalArgumentException.class, () -> GbmEstimator.estimate(enough, Double.NaN));
  }

  /** Returns daily log returns with the given annual volatilities. */
  private static double[][] simulate(double[] volatilities, double[][] correlation, int periods) {
    Cholesky factor = Cholesky.ofCorrelation(correlation);
    RandomStream random = new RandomStream(1, 0);
    double[] normals = new double[volatilities.length];
    double[][] logReturns = new double[periods][volatilities.length];
    for (int period = 0; period < periods; period++) {
      random.fillNormals(period, normals);
      factor.correlate(normals, logReturns[period]);
      for (int i = 0; i < volatilities.length; i++) {
        logReturns[period][i] *= volatilities[i] / Math.sqrt(252);
      }
    }
    return logReturns;
  }

  /** Returns the standard deviation of the portfolio's profit over the given periods. */
  private static double deviation(double[][] logReturns, double[] marketValues) {
    double[] profits = new double[logReturns.length];
    double mean = 0;
    for (int period = 0; period < profits.length; period++) {
      for (int i = 0; i < marketValues.length; i++) {
        profits[period] += marketValues[i] * logReturns[period][i];
      }
      mean += profits[period] / profits.length;
    }
    double squares = 0;
    for (double profit : profits) {
      squares += (profit - mean) * (profit - mean);
    }
    return Math.sqrt(squares / (profits.length - 1));
  }

  private static PriceHistory history(double[][] logReturns) {
    int assets = logReturns[0].length;
    double[][] prices = new double[logReturns.length + 1][assets];
    for (int i = 0; i < assets; i++) {
      prices[0][i] = 100;
      for (int period = 0; period < logReturns.length; period++) {
        prices[period + 1][i] = prices[period][i] * Math.exp(logReturns[period][i]);
      }
    }
    List<LocalDate> dates =
        Stream.iterate(LocalDate.of(1900, 1, 1), date -> date.plusDays(1))
            .limit(prices.length)
            .toList();
    return new PriceHistory(TestAssets.names(assets), dates, prices);
  }
}
