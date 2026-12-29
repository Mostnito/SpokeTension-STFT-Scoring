package com.spoketension.stft.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.spoketension.stft.dsp.PluckAnalyzer;
import com.spoketension.stft.model.Calibration;
import com.spoketension.stft.model.Material;
import com.spoketension.stft.model.Pluck;
import com.spoketension.stft.model.Spoke;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Every pluck: one row plus one WAV file, in the app's private storage. Also every comparison with a gauge.
 * Rows are never deleted.
 * All methods block. Writes go through {@link #IO}, which keeps them in order; the export reads on its own thread.
 */
public final class PluckStore extends SQLiteOpenHelper {
    public static final ExecutorService IO = Executors.newSingleThreadExecutor();

    /** Also the column order of the exported CSV. */
    static final String[] COLUMNS = {"id", "session", "time_ms", "status", "reason", "warning", "hz", "kgf", "target_kgf",
            "wheel", "material", "length_mm", "diameter_mm", "score_margin", "prominence_db", "candidates_hz", "candidate_scores",
            "mic_source", "phone", "algorithm", "app_version",
            "spoke_name", "temperature_c", "gauge_offset_kgf", "kgf_now", "kgf_20c"};
    static final String[] CALIBRATION_COLUMNS = {"id", "time_ms", "active", "spoke_name", "wheel", "material", "length_mm", "diameter_mm",
            "gauge_kgf", "dial_mm", "hz", "plucks", "temperature_c"};

    private static PluckStore instance;
    private final File audioDir;

    public static synchronized PluckStore get(Context context) {
        if (instance == null) instance = new PluckStore(context.getApplicationContext());
        return instance;
    }

    private PluckStore(Context context) {
        super(context, "plucks.db", null, 2);
        audioDir = new File(context.getFilesDir(), "audio");
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE pluck (id TEXT PRIMARY KEY, session TEXT NOT NULL, time_ms INTEGER NOT NULL, "
                + "status TEXT NOT NULL, reason TEXT NOT NULL, warning TEXT NOT NULL, hz REAL, kgf REAL, target_kgf INTEGER NOT NULL, "
                + "wheel TEXT NOT NULL, material TEXT NOT NULL, length_mm REAL NOT NULL, diameter_mm REAL NOT NULL, "
                + "score_margin REAL, prominence_db REAL, candidates_hz TEXT NOT NULL, candidate_scores TEXT NOT NULL, "
                + "mic_source TEXT NOT NULL, phone TEXT NOT NULL, algorithm TEXT NOT NULL, app_version TEXT NOT NULL)");
        onUpgrade(db, 1, 2);
    }

    /** Version 2: temperature and gauge. Older plucks have no temperature, so for them the tension of that moment is all there is. */
    @Override public void onUpgrade(SQLiteDatabase db, int from, int to) {
        db.execSQL("ALTER TABLE pluck ADD COLUMN spoke_name TEXT NOT NULL DEFAULT ''");
        for (String column : new String[]{"temperature_c", "gauge_offset_kgf", "kgf_now", "kgf_20c"})
            db.execSQL("ALTER TABLE pluck ADD COLUMN " + column + " REAL");
        db.execSQL("UPDATE pluck SET kgf_now = kgf WHERE status != 'REJECTED'");
        db.execSQL("CREATE TABLE calibration (id TEXT PRIMARY KEY, time_ms INTEGER NOT NULL, active INTEGER NOT NULL, "
                + "spoke_name TEXT NOT NULL, wheel TEXT NOT NULL, material TEXT NOT NULL, length_mm REAL NOT NULL, diameter_mm REAL NOT NULL, "
                + "gauge_kgf REAL NOT NULL, dial_mm TEXT NOT NULL, hz REAL NOT NULL, plucks INTEGER NOT NULL, temperature_c REAL NOT NULL)");
    }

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
        putSpoke(v, p.spoke);
        putNumber(v, "score_margin", p.margin);
        putNumber(v, "prominence_db", p.prominenceDb);
        v.put("candidates_hz", p.candidatesHz);
        v.put("candidate_scores", p.scores);
        v.put("mic_source", p.micSource);
        v.put("phone", p.phone);
        v.put("algorithm", p.algorithm);
        v.put("app_version", p.appVersion);
        v.put("spoke_name", p.spokeName);
        putNumber(v, "temperature_c", p.celsius);
        putNumber(v, "gauge_offset_kgf", p.offset);
        putNumber(v, "kgf_now", p.now);
        putNumber(v, "kgf_20c", p.at20);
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

    /** After a gauge reading was entered or removed during the session. What the sound said (hz and kgf) never changes. */
    public void updateOffset(String id, double offset, double now, double at20) {
        ContentValues v = new ContentValues();
        putNumber(v, "gauge_offset_kgf", offset);
        putNumber(v, "kgf_now", now);
        putNumber(v, "kgf_20c", at20);
        getWritableDatabase().update("pluck", v, "id = ?", new String[]{id});
    }

    /** Takes the place of the earlier comparison of the same spoke, which stays in the table. */
    public void insert(Calibration c) {
        ContentValues v = new ContentValues();
        v.put("id", c.id);
        v.put("time_ms", c.time);
        v.put("active", 1);
        v.put("spoke_name", c.spokeName);
        putSpoke(v, c.spoke);
        v.put("gauge_kgf", c.gaugeKgf);
        v.put("dial_mm", c.dial);
        v.put("hz", c.hz);
        v.put("plucks", c.plucks);
        v.put("temperature_c", c.celsius);
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            removeCalibration(c.spokeName);
            db.insertOrThrow("calibration", null, v);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /** The spoke goes back to readings without an offset. */
    public void removeCalibration(String spokeName) {
        ContentValues v = new ContentValues();
        v.put("active", 0);
        getWritableDatabase().update("calibration", v, "spoke_name = ?", new String[]{spokeName});
    }

    /** By spoke name, only the ones in use. */
    public Map<String, Calibration> calibrations() {
        Map<String, Calibration> out = new HashMap<>();
        try (Cursor c = getReadableDatabase().query("calibration", CALIBRATION_COLUMNS, "active = 1", null, null, null, "time_ms")) {
            while (c.moveToNext()) {
                Calibration k = new Calibration();
                k.id = c.getString(0);
                k.time = c.getLong(1);
                k.spokeName = c.getString(3);
                k.spoke = spoke(c, 4);
                k.gaugeKgf = c.getDouble(8);
                k.dial = c.getString(9);
                k.hz = c.getDouble(10);
                k.plucks = c.getInt(11);
                k.celsius = c.getDouble(12);
                out.put(k.spokeName, k);
            }
        }
        return out;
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
                p.spoke = spoke(c, 9);
                p.margin = number(c, 13);
                p.prominenceDb = number(c, 14);
                p.candidatesHz = c.getString(15);
                p.scores = c.getString(16);
                p.micSource = c.getString(17);
                p.phone = c.getString(18);
                p.algorithm = c.getString(19);
                p.appVersion = c.getString(20);
                p.spokeName = c.getString(21);
                p.celsius = number(c, 22);
                p.offset = number(c, 23);
                p.now = number(c, 24);
                p.at20 = number(c, 25);
                out.add(p);
            }
        }
        return out;
    }

    /** Four columns, starting with the wheel. */
    private static Spoke spoke(Cursor c, int column) {
        return new Spoke("rear".equals(c.getString(column)), Material.valueOf(c.getString(column + 1)), c.getDouble(column + 2), c.getDouble(column + 3));
    }

    private static void putSpoke(ContentValues v, Spoke s) {
        v.put("wheel", s.rear ? "rear" : "front");
        v.put("material", s.material.name());
        v.put("length_mm", s.lengthMm);
        v.put("diameter_mm", s.diameterMm);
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
