package dev.primordia.core.tribe;

/**
 * Party commands: the chief leads the members following them (picked with the Bone Whistle, or everyone under
 * Follow) and points the whistle at what they should do, like selecting tribe members and clicking a target in
 * Spore's tribal stage. This is what makes the Tribe stage hands-on; Civilization orders guards at city scale.
 */
public final class PartyRules {
    private PartyRules() {}

    /** What a party was pointed at. */
    public enum Kind {
        /** An animal, a rival's member or a monster: the party fights it; a kill's meat goes to the Totem. */
        ATTACK("attack"),
        /** Ripe food, grass or water: the party gathers round it and sends the food to the Totem. */
        GATHER("gather here"),
        /** A barrel or chest in a rival camp: the party raids its food, and the rival takes it badly. */
        STEAL("raid that store"),
        /** Anywhere else: the party goes there and holds. */
        GO("hold there");

        private final String words;

        Kind(String words) { this.words = words; }

        public String words() { return words; }
    }

    /** How far from the chief a member still hears the whistle. */
    public static final int RANGE = 32;
    /** How long a command lasts before the party falls back in behind the chief. */
    public static final int GO_TICKS = 1_200, GATHER_TICKS = 1_800, STEAL_TICKS = 600;
    /** How far round the pointed spot the party looks for food to gather. */
    public static final int GATHER_RADIUS = 6;
    /** Food items one member carries off a raided store per trip. */
    public static final int STEAL_ITEMS = 8;

    /**
     * A hunt the chief leads with kin: food from its kills counts double and goes straight to the Totem, past the
     * daily intake cap (core gameplay plan, step 2, "lead a hunt"), so the food chore is the stage's best activity.
     */
    public static final int LED_HUNT_MULTIPLIER = 2;

    /** Food points a kill on a led hunt sends to the Totem. */
    public static int ledHuntFood(int food) {
        return Math.max(0, food) * LED_HUNT_MULTIPLIER;
    }

    public static int ticks(Kind k) {
        return switch (k) {
            case GATHER -> GATHER_TICKS;
            case STEAL -> STEAL_TICKS;
            case ATTACK, GO -> GO_TICKS;
        };
    }

    /** The chat line for a command: "3 members: gather here". */
    public static String announce(int members, Kind k) {
        return (members == 1 ? "1 member" : members + " members") + ": " + k.words();
    }

    /** What to tell the chief who whistles with nobody following. */
    public static final String NO_PARTY = "No one follows you: pick members with the whistle, or set the tribe to Follow";
}
