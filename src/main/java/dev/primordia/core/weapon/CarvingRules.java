package dev.primordia.core.weapon;

import dev.primordia.core.skill.Skill;
import dev.primordia.core.weapon.Piece.Family;
import dev.primordia.core.weapon.Piece.Slot;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.random.RandomGenerator;

/** What making and taking apart cost, give and teach, and what weapons a fight gives (docs/weapon-parts.md). */
public final class CarvingRules {
    private CarvingRules() {}

    public static final int CREATURE_TIER = 1, TRIBE_TIER = 2, TOWN_TIER = 3, CITY_WON_TIER = 4;

    /** What a player who leads a tribe or is past it may learn and make. Whoever has learned a piece keeps its tier, whatever becomes of their town. */
    public static int openTier(boolean town, boolean cityWon, Set<Piece> known) {
        int now = town ? cityWon ? CITY_WON_TIER : TOWN_TIER : TRIBE_TIER;
        return Math.max(now, known.stream().mapToInt(p -> p.tier).max().orElse(0));
    }

    /** The lang key of what opens a tier that is closed. */
    public static String closed(int tier) { return tier >= CITY_WON_TIER ? "tier_closed_4" : tier <= TRIBE_TIER ? "tier_closed_2" : "tier_closed"; }

    // ---- skill and stamina --------------------------------------------------------------------------------------

    /**
     * How sure a hand is with 0 in Carving, and with all of it: what the odds, the stamina and the learning reckon with. Everyone has
     * carved a little by the time they lead a tribe, so a first claw usually comes out plain.
     */
    public static final double FIRST_HAND = 20, BEST_HAND = 100;
    public static final int SALVAGE_STAMINA = 10;

    /** How sure the hand of somebody is who has come this far in {@link Skill#CARVING}. */
    public static double hand(double carving) {
        return FIRST_HAND + (BEST_HAND - FIRST_HAND) * Math.max(0, Math.min(Skill.TOP, carving)) / Skill.TOP;
    }

    /** What each point learned of a piece teaches of {@link Skill#CARVING}, in raw experience: ours. */
    public static final int TEACHES = 120;

    public static double maxStamina(double hand) { return 100 + 1.5 * hand; }

    public static int makeStamina(Design d) { return 10 + 5 * (d.topTier() - 1); }

    /** What {@code ticks} at home give back: all of it over a day. */
    public static double rest(double hand, long ticks) { return maxStamina(hand) * ticks / 24000; }

    // ---- materials ----------------------------------------------------------------------------------------------

    public static final int CHARCOAL = 1;

    /** Two of its material for the blade, one for each other piece, and three bones to bind it. */
    public static Map<Material, Integer> cost(Design d) {
        Map<Material, Integer> out = new EnumMap<>(Material.class);
        out.put(Material.BONE, 3);
        for (Piece p : d.pieces()) if (p.giant()) out.put(Material.GIANT, 1);
        else if (p != Piece.NO_SPUR) out.merge(Material.of(p.tier), p.slot == Slot.BLADE ? 2 : 1, Integer::sum);
        return out;
    }

    /** Pieces of any planet's mineral that stand in for one Netherite scrap somebody lacks. */
    public static final int MINERALS_FOR_SCRAP = 2;

    /** The minerals it takes where so much scrap is needed and somebody has less. */
    public static int minerals(int scrap, int has) { return MINERALS_FOR_SCRAP * Math.max(0, scrap - has); }

    /** What a weapon comes apart into. */
    public static Map<Material, Integer> remains(Design d) {
        Map<Material, Integer> out = new EnumMap<>(Material.class);
        out.put(Material.BONE, 2);
        if (d.topTier() > 1) out.put(Material.of(d.topTier()), 1);
        if (d.blade().giant()) out.put(Material.GIANT, 1); // it can always be bound anew
        return out;
    }

    // ---- learning -----------------------------------------------------------------------------------------------

    /** What is left of the points for a piece that isn't a blade when the one in its place in another family is learned in full. */
    static final double SHARED = .5;

    /** Points it takes to learn a piece; none for the nine of each family that everyone knows. {@link WeaponBook#needed} is what it takes someone. */
    public static int needed(Piece p) {
        return switch (p.tier) {
            case 1 -> 0;
            case 2 -> 25;
            case 3 -> 70;
            default -> 160;
        };
    }

