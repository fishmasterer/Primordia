package dev.primordia.core.social;

/** A player's standing with a whole wild species, from -100 to +100. */
public final class Reputation {
    private Reputation() {}

    public static final int MIN = -100, MAX = 100;
    public static final int KILL = -15, KILL_ALPHA = -30, HIT = -3, BEFRIEND = 20, GIFT = 3, DEFEND = 10;

    public enum Band {
        HOSTILE("Hostile", 0xFFC8463C), WARY("Wary", 0xFFD98C3A), NEUTRAL("Neutral", 0xFF9FA4A8),
        FRIENDLY("Friendly", 0xFF8CC56A), ALLIED("Allied", 0xFF4FB07A);

        public final String displayName;
        /**
         * The band's colour, cold to warm. Every -100..100 meter (species standing, rival tribe and rival city
         * relation) is drawn with these five bands and colours (cohesion design, proposal B; docs/glossary.md).
         */
        public final int colour;

        Band(String displayName, int colour) {
            this.displayName = displayName;
            this.colour = colour;
        }

        /** Where the band starts on the -100..100 meter. */
        public int floor() {
            return switch (this) {
                case HOSTILE -> MIN;
                case WARY -> -49;
                case NEUTRAL -> -9;
                case FRIENDLY -> 30;
                case ALLIED -> 70;
            };
        }

        /** Rapport an Impress encounter starts at. */
        public int startingRapport() {
            return this == ALLIED ? 60 : this == FRIENDLY ? 30 : 0;
        }

        /** How far herbivores of this species flee from you (0 = they don't). */
        public float fleeDistance() {
            return switch (this) {
                case HOSTILE -> 24;
                case WARY -> 12;
                case NEUTRAL -> 8;
                default -> 0;
            };
        }

        /** Meat-eaters attack you on sight within this range (0 = they don't). */
        public double attackRange() {
            return switch (this) {
                case HOSTILE -> 16;
                case WARY -> 6;
                default -> 0;
            };
        }
    }

    public static Band band(int value) {
        if (value <= -50) return Band.HOSTILE;
        if (value <= -10) return Band.WARY;
        if (value < 30) return Band.NEUTRAL;
        if (value < 70) return Band.FRIENDLY;
        return Band.ALLIED;
    }

    // ---- what bands give, and the way back (combat-allies-reputation plan, R1 and R2) ---------------------

    /** Defending a species (killing what attacks one of them) pays {@link #DEFEND} at most this often a day. */
    public static final int DEFENDS_PER_DAY = 2;
    /** Standing below this climbs back each clean day, up to it (the edge of Wary). Good standing never fades. */
    public static final int FORGIVE_FLOOR = -10, FORGIVE_PER_DAY = 2;
    /** Allied: your Call display brings this many to fight beside you, this long, once a day per species. */
    public static final int CALL_HELPERS = 2, CALL_HELP_TICKS = 60 * 20;
    public static final double CALL_HELP_RANGE = 32;

    /** Whether a defend still pays today, after {@code defendsToday} already did. */
    public static boolean defendPays(int defendsToday) {
        return defendsToday < DEFENDS_PER_DAY;
    }

    /** Standing after {@code cleanDays} in-game days without hurting the species: bad standing fades, slowly. */
    public static int forgiven(int standing, long cleanDays) {
        if (standing >= FORGIVE_FLOOR || cleanDays <= 0) return standing;
        return (int) Math.min(FORGIVE_FLOOR, standing + FORGIVE_PER_DAY * Math.min(cleanDays, 1000));
    }

    /** Whether a species at this band answers your Call to fight beside you. */
    public static boolean answersCall(Band band) {
        return band == Band.ALLIED;
    }

    public static int clamp(int value) {
        return Math.max(MIN, Math.min(MAX, value));
    }
}
