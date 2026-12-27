# Architecture

Jobs run on one machine or on several. The distributed parts are new and may change as they are measured.

## The governing invariant

> A job's result is a function of its specification: portfolio, market data, model parameters, seed,
> path count, and block size.

Worker count, scheduling order, retries, thread count, and CPU architecture must not affect a single
bit of the result. This makes risk figures auditable, and it makes failure recovery simple: any piece
of work can be repeated anywhere, at any time, with the same answer.

The guarantee applies within one MonteCore version. A release may change results if it says so.

## Modules

```
  coordinator ----> protocol <---- worker
       |               |              |
       +----------> engine <----------+
```

| Module | Responsibility |
|---|---|
| `engine` | Models, simulation, risk measures. Pure functions of their inputs |
| `data` | Reads local files into the engine's types |
| `cli` | The `montecore` command: reads files, calls `engine`, and prints reports |
| `backtest` | Compares estimates with the losses that followed. Development only |
| `benchmarks` | JMH benchmarks. Development only |
| `protocol` | Protobuf messages, and their conversion to and from the engine's types |
| `coordinator` | Hands out blocks and merges their results |
| `worker` | Requests blocks, runs `engine`, and returns results |
| `cluster` | Checks a Docker cluster against known results. Development only |

`engine` performs no I/O, reads no clock, and has no runtime dependencies. gRPC types stay out of it,
so the financial code can be tested, benchmarked, and embedded without a cluster. A module is added
when there is working code to put in it.

## Units of work

A **path** is one simulated outcome. A **block** is a fixed, contiguous range of paths, and is the
unit of execution, retry, and merging. A scheduler may assign several blocks at once, but it may not
change their boundaries.

## Design decisions

### Counter-based random numbers

Traditional generators carry state, so distributing them means splitting streams or skipping ahead,
and results easily come to depend on how work was divided. MonteCore uses Philox4x64-10, whose output
is a pure function of a key and a counter:

- key: the job seed and a stream identifier, which separates independent uses of randomness
- counter: the position within the path, in blocks of four draws, and the path index

Each draw becomes one normal value through the inverse normal CDF. Rejection methods consume a varying
number of draws, which would make positions depend on earlier values.

A worker can therefore compute path 7,000,000 without computing or knowing about any other path.

*Alternative:* the JDK's splittable generators need no code of ours, but give no direct access to the
numbers for an arbitrary path. *Cost:* we maintain about 50 lines of generator code, checked against
the reference implementation's test vectors.

### Reproducible floating point

Java 17 and later define basic `double` arithmetic exactly. Two hazards remain:

- **Math functions.** `Math.exp`, `Math.log`, and similar may return slightly different values on
  different platforms. `engine` must use `StrictMath` for them. The difference is real: in Temurin
  21.0.13 on macOS, `Math.log` and `StrictMath.log` disagreed on 7% of 5 million random inputs on
  x86-64, and on none on ARM64. A mistake can therefore pass every test on an ARM64 machine, which is
  why CI runs on both. `StrictMath` showed no measurable
  penalty in [benchmarks](benchmarks.md) on either architecture.
- **Summation order.** Floating-point addition is not associative, so every sum needs a fixed order.
  Expected shortfall is summed from the worst loss down, after merging, so blocks can be merged in any
  order. A measure that sums over all paths would have to sum within each block and then combine
  blocks in block order. Block size is part of the job specification to keep that possible.

### `double` rather than `BigDecimal`

Risk figures are statistical estimates, and at practical path counts their sampling error is far
larger than `double` rounding error. `BigDecimal` would cost much more without improving the answer.
MonteCore is not a ledger and must not be used as one.

### Global tail risk

Value at risk (VaR) is a quantile, and averaging each worker's VaR does not give the portfolio's VaR.
To find the worst *k* losses overall, each block returns at most its own worst *k*, and the
aggregator selects from those. This gives exactly the value that sorting every loss would give.
Expected shortfall and the confidence interval for VaR come from the same data, so *k* extends slightly
past VaR to cover the interval.

*Alternative:* quantile sketches use less memory but are approximate, and many depend on merge order.
At one million paths, all the losses together occupy 8 MB, so approximation is not justified.

### Risk contributions by replaying paths

A position's contribution to expected shortfall is its mean loss over the portfolio's worst paths. The
contributions add up to the total, which shows where risk is concentrated even when money is not.

Keeping every position's loss on every candidate path would make block results grow with the number of
positions. Instead, a block returns only the indexes of its worst paths, and those paths are simulated
again when contributions are requested. Counter-based random numbers make this exact and cheap. At 99%
confidence it costs about 1% of the original processor time, and it can use several threads.

Paths with equal losses can have different contributions, so ties are broken by path index. Otherwise
the result would depend on the order in which blocks finish.

### Assets are matched by name

Positions, models, scenarios, and price histories all name their assets. A price history may contain more
assets than the portfolio, and the right columns are selected by name. A portfolio and a model must list
the same assets in the same order, because the order decides which random numbers each asset receives.
Mismatches are errors, never ignored.

Each position also has its own name, because a portfolio can hold a stock and several options on it. Results
are reported by position.

### Options are repriced on every path

