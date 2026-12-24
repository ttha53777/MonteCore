"""Independent source of the expected values in WorstOfPricerTest.

The engine simulates these prices. This script integrates them instead, which is possible because the
correlations are chosen to come from one common factor: correlation[i][j] = loadings[i] * loadings[j].
Given that factor the assets are independent, so the distribution of the worst one is an integral over
the factor alone. Ordinary floating point is enough, because the tests allow for simulation error.

Usage: python worst_of_values.py
"""

from math import erfc, exp, log, pi, sqrt


def cdf(x):
    return erfc(-x / sqrt(2)) / 2


def integrate(function, low, high, steps):
    """Simpson's rule."""
    width = (high - low) / steps
    total = function(low) + function(high)
    total += sum((4 if i % 2 else 2) * function(low + i * width) for i in range(1, steps))
    return total * width / 3


def moments(kind, performances, strike, years, volatilities, loadings, rate, steps=400):
    """Returns the option's value, and the standard deviation of its discounted payoff."""
    assets = [
        (log(p) + (rate - v * v / 2) * years, v * sqrt(years), a)
        for p, v, a in zip(performances, volatilities, loadings)
    ]

    def all_above(log_level):
        def given(factor):
            product = exp(-factor * factor / 2) / sqrt(2 * pi)
            for mean, deviation, a in assets:
                product *= cdf((a * factor - (log_level - mean) / deviation) / sqrt(1 - a * a))
            return product

        return integrate(given, -9, 9, 200)

    spread = 9 * max(deviation for _, deviation, _ in assets)
    if kind == "PUT":
        low, high = log(strike) - spread, log(strike)
        chances = lambda y: 1 - all_above(y)
    else:
        low, high = log(strike), log(strike) + spread
        chances = all_above
    # The integrals of P(payoff > x) and of 2 x P(payoff > x), written over the log of performance.
    first = integrate(lambda y: chances(y) * exp(y), low, high, steps)
    second = integrate(lambda y: 2 * abs(exp(y) - strike) * chances(y) * exp(y), low, high, steps)
    discount = exp(-rate * years)
    return discount * first, discount * sqrt(second - first**2)


def main():
    cases = {
        "five assets": (
            "PUT", [1, 0.95, 1.1, 1, 0.9], 0.9, 0.5,
            [0.2, 0.25, 0.3, 0.35, 0.4], [0.9, 0.8, 0.7, 0.6, 0.5], 0.02,
        ),
        "two assets": ("CALL", [1.05, 1.1], 1, 1, [0.2, 0.3], [0.8, 0.5], 0.03),
    }
    for name, (kind, performances, *rest) in cases.items():
        price, deviation = moments(kind, performances, *rest)
        finer, _ = moments(kind, performances, *rest, steps=800)
        print(f"{name}: value {price:.9f}, with twice the steps {finer:.9f}, payoff deviation {deviation:.6f}")
        for i, performance in enumerate(performances):
            step = 1e-3
            down, up = (
                moments(kind, performances[:i] + [performance * (1 + h)] + performances[i + 1 :], *rest)[0]
                for h in (-step, step)
            )
            print(f"  exposure to asset {i}: {(up - down) / (2 * step):.6f}")


if __name__ == "__main__":
    main()
