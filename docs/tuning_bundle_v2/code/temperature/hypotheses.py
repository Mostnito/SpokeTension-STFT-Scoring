"""Why does the app differ from the gauge at 24 C?  Several hypotheses on the 3-spoke pilot. No new measurements.

    python code/temperature/hypotheses.py      (standard library only; writes results/temperature/hypotheses.csv)

MAE = app after the change vs gauge, 3 spokes at 24 C. Rim size and area are assumed values from an earlier report.
"""
import csv, math, statistics as st
import tune_temperature as TT
from tune_temperature import DATA, P, SPOKES, HERE, R7, gauge, lsq

A20, G20, A24, G24 = ({s: next(r[k] for r in P if r[0] == s and r[1] == t) for s in SPOKES} for t, k in ((20, 2), (20, 3), (24, 2), (24, 3)))
dA, dG = {s: A24[s] - A20[s] for s in SPOKES}, {s: G24[s] - G20[s] for s in SPOKES}; g, AREA = 9.80665, math.pi * .001 ** 2
mae = lambda pred: st.mean(abs(pred[s] - G24[s]) for s in SPOKES)
out = []
def add(h, what, kind, pred): out.append((h, what, kind, f"{mae(A24):.2f}", f"{mae(pred):.2f}", " ".join(f"{pred[s] - G24[s]:+.2f}" for s in SPOKES)))
def fitted(h, what, cols, rows=P):
    """Correction tuned on rows; same data, and leave one spoke out when rows is the pilot."""
    def model(R): w = lsq([cols(s, T, t - 20) for s, t, T, _ in R], [q - T for *_, T, q in R]); return lambda s: A24[s] + sum(a * b for a, b in zip(w, cols(s, A24[s], 4))), w
    f, w = model(rows); tag = " ".join(f"{x:+.5f}" for x in w)
    add(h, f"{what} [{tag}]", "same data" if rows is P else "tuned on 17 other spokes", {s: f(s) for s in SPOKES})
    if rows is P: add(h, what, "leave one spoke out", {s: model([r for r in P if r[0] != s])[0](s) for s in SPOKES})

# H1 materials: tension change of a wheel whose rim and spokes both warm by dTr, dTs
def shift(dTr, dTs, Es=200e9, als=11.5e-6, Er=69e9, alr=23.1e-6):
    kr, ks = 2 * math.pi * Er * 160e-6 / .311, 20 * Es * AREA / .263; return Es * AREA * (alr * dTr - als * dTs) / g * kr / (kr + ks)
SP, RIM = {"carbon steel": (200e9, 11.5e-6), "stainless": (193e9, 17.3e-6)}, {"aluminium": (69e9, 23.1e-6), "steel": (200e9, 11.5e-6)}
print(f"measured mean shift: gauge {st.mean(dG.values()):+.2f}, app {st.mean(dA.values()):+.2f} kgf")
for sn, (Es, a) in SP.items():
    for rn, (Er, b) in RIM.items():
        d = shift(4, 4, Es, a, Er, b); print(f"H1 {sn} spoke, {rn} rim: predicted {d:+.2f} kgf"); add("H1", f"app at 20 C {d:+.2f} ({sn} spoke, {rn} rim)", "prediction, nothing tuned", {s: A20[s] + d for s in SPOKES})
