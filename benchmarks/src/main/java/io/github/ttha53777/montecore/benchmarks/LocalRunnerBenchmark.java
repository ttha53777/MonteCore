package io.github.ttha53777.montecore.benchmarks;

import io.github.ttha53777.montecore.engine.simulation.LocalRunner;
import io.github.ttha53777.montecore.engine.simulation.SimulationJob;
import io.github.ttha53777.montecore.engine.simulation.SimulationResult;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OperationsPerInvocation;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/**
 * Paths per second for a whole job of one million paths and 10 assets, including thread start-up
 * and merging.
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Fork(2)
@Warmup(iterations = 3, time = 2)
@Measurement(iterations = 5, time = 2)
@OperationsPerInvocation(LocalRunnerBenchmark.PATHS)
public class LocalRunnerBenchmark {

  static final int PATHS = 1_000_000;
  private static final int ASSETS = 10;

  /** Varies the thread count at a fixed block size. */
  @State(Scope.Benchmark)
  public static class Threads {
    @Param({"1", "2", "4", "8"})
    int threads;

    final SimulationJob job = Jobs.create(ASSETS, PATHS, 10_000);
  }

  /** Varies the block size at a fixed thread count. */
  @State(Scope.Benchmark)
  public static class Blocks {
    @Param({"100", "1000", "10000", "100000", "1000000"})
    int blockSize;
  }

  @Benchmark
  public SimulationResult byThreads(Threads state) throws InterruptedException {
    return LocalRunner.run(state.job, state.threads);
  }

  @Benchmark
  public SimulationResult byBlockSize(Blocks state) throws InterruptedException {
    return LocalRunner.run(Jobs.create(ASSETS, PATHS, state.blockSize), 4);
  }
}
