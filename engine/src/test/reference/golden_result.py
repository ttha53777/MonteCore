"""Independent check of the golden result in ReproducibilityTest.

Shares no code with the engine: Philox uses Python integers, and the simulation runs at 40 digits with
mpmath. The results should agree with the golden values to at least 12 significant digits. They are not
bit-identical, because the engine rounds each step to double precision.

Usage: pip install mpmath && python golden_result.py    (takes about 30 seconds)
"""

from math import ceil, floor

from mpmath import erfinv, expm1, mp, mpf, sqrt

mp.dps = 40

SEED = 20260101
PATHS = 20_000
CONFIDENCE = mpf("0.99")
YEARS = mpf(10) / 252
VALUES = [500, -300, 200, 150, 250]
DRIFTS = [mpf(x) for x in ("0.05", "0.02", "0.08", "0.03", "0.06")]
VOLATILITIES = [mpf(x) for x in ("0.2", "0.15", "0.35", "0.1", "0.25")]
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
    lower = [[mpf(0)] * 5 for _ in ASSETS]
    for i in ASSETS:
        for j in range(i + 1):
            rest = matrix[i][j] - sum(lower[i][k] * lower[j][k] for k in range(j))
            lower[i][j] = sqrt(rest) if i == j else rest / lower[j][j]
    return lower


def normal(word):
    return sqrt(2) * erfinv(2 * (mpf(word >> 12) + 0.5) / 2**52 - 1)


def path_loss(path, lower):
    words = philox((SEED, 0), (0, path, 0, 0)) + philox((SEED, 0), (1, path, 0, 0))
    z = [normal(word) for word in words[:5]]
    loss = mpf(0)
    for i in ASSETS:
        shock = sum(lower[i][j] * z[j] for j in range(i + 1))
        mean = (DRIFTS[i] - VOLATILITIES[i] ** 2 / 2) * YEARS
        loss -= VALUES[i] * expm1(mean + VOLATILITIES[i] * sqrt(YEARS) * shock)
    return loss


def main():
    lower = cholesky(CORRELATION)
    losses = sorted((path_loss(path, lower) for path in range(PATHS)), reverse=True)

    tail_paths = 200  # 1% of 20,000
    tail = losses[:tail_paths]
    margin = mpf("1.959963984540054") * sqrt(tail_paths * CONFIDENCE)
    value_at_risk = losses[tail_paths]
    shortfall = sum(tail) / tail_paths
    variance = sum((loss - shortfall) ** 2 for loss in tail) / tail_paths
    error = sqrt((variance + CONFIDENCE * (shortfall - value_at_risk) ** 2) / tail_paths)

    print("value at risk            ", float(value_at_risk))
    print("  interval, lower end    ", float(losses[ceil(tail_paths + margin)]))
    print("  interval, upper end    ", float(losses[floor(tail_paths - margin) - 1]))
    print("expected shortfall       ", float(shortfall))
    print("  standard error         ", float(error))


if __name__ == "__main__":
    main()
