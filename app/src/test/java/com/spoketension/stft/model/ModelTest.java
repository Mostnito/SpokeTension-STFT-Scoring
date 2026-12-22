package com.spoketension.stft.model;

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
        p.kgf = kgf;
        p.margin = margin;
        return p;
    }
}
