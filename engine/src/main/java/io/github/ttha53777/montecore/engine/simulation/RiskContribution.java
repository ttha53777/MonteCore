package io.github.ttha53777.montecore.engine.simulation;

/**
 * One position's part of the portfolio's expected shortfall.
 *
 * @param asset the name of the position's asset
 * @param expectedShortfall the position's mean loss in the portfolio's worst outcomes; negative if
 *     it offsets the losses of other positions
 * @param standardError approximate standard error of that estimate, from sampling alone
 */
public record RiskContribution(String asset, double expectedShortfall, double standardError) {}
