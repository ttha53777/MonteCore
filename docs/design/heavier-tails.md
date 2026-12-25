# Design: more realistic extreme losses

**Status: approved.** Both [pull requests](#pull-requests) are implemented.

## The problem

The model understates extreme losses. The planned remedy was a distribution with heavier tails. Tested on a century of
real returns, that turned out to fix the smaller part of the problem. The larger part is that **markets have calm and
turbulent spells**, and MonteCore treats every past day alike.

This proposes to fix the larger part first, with a change that needs no new random numbers.

## Evidence

These are the first results, from throwaway programs in Python. The engine's own [backtest](../backtest.md) has since
confirmed them for the methods that it includes.

Each method predicted the next day's 99% value at risk and expected shortfall from the previous 1,000 days, on each of
24,360 days from March 1933 to October 2026. The data is the daily returns of 10 US industry portfolios from
[Kenneth French's data library](https://mba.tuck.dartmouth.edu/pages/faculty/ken.french/data_library.html). It is
copyrighted, so it is not included here.

Two figures matter. Losses should exceed value at risk on **1.00%** of days, with a standard error of about 0.06 if days
were independent. On those days, the loss divided by the predicted expected shortfall should average **1.00**; more means
that losses were worse than predicted.

| Method | All 10 industries | Technology only | Long 5, short 5 |
|---|---:|---:|---:|
| Normal model (today) | 1.86%, 1.34 | 1.74%, 1.25 | 1.64%, 1.19 |
| Student's t model | 1.76%, 1.21 | 1.47%, 1.12 | 1.20%, 1.07 |
| Past price changes (today) | 1.36%, 1.04 | 1.30%, 1.03 | 1.29%, 1.03 |
| **Past price changes at current volatility** | **1.01%, 1.02** | **1.07%, 1.02** | **0.91%, 1.00** |
| Student's t model at current volatility | 1.18%, 1.08 | 1.03%, 1.05 | 0.84%, 1.00 |

The averages hide when methods fail. In 2008, about 2.5 days should have exceeded value at risk:

| Days in 2008 beyond 99% value at risk | All 10 industries | Technology only | Long 5, short 5 |
|---|---:|---:|---:|
| Normal model (today) | 33 | 33 | 21 |
| Student's t model | 34 | 30 | 19 |
| Past price changes (today) | 27 | 28 | 21 |
| **Past price changes at current volatility** | **3** | **5** | **2** |

- **Heavier tails alone are not enough.** They improve the size of the predicted loss, but still fail together in a
  crisis.
- The settings were not tuned. With 613 or 1,500 days instead of 1,000, or a slower decay of 0.97, the proposed method
  still gave 0.90% to 1.10% on every portfolio, and unadjusted price changes 1.21% to 1.37%.

**What this does not show.** The test used portfolios of shares only, in one country.

## Proposal

Scale each past price change by how volatile its asset is now, compared with how volatile it was then. A 3% fall on a
calm day counts for more than a 3% fall in the middle of a crash. This is known as volatility-weighted historical
simulation ([Hull and White, 1998](https://doi.org/10.21314/JOR.1998.001)).

For each asset, with log returns `r`:

1. The variance expected for a day is `0.94 * previous variance + 0.06 * previous r²`. It starts as the mean of the
   first 50 squared returns, and those 50 days are then left out.
2. The adjusted return is `r * (volatility expected next) / (volatility expected on that day)`.
3. The portfolio is revalued under each day's adjusted returns together. This keeps real extremes, and the way assets
   fell together, without assuming a distribution.

The figure 0.94 is the usual choice for daily data. It would be fixed, not an option, because a setting that moves the
answer invites choosing the answer.

### What users would see

One more row, from the same two files. These figures are for the example in the README:

```text
Loss over 1 day, at 99% confidence        Value at risk    Expected shortfall
  Past price changes                              6,104         9,448 ± 1,594
  Past price changes at current volatility        5,828         7,714 ± 1,024
  Normal model fitted to the same prices          6,007            6,873 ± 12
```

**The new row is lower here,** because the example's prices have recently been calm: the first asset's volatility
is 25% now, against 38% over the whole history. In a turbulent market it is higher. It answers "how much could I
lose tomorrow?", while the first row answers "what if tomorrow were like any past day?". Both are worth seeing: a
calm market can turn quickly, and the first day of a crisis can surprise any method.

### In the engine

- `HistoricalSimulation` gets a second way to run. Stress tests, options, and contributions work unchanged, because
  only the returns differ.
- It is computed on one thread in fixed order, with `StrictMath`, so results stay bit-identical.
- `SimulationJob`, the network protocol, and every existing result are unchanged.
- It needs 50 more daily changes than today: 613 at 99% confidence.
- Volatility is taken to be at least a tenth of the asset's average. Otherwise the first move after a long pause,
  as when a price is pegged or not updated, would be scaled up without limit. This was added while building it.

### Testing it

- Adjusted returns equal those from an independent Python program, as existing reference tests do.
- If volatility never changes, results equal those of the unadjusted method.
- **The evidence becomes repeatable.** A development-only module runs this backtest with the engine itself, on a file the
  reader downloads.

## What it does not solve

**Several days ahead.** For losses over 10 days, no method tested was good. At 99%, losses on the all-industry portfolio
exceeded value at risk 2.0% to 2.7% of the time, whether by scaling, by adding separate days, or by adjusting volatility.
Simulating 10 separate days from a Student's t model was the worst, and adjusting for volatility was only slightly better than the
normal model scaled from one day (2.3%). The new row would therefore be for 1 day only, and the documentation should say that figures for
`--days 10` are likely to be too low.

**Worse than anything seen.** Resampling cannot produce a shock larger, relative to its time, than those in the file.
Stress scenarios remain the tool for that.

## Why not Student's t now

It was the original plan, and could still replace the normal model later. It would need more than the proposal, for less:

- It performs about as well as the proposal only if it is *also* adjusted for current volatility.
- It adds a random draw per path and a parameter to the job, the protocol, and the golden results.
- Applied to log returns, as the normal model is, it gives an **infinite expected loss on short positions**, because the
  average of `exp(t)` does not exist. Simulated figures would look reasonable and never settle. It must be applied to
  simple returns, with falls limited to 100%.

Its advantages are real: smaller sampling error, and losses beyond the worst day in the file. It is worth deciding on
once the backtest exists to judge it.

## Pull requests

1. **The adjusted method** in `engine`, and its row in the report.
2. **The backtest,** with published results.

## Decisions

All three were approved as recommended.

1. **Which remedy first?** *Recommended:* adjusting for current volatility. *Alternative:* the Student's t model as first
   planned, which the evidence does not support on its own.
2. **How many rows?** *Recommended:* keep all three, because each answers a different question and the example shows how
   far they can differ. *Alternative:* replace the unadjusted row, for a shorter report that would look reassuring in
   calm markets.
3. **Which method splits the risk between positions?** *Recommended:* keep the normal model, whose shares have the least
   sampling error. *Alternative:* the adjusted method, which is more realistic but noisier.
