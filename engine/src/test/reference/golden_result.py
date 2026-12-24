"""Independent check of the golden results in ReproducibilityTest.

Shares no code with the engine: Philox uses Python integers, and the simulation runs at 40 digits with
mpmath. The results should agree with the golden values to at least 12 significant digits. They are not
bit-identical, because the engine rounds each step to double precision.

Usage: pip install mpmath && python golden_result.py    (takes a few minutes)
"""

from math import ceil, floor

from mpmath import erfinv, exp, expm1, log, mp, mpf, sqrt

from option_values import value

mp.dps = 40

SEED = 20260101
PATHS = 20_000
CONFIDENCE = mpf("0.99")
YEARS = mpf(10) / 252
VALUES = [500, -300, 200, 150, 250]
DRIFTS = [mpf(x) for x in ("0.05", "0.02", "0.08", "0.03", "0.06")]
VOLATILITIES = [mpf(x) for x in ("0.2", "0.15", "0.35", "0.1", "0.25")]
RATE = "0.02"
# Kind, asset, current price, quantity, strike, years to expiry, implied volatility. The call expires at
# the end of the simulated period.
OPTIONS = [
    ("PUT", 0, 100, -5, 95, mpf("0.25"), "0.3"),
    ("CALL", 2, 50, 3, 52, YEARS, "0.4"),
]
# A sold worst-of put, priced by simulation. Its random stream is one more than its place in the portfolio.
WORST_OF_ASSETS = [0, 2, 4]
WORST_OF_PERFORMANCES = [mpf(1), mpf(1), mpf(21) / 20]
WORST_OF_VOLATILITIES = [mpf("0.3"), mpf("0.4"), mpf("0.35")]
WORST_OF_CORRELATION = [
    [mpf(1), mpf("0.5"), mpf("0.3")],
    [mpf("0.5"), mpf(1), mpf("0.4")],
    [mpf("0.3"), mpf("0.4"), mpf(1)],
]
WORST_OF_NOTIONAL = -600
WORST_OF_STRIKE = mpf("0.95")
WORST_OF_YEARS = mpf("0.25")
PRICING_PATHS = 64
WORST_OF_STREAM = 6
ASSETS = range(5)
CORRELATION = [
    [mpf(1) if i == j else mpf(1) / 2 ** (abs(i - j) + 1) for j in ASSETS] for i in ASSETS
]
MASK = (1 << 64) - 1


def philox(key, counter):
    k, x = list(key), list(counter)
    for _ in range(10):
        p0 = 0xD2E7470EE14C6C93 * x[0]
        p1 = 0xCA5A826395121157 * x[2]
        x = [(p1 >> 64) ^ x[1] ^ k[0], p1 & MASK, (p0 >> 64) ^ x[3] ^ k[1], p0 & MASK]
        k = [(k[0] + 0x9E3779B97F4A7C15) & MASK, (k[1] + 0xBB67AE8584CAA73B) & MASK]
    return x


def cholesky(matrix):
    size = len(matrix)
    lower = [[mpf(0)] * size for _ in range(size)]
    for i in range(size):
        for j in range(i + 1):
            rest = matrix[i][j] - sum(lower[i][k] * lower[j][k] for k in range(j))
            lower[i][j] = sqrt(rest) if i == j else rest / lower[j][j]
    return lower


def normal(word):
    return sqrt(2) * erfinv(2 * (mpf(word >> 12) + 0.5) / 2**52 - 1)


def option_loss(option, asset_return):
    kind, _, price, quantity, strike, years, volatility = option
    later = price * (1 + asset_return)
    if years == YEARS:
        final = max(later - strike if kind == "CALL" else strike - later, 0)
    else:
        final = value(kind, later, strike, years - YEARS, volatility, RATE)
    return quantity * (value(kind, price, strike, years, volatility, RATE) - final)


def pricing_shocks():
    lower = cholesky(WORST_OF_CORRELATION)
    shocks = []
    for path in range(PRICING_PATHS):
        z = [normal(word) for word in philox((SEED, WORST_OF_STREAM), (0, path, 0, 0))[:3]]
        shocks.append([sum(lower[i][j] * z[j] for j in range(i + 1)) for i in range(3)])
    return shocks


def worst_of_value(asset_returns, years, shocks):
    rate = mpf(RATE)
    means = [
        log(p * (1 + r)) + (rate - v * v / 2) * years
        for p, r, v in zip(WORST_OF_PERFORMANCES, asset_returns, WORST_OF_VOLATILITIES)
    ]
    deviations = [v * sqrt(years) for v in WORST_OF_VOLATILITIES]
    total = mpf(0)
    for shock in shocks:
        worst = min(m + d * z for m, d, z in zip(means, deviations, shock))
        total += max(WORST_OF_STRIKE - exp(worst), 0)
    return WORST_OF_NOTIONAL * exp(-rate * years) * total / len(shocks)


def position_losses(path, lower, shocks, worst_of_now):
    """Returns the losses of the five linear positions, followed by the European options and the worst-of put."""
    words = philox((SEED, 0), (0, path, 0, 0)) + philox((SEED, 0), (1, path, 0, 0))
    z = [normal(word) for word in words[:5]]
    returns = []
    for i in ASSETS:
        shock = sum(lower[i][j] * z[j] for j in range(i + 1))
        mean = (DRIFTS[i] - VOLATILITIES[i] ** 2 / 2) * YEARS
        returns.append(expm1(mean + VOLATILITIES[i] * sqrt(YEARS) * shock))
    return [-VALUES[i] * returns[i] for i in ASSETS] + [
        option_loss(option, returns[option[1]]) for option in OPTIONS
    ] + [
        worst_of_now
        - worst_of_value([returns[i] for i in WORST_OF_ASSETS], WORST_OF_YEARS - YEARS, shocks)
    ]


def tail_error(tail, mean, boundary):
    variance = sum((loss - mean) ** 2 for loss in tail) / len(tail)
    return sqrt((variance + CONFIDENCE * (mean - boundary) ** 2) / len(tail))


def report(title, paths):
    print(title)
    paths = sorted(paths, key=sum, reverse=True)
    losses = [sum(path) for path in paths]

    tail_paths = 200  # 1% of 20,000
    margin = mpf("1.959963984540054") * sqrt(tail_paths * CONFIDENCE)
    first = floor(tail_paths - margin) - 1  # indexes of the ends of VaR's confidence interval
    last = ceil(tail_paths + margin)
    value_at_risk = losses[tail_paths]
    shortfall = sum(losses[:tail_paths]) / tail_paths

    print("value at risk            ", float(value_at_risk))
    print("  interval, lower end    ", float(losses[last]))
    print("  interval, upper end    ", float(losses[first]))
    print("expected shortfall       ", float(shortfall))
    print("  standard error         ", float(tail_error(losses[:tail_paths], shortfall, value_at_risk)))
    for i in range(len(paths[0])):
        tail = [path[i] for path in paths[:tail_paths]]
        mean = sum(tail) / tail_paths
        boundary = sum(path[i] for path in paths[first : last + 1]) / (last + 1 - first)
        print(f"contribution of position {i}", float(mean), float(tail_error(tail, mean, boundary)))


def main():
    lower = cholesky(CORRELATION)
    shocks = pricing_shocks()
    now = worst_of_value([0, 0, 0], WORST_OF_YEARS, shocks)
    paths = [position_losses(path, lower, shocks, now) for path in range(PATHS)]
    report("without options", [path[:5] for path in paths])
    report("with European options", [path[:7] for path in paths])
    report("with a worst-of put instead", [path[:5] + path[7:] for path in paths])


if __name__ == "__main__":
    main()
