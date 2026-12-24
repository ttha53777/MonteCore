# MonteCore

[![CI](https://github.com/ttha53777/MonteCore/actions/workflows/ci.yml/badge.svg)](https://github.com/ttha53777/MonteCore/actions/workflows/ci.yml)

MonteCore is a distributed engine for computing investment portfolio risk. It is being built to
find hidden asset concentration, measure exposure to market shocks, and estimate the range of
possible outcomes with large Monte Carlo simulations.

Its central requirement is reproducibility: the same job must produce **bit-identical results**
whether it runs on one thread or many machines, on x86-64 or ARM64, with or without worker failures.

## Status

**Early development. MonteCore cannot compute portfolio risk yet.**

| Capability | State |
|---|---|
| Counter-based random number generator (Philox4x64-10), checked against published vectors | Implemented |
| Single-node Monte Carlo VaR and expected shortfall | [Next milestone](docs/roadmap.md#phase-1-single-node-monte-carlo) |
| Concentration, historical simulation, and stress tests | Planned |
| Distributed execution, failure recovery, and scheduling | Planned |

No performance figures are published because nothing has been benchmarked.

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
