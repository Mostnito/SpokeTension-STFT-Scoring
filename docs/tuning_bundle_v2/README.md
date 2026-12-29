# Spoke tension from sound: data and code for tuning

You pluck a spoke, and the app finds the pitch and converts it to tension (kgf). A dial gauge gives the reference tension.
This bundle holds the readings as tables, the algorithm, the averaging code and the evaluation code. It has no audio.

## The task

Find a way to bring the app closer to the gauge when the temperature changes.
In the trial at a nominal 20 and 24 °C, the mean absolute error (MAE) of the app against the gauge was 1.92 kgf at 20 °C and 3.43 kgf at 24 °C.

| Spoke | Gauge 20 °C | Gauge 24 °C | App 20 °C | App 24 °C | App − gauge, 20 °C | App − gauge, 24 °C |
|---|---|---|---|---|---|---|
| FL-01 | 88.37 | 93.56 | 85.13 | 87.67 | −3.24 | −5.89 |
| FR-02 | 86.11 | 90.29 | 86.03 | 91.73 | −0.08 | +1.44 |
| FR-04 | 47.68 | 50.50 | 45.23 | 47.53 | −2.44 | −2.96 |

All values in kgf. Mean rise from 20 to 24 °C: gauge +4.06, app +3.51.

## Best result so far

Remember each spoke's own gap: `T = app now + (gauge − app on the calibration day)`.
At 24 °C the MAE falls from 3.43 to 1.56 kgf, which is **4.4 % to 2.0 % of the mean gauge tension** (78.12 kgf). MAPE falls from 4.6 to 1.9 %.
With a calibration from another day it is 1.81 kgf (2.3 %) or 2.48 kgf (3.2 %).
It needs one gauge reading per spoke and was tested on 3 spokes only. Details in Thai: `TEMPERATURE_REPORT.md`.

Still open: a correction that works on a spoke never measured with the gauge.

## Run it

You need Python 3 with NumPy and SciPy (tested on Python 3.13). No audio is needed. It takes about half a minute.

```
pip install -r requirements.txt
python code/run_all.py
```

This refills `results/`. `evaluate.py` and `loso.py` end with `same as the current results: yes` while the method is unchanged.

| To change | Edit |
|---|---|
| How a tone is chosen (scoring) | `WEIGHTS` and `pick()` in `code/algorithm/scoring_clean.py`, or pass another chooser to `spokes()` in `code/evaluate.py` |
| How the weights are learned | `learn()` in `code/loso.py` |
| Pitch to tension | `string` in `code/evaluate.py` |
| Temperature correction | the table `M` in `code/temperature/tune_temperature.py` |
| How raw readings are averaged | `code/average.py` |

**Cannot run without the audio:** `code/algorithm/extract_candidates.py`, and `scoring_clean.py` run as a script. They turn recordings into tones and also need ffmpeg. Changes to the pluck detector or the STFT settings need the audio too. The scoring step does not: `data/candidates.csv` already holds every candidate tone and its 7 features.

## Files

| Path | Content |
|---|---|
| `data/gauge.csv` | 120 raw dial readings: 20 front spokes × 2 sides × 3 |
| `data/clips.csv` | 200 recordings: 20 front spokes × 10 plucks |
| `data/candidates.csv` | 1186 candidate tones (up to 6 per recording) with their 7 features, from 198 recordings |
| `data/temperature_test.csv` | Raw gauge and app readings at 20 and 24 °C, 3 spokes |
| `data/three_apps.csv` | 45 readings: 3 apps × 3 spokes × 5 plucks |
| `data/COLUMNS.md` | Every column and its unit |
| `TEMPERATURE_REPORT.md` | Report on the spoke offset method (Thai) |
| `code/average.py` | Raw readings to averages |
| `code/evaluate.py` | MAE, RMSE, MAPE and bias against the gauge |
| `code/loso.py` | Leave-one-spoke-out test: learns the weights on 19 spokes, predicts the 20th |
| `code/algorithm/` | The algorithm: pluck detection, STFT, features, scoring |
| `code/temperature/` | `tune_temperature.py` (6 corrections), `hypotheses.py` (possible causes), `to_20c.py` (conversion to 20 °C), `spoke_offset.py` (spoke offset and the other variants) |
| `results/` | Current results, as written by the code |

## How the algorithm works

