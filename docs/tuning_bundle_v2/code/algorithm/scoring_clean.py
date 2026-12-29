# /// script
# requires-python = "==3.11.*"
# dependencies = ["matplotlib==3.11.2", "numpy==2.2.6"]
# ///
"""
Spoke tension from a pluck sound, front wheel, with the tone SCORING of 02/scoring.py.
A clean, self-contained rewrite of the run that gave 2.15 % (07/results/scoring_check/scoring_check.py).
Nothing is learned here: the 7 weights are the stored front weights of 02/scoring.py.

Run from CollectDatqAnalysis/ (needs ffmpeg on PATH):
    uv run --no-project --with numpy --with matplotlib python 07/results/scoring_clean/scoring_clean.py

Pipeline, one clip at a time:
    1. audio in        decode the mp3 to mono 44.1 kHz
    2. pluck           find the sharpest jump in loudness
    3. candidates      STFT after the pluck, keep the 6 strongest peaks, follow each one over up to 8 frames
    4. score + pick    7 features per candidate x stored weights -> highest score, then the half-pitch check
then per spoke:
    5. spoke tone      drop outlier clips, take the median frequency of the rest
    6. tension         string model, L = 26.3 cm:  T = 6.9578e-4 * f^2  (kgf)
    7. vs gauge        gauge = team curve of the mean of the 6 dial readings (3 side A + 3 side B), no offset
The gauge is used ONLY in step 7, never to choose a tone.

Writes next to this file: per_clip.csv, per_spoke.csv, summary.csv, sound_vs_gauge.png
"""
import csv, subprocess, sys
from pathlib import Path
import numpy as np

HERE = Path(__file__).resolve().parent
DATA = HERE.parents[1]                       # folder 07: data/clips.csv, data/gauge.csv, audio/front/*.mp3

# ---------------------------------------------------------------- settings (all as in 02/scoring.py and 07/reproduce/stft.py)
FS = 44100                                   # sample rate after decoding, Hz
G = 9.80665                                  # N per kgf

# pluck detector (07/reproduce/stft.py, the "current" one)
BLOCK = 256                                  # loudness measured in blocks of 256 samples (~5.8 ms)
JUMP = 2.0                                   # a pluck = a block at least 2x louder than the loudest of the 4 blocks before it

# STFT
SKIP_MS = 40                                 # skip 40 ms after the pluck (finger click)
FRAME, HOP, NFFT = 4096, 1024, 16384         # 93 ms frames, 23 ms step, zero-padded FFT (2.7 Hz bins)
MAX_FRAMES = 8                               # follow a tone for at most 8 frames (~40-295 ms after the pluck)
N_TONES = 6                                  # candidates per clip
TRACK = 0.015                                # a tone may move at most 1.5 % between frames
# Pitch range searched: 30-200 kgf converted with the OLD front length of 02 (27 cm, 2 mm steel spoke).
# Kept as it was so the result is the same; it works out to about 202-522 Hz.
def string_hz(kgf, L=0.27, d=0.002, rho=7850.0): return np.sqrt(kgf * G / (np.pi * rho)) / (d * L)
F_LO, F_HI = string_hz(30), string_hz(200)

# score
LATE_MS = 150                                # "late loudness" is measured 150 ms after the pluck
MEASURE = 8192                               # samples used for the double-pitch and late loudness spectra
WEIGHTS = np.array([1.29, .76, 1.61, .11, .17, -.06, -.50])   # stored front weights of 02/scoring.py
FEATURES = ("loudness", "double-pitch loudness", "late loudness", "decay", "pitch variation", "pitch", "pitch squared")
HALF_PCT = 3.0                               # half-pitch check: a tone within 3 % of half the chosen pitch ...
HALF_DB = 0.0                                # ... that is at least as loud (0 dB) replaces the chosen tone

