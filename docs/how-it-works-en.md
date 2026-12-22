# How the spoke tension app works

[ภาษาไทย](how-it-works-th.md)

The app listens to a plucked spoke, finds its frequency (Hz) and converts it to tension (kgf). It works in 5 steps:

```
Microphone → one clip per pluck → Hz by STFT + scoring → kgf → compare with the target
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

## 5. Compare with the target

- The kgf is rounded to a whole number first, then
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

- A single pluck is off by 3.5 % on average, by at most 9.5 % in 95 % of cases, and by up to 62 % in the worst case. The 2.15 % in the report is the median of 10 plucks per spoke.
- Speech can be read as a spoke. Keep quiet while measuring, or pause listening first.
- A very loose spoke can still give a normal-looking number when its real tone is weaker than the tone 2 or 3 times higher.
- Not yet tried on a real phone and wheel. All tests use recorded sound files.
