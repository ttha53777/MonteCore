# Backtest

How often would each method have been wrong? This makes an estimate on each day of a long history, using only the days
before it, and compares it with the loss that followed.

## Results

At 99% confidence, a loss should exceed value at risk **1.00%** of the time. When it does, dividing it by the expected
shortfall should give **1.00** on average. More than that means losses were worse than estimated.

| Method | Portfolio | Estimates | Loss exceeded value at risk | Loss / expected shortfall on those days | In 2008 | Most in a year |
|---|---|---:|---:|---:|---:|---:|
| Past price changes | All 10 industries | 24,360 | 1.36% | 1.04 | 27 | 27 (2008) |
| Past price changes | Long 5, short 5 | 24,360 | 1.30% | 1.03 | 21 | 21 (2008) |
| Past price changes | Technology only | 24,360 | 1.30% | 1.03 | 28 | 28 (2008) |
| Past price changes at current volatility | All 10 industries | 24,360 | 1.01% | 1.02 | 3 | 8 (2007) |
| Past price changes at current volatility | Long 5, short 5 | 24,360 | 0.91% | 1.00 | 2 | 10 (1941) |
| Past price changes at current volatility | Technology only | 24,360 | 1.07% | 1.02 | 5 | 7 (2024) |
| Normal model | All 10 industries | 24,360 | 1.85% | 1.32 | 33 | 33 (2008) |
| Normal model | Long 5, short 5 | 24,360 | 1.68% | 1.17 | 21 | 21 (2008) |
| Normal model | Technology only | 24,360 | 1.72% | 1.24 | 30 | 30 (2008) |
| Normal model, over 10 days | All 10 industries | 2,436 | 2.18% | 1.25 | 4 | 4 (1970) |
| Normal model, over 10 days | Long 5, short 5 | 2,436 | 1.77% | 1.15 | 1 | 3 (1973) |
| Normal model, over 10 days | Technology only | 2,436 | 1.72% | 1.17 | 5 | 5 (2008) |

- **Past price changes at current volatility were the most accurate for the next day,** and the only method that did not
  fail repeatedly in 2008, when 2 or 3 days should have exceeded value at risk.
- **The normal model was exceeded nearly twice as often as it should be,** by losses 17% to 32% larger than it estimated.
- **Over 10 days the normal model was no better.** The other two methods only look one day ahead.

## How it works

- **Data:** daily returns of 10 US industry portfolios, from 31 March 1933 to 30 October 2026, in the file that
  [Kenneth French's data library](https://mba.tuck.dartmouth.edu/pages/faculty/ken.french/data_library.html) built from
  the October 2026 CRSP database. A newer file adds days and may revise old ones.
- **Portfolios:** 100 in each industry; 1,000 in technology; and 200 in each of five industries against -200 in the other
  five, taken alternately.
- **Estimates:** each uses the 1,000 daily changes before it, with the engine's own code. The normal model uses 100,000
  paths.
- **No overlap:** each loss over 10 days begins where the last one ended, so there are a tenth as many. Those rates are
  less certain: the standard error is about 0.2 percentage points, against 0.06 for one day. Both assume that days are
  independent, and are too small if they are not.

**Limits.** These are share portfolios in one country, without options. A method that did well here can still fail
elsewhere, or in a crisis unlike those since 1933.

## Run it

The data is copyrighted, so it is not included. Download "10 Industry Portfolios [Daily]" as CSV from the library, unzip
it, and run:

```sh
./gradlew :backtest:run --args="10_Industry_Portfolios_Daily.csv"
```

It took about 9 minutes on an Apple M1.
