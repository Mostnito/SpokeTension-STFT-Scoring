"""Recordings -> data/candidates.csv (how that table was made). NEEDS THE AUDIO, which is not in this bundle, and ffmpeg.

    python code/algorithm/extract_candidates.py [folder that holds audio/front/*.mp3]
"""
import csv, sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import scoring_clean as SC

ROOT = Path(__file__).resolve().parents[2]; AUDIO = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT
HEAD = ["spoke", "clip", "candidate", "pluck_s", "hz", "level_db", "hz_spread", "decay_db_per_s", "x1_loudness", "x2_double_pitch_loudness", "x3_late_loudness", "x4_decay", "x5_pitch_variation", "x6_pitch", "x7_pitch_squared"]

def one(r):
    x = SC.decode(AUDIO / r["file"]); p = SC.find_pluck(x); c = SC.find_candidates(x, p) if p is not None else []
    if not c: return []
    hz, db, X = SC.features(x, p, c)
    return [[r["spoke"], r["clip"], j + 1, f"{p / SC.FS:.3f}", *(f"{v:.10g}" for v in (hz[j], db[j], c[j]["var"], c[j]["decay"], *X[j]))] for j in range(len(c))]

if __name__ == "__main__":
    with ThreadPoolExecutor(6) as ex: rows = [q for rs in ex.map(one, SC.read(ROOT / "data/clips.csv")) for q in rs]
    with open(ROOT / "data/candidates.csv", "w", newline="", encoding="utf-8") as fh: w = csv.writer(fh); w.writerow(HEAD); w.writerows(rows)
    print(len(rows), "candidates from", len({(r[0], r[1]) for r in rows}), "recordings")
