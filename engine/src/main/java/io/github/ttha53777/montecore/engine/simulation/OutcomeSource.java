package io.github.ttha53777.montecore.engine.simulation;

/** Numbered outcomes that can be computed again on demand, such as simulated paths or past days. */
interface OutcomeSource {

  /** Writes each position's loss in the given outcome to {@code positionLosses}. */
  void positionLosses(long outcome, double[] positionLosses);
}
