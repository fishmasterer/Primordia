package dev.primordia.core.voyage;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;

/**
 * Relics (Spore parity C2): rare things left on the planets, each one of a set of five, each with a few words of the
 * galaxy's past. Where they lie follows from the world's seed and the planet's id, so the same world always has the
 * same relics; each is found once for each team, so teams never race for them. Pure; the game side is
 * {@code neoforge.voyage.RelicHunt}. Names are placeholders.
 */
public final class Relics {
    private Relics() {}

    /** Relics in a set. */
    public static final int PER_SET = 5;
    /** What a relic sells for at a Trade Post, in credits. */
    public static final int SELL_PRICE = 2_000;
    /** DNA a finished set pays, once. */
    public static final int SET_DNA = 150;
    /** How likely a generated planet's site is to hold a relic, in hundredths. */
    public static final int SITE_CHANCE = 40;
    /** One planet with life in this many has a relic buried away from its sites, which the Survey Lens points to. */
    public static final int BURIED_ONE_IN = 3;
    /** Where nothing lives there is always one, and in one of so many planets a second: a dead world is a digger's. */
    public static final int DEAD_SECOND_ONE_IN = 2;
    /** How near you must stand to a buried relic for the lens to bring it up. */
    public static final int DIG_RANGE = 4;

    /**
     * What a finished set gives that nothing else does. Ship paint is any colour already, and structure pieces are not
     * unlocks, so those sets of the brief give a line of the Forgeheart's speech instead.
     */
    public enum Reward {
        /** A module maker's licence: the Gloam's, which nobody sells, or one that otherwise takes an alliance. */
        LICENCE,
        /** A line of the Forgeheart's speech, heard at the hearth, about what the set was. */
        KILN_LINE
    }

    /** The sets. Each has five relics, named in the lang file as {@code relic.<set>.<n>}. */
    public enum Set {
        STAR_MAPS(Reward.KILN_LINE, "relic.star_maps"),
        DEAD_EMPIRES(Reward.KILN_LINE, "relic.dead_empires"),
        GLOAM_PARTS(Reward.LICENCE, "gloam"),
        OLD_SEEDS(Reward.KILN_LINE, "relic.old_seeds"),
        FIRST_TOOLS(Reward.KILN_LINE, "relic.first_tools"),
        SONG_STONES(Reward.KILN_LINE, "relic.song_stones"),
        DRIFT_GLASS(Reward.KILN_LINE, "relic.drift_glass"),
        BONE_FLUTES(Reward.KILN_LINE, "relic.bone_flutes"),
        KILN_ASH(Reward.KILN_LINE, "relic.kiln_ash"),
        LOST_SHIPS(Reward.LICENCE, "tessellate");

        public final Reward reward;
        /** What it gives: a maker's id, whose every module it licenses, or a speech line's key. */
        public final String gives;

        Set(Reward reward, String gives) {
            this.reward = reward;
            this.gives = gives;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<Set> byId(String id) {
            for (Set s : values()) if (s.id().equals(id)) return Optional.of(s);
            return Optional.empty();
        }
    }

    /** Every relic id, as {@code <set>.<n>} with n from 1. */
    public static List<String> all() {
        List<String> out = new ArrayList<>();
        for (Set s : Set.values()) for (int i = 1; i <= PER_SET; i++) out.add(s.id() + "." + i);
        return out;
    }

    public static boolean valid(String relic) {
        return all().contains(relic);
    }

    /** The set a relic belongs to. */
    public static Optional<Set> setOf(String relic) {
        int dot = relic.lastIndexOf('.');
        return dot < 0 || !valid(relic) ? Optional.empty() : Set.byId(relic.substring(0, dot));
    }

    // ---- where they lie ----------------------------------------------------------------------------------------

    /** What kind of ground a planet has for things to be buried in: a story planet's holds none. */
    public enum Ground { STORY, LIVING, DEAD }

    /** Where a relic lies. */
    public enum Where {
        /** At one of a generated planet's sites: found by reaching it. */
        SITE,
        /** At a planet's Waymark: found by taking its mark. */
        WAYMARK,
        /** Under the ground away from anything: the Survey Lens points to it, and brings it up from close by. */
        BURIED
    }

    /**
     * One relic on one planet.
     *
     * @param key   the same for this spot on every server with this seed: {@code where} and an index, so a team finds it once
     * @param index for a site, which one; otherwise 0
     * @param x     for a buried one, where it lies; otherwise 0
     */
    public record Placed(String relic, Where where, int index, int x, int z) {
        public String key() {
            return where.name().toLowerCase(Locale.ROOT) + ":" + index;
        }
    }

    /**
     * The relics of one planet.
     *
     * @param sites   how many sites the planet's recipe has
     * @param waymark whether it has a Waymark (story planets but the Kiln)
     * @param life    whether anything lives there
     * @param edge    half the width of its charted area, for a buried relic's spot
     */
    public static List<Placed> on(long worldSeed, String planetId, int sites, boolean waymark, Ground ground, int edge) {
        Random r = new Random(SpiceRules.mix(worldSeed * 31 + planetId.hashCode()) ^ 0x5E11C5L);
        List<String> all = all();
        List<Placed> out = new ArrayList<>();
        for (int i = 0; i < sites; i++) if (r.nextInt(100) < SITE_CHANCE) out.add(new Placed(all.get(r.nextInt(all.size())), Where.SITE, i, 0, 0));
        if (waymark) out.add(new Placed(all.get(r.nextInt(all.size())), Where.WAYMARK, 0, 0, 0));
        int buried = switch (ground) {
            case STORY -> 0;
            case LIVING -> r.nextInt(BURIED_ONE_IN) == 0 ? 1 : 0;
            case DEAD -> r.nextInt(DEAD_SECOND_ONE_IN) == 0 ? 2 : 1;
        };
        for (int i = 0; i < buried; i++) {
            int reach = Math.max(32, edge / 2);
            out.add(new Placed(all.get(r.nextInt(all.size())), Where.BURIED, i, r.nextInt(2 * reach + 1) - reach, r.nextInt(2 * reach + 1) - reach));
        }
        return out;
    }

    // ---- what they are worth -----------------------------------------------------------------------------------

    /** How much standing a relic given as a rare gift adds, by the empire's temperament: Scholars most. */
    public static int giftWorth(String temperament) {
        return switch (temperament) {
            case "scholar" -> 12;
            case "minstrel", "envoy" -> 8;
            case "warlike" -> 3;
            default -> 6;
        };
    }

    /** What an empire of this temperament pays for a relic: Scholars pay half again. */
    public static int price(String temperament) {
        return temperament.equals("scholar") ? SELL_PRICE * 3 / 2 : SELL_PRICE;
    }

    /** The sets a team has finished, from the relics it has found. */
    public static List<Set> finished(Collection<String> found) {
        List<Set> out = new ArrayList<>();
        for (Set s : Set.values()) {
            boolean all = true;
            for (int i = 1; i <= PER_SET; i++) all &= found.contains(s.id() + "." + i);
            if (all) out.add(s);
        }
        return out;
    }

    /** How many of a set's relics a team has found. */
    public static int count(Set s, Collection<String> found) {
        int n = 0;
        for (int i = 1; i <= PER_SET; i++) if (found.contains(s.id() + "." + i)) n++;
        return n;
    }

    /** The extra lines of the Forgeheart's speech a team's finished sets open, as keys under {@code primordia.kiln.voice.}. */
    public static List<String> kilnLines(Collection<String> found) {
        return finished(found).stream().filter(s -> s.reward == Reward.KILN_LINE).map(s -> s.gives).toList();
    }
}
