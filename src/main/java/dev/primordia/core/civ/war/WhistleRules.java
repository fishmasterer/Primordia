package dev.primordia.core.civ.war;

/**
 * The Bone Whistle's orders to your guards (whistle-orders-design.md; research section 10 fix 1, win-routes 4.2, 5.3).
 */
public final class WhistleRules {
    private WhistleRules() {}

    /** Orders reach guards this close to you. */
    public static final int RANGE = 48;
    /** How far you can point a Move or Charge. */
    public static final int REACH = 64;
    /** An order lapses after 10 minutes. */
    public static final long LAPSE_TICKS = 10 * 60 * 20;

    public enum Order {
        MOVE("Move here", 8, true),
        FOLLOW("Follow me", 12, true),
        CHARGE("Charge", 16, true),
        HOLD("Hold", 4, false),
        POSTS("Back to posts", 0, false),
        CLOSE_UP("Close up", 4, false),
        SPREAD_OUT("Spread out", 8, false);

        public final String label;
        /** How far from the order's anchor a guard will fight. */
        public final int leash;
        /** Takes guards away from home, so it reaches at most the war party. */
        public final boolean takesParty;

        Order(String label, int leash, boolean takesParty) {
            this.label = label;
            this.leash = leash;
            this.takesParty = takesParty;
        }

        public static Order byIndex(int i) {
            Order[] all = values();
            return all[Math.floorMod(i, all.length)];
        }
    }

    /** How many of the guards in range an order reaches. */
    public static int reaches(Order o, int inRange, boolean martial) {
        return o.takesParty ? Math.min(inRange, SiegeRules.warParty(martial)) : inRange;
    }

    /** Blocks between the guards of a squad told to spread out. */
    public static final int APART = 5;

    /** Where the {@code i}th of a squad stands from its middle when spread out: rows of three. */
    public static int[] spread(int i) {
        return new int[] {(i % 3 - 1) * APART, (i / 3 - 1) * APART};
    }

    /** Whether an order still stands. */
    public static boolean stands(long issued, long now, boolean giverHere) {
        return giverHere && now - issued < LAPSE_TICKS;
    }

    /**
     * The radial wedge under the mouse, by angle from the screen centre ({@code dy} down is positive), the first wedge
     * centred straight up and the rest clockwise. Returns -1 near the centre.
     */
    public static int wedge(double dx, double dy, int wedges, double dead) {
        if (dx * dx + dy * dy < dead * dead) return -1;
        double a = Math.toDegrees(Math.atan2(dx, -dy)); // 0 up, 90 right
        double step = 360.0 / wedges;
        return Math.floorMod((int) Math.floor((a + step / 2) / step), wedges);
    }
}
