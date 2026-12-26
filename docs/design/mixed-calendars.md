# Design: portfolios that mix shares and crypto

**Status: proposed.** The first two [pull requests](#pull-requests) are ready. The engine's own backtest
[confirms the failure after breaks, and the correction](../backtest.md#weekends-and-holidays). Nothing else is
implemented.

## The problem

MonteCore does not care what an asset is, so a price file with columns for shares, Bitcoin, and Ether already works. But
its [backtest](../backtest.md) covers shares only, and crypto differs in two ways that matter: its prices move several
times as much, and **it trades when share markets are closed**.

Tested on real prices, the first difference turned out not to be a problem. The second is, and it affects shares too.
This proposes to correct the method for weekends first, using shares alone. Crypto then tests the corrected method on a
harder market. Replaying real crashes comes last.

## Evidence

These are first results, from throwaway programs in Python. As a check, they gave the same rates as the published
backtest for technology shares: 1.30%, 1.07%, and 1.72% for its three one-day methods. The engine's own backtest should
confirm the rest before anyone relies on it.

Each estimate uses the 1,000 price changes before it. Losses should exceed 99% value at risk on **1.00%** of days. On
those days, the loss divided by expected shortfall should average **1.00**. The normal model is approximated by a
formula, not simulated. Prices of Bitcoin and Ether end in May 2026.

### The method for current volatility works on crypto

| Portfolio | Estimates | Past price changes | At current volatility | Normal model |
|---|---:|---:|---:|---:|
| 90% shares, 5% Bitcoin, 5% Ether | 1,709 | 1.46%, 1.08 | **1.11%, 0.93** | 1.93%, 1.53 |
| 50% shares, 25% Bitcoin, 25% Ether | 1,709 | 0.94%, 1.02 | **1.05%, 1.00** | 1.05%, 1.36 |
| Bitcoin, every calendar day | 3,890 | 0.77%, 1.00 | **0.98%, 1.01** | 1.59%, 1.14 |
| Ether, every calendar day | 2,941 | 0.78%, 1.00 | **1.16%, 1.00** | 1.26%, 1.14 |

- Nothing was tuned for crypto. With 613 or 1,500 changes instead of 1,000, or a decay of 0.97, the mixed portfolios
  still gave 0.99% to 1.17%.
- **A correct rate can hide a wrong loss.** For the second portfolio the normal model was exceeded as often as it should
  be, by losses 36% larger than it estimated.
- The standard error of a rate is about 0.24 percentage points for 1,709 estimates, and 0.16 to 0.18 for the last two
  rows, if days are independent. These results are less certain than those for shares, at 0.06.

### But it fails after weekends

The overall rate looks right only because two errors cancel. In a file with one row per trading day, Monday's change
covers three days. The method expects it to be like any other, so it estimates too little before a weekend and too much
before other days. This splits the estimates by whether the next price was one day later, or more:

| Portfolio | Next day | After a break | Next day, corrected | After a break, corrected |
|---|---:|---:|---:|---:|
| Bitcoin | 0.67% | **2.42%** | 0.82% | 1.08% |
| Ether | 0.60% | **3.23%** | 0.82% | 1.34% |
| 90% shares, 5% Bitcoin, 5% Ether | 0.75% | **2.42%** | 0.97% | 1.08% |
| 50% shares, 25% Bitcoin, 25% Ether | 0.67% | **2.42%** | 1.12% | 1.34% |

Only 372 estimates came before a break, so those rates have a standard error of about 0.5 points. These portfolios also
overlap, so they are not four separate confirmations. **The 93 years of shares are the stronger evidence,** with 5,257
breaks and a standard error of 0.14. They played no part in choosing the correction:

| Portfolio | Next day | After a break | Next day, corrected | After a break, corrected |
|---|---:|---:|---:|---:|
| All 10 industries* | 0.77% | **1.96%** | 0.98% | 1.29% |
| Technology only | 0.89% | **1.73%** | 1.04% | 1.35% |
| Long 5, short 5 | 0.88% | 1.03% | 1.02% | 0.70% |

\* Treated as one asset, which makes little difference: the engine's own backtest gives 0.76% and 1.92%, uncorrected.

The correction helps the first two, though they are still exceeded slightly too often after breaks. It overcorrects the
third, which had no problem there. Overall rates barely change: 1.05%, 1.10%, and 0.95%.

### Dates that do not match hide the correlation

Since 2020, daily changes in shares and Bitcoin have had a correlation of **0.39**. With Bitcoin's dates moved by one
day, it is **-0.02**. Nothing in the file looks wrong, and the portfolio appears better diversified than it is.

This is an easy mistake. Crypto has no closing time, and sources differ on whether a day's price is from its start or
its end.

## Proposal

### 1. Correct for breaks between prices

This changes `VolatilityAdjustment`, and so only the row "Past price changes at current volatility". For each asset:

1. Call a price change a **break** if its two dates are more than one day apart.
2. `k` is the mean squared log return over breaks, divided by the mean over other changes. It is at least 1, and exactly
   1 if there are fewer than 50 of either.
3. Divide the squared return of each break by `k` before it updates the variance, and multiply the variance expected for
   a break by `k`. Otherwise the method is unchanged.

The estimate then depends on whether the **next** change is a break, so the engine must be told the next date. The
command-line tool takes the next day of the week that is usual in the file. It does not know about public
holidays, so the estimate before one is still too low, as it is today.

- **Results change for existing users,** including the example in the README. On a Friday the figure is usually higher,
  and on other days usually lower. The release notes must say so.
- A file with a price for every calendar day has no breaks, so its results stay bit-identical.
- The report says when an estimate covers a weekend, because Friday's figure will differ from Thursday's.
- The other two rows do not change. They describe an average day, and the report should not suggest otherwise.

### 2. Count the days in a year from the file

The tool assumes 252 days in a year. For holdings this cancels out. For options it does not: in a file with 365 prices a
year, one day would use up 1/252 of a year. The tool will use 365 if the file has weekend prices throughout, and 252
otherwise. `--days` then means rows of the file, and the report names them "calendar days" or "trading days".

### 3. Replay a real crash

A scenario can name two dates in the price file instead of listing changes:

```json
{"name": "March 2020", "from": "2020-03-11", "to": "2020-03-12"}
```

Every asset in the portfolio then moves as it did between those closes. Nobody has to guess how far shares would fall
along with Bitcoin, because the file says. Some useful examples, with shares as the average of the 10 industries:

| Closing prices | Shares | Bitcoin | Ether |
|---|---:|---:|---:|
| 11 to 12 March 2020 | -9.8% | -37.5% | -43.2% |
| 4 May to 17 June 2022, the collapse of Terra | -13.6% | -48.4% | -63.0% |
| 4 to 9 November 2022, the collapse of FTX | -2.0% | -25.5% | -33.5% |

- Both dates must be in the file, and a scenario has either dates or `changes`, not both. Errors say which is wrong.
- `volatilityChange` can still be given. The file has no implied volatilities, so it is not replayed, and stays 0 if
  left out.
- `PriceHistory` gets a method that returns the changes between two dates. `StressScenario` stays as it is.
- This works for any asset. No market data or list of crashes is built in.

### 4. Explain how to prepare a mixed file

The README will say: use one row per share trading day, take crypto prices as near to the share market's close as
possible, and check what time a source's dates refer to. **Do not fill weekends with Friday's share prices.** That
invents days without risk.

## Testing it

- Corrected returns equal those from an independent Python program, as existing reference tests do.
- A file without breaks gives bit-identical results to before.
- Replaying two dates gives the same loss as typing in the changes between them.
- **The backtest gains the mixed portfolios,** Bitcoin and Ether every day, and a column for estimates before a break.
  The reader downloads the crypto prices too. [Coin Metrics](https://github.com/coinmetrics/data) publishes them for
  non-commercial use, so they are not included here.

**The correction is kept only if** the engine's own backtest confirms it on shares: the rate after breaks gets closer to
1.00% for all 10 industries and for technology, and no overall rate moves further from 1.00% by more than 0.1 points. The
mixed portfolios are then a second test. If their rates after breaks do not improve, the correction is reconsidered.

## What it does not solve

- **More than one day ahead.** No method tested on shares was good over 10 days, and nothing here changes that.
- **Little history.** Ether's prices start in August 2015. There have been few crypto crashes, and the next
  may not resemble them.
- **Losses that are not price changes,** such as a failed exchange, a stablecoin losing its peg in minutes, or a forced
  sale of a position held with borrowed money.
- **Implied volatility** is still changed by the same amount for every option in a scenario. That suits a portfolio with
  options on both shares and Bitcoin poorly.

## Not included

- **Live prices, exchanges, and wallets.** The tool never connects to the internet.
- **A model made for crypto,** with jumps or heavier tails. The existing method is already close to the target, so there
  is no evidence that one is needed.
- **Correlations that change over time.** They do: between shares and Bitcoin, the correlation was between -0.11 and 0.06
  in each year from 2016 to 2019, and from 0.16 to 0.59 in each year since. But the method reuses whole days, which
  keeps the way assets fell together, and the mixed portfolios came out close to the target.

## Pull requests

1. **Measure the failure after breaks** with the engine's own backtest, on the 93 years of shares. If the engine does not
   show it, stop here.
2. **Correct for breaks,** with the backtest's results before and after. Release 0.2.0 follows, so that users see figures
   at current volatility change once, not twice.
3. **The backtest on mixed portfolios,** as a second test of the corrected method.
4. **Days in a year, replayed scenarios,** and the README's advice and example.

Each is useful if the next never happens.

## Decisions

1. **Correct for breaks, or only warn?** *Recommended:* correct, because the error is large, the change is small, and it
   also helps shares. *Alternative:* print a warning before weekends, which leaves every existing result unchanged but
   knowingly reports too little.
2. **Which break is next?** *Recommended:* infer weekends from the file, and document that holidays are missed.
   *Alternative:* an option for the next trading date, which is exact but easy to forget.
3. **Built-in crashes?** *Recommended:* no, only dates in the user's file. *Alternative:* a list of famous crashes, which
   needs no history but works only for the assets on it.
