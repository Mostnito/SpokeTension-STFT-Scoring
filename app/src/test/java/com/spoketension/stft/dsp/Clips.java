package com.spoketension.stft.dsp;

import com.spoketension.stft.data.Wav;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Real pluck recordings with the results of reference/scoring_clean.py (golden.csv).
 * Set the environment variable CLIPS_DIR to run the same tests on another folder with WAV files and a golden.csv.
 */
final class Clips {
    static final class Clip {
        String name;
        int pluck;
        double hz;
        double[] tones, scores;
        short[] pcm;
    }

    static List<Clip> load() throws IOException {
        List<Clip> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(open("golden.csv")))) {
            r.readLine();
            for (String line; (line = r.readLine()) != null; ) {
                String[] c = line.split(",", -1);
                Clip clip = new Clip();
                clip.name = c[0];
                clip.pluck = Integer.parseInt(c[1]);
                clip.hz = c[2].isEmpty() ? Double.NaN : Double.parseDouble(c[2]);
                clip.tones = numbers(c[3]);
                clip.scores = numbers(c[4]);
                try (InputStream in = open(c[0] + ".wav")) {
                    clip.pcm = Wav.read(in);
                }
                out.add(clip);
            }
        }
        return out;
    }

    private static double[] numbers(String s) {
        if (s.isEmpty()) return new double[0];
        String[] p = s.split(" ");
        double[] v = new double[p.length];
        for (int i = 0; i < v.length; i++) v[i] = Double.parseDouble(p[i]);
        return v;
    }

    private static InputStream open(String name) throws IOException {
        String dir = System.getenv("CLIPS_DIR");
        return dir != null ? Files.newInputStream(new File(dir, name).toPath()) : Clips.class.getResourceAsStream("/audio/" + name);
    }

    private Clips() { }
}
