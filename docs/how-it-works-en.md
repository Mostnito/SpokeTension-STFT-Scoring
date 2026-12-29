# How the spoke tension app works

[ภาษาไทย](how-it-works-th.md)

The app listens to a plucked spoke, finds its frequency (Hz) and converts it to tension (kgf). It works in 7 steps:

```
Microphone → one clip per pluck → Hz by STFT + scoring → kgf
     → add the gap to the gauge (if known) → value at 20 °C → compare with the target
```

## 1. Record

- The microphone records 44,100 samples per second, mono, 16 bit.
- The app asks the phone for the least processed sound it allows (`UNPROCESSED`). If the phone has no such source, it tries `VOICE_RECOGNITION`, then `MIC`.
- Sound is passed on in blocks of 256 samples (about 5.8 ms).

Code: [Microphone.java](../app/src/main/java/com/spoketension/stft/audio/Microphone.java)

## 2. Detect the pluck and cut a clip

- The app computes the loudness (RMS) of each block.
- A block counts as a pluck when it is at least **2×** as loud as the loudest of the 4 blocks before it, and at least 4× as loud as the background.
- The clip holds up to 0.7 s before the pluck and about 0.34 s after it.
- After a clip the app rests for 0.1 s. Meanwhile the phone vibrates once for a reading, or twice for "pluck again".
- The next pluck is accepted about 0.45 s later.

Code: [LiveDetector.java](../app/src/main/java/com/spoketension/stft/dsp/LiveDetector.java)

## 3. Find the Hz with STFT and scoring

This step is a line-by-line port of `reference/scoring_clean.py` with the same weights. Tests show the same result as the script on all 173 clips.

### 3.1 STFT

| Setting | Value |
|---|---|
| Start after the pluck | 40 ms |
| Frame length | 4096 samples (93 ms), Hann window |
| Hop | 1024 samples (23 ms) |
| FFT size | 16384 (about 2.7 Hz per bin) |
| Frames | 8 (at least 4) |

Each peak position is refined between bins with a parabola through the 3 bins around it (on a log scale).

### 3.2 Candidate tones

- Take the 6 strongest peaks of the first frame between **202 and 522 Hz** (about 28 to 190 kgf on the tested spoke).
- Follow each peak through all frames, allowing it to move at most ±1.5 % per frame.
- Each tone then has: frequency (median), mean loudness, pitch variation in %, and decay rate (dB/s).

### 3.3 Score each tone

Score = sum of (feature × weight)

| Feature | Weight |
|---|---|
| Loudness relative to the loudest tone (dB ÷ 10) | 1.29 |
| Loudness at twice the pitch, just after the pluck | 0.76 |
| Loudness 150 ms after the pluck (a real spoke still rings) | **1.61** |
| Decay rate | 0.11 |
| Pitch variation, % | 0.17 |
| p = (Hz − 450) ÷ 100 | −0.06 |
| p² | −0.50 |

### 3.4 Pick a tone

- Take the tone with the highest score.
- If another tone sits at half that pitch (±3 %) and is at least as loud, take that one instead.

### 3.5 Checks added by the app

The Python script always returns a frequency. A microphone that is always listening must be able to say "that was not a spoke". If any check fails, the app shows no number and says why.

| Check | Rule | Catches |
|---|---|---|
| Does not ring | The tone must stand at least 11 dB above its surroundings 150 ms after the pluck | Knocks |
| Already there | The tone must be at least 5 dB louder than before the pluck | Fans, machines, hum |
| Below range | Fails when the tone at half or a third of the pitch, below the search range, is at least as loud | Spokes looser than about 30 kgf, which would otherwise read as a tone 2 to 3 times too high |

The checks never change the chosen frequency. They only decide whether it counts.

Code: [PluckAnalyzer.java](../app/src/main/java/com/spoketension/stft/dsp/PluckAnalyzer.java)

## 4. Convert Hz to kgf

The vibrating string formula:

```
f = (1 / 2L) · √(T / μ)        where μ = ρ · π · d² / 4   (mass per length)
```

Solved for T and divided by g to turn newtons into kgf:

```
T (kgf) = π · ρ · d² · L² · f² / 9.80665
```

