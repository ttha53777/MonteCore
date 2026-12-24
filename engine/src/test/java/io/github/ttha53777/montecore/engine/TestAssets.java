package io.github.ttha53777.montecore.engine;

import io.github.ttha53777.montecore.engine.portfolio.LinearPosition;
import io.github.ttha53777.montecore.engine.portfolio.Portfolio;
import java.util.List;
import java.util.stream.IntStream;

/** Generates asset names for tests in which the names do not matter: A0, A1, and so on. */
public final class TestAssets {

  private TestAssets() {}

  public static List<String> names(int count) {
    return IntStream.range(0, count).mapToObj(i -> "A" + i).toList();
  }

  public static Portfolio portfolio(double... marketValues) {
    return new Portfolio(
        IntStream.range(0, marketValues.length)
            .mapToObj(i -> new LinearPosition("A" + i, marketValues[i]))
            .toList());
  }
}
