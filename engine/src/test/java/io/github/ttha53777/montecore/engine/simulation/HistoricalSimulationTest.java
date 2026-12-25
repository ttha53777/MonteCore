package io.github.ttha53777.montecore.engine.simulation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.ttha53777.montecore.engine.market.PriceHistory;
import io.github.ttha53777.montecore.engine.portfolio.EuropeanOption;
import io.github.ttha53777.montecore.engine.portfolio.LinearPosition;
import io.github.ttha53777.montecore.engine.portfolio.Market;
import io.github.ttha53777.montecore.engine.portfolio.Portfolio;
import io.github.ttha53777.montecore.engine.pricing.BlackScholes;
import io.github.ttha53777.montecore.engine.pricing.OptionType;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class HistoricalSimulationTest {

  /**
   * On each of 105 days, the asset loses a different amount from 0.1% to 10.5%, in shuffled order.
   * A position of 1000 therefore loses 1 to 105, and at 90% confidence the tail is 10.5 days. A
   * second position of 500 moves the opposite way by a tenth as much, which offsets 5% of each
   * loss.
   */
  @Test
  void measuresKnownLossesAndMatchesAssetsByName() throws InterruptedException {
    PriceHistory history = history(105);
    Portfolio portfolio =
        new Portfolio(List.of(new LinearPosition("HEDGE", 500), new LinearPosition("STOCK", 1000)));

    SimulationResult result = HistoricalSimulation.run(portfolio, history, 252, 0.9);

    assertEquals(95 * 0.95, result.risk().valueAtRisk(), 1e-9);
    assertEquals(88 * 0.95, result.risk().valueAtRiskLower(), 1e-9);
    assertEquals(102 * 0.95, result.risk().valueAtRiskUpper(), 1e-9);
    double stockShortfall = (1005 + 0.5 * 95) / 10.5;
    assertEquals(stockShortfall * 0.95, result.risk().expectedShortfall(), 1e-9);
    List<RiskContribution> contributions = result.contributions(1);
    assertEquals("HEDGE", contributions.get(0).position());
    assertEquals(-stockShortfall * 0.05, contributions.get(0).expectedShortfall(), 1e-9);
    assertEquals("STOCK", contributions.get(1).position());
    assertEquals(stockShortfall, contributions.get(1).expectedShortfall(), 1e-9);
  }

  @Test
  void rejectsMissingAssetsShortHistoriesAndInvalidConfidence() {
    PriceHistory history = history(105);
    Portfolio stock = new Portfolio(List.of(new LinearPosition("STOCK", 1000)));
    Portfolio other = new Portfolio(List.of(new LinearPosition("OTHER", 1000)));

    assertThrows(
        IllegalArgumentException.class, () -> HistoricalSimulation.run(other, history, 252, 0.9));
    assertThrows(
        IllegalArgumentException.class, () -> HistoricalSimulation.run(stock, history, 252, 0.99));
    assertThrows(
        IllegalArgumentException.class, () -> HistoricalSimulation.run(stock, history, 252, 1));
  }

  /**
   * The same losses of 0.1% to 10.5%, for ten sold puts that expire after one day. At a strike
   * equal to the current price, the seller pays 1 to 105, less the premium received.
   */
  @Test
  void optionsLoseOnePeriodOfTheirLife() {
    double premium = 10 * BlackScholes.value(OptionType.PUT, 100, 100, 1.0 / 252, 0.3, 0.02);

    SimulationResult result = HistoricalSimulation.run(soldPuts(1.0 / 252), history(105), 252, 0.9);

    assertEquals(95 - premium, result.risk().valueAtRisk(), 1e-9);
    assertEquals((1005 + 0.5 * 95) / 10.5 - premium, result.risk().expectedShortfall(), 1e-9);
  }

  @ParameterizedTest
  @ValueSource(doubles = {0, -252, Double.NaN, Double.POSITIVE_INFINITY})
  void rejectsInvalidPeriods(double periodsPerYear) {
    Portfolio stock = new Portfolio(List.of(new LinearPosition("STOCK", 1000)));

    assertThrows(
        IllegalArgumentException.class,
        () -> HistoricalSimulation.run(stock, history(105), periodsPerYear, 0.9));
  }

  @Test
  void rejectsOptionsThatExpireWithinAPeriod() {
    assertThrows(
        IllegalArgumentException.class,
        () -> HistoricalSimulation.run(soldPuts(1.0 / 252), history(105), 52, 0.9));
  }

  /** Volatility never changes, so there is nothing to adjust, except for the periods left out. */
  @Test
  void constantVolatilityNeedsNoAdjustment() throws InterruptedException {
    double[] prices = new double[401];
    prices[0] = 100;
    for (int day = 1; day < prices.length; day++) {
      prices[day] = prices[day - 1] * (day % 3 == 0 ? 1.01 : 1 / 1.01);
    }

    SimulationResult result = atCurrentVolatility(prices);

    assertEquals(1000 * (1 - 1 / 1.01), result.risk().valueAtRisk(), 1e-9);
    assertEquals(1000 * (1 - 1 / 1.01), result.risk().expectedShortfall(), 1e-9);
  }

  /** The price moves by 1% a day at first, and then by 3%, so every loss counts as 3%. */
  @Test
  void pastLossesAreScaledToCurrentVolatility() throws InterruptedException {
    double[] prices = new double[1001];
    prices[0] = 100;
    for (int day = 1; day < prices.length; day++) {
      double change = StrictMath.exp(day <= 500 ? 0.01 : 0.03);
      prices[day] = prices[day - 1] * (day % 2 == 0 ? change : 1 / change);
    }
    Portfolio stock = new Portfolio(List.of(new LinearPosition("STOCK", 1000)));

    SimulationResult unadjusted = HistoricalSimulation.run(stock, history(prices), 252, 0.6);
    SimulationResult adjusted = atCurrentVolatility(prices);

    double threePercent = 1000 * -StrictMath.expm1(-0.03);
    assertEquals(1000 * -StrictMath.expm1(-0.01), unadjusted.risk().valueAtRisk(), 1e-9);
    // Not exact, because the estimate takes a while to reach the new volatility.
    assertEquals(threePercent, adjusted.risk().valueAtRisk(), 0.05);
  }

  /** Without a limit, a 1% fall after a long pause would count as a fall of nearly 100%. */
  @Test
  void movesAfterAPauseAreNotScaledWithoutLimit() throws InterruptedException {
    double[] prices = new double[1001];
    prices[0] = 100;
    for (int day = 1; day < prices.length; day++) {
      boolean paused = day > 200 && day <= 900;
      prices[day] = prices[day - 1] * (paused ? 1 : day % 2 == 0 ? 1.01 : 1 / 1.01);
    }

    SimulationResult result = atCurrentVolatility(prices);

    // Volatility is at least a tenth of its average, so 1% can count as 10% times a little more.
    double worst = result.contributions(1).get(0).expectedShortfall();
    assertTrue(worst > 0 && worst < 200, "Expected shortfall " + worst);
  }

  @Test
  void pricesThatNeverChangeHaveNoRisk() {
    double[] prices = new double[401];
    Arrays.fill(prices, 100);

    assertEquals(0, atCurrentVolatility(prices).risk().expectedShortfall());
  }

  @ParameterizedTest
  @ValueSource(doubles = {0.5, 0.9, 0.99})
  void currentVolatilityNeeds50MorePeriods(double confidence) {
    int needed = HistoricalSimulation.minimumPeriodsAtCurrentVolatility(confidence);
    Portfolio stock = new Portfolio(List.of(new LinearPosition("STOCK", 1000)));
    double[] prices = new double[needed + 1];
    Arrays.fill(prices, 100);

    assertEquals(HistoricalSimulation.minimumPeriods(confidence) + 50, needed);
    SimulationResult unused =
        HistoricalSimulation.runAtCurrentVolatility(stock, history(prices), 252, confidence);
    for (int periods : new int[] {needed - 1, 50, 1}) {
      PriceHistory shorter = history(Arrays.copyOf(prices, periods + 1));
      assertThrows(
          IllegalArgumentException.class,
          () -> HistoricalSimulation.runAtCurrentVolatility(stock, shorter, 252, confidence));
    }
  }

  private static SimulationResult atCurrentVolatility(double[] prices) {
    Portfolio stock = new Portfolio(List.of(new LinearPosition("STOCK", 1000)));
    return HistoricalSimulation.runAtCurrentVolatility(stock, history(prices), 252, 0.95);
  }

  private static PriceHistory history(double[] prices) {
    List<LocalDate> dates =
        Stream.iterate(LocalDate.of(2024, 1, 1), date -> date.plusDays(1))
            .limit(prices.length)
            .toList();
    double[][] rows =
        Arrays.stream(prices).mapToObj(p -> new double[] {p}).toArray(double[][]::new);
    return new PriceHistory(List.of("STOCK"), dates, rows);
  }

  private static Portfolio soldPuts(double yearsToExpiry) {
    return new Portfolio(
        List.of(new EuropeanOption("PUTS", "STOCK", OptionType.PUT, -10, 100, yearsToExpiry, 0.3)),
        new Market(Map.of("STOCK", 100.0), 0.02));
  }

  private static PriceHistory history(int days) {
    List<Integer> losses = new ArrayList<>(IntStream.rangeClosed(1, days).boxed().toList());
    Collections.shuffle(losses, new Random(1));
    double[][] prices = new double[days + 1][];
    prices[0] = new double[] {100, 7, 50};
    for (int day = 0; day < days; day++) {
      double change = losses.get(day) / 1000.0;
      prices[day + 1] =
          new double[] {prices[day][0] * (1 - change), 7, prices[day][2] * (1 + change / 10)};
    }
    List<LocalDate> dates =
        Stream.iterate(LocalDate.of(2024, 1, 1), date -> date.plusDays(1)).limit(days + 1).toList();
    return new PriceHistory(List.of("STOCK", "UNUSED", "HEDGE"), dates, prices);
  }
}
