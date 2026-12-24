package io.github.ttha53777.montecore.engine.random;

/** The standard normal distribution. */
// Coefficients keep every published digit so they can be compared with the paper.
@SuppressWarnings("FloatingPointLiteralPrecision")
public final class NormalDistribution {

  // Polynomial coefficients from the paper, highest degree first.
  private static final double[] CENTRAL_NUMERATOR = {
    2.50908_09287_30122_6727e3,
    3.34305_75583_58812_8105e4,
    6.72657_70927_00870_0853e4,
    4.59219_53931_54987_1457e4,
    1.37316_93765_50946_1125e4,
    1.97159_09503_06551_4427e3,
    1.33141_66789_17843_7745e2,
    3.38713_28727_96366_6080e0
  };
  private static final double[] CENTRAL_DENOMINATOR = {
    5.22649_52788_52854_5610e3,
    2.87290_85735_72194_2674e4,
    3.93078_95800_09271_0610e4,
    2.12137_94301_58659_5867e4,
    5.39419_60214_24751_1077e3,
    6.87187_00749_20579_0830e2,
    4.23133_30701_60091_1252e1,
    1.0
  };
  private static final double[] TAIL_NUMERATOR = {
    7.74545_01427_83414_07640e-4,
    2.27238_44989_26918_45833e-2,
    2.41780_72517_74506_11770e-1,
    1.27045_82524_52368_38258e0,
    3.64784_83247_63204_60504e0,
    5.76949_72214_60691_40550e0,
    4.63033_78461_56545_29590e0,
    1.42343_71107_49683_57734e0
  };
  private static final double[] TAIL_DENOMINATOR = {
    1.05075_00716_44416_84324e-9,
    5.47593_80849_95344_94600e-4,
    1.51986_66563_61645_71966e-2,
    1.48103_97642_74800_74590e-1,
    6.89767_33498_51000_04550e-1,
    1.67638_48301_83803_84940e0,
    2.05319_16266_37758_82187e0,
    1.0
  };
  private static final double[] FAR_TAIL_NUMERATOR = {
    2.01033_43992_92288_13265e-7,
    2.71155_55687_43487_57815e-5,
    1.24266_09473_88078_43860e-3,
    2.65321_89526_57612_30930e-2,
    2.96560_57182_85048_91230e-1,
    1.78482_65399_17291_33580e0,
    5.46378_49111_64114_36990e0,
    6.65790_46435_01103_77720e0
  };
  private static final double[] FAR_TAIL_DENOMINATOR = {
    2.04426_31033_89939_78564e-15,
    1.42151_17583_16445_88870e-7,
    1.84631_83175_10054_68180e-5,
    7.86869_13114_56132_59100e-4,
    1.48753_61290_85061_48525e-2,
    1.36929_88092_27358_05310e-1,
    5.99832_20655_58879_37690e-1,
    1.0
  };

  private static final double[] CDF_NUMERATOR = {
    3.52624965998911e-2,
    0.700383064443688,
    6.37396220353165,
    33.912866078383,
    112.079291497871,
    221.213596169931,
    220.206867912376
  };
  private static final double[] CDF_DENOMINATOR = {
    8.83883476483184e-2,
    1.75566716318264,
    16.064177579207,
    86.7807322029461,
    296.564248779674,
    637.333633378831,
    793.826512519948,
    440.413735824752
  };

  private NormalDistribution() {}

  /**
   * Returns the probability that a standard normal variable is at most {@code x}.
   *
   * <p>Uses Hart's rational approximation, as given by West. The absolute error is below 1e-15. The
   * relative error grows in the far lower tail, to about 1e-8 beyond -5.
   *
   * @see <a href="https://doi.org/10.1002/wilm.42820050114">West, "Better approximations to
   *     cumulative normal functions" (2005)</a>
   */
  public static double cdf(double x) {
    double magnitude = Math.abs(x);
    double density = StrictMath.exp(-0.5 * magnitude * magnitude);
    double tail;
    if (magnitude < 7.07106781186547) {
      tail = density * ratio(CDF_NUMERATOR, CDF_DENOMINATOR, magnitude);
    } else {
      double fraction = magnitude + 0.65;
      for (int i = 4; i >= 1; i--) {
        fraction = magnitude + i / fraction;
      }
      tail = density / fraction / 2.506628274631;
    }
    return x > 0 ? 1 - tail : tail;
  }

  /**
   * Returns the value below which a standard normal variable falls with probability {@code p}.
   *
   * <p>Uses algorithm AS241 (PPND16), which has a relative accuracy of about 1e-16.
   *
   * @throws IllegalArgumentException if {@code p} is not strictly between 0 and 1
   * @see <a href="https://doi.org/10.2307/2347330">Wichura, "Algorithm AS241: The Percentage Points
   *     of the Normal Distribution" (1988)</a>
   */
  public static double inverseCdf(double p) {
    if (!(p > 0 && p < 1)) {
      throw new IllegalArgumentException("Probability must be strictly between 0 and 1: " + p);
    }
    double q = p - 0.5;
    if (Math.abs(q) <= 0.425) {
      return q * ratio(CENTRAL_NUMERATOR, CENTRAL_DENOMINATOR, 0.180625 - q * q);
    }
    double r = Math.sqrt(-StrictMath.log(q < 0 ? p : 1 - p));
    double magnitude =
        r <= 5
            ? ratio(TAIL_NUMERATOR, TAIL_DENOMINATOR, r - 1.6)
            : ratio(FAR_TAIL_NUMERATOR, FAR_TAIL_DENOMINATOR, r - 5);
    return q < 0 ? -magnitude : magnitude;
  }

  private static double ratio(double[] numerator, double[] denominator, double x) {
    return polynomial(numerator, x) / polynomial(denominator, x);
  }

  private static double polynomial(double[] coefficients, double x) {
    double result = coefficients[0];
    for (int i = 1; i < coefficients.length; i++) {
      result = result * x + coefficients[i];
    }
    return result;
  }
}
