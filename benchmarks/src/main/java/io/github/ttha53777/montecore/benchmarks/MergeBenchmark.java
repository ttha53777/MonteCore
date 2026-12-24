package io.github.ttha53777.montecore.benchmarks;

import io.github.ttha53777.montecore.engine.simulation.BlockResult;
import io.github.ttha53777.montecore.engine.simulation.BlockSimulator;
import io.github.ttha53777.montecore.engine.simulation.RiskAggregator;
import io.github.ttha53777.montecore.engine.simulation.SimulationJob;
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
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/** Time to merge every block of a one-million-path job, without simulating them. */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Fork(2)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
public class MergeBenchmark {

  @Param({"100", "1000", "10000", "100000"})
  int blockSize;

  private SimulationJob job;
  private BlockResult[] results;

  @Setup
  public void simulateBlocks() {
    job = Jobs.create(1, 1_000_000, blockSize);
    results = new BlockResult[job.blockCount()];
    for (int block = 0; block < results.length; block++) {
      results[block] = BlockSimulator.simulate(job, block);
    }
  }

  @Benchmark
  public SimulationResult merge() {
    RiskAggregator aggregator = new RiskAggregator(job);
    for (BlockResult result : results) {
      aggregator.add(result);
    }
    return aggregator.result();
  }
}
