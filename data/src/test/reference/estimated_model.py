"""Independent check of the estimated model in SyntheticDatasetTest, using 40-digit decimals.

Usage: python estimated_model.py
"""

import csv
from decimal import Decimal, getcontext
from pathlib import Path

getcontext().prec = 40
PERIODS_PER_YEAR = 252


def main():
    path = Path(__file__).parents[4] / "datasets" / "synthetic-prices.csv"
    with path.open() as file:
        rows = list(csv.DictReader(file))
    assets = [name for name in rows[0] if name != "date"]
    logs = {a: [Decimal(row[a]).ln() for row in rows] for a in assets}
    returns = {a: [y - x for x, y in zip(v, v[1:])] for a, v in logs.items()}
    n = len(rows) - 1

    def covariance(a, b):
        products = sum(x * y for x, y in zip(returns[a], returns[b]))
        return (products - sum(returns[a]) * sum(returns[b]) / n) / (n - 1)

    for i, a in enumerate(assets):
        print(a, "volatility ", float((covariance(a, a) * PERIODS_PER_YEAR).sqrt()))
        for b in assets[:i]:
            value = covariance(a, b) / (covariance(a, a) * covariance(b, b)).sqrt()
            print("  correlation with", b, float(value))


if __name__ == "__main__":
    main()
