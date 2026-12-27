# Benchmarks

Run every benchmark with one command, which takes about 20 minutes:

```sh
./gradlew :benchmarks:jmh
```

To run some of them, pass JMH options: `./gradlew :benchmarks:jmh --args="BlockBenchmark -p assets=50"`.
Results go to `benchmarks/build/results/jmh`: `results.json` holds the measurements and
`environment.txt` the CPU, JVM, and commit. Both are overwritten by the next run.

## x86-64 baseline

Measured on 25 December 2026 on an AWS `c7a.2xlarge` with nothing else running: 8 physical cores of an AMD EPYC 9R14,
Amazon Linux 2023, and Corretto 21.0.13.1+2, with the engine as of commit `bf65624`. The ranges are JMH's 99.9%
confidence intervals over 10 measurements in 2 JVMs, or 5 measurements for the worst-of options.

| Assets | Paths per second, 1 thread |
|---:|---:|
| 1 | 13,342,000 ± 85,000 |
| 10 | 2,972,000 ± 16,000 |
| 50 | 521,000 ± 4,000 |
| 100 | 213,000 ± 1,000 |
| 500 | 18,800 ± 30 |

| Threads | 1 million paths, 10 assets: paths per second | Speedup | 20,000 paths, 50 worst-of options: seconds | Speedup |
|---:|---:|---:|---:|---:|
| 1 | 2,824,000 ± 2,000 | 1 | 12.92 ± 0.06 | 1 |
| 2 | 5,508,000 ± 9,000 | 1.95 | not measured | |
| 4 | 10,485,000 ± 50,000 | 3.7 | 3.30 ± 0.15 | 3.9 |
| 8 | 19,115,000 ± 35,000 | 6.8 | 1.65 ± 0.04 | 7.8 |

| Function | `StrictMath` (ns) | `Math` (ns) |
|---|---:|---:|
| `log` | 5.46 | 5.81 |
| `exp` | 3.26 | 4.04 |
| `expm1` | 4.19 | 4.18 |

## Provisional ARM64 baseline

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

## Speedup on several machines

Five AWS `c7a.large` machines in one zone: a coordinator and up to four workers. Each has two physical cores of an AMD
EPYC 9R14, Amazon Linux 2023, and Corretto 21.0.13.1+2. The comparison is one of the same machines using both cores
and no network. Measured on 25 December 2026, with the engine as of commit `bf65624`.

Times are in seconds: the median, with the range in brackets. The long job ran 3 times on each setup and the others
15 times, over three rounds with new JVMs in each. Short jobs run first to warm up the JVMs. Times include waiting for
workers to join.

| Setup | 1 million paths, 50 worst-of options | 20,000 paths, 50 worst-of options | 1 million paths, 10 assets |
|---|---:|---:|---:|
| 1 machine | 327.6 (327.3–328.7) | 6.56 (6.53–6.60) | 0.19 (0.18–0.22) |
| 1 worker | 335.3 (333.9–336.8) | 7.20 (7.11–7.32) | 0.61 (0.53–0.78) |
| 2 workers | 168.7 (168.5–168.8) | 3.85 (3.78–3.91) | 0.50 (0.37–1.63) |
| 4 workers | 84.6 (84.5–87.2) | 2.14 (2.04–3.22) | 0.36 (0.28–0.55) |
| Speedup with 4 workers | 3.9 | 3.1 | 0.5 |

In a further run of the long job in each round, one of the four worker processes was killed about 10 seconds after it
began. It took 108.9 seconds (108.2–109.4). Every run of a job, on every setup, gave bit-identical risk and
contributions.

**Limits.** The coordinator had a machine to itself, so four workers used five machines. The largest cluster had 8
worker cores, so this does not show how far the speedup continues. The worker's process was killed, not its machine or
network.

To repeat this, sign in with the AWS CLI and run the command below. **It rents machines and costs about a dollar.** It
deletes them at the end, and they also delete themselves after two hours.

```sh
./gradlew installDist
AWS_REGION=us-east-1 TYPE=c7a.large cluster/speedup.sh build/speedup
```

### One larger machine instead

