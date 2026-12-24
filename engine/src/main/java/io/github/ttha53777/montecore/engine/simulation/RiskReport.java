package io.github.ttha53777.montecore.engine.simulation;

/**
 * Risk estimates in the portfolio's currency. Losses are positive and gains are negative.
 *
 * <p>The interval and standard error describe sampling error only. They do not account for errors
 * in the model or its parameters.
 *
 * @param valueAtRisk the loss not exceeded with the job's confidence level
 * @param valueAtRiskLower lower end of an approximate 95% confidence interval for VaR
 * @param valueAtRiskUpper upper end of an approximate 95% confidence interval for VaR
 * @param expectedShortfall the mean loss in the worst {@code 1 - confidence} of outcomes
 * @param expectedShortfallStandardError approximate standard error of the expected shortfall
 */
public record RiskReport(
    double valueAtRisk,
    double valueAtRiskLower,
    double valueAtRiskUpper,
    double expectedShortfall,
    double expectedShortfallStandardError) {}
