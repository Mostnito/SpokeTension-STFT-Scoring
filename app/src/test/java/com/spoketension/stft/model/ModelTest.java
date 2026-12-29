package com.spoketension.stft.model;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

public class ModelTest {

    /** All 20 front spokes of the 2.15 % run: frequency in, the script's tension out. */
    @Test public void tensionMatchesTheReferenceTable() throws Exception {
        List<String> lines = Files.readAllLines(new File("../reference/per_spoke.csv").toPath());
        double error = 0;
        for (String line : lines.subList(1, lines.size())) {
            String[] c = line.split(",");
            double kgf = Spoke.TESTED.kgf(Double.parseDouble(c[3]));
            assertEquals(c[0], Double.parseDouble(c[4]), kgf, .011);
            error += Math.abs(kgf / Double.parseDouble(c[5]) - 1) * 100 / (lines.size() - 1);
        }
        assertEquals(21, lines.size());
        assertEquals(2.15, error, .005);
    }

    @Test public void pitchScaleKeepsTheTension() {
        assertEquals(1, Spoke.TESTED.pitchScale(), 0);
        Spoke other = new Spoke(true, Material.TITANIUM, 205, 1.8);
        assertEquals(other.kgf(500), Spoke.TESTED.kgf(500 * other.pitchScale()), 1e-9);
    }

    @Test public void onlyTheCheckedWheelCountsAsTested() {
        assertTrue(Spoke.TESTED.isTested());
        assertTrue(new Spoke(false, Material.STEEL, 270, 1.9).isTested());
        assertFalse(new Spoke(true, Material.STEEL, 263, 2.0).isTested());
        assertFalse(new Spoke(false, Material.ALUMINIUM, 263, 2.0).isTested());
        assertFalse(new Spoke(false, Material.STEEL, 205, 2.0).isTested());
        assertFalse(new Spoke(false, Material.STEEL, 263, 1.5).isTested());
    }

    /** The table on page 10 of the UI flow. */
    @Test public void colourBands() {
        for (int[] c : new int[][]{{110, 99, 121, 88, 132}, {70, 63, 77, 56, 84}}) {
            assertEquals(Deviation.Band.NEAR, new Deviation(c[1], c[0]).band());
            assertEquals(Deviation.Band.NEAR, new Deviation(c[2], c[0]).band());
            assertEquals(Deviation.Band.OFF, new Deviation(c[1] - 1, c[0]).band());
            assertEquals(Deviation.Band.OFF, new Deviation(c[3], c[0]).band());
            assertEquals(Deviation.Band.OFF, new Deviation(c[4], c[0]).band());
            assertEquals(Deviation.Band.FAR, new Deviation(c[3] - 1, c[0]).band());
            assertEquals(Deviation.Band.FAR, new Deviation(c[4] + 1, c[0]).band());
        }
        assertEquals(10, new Deviation(132, 120).percent());
        assertEquals(Deviation.Band.NEAR, new Deviation(107, 119).band());  // shown as -10%
        Deviation d = new Deviation(97.2, 110);
        assertEquals(-13, d.difference());
        assertEquals(-12, d.percent());
    }

    /** Every number of the temperature trial that the app relies on, from the raw readings of docs/tuning_bundle_v2. */
    @Test public void theTemperatureTrialGivesTheReportedErrors() throws Exception {
        assertEquals(.6121, Temperature.kgfPerDegree(Spoke.TESTED), 5e-5);
        assertEquals(.513, Temperature.kgfPerDegree(new Spoke(false, Material.STEEL, 263, 1.8)), 5e-4);
        List<String> lines = Files.readAllLines(new File("../reference/temperature_test.csv").toPath());
        double[][] app = new double[2][3], gauge = new double[2][3];
        for (int i = 0; i < 6; i++) {
            String[] c = lines.get(i + 1).split(",");
            for (int k = 2; k < 8; k++) gauge[i / 3][i % 3] += Calibration.dialMm(c[k]) / 6;
            gauge[i / 3][i % 3] = Calibration.dialToKgf(gauge[i / 3][i % 3]);
            for (int k = 8; k < 11; k++) app[i / 3][i % 3] += Double.parseDouble(c[k]) / 3;
        }
        assertArrayEquals(new double[]{88.37, 86.11, 47.68}, gauge[0], .005);
        assertArrayEquals(new double[]{93.56, 90.29, 50.50}, gauge[1], .005);
        double plain = 0, offset = 0, wrong = 0, at20 = 0, plainAt20 = 0;
        for (int i = 0; i < 3; i++) {
            Calibration c = new Calibration();
            c.spoke = Spoke.TESTED;
            c.gaugeKgf = gauge[0][i];
            c.hz = Math.sqrt(app[0][i] / Spoke.TESTED.kgf(1));
            Pluck without = warm(app[1][i], 24, Double.NaN), with = warm(app[1][i], 24, c.offset());
            plain += Math.abs(without.now - gauge[1][i]) / 3;
            offset += Math.abs(with.now - gauge[1][i]) / 3;
            wrong += Math.abs(without.at20 - gauge[1][i]) / 3;
            plainAt20 += Math.abs(without.now - gauge[0][i]) / 3;
            at20 += Math.abs(with.at20 - gauge[0][i]) / 3;
        }
        assertEquals(3.43, plain, .005);
        assertEquals(1.56, offset, .005);     // method A1 of the report
        assertEquals(4.92, wrong, .005);      // why the large number is not converted to 20 C
        assertEquals(2.16, plainAt20, .005);
        assertEquals(1.16, at20, .005);       // offset and temperature; the gauge cancels out, so this is the app against itself
    }

