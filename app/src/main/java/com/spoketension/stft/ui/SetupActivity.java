package com.spoketension.stft.ui;

import android.content.Intent;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.spoketension.stft.R;
import com.spoketension.stft.databinding.ActivitySetupBinding;
import com.spoketension.stft.model.Material;
import com.spoketension.stft.model.Spoke;
import com.spoketension.stft.model.Temperature;

/** The first screen: which kind of spoke is going to be measured, and how warm the wheel is. */
public final class SetupActivity extends AppCompatActivity {
    private static final String[] LANGUAGES = {"", "th", "en", "zh-TW"};  // empty = same as the phone

    private ActivitySetupBinding ui;
    private Settings settings;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = ActivitySetupBinding.inflate(getLayoutInflater());
        setContentView(ui.getRoot());
        Screen.fit(ui.getRoot());
        settings = new Settings(this);

        Spoke s = settings.spoke();
        ui.wheel.check(s.rear ? R.id.rear : R.id.front);
        ui.material.check(s.material == Material.ALUMINIUM ? R.id.aluminium : s.material == Material.TITANIUM ? R.id.titanium : R.id.steel);
        ui.temperature.setup(getString(R.string.temperature), Settings.TEMPERATURE_MIN, Settings.TEMPERATURE_MAX, 10, settings.temperature(),
                v -> Texts.celsiusNumber(Settings.celsius(v)), v -> Texts.celsius(this, Settings.celsius(v)), v -> {
                    settings.saveTemperature(v);
                    update();
                });
        ui.length.setup(getString(R.string.length), Settings.LENGTH_MIN, Settings.LENGTH_MAX, 5, (int) s.lengthMm,
                String::valueOf, v -> Texts.length(this, v), v -> update());
        ui.diameter.setup(getString(R.string.diameter), Settings.DIAMETER_MIN, Settings.DIAMETER_MAX, 10, Settings.diameterSteps(s.diameterMm),
                v -> Texts.diameterNumber(Settings.diameterMm(v)), v -> Texts.diameter(this, Settings.diameterMm(v)), v -> update());
        ui.wheel.addOnButtonCheckedListener((group, id, checked) -> update());
        ui.material.addOnButtonCheckedListener((group, id, checked) -> update());

        ui.start.setOnClickListener(v -> startActivity(new Intent(this, MeasureActivity.class)));
        ui.toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.language) chooseLanguage();
            else startActivity(new Intent(this, HistoryActivity.class));
            return true;
        });
    }

    /** Not in onCreate: the day may have changed since then. */
    @Override protected void onStart() {
        super.onStart();
        update();
    }

    private void update() {
        int material = ui.material.getCheckedButtonId();
        Spoke s = new Spoke(ui.wheel.getCheckedButtonId() == R.id.rear,
                material == R.id.aluminium ? Material.ALUMINIUM : material == R.id.titanium ? Material.TITANIUM : Material.STEEL,
                ui.length.value(), Settings.diameterMm(ui.diameter.value()));
        settings.save(s);
        double celsius = Settings.celsius(ui.temperature.value());
        ui.temperatureValue.setText(Texts.celsius(this, celsius));
        long set = settings.temperatureTime();
        ui.temperatureSet.setVisibility(DateUtils.isToday(set) ? View.GONE : View.VISIBLE);
        ui.temperatureSet.setText(set == 0 ? getString(R.string.temperature_never)
                : getString(R.string.temperature_old, DateUtils.formatDateTime(this, set, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH)));
        ui.temperatureRange.setVisibility(celsius < Temperature.TRIED_MIN || celsius > Temperature.TRIED_MAX ? View.VISIBLE : View.GONE);
        ui.lengthValue.setText(Texts.length(this, s.lengthMm));
        ui.diameterValue.setText(Texts.diameter(this, s.diameterMm));
        ui.experimental.setVisibility(s.isTested() ? View.GONE : View.VISIBLE);
    }

    private void chooseLanguage() {
        // Each language is written in its own script, so it can be found from any other language.
        String[] names = {getString(R.string.language_system), "ไทย", "English", "繁體中文（台灣）"};
        String now = AppCompatDelegate.getApplicationLocales().toLanguageTags();
        int selected = now.isEmpty() ? 0 : now.startsWith("th") ? 1 : now.startsWith("zh") ? 3 : 2;
        new MaterialAlertDialogBuilder(this).setTitle(R.string.language)
                .setSingleChoiceItems(names, selected, (dialog, i) -> {
                    dialog.dismiss();
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(LANGUAGES[i]));
                }).show();
    }
}