    public static double pointsFromSalvage(Weapon w) { return 1 + (w.won() ? .11 : .02) * Weapon.worth(w.design()); }

    public static double pointsFromMaking(Design d) { return 1 + .05 * Weapon.worth(d); }

    // ---- prizes -------------------------------------------------------------------------------------------------

    /** One prize in this many is of a family the winner's own body can't wear. */
    private static final int UNFIT = 4;

    /** The family of a prize: mostly one of those the winner's body {@code fits}, and any when it fits none or nobody in particular wins it. */
    static Family prizeFamily(Set<Family> fits, RandomGenerator random) {
        List<Family> all = List.of(Family.values()), own = all.stream().filter(fits::contains).toList(), others = all.stream().filter(f -> !fits.contains(f)).toList();
        if (own.isEmpty() || others.isEmpty()) return pick(all, random);
        return pick(random.nextInt(UNFIT) == 0 ? others : own, random);
    }

    /** {@link #prize(Family, int, Set, RandomGenerator)} of a family for someone whose body {@code fits} these. */
    public static Design prize(Set<Family> fits, int tier, Set<Piece> known, RandomGenerator random) { return prize(prizeFamily(fits, random), tier, known, random); }

    /**
     * A design a foe of this tier would carry: its blade and most other pieces are of the tier, the rest one below. When it can, it has a
     * piece of that tier that isn't {@code known}, so a prize teaches something.
     */
    public static Design prize(Family family, int tier, Set<Piece> known, RandomGenerator random) {
        List<Piece> pieces = new ArrayList<>();
        for (Slot slot : Slot.values()) {
            int t = slot == Slot.BLADE || random.nextInt(3) > 0 ? tier : Math.max(1, tier - 1);
            pieces.add(pick(Piece.of(family, slot).stream().filter(p -> p.tier == t).toList(), random));
        }
        Design d = new Design(pieces.get(0), pieces.get(1), pieces.get(2), pieces.get(3));
        if (known.containsAll(d.pieces())) {
            List<Piece> lacking = java.util.Arrays.stream(Piece.values()).filter(p -> p.family == family && p.tier == tier && !p.giant() && !known.contains(p)).toList();
            if (!lacking.isEmpty()) d = d.with(pick(lacking, random));
        }
        for (Slot slot : Slot.values()) d = d.withSize(slot, Design.MIN_SIZE + random.nextInt(Design.MAX_SIZE - Design.MIN_SIZE + 1));
        return d;
    }

    /** A foe's weapon is as good as someone whose hand matches it would make. */
    public static Quality prizeQuality(Design d, RandomGenerator random) { return Quality.roll(Quality.difficulty(d), d, random); }

    /** A weapon settled before anyone owns it. */
    public record Prize(Design design, Quality quality) {}

    /** One weapon for so many beaten, and never more than this from one battle. */
    public static final int BEATEN_EACH = 8, MOST_SPOILS = 6;

    /** The tier of weapon a beaten troop of a tier, 1 to 6, may leave. Tier IV is only ever a prize. */
    public static int spoilTier(int troop) { return Math.max(1, Math.min(3, (troop + 1) / 2)); }

    /**
     * The weapons a battle leaves its winners, for all of them together. It changes no book: {@code Weapons.win} gives one to someone.
     *
     * @param beaten the tier of each troop beaten, 1 to 6, one entry for each. A last few under {@link #BEATEN_EACH} have that much of a chance
     * @param known  the pieces the winner knows, so a weapon can teach something new; empty when nobody in particular gets them
     * @param fits   the families the winner's body can wear, which most of them are of; empty when nobody in particular gets them
     */
    public static List<Prize> spoils(List<Integer> beaten, Set<Family> fits, Set<Piece> known, RandomGenerator random) {
        int n = beaten.size() / BEATEN_EACH + (random.nextInt(BEATEN_EACH) < beaten.size() % BEATEN_EACH ? 1 : 0);
        List<Prize> out = new ArrayList<>();
        for (int i = 0; i < Math.min(MOST_SPOILS, n); i++) {
            Design d = prize(fits, spoilTier(pick(beaten, random)), known, random);
            out.add(new Prize(d, prizeQuality(d, random)));
        }
        return out;
    }

    static <T> T pick(List<T> from, RandomGenerator random) { return from.get(random.nextInt(from.size())); }
}
