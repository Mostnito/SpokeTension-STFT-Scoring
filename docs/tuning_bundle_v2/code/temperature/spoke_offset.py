"""Spoke offset (A1) and other ways to bring the app closer to the gauge at 24 C. See TEMPERATURE_REPORT.md.

    python code/temperature/spoke_offset.py      (standard library only; writes results/temperature/spoke_offset.csv)

error = estimate - gauge at 24 C, order FL-01 FR-02 FR-04.  "Earlier day" = gauge 17 Dec, app recordings 10-11 Dec, three-app test 23 Dec.
"""
import contextlib, csv, io, itertools, statistics as st
with contextlib.redirect_stdout(io.StringIO()):
    from to_20c import A20, G20, A24, G24, K, SPOKES, HERE
from tune_temperature import R7, ROOT

dec = {r["spoke"]: r for r in csv.DictReader(open(R7 / "per_spoke.csv", encoding="utf-8-sig"))}
AD, GD = ([float(dec[s][k]) for s in SPOKES] for k in ("T_sound_kgf", "T_gauge_AB_avg_kgf"))
A3 = {}
for r in csv.DictReader(open(ROOT / "data/three_apps.csv", encoding="utf-8")):
    if r["app"] == "Our app": A3.setdefault(r["spoke"], []).append(float(r["tension_kgf"]))
A3 = [st.mean(A3[s]) for s in SPOKES]
N, D = range(3), 4 * K; mae = lambda e: st.mean(map(abs, e)); f = lambda e: " ".join(f"{x:+.2f}" for x in e); out = []
def add(name, needs, est24, est20=None):
    e = [est24[i] - G24[i] for i in N]; e2 = [est20[i] - G20[i] for i in N] if est20 else None
    out.append([name, needs, f"{mae(e):.2f}", f(e), sum(abs(e[i]) < abs(A24[i] - G24[i]) for i in N), f"{mae(e2):.2f}" if e2 else "used for tuning", f"{100 * mae(e) / st.mean(G24):.1f}", f"{100 * mae([x / g for x, g in zip(e, G24)]):.1f}"]); return e
off = lambda T, a, g: [T[i] + g[i] - a[i] for i in N]; mul = lambda T, a, g: [T[i] * g[i] / a[i] for i in N]

add("0 app as it is", "nothing", A24, A20)
print("gap app - gauge per occasion:", "10-17 Dec", f([a - g for a, g in zip(AD, GD)]), "| 23 Dec", f([a - g for a, g in zip(A3, GD)]), "| pilot 20 C", f([a - g for a, g in zip(A20, G20)]), "| pilot 24 C", f([a - g for a, g in zip(A24, G24)]))
# A one calibration per spoke
add("A1 spoke offset, same day 20 C", "gauge once per spoke", off(A24, A20, G20)); add("A2 spoke ratio (effective length), same day 20 C", "gauge once per spoke", mul(A24, A20, G20))
add("A3 spoke offset, earlier day", "gauge once per spoke", off(A24, AD, GD), off(A20, AD, GD)); add("A4 spoke ratio, earlier day", "gauge once per spoke", mul(A24, AD, GD), mul(A20, AD, GD))
add("A5 spoke offset, 23 Dec app", "gauge once per spoke", off(A24, A3, GD), off(A20, A3, GD))
AP = [(10 * a + 5 * b) / 15 for a, b in zip(AD, A3)]; add("A6 spoke offset, 10 + 5 earlier plucks", "gauge once per spoke", off(A24, AP, GD), off(A20, AP, GD))
# B no app at 24 C: gauge at 20 C + theory
add("B0 old gauge reading kept, no app", "gauge once per spoke", G20); add("B1 gauge 20 C + theory, no app", "gauge once per spoke + rim data", [g + D for g in G20]); add("B2 gauge earlier day + theory, no app", "gauge once per spoke + rim data", [g + D for g in GD])
# C blend: gauge at 20 C + w * rise seen by the app + (1-w) * rise from theory
blend = lambda w, a, g, T=A24: [g[i] + w * (T[i] - a[i]) + (1 - w) * D for i in N]
for w in (.25, .5, .75): add(f"C blend w={w}, same day", "gauge once per spoke + rim data", blend(w, A20, G20))
add("C blend w=0.5, earlier day", "gauge once per spoke + rim data", blend(.5, AD, GD))
def best(ix): x = [A24[i] - A20[i] - D for i in ix]; y = [G24[i] - G20[i] - D for i in ix]; return min(1, max(0, sum(a * b for a, b in zip(x, y)) / sum(a * a for a in x)))
ws = [best([j for j in N if j != i]) for i in N]; add("C blend, w learned on the other 2 spokes (kept in 0-1)", "gauge once per spoke + rim data", [blend(ws[i], A20, G20)[i] for i in N]); print("w learned:", [round(w, 2) for w in ws], "all 3:", round(best(N), 2))
# D one reference spoke read with the gauge at 24 C, its gap used on the other two
for r in N: e = [A24[i] + G24[r] - A24[r] - G24[i] for i in N if i != r]; out.append([f"D reference spoke {SPOKES[r]}", "gauge on one spoke each time", f"{mae(e):.2f}", f(e) + " (other two)", "-", "-", "-", "-"]); print("D", SPOKES[r], "untuned on the same two: %.2f" % mae([A24[i] - G24[i] for i in N if i != r]))
with open(HERE / "spoke_offset.csv", "w", newline="", encoding="utf-8-sig") as fh: w = csv.writer(fh); w.writerow(["method", "needs", "MAE_24C", "errors_24C", "spokes_better_of_3", "MAE_20C", "MAE_24C_pct_of_mean_gauge", "MAPE_24C_pct"]); w.writerows(out)
for r in out: print(" | ".join(map(str, r)))
# is it really the spoke's own gap that helps?  give the gaps to the wrong spokes
for n, a, g in (("same day", A20, G20), ("earlier day", AD, GD)):
    gap = [g[i] - a[i] for i in N]; print("gaps shuffled,", n, sorted((round(mae([A24[i] + gap[p[i]] - G24[i] for i in N]), 2), p) for p in itertools.permutations(N)))
print("effective length mm: pilot 20 C", [round(263 * (g / a) ** .5, 1) for a, g in zip(A20, G20)], "| earlier", [round(263 * (g / a) ** .5, 1) for a, g in zip(AD, GD)], "| pilot 24 C", [round(263 * (g / a) ** .5, 1) for a, g in zip(A24, G24)])
assert (out[0][2], out[0][6], out[1][2], out[1][6]) == ("3.43", "4.4", "1.56", "2.0")     # numbers in TEMPERATURE_REPORT.md
