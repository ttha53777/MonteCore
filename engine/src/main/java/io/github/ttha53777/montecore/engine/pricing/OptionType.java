package io.github.ttha53777.montecore.engine.pricing;

/** Whether an option gives the right to buy or to sell. */
public enum OptionType {
  /** The right to buy the asset at the strike price. */
  CALL,
  /** The right to sell the asset at the strike price. */
  PUT
}
