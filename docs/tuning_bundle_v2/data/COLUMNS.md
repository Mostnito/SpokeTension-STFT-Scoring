# Columns

Spoke names: FL = front left, FR = front right.

**gauge.csv** (one row per spoke)
- `wheel`, `spoke`
- `A1`–`A3`, `B1`–`B3`: dial readings on side A and side B, in 0.01 mm (312 = 3.12 mm)

**clips.csv** (one row per recording)
- `wheel`, `spoke`, `clip` (1 to 10)
- `file`: name of the audio file, which is not included
- `recorded_at`: UTC time
- `environment`: label chosen by the operator
- `temperature_c`: ambient temperature in °C, typed in by the operator
- `duration_ms`: length in ms
- `pluck_found`: `no` = the detector found no pluck, so the recording has no candidates

**candidates.csv** (one row per candidate tone)
- `spoke`, `clip`: match `clips.csv`
- `candidate`: 1 to 6, strongest peak of the first frame first
- `pluck_s`: time of the pluck, s
- `hz`: pitch, Hz (median over the frames)
- `level_db`: mean loudness, dB, 0 = loudest tone of the recording
- `hz_spread`: SD of the pitch over the frames ÷ mean pitch
- `decay_db_per_s`: slope of the level over time, dB/s
- `x1_loudness`: `level_db` ÷ 10
- `x2_double_pitch_loudness`: level at twice the pitch minus the level of the loudest tone, both 40 ms after the pluck, dB ÷ 10
- `x3_late_loudness`: level 150 ms after the pluck, relative to the strongest candidate at that time, dB ÷ 10
- `x4_decay`: `decay_db_per_s` limited to −150…50, ÷ 50
- `x5_pitch_variation`: `hz_spread` in %, limited to 0…3
- `x6_pitch`: p = (`hz` − 450) ÷ 100
- `x7_pitch_squared`: p²

**temperature_test.csv** (one row per spoke and temperature)
- `spoke`, `temp_c`: nominal temperature, °C
- `A1`–`A3`, `B1`–`B3`: dial readings, 0.01 mm
- `app1_kgf`–`app3_kgf`: tension shown by our app, kgf

**three_apps.csv** (one row per reading)
- `spoke`, `app`, `reading` (1 to 5)
- `tension_kgf`: tension shown by the app, kgf
- `note`: unclear handwriting
