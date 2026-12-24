"""Generates synthetic-prices.csv, which contains no real market data.

Unlike geometric Brownian motion, the prices have features that make real markets risky: occasional
extreme moves (Student's t shocks), and calm and turbulent spells (volatility that changes slowly).
The three technology assets share a common shock, so they tend to fall together.

Usage: python datasets/generate_synthetic_prices.py
"""

import random
from datetime import date, timedelta
from math import exp, sqrt
from pathlib import Path

DAYS = 1501  # gives 1,500 daily returns, or about six years
# Name, starting price, annual volatility, share of variance from the common shock.
ASSETS = [
    ("TECH_A", 150.0, 0.32, 0.8),
    ("TECH_B", 80.0, 0.38, 0.75),
    ("TECH_C", 210.0, 0.35, 0.8),
    ("BOND", 100.0, 0.05, 0.0),
]
DEGREES_OF_FREEDOM = 4


def shock(rng):
    """Returns a Student's t value scaled to have a variance of 1."""
    chi_squared = sum(rng.gauss(0, 1) ** 2 for _ in range(DEGREES_OF_FREEDOM))
    return rng.gauss(0, 1) / sqrt(chi_squared / (DEGREES_OF_FREEDOM - 2))


def main():
    rng = random.Random(20260101)
    day = date(2020, 1, 1)
    prices = [start for _, start, _, _ in ASSETS]
    log_turbulence = 0.0
    lines = ["date," + ",".join(name for name, _, _, _ in ASSETS)]
    for _ in range(DAYS):
        while day.weekday() >= 5:
            day += timedelta(days=1)
        lines.append(day.isoformat() + "," + ",".join(f"{price:.4f}" for price in prices))
        day += timedelta(days=1)

        log_turbulence = 0.97 * log_turbulence + 0.1 * rng.gauss(0, 1)
        common = shock(rng)
        for i, (_, _, volatility, shared) in enumerate(ASSETS):
            combined = sqrt(shared) * common + sqrt(1 - shared) * shock(rng)
            prices[i] *= exp(volatility / sqrt(252) * exp(log_turbulence) * combined)
    Path(__file__).with_name("synthetic-prices.csv").write_text("\n".join(lines) + "\n")


if __name__ == "__main__":
    main()
