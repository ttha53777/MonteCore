"""Independent source of the expected option values in the engine's tests.

Shares no code with the engine and runs at 40 digits with mpmath.

Usage: pip install mpmath && python option_values.py
"""

from mpmath import diff, erfc, exp, log, mp, mpf, npdf, quad, sqrt

mp.dps = 40


def cdf(x):
    return erfc(-x / sqrt(2)) / 2


def value(kind, price, strike, years, volatility, rate):
    price, strike, years, volatility, rate = map(mpf, (price, strike, years, volatility, rate))
    deviation = volatility * sqrt(years)
    d1 = (log(price / strike) + (rate + volatility**2 / 2) * years) / deviation
    sign = 1 if kind == "CALL" else -1
    discounted = strike * exp(-rate * years)
    return sign * (price * cdf(sign * d1) - discounted * cdf(sign * (d1 - deviation)))


def delta(kind, price, *rest):
    """Differentiates the value, instead of using the formula that the engine uses."""
    return diff(lambda p: value(kind, p, *rest), mpf(price))


def sold_put():
    """Exact risk of 100 sold puts over 10 trading days at 99% confidence.

    The loss rises as the asset price falls, so its quantile is the loss at the price's 1% quantile.
    """
    price, years, tail = mpf(100), mpf(10) / 252, mpf("0.01")
    growth, volatility = mpf("0.05"), mpf("0.2")
    mean, deviation = (growth - volatility**2 / 2) * years, volatility * sqrt(years)
    now = value("PUT", price, 95, "0.25", "0.3", "0.02")

    def loss(z):
        later = price * exp(mean + deviation * z)
        return 100 * (value("PUT", later, 95, mpf("0.25") - years, "0.3", "0.02") - now)

    z = mp.findroot(lambda x: cdf(x) - tail, -2.33)
    print("sold put: value at risk     ", mp.nstr(loss(z), 17))
    print("sold put: density there     ", mp.nstr(npdf(z) / -diff(loss, z), 17))
    shortfall = quad(lambda x: loss(x) * npdf(x), [-30, -10, -6, -4, -3, z]) / tail
    print("sold put: expected shortfall", mp.nstr(shortfall, 17))


def main():
    for x in ("-38", "-10", "-7.1", "-7", "-3", "-1", "-0.1", "0", "0.5", "2", "7", "7.1", "9"):
        print("cdf", x, mp.nstr(cdf(mpf(x)), 17))
    for case in (
        ("42", "40", "0.5", "0.2", "0.1"),
        ("100", "100", "1", "0.2", "0.05"),
        ("80", "100", "0.25", "0.35", "0.02"),
        ("100", "100", "0.25", "0.2", "0.02"),
        ("150", "90", "2", "0.6", "-0.01"),
        ("100", "100", "0.0001", "0.3", "0.03"),
    ):
        for kind in ("CALL", "PUT"):
            print(kind, *case, mp.nstr(value(kind, *case), 17), mp.nstr(delta(kind, *case), 17))
    sold_put()


if __name__ == "__main__":
    main()
