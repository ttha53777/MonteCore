# Benchmarks

Run every benchmark with one command, which takes about 10 minutes:

```sh
./gradlew :benchmarks:jmh
```

To run some of them, pass JMH options: `./gradlew :benchmarks:jmh --args="BlockBenchmark -p assets=50"`.
Results go to `benchmarks/build/results/jmh`: `results.json` holds the measurements and
`environment.txt` the CPU, JVM, and commit. Both are overwritten by the next run.

## Provisional baseline

These numbers are **provisional**. They come from a fanless laptop running on battery with other
applications open. Use them to see what dominates the cost, not as a reference to compare against. The
4- and 8-thread results in particular are too noisy to describe scaling.

Apple M1 (4 performance and 4 efficiency cores), macOS 26.5, Temurin 21.0.13.1+2, commit `48947ad`. The
ranges are JMH's 99.9% confidence intervals over 10 measurements in 2 JVMs. All jobs use synthetic data,
a 10-day horizon, and 99% confidence.

### One thread, by portfolio size

| Assets | Paths per second |
|---:|---:|
| 1 | 14,540,000 ± 600,000 |
| 10 | 3,500,000 ± 410,000 |
| 50 | 560,000 ± 140,000 |
| 100 | 225,000 ± 8,000 |
| 500 | 9,700 ± 300 |

### Whole job: 1 million paths, 10 assets

| Threads (blocks of 10,000 paths) | Paths per second |
|---:|---:|
| 1 | 3,100,000 ± 200,000 |
| 2 | 5,970,000 ± 100,000 |
| 4 | 8,000,000 ± 2,780,000 |
| 8 | 7,220,000 ± 2,850,000 |

| Block size (4 threads) | Paths per second |
|---:|---:|
| 100 | 4,410,000 ± 740,000 |
| 1,000 | 8,570,000 ± 1,060,000 |
| 10,000 | 8,890,000 ± 1,470,000 |
| 100,000 | 7,690,000 ± 1,260,000 |
| 1,000,000 | 2,920,000 ± 280,000 |

A block of 1,000,000 is the whole job, so it runs on one thread.

### Cost per value

| Operation | Nanoseconds |
|---|---:|
| Random word (Philox) | 2.27 ± 0.03 |
| Normal value, including its random word | 18.0 ± 3.1 |
| `StrictMath.log` | 6.2 ± 3.8 |
| `Math.log` | 9.7 ± 1.9 |
| `StrictMath.expm1` | 3.8 ± 0.6 |
| `Math.expm1` | 3.7 ± 0.1 |

## Findings

- **`StrictMath` showed no measurable penalty on this ARM64 machine.** x86-64 has different `Math`
  implementations, so the question is still open there.
- **Large portfolios are dominated by correlating the shocks**, whose cost grows with the square of the
  number of assets. In a separate rough test at 500 assets, it took about 90% of the time. Visiting the
  matrix by column gave identical bits in about half the time, so it is the first optimization to try.
- **Very small blocks are slow because of merging.** The aggregator copies its whole list of worst losses
  for every block. In a separate test, merging 10,000 blocks took about 150 ms, against 2 ms for 100
  blocks. This will matter more to a coordinator, which merges for every worker.
- **Simple portfolios do not need a cluster.** One million paths over 10 assets took about 0.3 seconds on
  one thread. Distribution needs a more expensive workload to be worthwhile.
