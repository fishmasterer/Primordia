package dev.primordia.core.social;

/** A player's standing with a whole wild species, from -100 to +100. */
public final class Reputation {
    private Reputation() {}

    public static final int MIN = -100, MAX = 100;
    public static final int KILL = -15, KILL_ALPHA = -30, HIT = -3, BEFRIEND = 20, GIFT = 3, DEFEND = 10;

    public enum Band {
        HOSTILE("Hostile"), WARY("Wary"), NEUTRAL("Neutral"), FRIENDLY("Friendly"), ALLIED("Allied");

        public final String displayName;

        Band(String displayName) { this.displayName = displayName; }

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

    public static int clamp(int value) {
        return Math.max(MIN, Math.min(MAX, value));
    }
}
