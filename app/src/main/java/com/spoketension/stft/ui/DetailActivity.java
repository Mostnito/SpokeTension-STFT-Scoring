package com.spoketension.stft.ui;

import android.graphics.Typeface;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.TableRow;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.snackbar.Snackbar;
import com.spoketension.stft.R;
import com.spoketension.stft.data.PluckStore;
import com.spoketension.stft.data.Wav;
import com.spoketension.stft.databinding.ActivityDetailBinding;
import com.spoketension.stft.dsp.PluckAnalyzer;
import com.spoketension.stft.dsp.PluckResult;
import com.spoketension.stft.dsp.Tone;
import com.spoketension.stft.model.Pluck;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Locale;

/** One pluck: the reading, its spectrum and the tones the app chose from. */
public final class DetailActivity extends AppCompatActivity {
    static final String ID = "id";

    private ActivityDetailBinding ui;
    private MediaPlayer player;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = ActivityDetailBinding.inflate(getLayoutInflater());
        setContentView(ui.getRoot());
        Screen.fit(ui.getRoot());
        ui.toolbar.setNavigationOnClickListener(v -> finish());
        ui.message.setVisibility(View.GONE);
        ui.analysis.setVisibility(View.GONE);
        ui.play.setEnabled(false);

        PluckStore store = PluckStore.get(this);
        String id = getIntent().getStringExtra(ID);
        PluckStore.IO.execute(() -> {
            Pluck p = store.find(id);
            if (p == null) {
                runOnUiThread(this::finish);
                return;
            }
            File wav = store.audio(id);
            PluckResult r = null;
            try (InputStream in = Files.newInputStream(wav.toPath())) {
                r = new PluckAnalyzer().analyze(Wav.read(in), p.spoke.pitchScale());
            } catch (IOException e) {
                Log.w("DetailActivity", "No audio", e);
            }
            PluckResult result = r;
            runOnUiThread(() -> show(p, result, wav));
        });
    }

    private void show(Pluck p, PluckResult r, File wav) {
        ui.reading.setText(Texts.reading(this, p));
        String target = Texts.target(this, p);
        ui.target.setVisibility(target.isEmpty() ? View.GONE : View.VISIBLE);
        ui.target.setText(target);
        String steps = Texts.steps(this, p);
        ui.steps.setVisibility(steps.isEmpty() ? View.GONE : View.VISIBLE);
        ui.steps.setText(steps);
        ui.spec.setText(Texts.spec(this, p.spoke, p.celsius));
        ui.time.setText(DateUtils.formatDateTime(this, p.time,
                DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_YEAR | DateUtils.FORMAT_SHOW_TIME));
        int message = r == null ? R.string.audio_missing : Texts.message(p);
        ui.message.setVisibility(message == 0 ? View.GONE : View.VISIBLE);
        if (message != 0) ui.message.setText(message);
        if (r == null) return;
        ui.play.setEnabled(true);
        ui.play.setOnClickListener(v -> play(wav));
        if (r.tones.isEmpty()) return;

        ui.analysis.setVisibility(View.VISIBLE);
        ui.spectrum.show(r);
        row(true, getString(R.string.tone_hz), getString(R.string.tone_level), getString(R.string.tone_score));
        for (Tone t : r.tones) {
            boolean chosen = t.hz == r.hz;
            String hz = Texts.hz(t.hz);
            row(chosen, chosen ? getString(R.string.chosen, hz) : hz,
                    String.format(Locale.ROOT, "%.1f", t.levelDb), String.format(Locale.ROOT, "%.2f", t.score));
        }
    }

    private void row(boolean bold, String... cells) {
        TableRow row = new TableRow(this);
        int pad = (int) (6 * getResources().getDisplayMetrics().density);
        for (String s : cells) {
            TextView v = new TextView(this);
            v.setText(s);
            v.setTextSize(16);
            v.setTextColor(getColor(R.color.ink));
            v.setGravity(Gravity.END);
            v.setPadding(pad, pad, pad, pad);
            v.setFontFeatureSettings("tnum");
            if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
            row.addView(v);
        }
        ui.tones.addView(row);
    }

    private void play(File wav) {
        stop();
        player = new MediaPlayer();
        try {
            player.setDataSource(wav.getPath());
            player.prepare();
            player.start();
        } catch (IOException e) {
            Log.w("DetailActivity", "Cannot play", e);
            Snackbar.make(ui.getRoot(), R.string.audio_missing, Snackbar.LENGTH_LONG).show();
        }
    }

    private void stop() {
        if (player != null) player.release();
        player = null;
    }

    @Override protected void onStop() {
        super.onStop();
        stop();
    }
}
