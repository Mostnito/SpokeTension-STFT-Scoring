"""Draft: bring an app reading at t C to its 20 C value, T20 = T - k(t - 20).  3-spoke pilot, no new measurements.

    python code/temperature/to_20c.py      (standard library only; writes results/temperature/to_20c.csv)
"""
import contextlib, csv, io, math, statistics as st
with contextlib.redirect_stdout(io.StringIO()):
    from tune_temperature import P, SPOKES, HERE

A20, G20, A24, G24 = ([next(r[k] for r in P if r[0] == s and r[1] == t) for s in SPOKES] for t, k in ((20, 2), (20, 3), (24, 2), (24, 3)))

def k_parts(d=2.0, L=263., R=311., A=160., Es=200e3, als=11.5e-6, Er=69e3, alr=23.1e-6, n=20):
    """kgf per C of rim warming, and per C of spoke warming (mm, MPa); k is their difference."""
    a = math.pi * d * d / 4; kr, ks = 2 * math.pi * Er * A / R, n * Es * a / L
    c = Es * a / 9.80665 * kr / (kr + ks); return c * alr, c * als
def k_of(**p): r, s = k_parts(**p); return r - s
K = k_of(); mae = lambda e: st.mean(map(abs, e)); left = lambda k: [b - 4 * k - a for a, b in zip(A20, A24)]
f = lambda e: " ".join(f"{x:+.2f}" for x in e)
print("k %.4f kgf/C; rim part %.3f, spoke part %.3f" % (K, *k_parts()))

rows = [[s, *(f"{x:.2f}" for x in (a, b, b - 4 * K, b - a, b - 4 * K - a, g))] for s, a, b, g in zip(SPOKES, A20, A24, G20)]
head = ["spoke", "app_20C", "app_24C", "app_24C_converted", "gap_before", "gap_after", "gauge_20C"]
with open(HERE / "to_20c.csv", "w", newline="", encoding="utf-8-sig") as fh: w = csv.writer(fh); w.writerow(head); w.writerows(rows)
print(head); [print(r) for r in rows]; print("vs app 20 C, MAE before %.2f after %.2f" % (mae(left(0)), mae(left(K))))

print("\nagainst the gauge at 20 C")
for name, e in {"app 20 C as read": [a - g for a, g in zip(A20, G20)], "app 24 C as read": [b - g for b, g in zip(A24, G20)],
    "app 24 C converted": [b - 4 * K - g for b, g in zip(A24, G20)],
    "app 24 C + spoke offset, not converted": [b + g - a - g for a, b, g in zip(A20, A24, G20)],
    "app 24 C converted + spoke offset": [b - 4 * K + g - a - g for a, b, g in zip(A20, A24, G20)],
    "app 24 C converted x spoke ratio": [(b - 4 * K) * g / a - g for a, b, g in zip(A20, A24, G20)],
    "gauge 24 C as read": [h - g for h, g in zip(G24, G20)], "gauge 24 C converted": [h - 4 * K - g for h, g in zip(G24, G20)]}.items(): print(f"{name:40} MAE {mae(e):.2f}  {f(e)}")

print("\nk sensitivity: k, MAE vs app 20 C, gaps")
for name, p in {"base": {}, "rim area 100": dict(A=100), "rim area 130": dict(A=130), "rim area 200": dict(A=200), "rim area 250": dict(A=250), "rim radius 295": dict(R=295), "rim radius 325": dict(R=325),
    "spoke 1.8 mm": dict(d=1.8), "stainless spoke": dict(Es=193e3, als=17.3e-6), "steel rim": dict(Er=200e3, alr=11.5e-6), "rim does not give": dict(A=1e9)}.items(): k = k_of(**p); print(f"{name:20} {k:+.3f}  {mae(left(k)):.2f}  {f(left(k))}")
for name, r, s in (("rim 1 C warmer than spoke", 5, 4), ("rim 1 C cooler than spoke", 3, 4)): a, b = k_parts(); d = a * r - b * s; print(f"{name}: change {d:+.2f} kgf instead of {4 * K:+.2f}, MAE {mae(left(d / 4)):.2f}")

print("\nk the readings imply (per spoke, mean, 95 % interval, 3 spokes)")
for name, lo, hi in (("app", A20, A24), ("gauge", G20, G24)):
    v = [(b - a) / 4 for a, b in zip(lo, hi)]; m, sd = st.mean(v), st.stdev(v); h = 4.303 * sd / 3 ** .5; print(f"{name}: {f(v)}  mean {m:.2f}  {m - h:+.2f} to {m + h:+.2f}  SD {sd:.2f}")
    for n, t in ((3, 4.303), (6, 2.571), (12, 2.201), (20, 2.093)): print(f"   {n} spokes: +/-{t * sd / n ** .5:.2f}")
assert abs(4 * K - 2.448) < .001 and round(mae(left(K)), 2) == 1.16     # earlier report's theory; hand calculation