# H2 true temperature
u = shift(1, 1); print("H2 equal warming needed, C: gauge mean %.1f (per spoke %s), app mean %.1f (per spoke %s)" % (st.mean(dG.values()) / u, [round(x / u, 1) for x in dG.values()], st.mean(dA.values()) / u, [round(x / u, 1) for x in dA.values()]))
r, k = shift(1, 0), -shift(0, 1); print("H2 spoke +4 C, rim needed: gauge %.1f app %.1f C | rim +4 C, spoke needed: gauge %.1f app %.1f C" % (*((st.mean(d.values()) + 4 * k) / r for d in (dG, dA)), *((4 * r - st.mean(d.values())) / k for d in (dG, dA))))
# H3 per-spoke correction from 20 C
add("H3", "add each spoke's 20 C gap", "own 20 C gauge, tested at 24 C", {s: A24[s] + G20[s] - A20[s] for s in SPOKES})
add("H3", "multiply by each spoke's 20 C ratio", "own 20 C gauge, tested at 24 C", {s: A24[s] * G20[s] / A20[s] for s in SPOKES})
c = {s: st.mean(dG[q] - dA[q] for q in SPOKES if q != s) for s in SPOKES}
add("H3+7", "20 C gap + temperature term", "own 20 C gauge + leave one spoke out", {s: A24[s] + G20[s] - A20[s] + c[s] for s in SPOKES})
# H4 tension level or side
D = TT.D; side = lambda s, T, dt: [s[1] == "L", s[1] == "R"]
fitted("H4", "offset + tension level", lambda s, T, dt: [1, T]); fitted("H4", "offset + tension level", lambda s, T, dt: [1, T], D); fitted("H4", "one offset per side", side, D)
# H5 noise and gauge drift
sd = lambda k: math.sqrt(st.mean(st.variance(v) for d in DATA.values() for m in d.values() for v in ([m[2]] if k == "app" else [[x / 100 for x in m[0]], [x / 100 for x in m[1]]])))
sg, sa = sd("gauge"), sd("app"); chi = 0
for s in SPOKES:
    x = st.mean(DATA[24][s][0] + DATA[24][s][1]) / 100; eg, ea = (2 * 24.9188 * x - 82.7259) * sg / math.sqrt(6) * math.sqrt(2), sa / math.sqrt(3) * math.sqrt(2); z = (dG[s] - dA[s]) / math.hypot(eg, ea); chi += z * z
    print(f"H5 {s}: gauge shift {dG[s]:+.2f} (SE {eg:.2f}), app shift {dA[s]:+.2f} (SE {ea:.2f}), gap {dG[s] - dA[s]:+.2f}, z {z:+.1f}")
print(f"H5 repeat SD gauge {sg:.4f} mm, app {sa:.2f} kgf | chi2 {chi:.1f} on 3 df (5 % limit 7.81)")
dial = [st.mean(DATA[24][s][0] + DATA[24][s][1]) / 100 - st.mean(DATA[20][s][0] + DATA[20][s][1]) / 100 for s in SPOKES]; print("H5 dial rise mm", [round(v, 3) for v in dial])
# H6 properties in the app formula
e = 11.5e-6 * 4; add("H6", "spoke length, thickness and density change (steel, +4 C)", "physics, nothing tuned", {s: A24[s] * (1 + e) for s in SPOKES}); print(f"H6 largest change {max(A24.values()) * e:.4f} kgf; stiffness term 2.2855 kgf changes by about {2.2855 * .0003 * 4:.4f} kgf")
# H7 anchored at 20 C
fitted("H7", "T + c(t-20)", lambda s, T, dt: [dt]); fitted("H7", "T(1 + c(t-20))", lambda s, T, dt: [T * dt])
# H8 20 C as the reference: turn a 24 C reading into its 20 C value, compare with the app's own 20 C reading
m = lambda c: st.mean(abs(A24[s] - c[s] - A20[s]) for s in SPOKES)
print("H8 app 24 C brought to 20 C vs app at 20 C, MAE: none %.2f | theory -%.2f: %.2f | mean shift of the other two: %.2f" % (m(dict.fromkeys(SPOKES, 0)), shift(4, 4), m(dict.fromkeys(SPOKES, shift(4, 4))), m({s: st.mean(dA[q] for q in SPOKES if q != s) for s in SPOKES})))
with open(HERE / "hypotheses.csv", "w", newline="", encoding="utf-8-sig") as fh: w = csv.writer(fh); w.writerow(["hypothesis", "change", "test", "MAE_24C_before", "MAE_24C_after", "errors " + " ".join(SPOKES)]); w.writerows(out)
print(); [print(" | ".join(r)) for r in out]; print("variants:", len({(r[0], r[1].split(" [")[0], r[2].startswith("tuned")) for r in out}))
assert round(mae(A24), 2) == 3.43 and round(shift(4, 4), 2) == 2.45      # same as an earlier report
