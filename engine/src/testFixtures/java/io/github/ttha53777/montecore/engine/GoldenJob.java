package io.github.ttha53777.montecore.engine;

import io.github.ttha53777.montecore.engine.portfolio.EuropeanOption;
import io.github.ttha53777.montecore.engine.portfolio.LinearPosition;
import io.github.ttha53777.montecore.engine.portfolio.Market;
import io.github.ttha53777.montecore.engine.portfolio.Portfolio;
import io.github.ttha53777.montecore.engine.portfolio.PricingSettings;
import io.github.ttha53777.montecore.engine.portfolio.Underlying;
import io.github.ttha53777.montecore.engine.portfolio.WorstOfOption;
import io.github.ttha53777.montecore.engine.pricing.OptionType;
import io.github.ttha53777.montecore.engine.simulation.GbmModel;
import io.github.ttha53777.montecore.engine.simulation.RiskContribution;
import io.github.ttha53777.montecore.engine.simulation.RiskReport;
import io.github.ttha53777.montecore.engine.simulation.SimulationJob;
import java.util.List;
import java.util.Map;

/**
 * Jobs with their exact expected results on every platform, however they are executed.
 *
 * <p>A change to a result here means published results change, which must be deliberate and stated
 * in the pull request. {@code src/test/reference/golden_result.py}, a separate high-precision
 * implementation, gives the same values to at least 12 significant digits.
 */
@SuppressWarnings("ImmutableEnumChecker") // Jobs cannot change, but Error Prone cannot tell.
public enum GoldenJob {
  /** Five correlated long and short positions, with a last block smaller than the others. */
  LINEAR(
      linear(),
      new RiskReport(
          62.949459279132434,
          61.51032578668904,
          64.87301645322992,
          72.026466202132,
          0.8572907617447754),
      List.of(
          new RiskContribution("A0", 35.081263396939626, 1.1206864669823735),
          new RiskContribution("A1", -0.2373182745581219, 0.6488960788411658),
          new RiskContribution("A2", 19.706395158127915, 0.6955292851232447),
          new RiskContribution("A3", 2.591132709329379, 0.1855955183409217),
          new RiskContribution("A4", 14.884993212293205, 0.6713618559710987))),

  /** The same job with a sold put, and a bought call that expires at the horizon. */
  EUROPEAN_OPTIONS(
      europeanOptions(),
      new RiskReport(
          77.6295312010837,
          75.62281530509162,
          79.86517651420525,
          89.65240867975777,
          1.1432165884590637),
      List.of(
          new RiskContribution("A0", 41.74223619308477, 0.8866484867912914),
          new RiskContribution("A1", -2.386160598829338, 0.6260793807685895),
          new RiskContribution("A2", 17.146064320055306, 0.7560928116545265),
          new RiskContribution("A3", 2.2607190683922425, 0.19470073549574599),
          new RiskContribution("A4", 11.861477967471629, 0.7126121797616876),
          new RiskContribution("SOLD_PUT", 16.58239167302235, 0.5002165999726212),
          new RiskContribution("BOUGHT_CALL", 2.4456800565608487, 0.01942282679256447))),

  /** The same job with a sold worst-of put in place of the European options. */
  WORST_OF_OPTION(
      worstOfOption(),
      new RiskReport(
          94.34352851813863,
          91.99021967211084,
          96.01860886583518,
          107.89799471113538,
          1.3162863596667715),
      List.of(
          new RiskContribution("A0", 30.03520641409204, 1.1986592985079543),
          new RiskContribution("A1", -3.692979388109277, 0.6272203396540463),
          new RiskContribution("A2", 26.525241997576217, 0.6566176474809992),
          new RiskContribution("A3", 2.6232169331008865, 0.18897437760756383),
          new RiskContribution("A4", 12.769593352255646, 0.7363514487269304),
          new RiskContribution("WORST_OF", 39.637715402219825, 0.8725240204716689)));

  private final SimulationJob job;
  private final RiskReport risk;
  private final List<RiskContribution> contributions;

  GoldenJob(SimulationJob job, RiskReport risk, List<RiskContribution> contributions) {
    this.job = job;
    this.risk = risk;
    this.contributions = contributions;
  }

  public SimulationJob job() {
    return job;
  }

  /** Returns the exact expected risk. */
  public RiskReport risk() {
    return risk;
  }

  /** Returns the exact expected contributions, in the portfolio's order. */
  public List<RiskContribution> contributions() {
    return contributions;
  }

  private static SimulationJob linear() {
    return job(
        new Portfolio(
            List.of(
                new LinearPosition("A0", 500),
                new LinearPosition("A1", -300),
                new LinearPosition("A2", 200),
                new LinearPosition("A3", 150),
                new LinearPosition("A4", 250))));
  }

  private static SimulationJob europeanOptions() {
    return job(
        new Portfolio(
            List.of(
                new LinearPosition("A0", 500),
                new LinearPosition("A1", -300),
                new LinearPosition("A2", 200),
                new LinearPosition("A3", 150),
                new LinearPosition("A4", 250),
                new EuropeanOption("SOLD_PUT", "A0", OptionType.PUT, -5, 95, 0.25, 0.3),
                new EuropeanOption("BOUGHT_CALL", "A2", OptionType.CALL, 3, 52, 10.0 / 252, 0.4)),
            new Market(Map.of("A0", 100.0, "A2", 50.0), 0.02)));
  }

  private static SimulationJob worstOfOption() {
    WorstOfOption worstOf =
        new WorstOfOption(
            "WORST_OF",
            OptionType.PUT,
            -600,
            0.95,
            0.25,
            List.of(
                new Underlying("A0", 100, 0.3),
                new Underlying("A2", 50, 0.4),
                new Underlying("A4", 20, 0.35)),
            new double[][] {{1, 0.5, 0.3}, {0.5, 1, 0.4}, {0.3, 0.4, 1}});
    return job(
        new Portfolio(
            List.of(
                new LinearPosition("A0", 500),
                new LinearPosition("A1", -300),
                new LinearPosition("A2", 200),
                new LinearPosition("A3", 150),
                new LinearPosition("A4", 250),
                worstOf),
            new Market(Map.of("A0", 100.0, "A2", 50.0, "A4", 21.0), 0.02),
            new PricingSettings(64, 20260101)));
  }

  private static SimulationJob job(Portfolio portfolio) {
    double[][] correlation = new double[5][5];
    for (int i = 0; i < 5; i++) {
      for (int j = 0; j < 5; j++) {
        correlation[i][j] = i == j ? 1 : Math.scalb(1.0, -Math.abs(i - j) - 1);
      }
    }
    GbmModel model =
        new GbmModel(
            List.of("A0", "A1", "A2", "A3", "A4"),
            new double[] {0.05, 0.02, 0.08, 0.03, 0.06},
            new double[] {0.2, 0.15, 0.35, 0.1, 0.25},
            correlation);
    return new SimulationJob(model, portfolio, 10.0 / 252, 0.99, 20260101, 20_000, 768);
  }
}
