package dev.primordia.core.remains;

import dev.primordia.core.remains.RemainsRules.Family;

import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * What Keepsakes do in the tribe (creature loot, step 3): a tip on a vanilla tool, a Horn Keepsake that carries its
 * species' call, and the Trophy Rack beside the Totem. Each effect is small, about one enchantment level.
 */
public final class KeepsakeUses {
    private KeepsakeUses() {}

    /** The kinds of vanilla gear a Keepsake can tip at a smithing table. */
    public enum Gear { SWORD, AXE, PICKAXE, SHOVEL, HOE, TRIDENT, BOW, CROSSBOW, SHIELD, CHESTPLATE, BOOTS }

    /** Whether a Keepsake of this family can tip this gear, and so which tip effect it gets. */
    public static boolean tips(Family f, Gear g) {
        return switch (f) {
            case FANG -> g == Gear.SWORD || g == Gear.AXE || g == Gear.TRIDENT;
            case CLAW -> g == Gear.HOE || g == Gear.AXE;
            case HORN -> g == Gear.PICKAXE;
            case PLATE -> g == Gear.SHIELD;
            case HIDE -> g == Gear.CHESTPLATE;
            case QUILL -> g == Gear.BOW || g == Gear.CROSSBOW;
            case FEATHER -> g == Gear.BOOTS;
            case GLAND -> g == Gear.SWORD || g == Gear.AXE || g == Gear.PICKAXE || g == Gear.SHOVEL || g == Gear.HOE || g == Gear.TRIDENT;
        };
    }

    /** What the tip does, for the tooltip. */
    public static String tipEffect(Family f, boolean fin) {
        return switch (f) {
            case FANG -> "Hits cause a short bleed";
            case CLAW -> "Harvests crops and leaves faster";
            case HORN -> "Hits knock back a little";
            case PLATE -> "Blocks with less knockback";
            case HIDE -> "Its species notices you later";
            case QUILL -> "Arrows slow the target briefly";
            case FEATHER -> fin ? "Swim a little faster" : "Fall more gently";
            case GLAND -> "Hits make the target glow";
        };
    }

    /** Fang tip: ticks of bleed (poison) per hit. */
    public static final int BLEED_TICKS = 60;
    /** Gland tip: ticks the target glows. */
    public static final int GLOW_TICKS = 100;
    /** Quill tip: ticks of slowness from an arrow. */
    public static final int SLOW_TICKS = 40;
    /** Horn tip: extra knockback strength. */
    public static final double HORN_KNOCKBACK = 0.4;
    /** Claw tip: dig speed on crops and leaves. */
    public static final float CLAW_SPEED = 1.5f;
    /** Plate tip: knockback kept while blocking. */
    public static final double PLATE_KNOCKBACK = 0.6;
    /** Hide tip: the share of its species' flee distance left. */
    public static final double HIDE_NOTICE = 0.5;
    /** Feather tip: fall damage kept. Fin tip: added water movement efficiency. */
    public static final double FEATHER_FALL = 0.6, FIN_SWIM = 0.33;

    // ---- the species call ---------------------------------------------------------------------------------

    /** A Horn Keepsake blown near its species: how long they stay receptive (ticks) and the rapport they start with. */
    public static final int CALL_TICKS = 20 * 60;
    public static final int CALL_RAPPORT = 15;
    public static final int CALL_COOLDOWN = 20 * 10;
    public static final double CALL_RANGE = 32;

    // ---- the Trophy Rack ----------------------------------------------------------------------------------

    /** Keepsakes one rack holds. */
    public static final int RACK_SLOTS = 3;
    /** How far from its Totem a rack still counts, and how far from the rack the tribe feels it. */
    public static final double RACK_TOTEM_RANGE = 16, RACK_REACH = 48;

    /** The tribe-wide bonus a hung Keepsake gives, by family. */
    public static String rackBonus(Family f) {
        return switch (f) {
            case FANG -> "Members hit 10% harder";
            case CLAW -> "Members move 5% faster";
            case HORN -> "Members resist knockback";
            case PLATE -> "Members gain 2 armour";
            case HIDE -> "Members gain 2 hearts";
            case QUILL -> "Members knock foes back";
            case FEATHER -> "Members fall 2 blocks safely";
            case GLAND -> "Members notice foes further off";
        };
    }

