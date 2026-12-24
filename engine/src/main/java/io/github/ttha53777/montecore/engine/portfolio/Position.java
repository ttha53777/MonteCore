package io.github.ttha53777.montecore.engine.portfolio;

/** One holding in a portfolio. */
public sealed interface Position permits LinearPosition, EuropeanOption {

  /** Returns the name that identifies the position in results. It must be unique in a portfolio. */
  String name();

  /** Returns the name of the asset whose price determines the position's value. */
  String asset();
}
