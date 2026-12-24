"""Independent check of the expected result in SyntheticDatasetTest, using exact fractions until the end.

Usage: python historical_result.py
"""

import csv
from fractions import Fraction
from math import ceil, floor, sqrt
from pathlib import Path

POSITIONS = {"BOND": 40_000, "TECH_A": 25_000, "TECH_C": -10_000}
CONFIDENCE = Fraction(99, 100)


def main():
    path = Path(__file__).parents[4] / "datasets" / "synthetic-prices.csv"
    with path.open() as file:
        rows = list(csv.DictReader(file))
    outcomes = []
    for before, after in zip(rows, rows[1:]):
        outcomes.append(
            [-value * (Fraction(after[a]) / Fraction(before[a]) - 1) for a, value in POSITIONS.items()]
        )
    outcomes.sort(key=sum, reverse=True)
    losses = [sum(outcome) for outcome in outcomes]

    tail = len(outcomes) * (1 - CONFIDENCE)
    assert tail.denominator == 1
    tail = int(tail)
    margin = 1.959963984540054 * sqrt(tail * CONFIDENCE)
    print("outcomes            ", len(outcomes), "of which beyond VaR", tail)
    print("value at risk       ", float(losses[tail]))
    print("  interval          ", float(losses[ceil(tail + margin)]), float(losses[floor(tail - margin) - 1]))
    print("expected shortfall  ", float(sum(losses[:tail]) / tail))
    for i, asset in enumerate(POSITIONS):
        print("contribution", asset, float(sum(outcome[i] for outcome in outcomes[:tail]) / tail))


if __name__ == "__main__":
    main()
