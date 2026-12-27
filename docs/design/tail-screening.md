# Design: price only the paths that matter

**Status: approved.** The first two of three [pull requests](#pull-requests) are done, and the method
[passed its test](#result-of-the-test). The command-line tool does not use it yet.

## The problem

At 99% confidence, value at risk and expected shortfall depend only on about the worst 1% of paths. Worst-of options are
nevertheless priced by simulation on **every** path, and about 99% of those prices are then discarded. That is why one
machine needs [327 seconds](../benchmarks.md#speedup-on-several-machines) for one million paths with 50 of them, and why
the README warns that each one takes tens of seconds.

This proposes to estimate every path's loss cheaply, and to price exactly only the paths that could be among the worst. In
a prototype, one million paths took **15 seconds instead of 317**, with the same result.

The danger is missing a path that belongs in the tail. That can only make risk look **smaller** than it is, so most of this
document is about avoiding it.

## Why it can work

Every price of an option reuses [the same random numbers](options.md#shared-inner-random-numbers). A price is therefore a
fixed function of the asset prices, without fresh noise on each path, and a simple formula can follow it closely.

## Proposal

Only worst-of options are approximated. Holdings and European options already have cheap exact formulas.

1. **Fit.** Price the portfolio exactly on 2,000 extra paths, whose shocks are 1.5 times as large as normal so that they
   cover the tail. For each worst-of option, fit its loss by least squares to:
   - its assets' returns, their squares, and their products;
   - the [formula price](#why-the-formula-price-is-needed) of the option on each asset alone: the largest for a put, the
     smallest for a call.
2. **Estimate** the loss on every path of the job, using the fits.
3. **Price the worst estimates.** The engine keeps the worst `k` paths, slightly more than 1% of them. Price exactly the
   `2k` paths with the largest estimates, and call the `k`th largest exact loss among them `T`.
4. **Choose a margin.** Find the most by which an estimate was too low, over those `2k` paths and 1,000 more extra paths that
   the fit did not use. The margin is **twice** that.
5. **Price every remaining path whose estimate is at least `T - margin`.** The worst `k` exact losses give the result.

The reported losses are always exact prices. Estimates only decide which paths to look at.

### What is guaranteed

**If no skipped path's estimate was too low by more than the margin, the result is bit-identical to pricing every path.**
`T` comes from only some of the paths, so it cannot be above the true `k`th largest loss. A skipped path was estimated below
`T - margin`, so its exact loss is below `T`, and it is not among the worst `k`.

The condition itself is **not proven**. The margin comes from a sample, and a skipped path could be worse than anything in
it. The evidence below is the reason to believe that this is rare.

**Reproducibility is guaranteed regardless.** The extra paths come from their own random streams, the fit runs in a fixed
order with `StrictMath`, and the choice of paths depends only on the job. Even a wrong result would be the same wrong
result on every machine and with any number of threads.

### When the estimates are poor

The method slows down instead of becoming less careful: larger errors give a wider margin, which prices more paths. In the
worst case it prices all of them. It also prices every path if:

- the job has fewer than 10,000 paths, because the 3,000 extra ones would then cost too much;
- an option has more than 18 assets, because the fit would have fewer than 10 extra paths per term;
- an estimate is not finite;
- the `2k` paths would be all of them.

An asset with no volatility, or assets that always move together, make the terms of a fit redundant. The fit must drop
redundant terms, not divide by zero.

## Evidence

These are first results, from throwaway programs that called the engine. Each portfolio was also priced on every path, to
count what was missed. All have 100,000 paths and 1,000 pricing paths.

### Misses

The random portfolios have 1 to 10 worst-of options on 2 to 5 of 5 to 10 assets, bought and sold, puts and calls. They expire
from half a day after the horizon to about 2 years, with horizons of 1 or 10 days and confidence of 97.5% or 99%.

The first 100 were used to choose the approximation. **The other 200 were not run until it was settled.**

| Margin, as a multiple of the largest error seen | First 100: portfolios with a miss | Other 200: portfolios with a miss | Other 200: paths priced, median | 90th percentile | Most |
|---:|---:|---:|---:|---:|---:|
| 0 | 7 | 4 | 2.1% | 5.2% | 5.2% |
| 1 | 0 | 0 | 2.2% | 5.2% | 16.5% |
| 1.5 | 0 | 0 | 3.1% | 5.7% | 36.3% |
| **2 (proposed)** | **0** | **0** | **4.4%** | **7.2%** | **62.6%** |
| 3 | 0 | 0 | 5.2% | 12.6% | 93.0% |

- **The margin is needed.** Without one, 11 of the 300 portfolios missed at least one path. The harm was small: expected
  shortfall was at most 0.01% too low.
- **No misses in 200 does not mean never.** It suggests, at 95% confidence, that fewer than 1.5% of portfolios like these
  would have one. It says nothing about portfolios unlike these.
- The percentages do not include the 3,000 extra paths. `2k` paths are always priced, which is 2.1% at 99% confidence and
  5.2% at 97.5%.

### Why the formula price is needed

The first version fitted only returns, squares, and products. Close to expiry, an option's value bends sharply at the
strike, which those cannot follow. This is one sold put on 3 assets, at the proposed margin:

| Expiry after the horizon | Paths priced without it | Paths priced with it |
|---:|---:|---:|
| Same day | 100% | 2.1% |
| 1 day | 92% | 2.1% |
| 5 days | 61% | 2.8% |
| 60 days | 5.7% | 2.3% |

It was also less safe: on the first 100 random portfolios, it missed one path even at the proposed margin.

### Speed

Sold puts from `WorstOfBenchmark`: 50 options on 5 assets each, 8 threads. Times are for risk only, without contributions.

| Paths | Every path | Screened | Speedup |
|---:|---:|---:|---:|
| 20,000 | 5.1 to 7.9 s | 1.2 to 1.5 s | 4 to 7 |
| 1,000,000 | 316.6 s | 15.3 s | 21 |

**These times are rough.** They come from an Apple M1 laptop on battery that was busy with other work, with three runs of the
first job and one of the second. In every run, value at risk had the same bits, and expected shortfall the same printed
digits.

Small jobs gain less, because the extra paths cost the same for any job. Measuring
[contributions](../architecture.md#risk-contributions-by-replaying-paths) prices the worst paths again, which took another
2.8 seconds for the long job. That was about 1% of the total, and would become about 15%. Keeping those prices would avoid
it, but is left for later.

## In the engine

- **`ScreenedRunner.run(job, threads)`** joins `LocalRunner.run(job, threads)`, which still prices every path and is the
  reference to test against. Both return a `SimulationResult`.
- Estimates are computed block by block, twice: once to find the `2k` largest, and once to find those above the final
  limit. Nothing is stored for every path. `WorstPaths` already does the first.
- `SimulationJob`, the network protocol, and every existing result are unchanged.
- The result also says how many paths were priced exactly, so that the report can show it.
- **One error can go unnoticed.** Today a job fails if any loss is not finite. A skipped path's loss is never computed, so
  only an estimate that is not finite would show the problem.

Historical simulation has only a few thousand days, so it still prices all of them.

### What users would see

The same figures, sooner, with one more line under the table:

```text
  Worst-of options were priced exactly on 20,394 of 1,000,000 paths: those that could be among the worst.
```

## Testing it

- **Against pricing every path:** the results must be bit-identical on portfolios close to expiry and on a fixed set
  of random ones. Tests check that some paths were skipped, or a job that is too small would pass without screening.
- With 1, 2, and 8 threads, and on x86-64 and ARM64, the same paths are priced and the result has the same bits.
- **With a deliberately bad approximation,** the margin widens and the result is still right. This tests the safeguard
  itself, which good approximations hardly use.
- Zero volatility, perfectly correlated assets, and too many assets each give the same result as pricing every path.
- The formula price of an option on one asset matches `BlackScholes`, so a worst-of option on a single asset is close to an
  exact fit.
- **A repeatable study.** `./gradlew :benchmarks:screeningStudy --args="0 300"` compares both methods on random portfolios 0
  to 299, at the proposed margin. The report includes the smallest loss that is kept, so one missed path changes it.

**The proposal is kept only if,** on 500 new random portfolios (numbers 5000 to 5499), none has a miss at the proposed margin, and on a quiet x86-64
machine the long job is at least 5 times faster. If there is a miss, the cause is found first. Widening the margin until the
test passes would prove nothing.

### Result of the test

**Both conditions are met.** This is the engine's own code, on the 500 portfolios that were set aside for it and on a quiet
x86-64 machine.

| Condition | Required | Result |
|---|---:|---:|
| Portfolios with a miss, of 500 | 0 | **0** |
| Speedup of the long job | at least 5 | **17** ([measurements](../benchmarks.md#pricing-only-the-paths-that-matter)) |

A median of 5.2% of paths were priced, 7.7% at the 90th percentile, and at most 48.3%. No misses in 500 suggests, at 95%
confidence, that fewer than 0.6% of portfolios like these would have one. It is still not a proof, and says nothing about
portfolios unlike these.

## What it does not solve

- **The error of pricing by simulation.** Screening reproduces the engine's prices, including that error.
- **Many simple positions.** Portfolios without worst-of options are no faster.
- **Low confidence levels.** At 90%, at least a fifth of the paths are always priced, so the speedup is less than 5.

It also weakens the case for the cluster. In the prototype one laptop finished the long job sooner than four workers did,
though on different hardware. A cluster would still help with portfolios many times larger. The benchmarks should say so
plainly.

## Alternatives

- **Report the estimates themselves,** without exact prices. This is simpler and faster still, but every figure then has an
  error of unknown size.
- **Fewer pricing paths on unimportant paths.** [Broadie, Du, and Moallemi (2011)](https://doi.org/10.1287/mnsc.1110.1330)
  divide a fixed effort between paths this way. It reduces error for the same work, but here the shared random numbers make
  a better approximation possible, and the aim is the same answer for less work.
- **A proven bound instead of a margin.** A put on the worst of several assets is worth at least the largest of the puts on
  each, and at most their sum. These bounds are probably too far apart to exclude many paths, but that was not tested. A
  tighter proven bound would be the best improvement to this design.
- **Importance sampling,** which simulates more paths in the tail. It changes which paths exist, and so every result and
  its standard error.

Choosing tail scenarios with a cheap substitute is an established idea. See
[Dang, Feng, and Hardy (2019)](https://www.informs-sim.org/wsc19papers/101.pdf) for a related method, and
[Gordy and Juneja (2010)](https://doi.org/10.1287/mnsc.1100.1213) for nested simulation in general.

## Pull requests

1. **`ScreenedRunner`,** with its tests and the study. The command-line tool does not use it yet.
2. **Measurements** on a quiet x86-64 machine, and the study's results on 500 new portfolios. Stop here if the conditions
   above are not met.
3. **The command-line tool** uses it, and the README's advice on slow options is updated.

## Decisions

All three were approved as recommended.

1. **On by default in the command-line tool?** *Recommended:* yes, for portfolios with worst-of options, with a
   `--price-every-path` option to check it. The evidence suggests that a miss is rare and its effect far below the standard
   error. *Alternative:* only on request, which is stricter but leaves most users waiting for minutes.
2. **How wide a margin?** *Recommended:* twice the largest error seen, fixed and not an option. A margin of 1 also had no
   misses, but the sample can fall short of the true largest error. *Alternative:* 3 times, which prices noticeably more
   paths for portfolios that are hard to approximate.
3. **On the cluster too?** *Recommended:* not yet. `ClusterRunner` keeps pricing every path, so that the protocol does not
   change. *Alternative:* send the fits to the workers. This is possible, because the final step still works block by block,
   but there is no job yet that needs both.
