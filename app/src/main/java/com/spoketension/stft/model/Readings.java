package com.spoketension.stft.model;

import java.util.ArrayList;
import java.util.List;

/** The plucks of one spoke in one session and the rules around them: the latest good one counts, Retry goes back one. */
public final class Readings {
    /** Below this the runner-up tone is a real possibility. Flags 9 of the 198 front clips, 3 of the 6 that were over 10 % off. */
    static final double UNSURE_MARGIN = .8;
    static final double JUMP = .20;

    private final List<Pluck> all = new ArrayList<>();

    public Readings(List<Pluck> stored) {
        all.addAll(stored);
    }

    /** Oldest first. */
    public List<Pluck> all() {
        return all;
    }

    /** Sets the warning of an OK pluck and adds it. */
    public void add(Pluck p) {
        if (p.status == Pluck.Status.OK) {
            Pluck before = current();
            if (p.margin < UNSURE_MARGIN) p.warning = Pluck.Warning.UNSURE;
            else if (before != null && Math.abs(p.kgf / before.kgf - 1) > JUMP) p.warning = Pluck.Warning.JUMP;
        }
        all.add(p);
    }

    /** The reading that counts: the latest OK one, or null. */
    public Pluck current() {
        for (int i = all.size() - 1; i >= 0; i--) if (all.get(i).status == Pluck.Status.OK) return all.get(i);
        return null;
    }

    /** Stops counting the current reading and returns it (null if there is none). The one before takes its place. */
    public Pluck retry() {
        Pluck p = current();
        if (p != null) p.status = Pluck.Status.RETRIED;
        return p;
    }

    /** The last three plucks that gave a number, oldest first, including retried ones. */
    public List<Pluck> lastThree() {
        List<Pluck> out = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0 && out.size() < 3; i--)
            if (all.get(i).status != Pluck.Status.REJECTED) out.add(0, all.get(i));
        return out;
    }
}