| Symbol | Meaning | Tested spoke |
|---|---|---|
| ρ | Material density | steel 7850 kg/m³ (aluminium 2810, titanium 4430) |
| d | Spoke diameter | 2.0 mm |
| L | Vibrating length | 263 mm |
| f | Hz from step 3 | |

For the tested spoke (front wheel, steel, 2.0 mm, 263 mm) this becomes:

```
T = 6.9578 × 10⁻⁴ · f²
```

Example: 351.6 Hz → 6.9578×10⁻⁴ × 351.6² = **86 kgf**

### Other spokes

The script's search range (202–522 Hz) and its pitch features (p, p²) were set for the tested spoke. For another spoke the app moves both to the frequencies that give the same tension on the chosen spoke:

```
pitchScale = √(k_chosen / k_tested)      where k = π · ρ · d² · L² / g
```

This has not been checked against a tension meter. The app therefore shows an "experimental" label for the rear wheel, another material, a length more than 10 mm from 263 mm, or a diameter other than 2.0 mm.

Code: [Spoke.java](../app/src/main/java/com/spoketension/stft/model/Spoke.java), [Material.java](../app/src/main/java/com/spoketension/stft/model/Material.java)

## 5. Adjust to a gauge (optional)

The gap between the app and a tension gauge partly repeats from one day to the next. Enter one gauge reading for a spoke, and the app remembers the gap and adds it whenever that spoke is measured:

```
T now = app now + (gauge − app on the day they were compared)
```

How: choose the spoke on the measure screen (for example FL-01) → pluck it 5 times → "Enter gauge reading" → type kgf, or the dial readings in 0.01 mm for sides A and B.

- The app value of that day is the median of the plucks that lie within 4 % of the newest one. At least 5 are needed, out of the latest 7, so that one stray pluck cannot spoil the spoke for good. On the 198 recordings this took 6 plucks on average.
- After turning the nipple, pluck 5 times again before using the gauge. Once you have plucked again, the app notices most turns of 6 % or more, but not small ones. Without a new pluck it cannot notice a turn at all.
- Dial readings use the team's curve `T = 24.9188 x² − 82.7259 x + 98.8178` (x in mm), made for 50 to 150 kgf.
- The app warns when gauge and app are more than 10 % apart, and refuses to save above 30 %.
- It asks for a new comparison when the spoke has changed by more than 20 % since.
- Names: F = front, B = rear, L/R = left/right. The app cannot tell which spoke you pluck, and it keeps one gap per name. For another wheel, enter new gauge readings or choose "Any spoke". A gap is only used with the same wheel, length, thickness and material as on the day of the comparison.

Result of the trial with 3 spokes at 24 °C (compared at 20 °C): the mean error fell from 3.43 to 1.56 kgf, or from 4.4 % to 2.0 % of the mean tension. With a comparison from another day it was 1.81 to 2.48 kgf.

It helps on average, not for every spoke. Two of the three spokes read low every time, but for FR-02 the gap changed sign, and with the comparison of 20 °C its error at 24 °C grew from 1.44 to 1.52 kgf. The gaps moved by 1.7 to 3.7 kgf between occasions.

Code: [Calibration.java](../app/src/main/java/com/spoketension/stft/model/Calibration.java), [CalibrateActivity.java](../app/src/main/java/com/spoketension/stft/ui/CalibrateActivity.java)

## 6. Temperature: the value at 20 °C

When a wheel warms up, the aluminium rim grows more than the steel spokes, so the spokes really get tighter, and they sound higher. **The tension from the sound is therefore already right for that moment and needs no temperature correction.** Temperature matters when the tension is compared with another temperature, such as a target meant for 20 °C:

```
T at 20 °C = T now − k · (t − 20)
```

k = 0.612 kgf per °C for the tested spoke. It comes from textbook values, not from a fit:

```
k = E·a · (α_rim − α_spoke) · K_rim / (K_rim + K_spokes) / 9.80665
K_rim = 2π · E_rim · A / R        K_spokes = 20 · E·a / L        a = π · d² / 4
```

