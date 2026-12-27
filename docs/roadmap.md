# Roadmap

Each phase ends when its exit criteria are met. There are no dates.

## Phase 0: Foundation

Build, formatting, static analysis, CI on two architectures, and a verified random number generator.

## Phase 1: Single-node Monte Carlo

**Implemented.** Compute VaR and expected shortfall for a portfolio of linear positions
under correlated geometric Brownian motion, on one machine.

Work, in order:

1. Map (seed, path, draw) to a uniform `double` strictly between 0 and 1.
2. Convert uniforms to normals with an inverse normal CDF. Unlike rejection methods, it uses exactly
   one draw per normal, which keeps draw positions fixed.
3. Correlate normals with a Cholesky factor, rejecting invalid matrices with a clear error.
4. Simulate one block of paths as a pure function.
5. Merge blocks into VaR and expected shortfall, with the sampling error of each.
6. Run blocks on a local thread pool.

Exit criteria:

- Results are bit-identical with 1, 2, and 8 threads, and when blocks finish in shuffled order.
- One golden result, committed to the repository, matches on x86-64 and ARM64.
- Single-asset VaR agrees with the closed-form lognormal result within a tolerance derived from its
  standard error.

## Phase 2: Risk analysis and baseline

**Nearly complete.** Concentration measures, contributions to expected shortfall, stress scenarios,
historical simulation, model estimation, and options are implemented. Benchmarks have a
[baseline from a quiet x86-64 machine](benchmarks.md#x86-64-baseline). What remains is one for ARM64, where the
figures are provisional.

Exit criteria:

- Each measure is tested against an independently calculated example.
- Benchmarks are reproducible with one command, and results record the hardware and JVM.

## Command-line tool

**Implemented.** The `montecore risk` command measures a portfolio from two files, without writing Java. See the
[design](design/command-line.md).

## Realistic extreme losses

**Implemented.** Historical simulation can scale past price changes to current volatility. In a [backtest](backtest.md)
over 93 years, that was the most accurate method for the next day. No method is accurate over several days yet. The
[design](design/heavier-tails.md) explains why a heavier-tailed model comes later, if at all.

## Portfolios that mix shares and crypto

**Proposed.** Correct the method for current volatility after weekends, test it on Bitcoin and Ether, and then replay real
crashes. See the [design](design/mixed-calendars.md).

## Faster worst-of options

**In progress.** Price these options only on the paths that could be among the worst. The engine can do this,
[17 times faster](benchmarks.md#pricing-only-the-paths-that-matter) on a long job, and a test on 500 portfolios found no
missed paths. The command-line tool does not use it yet. See the [design](design/tail-screening.md).

## Phase 3: Distributed execution

**Implemented.** Jobs run on workers over gRPC, and survive losing them. CI checks this on a Docker Compose
cluster. On real machines, four workers were [3.9 times faster](benchmarks.md#speedup-on-several-machines) than one
machine on a long job, and slower on a simple one. See the [design](design/distributed.md).

This phase needed a workload expensive enough to benefit. [Measurements](design/options.md#gate-result) show
that one machine handles 50 worst-of options in seconds at ordinary precision, and in minutes at one million
paths. A cluster will therefore pay off only for much larger portfolios or higher precision.

The `protocol`, `coordinator`, and `worker` modules, with gRPC communication, recovery from lost
workers, and a Docker Compose cluster.

Exit criteria:

- A cluster returns exactly the bits that the single-node engine returns for the same job.
- Cluster performance is reported against the Phase 2 baseline, including where distribution loses.

## Phase 4: Failure recovery

Coordinator restart from a durable log, and harsher tests of failing workers. Recovery from lost workers moved
to Phase 3, because one would otherwise have hung a job.

Exit criteria:

- Automated tests kill, pause, and partition workers mid-job, and the result does not change by a bit.
- A coordinator killed mid-job resumes without repeating blocks it recorded as complete.

## Phase 5: Scheduling and scale

Scheduling for blocks of unequal cost, competing jobs, and slow workers. This comes last because equal
blocks need only a queue, and a better policy must be shown to beat one.

Exit criteria:

- Each policy is compared with the queue on a published workload, and is kept only if it wins.

## Out of scope

A graphical interface, brokerage integrations, trade execution, and AI features.
