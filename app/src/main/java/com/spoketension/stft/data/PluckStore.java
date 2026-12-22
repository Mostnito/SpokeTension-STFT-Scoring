package com.spoketension.stft.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.spoketension.stft.dsp.PluckAnalyzer;
import com.spoketension.stft.model.Material;
import com.spoketension.stft.model.Pluck;
import com.spoketension.stft.model.Spoke;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Every pluck: one row plus one WAV file, in the app's private storage. Rows are never deleted.
 * All methods block. Writes go through {@link #IO}, which keeps them in order; the export reads on its own thread.
 */
public final class PluckStore extends SQLiteOpenHelper {
    public static final ExecutorService IO = Executors.newSingleThreadExecutor();

    /** Also the column order of the exported CSV. */
    static final String[] COLUMNS = {"id", "session", "time_ms", "status", "reason", "warning", "hz", "kgf", "target_kgf",
            "wheel", "material", "length_mm", "diameter_mm", "score_margin", "prominence_db", "candidates_hz", "candidate_scores",
            "mic_source", "phone", "algorithm", "app_version"};

    private static PluckStore instance;
    private final File audioDir;

    public static synchronized PluckStore get(Context context) {
        if (instance == null) instance = new PluckStore(context.getApplicationContext());
        return instance;
    }

    private PluckStore(Context context) {
        super(context, "plucks.db", null, 1);
        audioDir = new File(context.getFilesDir(), "audio");
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE pluck (id TEXT PRIMARY KEY, session TEXT NOT NULL, time_ms INTEGER NOT NULL, "
                + "status TEXT NOT NULL, reason TEXT NOT NULL, warning TEXT NOT NULL, hz REAL, kgf REAL, target_kgf INTEGER NOT NULL, "
                + "wheel TEXT NOT NULL, material TEXT NOT NULL, length_mm REAL NOT NULL, diameter_mm REAL NOT NULL, "
                + "score_margin REAL, prominence_db REAL, candidates_hz TEXT NOT NULL, candidate_scores TEXT NOT NULL, "
                + "mic_source TEXT NOT NULL, phone TEXT NOT NULL, algorithm TEXT NOT NULL, app_version TEXT NOT NULL)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int from, int to) { }

    public File audio(String id) {
        return new File(audioDir, id + ".wav");
    }

    public void insert(Pluck p, short[] pcm) throws IOException {
        if (!audioDir.isDirectory() && !audioDir.mkdirs()) throw new IOException("Cannot create " + audioDir);
        ContentValues v = new ContentValues();
        v.put("id", p.id);
        v.put("session", p.session);
        v.put("time_ms", p.time);
        v.put("status", p.status.name());
        v.put("reason", p.reason);
        v.put("warning", p.warning.name());
        putNumber(v, "hz", p.hz);
        putNumber(v, "kgf", p.kgf);
        v.put("target_kgf", p.target);
        v.put("wheel", p.spoke.rear ? "rear" : "front");
        v.put("material", p.spoke.material.name());
        v.put("length_mm", p.spoke.lengthMm);
        v.put("diameter_mm", p.spoke.diameterMm);
        putNumber(v, "score_margin", p.margin);
        putNumber(v, "prominence_db", p.prominenceDb);
        v.put("candidates_hz", p.candidatesHz);
        v.put("candidate_scores", p.scores);
        v.put("mic_source", p.micSource);
        v.put("phone", p.phone);
        v.put("algorithm", p.algorithm);
        v.put("app_version", p.appVersion);
        File wav = audio(p.id);
        try {
            Wav.write(wav, pcm, PluckAnalyzer.FS);
            getWritableDatabase().insertOrThrow("pluck", null, v);
        } catch (IOException | RuntimeException e) {
            wav.delete();  // a file without a row would never be found again
            throw e;
        }
    }

    public void markRetried(String id) {
        ContentValues v = new ContentValues();
        v.put("status", Pluck.Status.RETRIED.name());
        getWritableDatabase().update("pluck", v, "id = ?", new String[]{id});
    }

    /** Newest first. */
    public List<Pluck> all() {
        return query(null, null, "time_ms DESC, rowid DESC");
    }

    /** Oldest first. */
    public List<Pluck> session(String session) {
        return query("session = ?", new String[]{session}, "time_ms, rowid");
    }

    /** Null if there is no such pluck. */
    public Pluck find(String id) {
        List<Pluck> found = query("id = ?", new String[]{id}, null);
        return found.isEmpty() ? null : found.get(0);
    }

    private List<Pluck> query(String where, String[] args, String order) {
        List<Pluck> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("pluck", COLUMNS, where, args, null, null, order)) {
            while (c.moveToNext()) {
                Pluck p = new Pluck();
                p.id = c.getString(0);
                p.session = c.getString(1);
                p.time = c.getLong(2);
                p.status = Pluck.Status.valueOf(c.getString(3));
                p.reason = c.getString(4);
                p.warning = Pluck.Warning.valueOf(c.getString(5));
                p.hz = number(c, 6);
                p.kgf = number(c, 7);
                p.target = c.getInt(8);
                p.spoke = new Spoke("rear".equals(c.getString(9)), Material.valueOf(c.getString(10)), c.getDouble(11), c.getDouble(12));
                p.margin = number(c, 13);
                p.prominenceDb = number(c, 14);
                p.candidatesHz = c.getString(15);
                p.scores = c.getString(16);
                p.micSource = c.getString(17);
                p.phone = c.getString(18);
                p.algorithm = c.getString(19);
                p.appVersion = c.getString(20);
                out.add(p);
            }
        }
        return out;
    }

    private static double number(Cursor c, int column) {
        return c.isNull(column) ? Double.NaN : c.getDouble(column);
    }

    /** NaN and infinity (no other tone to compare with) are stored as empty. */
    private static void putNumber(ContentValues v, String column, double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) v.putNull(column);
        else v.put(column, value);
    }
}
