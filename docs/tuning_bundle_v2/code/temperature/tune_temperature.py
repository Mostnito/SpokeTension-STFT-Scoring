"""Can a temperature correction bring the app closer to the gauge?  Pilot data: 3 front spokes at nominal 20 and 24 C.

    python code/temperature/tune_temperature.py        (standard library only; run code/evaluate.py first)

Reads data/temperature_test.csv and results/per_spoke.csv. Writes results/temperature/summary.csv and per_reading.csv.
"""
import csv, math, statistics as st
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]; HERE = ROOT / "results/temperature"; R7 = ROOT / "results"; HERE.mkdir(parents=True, exist_ok=True)
DATA = {20: {}, 24: {}}                                              # {temp: {spoke: (side A, side B, app)}}
for r in csv.DictReader(open(ROOT / "data/temperature_test.csv", encoding="utf-8-sig")):
    DATA[int(r["temp_c"])][r["spoke"]] = tuple([float(r[k + str(i) + u]) for i in (1, 2, 3)] for k, u in (("A", ""), ("B", ""), ("app", "_kgf")))
gauge = lambda x: 24.9188 * x * x - 82.7259 * x + 98.8178            # team curve, x in mm
P = [(s, t, st.mean(app), gauge((st.mean(A) + st.mean(B)) / 200)) for t, d in DATA.items() for s, (A, B, app) in d.items()]   # spoke, C, app, gauge
SPOKES = sorted({p[0] for p in P}); ALPHA = 11.5e-6                  # steel, 1/C


def lsq(X, y):
    """Least squares by the normal equations (1 or 2 columns)."""
    if len(X[0]) == 1: return [sum(a[0] * b for a, b in zip(X, y)) / sum(a[0] ** 2 for a in X)]
    a, b, d = (sum(r[i] * r[j] for r in X) for i, j in ((0, 0), (0, 1), (1, 1))); u, v = (sum(r[i] * q for r, q in zip(X, y)) for i in (0, 1)); D = a * d - b * b
    return [(d * u - b * v) / D, (a * v - b * u) / D]


# name: (formula, columns of the added correction as a function of app value T and dt = C - 20)
M = {"0 none": ("T", None),
     "1 thermal length (physics)": ("T*(1+alpha*dt)", None),
     "2 temperature slope": ("T + c*dt", lambda T, dt: [dt]),
     "3 offset": ("T + b", lambda T, dt: [1]),
     "4 scale": ("T*(1+a)", lambda T, dt: [T]),
     "5 offset + slope": ("T + b + c*dt", lambda T, dt: [1, dt]),
     "6 scale + slope": ("T*(1 + a + c*dt)", lambda T, dt: [T, T * dt])}


def fit(name, rows): return lsq([M[name][1](T, t - 20) for _, t, T, _ in rows], [g - T for *_, T, g in rows]) if M[name][1] else []


def use(name, w, T, t):
    if name[0] == "1": return T * (1 + ALPHA * (t - 20))
    return T + sum(a * b for a, b in zip(w, M[name][1](T, t - 20))) if w else T


def score(pred, rows):
    e = [q - r[3] for q, r in zip(pred, rows)]
    return st.mean(map(abs, e)), math.sqrt(st.mean(x * x for x in e)), 100 * st.mean(abs(x) / r[3] for x, r in zip(e, rows))


out, det = [], []
def add(name, formula, test, w, pred):
    out.append([name, formula, test, " ".join(f"{v:+.5f}" for v in w), *(f"{v:.2f}" for v in score(pred, P)), *(f"{score([q for q, r in zip(pred, P) if r[1] == t], [r for r in P if r[1] == t])[0]:.2f}" for t in (20, 24))])
    det.extend([name, test, r[0], r[1], f"{r[2]:.2f}", f"{q:.2f}", f"{r[3]:.2f}", f"{q - r[3]:+.2f}"] for q, r in zip(pred, P))


for n, (f, cols) in M.items():
    w = fit(n, P); add(n, f, "same data" if cols else "nothing tuned", w, [use(n, w, r[2], r[1]) for r in P])
    if cols:
        ws = {s: fit(n, [r for r in P if r[0] != s]) for s in SPOKES}
        add(n, f, "leave one spoke out", [], [use(n, ws[r[0]], r[2], r[1]) for r in P])
# scale / offset tuned on the 17 OTHER spokes of the December set (19-20 C), tested on the pilot
D = [(r["spoke"], 20, float(r["T_sound_kgf"]), float(r["T_gauge_AB_avg_kgf"])) for r in csv.DictReader(open(R7 / "per_spoke.csv", encoding="utf-8-sig")) if r["spoke"] not in SPOKES]
assert len(D) == 17
for n in ("3 offset", "4 scale"): w = fit(n, D); add(n, M[n][0], "tuned on 17 other spokes", w, [use(n, w, r[2], r[1]) for r in P])

for f, head, rows in (("summary.csv", ["method", "formula", "test", "parameters", "MAE_kgf", "RMSE_kgf", "MAPE_pct", "MAE_20C", "MAE_24C"], out), ("per_reading.csv", ["method", "test", "spoke", "temp_C", "app_kgf", "corrected_kgf", "gauge_kgf", "error_kgf"], det)):
    with open(HERE / f, "w", newline="", encoding="utf-8-sig") as fh: w = csv.writer(fh); w.writerow(head); w.writerows(rows)
for r in out: print(" | ".join(r))
v = {(s, t): (T, g) for s, t, T, g in P}; ds = [[v[s, 24][k] - v[s, 20][k] for s in SPOKES] for k in (0, 1)]; dd = [g - a for a, g in zip(*ds)]
se = st.stdev(dd) / math.sqrt(3); print("shift app %.2f gauge %.2f | gauge-app per spoke %s | mean %.2f SE %.2f t %.2f, 95%% CI %.2f to %.2f" % (st.mean(ds[0]), st.mean(ds[1]), [round(x, 2) for x in dd], st.mean(dd), se, st.mean(dd) / se, st.mean(dd) - 4.303 * se, st.mean(dd) + 4.303 * se))
# checks: raw data as in an earlier report, and the solver recovers a known correction
assert round(st.mean(ds[0]), 2) == 3.51 and round(st.mean(ds[1]), 2) == 4.06
assert all(abs(a - b) < 1e-9 for a, b in zip(fit("5 offset + slope", [(s, t, T, T + 2 + .3 * (t - 20)) for s, t, T, _ in P]), (2, .3)))
