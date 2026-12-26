"""Independent check of the result at current volatility in SyntheticDatasetTest.

Usage: python current_volatility_result.py
"""

import csv
from datetime import date
from math import ceil, exp, floor, log, sqrt
from pathlib import Path

POSITIONS = {"BOND": 40_000, "TECH_A": 25_000, "TECH_C": -10_000}
TAIL_FRACTION = 0.01
WARMUP = 50
NEXT_DATES = (date(2025, 10, 2), date(2025, 10, 6))  # One day later, and after a break.


def adjusted_returns(prices, dates):
    logs = [log(b / a) for a, b in zip(prices, prices[1:])]
    long = [(b - a).days > 1 for a, b in zip(dates, dates[1:])]  # The last is for the next date.
    long_squares = [x * x for x, is_long in zip(logs, long) if is_long]
    short_squares = [x * x for x, is_long in zip(logs, long) if not is_long]
    ratio = (sum(long_squares) / len(long_squares)) / (sum(short_squares) / len(short_squares))
    factors = [max(1, ratio) if is_long else 1 for is_long in long]
    squares = [x * x / factor for x, factor in zip(logs, factors)]
    lowest = 0.01 * sum(squares) / len(squares)

    def variance_before(day):
        """Weights every earlier day directly, instead of updating one estimate day by day."""
        start = sum(squares[:WARMUP]) / WARMUP
        recent = sum(0.06 * 0.94 ** (day - 1 - i) * squares[i] for i in range(WARMUP, day))
        return factors[day] * max(lowest, 0.94 ** (day - WARMUP) * start + recent)

    now = variance_before(len(logs))
    return [exp(logs[i] * sqrt(now / variance_before(i))) - 1 for i in range(WARMUP, len(logs))]


def report(next_date):
    print("next date           ", next_date)
    path = Path(__file__).parents[4] / "datasets" / "synthetic-prices.csv"
    with path.open() as file:
        rows = list(csv.DictReader(file))
    dates = [date.fromisoformat(row["date"]) for row in rows] + [next_date]
    returns = [adjusted_returns([float(row[a]) for row in rows], dates) for a in POSITIONS]
    outcomes = [[-v * r for v, r in zip(POSITIONS.values(), day)] for day in zip(*returns)]
    outcomes.sort(key=sum, reverse=True)
    losses = [sum(outcome) for outcome in outcomes]

    tail = len(outcomes) * TAIL_FRACTION
    whole = floor(tail)
    margin = 1.959963984540054 * sqrt(tail * (1 - TAIL_FRACTION))
    print("outcomes            ", len(outcomes), "of which beyond VaR", tail)
    print("value at risk       ", losses[whole])
    print("  interval          ", losses[ceil(tail + margin)], losses[floor(tail - margin) - 1])

    def mean(ordered):
        return (sum(ordered[:whole]) + (tail - whole) * ordered[whole]) / tail

    print("expected shortfall  ", mean(losses))
    for i, asset in enumerate(POSITIONS):
        print("contribution", asset, mean([outcome[i] for outcome in outcomes]))


if __name__ == "__main__":
    for next_date in NEXT_DATES:
        report(next_date)
