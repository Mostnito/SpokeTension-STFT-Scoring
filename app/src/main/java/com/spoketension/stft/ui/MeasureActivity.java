package com.spoketension.stft.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StrikethroughSpan;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;

import com.spoketension.stft.R;
import com.spoketension.stft.databinding.ActivityMeasureBinding;
import com.spoketension.stft.model.Deviation;
import com.spoketension.stft.model.Pluck;
import com.spoketension.stft.ui.MeasureViewModel.Mic;

import java.util.List;
import java.util.StringJoiner;
import java.util.UUID;

/** Pluck as often as you like. The large number is the latest good reading. */
public final class MeasureActivity extends AppCompatActivity {
    private ActivityMeasureBinding ui;
    private MeasureViewModel model;
    private String session;
    private boolean asked;    // for the microphone, when the screen opened
    private boolean blocked;  // Android will not show the question again
    private String spoken = "";

    private final ActivityResultLauncher<String> permission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                blocked = !granted && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO);
                render();
                listenIfReady();
            });

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = ActivityMeasureBinding.inflate(getLayoutInflater());
        setContentView(ui.getRoot());
        Screen.fit(ui.getRoot());

        session = state == null ? UUID.randomUUID().toString() : state.getString("session");
        asked = state != null && state.getBoolean("asked");
        blocked = state != null && state.getBoolean("blocked");
        model = new ViewModelProvider(this).get(MeasureViewModel.class);
        model.open(session, new Settings(this).spoke());

        ui.spec.setText(Texts.spec(this, model.spoke));
        ui.experimental.setVisibility(model.spoke.isTested() ? View.GONE : View.VISIBLE);
        ui.target.setup(getString(R.string.target_name), Settings.TARGET_MIN, Settings.TARGET_MAX, 5, model.target,
                String::valueOf, v -> getString(R.string.value_kgf, v), model::setTarget);
        ui.toolbar.setNavigationOnClickListener(v -> finish());
        ui.retry.setOnClickListener(v -> model.retry());
        ui.listen.setOnClickListener(v -> toggle());
        model.changes().observe(this, x -> {
            render();
            listenIfReady();
        });
    }

    @Override protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("session", session);
        out.putBoolean("asked", asked);
        out.putBoolean("blocked", blocked);
    }

    @Override protected void onStart() {
        super.onStart();
        if (!allowed() && !asked) {
            asked = true;
            permission.launch(Manifest.permission.RECORD_AUDIO);
        }
        render();
    }

    @Override protected void onResume() {
        super.onResume();
        listenIfReady();
    }

    @Override protected void onStop() {
        super.onStop();
        if (!isChangingConfigurations()) model.leave();
    }

    private boolean allowed() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private void listenIfReady() {
        if (getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)
                && allowed() && model.readings != null && model.wantsToListen && !model.speaking) model.listen();
    }

    private void toggle() {
        if (!allowed()) {
            if (blocked) startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null)));
            else permission.launch(Manifest.permission.RECORD_AUDIO);
        } else if (model.isListening()) model.pause();
        else if (model.readings != null) model.listen();
    }

    private void render() {
        boolean allowed = allowed(), problem = !allowed || model.mic == Mic.FAILED || model.mic == Mic.SILENT;
        ui.status.setText(allowed ? status(model.mic) : R.string.mic_permission);
        ui.status.setTextColor(getColor(problem ? R.color.far : model.mic == Mic.LISTENING ? R.color.accent : R.color.ink_soft));
        ui.listen.setText(!allowed ? R.string.allow_mic : model.isListening() ? R.string.pause : R.string.listen);
        ui.targetValue.setText(getString(R.string.target, model.target));
        ui.getRoot().setKeepScreenOn(model.isListening());

        Pluck current = model.readings == null ? null : model.readings.current();
        ui.retry.setEnabled(current != null);
        if (current == null) {
            ui.number.setText("–");
            ui.number.setTextColor(getColor(R.color.line));
            ui.deviation.setText(R.string.kgf);
            ui.deviation.setTextColor(getColor(R.color.ink_soft));
            ui.hz.setText("");
        } else {
            Deviation d = new Deviation(current.kgf, model.target);
            int color = getColor(Texts.color(d.band()));
            ui.number.setText(String.valueOf(d.kgf));
            ui.number.setTextColor(color);
            ui.deviation.setText(TextUtils.concat(getString(R.string.kgf), " · ", Texts.deviation(this, d)));
            ui.deviation.setTextColor(color);
            ui.hz.setText(getString(R.string.value_hz, Texts.hz(current.hz)));
        }

        String message = message(current);
        ui.message.setVisibility(message.isEmpty() ? View.GONE : View.VISIBLE);
        ui.message.setText(message);
        speak(message, current);

        List<Pluck> three = model.readings == null ? List.of() : model.readings.lastThree();
        ui.lastThree.setVisibility(three.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        ui.lastThree.setText(TextUtils.expandTemplate(getString(R.string.last_three), numbers(three)));
    }

    /** Why the newest pluck gave no number, then the warning that belongs to the number on screen. */
    private String message(Pluck current) {
        StringJoiner lines = new StringJoiner("\n");
        if (model.latest != null && model.latest.status == Pluck.Status.REJECTED) lines.add(getString(Texts.message(model.latest)));
        if (current != null && Texts.message(current) != 0) lines.add(getString(Texts.message(current)));
        if (model.saveFailed) lines.add(getString(R.string.save_failed));
        return lines.toString();
    }

    /** One sentence per event for screen readers, only while the microphone is off: otherwise the app would hear it. */
    @SuppressWarnings("deprecation")  // a live region cannot be held back until the microphone is off
    private void speak(String message, Pluck current) {
        if (model.isListening()) {
            spoken = "";
            return;
        }
        String reading = current == null ? "" : ui.number.getText() + " " + ui.deviation.getText();
        String now = model.speaking ? (message + "\n" + reading).trim() : ui.status.getText().toString();
        if (now.equals(spoken)) return;
        spoken = now;
        ui.getRoot().announceForAccessibility(now);
    }

    /** 82 · 91 · 97, with retried readings struck through. */
    private CharSequence numbers(List<Pluck> plucks) {
        SpannableStringBuilder s = new SpannableStringBuilder();
        for (Pluck p : plucks) {
            if (s.length() > 0) s.append(" · ");
            int from = s.length();
            s.append(String.valueOf(Math.round(p.kgf)));
            if (p.status != Pluck.Status.RETRIED) continue;
            s.setSpan(new StrikethroughSpan(), from, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new ForegroundColorSpan(getColor(R.color.ink_soft)), from, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return s;
    }

    private static int status(Mic mic) {
        switch (mic) {
            case LISTENING: return R.string.listening;
            case SILENT: return R.string.mic_silent;
            case IDLE: return R.string.idle;
            case FAILED: return R.string.mic_failed;
            default: return R.string.paused;
        }
    }
}
