# Contributing

Read the [architecture](docs/architecture.md) first, particularly the reproducibility rules. For
anything larger than a small fix, open an issue before writing code.

Run `./gradlew build` before opening a pull request. CI runs the same command on x86-64 and ARM64.

To run the command-line tool from source, use `./gradlew :cli:installDist` and then
`cli/build/install/montecore/bin/montecore`.

A change should meet these expectations:

- **Numerical code is tested against an independent source**, such as a closed-form solution,
  published reference values, or another implementation. Name the source in the test.
- **Statistical tests use a fixed seed** and a tolerance derived from the estimator's standard error.
- **A change that alters numerical results says so** in the pull request and explains why.
- **Performance claims include a benchmark** that others can run, with the hardware and JVM used.
- **New dependencies are justified** in the pull request. `engine` accepts no runtime dependencies.

## Releasing

1. Set `version` in `cli/build.gradle.kts`, and describe the release in `docs/releases/<version>.md`.
2. After merging, push a tag such as `v0.1.0`. CI tests the code, builds the zip file, and drafts a release.
3. Download the drafted file, try it, and publish the release on GitHub.
4. Set `version` to the next one, ending in `-SNAPSHOT`.
