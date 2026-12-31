package dev.primordia.core.voyage;

import java.util.List;

/**
 * A planet's habitability (Galaxy design, "Colonies and climate"). One level for the whole planet, shared by every
 * team there: as high as its {@link Climate} allows and the filled rows of its {@link FoodWeb} hold. It
 * sets how many colonies the planet holds, what they make, what the ground looks like ({@link TerraLook}) and how fast
 * its hazards bite. Pure.
 */
public final class TerraRules {
    private TerraRules() {}

    /** A device works this close to a colony, and a colony's land (where life counts) reaches this far. */
    public static final int REACH = ColonyRules.NEAR;

    /** T0 to T3. The ids of old saves' stages are the ordinals, so the order must stay. */
    public enum Stage {
        BARREN("Barren", 1, 0, 4, 1, "Nothing grows. One colony of 4 buildings can hold on here.",
                "Nothing grows. One colony of each town, with 4 buildings, can hold on here."),
        SHELTERED("Sheltered", 1, 0, 6, 0.5, "Soil forms, colonies have room for 6 buildings, and the planet's hazards take twice as long to hurt.",
                "Soil forms, colonies have room for 6 buildings, and the planet's hazards take twice as long to hurt."),
        SETTLED("Settled", 2, 1, 12, 0.25, "Grass spreads. The planet holds 2 colonies of 12 buildings, and each makes 1 more lot a day.",
                "Grass spreads. Each town has room for 2 colonies of 12 buildings, and each colony makes 1 more lot a day."),
        LIVING("Living", 3, 2, 20, 0, "The whole planet is alive. It holds 3 colonies, each has room for 20 buildings and makes 2 more lots a day, and its hazards are gone.",
                "The whole planet is alive. Each town has room for 3 colonies, each colony has room for 20 buildings and makes 2 more lots a day, and the hazards are gone.");

        public final String title;
        /** Colonies that can work on the planet at once, counting every team's, or at the home star each town's ({@link HomeStar}). The rest sleep. */
        public final int colonies;
        /** Lots a day, and spice a dawn, it adds to each colony. */
        public final int lots;
        /**
         * Buildings each colony may have: Spore's 6, 12 and 20 for its three levels, and 4 of ours on land with none, as Spore caps a colony's buildings by the planet's level. Ones raised before
         * a planet fell stay standing; only new plans wait for the level to come back.
         */
        public final int buildings;
        /** How fast the planet's hazards fill the exposure meter: 1 is full speed, 0 is not at all. */
        public final double exposure;
        private final String gives, givesHome;

        Stage(String title, int colonies, int lots, int buildings, double exposure, String gives, String givesHome) {
            this.title = title;
            this.colonies = colonies;
            this.lots = lots;
            this.buildings = buildings;
            this.exposure = exposure;
            this.gives = gives;
            this.givesHome = givesHome;
        }

        /** What the level brings, in words. @param home on a planet of the home star, where each town has room of its own */
        public String gives(boolean home) {
            return home ? givesHome : gives;
        }

        public Stage next() {
            return this == LIVING ? LIVING : values()[ordinal() + 1];
        }

        public static Stage of(int level) {
            return values()[Math.max(0, Math.min(3, level))];
        }
    }

    /**
     * A planet's level after its climate or its life changed. It rises only as far as both the climate and the filled
     * rows allow. It falls only with the climate, which slips back once a row has stood empty for
     * {@link Climate#GRACE} dawns: a herd that wanders off for a day costs nothing.
     */
    public static Stage settle(Stage now, Climate climate, int rows) {
        int held = Math.max(rows, climate.rooted());
        return Stage.of(Math.max(Math.min(climate.level(), held), Math.min(now.ordinal(), climate.level())));
    }

    /**
     * How far the land of an outpost had come before 0.28 as one planet level: its points became Stirring at 3, Green
     * at 8 and Living at 15.
     */
    public static int oldStage(int points) {
        return points >= 15 ? 3 : points >= 8 ? 2 : points >= 3 ? 1 : 0;
    }

    /**
     * Whether the colony at {@code place} (0 is the oldest that shares its room, {@link HomeStar#sharing}) is awake. The rest sleep: they make nothing
     * and lose nothing until the planet can hold them again.
     */
    public static boolean awake(int place, Stage stage) {
        return place >= 0 && place < stage.colonies;
    }

    /** The colonies of a planet in the order they are kept awake: the oldest first. */
    public static List<Outpost> inOrder(java.util.Collection<Outpost> colonies) {
        return colonies.stream().sorted(java.util.Comparator.comparingLong(Outpost::founded)
                .thenComparing(Outpost::town).thenComparingInt(Outpost::number)).toList();
    }
}