    /** The families a rack's Keepsakes give: each family counts once, so three fangs are one fang. */
    public static Set<Family> rackFamilies(Collection<Family> hung) {
        Set<Family> out = EnumSet.noneOf(Family.class);
        int n = 0;
        for (Family f : hung) {
            if (f == null || n++ >= RACK_SLOTS) continue;
            out.add(f);
        }
        return out;
    }

    // ---- towns (step 4) -----------------------------------------------------------------------------------

    /** A rack on town land drops this much Cheer per hung Keepsake, once a day, for members near it. */
    public static final int RACK_CHEER = 1;
    /** How near the rack a member must be for its Cheer. */
    public static final int RACK_CHEER_REACH = 16;

    /** What a Keepsake is worth, before any city's taste: rarer creatures give rarer pieces. */
    public static int baseWorth(RemainsRules.Rank rank) {
        return switch (rank) {
            case ORDINARY -> 1;
            case ALPHA -> 2;
            case GIANT, APEX -> 3;
        };
    }

    /** How a city your town holds came to you: Coin (a partner), Lantern (kindred) or Blade (occupied); NONE otherwise. */
    public enum CityMark { NONE, COIN, LANTERN, BLADE }

    /**
     * Money a city's market keeper pays for a Keepsake. Coin cities take anything at a fair rate (double). Blade
     * cities pay triple for Taken fangs, claws and horns; Lantern cities triple for Given feathers, fins and glands.
     * Anyone else pays the base worth.
     */
    public static int cityPrice(CityMark mark, Family f, Keepsakes.Stamp stamp, RemainsRules.Rank rank) {
        int base = baseWorth(rank);
        return switch (mark) {
            case COIN -> base * 2;
            case BLADE -> stamp == Keepsakes.Stamp.TAKEN && (f == Family.FANG || f == Family.CLAW || f == Family.HORN) ? base * 3 : base;
            case LANTERN -> stamp == Keepsakes.Stamp.GIVEN && (f == Family.FEATHER || f == Family.GLAND) ? base * 3 : base;
            case NONE -> base;
        };
    }

    /** Families from several racks of one tribe, each once, in a stable order. */
    public static List<Family> tribeFamilies(Collection<Set<Family>> racks) {
        Set<Family> out = new LinkedHashSet<>();
        for (Family f : Family.values()) for (Set<Family> r : racks) if (r.contains(f)) out.add(f);
        return List.copyOf(out);
    }

    // ---- the tooltip ------------------------------------------------------------------------------------------

    /** The gear a family tips, as words: "a sword, axe or trident". */
    public static String gearWords(Family f) {
        List<String> names = new java.util.ArrayList<>();
        for (Gear g : Gear.values()) if (tips(f, g)) names.add(g.name().toLowerCase(java.util.Locale.ROOT));
        if (names.isEmpty()) return "";
        String last = names.remove(names.size() - 1);
        String first = names.isEmpty() ? last : String.join(", ", names) + " or " + last;
        boolean vowel = "aeiou".indexOf(first.charAt(0)) >= 0;
        return (vowel ? "an " : "a ") + first;
    }

    /**
     * What a Keepsake can be used for, one line each, for its tooltip (playtest: Sky wanted the uses on the item,
     * not only in the journal). The journal line and the horn call are added by the item itself, which also puts the money's name for [money].
     */
    public static List<String> usesFor(Family f, boolean fin, Keepsakes.Stamp stamp, RemainsRules.Rank rank) {
        List<String> out = new java.util.ArrayList<>();
        out.add("Smithing table, with string: tips " + gearWords(f) + " (" + tipEffect(f, fin).toLowerCase(java.util.Locale.ROOT) + ")");
        out.add("Trophy Rack by your Totem: " + rackBonus(f).toLowerCase(java.util.Locale.ROOT) + "; in a town, Cheer");
        int worth = baseWorth(rank);
        out.add("Town Chest: " + worth + " wealth");
        int best = 0;
        CityMark bestMark = CityMark.COIN;
        for (CityMark m : CityMark.values()) {
            int p = cityPrice(m, f, stamp, rank);
            if (p > best) { best = p; bestMark = m; }
        }
        String who = switch (bestMark) {
            case BLADE -> "Blade cities";
            case LANTERN -> "Lantern cities";
            default -> "Coin cities";
        };
        out.add("Market keeper: up to " + best + " [money] (" + who + " pay most)");
        out.add("Every piece of a species: \"Know its body\" and its colours in the editor");
        return out;
    }
}
