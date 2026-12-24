package io.github.ttha53777.montecore.benchmarks;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.openjdk.jmh.results.format.ResultFormatType;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.RunnerException;
import org.openjdk.jmh.runner.options.CommandLineOptionException;
import org.openjdk.jmh.runner.options.CommandLineOptions;
import org.openjdk.jmh.runner.options.OptionsBuilder;

/**
 * Runs JMH with its usual command-line options, and records the hardware and JVM beside the
 * results.
 */
public final class BenchmarkMain {

  private BenchmarkMain() {}

  public static void main(String[] args)
      throws IOException, InterruptedException, CommandLineOptionException, RunnerException {
    Path directory = Files.createDirectories(Path.of(System.getProperty("montecore.results")));
    String environment = describeEnvironment();
    System.out.println(environment);
    Files.writeString(directory.resolve("environment.txt"), environment);

    new Runner(
            new OptionsBuilder()
                .parent(new CommandLineOptions(args))
                .resultFormat(ResultFormatType.JSON)
                .result(directory.resolve("results.json").toString())
                .build())
        .run();
  }

  private static String describeEnvironment() throws IOException, InterruptedException {
    return """
    CPU: %s
    Logical processors: %d
    OS: %s %s (%s)
    JVM: %s %s
    Commit: %s
    """
        .formatted(
            cpuModel(),
            Runtime.getRuntime().availableProcessors(),
            System.getProperty("os.name"),
            System.getProperty("os.version"),
            System.getProperty("os.arch"),
            System.getProperty("java.vm.name"),
            System.getProperty("java.runtime.version"),
            output("git", "describe", "--always", "--dirty"));
  }

  private static String cpuModel() throws IOException, InterruptedException {
    Path cpuInfo = Path.of("/proc/cpuinfo");
    if (!Files.exists(cpuInfo)) {
      return output("sysctl", "-n", "machdep.cpu.brand_string");
    }
    return Files.readAllLines(cpuInfo).stream()
        .filter(line -> line.startsWith("model name"))
        .map(line -> line.substring(line.indexOf(':') + 1).strip())
        .findFirst()
        .orElse("unknown");
  }

  /** Returns a command's output, or "unknown" if it is not available on this system. */
  private static String output(String... command) throws InterruptedException {
    try {
      Process process =
          new ProcessBuilder(List.of(command))
              .redirectError(ProcessBuilder.Redirect.DISCARD)
              .start();
      String text = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
      return process.waitFor() == 0 ? text.strip() : "unknown";
    } catch (IOException e) {
      return "unknown";
    }
  }
}
