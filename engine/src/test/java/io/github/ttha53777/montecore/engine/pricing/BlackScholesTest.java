package io.github.ttha53777.montecore.engine.pricing;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class BlackScholesTest {

  /**
   * Expected values come from {@code src/test/reference/option_values.py}. The first two are also a
   * worked example in Hull, "Options, Futures, and Other Derivatives", which gives 4.76 and 0.81.
   */
  @ParameterizedTest
  @CsvSource({
    "CALL, 42, 40, 0.5, 0.2, 0.1, 4.7594223928715332, 0.77913129094266894",
    "PUT, 42, 40, 0.5, 0.2, 0.1, 0.80859937290009358, -0.22086870905733106",
    "CALL, 100, 100, 1, 0.2, 0.05, 10.450583572185567, 0.63683065117561907",
    "PUT, 100, 100, 1, 0.2, 0.05, 5.5735260222569677, -0.36316934882438093",
    "CALL, 80, 100, 0.25, 0.35, 0.02, 0.7934918532707673, 0.12322104521470296",
    "PUT, 80, 100, 0.25, 0.35, 0.02, 20.294739772538999, -0.87677895478529704",
    "CALL, 150, 90, 2, 0.6, -0.01, 74.76547436992556, 0.84199902233461678",
    "PUT, 150, 90, 2, 0.6, -0.01, 16.583594972333583, -0.15800097766538322",
    "CALL, 100, 100, 0.0001, 0.3, 0.03, 0.11983251933192905, 0.50099735466209237",
    "PUT, 100, 100, 0.0001, 0.3, 0.03, 0.1195325197819286, -0.49900264533790763",
  })
  void matchesHighPrecisionValues(
      OptionType type,
      double price,
      double strike,
      double years,
      double volatility,
      double rate,
      double value,
      double delta) {
    assertEquals(
        value, BlackScholes.value(type, price, strike, years, volatility, rate), 1e-15 * price);
    assertEquals(delta, BlackScholes.delta(type, price, strike, years, volatility, rate), 1e-15);
  }

  /** Holding a call and selling a put is the same as holding the asset and owing the strike. */
  @Test
  void satisfiesPutCallParity() {
    for (double price = 1; price < 1000; price *= 1.3) {
      for (double years : new double[] {0, 0.01, 1, 10}) {
        double call = BlackScholes.value(OptionType.CALL, price, 100, years, 0.4, 0.03);
        double put = BlackScholes.value(OptionType.PUT, price, 100, years, 0.4, 0.03);
        assertEquals(price - 100 * Math.exp(-0.03 * years), call - put, 1e-12);
      }
    }
  }

  @ParameterizedTest
  @CsvSource({
    "CALL, 120, 0, 20, 1",
    "CALL, 80, 0, 0, 0",
    "PUT, 120, 0, 0, 0",
    "PUT, 80, 0, 20, -1",
    "CALL, 100, 0, 0, 0", // exactly at the strike, where the formula would divide zero by zero
    "PUT, 100, 0, 0, 0",
    "CALL, 0, 1, 0, 0",
    "PUT, 0, 1, 100, -1",
  })
  void handlesExpiryAndWorthlessAssets(
      OptionType type, double price, double years, double value, double delta) {
    assertEquals(value, BlackScholes.value(type, price, 100, years, 0.2, 0));
    assertEquals(delta, BlackScholes.delta(type, price, 100, years, 0.2, 0));
  }
}
