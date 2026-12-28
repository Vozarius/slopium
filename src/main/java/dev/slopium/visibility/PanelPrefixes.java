package dev.slopium.visibility;

import java.util.Arrays;

/** The first straight runs from one slot share an origin. Only submit the
 * uncovered tail. Reset at each board render, including separate shader passes. */
public final class PanelPrefixes {
    private final int[] lengths = new int[4 * 6];
    private final long[] styles = new long[4 * 6];
    private long position;
    private boolean active;

    public void begin(long pos) {
        Arrays.fill(lengths, 0);
        position = pos;
        active = true;
    }

    public void end() { active = false; }

    public int covered(long pos, int slot, int direction, int length) {
        return covered(pos, slot, direction, length, 0L);
    }

    /** A flash can change both colour and height between two links in one slot.
     * Preserve ordering by invalidating the prefix on every material transition. */
    public int covered(long pos, int slot, int direction, int length, long style) {
        if (!active || position != pos) return 0;
        int key = slot * 6 + direction;
        if (styles[key] != style) {
            styles[key] = style;
            lengths[key] = 0;
        }
        int prior = lengths[key];
        if (length > prior) lengths[key] = length;
        return Math.min(prior, length);
    }
}
