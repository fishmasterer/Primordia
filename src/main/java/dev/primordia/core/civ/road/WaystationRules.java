package dev.primordia.core.civ.road;

/**
 * Waystations growing into outposts (roads design, step 6): a post grows with the crates that pass it, so a busy road
 * looks busy and a dead route leaves a lonely post. Pure.
 */
public final class WaystationRules {
    private WaystationRules() {}

    /** A Waystation's stage. */
    public enum Stage {
        POST("Post"), REST_STOP("Rest stop"), OUTPOST("Outpost");

        public final String displayName;

        Stage(String displayName) {
            this.displayName = displayName;
        }

        public static Stage of(int ordinal) {
            return values()[Math.max(0, Math.min(values().length - 1, ordinal))];
        }
    }

    /** Crates past a post that make it a rest stop, and that let the town make it an outpost. */
    public static final int REST_STOP = 20, OUTPOST = 60;
    /** Materials an outpost costs. */
    public static final int OUTPOST_COST = 40;
    /** An outpost's guards come to an ambush this near, and how many. */
    public static final int GUARD_REACH = 64, GUARDS = 2;

    /** The stage a post grows to by itself after {@code crates}: a rest stop is free, an outpost is paid for. */
    public static Stage grown(Stage now, int crates) {
        if (now == Stage.POST && crates >= REST_STOP) return Stage.REST_STOP;
        return now;
    }

    /** Whether the town may pay to make it an outpost. */
    public static boolean mayRaiseOutpost(Stage now, int crates) {
        return now == Stage.REST_STOP && crates >= OUTPOST;
    }

    /** What the post's next stage needs, for its card. */
    public static String next(Stage now, int crates) {
        return switch (now) {
            case POST -> (REST_STOP - Math.min(crates, REST_STOP)) + " more crates to a rest stop";
            case REST_STOP -> crates >= OUTPOST ? "sneak-use to raise an outpost for " + OUTPOST_COST + " materials"
                    : (OUTPOST - crates) + " more crates, then " + OUTPOST_COST + " materials, to an outpost";
            case OUTPOST -> "fully grown";
        };
    }
}
