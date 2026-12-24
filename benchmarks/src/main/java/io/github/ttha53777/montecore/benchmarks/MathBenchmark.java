package io.github.ttha53777.montecore.benchmarks;

import io.github.ttha53777.montecore.engine.random.NormalDistribution;
import io.github.ttha53777.montecore.engine.random.Philox4x64;
import io.github.ttha53777.montecore.engine.random.RandomStream;
import java.util.SplittableRandom;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OperationsPerInvocation;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/** Cost per value of the functions that dominate a simulation, over varied inputs. */
@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Fork(2)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@OperationsPerInvocation(MathBenchmark.VALUES)
public class MathBenchmark {

  static final int VALUES = 4096;

  private final double[] probabilities =
      new SplittableRandom(1).doubles(VALUES, Double.MIN_NORMAL, 1).toArray();
  private final double[] logReturns = new SplittableRandom(2).doubles(VALUES, -0.2, 0.2).toArray();
  private final long[] words = new long[VALUES];
  private final double[] normals = new double[VALUES];
  private final RandomStream stream = new RandomStream(1, 0);

  /** Random words only: four are produced per call to the generator. */
  @Benchmark
  public long[] philox() {
    for (int i = 0; i < VALUES; i += Philox4x64.BLOCK_WORDS) {
      Philox4x64.generate(1, 0, i, 0, 0, 0, words, i);
    }
    return words;
  }

  @Benchmark
  public double inverseCdf() {
    double sum = 0;
    for (double p : probabilities) {
      sum += NormalDistribution.inverseCdf(p);
    }
    return sum;
  }

  /** Random words and the conversion to normals, as the engine uses them. */
  @Benchmark
  public double[] fillNormals() {
    stream.fillNormals(1, normals);
    return normals;
  }

  @Benchmark
  public double strictLog() {
    double sum = 0;
    for (double p : probabilities) {
      sum += StrictMath.log(p);
    }
    return sum;
  }

  @Benchmark
  public double platformLog() {
    double sum = 0;
    for (double p : probabilities) {
      sum += Math.log(p);
    }
    return sum;
  }

  @Benchmark
  public double strictExpm1() {
    double sum = 0;
    for (double x : logReturns) {
      sum += StrictMath.expm1(x);
    }
    return sum;
  }

  @Benchmark
  public double platformExpm1() {
    double sum = 0;
    for (double x : logReturns) {
      sum += Math.expm1(x);
    }
    return sum;
  }

  /** A candidate replacement for expm1. */
  @Benchmark
  public double strictExp() {
    double sum = 0;
    for (double x : logReturns) {
      sum += StrictMath.exp(x);
    }
    return sum;
  }

  @Benchmark
  public double platformExp() {
    double sum = 0;
    for (double x : logReturns) {
      sum += Math.exp(x);
    }
    return sum;
  }
}
