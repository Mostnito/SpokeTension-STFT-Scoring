package com.spoketension.stft.data;

import android.database.Cursor;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Everything as one ZIP: plucks.csv, calibrations.csv (gauge readings) and audio/*.wav. */
public final class Exporter {
    private Exporter() { }

    public static void write(PluckStore store, OutputStream target) throws IOException {
        List<File> audio = new ArrayList<>();
        StringBuilder csv = new StringBuilder(String.join(",", PluckStore.COLUMNS)).append(",time_utc,audio_file\r\n");
        try (Cursor c = store.getReadableDatabase().query("pluck", PluckStore.COLUMNS, null, null, null, null, "time_ms, rowid")) {
            while (c.moveToNext()) {
                row(csv, c);
                File wav = store.audio(c.getString(0));
                boolean exists = wav.isFile();
                if (exists) audio.add(wav);
                csv.append(Instant.ofEpochMilli(c.getLong(2))).append(',').append(exists ? "audio/" + wav.getName() : "").append("\r\n");
            }
        }
        StringBuilder calibrations = new StringBuilder(String.join(",", PluckStore.CALIBRATION_COLUMNS)).append(",time_utc\r\n");
        try (Cursor c = store.getReadableDatabase().query("calibration", PluckStore.CALIBRATION_COLUMNS, null, null, null, null, "time_ms, rowid")) {
            while (c.moveToNext()) {
                row(calibrations, c);
                calibrations.append(Instant.ofEpochMilli(c.getLong(1))).append("\r\n");
            }
        }
        try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(target))) {
            text(zip, "plucks.csv", csv);
            text(zip, "calibrations.csv", calibrations);
            for (File f : audio) {
                zip.putNextEntry(new ZipEntry("audio/" + f.getName()));
                Files.copy(f.toPath(), zip);
                zip.closeEntry();
            }
        }
    }

    /** Every column of the current row, each followed by a comma. */
    private static void row(StringBuilder csv, Cursor c) {
        for (int i = 0; i < c.getColumnCount(); i++)
            csv.append(c.isNull(i) ? "" : quote(c.getType(i) == Cursor.FIELD_TYPE_FLOAT ? Double.toString(c.getDouble(i)) : c.getString(i))).append(',');
    }

    private static void text(ZipOutputStream zip, String name, StringBuilder content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.toString().getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static String quote(String s) {
        return s.matches("[^,\"\r\n]*") ? s : '"' + s.replace("\"", "\"\"") + '"';
    }
}
