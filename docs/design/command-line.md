# Design: command-line tool

**Status: approved.** Both [steps](#proposal) are implemented. The [README](../../README.md#measure-a-portfolio)
describes the tool as it is.

## What this is for

Today, measuring a portfolio means writing a Java program. This tool should let someone with a list of holdings and
a file of prices see their risk without writing any code. It adds no new calculations.

It should answer three questions:

1. How much could I lose?
2. Which positions cause it, and is that where my money is?
3. What would a particular crash cost me?

## Example

This is the first version. The [README](../../README.md#measure-a-portfolio) shows the current one.

```sh
montecore risk portfolio.json --prices prices.csv
```

```text
Portfolio on 2025-10-01, from 1,500 daily price changes since 2020-01-01

Loss over 1 day, at 99% confidence        Value at risk    Expected shortfall
  Past price changes                              6,104         9,448 ± 1,594
  Normal model fitted to the same prices          6,007         6,873 ± 12
  The model understates extreme losses. Neither method can foresee a crash worse than it was given.

Position             Value    Share of expected shortfall (model)
  TECH_A            30,597     26%
  TECH_B            30,251     30%
  TECH_C            30,979     28%
  BOND              30,832      0%
  TECH_A_PUT        -1,979     15%
  Total            120,680    100%

Scenario                                           Loss
  Tech -30%, volatility up 20 points             37,348
```

These figures are real. They come from a throwaway program that called the engine with the portfolio below and the
dataset in this repository. The bond is a quarter of the money and almost none of the risk, while the sold put is worth
little and carries 15% of it.

## Input

### Prices

The CSV file that [`PriceCsv`](../../data/src/main/java/io/github/ttha53777/montecore/data/PriceCsv.java) already
reads, with one row per trading day. It supplies three things: past changes, the model's volatilities and
correlations, and current prices, which are those in the last row. Nobody has to supply a correlation matrix.

### Portfolio

One JSON file:

```json
{
  "riskFreeRate": 0.03,
  "positions": [
    {"type": "holding", "asset": "TECH_A", "quantity": 200},
    {"type": "holding", "asset": "TECH_B", "quantity": 190},
    {"type": "holding", "asset": "TECH_C", "quantity": 75},
    {"type": "holding", "asset": "BOND", "quantity": 400},
    {
      "type": "european-option",
      "name": "TECH_A_PUT",
      "asset": "TECH_A",
      "option": "put",
      "quantity": -300,
      "strike": 145,
      "expiry": "2025-12-19",
      "impliedVolatility": 0.38
    }
  ],
  "scenarios": [
    {
      "name": "Tech -30%, volatility up 20 points",
      "changes": {"TECH_A": -0.3, "TECH_B": -0.3, "TECH_C": -0.3},
      "volatilityChange": 0.2
    }
  ]
}
```

- **Holdings are quantities, not values,** because that is what a brokerage statement lists. The last price turns them
  into values. Negative quantities are short positions.
- **Options have an expiry date.** Time to expiry is counted in calendar days from the last date in the price file, over
  365. It never uses today's date, which would make the same files give a different answer tomorrow.
- **An option's quantity is in units of the asset,** so 3 contracts of 100 shares are 300.
- `riskFreeRate` is required if there are options. `scenarios` is optional, and `name` defaults to the asset.
- `worst-of-option` takes a notional, a strike, an expiry, its underlyings with reference prices and implied
  volatilities, and their correlations.

## Options

| Option | Default | Meaning |
|---|---:|---|
| `--prices <file>` | required | Past prices |
| `--confidence <fraction>` | 0.99 | Confidence level |
| `--days <number>` | 1 | Trading days to look ahead, with 252 in a year |
| `--paths <number>` | 1,000,000 | Simulated outcomes |
| `--pricing-paths <number>` | 10,000 | Simulated paths for each price of a worst-of option |
| `--price-every-path` | off | Added later: do not [skip](tail-screening.md) paths that seem not to matter |
| `--seed <number>` | 1 | Selects the random numbers |
| `--json` | off | Prints every figure at full precision, for other programs |

`montecore --help` and `montecore --version` also work. There is one command for now. Naming it `risk` leaves room for
others.

## Behaviour that needs care

- **Short price histories.** At 99% confidence, the engine refuses to measure past price changes from fewer than 563
  daily changes, which is over two years. It needs 223 at 97.5% and 110 at 95%. The tool then prints the model's result,
  and says why the other is missing and how many changes it needs. It never quietly lowers the confidence level.
- **More than one day.** Past price changes are measured over one day only. With `--days 10` that row says so,
  because multiplying it by the square root of 10 would assume the normal distribution that it exists to avoid.
- **Errors that ± leaves out.** It covers sampling only. The report says so when there are too few prices to know the
  model's volatilities within 5%, and when worst-of options are priced by simulation.
- **Prices that are not daily.** Weekly prices would make volatility more than twice too high, so the tool refuses
  dates that are more than 3 days apart on average.
- **Mistakes in the file.** An unknown or repeated field is an error, because ignoring a misspelled
  `volatilityChange` would hide a loss. Messages name the file, the position, and what to do:

  ```text
  portfolio.json: position 5 (TECH_A_PUT): expiry 2025-09-19 is not after the last price, 2025-10-01
  ```

- **Exit status.** 0 for success, 2 for a mistake in the input, and 1 for anything unexpected. Results go to standard
  output and problems to standard error.
- **Most listed stock options are not European.** Those in the United States can usually be exercised early, and the
  engine cannot value that. The documentation must say so, and the type is called `european-option` so that nobody
  chooses it unaware.
- **Reproducibility.** `--json` includes the version, the seed, and every setting. The same files and version must print
  the same text on x86-64 and ARM64.

## Structure

A new module, `cli`, depends on `engine` and `data`. Neither knows about it. It parses files, calls the engine, and
formats results. If a calculation turns out to be missing, it belongs in `engine`.

It needs one new dependency, [Jackson](https://github.com/FasterXML/jackson), because Java has no JSON parser. It can
reject repeated fields and report line numbers. The few options are parsed by hand.

## Testing

- The example above runs in CI on both architectures, and its whole output is compared with a committed file.
- `--json` figures equal those from calling the engine directly, to the last bit.
- Every mistake that the tool can explain has a test for its message.
- A price file with too few days, `--days 10`, and a portfolio without options or scenarios.

## Not included

- **Running on a cluster.** One machine handles these portfolios in seconds.
- **Downloading prices.** It would need a data provider and its terms of use.
- **Several currencies, and cash.** Prices must all be in the portfolio's currency. Cash has no risk here, so leaving it
  out changes no loss, only the shares of value.
- **Heavier-tailed models.** These should come next, and would add a row to the first table.

## Proposal

Two pull requests, in this order:

1. **The `cli` module,** with the example as files that can be run, and a README that starts with it.
2. **A first release, 0.1.0,** with a zip file to download from GitHub.

## Decisions

All three were approved as recommended.

1. **Input format.** *Recommended:* one JSON file for positions and scenarios. *Alternative:* a CSV of positions, which
   is easier to export from a spreadsheet but fits options poorly and needs a second file for scenarios.
2. **Two methods side by side.** *Recommended:* always print both. In the example the model's expected shortfall is 27%
   lower, and showing one number would hide that. *Alternative:* choose one with an option, for a shorter report.
3. **Download.** *Recommended:* a zip file that needs Java 21 installed. *Alternative:* a package for each operating
   system that includes Java, which is easier to use but means several larger builds to test. It can follow if people ask.
