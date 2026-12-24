package io.github.ttha53777.montecore.engine.random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class NormalDistributionTest {

  /** Expected values were computed with mpmath at 50 digits by inverting its normal CDF. */
  @ParameterizedTest
  @CsvSource({
    "0x1.0p-53, -8.2095361516013868556", // the smallest input RandomStream can produce
    "0x1.0p-30, -6.0093535655307438932",
    "0x1.0p-10, -3.0972690781987844624",
    "0x1.0p-4, -1.5341205443525463117",
    "0x1.4p-4, -1.4177971379962673391",
    "0x1.0p-2, -0.6744897501960817432",
    "0.5, 0",
    "0x1.8p-1, 0.6744897501960817432",
    "0x1.d8p-1, 1.4177971379962673391",
    "0x1.ff8p-1, 3.0972690781987844624",
    "0x1.fffffffffffffp-1, 8.2095361516013868556",
  })
  void inverseCdfMatchesHighPrecisionValues(double p, double expected) {
    assertEquals(expected, NormalDistribution.inverseCdf(p), 1e-15 * Math.abs(expected));
  }

  @ParameterizedTest
  @ValueSource(doubles = {0, 1, -0.1, 1.1, Double.NaN})
  void inverseCdfRejectsValuesOutsideTheOpenUnitInterval(double p) {
    assertThrows(IllegalArgumentException.class, () -> NormalDistribution.inverseCdf(p));
  }

  @Test
  void inverseCdfIncreasesAcrossTheBoundariesBetweenApproximations() {
    for (double boundary : new double[] {0.075, 0.925, Math.exp(-25)}) {
      double below = NormalDistribution.inverseCdf(boundary * (1 - 1e-12));
      double above = NormalDistribution.inverseCdf(boundary * (1 + 1e-12));
      assertEquals(-1, Double.compare(below, above), "at " + boundary);
    }
  }
}
