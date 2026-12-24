# MonteCore

[![CI](https://github.com/ttha53777/MonteCore/actions/workflows/ci.yml/badge.svg)](https://github.com/ttha53777/MonteCore/actions/workflows/ci.yml)

MonteCore is a distributed engine for computing investment portfolio risk. It is being built to
find hidden asset concentration, measure exposure to market shocks, and estimate the range of
possible outcomes with large Monte Carlo simulations.

Its central requirement is reproducibility: the same job must produce **bit-identical results**
whether it runs on one thread or many machines, on x86-64 or ARM64, with or without worker failures.

## Status

**Early development.** MonteCore can estimate portfolio risk on one machine, as a Java library. It is
not distributed yet, and its API will change.

| Capability | State |
|---|---|
| Counter-based random number generator (Philox4x64-10), checked against published vectors | Implemented |
| Multi-threaded Monte Carlo value at risk (VaR) and expected shortfall, with sampling error | Implemented |
| Concentration, historical simulation, and stress tests | [Next milestone](docs/roadmap.md#phase-2-risk-analysis-and-baseline) |
| Distributed execution, failure recovery, and scheduling | Planned |

[Benchmarks](docs/benchmarks.md) can be reproduced with one command. The figures so far are provisional.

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

## Example

Estimate the 10-day, 99% risk of a portfolio holding 60,000 of one asset and 40,000 of another:

```java
GbmModel model =
    new GbmModel(
        new double[] {0.05, 0.03}, // expected annual growth
        new double[] {0.20, 0.10}, // annual volatility
        new double[][] {{1, 0.3}, {0.3, 1}}); // correlation
Portfolio portfolio = new Portfolio(60_000, 40_000);
SimulationJob job = new SimulationJob(model, portfolio, 10.0 / 252, 0.99, 1, 1_000_000, 10_000);

RiskReport report = LocalRunner.run(job, Runtime.getRuntime().availableProcessors());
```

The last three job arguments are the seed, the number of paths, and the block size. The report contains
VaR with a 95% confidence interval, and expected shortfall with its standard error.

The model is correlated geometric Brownian motion, which understates extreme losses. See
[model limitations](docs/architecture.md#model-limitations).

## Design

Financial computation and distributed execution are kept separate. The `engine` module is pure
computation with no I/O and no runtime dependencies. Distributed modules will call it, and it will
never know they exist.

- [Architecture](docs/architecture.md): invariants, design decisions, and their trade-offs
- [Roadmap](docs/roadmap.md): phases and the criteria for finishing each one
- [Contributing](CONTRIBUTING.md)

## Disclaimer

MonteCore is not investment advice. Risk estimates depend on model assumptions and input data, and
actual losses can exceed them.

## License

[Apache License 2.0](LICENSE)
