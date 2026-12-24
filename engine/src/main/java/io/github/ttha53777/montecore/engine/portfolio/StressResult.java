package io.github.ttha53777.montecore.engine.portfolio;

import java.util.List;

/**
 * What a portfolio would lose in a scenario. Losses are positive and gains are negative.
 *
 * @param scenario the scenario's name
 * @param loss the whole portfolio's loss
 * @param positionLosses each position's loss, in the portfolio's order
 */
public record StressResult(String scenario, double loss, List<PositionLoss> positionLosses) {}