# tension
K_STRING = 6.9578e-4                         # kgf/Hz^2 = pi * 7850 * (0.002 m)^2 * (0.263 m)^2 / 9.80665
BEND = 2.2855                                # kgf, bending stiffness term (simply supported), only used by the outlier rule
def gauge_kgf(mm): return 24.9188 * mm**2 - 82.7259 * mm + 98.8178   # team gauge curve, meant for 50-150 kgf


# ---------------------------------------------------------------- 1. audio in
def decode(path):
    """mp3 -> mono float samples in [-1, 1) at 44.1 kHz, with ffmpeg."""
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", str(path), "-ac", "1", "-ar", str(FS), "-f", "s16le", "-"],
                         check=True, stdout=subprocess.PIPE).stdout
    return np.frombuffer(raw, "<i2") / 32768


# ---------------------------------------------------------------- 2. pluck
def find_pluck(x):
    """Sample where the loudness jumps most sharply (and the block is not near-silent). None if no jump of at least 2x."""
    n = len(x) // BLOCK
    if n < 5: return None
    rms = np.sqrt((x[: n * BLOCK].reshape(n, BLOCK) ** 2).mean(1))
    floor = max(.0005, 3 * np.median(rms))                       # ignore blocks quieter than 3x the typical level
    best_ratio, best_block = 0, 0
    for i in range(4, n):
        if rms[i] < floor: continue
        ratio = rms[i] / (rms[i - 4:i].max() + 1e-4)
        if ratio > best_ratio: best_ratio, best_block = ratio, i
    return best_block * BLOCK if best_ratio >= JUMP else None


