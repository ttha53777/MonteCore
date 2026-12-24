package io.github.ttha53777.montecore.engine.portfolio;

/**
 * What one position would lose.
 *
 * @param loss positive for a loss and negative for a gain
 */
public record PositionLoss(String asset, double loss) {}
