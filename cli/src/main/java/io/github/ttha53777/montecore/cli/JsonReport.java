package io.github.ttha53777.montecore.cli;

import io.github.ttha53777.montecore.engine.portfolio.PositionLoss;
import io.github.ttha53777.montecore.engine.portfolio.StressResult;
import io.github.ttha53777.montecore.engine.simulation.RiskContribution;
import io.github.ttha53777.montecore.engine.simulation.RiskReport;
import tools.jackson.core.json.JsonWriteFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** Formats an analysis for programs to read, with every bit of every number. */
final class JsonReport {

  /** Writes only ASCII, so that the system's encoding does not matter. */
  private static final JsonMapper MAPPER =
      JsonMapper.builder().enable(JsonWriteFeature.ESCAPE_NON_ASCII).build();

  private JsonReport() {}

  static String of(Analysis analysis, String version) {
    Arguments arguments = analysis.arguments();
    ObjectNode root = MAPPER.createObjectNode();
    root.put("version", version);
    root.putObject("settings")
        .put("confidence", arguments.confidence())
        .put("days", arguments.days())
        .put("paths", arguments.paths())
        .put("pricingPaths", arguments.pricingPaths())
        .put("seed", arguments.seed())
        .put("priceEveryPath", arguments.priceEveryPath());
    root.putObject("prices")
        .put("firstDate", analysis.firstDate().toString())
        .put("lastDate", analysis.lastDate().toString())
        .put("nextDate", analysis.nextDate().toString())
        .put("changes", analysis.changes());

    ArrayNode positions = root.putArray("positions");
    for (int i = 0; i < analysis.portfolio().size(); i++) {
      positions
          .addObject()
          .put("name", analysis.portfolio().positionNames().get(i))
          .put("value", analysis.portfolio().currentValue(i));
    }

    addMeasurement(root.putObject("historical"), analysis.historical());
    addMeasurement(root.putObject("historicalAtCurrentVolatility"), analysis.currentVolatility());
    ObjectNode model = root.putObject("model");
    model.put("pathsPriced", analysis.model().outcomesPriced());
    addRisk(model, analysis.model());

    ArrayNode scenarios = root.putArray("scenarios");
    for (StressResult result : analysis.scenarios()) {
      ObjectNode scenario =
          scenarios.addObject().put("name", result.scenario()).put("loss", result.loss());
      ArrayNode losses = scenario.putArray("positionLosses");
      for (PositionLoss loss : result.positionLosses()) {
        losses.addObject().put("position", loss.position()).put("loss", loss.loss());
      }
    }
    return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(root) + "\n";
  }

  private static void addMeasurement(ObjectNode object, Analysis.Measurement measurement) {
    if (measurement.risk().isPresent()) {
      addRisk(object, measurement.risk().get());
    } else {
      object.put("notAvailable", measurement.problem());
    }
  }

  private static void addRisk(ObjectNode object, Analysis.Risk risk) {
    RiskReport report = risk.report();
    object
        .put("valueAtRisk", report.valueAtRisk())
        .put("valueAtRiskLower", report.valueAtRiskLower())
        .put("valueAtRiskUpper", report.valueAtRiskUpper())
        .put("expectedShortfall", report.expectedShortfall())
        .put("expectedShortfallStandardError", report.expectedShortfallStandardError());
    ArrayNode contributions = object.putArray("contributions");
    for (RiskContribution contribution : risk.contributions()) {
      contributions
          .addObject()
          .put("position", contribution.position())
          .put("expectedShortfall", contribution.expectedShortfall())
          .put("standardError", contribution.standardError());
    }
  }
}
