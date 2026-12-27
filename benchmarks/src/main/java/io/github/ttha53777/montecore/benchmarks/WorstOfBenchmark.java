package io.github.ttha53777.montecore.benchmarks;

import io.github.ttha53777.montecore.engine.simulation.LocalRunner;
import io.github.ttha53777.montecore.engine.simulation.ScreenedRunner;
import io.github.ttha53777.montecore.engine.simulation.SimulationResult;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/** Time for a whole job of 20,000 paths, with 50 options that are each priced by simulation. */
@BenchmarkMode(Mode.SingleShotTime)
@OutputTimeUnit(TimeUnit.SECONDS)
@Fork(1)
@Warmup(iterations = 1)
@Measurement(iterations = 5)
@State(Scope.Benchmark)
public class WorstOfBenchmark {

  @Param({"1", "4", "8"})
  int threads;

  @Param({"1000"})
  int pricingPaths;

  @Benchmark
  public SimulationResult run() throws InterruptedException {
    return LocalRunner.run(Jobs.worstOf(50, pricingPaths, 20_000, 100), threads);
  }

  /** The same job, pricing only the paths that could be among the worst. */
  @Benchmark
  public SimulationResult runScreened() throws InterruptedException {
    return ScreenedRunner.run(Jobs.worstOf(50, pricingPaths, 20_000, 100), threads);
  }
}