An option's loss is its value now minus its value at the horizon, from the Black-Scholes formula, with less
time left to expiry. Multiplying the price change by the option's delta would be faster, but it understates
the losses of option sellers, which is the case that matters most.

Options on the worst of several assets have no general formula. Each price is an average over simulated
outcomes, and every price reuses the same random numbers. That is faster and, for differences between prices,
at least as accurate as new numbers for each price. See the [design](design/options.md).

`LocalRunner` prices them on every path. `ScreenedRunner` first estimates every loss, and then prices only the paths that
could be among the worst. Its result depends only on the job, like any other, and is the same as `LocalRunner`'s unless an
estimate was too low by more than a safety margin. That is unlikely but not proven to be impossible. See the
[design](design/tail-screening.md).

Concentration does use delta, because it describes what a portfolio holds now rather than what it could lose.
A portfolio whose options are hedged against small moves therefore shows little or no exposure, and can still
lose heavily in a large move.

### Missing prices are errors

The CSV reader does not fill gaps. Repeating the previous price would invent a day without risk, and
dropping the day would hide a real move. Whoever prepares the data must decide.

### Unfinished blocks are repeated, not leased

Workers ask for a block when they have a free thread, so fast workers naturally do more. Once every block has
been handed out, idle workers receive unfinished ones again, starting with those handed out longest ago. The
first result for a block counts.

Nothing needs to detect that a worker is dead, disconnected, or slow, so there are no timeouts to tune. This is
safe because execution is deterministic. If two results for a block ever differ, reproducibility has been
broken and the job fails. See the [design](design/distributed.md#when-a-worker-is-lost).

*Alternative:* leases that expire. In a simulation of the scheduler they were never better, and much worse when
the lease did not suit the block time. *Cost:* some blocks at the end of every job run more than once.

### Workers must have the same source code

A different version of the engine could give plausible results that differ in a few bits. The build computes a
digest of the engine's and protocol's source, and the coordinator refuses workers with another digest.

### One coordinator, inside the caller's program

`ClusterRunner.run` is called like `LocalRunner.run`, and the job ends if that program does. A service that
accepts jobs would need an API, storage, and a job format, which can be added around it if they are needed.
The next step is a durable log of completed blocks, so a restarted coordinator can resume. Replicated consensus
is out of scope: re-running a deterministic job is cheaper than operating a consensus system.

### When distribution is worthwhile

Many simple portfolios fit comfortably on one machine. Distribution is justified by expensive
revaluation, many scenarios, or very large path counts. Cluster performance will be compared with the
best multi-threaded single-node result, not only with a one-worker cluster, which would hide the
overhead of distribution itself.

## Model limitations

The simulation model is correlated geometric Brownian motion, chosen because it has closed-form results to test
against, not because it describes markets well. It understates extreme losses and assumes that volatility and
correlation are constant. Historical simulation is available for that reason. Reports must state the model used and
the sampling error of the estimate.

Historical simulation applies past price changes to today's portfolio and assumes no distribution. It
cannot produce a loss from a move worse than any in the history. It needs a long history: 99% confidence
requires about 560 periods before a confidence interval can be given. That interval treats periods as
independent, so it is too narrow when volatility comes in spells.

It can also scale past changes to each asset's current volatility, and to whether the next prices come after a weekend. In a [backtest](backtest.md)
this was much more reliable for the next day than the unscaled method or the simulation model. No method tested was
reliable over 10 days.

### Fitted models are not shrunk

Volatility and correlation can be estimated from a price history. Expected growth is set to zero instead,
because even several years of prices say little about it.

With fewer periods than assets, the estimated correlation matrix is singular. A common remedy is to shrink
correlations towards zero or towards their average. That helps when choosing a portfolio, but MonteCore
measures a given one, and for that purpose shrinkage adds bias. In a one-off test with 60 days, 100 assets,
and heavy tails, shrinking towards zero understated a long-only portfolio's risk by 11%. Shrinking towards
the average showed less than half the risk of a long-short portfolio. The unshrunk estimates were 2% too
high and 8% too low.

The engine therefore accepts singular matrices. A fitted model reproduces the variance of the portfolio's
past returns. The estimates are still only as good as the history: the standard error of a volatility is at
least its value divided by the square root of twice the number of periods.

### Options

- **Implied volatility stays constant in simulations.** It usually rises when prices fall, so the risk of sold
  options is understated. Stress scenarios can change it, by the same amount for every option.
- **Standard errors exclude pricing error.** Positions priced by simulation have an error that depends on the
  number of pricing paths. Running again with another pricing seed shows its size.
- The correlations used to price worst-of options stay constant, even in stress scenarios.
- There is one interest rate for all maturities, and assets pay no dividends.
- Options that expire before the horizon are rejected, because only the price at the horizon is simulated.

### Stress scenarios

Stress scenarios apply exactly the price changes they are given. They do not estimate how likely a move
is, or how it would spread: if only equities are shocked, every other asset is assumed to stay still.

## Security

Distributed execution assumes a trusted private network. Anyone who can reach the coordinator can read the
portfolio and send false results. Authentication and transport encryption are required before it can be
recommended for any other environment.

## Open questions

- What does `StrictMath` cost on x86-64, and does it matter?
- What block size balances scheduling overhead against work lost when a worker fails?
