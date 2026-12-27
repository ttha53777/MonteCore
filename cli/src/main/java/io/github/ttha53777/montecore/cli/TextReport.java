package io.github.ttha53777.montecore.cli;

import io.github.ttha53777.montecore.engine.portfolio.StressResult;
import io.github.ttha53777.montecore.engine.simulation.RiskReport;
import java.math.BigDecimal;
import java.util.Formatter;
import java.util.Locale;

/** Formats an analysis for people to read. */
final class TextReport {

  /** Below this, whole numbers would hide too much. */
  private static final double SMALL_PORTFOLIO = 10_000;

  /** Reached with fewer than 200 daily changes, which is most of a year. */
  private static final double LARGE_VOLATILITY_ERROR = 0.05;

  private final Analysis analysis;
  private final int decimals;
  private final Formatter out = new Formatter(Locale.ROOT);

  private TextReport(Analysis analysis) {
    this.analysis = analysis;
    double gross = 0;
    for (int i = 0; i < analysis.portfolio().size(); i++) {
      gross += Math.abs(analysis.portfolio().currentValue(i));
    }
    this.decimals = gross < SMALL_PORTFOLIO ? 2 : 0;
  }

  static String of(Analysis analysis) {
    TextReport report = new TextReport(analysis);
    report.risk();
    report.positions();
    report.scenarios();
    return report.out.toString();
  }

  private void risk() {
    out.format(
        "Portfolio on %s, from %,d daily price changes since %s\n",
        analysis.lastDate(), analysis.changes(), analysis.firstDate());
    out.format("\n");
    int days = analysis.arguments().days();
    out.format(
        "%-42s%13s%22s\n",
        String.format(
            Locale.ROOT,
            "Loss over %,d %s, at %s%% confidence",
            days,
            days == 1 ? "day" : "days",
            percent(analysis.arguments().confidence())),
        "Value at risk",
        "Expected shortfall");
    historicalRow("Past price changes", analysis.historical());
    historicalRow("Past price changes at current volatility", analysis.currentVolatility());
    riskRow("Normal model fitted to the same prices", analysis.model().report());
    out.format(
        analysis.historical().risk().isPresent()
            ? "  All assume that the future is like these prices. The model also understates extreme losses.\n"
            : "  This assumes that the future is like these prices, and understates extreme losses.\n");
    if (analysis.currentVolatility().risk().isPresent() && analysis.daysToNextDate() > 1) {
      out.format(
          "  Only the estimate at current volatility allows for the %d days until the next prices, on %s.\n",
          analysis.daysToNextDate(), analysis.nextDate());
    }
    if (days > 1) {
      out.format(
          "  Tests on real prices suggest that losses over several days are understated further.\n");
    }
    if (analysis.volatilityError() >= LARGE_VOLATILITY_ERROR) {
      out.format(
          "  With so few prices, the model's volatilities are uncertain by %s%% or more. ± does not include that.\n",
          rounded(100 * analysis.volatilityError(), 0));
    }
    if (analysis.hasOptionsPricedBySimulation()) {
      out.format(
          "  ± does not include the error of pricing worst-of options. Another --seed shows its size.\n");
    }
    long priced = analysis.model().outcomesPriced();
    if (priced < analysis.arguments().paths()) {
      out.format(
          "  Worst-of options were priced on %,d of %,d paths: those that could be among the worst.\n",
          priced, analysis.arguments().paths());
    }
    if (analysis.hasOptions()) {
      out.format(
          "  Implied volatility is held constant, which understates the risk of sold options.\n");
    }
  }

  private void historicalRow(String method, Analysis.Measurement measurement) {
    if (measurement.risk().isPresent()) {
      riskRow(method, measurement.risk().get().report());
    } else {
      out.format("  %-40s  %s\n", method, "Not available: " + measurement.problem());
    }
  }

  private void riskRow(String method, RiskReport report) {
    out.format(
        "  %-40s%13s%22s\n",
        method,
        money(report.valueAtRisk()),
        money(report.expectedShortfall()) + " ± " + money(report.expectedShortfallStandardError()));
  }

  private void positions() {
    int width = "Position".length();
    for (String name : analysis.portfolio().positionNames()) {
      width = Math.max(width, name.length() + 2);
    }
    String row = "%-" + width + "s%16s%38s\n";
    double shortfall = analysis.model().report().expectedShortfall();
    out.format("\n");
    out.format(row, "Position", "Value", "Share of expected shortfall (model)");
    for (int i = 0; i < analysis.portfolio().size(); i++) {
      out.format(
          row,
          "  " + analysis.portfolio().positionNames().get(i),
          money(analysis.portfolio().currentValue(i)),
          share(analysis.model().contributions().get(i).expectedShortfall(), shortfall));
    }
    out.format(row, "  Total", money(analysis.totalValue()), share(shortfall, shortfall));
  }

  private void scenarios() {
    if (analysis.scenarios().isEmpty()) {
      return;
    }
    int width = 40;
    for (StressResult result : analysis.scenarios()) {
      width = Math.max(width, result.scenario().length() + 2);
    }
    String row = "%-" + width + "s%14s\n";
    out.format("\n");
    out.format(row, "Scenario", "Loss");
    for (StressResult result : analysis.scenarios()) {
      out.format(row, "  " + result.scenario(), money(result.loss()));
    }
  }

  private String money(double amount) {
    return rounded(amount, decimals);
  }

  /** A share means nothing if even the worst outcomes make no loss. */
  private static String share(double part, double whole) {
    return whole > 0 ? rounded(100 * part / whole, 0) + "%" : "-";
  }

  private static String rounded(double number, int decimals) {
    String format = "%,." + decimals + "f";
    String text = String.format(Locale.ROOT, format, number);
    String zero = String.format(Locale.ROOT, format, 0.0);
    return text.equals("-" + zero) ? zero : text;
  }

  /** Decimal arithmetic, because 100 * 0.975 may not be exactly 97.5. */
  private static String percent(double fraction) {
    return BigDecimal.valueOf(fraction).movePointRight(2).stripTrailingZeros().toPlainString();
  }
}
