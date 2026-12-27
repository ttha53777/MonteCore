# MonteCore

[![CI](https://github.com/ttha53777/MonteCore/actions/workflows/ci.yml/badge.svg)](https://github.com/ttha53777/MonteCore/actions/workflows/ci.yml)

MonteCore is a distributed engine for computing investment portfolio risk. It is being built to
find hidden asset concentration, measure exposure to market shocks, and estimate the range of
possible outcomes with large Monte Carlo simulations.

Its central requirement is reproducibility: the same job must produce **bit-identical results**
whether it runs on one thread or many machines, on x86-64 or ARM64, with or without worker failures.

## Status

**Early development.** MonteCore is a command-line tool and a Java library that estimate portfolio risk on one
machine. The library can also use several for expensive jobs. With four workers, a long job ran
[3.9 times faster](#speedup) than on one machine, with exactly the same result. The API and file formats will change.

| Capability | State |
|---|---|
| Counter-based random number generator (Philox4x64-10), checked against published vectors | Implemented |
| Multi-threaded Monte Carlo value at risk (VaR) and expected shortfall, with sampling error | Implemented |
| Concentration, and each position's contribution to expected shortfall | Implemented |
| Stress tests with user-defined price shocks | Implemented |
| Historical simulation, optionally at current volatility, and loading of prices from CSV files | Implemented |
| Estimating volatility and correlation from prices | Implemented |
| European options, in every risk measure above | Implemented |
| Options on the worst performer of several assets, priced by simulation | Implemented |
| Pricing those options only on the paths that matter, [17 times faster](docs/benchmarks.md#pricing-only-the-paths-that-matter) on a long job | Implemented |
| Running a job on several machines, with recovery from lost workers | Implemented |
| Resuming after losing the coordinator, and scheduling several jobs | Planned |

[Benchmarks](docs/benchmarks.md) can be reproduced with one command. They include a baseline from a quiet x86-64
machine. The ARM64 figures are provisional.

## Build

You need Git and JDK 17 or later to start Gradle. The build compiles and tests with Java 21, and
downloads it if it is not installed.

```sh
git clone https://github.com/ttha53777/MonteCore.git
cd MonteCore
./gradlew build
```

`build` compiles with Error Prone, checks formatting, and runs the tests. To fix formatting, run
`./gradlew spotlessApply`.

## Measure a portfolio

You need [Java 21](https://adoptium.net/) or later. Download the zip file from the
[latest release](https://github.com/ttha53777/MonteCore/releases/latest) and unzip it. It runs on Linux, macOS, and
Windows, and never connects to the internet.

You also need two files: your positions, and the past daily prices of their assets. The download includes examples,
which contain no real market data. From the unzipped folder:

```sh
bin/montecore risk examples/portfolio.json --prices examples/prices.csv
```

On Windows, use `bin\montecore.bat` instead of `bin/montecore`.

It takes about a second and prints:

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

**Read this as:** on 1 day in 100 the loss should be more than about 6,000, and on those days it averages 6,900 to
9,400. The bond is a quarter of the money and almost none of the risk. The sold put is worth little and carries 15% of
it.

**The three methods answer different questions.** The first treats every past day alike. The second scales past changes
to how volatile each asset is now, so it rises in turbulent markets and falls in calm ones, as here. In
[tests on 93 years of prices](docs/backtest.md), it was the most reliable guide to the next day.
It is also the only one that allows for weekends, so on a Friday the other two are usually too low. No method expects
public holidays. Calm can end quickly, so do not rely on it alone. The third has the least random error, but the tests
found that it understates large losses.

### Files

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

## Use it from Java

This portfolio holds four assets worth 25,000 each. The first three tend to fall together, and the
fourth is a low-risk asset.

```java
List<String> assets = List.of("TECH_A", "TECH_B", "TECH_C", "BOND");
GbmModel model =
    new GbmModel(
        assets,
        new double[] {0.08, 0.08, 0.08, 0.03}, // expected annual growth
        new double[] {0.35, 0.35, 0.35, 0.05}, // annual volatility
        new double[][] { // correlation
          {1, 0.8, 0.8, 0},
          {0.8, 1, 0.8, 0},
          {0.8, 0.8, 1, 0},
          {0, 0, 0, 1}
        });
Portfolio portfolio =
    new Portfolio(assets.stream().map(asset -> new LinearPosition(asset, 25_000)).toList());
// 10 trading days, 99% confidence, seed 1, 1 million paths in blocks of 10,000
SimulationJob job = new SimulationJob(model, portfolio, 10.0 / 252, 0.99, 1, 1_000_000, 10_000);

SimulationResult result = LocalRunner.run(job, Runtime.getRuntime().availableProcessors());

System.out.println(Concentration.of(portfolio));
System.out.println(result.risk());
result.contributions(4).forEach(System.out::println);

StressScenario crash =
    new StressScenario("Tech -30%", Map.of("TECH_A", -0.3, "TECH_B", -0.3, "TECH_C", -0.3));
System.out.println(crash.applyTo(portfolio));
```

The money is spread evenly, so the portfolio has the maximum of 4 effective assets. The risk is not:
expected shortfall is about 11,855, and the first three assets contribute 99.9% of it. The fourth
contributes about 11. In the stress scenario, the portfolio loses 22,500: 7,500 on each of the first
three.

VaR comes with a 95% confidence interval, and expected shortfall with its standard error. The model is
correlated geometric Brownian motion, which understates extreme losses. See
[model limitations](docs/architecture.md#model-limitations).

### Options

An option's value does not move in proportion to its asset's price, so it is repriced on every path. This
adds 500 sold puts on `TECH_A` to the same portfolio:

```java
Market market = new Market(Map.of("TECH_A", 100.0), 0.03); // current prices, risk-free rate
List<Position> positions = new ArrayList<>();
assets.forEach(asset -> positions.add(new LinearPosition(asset, 25_000)));
// strike 95, expiring in 3 months, implied volatility 38%
positions.add(
    new EuropeanOption("TECH_A_PUT", "TECH_A", OptionType.PUT, -500, 95, 0.25, 0.38));
Portfolio withPuts = new Portfolio(positions, market);

SimulationResult withPutsResult =
    LocalRunner.run(new SimulationJob(model, withPuts, 10.0 / 252, 0.99, 1, 1_000_000, 10_000), 4);
System.out.println(withPutsResult.risk());
withPutsResult.contributions(4).forEach(System.out::println);

// The same fall in prices, without and with a rise in implied volatility from 38% to 58%.
Map<String, Double> fall = Map.of("TECH_A", -0.3, "TECH_B", -0.3, "TECH_C", -0.3);
System.out.println(new StressScenario("Prices only", fall).applyTo(withPuts));
System.out.println(new StressScenario("With volatility", fall, 0.2).applyTo(withPuts));
```

Expected shortfall rises from about 11,855 to 15,881, and the puts contribute 4,111 of it. In the stress
scenarios the loss rises from 22,500 to 32,415, or 33,148 if volatility rises as well.

Simulations keep implied volatility constant, which **understates the risk of sold options**, because
volatility usually rises when prices fall.

### Worst-of options

A worst-of put pays according to whichever of its assets has fallen most. There is no general formula for its
price, so each price is itself a simulation:

```java
WorstOfOption worstOf =
    new WorstOfOption(
        "WORST_OF_PUT",
        OptionType.PUT,
        -50_000, // notional, negative because it was sold
        0.9, // pays if any asset ends below 90% of its reference price
        0.5, // years to expiry
        List.of(
            new Underlying("TECH_A", 100, 0.38), // reference price, implied volatility
            new Underlying("TECH_B", 40, 0.38),
            new Underlying("TECH_C", 250, 0.38)),
        new double[][] {{1, 0.8, 0.8}, {0.8, 1, 0.8}, {0.8, 0.8, 1}});
List<Position> withWorstOf = new ArrayList<>();
assets.forEach(asset -> withWorstOf.add(new LinearPosition(asset, 25_000)));
withWorstOf.add(worstOf);
Market prices = new Market(Map.of("TECH_A", 100.0, "TECH_B", 40.0, "TECH_C", 250.0), 0.03);
// 10,000 simulated paths per price, seed 1
Portfolio nested = new Portfolio(withWorstOf, prices, new PricingSettings(10_000, 1));

SimulationResult nestedResult =
    LocalRunner.run(new SimulationJob(model, nested, 10.0 / 252, 0.99, 1, 20_000, 100), 4);
System.out.println(nested.currentValue(4));
System.out.println(nestedResult.risk());
```

The option is worth about 4,151 to its buyer. Selling it raises expected shortfall from about 11,855 to
15,300 ± 172. That standard error does not include the error of pricing by simulation. Running again with
another pricing seed shows its size: with seed 2 the result is 15,287.

`ScreenedRunner.run(job, threads)` is a faster replacement for `LocalRunner.run(job, threads)` when there are worst-of
options. It prices them only on paths that could be among the worst, which almost always gives exactly the same result. See
[what is guaranteed](docs/design/tail-screening.md#what-is-guaranteed).

### Historical simulation

The same portfolio can be measured against past prices instead of a model:

```java
PriceHistory history = PriceCsv.read(Path.of("datasets/synthetic-prices.csv"));
SimulationResult historical = HistoricalSimulation.run(portfolio, history, 252, 0.99);

System.out.println(historical.risk());

GbmModel fitted = GbmEstimator.estimate(history.select(portfolio.assets()), 252);
SimulationJob oneDay =
    new SimulationJob(fitted, portfolio, 1.0 / 252, 0.99, 1, 1_000_000, 10_000);
System.out.println(LocalRunner.run(oneDay, 4).risk());
```

Both results are for one day, because the file has daily prices. The ± values are standard errors.

| 99% confidence | Value at risk | Expected shortfall |
|---|---:|---:|
| Historical simulation | 4,174 | 6,390 ± 1,033 |
| Model fitted to the same prices | 4,177 | 4,759 ± 8 |

The two agree on value at risk, but the model shows about 26% less loss in the tail beyond it. Its error
of ± 8 covers sampling only, not the model being wrong. The included dataset is
[synthetic](datasets/generate_synthetic_prices.py) and contains no real market data. The file format is
described in [`PriceCsv`](data/src/main/java/io/github/ttha53777/montecore/data/PriceCsv.java).

## Run on several machines

Start a worker on each machine, with the address where your program will listen. Workers wait for it, and then
serve one job after another.

```sh
./gradlew :worker:installDist
worker/build/install/worker/bin/worker 10.0.0.5 7070
```

Your program then replaces `LocalRunner.run(job, threads)` with this, which gives exactly the same result:

```java
SimulationResult result = ClusterRunner.run(job, new InetSocketAddress("10.0.0.5", 7070));
```

If a worker is lost, others repeat its work. Every machine must have the same version of the source code.

**Use this only on a trusted private network.** There is no authentication or encryption, so anyone who can
reach the address can read the portfolio and send false results.

### Speedup

Measured on separate AWS machines with two cores each, against one of the same machines using both cores. Times are
medians, in seconds.

| Job | 1 machine | 1 worker | 2 workers | 4 workers | Speedup with 4 |
|---|---:|---:|---:|---:|---:|
| 1 million paths, 50 worst-of options | 327.6 | 335.3 | 168.7 | 84.6 | **3.9×** |
| 20,000 paths, 50 worst-of options | 6.56 | 7.20 | 3.85 | 2.14 | **3.1×** |
| 1 million paths, no options | 0.19 | 0.61 | 0.50 | 0.36 | **0.5×** (slower) |

- **Every result was bit-identical** to the one from a single machine.
- **Losing a worker cost time, not accuracy.** With one of the four workers killed early in the long job, it took 108.9
  seconds and gave the same result.
- **Small jobs are faster on one machine.** Distribution added about half a second to the short jobs, so it pays off
  for jobs that take several seconds or more.
- **One larger machine does just as well.** A single machine with 8 cores ran the long job in 81.1 seconds, slightly
  faster than four workers with 8 cores between them. Use a cluster when one machine is not enough.

**Try `ScreenedRunner` before a cluster.** The table prices every path. Pricing only
[the paths that matter](docs/benchmarks.md#pricing-only-the-paths-that-matter) took the long job from 81.4 to 4.7 seconds on
one machine with 8 cores. Workers do not do this yet.

The cluster also uses a machine for the coordinator, which is not counted as a worker. Nothing larger than four
two-core workers has been measured. See [how this was measured](docs/benchmarks.md#speedup-on-several-machines).

### Test a cluster with Docker

This starts a coordinator and three workers in containers, kills a worker partway through a job, and checks that
every result is still bit-identical. CI runs it on x86-64 and ARM64.

```sh
./gradlew installDist
cluster/test.sh
```

## Design

Financial computation and distributed execution are kept separate. The `engine` module is pure
computation with no I/O and no runtime dependencies. The distributed modules call it, and it does
not know they exist.

- [Architecture](docs/architecture.md): invariants, design decisions, and their trade-offs
- [Roadmap](docs/roadmap.md): phases and the criteria for finishing each one
- [Contributing](CONTRIBUTING.md)

## Disclaimer

MonteCore is not investment advice. Risk estimates depend on model assumptions and input data, and
actual losses can exceed them.

## License

[Apache License 2.0](LICENSE)
