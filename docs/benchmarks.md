# Benchmarks

Run every benchmark with one command, which takes about 20 minutes:

```sh
./gradlew :benchmarks:jmh
```

To run some of them, pass JMH options: `./gradlew :benchmarks:jmh --args="BlockBenchmark -p assets=50"`.
Results go to `benchmarks/build/results/jmh`: `results.json` holds the measurements and
`environment.txt` the CPU, JVM, and commit. Both are overwritten by the next run.

## Provisional baseline

This baseline predates the [optimizations](#optimizations-since-the-baseline) below. These numbers are **provisional**. They come from a fanless laptop running on battery with other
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

### Options priced by simulation

`WorstOfBenchmark` runs a whole job of 20,000 paths with 50 worst-of options, at 1,000 pricing paths each. It
was measured after the changes below, on the same laptop under heavy load from other applications, so only
the order of magnitude is meaningful.

| Threads | Seconds |
|---:|---:|
| 1 | 14.2 ± 2.7 |
| 4 | 6.2 ± 9.2 |
| 8 | 3.6 ± 4.5 |

### Cost of distribution

`ClusterBenchmark` runs the same jobs on threads and on worker processes that connect over gRPC. Everything runs
on one machine with 4 simulation threads in total, so this shows only what distribution costs. **It says nothing
about speedup.** It was measured after the changes below, with a browser running and the laptop on battery. The
ranges are over 20 measurements in 2 JVMs. Times are in milliseconds.

| Job | Threads | 1 worker with 4 threads | 4 workers with 1 thread |
|---|---:|---:|---:|
| 1 million paths, 10 assets, 100 blocks | 119 ± 1 | 529 ± 89 | 502 ± 50 |
| The same in 1,000 blocks | 122 ± 3 | 468 ± 34 | 751 ± 174 |
| 20,000 paths, 50 worst-of options, 200 blocks | 4,715 ± 630 | 4,826 ± 313 | 5,293 ± 455 |

Messages cross the loopback interface, which is faster than a real network.

## Findings

- **Distribution added about 0.4 seconds to a short job**, which made it about 4 times slower. This includes the
  time until workers join: they look for the next job every 200 ms.
- **On the expensive job the cost was too small to measure here.** The averages were 2% and 12% higher, which is
  within the noise.
- **`StrictMath` showed no measurable penalty on this ARM64 machine.** x86-64 has different `Math`
  implementations, so the question is still open there.
- **Large portfolios are dominated by correlating the shocks**, whose cost grows with the square of the
  number of assets. In a rough test at 500 assets, it took about 90% of the time.
- **Very small blocks were slow because of merging.** The aggregator copied its whole list of worst losses
  for every block.
- **Simple portfolios do not need a cluster.** One million paths over 10 assets took about 0.3 seconds on
  one thread. Distribution needs a more expensive workload to be worthwhile.

## Optimizations since the baseline

These changes leave every portfolio result bit-identical. They were measured on the same laptop.

### Correlating shocks by column

The factor matrix is now visited by column, which the JVM can vectorize. To limit the effect of other
applications, these are the fastest of many short samples over 5 seconds, not averages.

| Assets | Before (ns per path) | After (ns per path) | Change in time |
|---:|---:|---:|---:|
| 1 | 65.5 | 66.2 | +1% |
| 10 | 271.9 | 277.7 | +2% |
| 50 | 1,535 | 1,597 | +4% |
| 100 | 4,327 | 3,936 | -9% |
| 250 | 23,347 | 16,863 | -28% |
| 500 | 100,685 | 56,224 | -44% |

Portfolios of up to 50 assets are slightly slower. Keeping both loops would avoid that, but was judged
not worth the extra code.

### Buffered merging

The aggregator now collects losses in a buffer and sorts it only when it fills. It skips losses that are
already too small to matter. `MergeBenchmark` measures merging one million paths:

| Block size | Before (ms) | Buffered (ms) | Also tracking paths (ms) |
|---:|---:|---:|---:|
| 100 | 154 ± 39 | 6.4 ± 0.3 | 12.0 ± 4.4 |
| 1,000 | 15.5 ± 1.0 | 3.8 ± 0.2 | 13.4 ± 4.2 |
| 10,000 | 1.8 ± 0.7 | 1.9 ± 0.02 | 10.9 ± 0.6 |
| 100,000 | 0.29 ± 0.06 | 0.68 ± 0.02 | 5.1 ± 0.1 |

The last column is the current engine. To support risk contributions, blocks now return the indexes of
their worst paths and no longer sort their losses, so the aggregator does more of the work. Blocks became
faster in return: with 10,000 paths per block, simulation takes 85 ns per path instead of 97 for 1 asset,
and 306 instead of 311 for 10. With 1,000 paths per block it is slower: 84 instead of 66, and 303 instead
of 280.

Merging runs on one thread at a time, so it is the first place to look if thread scaling proves poor.