The same long job took 81.1 seconds (81.1–81.2, 3 runs) on one `c7a.2xlarge`, which has 8 cores. Four workers with 8
cores between them took 84.6, which is 4% longer. A cluster is therefore worth its extra machine and setup only when
one machine with enough cores is not available.

## Pricing only the paths that matter

`ScreenedRunner` prices worst-of options only on paths that [could be among the worst](design/tail-screening.md). Measured
on 27 December 2026 on one AWS `c7a.2xlarge` with nothing else running: 8 physical cores of an AMD EPYC 9R14, Amazon Linux
2023, and Corretto 21.0.13.1+2, with the code as of the commit that added this measurement to `cluster/speedup.sh`.

Times are in seconds: the median, with the range in brackets. The long job ran 3 times each way and the others 15 times,
over three rounds with new JVMs in each. They do not include contributions, which price the worst paths once more.

| Job | Every path | Screened | Speedup |
|---|---:|---:|---:|
| 1 million paths, 50 worst-of options | 81.36 (81.27–81.53) | 4.68 (4.67–4.69) | **17** |
| 20,000 paths, 50 worst-of options | 1.63 (1.62–1.67) | 0.40 (0.40–0.42) | **4.1** |
| 1 million paths, no options | 0.06 (0.05–0.06) | 0.06 (0.05–0.06) | none |

Every run of a job gave bit-identical risk and contributions, screened or not. So did all 500 portfolios of a
[separate study](design/tail-screening.md#result-of-the-test).

**Limits.** Both jobs with options use the same portfolio of sold puts, which is easy to estimate. Others need more paths
priced, and so gain less. Small jobs gain less because 3,000 extra paths are priced for any job.

To repeat this and the study, sign in with the AWS CLI and run the command below. **It rents a machine.** This took 12
minutes and cost about ten cents.

```sh
./gradlew installDist
AWS_REGION=us-east-1 CLUSTERS="" SCREENED=1 STUDY="5000 500" cluster/speedup.sh build/screening
```

### The same jobs on a laptop

Measured on 27 December 2026 on an Apple M1 with 8 GB of memory, macOS, and Temurin 21.0.13.1+2, at commit `4805191`, using
8 threads. **Other applications were running**, so the times are rough. Every path was measured in one JVM and screening in two,
one before and one after it. Times are in seconds: the median, with the range in brackets.

| Job | Every path | Screened | Speedup |
|---|---:|---:|---:|
| 1 million paths, 50 worst-of options | 222.2 (1 run) | 12.7 and 15.4 (2 runs) | 14 to 17 |
| 20,000 paths, 50 worst-of options | 4.32 (4.28–4.64, 5 runs) | 1.00 (0.98–1.12, 10 runs) | 4.3 |

**The results had the same SHA-256 digest as on the x86-64 machine above**, for all three jobs. A further study of random
portfolios 6000 to 6099 found no differences between the two methods in 100. A median of 5.2% of paths were priced, 9.8% at
the 90th percentile, and at most 20.1%.

To repeat this, run `SpeedupMain` with and without the argument `screened`, and
`./gradlew :benchmarks:screeningStudy --args="6000 100"`.

## Findings

- **Pricing fewer paths helped far more than adding machines.** It made the long job 17 times faster on one machine with 8
  cores. Four workers with 8 cores between them were no faster than that machine was before.
- **Four workers ran the long job 3.9 times faster than one machine.** One worker was 2% slower than no cluster, which
  is what distribution costs on a job of this length.
- **A cluster made the simple job about twice as slow**, even with four workers.

- **Distribution added about 0.4 seconds to a short job**, which made it about 4 times slower. This includes the
  time until workers join: they look for the next job every 200 ms.
- **On the expensive job the cost was too small to measure here.** The averages were 2% and 12% higher, which is
  within the noise.
- **`StrictMath` costs nothing on x86-64.** It was as fast as `Math` or faster for every function measured. It also
  showed no measurable penalty on ARM64.
- **Threads scale well on x86-64.** With 8 threads on 8 cores, the simple job was 6.8 times faster and the expensive one
  7.8 times.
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
