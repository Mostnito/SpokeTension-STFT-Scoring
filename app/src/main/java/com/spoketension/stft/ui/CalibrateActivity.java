package com.spoketension.stft.ui;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.util.Log;
import android.view.View;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.snackbar.Snackbar;
import com.spoketension.stft.R;
import com.spoketension.stft.data.PluckStore;
import com.spoketension.stft.databinding.ActivityCalibrateBinding;
import com.spoketension.stft.model.Calibration;
import com.spoketension.stft.model.Pluck;
import com.spoketension.stft.model.Spoke;

import java.util.List;
import java.util.StringJoiner;
import java.util.UUID;

/** Compares one spoke with a tension gauge. The microphone is off meanwhile, because the measure screen is hidden. */
public final class CalibrateActivity extends AppCompatActivity {
    static final String SESSION = "session", SPOKE = "spoke";

    private static final double LARGE = .10, REFUSED = .30;

    private ActivityCalibrateBinding ui;
    private PluckStore store;
    private EditText[] sideA, sideB;
    private String spokeName;
    private Spoke spoke;
    private double celsius;
    private List<Pluck> plucks;  // the ones that agree; null until loaded
    private Calibration existing;
    private boolean busy;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = ActivityCalibrateBinding.inflate(getLayoutInflater());
        setContentView(ui.getRoot());
        Screen.fit(ui.getRoot());
        store = PluckStore.get(this);
        spokeName = getIntent().getStringExtra(SPOKE);
        Settings settings = new Settings(this);
        spoke = settings.spoke();
        celsius = Settings.celsius(settings.temperature());

