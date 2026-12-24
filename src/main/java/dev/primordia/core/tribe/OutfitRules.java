package dev.primordia.core.tribe;

import dev.primordia.core.lineage.Path;

import java.util.List;
import java.util.Optional;

/**
 * Tribe outfits (Spore's tribal outfits, made from Minecraft's own armour): four Hide pieces worn in the armour slots,
 * each threaded at a Smithing Table with one bead that gives points in one of three stats. Pure numbers, so the core
 * tests can check them; {@code neoforge.tribe.Outfits} applies them.
 *
 * <ul>
 *   <li>A bead's grade (I, II or III, from copper, gold or emerald) is its points: a full set of grade III beads is
 *       {@link #MAX_POINTS} points.</li>
 *   <li>Each point is {@link #PER_POINT} (2.5%): Prowess adds that much to the damage the wearer deals; Charisma to what
 *       the chief's deeds warm a rival tribe; Gathering is that chance of one more of each item from a fully grown
 *       crop, cocoa pod, berry bush or nether wart; Hardiness adds that much to the wearer's most health. On a tribe member, each point also adds {@link #PER_POINT} to the matching job skills.</li>
 *   <li>Four pieces with the same bead are a matched outfit: the members following the wearer get
 *       {@link #PARTY_SHARE} of its points too (Spore dresses the whole tribe; here the chief's party shares it).</li>
 * </ul>
 * Invented numbers, test at checkpoint.
 */
public final class OutfitRules {
    private OutfitRules() {}

    /** The stat a bead gives, and the path whose colour and icon it shares (docs/glossary.md, "The three paths"). */
    public enum Stat {
        /** Fighting: a fang bead. */
        PROWESS("prowess", "fang_bead", Path.AGGRESSIVE),
        /** Dealing with rivals and trading: a feather bead. */
        CHARISMA("charisma", "feather_bead", Path.PEACEFUL),
        /** Gathering, farming and mining: a seed bead. */
        GATHERING("gathering", "seed_bead", Path.MIDDLE),
        /** Staying on your feet: a stone bead. Everyone's, so it has no path of its own. */
        HARDINESS("hardiness", "stone_bead", Path.NONE);

        /** Saved id, also the attribute's path ("primordia:prowess"). Never rename. */
        public final String id;
        /** The bead item's path. */
        public final String bead;
        public final Path path;

        Stat(String id, String bead, Path path) {
            this.id = id;
            this.bead = bead;
            this.path = path;
        }

        public static Optional<Stat> parse(String id) {
            for (Stat s : values()) if (s.id.equals(id)) return Optional.of(s);
            return Optional.empty();
        }

        public static Optional<Stat> ofBead(String beadPath) {
            for (Stat s : values()) if (s.bead.equals(beadPath)) return Optional.of(s);
            return Optional.empty();
        }
    }

    /** Bead grades: copper, gold, emerald. */
    public static final int MIN_GRADE = 1, MAX_GRADE = 3;
    /** Outfit pieces: head, chest, legs, feet. */
    public static final int PIECES = 4;
    public static final int MAX_POINTS = MAX_GRADE * PIECES;
    /** What one point is worth (2.5%). */
    public static final double PER_POINT = 0.025;
    /** The share of a matched outfit's points its wearer's party gets. */
    public static final double PARTY_SHARE = 0.5;

    /** Points a bead of this grade gives. Out-of-range grades are clamped. */
    public static int points(int grade) {
        return Math.max(MIN_GRADE, Math.min(MAX_GRADE, grade));
    }

    /** The bonus, as a fraction, from this many points (12 points is 0.30). */
    public static double bonus(double points) {
        return Math.max(0, points) * PER_POINT;
    }

    /** Damage dealt by a wearer of this much Prowess. */
    public static double damage(double base, double prowess) {
        return base * (1 + bonus(prowess));
    }

    /**
     * A chief's deed that warms a rival by {@code delta}, with this much Charisma. Only warmth grows: a positive change
     * is raised by the bonus, rounded up so any Charisma counts, and a cooling change is left as it is.
     */
    public static int warmth(int delta, double charisma) {
        if (delta <= 0 || charisma <= 0) return delta;
        return (int) Math.ceil(delta * (1 + bonus(charisma)) - 1e-9);
    }

    /**
     * How many extra items a harvest of {@code count} gives a wearer with this much Gathering: each item has the bonus
     * as its chance of one more. {@code roll} gives a number in [0, 1) per item.
     */
    public static int extraItems(int count, double gathering, java.util.function.DoubleSupplier roll) {
        double chance = Math.min(1, bonus(gathering));
        if (chance <= 0) return 0;
        int extra = 0;
        for (int i = 0; i < count; i++) if (roll.getAsDouble() < chance) extra++;
        return extra;
    }

    /** The stat that helps a member in this job, if any. */
    public static Optional<Stat> statFor(String job) {
        return switch (job) {
            case dev.primordia.core.sim.Roles.HUNTER, dev.primordia.core.sim.Roles.GUARD -> Optional.of(Stat.PROWESS);
            case dev.primordia.core.sim.Roles.TRADER -> Optional.of(Stat.CHARISMA);
            case dev.primordia.core.sim.Roles.GATHERER, dev.primordia.core.sim.Roles.BUILDER -> Optional.of(Stat.GATHERING);
            default -> job.equals(dev.primordia.core.job.JobCatalogue.MINER) ? Optional.of(Stat.GATHERING) : Optional.empty();
        };
    }

    /** A member's job skill with its outfit: raised by the bonus of the matching stat's points, never past the cap. */
    public static double skill(double skill, double points) {
        return Math.min(RoleSkills.MAX, skill + bonus(points));
    }

    /** The stat every piece shares when all four pieces carry the same bead, if they do. {@code null} is an unbeaded or missing piece. */
    public static Optional<Stat> matched(List<Stat> pieces) {
        if (pieces.size() != PIECES) return Optional.empty();
        Stat first = pieces.get(0);
        for (Stat s : pieces) if (s == null || s != first) return Optional.empty();
        return Optional.of(first);
    }

    /** The points a matched outfit of this many points gives each member of its wearer's party (rounded down). */
    public static int partyPoints(double points) {
        return (int) Math.floor(Math.max(0, points) * PARTY_SHARE);
    }
}
