package dev.primordia.core.anim;

/**
 * A size that grows at once but shrinks only once the smaller size has held for {@link #SHRINK_AFTER_MS}, so a card
 * whose last line comes and goes (a status flickering, a value briefly empty) doesn't jump up and down.
 * Pattern from Jade's tooltip box (written fresh here). No Minecraft imports.
 */
public final class Settle {
    public static final long SHRINK_AFTER_MS = 500;

    private int size = -1;
    private int smallerWanted = -1;
    private long smallerSince;

    /** The size to draw now, given the size the content wants. */
    public int size(int wanted, long nowMs) {
        if (size < 0 || wanted >= size) {
            size = wanted;
            smallerWanted = -1;
        } else if (wanted != smallerWanted) {
            smallerWanted = wanted;
            smallerSince = nowMs;
        } else if (nowMs - smallerSince >= SHRINK_AFTER_MS) {
            size = wanted;
            smallerWanted = -1;
        }
        return size;
    }

    public void reset() {
        size = -1;
        smallerWanted = -1;
    }
}