        ui.toolbar.setTitle(getString(R.string.gauge_title, spokeName));
        ui.toolbar.setNavigationOnClickListener(v -> finish());
        sideA = new EditText[]{ui.a1, ui.a2, ui.a3};
        sideB = new EditText[]{ui.b1, ui.b2, ui.b3};
        TextWatcher typed = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }

            @Override public void afterTextChanged(Editable s) {
                render();
            }
        };
        ui.kgf.addTextChangedListener(typed);
        for (int i = 0; i < 3; i++) {
            sideA[i].addTextChangedListener(typed);
            sideB[i].addTextChangedListener(typed);
            sideA[i].setContentDescription(getString(R.string.dial_reading, getString(R.string.side_a), i + 1));
            sideB[i].setContentDescription(getString(R.string.dial_reading, getString(R.string.side_b), i + 1));
        }
        ui.kind.addOnButtonCheckedListener((group, id, checked) -> render());
        ui.save.setOnClickListener(v -> save());
        ui.remove.setOnClickListener(v -> write(() -> store.removeCalibration(spokeName)));

        String session = getIntent().getStringExtra(SESSION);
        PluckStore.IO.execute(() -> {
            List<Pluck> all = store.session(session);
            all.removeIf(p -> !p.spokeName.equals(spokeName));
            List<Pluck> agreeing = Calibration.agreeing(all);
            Calibration before = store.calibrations().get(spokeName);
            runOnUiThread(() -> {
                plucks = agreeing;
                existing = before != null && before.fits(spoke) ? before : null;
                render();
            });
        });
    }

    /** After onRestoreInstanceState, so that a rotation keeps what was typed. */
    @Override protected void onPostCreate(Bundle state) {
        super.onPostCreate(state);
        render();
    }

    private void render() {
        boolean loaded = plucks != null, enough = loaded && plucks.size() >= Calibration.PLUCKS;
        boolean dial = ui.kind.getCheckedButtonId() == R.id.kindDial;
        ui.reading.setText(!loaded ? "" : enough ? getString(R.string.gauge_app, Texts.kgf(app()), plucks.size())
                : getString(R.string.gauge_more, Calibration.PLUCKS, plucks.size()));
        ui.values.setText(enough ? values() : "");
        ui.values.setVisibility(enough ? View.VISIBLE : View.GONE);
        ui.input.setVisibility(enough ? View.VISIBLE : View.GONE);
        ui.kgf.setVisibility(dial ? View.GONE : View.VISIBLE);
        ui.dial.setVisibility(dial ? View.VISIBLE : View.GONE);

        double gauge = gauge(), apart = enough ? Math.abs(gauge / app() - 1) : Double.NaN;
        ui.result.setVisibility(enough ? View.VISIBLE : View.GONE);
        ui.result.setText(Double.isNaN(apart) ? dial ? getString(R.string.dial_missing) : "" : getString(R.string.gauge_result, Texts.kgf(gauge), Texts.signed(gauge - app())));
        ui.warning.setVisibility(apart > LARGE ? View.VISIBLE : View.GONE);
        ui.warning.setText(apart > REFUSED ? R.string.gauge_refused : R.string.gauge_large);
        ui.save.setEnabled(apart <= REFUSED && !busy);

        ui.existing.setVisibility(existing == null ? View.GONE : View.VISIBLE);
        ui.remove.setEnabled(!busy);
        if (existing != null)
            ui.existingText.setText(getString(R.string.gauge_existing, Texts.kgf(existing.gaugeKgf), Texts.signed(existing.offset()),
                    DateUtils.formatDateTime(this, existing.time, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH)));
    }

    /** The plucks behind the value, oldest first: a mix from before and after turning the nipple shows here. */
    private String values() {
        StringBuilder s = new StringBuilder();
        for (Pluck p : plucks) s.insert(0, (s.length() == 0 ? "" : " · ")).insert(0, Texts.kgf(p.kgf));
        return s.toString();
    }

    /** What the sound says, without an earlier offset. */
    private double app() {
        return spoke.kgf(Calibration.medianHz(plucks));
    }

    /** NaN until everything needed is typed in. */
    private double gauge() {
        if (ui.kind.getCheckedButtonId() == R.id.kindKgf) return Calibration.number(ui.kgf.getText().toString());
        return Calibration.dialToKgf((mean(sideA) + mean(sideB)) / 2);  // the spoke is bent a little, so both sides are needed
    }

    /** NaN when a field holds something impossible or all are empty. */
    private static double mean(EditText[] side) {
        double sum = 0;
        int n = 0;
        for (EditText e : side) {
            if (e.length() == 0) continue;
            sum += Calibration.dialMm(e.getText().toString());
            n++;
        }
        return sum / n;
    }

    private void save() {
        Calibration c = new Calibration();
        c.id = UUID.randomUUID().toString();
        c.time = System.currentTimeMillis();
        c.spokeName = spokeName;
        c.spoke = spoke;
        c.gaugeKgf = gauge();
        c.hz = Calibration.medianHz(plucks);
        c.plucks = plucks.size();
        c.celsius = celsius;
        if (ui.kind.getCheckedButtonId() == R.id.kindDial) {
            StringJoiner mm = new StringJoiner(" ");
            for (EditText[] side : new EditText[][]{sideA, sideB})
                for (EditText e : side) mm.add(e.length() == 0 ? "-" : String.valueOf(Calibration.dialMm(e.getText().toString())));
            c.dial = mm.toString();
        }
        write(() -> store.insert(c));
    }

    /** Closes the screen when it worked. */
    private void write(@NonNull Runnable action) {
        busy = true;
        render();
        PluckStore.IO.execute(() -> {
            boolean done = false;
            try {
                action.run();
                done = true;
            } catch (RuntimeException e) {
                Log.e("CalibrateActivity", "Not saved", e);
            }
            boolean ok = done;
            runOnUiThread(() -> {
                if (ok) {
                    finish();
                    return;
                }
                busy = false;
                render();
                Snackbar.make(ui.getRoot(), R.string.save_failed, Snackbar.LENGTH_LONG).show();
            });
        });
    }
}
