package io.github.ttha53777.montecore.cli;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the {@code risk} command was asked to do.
 *
 * @param days trading days to look ahead
 * @param paths simulated outcomes
 * @param pricingPaths simulated paths for each price of an option that has no formula
 * @param priceEveryPath whether to price such options even on paths that seem not to matter
 */
record Arguments(
    Path portfolio,
    Path prices,
    double confidence,
    int days,
    long paths,
    int pricingPaths,
    long seed,
    boolean priceEveryPath,
    boolean json) {

  private static final Set<String> OPTIONS =
      Set.of("--prices", "--confidence", "--days", "--paths", "--pricing-paths", "--seed");

  /** Reads what follows the name of the command. */
  static Arguments parse(List<String> arguments) throws InputException {
    Map<String, String> options = new HashMap<>();
    String portfolio = null;
    boolean priceEveryPath = false;
    boolean json = false;
    for (int i = 0; i < arguments.size(); i++) {
      String argument = arguments.get(i);
      if (argument.equals("--json")) {
        json = true;
      } else if (argument.equals("--price-every-path")) {
        priceEveryPath = true;
      } else if (OPTIONS.contains(argument)) {
        if (i + 1 == arguments.size()) {
          throw new InputException(argument + " needs a value");
        }
        i++;
        if (options.put(argument, arguments.get(i)) != null) {
          throw new InputException(argument + " was given twice");
        }
      } else if (argument.startsWith("-")) {
        throw new InputException("unknown option " + argument);
      } else if (portfolio != null) {
        throw new InputException(
            "expected one portfolio file, not " + portfolio + " and " + argument);
      } else {
        portfolio = argument;
      }
    }
    if (portfolio == null) {
      throw new InputException("no portfolio file was given");
    }
    if (!options.containsKey("--prices")) {
      throw new InputException("no price file was given; use --prices <file>");
    }
    return new Arguments(
        Path.of(portfolio),
        Path.of(options.get("--prices")),
        confidence(options.getOrDefault("--confidence", "0.99")),
        (int) wholeNumber(options, "--days", 1, 1, Integer.MAX_VALUE),
        wholeNumber(options, "--paths", 1_000_000, 1, Long.MAX_VALUE),
        (int) wholeNumber(options, "--pricing-paths", 10_000, 1, Integer.MAX_VALUE),
        wholeNumber(options, "--seed", 1, Long.MIN_VALUE, Long.MAX_VALUE),
        priceEveryPath,
        json);
  }

  private static double confidence(String text) throws InputException {
    try {
      double confidence = Double.parseDouble(text);
      if (confidence > 0 && confidence < 1) {
        return confidence;
      }
    } catch (NumberFormatException e) {
      // Reported below, together with numbers that are out of range.
    }
    throw new InputException(
        "--confidence must be between 0 and 1, such as 0.99, not \"" + text + "\"");
  }

  private static long wholeNumber(
      Map<String, String> options, String name, long defaultValue, long lowest, long highest)
      throws InputException {
    String text = options.get(name);
    if (text == null) {
      return defaultValue;
    }
    try {
      long value = Long.parseLong(text);
      if (value >= lowest && value <= highest) {
        return value;
      }
    } catch (NumberFormatException e) {
      // Reported below, together with numbers that are out of range.
    }
    throw new InputException(
        name
            + " must be a whole number from "
            + lowest
            + " to "
            + highest
            + ", not \""
            + text
            + "\"");
  }
}
