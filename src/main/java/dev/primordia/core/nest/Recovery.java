package dev.primordia.core.nest;

/**
 * A fainted companion getting well (Nest system design, "Fainting instead of death"): one day at a Nest on its food,
 * taken as the time goes, or two days in Storage with no Nest, for nothing. It goes twice as fast with a fed Healer at the Nest, or
 * wherever it is while the Sick bay of its owner's ship works. The two together are no faster than one,
 * but a Tide Cradle in that Sick bay makes it three times.
 */
public final class Recovery {
    private Recovery() {}

    public static final int TICKS = 24_000, FOOD = 20, STORAGE_TICKS = 48_000;
    /** How much faster a fed Healer or a Sick bay makes it. */
    public static final int CARED_SPEED = 2;
    /** And a Sick bay with a Tide Cradle in it. */
    public static final int CRADLED_SPEED = 3;
    /** The share of its health a creature wakes with. */
    public static final float WAKES_AT = 0.5f;
    private static final int TICKS_PER_FOOD = TICKS / FOOD;

    /** How fast it goes: by a fed Healer at its Nest, or the Sick bay of its owner's ship, with a Tide Cradle or without. */
    public static int speed(boolean healer, boolean sickBay, boolean cradle) {
        return sickBay && cradle ? CRADLED_SPEED : healer || sickBay ? CARED_SPEED : 1;
    }

    /** Where it stands: ticks left, food eaten so far, food taken in this step, and whether it now waits for food. */
    public record State(int left, int eaten, int took, boolean waits) {
        public boolean done() { return left <= 0; }
    }

    /** {@code ticks} at a Nest with {@code food} in its store. Each food point is eaten before the part of the day it pays for. */
    public static State atNest(int left, int eaten, int ticks, int food) {
        int took = 0;
        while (left > 0 && ticks > 0) {
            int done = Math.max(0, TICKS - left);
            if (eaten <= done / TICKS_PER_FOOD) {
                if (took >= food) return new State(left, eaten, took, true);
                eaten++;
                took++;
            }
            int n = Math.min(Math.min(ticks, left), TICKS_PER_FOOD - done % TICKS_PER_FOOD);
            left -= n;
            ticks -= n;
        }
        return new State(left, eaten, took, false);
    }

    /** Ticks left once its Nest is gone and the rest happens in Storage. */
    public static int intoStorage(int left) {
        return (int) Math.min(STORAGE_TICKS, (long) left * STORAGE_TICKS / TICKS);
    }
}
