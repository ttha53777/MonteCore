"""Independent check of the result at current volatility in SyntheticDatasetTest.

Usage: python current_volatility_result.py
"""

import csv
from math import ceil, exp, floor, log, sqrt
from pathlib import Path

POSITIONS = {"BOND": 40_000, "TECH_A": 25_000, "TECH_C": -10_000}
TAIL_FRACTION = 0.01
WARMUP = 50


def adjusted_returns(prices):
    logs = [log(b / a) for a, b in zip(prices, prices[1:])]
    lowest = 0.01 * sum(x * x for x in logs) / len(logs)

    def variance_before(day):
        """Weights every earlier day directly, instead of updating one estimate day by day."""
        start = sum(x * x for x in logs[:WARMUP]) / WARMUP
        recent = sum(0.06 * 0.94 ** (day - 1 - i) * logs[i] ** 2 for i in range(WARMUP, day))
        return max(lowest, 0.94 ** (day - WARMUP) * start + recent)

    now = variance_before(len(logs))
    return [exp(logs[i] * sqrt(now / variance_before(i))) - 1 for i in range(WARMUP, len(logs))]


def main():
    path = Path(__file__).parents[4] / "datasets" / "synthetic-prices.csv"
    with path.open() as file:
        rows = list(csv.DictReader(file))
    returns = [adjusted_returns([float(row[asset]) for row in rows]) for asset in POSITIONS]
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
    main()
