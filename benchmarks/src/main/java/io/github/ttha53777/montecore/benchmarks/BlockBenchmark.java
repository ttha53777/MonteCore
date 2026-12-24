package io.github.ttha53777.montecore.benchmarks;

import io.github.ttha53777.montecore.engine.simulation.BlockResult;
import io.github.ttha53777.montecore.engine.simulation.BlockSimulator;
import io.github.ttha53777.montecore.engine.simulation.SimulationJob;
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
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/** Paths per second on one thread, by portfolio size. */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Fork(2)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@OperationsPerInvocation(BlockBenchmark.PATHS)
public class BlockBenchmark {

  static final int PATHS = 1_000;

  @Param({"1", "10", "50", "100", "500"})
  int assets;

  private SimulationJob job;

  @Setup
  public void createJob() {
    job = Jobs.create(assets, PATHS, PATHS);
  }

  @Benchmark
  public BlockResult simulate() {
    return BlockSimulator.simulate(job, 0);
  }
}
