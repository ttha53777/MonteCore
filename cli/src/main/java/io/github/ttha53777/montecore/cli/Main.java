package io.github.ttha53777.montecore.cli;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemException;
import java.util.List;

/** The {@code montecore} command. */
public final class Main {

  private static final int SUCCESS = 0;
  private static final int INPUT_ERROR = 2; // Java itself exits with 1 after an unexpected failure.

  private static final String HELP =
      """
      Usage: montecore risk <portfolio.json> --prices <prices.csv> [options]

      Estimates how much a portfolio could lose, which positions cause it, and what the
      scenarios in the portfolio file would cost.

      Options:
        --prices <file>          Daily prices, oldest first. The last ones are used as today's
        --confidence <fraction>  Confidence level (0.99)
        --days <number>          Trading days to look ahead (1)
        --paths <number>         Simulated outcomes (1000000)
        --pricing-paths <number> Simulated paths for each price of a worst-of option (10000)
        --price-every-path       Do not skip worst-of options on paths that seem not to matter.
                                 Much slower, and should give the same result
        --seed <number>          Selects the random numbers (1)
        --json                   Print every figure at full precision, for other programs
        --help, --version

      Options in a portfolio are valued as European: they cannot be exercised early. Most
      listed stock options in the United States can be, and may be worth more.

      The file formats are described at https://github.com/ttha53777/MonteCore
      """;

  private Main() {}

  /** Exits with 0 if a report was printed, and 2 if the input has a mistake. */
  public static void main(String[] args) throws InterruptedException {
    // Windows consoles have their own encodings. Elsewhere Java may choose ASCII, which has no ±.
    boolean windows = System.getProperty("os.name").startsWith("Windows");
    Charset charset = windows ? System.out.charset() : StandardCharsets.UTF_8;
    PrintStream out = new PrintStream(System.out, false, charset);
    PrintStream err = new PrintStream(System.err, false, charset);
    int status = run(List.of(args), out, err);
    out.flush();
    err.flush();
    System.exit(status);
  }

  static int run(List<String> args, PrintStream out, PrintStream err) throws InterruptedException {
    if (args.contains("--help")) {
      out.print(HELP);
      return SUCCESS;
    }
    if (args.contains("--version")) {
      out.println("montecore " + version());
      return SUCCESS;
    }
    if (args.isEmpty() || !args.get(0).equals("risk")) {
      err.print(HELP);
      return INPUT_ERROR;
    }
    try {
      Arguments arguments = Arguments.parse(args.subList(1, args.size()));
      Analysis analysis = Analysis.run(arguments);
      out.print(arguments.json() ? JsonReport.of(analysis, version()) : TextReport.of(analysis));
      return SUCCESS;
    } catch (InputException | IllegalArgumentException | ArithmeticException e) {
      // The engine throws the last two for values that it cannot use.
      err.println("montecore: " + e.getMessage());
    } catch (FileSystemException e) {
      err.println("montecore: cannot read " + e.getMessage());
    } catch (CharacterCodingException e) {
      err.println("montecore: the price file is not UTF-8 text; save it as \"CSV UTF-8\"");
    } catch (IOException e) {
      err.println("montecore: " + e.getMessage());
    }
    return INPUT_ERROR;
  }

  private static String version() {
    try (InputStream stream = Main.class.getResourceAsStream("version.txt")) {
      return new String(stream.readAllBytes(), StandardCharsets.UTF_8).strip();
    } catch (IOException e) {
      throw new IllegalStateException("The version is part of the program", e);
    }
  }
}
