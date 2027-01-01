package dev.primordia.core.progress;

/**
 * The creature-stage goal (0.10.0): alphas, the apex, play style and stage completion. See ROADMAP.md, "0.10.0".
 * Research: "Fix: make social play richer than a rhythm copy" (alphas, apex, play-style result).
 * Pure numbers, so the core tests can check them without Minecraft.
 */
public final class StageGoals {
    private StageGoals() {}

    // ---- ranks ---------------------------------------------------------------------------------------------

    /** The member of a spawn group that leads it: herds of three or more have an alpha. */
    public static final int ALPHA_HERD_SIZE = 3;
    /** After the first alpha of a species, an alpha's part sample drops this often, so alphas don't replace fossils. */
    public static final double ALPHA_REPEAT_SAMPLE_CHANCE = 0.25;

    /** A wild creature's standing. */
    public enum Rank {
        NORMAL("", 1.0, 1.0, 1.0),
        /** Leads a herd: bigger, tougher, an extra part from its biome, and twice the work to impress ({@code SocialRules.goal}). */
        ALPHA("Alpha", 1.25, 1.25, 1.0),
        /** The badlands apex. Fixed stats (not part-based): set by the fight model in the tests. */
        APEX("Apex", 1.0, 2.0, 0.5),
        /** A roaming giant of a biome's own species. Fixed stats, can't be impressed: see {@link GiantRules}. */
        GIANT("Giant", 1.0, GiantRules.SCALE, 0.0);

        public final String title;
        public final double healthMultiplier, scale, impressGain;

        Rank(String title, double health, double scale, double impressGain) {
            this.title = title;
            this.healthMultiplier = health;
            this.scale = scale;
            this.impressGain = impressGain;
        }

        /** A species' name with this rank in front: "Alpha Hobkin", or just "Hobkin" for an ordinary one. */
        public String named(String species) {
            return title.isEmpty() ? species : title + " " + species;
        }

        /** Whether {@code name} is {@code species} with a rank in front, so names the species' alpha, apex or giant. */
        public static boolean titled(String name, String species) {
            if (species == null || species.isEmpty()) return false;
            for (Rank r : values()) if (r != NORMAL && r.named(species).equals(name)) return true;
            return false;
        }

        public static Rank of(int ordinal) {
            Rank[] all = values();
            return ordinal >= 0 && ordinal < all.length ? all[ordinal] : NORMAL;
        }
    }

    // ---- the apex ------------------------------------------------------------------------------------------

    /**
     * Apex stats: a 60 to 120 second fight for a level-4 player with a bone weapon and a pack of three, by {@code FightModel} in
     * the tests, which knows its hide, phases and stagger bar. One heavy hit takes about a third of that player's health.
     */
    public static final double APEX_HEALTH = 370, APEX_ARMOUR = 20, APEX_TOUGHNESS = 12, APEX_ATTACK = 15;
    /** The charge: every few seconds it rushes a target in range, hitting harder and knocking back. */
    public static final int CHARGE_COOLDOWN_TICKS = 160, CHARGE_TICKS = 20;
    public static final double CHARGE_MIN = 4, CHARGE_MAX = 14, CHARGE_SPEED = 1.1, CHARGE_DAMAGE = 1.4, CHARGE_KNOCKBACK = 2.0;
    /** Extra DNA for dealing with the apex the first time, by either route. */
    public static final int APEX_DNA = 300;
    /** Part samples the apex leaves the first time: parts you don't have yet. */
    public static final int APEX_SAMPLES = 2;
    public static final double APEX_BAR_RANGE = 40;
    /** Standing gained with every species of the apex's biome (and the apex's own) when you calm it. */
    public static final int APEX_CALM_STANDING = 30;
    /** Friendly acts counted for calming the apex: a strong lean toward the Kindred play style. */
    public static final int APEX_CALM_ACTS = 10;
    /** How far a calmed apex comes to the defence of a player who calmed it. */
    public static final double APEX_GUARD_RANGE = 24;
    /** From this level on, the next fossil you dig holds the lair map (until 0.17.2 it was a 20% roll per fossil). */
    public static final int LAIR_MAP_LEVEL = 3;
    /** Whether a player's first map leads to one of the four easy lands ({@code Crown.Step.HOME}), or to the nearest of any. */
    public static final boolean FIRST_MAP_HOME = true;
    /** A lair map leads at least this far off, in blocks, so that there is a way to go: still on the map, which shows 256 each way. */
    public static final int LAIR_MAP_LEAST = 224;
    /** With one apex dealt with, one fossil in this many holds a map to the apex of another land. Those are optional. */
    public static final int HUNT_MAP_EVERY = 3;
    /** What each further land's apex pays, once per player: less than the stage's own. */
    public static final int HUNT_DNA = 100, HUNT_SAMPLES = 1;
    /** The lair is built and its apex appears when you come this close. */
    public static final int LAIR_WAKE_RANGE = 48;
    /** From this far it comes where the land about it is loaded already, so that it is there to be seen before one is near. */
    public static final int LAIR_SEEN_RANGE = 96;
    /** The ring of an Overworld lair built before lairs were arenas ({@code ArenaRules}). Those stay as they are. */
    public static final int OLD_LAIR_RADIUS = 7;

    /** Damage after armour and toughness (vanilla formula). */
    public static double afterArmour(double damage, double armour, double toughness) {
        double cut = Math.min(20, Math.max(armour / 5, armour - damage / (2 + toughness / 4))) / 25;
        return damage * (1 - cut);
    }

    // ---- play style ----------------------------------------------------------------------------------------

    /** One play style must outweigh the other by this much; otherwise you are Adaptive. */
    public static final double STYLE_MARGIN = 2.0;

    /** How you played the creature stage, and the ability it gives you. */
    public enum Style {
        NONE("", "", ""),
        KINDRED("Kindred", "Lullaby Call", "wild creatures nearby calm down and stop attacking for 30 seconds"),
        ADAPTIVE("Adaptive", "Rally Cry", "you and your pack nearby get Speed and Strength for 10 seconds"),
        HUNTER("Hunter", "Dread Roar", "wild creatures nearby are weakened, slowed and pushed back");

        public final String displayName, ability, effect;

        Style(String displayName, String ability, String effect) {
            this.displayName = displayName;
            this.ability = ability;
            this.effect = effect;
        }

        public static Style parse(String s) {
            for (Style t : values()) if (t.name().equalsIgnoreCase(s)) return t;
            return NONE;
        }
    }

    /** Your play style from what you did with wild creatures: befriends and gifts against kills. */
    public static Style style(int socialActs, int predatorActs) {
        if (predatorActs >= STYLE_MARGIN * Math.max(1, socialActs)) return Style.HUNTER;
        if (socialActs >= STYLE_MARGIN * Math.max(1, predatorActs)) return Style.KINDRED;
        return Style.ADAPTIVE;
    }

    /** The style ability's numbers. */
    public static final int ABILITY_COOLDOWN_TICKS = 1200, ABILITY_RADIUS = 12;
    public static final int CALM_TICKS = 600, RALLY_TICKS = 200, DREAD_TICKS = 160;

    // ---- stage completion ----------------------------------------------------------------------------------

    /** The creature stage is complete at the top level with the apex dealt with, by either route. */
    public static boolean complete(int level, boolean apexDealt) {
        return level >= DnaRewards.MAX_LEVEL && apexDealt;
    }
}