| Symbol | Value used |
|---|---|
| E, α of the spoke | steel 200 GPa, 11.5×10⁻⁶ (aluminium 71.7, 23.6 · titanium 113.8, 8.6) |
| E, α of the rim | aluminium 69 GPa, 23.1×10⁻⁶ |
| Rim cross-section A and radius R | 160 mm², 311 mm (assumed) |
| Number of spokes | 20 (assumed) |

The screen therefore shows two values:

- **The large number** is the tension now. Compare it with a gauge directly.
- **"At 20 °C"** is compared with the target and sets the colour.

Why the large number is not converted: for spokes adjusted to a gauge, the trial at 24 °C shows that the temperatures must match (mean error of 3 spokes, kgf).

| App at 24 °C | Against the gauge at 24 °C | Against the gauge at 20 °C |
|---|---|---|
| As it is | 3.43 | 2.16 |
| Only converted to 20 °C | 4.92 | 2.97 |
| Only adjusted to the gauge | **1.56** | 3.51 * |
| Adjusted to the gauge, then converted to 20 °C | 3.00 | **1.16** * |

\* These two compare the app with itself, because the gauge reading at 20 °C was also used to set the gap. With a gap from another day, the converted value was 0.82 to 2.02 kgf from the gauge at 20 °C, and 2.25 to 2.93 kgf without the conversion.

Bold is what the app shows for a spoke with a gauge reading. For any other spoke it shows the first two rows: 3.43 for the large number and 2.97 for "At 20 °C". For those three spokes the conversion alone did not bring the app closer to the gauge (2.16 without it).

Use the temperature of the rim and spokes. The room temperature will do once the wheel has stood there long enough to be equally warm, but not right after riding, braking or standing in the sun. In theory, a rim that is only 1 °C warmer than the spokes changes the tension by about 1.2 kgf.

Code: [Temperature.java](../app/src/main/java/com/spoketension/stft/model/Temperature.java)

## 7. Compare with the target

- The value at 20 °C is rounded to a whole number first, then
  - **difference** = kgf − target
  - **%** = difference ÷ target × 100 (rounded to a whole number)
- Example: 86 − 110 = −24, and 24 ÷ 110 ≈ 22 %, so the app shows "Loose 24 (−22%)".

| Colour | Distance from the target |
|---|---|
| 🟢 Green | up to 10 % |
| 🟠 Amber | 10 to 20 % |
| 🔴 Red | more than 20 % |

The large number on screen is the latest pluck that could be read. The app warns in two cases:

- **Unsure:** the best tone's score is less than 0.8 ahead of another tone.
- **Jump:** the reading differs from the previous one by more than 20 %.

Retry discards the latest reading and goes back to the previous one.

Code: [Deviation.java](../app/src/main/java/com/spoketension/stft/model/Deviation.java), [Readings.java](../app/src/main/java/com/spoketension/stft/model/Readings.java)

## Known limits

- k assumes carbon steel spokes and an aluminium rim. For stainless spokes theory gives about half (0.30 kgf per °C), and for a carbon rim k does not hold at all. Leave the temperature at 20 °C to switch the conversion off. A magnet attracts the tested spokes, which suggests carbon steel but does not prove it.
- The gauge and temperature results come from 3 spokes of one front wheel, warmed once from 20 to 24 °C. Outside that range nothing has been tested.
- Nobody has tested whether the gap still holds after the nipple has been turned.
- For a spoke that was never compared with a gauge, no correction beat the plain app in the leave-one-spoke-out test (best 3.66 against 3.43 kgf at 24 °C, see the [report, in Thai](tuning_bundle_v2/TEMPERATURE_REPORT.md)), so the app adds nothing.
- A single pluck is off by 3.5 % on average, by at most 9.5 % in 95 % of cases, and by up to 62 % in the worst case. The 2.15 % in the report is the median of 10 plucks per spoke.
- Speech can be read as a spoke. Keep quiet while measuring, or pause listening first.
- A very loose spoke can still give a normal-looking number when its real tone is weaker than the tone 2 or 3 times higher.
- The readings of the temperature trial come from the team's phone app, which uses the same weights and formula. This app, including its live pluck detection, has only been tested with recorded sound files, not yet on a real phone and wheel.
