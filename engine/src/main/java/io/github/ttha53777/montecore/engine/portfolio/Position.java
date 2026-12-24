package io.github.ttha53777.montecore.engine.portfolio;

import java.util.List;

/** One holding in a portfolio. */
public sealed interface Position permits LinearPosition, EuropeanOption, WorstOfOption {

  /** Returns the name that identifies the position in results. It must be unique in a portfolio. */
  String name();

  /** Returns the names of the assets whose prices determine the position's value. */
  List<String> assets();
}
