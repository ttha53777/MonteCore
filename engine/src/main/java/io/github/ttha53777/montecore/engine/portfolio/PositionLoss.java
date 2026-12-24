package io.github.ttha53777.montecore.engine.portfolio;

/**
 * What one position would lose.
 *
 * @param position the position's name
 * @param loss positive for a loss and negative for a gain
 */
public record PositionLoss(String position, double loss) {}