1. Find the pluck: the sharpest rise in loudness.
2. Run an STFT from 40 ms after the pluck. Keep the 6 strongest peaks between about 202 and 522 Hz and follow each over up to 8 frames.
3. Compute 7 features per tone. Score = features × weights. The highest score wins.
4. If a tone sits at half the chosen pitch (±3 %) and is at least as loud, take it instead.
5. Per spoke: drop outlier recordings, then take the median pitch.
6. Tension: `T = π ρ d² L² f² / g = 6.9578e-4 · f²` (kgf, f in Hz).

Gauge: `T = 24.9188 x² − 82.7259 x + 98.8178`, where x is the mean of the 6 dial readings in mm. The curve is meant for 50 to 150 kgf.

The phone app uses the same weights and the same tension formula, on one pluck at a time. For the temperature test only the tension shown by the app was written down. The pitch follows from `f = sqrt(T / 6.9578e-4)`.

## Current results

| Test | Spokes | MAE (kgf) | RMSE (kgf) | MAPE (%) |
|---|---|---|---|---|
| Front wheel, stored weights | 20 | 1.53 | 1.89 | 2.15 |
| Front wheel, loudest tone only | 20 | 2.09 | 3.05 | 3.19 |
| Front wheel, leave one spoke out | 20 | 1.47 | 1.84 | 2.07 |
| Three apps: our app | 3 | 1.34 | 1.48 | 1.95 |
| Three apps: SpokeTune | 3 | 7.79 | 9.85 | 9.19 |
| Three apps: Spoke Tensioner | 3 | 10.01 | 10.47 | 15.97 |
| Temperature test, app at 20 °C | 3 | 1.92 | 2.34 | 2.96 |
| Temperature test, app at 24 °C | 3 | 3.43 | 3.90 | 4.59 |

Corrections already tried on the temperature test (MAE at 24 °C in kgf, 3.43 without correction; T is the app value and t the temperature in °C):

| Correction | Fitted and tested on the same 3 spokes | Leave one spoke out |
|---|---|---|
| T + c(t − 20) | 2.61 | 3.91 |
| T + b | 2.70 | 3.66 |
| T × (1 + a) | 3.05 | 4.57 |
| T + b + c(t − 20) | 2.61 | 3.91 |
| T × (1 + a + c(t − 20)) | 3.02 | 5.05 |

- Adding each spoke's own gauge − app gap at 20 °C gives 1.56 kgf at 24 °C. It needs one gauge reading per spoke. See `TEMPERATURE_REPORT.md`.
- Converting to 20 °C with `T − 0.612 (t − 20)` brings the app's 24 °C readings to within 1.16 kgf (MAE) of its own 20 °C readings, from 3.51 kgf. This compares the app with itself, not with the gauge.
- `results/temperature/` has every variant.

## Measured and assumed

| Value | Status |
|---|---|
| Gauge and app readings, and the recordings behind `candidates.csv` | Measured |
| Vibrating length L = 263 mm (front spokes) | Measured |
| Temperature in `clips.csv` (19 or 20 °C) | Typed in by the operator |
| Temperatures 20 and 24 °C in the test | Nominal; infrared thermometer aimed at the spoke. Rim temperature was not recorded |
| Spoke diameter 2.0 mm | Assumed (nominal) |
| Spoke steel: density 7850 kg/m³, E 200 GPa, expansion 11.5e-6 /°C | Assumed (textbook). A magnet attracts the spokes |
| Rim aluminium: E 69 GPa, expansion 23.1e-6 /°C | Assumed (textbook). A magnet does not attract the rim |
| Rim cross-section 160 mm², rim radius 311 mm | Assumed; used only in `hypotheses.py`, `to_20c.py` and variants B and C of `spoke_offset.py` |

## Notes on the data

- The temperature test is a trial: 3 spokes, warmed once from 20 to 24 °C, with no second reading at 20 °C.
- FR-04 (about 47 kgf) is below the 50 to 150 kgf range of the gauge curve.
- Two recordings have no detected pluck and no candidates: FR-08 no. 5 and FR-09 no. 3.
- Two handwritten readings in `three_apps.csv` are unclear: our app, FR-04, no. 4 (46.6 or 45.6; 46.6 is used) and Spoke Tensioner, FL-01, no. 1 (read as 84).
- The three-app errors use the gauge readings in `gauge.csv`, dated 17 December 2026. The app readings are from 23 December 2026.
- The stored weights were learned on 50 other front recordings from 26 and 27 November 2026, which are not in this bundle.
- All data here is from one front wheel.
