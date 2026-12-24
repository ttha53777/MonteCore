# Design: options

**Status: approved.** Both steps are implemented. The [gate for Phase 3](#gate-result) is met only at a
precision that few uses need.

## Why add options

There are two separate reasons, and they need different kinds of option.

1. **Correct risk.** Before options, every position moved in proportion to its asset's price. An option does not,
   and approximating it that way hides losses. For a sold put, a straight-line approximation showed
   an expected shortfall of 4.86, against 7.60 when the option was repriced on every path.
2. **A workload that needs a cluster.** Distribution is only worthwhile for work that one machine cannot
   do in reasonable time.

## What needs a cluster

These costs were measured with a throwaway program on one core of an Apple M1. They are the fastest of
many samples, and the last column is calculated from them.

| Option type | Cost of one price | One option, 1 million paths |
|---|---:|---:|
| European put, closed formula | 57 ns | 0.06 s |
| American put, 1,000-step tree | 614,000 ns | 10 min |
| Worst-of-5 put, 1,000 inner paths | 156,000 ns | 2.6 min |

The American put looks like the best candidate, but it is not. In this model its price at the horizon
depends on one number, the price of its asset. It can be computed at 401 prices once, in about 0.25
seconds, and interpolated. The largest error found was 0.002 on a strike of 100. A cluster that repriced
it on every path would only be making up for a poor algorithm.

A **worst-of option** pays according to whichever of several assets has done worst. Its price depends on
all of them together, and a grid over five assets with 401 points each would have 10^13 entries. The
general method is to simulate again from each path, called nested simulation. Fifty such options would
take more than two hours on one core at 1,000 inner paths. Regression methods are faster, but they are
approximations that are themselves checked against nested simulation.

## Proposal

Two pull requests, in this order.

### 1. European options, by closed formula

This gives correct risk and settles the types. It does not need a cluster.

- `Position` becomes a sealed interface. `LinearPosition` is the original position, and `EuropeanOption` has an
  asset, a quantity, a strike, a time to expiry, an implied volatility, and whether it is a call or a put.
- Positions get their own names, because a portfolio can hold a stock and several options on it. Results
  are reported by position name, and models are still matched by asset name.
- A new `Market` type holds the current price of each asset and one risk-free rate. Prices do not belong
  to options, because two options on the same asset could then disagree.
- A loss is the value now minus the value at the horizon, with less time left to expiry. Historical
  simulation therefore needs to know how long a period is.
- Monte Carlo, historical simulation, stress tests, and contributions all support options.
- Portfolios without options must give bit-identical results to before.

### 2. Worst-of options, by nested simulation

This is the workload for Phase 3.

- The number of inner paths is part of the job, because it affects the result.
- Inner random numbers use their own stream. *Changed during implementation:* every outer path reuses the
  same inner numbers, instead of having its own. See [below](#shared-inner-random-numbers).
- Contributions replay the worst paths. That was done twice and on one thread, and is now done once and
  on several.
- **Gate for Phase 3:** measure a realistic portfolio on one machine, using all cores. Start the
  distributed work only if it takes minutes or more.

Every path still costs about the same, so a simple queue remains the right scheduler.

### Shared inner random numbers

The proposal gave each outer path its own inner random numbers. Tests against near-exact prices showed that
reusing one set is better. For a sold put on the worst of 5 assets, over 20,000 outer paths, the typical
error in expected shortfall was:

| Inner paths | Own numbers | Shared numbers |
|---:|---:|---:|
| 100 | 11.6% | 4.7% |
| 1,000 | 1.3% | 1.4% |
| 10,000 | 0.3% | 0.2% |

The figures are root mean square errors over 20 seeds, or 3 for the last row. At 1,000 inner paths the two
are equally accurate, but shared numbers cost about a quarter as much, because they are generated only once.
With 100 inner paths, separate noise on every path also overstated the tail. A loss is a difference between
two prices, and shared numbers give both prices similar errors, which mostly cancel.

The cost is that the error no longer averages out over outer paths, and results do not show it. Running again
with another pricing seed does.

### Gate result

The test portfolio has 50 sold puts on the worst of 5 assets, and 20 linear positions. It ran with 1,000
inner paths and 8 threads on an Apple M1 laptop that was busy with other work, so the times are upper
estimates.

| Outer paths | Standard error of expected shortfall | Time |
|---:|---:|---:|
| 20,000 | 1.2% | about 5 s |
| 1,000,000 | 0.18% | 194 s |

Changing the pricing seed moved expected shortfall by about 0.2% (one standard deviation).

One machine is therefore enough for ordinary use of this portfolio. It takes minutes only at a precision
finer than the model deserves, or for books many times larger. The estimate in the table at the top was 2.6
minutes per option on one core. Shared numbers and a faster pricing loop reduced that to roughly 10 seconds.

## Validation

- Prices match published examples, high-precision values, and put-call parity.
- For one European option, the loss moves in one direction with the asset price. Exact value at risk is
  therefore the option repriced at a quantile of the asset price, which gives a closed-form test.
- A worst-of option on one asset must match the closed formula for a European option.

## Known limitations

- **Implied volatility stays constant in simulations.** In real markets it usually rises when prices fall.
  In a rough test where volatility rose by one point for each 1% fall, expected shortfall for the sold put
  was 26% higher. This understates risk for option sellers, and reports must say so.
- Options that expire before the horizon are rejected, because the price on the expiry date is not simulated.
- There is one interest rate for all maturities, and no dividends.
- Prices found by simulation have an error that the reported standard errors do not include.
- Correlations used for pricing stay constant, in stress tests too. They usually rise in a crisis, which
  affects worst-of options directly.

## Decisions

All three were approved as written.

1. **Expensive workload:** worst-of options by nested simulation. *Alternative:* American options, which
   are more familiar but do not need a cluster.
2. **Volatility changes:** let stress tests change volatility from the first pull request, and keep it
   constant in simulations for now. *Alternative:* simulate volatility as well, which is more realistic
   but needs a new model and much more validation.
3. **Concentration:** measure an option by the amount of its asset that it currently behaves like (its delta
   times quantity times price). *Alternative:* use its market value, which makes a cheap option with a large
   exposure look harmless.
