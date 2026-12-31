package dev.primordia.core.progress;

import java.util.Locale;
import java.util.Optional;

/**
 * How a part is unlocked in survival.
 *
 * @param type   where it comes from
 * @param where  for FOSSIL: a biome tag such as "minecraft:is_badlands", {@link #AT_DAWN} or {@link #DEEP_DOWN}; for LOOT: a loot table such as
 *               "minecraft:chests/desert_pyramid"; for MOB: an entity id such as "minecraft:goat"; empty otherwise
 * @param chance for LOOT: the chance per chest that a sample of this part is added
 */
public record UnlockRule(Type type, String where, double chance) {
    public enum Type {
        /** Every new player has it. */
        STARTER,
        /** Dug out of Fossil blocks in matching biomes. */
        FOSSIL,
        /** A Genetic Sample found in matching chests. */
        LOOT,
        /** A higher tier of a part: found by finding the tier below it again ({@code where} is that part's id). */
        REFINE,
        /** Worn only by creatures of other stars' planets: earned by befriending or hunting one that wears it. */
        ALIEN,
        /** The Space stage's weapon parts: learnt from a ship shot down or a hulk stripped. */
        SPACE,
        /** One animal or monster's own part: a Genetic Sample left by the mob {@code where} names ({@link MobParts}). */
        MOB,
        /** Only by command or datapack function. */
        NONE;

        public String id() { return name().toLowerCase(Locale.ROOT); }

        public static Optional<Type> parse(String s) {
            for (Type t : values()) if (t.id().equals(s)) return Optional.of(t);
            return Optional.empty();
        }
    }

    /** Places a FOSSIL's {@code where} may name that are no biome: under the open sky about dawn, and deep underground. */
    public static final String AT_DAWN = "primordia:at_dawn", DEEP_DOWN = "primordia:deep_down";

    public static final UnlockRule NONE = new UnlockRule(Type.NONE, "", 0);
    public static final UnlockRule ALIEN = new UnlockRule(Type.ALIEN, "", 0);
    public static final UnlockRule SPACE = new UnlockRule(Type.SPACE, "", 0);
    public static final UnlockRule STARTER = new UnlockRule(Type.STARTER, "", 0);

    public UnlockRule {
        if (where == null) where = "";
        chance = Math.max(0, Math.min(1, chance));
    }

    /** Whether lists of parts still to find leave it out: it has no route yet, or one far past where most players are. */
    public boolean secret() { return type == Type.NONE || type == Type.ALIEN || type == Type.SPACE; }

    /** A short player-facing hint, e.g. "Dig up fossils in badlands". */
    public String hint() {
        return switch (type) {
            case STARTER -> "Starter part";
            case FOSSIL -> where.equals(AT_DAWN) ? "Dig up fossils under the open sky at dawn"
                    : where.equals(DEEP_DOWN) ? "Dig up fossils in caves, below height 0" : "Dig up fossils in " + prettyTag(where);
            case LOOT -> "Find a sample in " + prettyTag(where) + " chests";
            case REFINE -> dev.primordia.core.part.PartTiers.tierOf(where) >= dev.primordia.core.part.PartTiers.FOUND_MAX
                    ? "Win a rival city whose species wears it" : "Find " + prettyPart(where) + " again";
            case ALIEN -> "Befriend or hunt a creature of another star that wears it";
            case SPACE -> "Shoot down a ship that fights you, or strip a hulk";
            case MOB -> "Hunt " + ("aeiou".indexOf(prettyTag(where).charAt(0)) >= 0 ? "an " : "a ") + prettyTag(where) + ", which leaves a sample now and then";
            case NONE -> where.isEmpty() ? "Can't be found in the world" : "Defeat or calm the apex in " + prettyTag(where);
        };
    }

    /** "primordia:arm_claw_t2" → "arm claw II". */
    static String prettyPart(String id) {
        String base = dev.primordia.core.part.PartTiers.baseOf(id);
        String s = base.contains(":") ? base.substring(base.indexOf(':') + 1) : base;
        int tier = dev.primordia.core.part.PartTiers.tierOf(id);
        return s.replace('_', ' ') + (tier > 1 ? " " + dev.primordia.core.part.PartTiers.numeral(tier) : "");
    }

    /** "minecraft:is_badlands" → "badlands", "minecraft:chests/desert_pyramid" → "desert pyramid". */
    static String prettyTag(String tag) {
        String s = tag.contains(":") ? tag.substring(tag.indexOf(':') + 1) : tag;
        if (s.contains("/")) s = s.substring(s.lastIndexOf('/') + 1);
        if (s.startsWith("is_")) s = s.substring(3);
        s = s.replace('_', ' ');
        return s.endsWith("ocean") ? "oceans" : s.endsWith("mountain") ? "mountains" : s.equals("shore") ? "beaches and rivers" : s;
    }
}