# ---------------------------------------------------------------- 3. candidate tones (STFT peaks)
def spectrum(seg, nfft):
    """Magnitude spectrum of one Hann-windowed segment."""
    return np.abs(np.fft.rfft((seg - seg.mean()) * np.hanning(len(seg)), nfft))[: nfft // 2]


def is_peak(m, k): return 0 < k < len(m) - 1 and m[k] > m[k - 1] and m[k] >= m[k + 1]


def peak_hz(m, k):
    """Peak position between bins: parabola through the 3 bins around k, on a log scale."""
    a, b, c = np.log(m[k - 1:k + 2] + 1e-20); den = a - 2 * b + c
    shift = np.clip(.5 * (a - c) / den, -.5, .5) if abs(den) >= 1e-12 else 0
    return (k + shift) * FS / NFFT


def find_candidates(x, pluck):
    """Up to 6 tones. Each: hz (median over frames), mag (mean peak height), var (pitch spread), decay (dB/s)."""
    start = pluck + int(SKIP_MS / 1000 * FS)
    n = min(MAX_FRAMES, (len(x) - start - FRAME) // HOP + 1)
    if n < 4: return []                                          # clip too short after the pluck
    frames = [spectrum(x[start + j * HOP:][:FRAME], NFFT) for j in range(n)]
    first = frames[0]
    lo, hi = max(2, int(F_LO * NFFT / FS)), min(NFFT // 2 - 3, int(np.ceil(F_HI * NFFT / FS)))
    seeds = sorted((k for k in range(lo, hi + 1) if is_peak(first, k)), key=lambda k: -first[k])[:N_TONES]   # 6 strongest peaks of the first frame
    out = []
    for seed in seeds:
        hz, amp, t = [peak_hz(first, seed)], [first[seed]], [0.]
        for j in range(1, n):                                    # follow the tone: highest bin within +-1.5 % of its last pitch
            m = frames[j]
            a, b = int(hz[-1] * (1 - TRACK) * NFFT / FS), int(np.ceil(hz[-1] * (1 + TRACK) * NFFT / FS))
            k = a + int(m[a:b + 1].argmax())
            if is_peak(m, k): hz.append(peak_hz(m, k)); amp.append(m[k]); t.append(j * HOP / FS)
        db = 20 * np.log10(np.array(amp) + 1e-12)
        out.append({"hz": float(np.median(hz)), "mag": float(np.mean(amp)), "var": float(np.std(hz) / np.mean(hz)),
                    "decay": float(np.polyfit(t, db, 1)[0]) if len(t) > 1 else 0.})   # slope of level over time, dB/s
    return out


# ---------------------------------------------------------------- 4. score each candidate and pick one
def features(x, pluck, cands):
    """Table of 7 features (one row per candidate), in the order of FEATURES. Also returns hz and loudness (dB, 0 = loudest)."""
    nfft = 4 * MEASURE
    def spec_at(ms):                                             # spectrum of 8192 samples starting ms after the pluck
        s = np.zeros(MEASURE); seg = x[pluck + int(ms / 1000 * FS):][:MEASURE]; s[:len(seg)] = seg
        return np.abs(np.fft.rfft(s * np.hanning(MEASURE), nfft)) + 1e-9
    def level(S, f):                                             # loudest bin within +-1.5 % of f, dB
        return 20 * np.log10(S[int(f * .985 / FS * nfft):int(f * 1.015 / FS * nfft) + 2].max())
    hz = np.array([c["hz"] for c in cands])
    db = 20 * np.log10([c["mag"] for c in cands]); db -= db.max()
    early, late = spec_at(SKIP_MS), spec_at(LATE_MS)
    late_db = np.array([level(late, f) for f in hz])
    p = (hz - 450) / 100                                         # pitch, centred and scaled
    X = np.c_[db / 10,                                                                  # loudness
              (np.array([level(early, 2 * f) for f in hz]) - level(early, hz[db.argmax()])) / 10,   # loudness at twice the pitch
              (late_db - late_db.max()) / 10,                                           # loudness 150 ms after the pluck
              np.clip([c["decay"] for c in cands], -150, 50) / 50,                      # decay (positive = grows)
              np.clip([100 * c["var"] for c in cands], 0, 3),                           # pitch variation, %
              p, p * p]                                                                 # pitch and pitch squared
    return hz, db, X


def pick(hz, db, X):
    """Index of the chosen tone: highest score; then, if a tone sits at half that pitch (+-3 %) and is at least as loud, take it."""
    i = int((X @ WEIGHTS).argmax())
    half = [j for j in range(len(hz)) if abs(2 * hz[j] / hz[i] - 1) < HALF_PCT / 100 and db[j] >= db[i] + HALF_DB]
    return max(half, key=lambda j: db[j]) if half else i


# ---------------------------------------------------------------- 5-6. per spoke: frequency and tension
def spoke_hz(freqs):
    """Drop clips whose tension (simply supported) is far from the spoke median: more than 3 robust SD or 20 %. Median of the rest."""
    f = np.array(freqs); t = K_STRING * f**2 - BEND; m = np.median(t)
    keep = abs(t - m) <= max(3 * 1.4826 * np.median(abs(t - m)), .2 * m)
    return float(np.median(f[keep])), int(keep.sum())


# ---------------------------------------------------------------- run
def read(p):
    with open(p, encoding="utf-8-sig") as fh: return list(csv.DictReader(fh))


def write(name, head, rows):
    with open(HERE / name, "w", newline="", encoding="utf-8") as fh: w = csv.writer(fh); w.writerow(head); w.writerows(rows)


def main():
    gauge = {r["spoke"]: gauge_kgf(np.mean([float(r[k]) for k in ("A1", "A2", "A3", "B1", "B2", "B3")]) / 100)   # dial reads 0.01 mm
             for r in read(DATA / "data/gauge.csv") if r["wheel"] == "front"}
    picks, clip_rows = {}, []
    for r in read(DATA / "data/clips.csv"):
        if r["wheel"] != "front": continue
        x = decode(DATA / r["file"]); pluck = find_pluck(x)
        cands = find_candidates(x, pluck) if pluck is not None else []
        if not cands: print("no tone:", r["spoke"], r["clip"]); continue
        hz, db, X = features(x, pluck, cands); i = pick(hz, db, X)
        picks.setdefault(r["spoke"], []).append(hz[i])
        clip_rows.append((r["spoke"], r["clip"], f"{pluck / FS:.3f}", f"{hz[i]:.2f}", f"{db[i]:.1f}", f"{hz[int(db.argmax())]:.2f}",
                          " ".join(f"{h:.1f}" for h in hz), " ".join(f"{s:.2f}" for s in X @ WEIGHTS)))
    names = sorted(picks); rows = []
    for n in names:
        f, used = spoke_hz(picks[n]); T = K_STRING * f**2; g = gauge[n]
        rows.append((n, len(picks[n]), used, round(f, 2), round(T, 2), round(g, 2), round(T - g, 2), round(100 * (T / g - 1), 2)))
    err = np.array([r[-1] for r in rows]); mean_err, mae = abs(err).mean(), np.mean([abs(r[-2]) for r in rows])
    write("per_clip.csv", ["spoke", "clip", "pluck_s", "picked_Hz", "picked_level_dB", "loudest_Hz", "candidates_Hz", "candidate_scores"], clip_rows)
    write("per_spoke.csv", ["spoke", "clips", "clips_used", "f_Hz", "T_sound_kgf", "T_gauge_AB_avg_kgf", "diff_kgf", "error_pct"], rows)
    write("summary.csv", ["spokes", "mean_abs_error_pct", "MAE_kgf", "max_abs_error_pct"], [(len(rows), f"{mean_err:.2f}", f"{mae:.2f}", f"{abs(err).max():.2f}")])
    plot(rows, mean_err)
    for r in rows: print(*r, sep="\t")
    print(f"\nmean |error| = {mean_err:.2f} %   MAE = {mae:.2f} kgf   ({len(rows)} spokes)")
    return {r[0]: r[3] for r in rows}, mean_err


def plot(rows, mean_err):
    import matplotlib; matplotlib.use("Agg"); import matplotlib.pyplot as plt
    g, T = np.array([r[5] for r in rows]), np.array([r[4] for r in rows])
    fig, ax = plt.subplots(figsize=(6.5, 6))
    lim = [min(g.min(), T.min()) - 5, max(g.max(), T.max()) + 5]
    ax.plot(lim, lim, color="#999", lw=1, label="sound = gauge")
    for side, color in (("FL", "#2a6fdb"), ("FR", "#e07b00")):
        k = [i for i, r in enumerate(rows) if r[0].startswith(side)]
        ax.scatter(g[k], T[k], s=36, color=color, edgecolor="white", lw=1, label=side, zorder=3)
    for r in rows:
        if abs(r[-1]) > 4: ax.annotate(f"{r[0]} {r[-1]:+.1f}%", (r[5], r[4]), xytext=(6, -4), textcoords="offset points", fontsize=8)
    ax.set(xlim=lim, ylim=lim, xlabel="Gauge, A-B average (kgf)", ylabel="Sound, string model L = 26.3 cm (kgf)",
           title=f"Front wheel: scoring vs gauge (mean |error| {mean_err:.2f} %)")
    ax.grid(color="#eee"); ax.legend(frameon=False); fig.tight_layout(); fig.savefig(HERE / "sound_vs_gauge.png", dpi=150)


if __name__ == "__main__":
    hz, e = main()
    # self-check: same result as 07/results/scoring_check (2.15 %, and the four tones that matter)
    expect = {"FR-04": 254.90, "FR-09": 328.06, "FR-03": 328.00, "FL-08": 333.14}
    ok = round(e, 2) == 2.15 and all(abs(hz[n] - v) < .05 for n, v in expect.items())
    print("check vs scoring_check (2.15 %, FR-04 254.90, FR-09 328.06, FR-03 328.00, FL-08 333.14):", "OK" if ok else "DIFFERENT")
    sys.exit(0 if ok else 1)
