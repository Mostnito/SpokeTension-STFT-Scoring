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

/** All plucks as one ZIP: plucks.csv and audio/*.wav. */
public final class Exporter {
    private Exporter() { }

    public static void write(PluckStore store, OutputStream target) throws IOException {
        List<File> audio = new ArrayList<>();
        StringBuilder csv = new StringBuilder(String.join(",", PluckStore.COLUMNS)).append(",time_utc,audio_file\r\n");
        try (Cursor c = store.getReadableDatabase().query("pluck", PluckStore.COLUMNS, null, null, null, null, "time_ms, rowid")) {
            while (c.moveToNext()) {
                for (int i = 0; i < PluckStore.COLUMNS.length; i++)
                    csv.append(c.isNull(i) ? "" : quote(c.getType(i) == Cursor.FIELD_TYPE_FLOAT ? Double.toString(c.getDouble(i)) : c.getString(i))).append(',');
                File wav = store.audio(c.getString(0));
                boolean exists = wav.isFile();
                if (exists) audio.add(wav);
                csv.append(Instant.ofEpochMilli(c.getLong(2))).append(',').append(exists ? "audio/" + wav.getName() : "").append("\r\n");
            }
        }
        try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(target))) {
            zip.putNextEntry(new ZipEntry("plucks.csv"));
            zip.write(csv.toString().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            for (File f : audio) {
                zip.putNextEntry(new ZipEntry("audio/" + f.getName()));
                Files.copy(f.toPath(), zip);
                zip.closeEntry();
            }
        }
    }

    private static String quote(String s) {
        return s.matches("[^,\"\r\n]*") ? s : '"' + s.replace("\"", "\"\"") + '"';
    }
}
