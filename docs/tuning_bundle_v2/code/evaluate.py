"""Score the current method against the gauge (needs numpy).

    python code/evaluate.py

Starts from data/candidates.csv, so no audio is needed. Change WEIGHTS, pick() or the tension formula here to try an idea.
Writes results/per_recording.csv, per_spoke.csv and metrics.csv.
"""
import math, statistics as st, sys
from pathlib import Path
import numpy as np
sys.path[:0] = [str(Path(__file__).resolve().parent / "algorithm")]
import scoring_clean as SC
from average import read, write, gauge, temperature, three_apps

XCOLS = ["x1_loudness", "x2_double_pitch_loudness", "x3_late_loudness", "x4_decay", "x5_pitch_variation", "x6_pitch", "x7_pitch_squared"]

def recordings():
    """[(spoke, clip, hz, level dB, features)], one entry per usable recording."""
    g = {}
    for r in read("data/candidates.csv"): g.setdefault((r["spoke"], r["clip"]), []).append(r)
    return [(s, c, np.array([float(r["hz"]) for r in q]), np.array([float(r["level_db"]) for r in q]), np.array([[float(r[k]) for k in XCOLS] for r in q])) for (s, c), q in g.items()]

def metrics(err, ref):
    """MAE, RMSE (kgf), MAPE (%), bias (kgf)"""
    return st.mean(map(abs, err)), math.sqrt(st.mean(e * e for e in err)), 100 * st.mean(abs(e) / r for e, r in zip(err, ref)), st.mean(err)

string = lambda f: SC.K_STRING * f ** 2; supported = lambda f: SC.K_STRING * f ** 2 - SC.BEND
def spokes(recs, choose, model):
    """{spoke: (recordings, used, Hz, sound tension)}; choose(hz, db, X) gives the index of the picked tone."""
    f = {}
    for s, _, hz, db, X in recs: f.setdefault(s, []).append(hz[choose(hz, db, X)])
    out = {}
    for s in sorted(f): h, used = SC.spoke_hz(f[s]); out[s] = (len(f[s]), used, h, model(h))
    return out

if __name__ == "__main__":
    R, G, rows = recordings(), gauge(), []
    def add(name, n, err, ref): m = metrics(err, ref); rows.append([name, n, *(f"{v:.2f}" for v in m)]); return m
    def front(name, choose, model): S = spokes(R, choose, model); return S, add(name, len(S), [S[s][3] - G[s] for s in S], [G[s] for s in S])
    S, main = front("front wheel: scoring, stored weights, string model", SC.pick, string)
    _, loud = front("front wheel: loudest tone only, string model", lambda hz, db, X: int(db.argmax()), string)
    front("front wheel: scoring, stored weights, simply supported model", SC.pick, supported)
    A = three_apps(); names = sorted({s for _, s in A})
    apps = [add(f"three apps: {a}", 3, [st.mean(A[a, s]) - G[s] for s in names], [G[s] for s in names]) for a in dict.fromkeys(a for a, _ in A)]
    T = temperature(); temp = [add(f"temperature test: app vs gauge at {t} C", 3, [r[2] - r[4] for r in T if r[1] == t], [r[4] for r in T if r[1] == t]) for t in (20, 24)]
    write("results/metrics.csv", ["test", "spokes", "MAE_kgf", "RMSE_kgf", "MAPE_pct", "bias_kgf"], rows)
    write("results/per_spoke.csv", ["spoke", "clips", "clips_used", "f_Hz", "T_sound_kgf", "T_gauge_AB_avg_kgf", "diff_kgf", "error_pct"],
          [[s, n, u, *(f"{v:.2f}" for v in (f, t, G[s], t - G[s], 100 * (t / G[s] - 1)))] for s, (n, u, f, t) in S.items()])
    write("results/per_recording.csv", ["spoke", "clip", "picked_Hz", "loudest_Hz", "T_sound_kgf"], [[s, c, f"{hz[SC.pick(hz, db, X)]:.2f}", f"{hz[db.argmax()]:.2f}", f"{string(hz[SC.pick(hz, db, X)]):.2f}"] for s, c, hz, db, X in R])
    for r in rows: print(" | ".join(map(str, r)))
    # the numbers the unchanged bundle gives; expected to fail once you change the method
    got = [round(v, 2) for m in (main[:3], loud[:3], *(a[:3] for a in apps), *(t[:2] for t in temp)) for v in m]
    want = [1.53, 1.89, 2.15, 2.09, 3.05, 3.19, 1.34, 1.48, 1.95, 7.79, 9.85, 9.19, 10.01, 10.47, 15.97, 1.92, 2.34, 3.43, 3.90]
    print("same as the current results:", "yes" if np.allclose(got, want, atol=.0101) else f"NO {got}")
