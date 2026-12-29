"""Raw readings -> averages (standard library only).

    python code/average.py

data/gauge.csv, data/temperature_test.csv, data/three_apps.csv -> results/avg_gauge.csv, avg_temperature.csv, avg_three_apps.csv
Gauge: the 6 dial readings (3 side A + 3 side B) are averaged in mm, then converted once with the team curve.
"""
import csv, statistics as st
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]; DIAL = ("A1", "A2", "A3", "B1", "B2", "B3")
gauge_kgf = lambda mm: 24.9188 * mm * mm - 82.7259 * mm + 98.8178          # team gauge curve, meant for 50-150 kgf

def read(p):
    with open(ROOT / p, encoding="utf-8-sig") as fh: return list(csv.DictReader(fh))

def write(p, head, rows):
    (ROOT / p).parent.mkdir(parents=True, exist_ok=True)
    with open(ROOT / p, "w", newline="", encoding="utf-8") as fh: w = csv.writer(fh); w.writerow(head); w.writerows(rows)

def dial(r):
    """Mean dial reading in mm: side A, side B, both. The dial reads 0.01 mm."""
    v = [float(r[k]) / 100 for k in DIAL]; return st.mean(v[:3]), st.mean(v[3:]), st.mean(v)

def gauge(): return {r["spoke"]: gauge_kgf(dial(r)[2]) for r in read("data/gauge.csv")}

def temperature():
    """[(spoke, temp C, app mean, app SD, gauge)]"""
    out = []
    for r in read("data/temperature_test.csv"): a = [float(r[f"app{i}_kgf"]) for i in (1, 2, 3)]; out.append((r["spoke"], int(r["temp_c"]), st.mean(a), st.stdev(a), gauge_kgf(dial(r)[2])))
    return out

def three_apps():
    """{(app, spoke): the 5 readings}"""
    out = {}
    for r in read("data/three_apps.csv"): out.setdefault((r["app"], r["spoke"]), []).append(float(r["tension_kgf"]))
    return out

if __name__ == "__main__":
    write("results/avg_gauge.csv", ["spoke", "A_mm", "B_mm", "AB_mm", "gauge_kgf"], [[r["spoke"], *(f"{x:.4f}" for x in dial(r)), f"{gauge_kgf(dial(r)[2]):.2f}"] for r in read("data/gauge.csv")])
    write("results/avg_temperature.csv", ["spoke", "temp_c", "app_mean_kgf", "app_sd_kgf", "gauge_kgf"], [[s, t, *(f"{x:.2f}" for x in v)] for s, t, *v in temperature()])
    write("results/avg_three_apps.csv", ["app", "spoke", "mean_kgf", "sd_kgf"], [[*k, f"{st.mean(v):.2f}", f"{st.stdev(v):.2f}"] for k, v in three_apps().items()])
    print("averages written to results/avg_*.csv")
