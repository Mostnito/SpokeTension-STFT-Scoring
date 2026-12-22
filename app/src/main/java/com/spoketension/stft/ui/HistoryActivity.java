package com.spoketension.stft.ui;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.text.format.DateUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.snackbar.Snackbar;
import com.spoketension.stft.R;
import com.spoketension.stft.data.Exporter;
import com.spoketension.stft.data.PluckStore;
import com.spoketension.stft.databinding.ActivityHistoryBinding;
import com.spoketension.stft.databinding.ItemPluckBinding;
import com.spoketension.stft.model.Deviation;
import com.spoketension.stft.model.Pluck;

import java.io.OutputStream;
import java.time.LocalDate;
import java.util.List;

/** Every pluck ever measured, newest first, and the ZIP export. */
public final class HistoryActivity extends AppCompatActivity {
    private ActivityHistoryBinding ui;
    private final ActivityResultLauncher<String> createZip =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("application/zip"), this::export);

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = ActivityHistoryBinding.inflate(getLayoutInflater());
        setContentView(ui.getRoot());
        Screen.fit(ui.getRoot());
        ui.toolbar.setNavigationOnClickListener(v -> finish());
        ui.toolbar.setOnMenuItemClickListener(item -> {
            createZip.launch("spoke-plucks-" + LocalDate.now() + ".zip");
            return true;
        });
        ui.toolbar.getMenu().findItem(R.id.export).setVisible(false);
        ui.list.setLayoutManager(new LinearLayoutManager(this));
        ui.list.addItemDecoration(new DividerItemDecoration(this, DividerItemDecoration.VERTICAL));

        PluckStore store = PluckStore.get(this);
        PluckStore.IO.execute(() -> {
            List<Pluck> all = store.all();
            runOnUiThread(() -> {
                ui.list.setAdapter(new Adapter(all));
                ui.empty.setVisibility(all.isEmpty() ? View.VISIBLE : View.GONE);
                ui.toolbar.getMenu().findItem(R.id.export).setVisible(!all.isEmpty());
            });
        });
    }

    private void export(Uri target) {
        if (target == null) return;  // cancelled
        PluckStore store = PluckStore.get(this);
        Context app = getApplicationContext();
        ContentResolver resolver = app.getContentResolver();
        String good = getString(R.string.exported), bad = getString(R.string.export_failed);  // in the chosen language
        Snackbar busy = Snackbar.make(ui.getRoot(), R.string.exporting, Snackbar.LENGTH_INDEFINITE);
        busy.show();
        // Its own thread, so that measuring can go on. A toast, so that the result is seen on any screen.
        new Thread(() -> {
            boolean done = false;
            try (OutputStream out = resolver.openOutputStream(target, "wt")) {
                Exporter.write(store, out);
                done = true;
            } catch (Exception e) {
                Log.e("HistoryActivity", "Export failed", e);
                deleteHalfWritten(resolver, target);
            }
            String message = done ? good : bad;
            new Handler(Looper.getMainLooper()).post(() -> {
                busy.dismiss();
                Toast.makeText(app, message, Toast.LENGTH_LONG).show();
            });
        }, "export").start();
    }

    private static void deleteHalfWritten(ContentResolver resolver, Uri file) {
        try {
            DocumentsContract.deleteDocument(resolver, file);
        } catch (Exception e) {
            Log.w("HistoryActivity", "Could not delete the incomplete ZIP", e);
        }
    }

    private final class Adapter extends RecyclerView.Adapter<Row> {
        private final List<Pluck> plucks;

        Adapter(List<Pluck> plucks) {
            this.plucks = plucks;
        }

        @NonNull @Override public Row onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new Row(ItemPluckBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override public void onBindViewHolder(@NonNull Row row, int position) {
            HistoryActivity context = HistoryActivity.this;
            Pluck p = plucks.get(position);
            row.ui.reading.setText(Texts.reading(context, p));
            row.ui.reading.setTextColor(getColor(p.status == Pluck.Status.OK
                    ? Texts.color(new Deviation(p.kgf, p.target).band()) : R.color.ink_soft));
            String target = Texts.target(context, p);
            row.ui.target.setVisibility(target.isEmpty() ? View.GONE : View.VISIBLE);
            row.ui.target.setText(target);
            row.ui.warning.setVisibility(p.warning == Pluck.Warning.NONE ? View.GONE : View.VISIBLE);
            row.ui.spec.setText(Texts.spec(context, p.spoke));
            String date = DateUtils.formatDateTime(context, p.time,
                    DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH | DateUtils.FORMAT_NO_YEAR);
            row.ui.time.setText(String.join("\n", date, DateUtils.formatDateTime(context, p.time, DateUtils.FORMAT_SHOW_TIME)));
            row.itemView.setOnClickListener(v ->
                    startActivity(new Intent(context, DetailActivity.class).putExtra(DetailActivity.ID, p.id)));
        }

        @Override public int getItemCount() {
            return plucks.size();
        }
    }

    private static final class Row extends RecyclerView.ViewHolder {
        final ItemPluckBinding ui;

        Row(ItemPluckBinding ui) {
            super(ui.getRoot());
            this.ui = ui;
        }
    }
}
