"""Run everything in order and refill results/.    python code/run_all.py"""
import subprocess, sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
for f in ("average.py", "evaluate.py", "loso.py", "temperature/tune_temperature.py", "temperature/hypotheses.py", "temperature/to_20c.py", "temperature/spoke_offset.py"):
    print(f"\n===== {f}", flush=True); subprocess.run([sys.executable, str(HERE / f)], check=True)
