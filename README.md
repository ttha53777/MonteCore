# MonteCore

[![CI](https://github.com/ttha53777/MonteCore/actions/workflows/ci.yml/badge.svg)](https://github.com/ttha53777/MonteCore/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/ttha53777/MonteCore)](https://github.com/ttha53777/MonteCore/releases/latest)
[![License](https://img.shields.io/badge/license-Apache%202.0-blue.svg)](LICENSE)

**How much could my investments lose on a bad day, and which one would be to blame?**

MonteCore answers that by simulating a million possible tomorrows. It is a command-line tool, a Java library, and a
distributed engine that gives the same answer, down to the last bit, on a laptop or a cluster.

| | |
|---|---|
| **17× faster** | by finding the 1% of outcomes that matter and pricing only those that could be among them |
| **Bit-identical** | on an Apple M1 laptop and an AMD EPYC server, with any number of threads, even when a worker is killed mid-job |
| **93 years** | of US market data used to test its estimates, 2008 included |
| **3.9× on 4 machines** | for a long job, compared with one of the same machines using all its cores |

These are measurements, not targets. See [benchmarks](#benchmarks) and [accuracy](#does-it-get-the-risk-right).

## Why it is useful

Spreading money evenly does not spread risk evenly. Suppose you hold three technology stocks and a bond fund, with the same
amount in each. It looks like four separate investments, but the three stocks tend to fall together. In the example below,
the bond is a quarter of the money and almost none of the risk.

MonteCore shows:

- **How bad a bad day could be:** the loss to expect on the worst 1 day in 100.
- **Where the risk comes from:** each investment's share of those losses, not just its share of the money.
- **What a crash would do:** the loss if, say, technology fell 30% tomorrow.
- **How sure it is:** the sampling error (±) of its average-loss estimates.

It runs on your own computer and the command never connects to the internet, so your portfolio stays private.

## Measure a portfolio

You need [Java 21](https://adoptium.net/) or later, on Linux, macOS, or Windows. Download the zip file from the
[latest release](https://github.com/ttha53777/MonteCore/releases/latest), unzip it, and run this from its folder. The
examples are included and contain no real market data.

```sh
bin/montecore risk examples/portfolio.json --prices examples/prices.csv
```

On Windows, use `bin\montecore.bat` instead. It takes about a second and prints:

```text
Portfolio on 2025-10-01, from 1,500 daily price changes since 2020-01-01

Loss over 1 day, at 99% confidence        Value at risk    Expected shortfall
  Past price changes                              6,104         9,448 ± 1,594
  Past price changes at current volatility        5,798           7,467 ± 830
  Normal model fitted to the same prices          6,007            6,873 ± 12
  All assume that the future is like these prices. The model also understates extreme losses.
  Implied volatility is held constant, which understates the risk of sold options.

Position               Value   Share of expected shortfall (model)
  TECH_A              30,597                                   26%
  TECH_B              30,251                                   30%
  TECH_C              30,979                                   28%
  BOND                30,832                                    0%
  TECH_A_PUT          -1,979                                   15%
  Total              120,680                                  100%

Scenario                                          Loss
  Tech -30%, volatility up 20 points            37,348
```

**In plain English:** this portfolio is worth about 120,700. On 1 day in 100 it should lose more than about 6,000, and on
those days the loss averages 6,900 to 9,400. The last position, a sold option, has a small value but carries 15% of the risk.

*Value at risk* is the loss that a bad day should exceed only 1% of the time. *Expected shortfall* is the average loss on
the days that do. The three rows are three methods, and
[the second was the most reliable for the next day](#does-it-get-the-risk-right).

<details>
<summary><b>Use your own portfolio: file formats and settings</b></summary>

**Prices** are a CSV file with one row per trading day, oldest first. Adjust them for splits and dividends, because an
unadjusted split looks like a crash. The last row is used as the current prices.

```text
date,TECH_A,BOND
2025-09-30,154.10,77.05
2025-10-01,152.98,77.08
```

**The portfolio** is a JSON file like [`examples/portfolio.json`](examples/portfolio.json). Everything must be in one
currency.

| Position `type` | Fields |
|---|---|
| `holding` | `asset`, `quantity` |
| `european-option` | `asset`, `option` (`call` or `put`), `quantity`, `strike`, `expiry`, `impliedVolatility` |
| `worst-of-option` | `name`, `option`, `notional`, `strike`, `expiry`, `underlyings` (each with `asset`, `referencePrice`, `impliedVolatility`), `correlation` |

- A negative `quantity` or `notional` means the position was sold.
- An option's `quantity` is in units of its asset, so 3 contracts of 100 shares are 300.
- Rates, volatilities, and changes are fractions: 0.38 is 38%.
- `riskFreeRate` is needed if there are options. `name` is optional for the first two types, and defaults to the asset.
- `scenarios` are optional. Assets that a scenario does not mention stay unchanged.

**Options are valued as European,** which cannot be exercised early. Most listed stock options in the United States can
be, and may be worth more.

Worst-of options are the slowest to measure. To save time, they are priced only on simulated outcomes that could be among
the worst, and the report says how many. This gave the same result as pricing every outcome in a
[test on 500 portfolios](docs/design/tail-screening.md#result-of-the-test), but that is not a proof. To check a result, add
`--price-every-path`, which can take 20 times as long. Fewer `--paths` or `--pricing-paths` are faster and less precise.

Run `montecore --help` for the settings. At 99% confidence, past price changes are measured only if there are at
least 563, which is over two years, and at current volatility if there are 613. With `--json`, every figure is
printed at full precision for other programs to use.

</details>

## How it works

```mermaid
flowchart LR
    A[Portfolio<br>and prices] --> B[Fit volatility<br>and correlation]
    B --> C[Split 1 million paths<br>into fixed blocks]
    C --> D[Threads on<br>one machine]
    C --> E[Workers<br>over gRPC]
    D --> F[Merge the<br>worst losses]
    E --> F
    F --> G[Risk, and each<br>position's share]
```

The hard part is keeping results **bit-identical** while the work is split up, reordered, and repeated. That makes a risk
figure auditable, and makes recovery simple: any lost work can be redone anywhere.

| Problem | Solution |
|---|---|
| Random numbers usually depend on what was generated before, so splitting the work changes them | **Philox4x64-10**, a counter-based generator. Any machine can compute path 7,000,000 without computing the others |
| `Math.log` gave different bits on x86-64 and ARM64 for some inputs | `StrictMath` throughout, with no measurable penalty, and CI on both architectures |
| Averaging each worker's value at risk gives the wrong answer | Each block returns its worst losses, and an **exact global tail** is merged from them in any order |
| Storing every position's loss on every path takes too much memory | Keep only the worst paths' numbers, then **replay** those paths to attribute the risk |
| Some options need a simulation for every price, so a job means simulations inside simulations | A fast estimate picks out the paths that could matter, and [**only those are priced exactly**](docs/design/tail-screening.md) |
| Timeouts for failed workers are hard to tune | There are none. Idle workers repeat unfinished blocks, and the first result counts |

The `engine` module does no I/O and has **no runtime dependencies**. [Architecture](docs/architecture.md) explains each
decision, its alternatives, and its cost.

**Built with** Java 21, gRPC, Protocol Buffers, Gradle, JMH, JUnit, Error Prone, Docker, and GitHub Actions.

## Benchmarks

Measured on AWS machines with AMD EPYC 9R14 processors and nothing else running, unless stated otherwise.
[Full results, ranges, and method](docs/benchmarks.md).

### Doing less work: 17× faster

The large job has 1 million paths and 50 options on the worst performer of several assets. Pricing each option takes 1,000
more simulations, so the direct approach needs **50 billion** of them. MonteCore skips most of that.

| Job | Machine | Every path | Only paths that matter | Speedup |
|---|---|---:|---:|---:|
| 1 million paths, 50 options | EPYC, 8 cores | 81.4 s | **4.7 s** | **17×** |
| | Apple M1 laptop | 222.2 s | **12.7 to 15.4 s** | **14 to 17×** |
| 20,000 paths, 50 options | EPYC, 8 cores | 1.63 s | **0.40 s** | **4.1×** |
| | Apple M1 laptop | 4.32 s | **1.00 s** | **4.3×** |

**Every run of a job gave the same SHA-256 hash**, on both processors and with both methods. The hash covers the risk
figures and every position's contribution.

Could a shortcut miss something? In tests on 600 random portfolios, it gave exactly the same result as pricing every path
**600 times out of 600**. That is strong evidence but [not a proof](docs/design/tail-screening.md#what-is-guaranteed), so
`--price-every-path` is there to check.

### Using more cores

| Threads | 1 million paths, 10 assets | Speedup | 20,000 paths, 50 options | Speedup |
|---:|---:|---:|---:|---:|
| 1 | 2.8 million paths/s | 1× | 12.92 s | 1× |
| 4 | 10.5 million paths/s | 3.7× | 3.30 s | 3.9× |
| 8 | **19.1 million paths/s** | **6.8×** | **1.65 s** | **7.8×** |

### Using more machines

Each worker has two cores. The baseline is one of the same machines using both cores with no network, not a
one-worker cluster, which would hide the cost of distribution. These jobs price every path.

| Job | 1 machine | 1 worker | 2 workers | 4 workers | Speedup with 4 |
|---|---:|---:|---:|---:|---:|
| 1 million paths, 50 options | 327.6 s | 335.3 s | 168.7 s | 84.6 s | **3.9×** |
| 20,000 paths, 50 options | 6.56 s | 7.20 s | 3.85 s | 2.14 s | **3.1×** |
| 1 million paths, no options | 0.19 s | 0.61 s | 0.50 s | 0.36 s | **0.5×** (slower) |

- **Killing a worker** early in the long job raised its time to 108.9 seconds and did not change a bit of the result.
- **Clusters are not always the answer.** They slow down small jobs, and one 8-core machine matched four 2-core workers.
  The better algorithm beat the extra hardware, so try it first. Workers do not use it yet.

### Reproduce them

```sh
./gradlew :benchmarks:jmh                                # threads and components, about 20 minutes
./gradlew :benchmarks:screeningStudy --args="6000 100"   # does skipping paths change the answer?
```

The [cluster benchmark](docs/benchmarks.md#speedup-on-several-machines) is one script that rents AWS machines, measures,
and deletes them, for about a dollar.

## Does it get the risk right?

A fast wrong answer is worthless, so each method was tested day by day on 93 years of US share prices, using only what was
known the day before. At 99% confidence, losses should exceed the estimate on **1.00%** of days. For a portfolio of
all 10 industries, over 24,360 days:

| Method | Losses beyond the estimate (ideal: 1.00%) | Days in 2008 (ideal: 2 or 3) |
|---|---:|---:|
| **Past price changes at current volatility** | **0.97%** | **4** |
| Past price changes | 1.36% | 27 |
| Normal model | 1.85% | 33 |

The normal bell-curve model, a common textbook choice, was exceeded nearly twice as often as it should be. That is why the
report shows all three methods and says which ones to doubt. [Full backtest](docs/backtest.md).

The code is held to the same standard: **316 automated tests** compare it with closed-form solutions, published test
vectors, and independent implementations. CI runs them on x86-64 and ARM64, then kills a worker in a live Docker cluster
and checks every bit of the result.

## Limits

- **The next day only.** No method tested was reliable over 10 days, and none expects public holidays.
- **The normal model understates extreme losses.** Use it with the other methods, not alone.
- **Sold options are riskier than shown,** because implied volatility is held constant and usually rises in a crash.
- **Clusters need a trusted private network.** There is no authentication or encryption yet.
- **It is early.** The Java API and file formats will change.

## Use it as a library

```java
SimulationJob job =
    new SimulationJob(model, portfolio, 1.0 / 252, 0.99, 1, 1_000_000, 10_000);

SimulationResult result = ScreenedRunner.run(job, 8);                    // 8 threads, only paths that matter
SimulationResult exact = LocalRunner.run(job, 8);                        // 8 threads, every path
SimulationResult cluster = ClusterRunner.run(job, new InetSocketAddress("10.0.0.5", 7070)); // many machines
```

The [library guide](docs/library.md) has complete examples: portfolios, options, stress tests, historical simulation, and
clusters.

## Build from source

You need Git and JDK 17 or later. Gradle downloads Java 21 if it is missing.

```sh
git clone https://github.com/ttha53777/MonteCore.git
cd MonteCore
./gradlew build                            # compile, check, and test
./gradlew installDist && cluster/test.sh   # optional, needs Docker: kill a worker, check the result
```

## Learn more

- [Architecture](docs/architecture.md): design decisions and their trade-offs
- [Benchmarks](docs/benchmarks.md) and [backtest](docs/backtest.md): every measurement, including the unflattering ones
- Design documents: [skipping paths](docs/design/tail-screening.md), [distribution](docs/design/distributed.md),
  [options](docs/design/options.md)
- [Roadmap](docs/roadmap.md) and [contributing](CONTRIBUTING.md)

## Disclaimer

MonteCore is not investment advice. Risk estimates depend on model assumptions and input data, and actual losses can exceed
them.

## License

[Apache License 2.0](LICENSE)
