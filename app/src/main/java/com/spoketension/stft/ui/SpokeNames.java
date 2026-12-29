package com.spoketension.stft.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The names used in the team's data: FL-01 is the first spoke on the left side of the front wheel. */
final class SpokeNames {
    private static final int PER_SIDE = 20;  // enough for a wheel with 40 spokes

    private SpokeNames() { }

    /** The first one is empty: any spoke. */
    static List<String> all(boolean rear) {
        List<String> out = new ArrayList<>();
        out.add("");
        for (String side : new String[]{"L", "R"})
            for (int i = 1; i <= PER_SIDE; i++) out.add(String.format(Locale.ROOT, "%s%s-%02d", rear ? "B" : "F", side, i));
        return out;
    }
}
