# Design: options

**Status: approved.** Step 1, European options, is implemented. Step 2, worst-of options, is not.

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
- Inner random numbers use their own stream, addressed by outer path, inner path, and draw. The generator's
  counter has room for all three, so any worker can still compute any path alone.
- Contributions are computed today by replaying the worst paths on one thread. That would take too long
  here, so the replay must be split into blocks as well.
- **Gate for Phase 3:** measure a realistic portfolio on one machine, using all cores. Start the
  distributed work only if it takes minutes or more.

Every path still costs about the same, so a simple queue remains the right scheduler.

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
- Nested simulation adds noise to every price, which tends to overstate tail losses. The effect shrinks as
  inner paths are added, and must be measured.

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