    @Test public void theGaugeCurveGivesTheReferenceTable() throws Exception {
        List<String> dial = Files.readAllLines(new File("../reference/gauge.csv").toPath());
        List<String> table = Files.readAllLines(new File("../reference/per_spoke.csv").toPath());
        for (int i = 1; i < 21; i++) {
            String[] c = dial.get(i).split(",");
            double mm = 0;
            for (int k = 2; k < 8; k++) mm += Calibration.dialMm(c[k]) / 6;
            assertEquals(c[1], table.get(i).split(",")[0]);
            assertEquals(c[1], Double.parseDouble(table.get(i).split(",")[5]), Calibration.dialToKgf(mm), .0051);
        }
    }

    @Test public void at20DegreesNothingIsConverted() {
        Pluck p = warm(86, 20, Double.NaN);
        assertEquals(86, p.now, 0);
        assertEquals(86, p.at20, 0);
        p = warm(86, 20, 3.2);
        assertEquals(89.2, p.comparable(), 1e-9);
        p = warm(86, Double.NaN, Double.NaN);  // stored by version 1.0
        assertTrue(Double.isNaN(p.at20));
        assertEquals(86, p.comparable(), 0);
    }

    /** Another wheel has the same spoke names. Its settings usually differ, and then the gap must not be added. */
    @Test public void aComparisonFitsOnlyTheSettingsItWasMadeWith() {
        Calibration c = new Calibration();
        c.spoke = Spoke.TESTED;
        assertTrue(c.fits(new Spoke(false, Material.STEEL, 263, 2.0)));
        assertFalse(c.fits(new Spoke(true, Material.STEEL, 263, 2.0)));
        assertFalse(c.fits(new Spoke(false, Material.TITANIUM, 263, 2.0)));
        assertFalse(c.fits(new Spoke(false, Material.STEEL, 264, 2.0)));
        assertFalse(c.fits(new Spoke(false, Material.STEEL, 263, 2.05)));
    }

    @Test public void onlyPlucksThatAgreeAreCompared() {
        List<Pluck> plucks = new ArrayList<>();
        for (double kgf : new double[]{80, 80.3, 85, 45.8, 86, 84, 85.5}) plucks.add(ok(kgf, 3));
        assertEquals(4, Calibration.agreeing(plucks).size());  // two from before a 6 % turn, one stray
        plucks.add(ok(84.5, 3));
        List<Pluck> agreeing = Calibration.agreeing(plucks);
        assertEquals(Calibration.PLUCKS, agreeing.size());
        assertEquals(85, Spoke.TESTED.kgf(Calibration.medianHz(agreeing)), 1e-9);
        plucks.get(7).status = Pluck.Status.RETRIED;
        assertEquals(4, Calibration.agreeing(plucks).size());
        assertEquals(0, Calibration.agreeing(new ArrayList<>()).size());

        plucks.clear();  // a small turn after every pluck
        for (double kgf : new double[]{88, 90, 93, 95, 97, 99, 100}) {
            plucks.add(ok(kgf, 3));
            assertTrue(Calibration.agreeing(plucks).size() < Calibration.PLUCKS);
        }
    }

    @Test public void dialReadings() {
        assertEquals(3.12, Calibration.dialMm("312"), 1e-12);
        assertEquals(3.12, Calibration.dialMm(" 3,12"), 1e-12);
        for (String s : new String[]{"", ".", "31", "0", "1.2", "3120", "abc"}) assertTrue(s, Double.isNaN(Calibration.dialMm(s)));
    }

    private static Pluck warm(double kgf, double celsius, double offset) {
        Pluck p = ok(kgf, 3);
        p.celsius = celsius;
        p.correct(offset);
        return p;
    }

    @Test public void latestCountsAndRetryGoesBack() {
        Readings r = new Readings(new ArrayList<>());
        assertNull(r.current());
        assertNull(r.retry());
        Pluck a = ok(82, 3), b = ok(91, 3), bad = new Pluck(), c = ok(97, 3);
        bad.status = Pluck.Status.REJECTED;
        r.add(a);
        r.add(b);
        r.add(bad);
        assertSame(b, r.current());
        assertSame(b, r.retry());
        assertEquals(Pluck.Status.RETRIED, b.status);
        assertSame(a, r.current());
        r.add(c);
        assertEquals(List.of(a, b, c), r.lastThree());
        assertSame(c, new Readings(List.of(a, b, bad, c)).current());
    }

    @Test public void oddReadingsAreFlagged() {
        Readings r = new Readings(new ArrayList<>());
        Pluck a = ok(100, 3), near = ok(119, 3), far = ok(160, 3), unsure = ok(160, .5);
        r.add(a);
        r.add(near);
        r.add(far);
        r.add(unsure);
        assertEquals(Pluck.Warning.NONE, a.warning);
        assertEquals(Pluck.Warning.NONE, near.warning);
        assertEquals(Pluck.Warning.JUMP, far.warning);
        assertEquals(Pluck.Warning.UNSURE, unsure.warning);
    }

    private static Pluck ok(double kgf, double margin) {
        Pluck p = new Pluck();
        p.status = Pluck.Status.OK;
        p.spoke = Spoke.TESTED;
        p.kgf = kgf;
        p.hz = Math.sqrt(kgf / Spoke.TESTED.kgf(1));
        p.margin = margin;
        return p;
    }
}
