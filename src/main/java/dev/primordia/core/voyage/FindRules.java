package dev.primordia.core.voyage;

import dev.primordia.core.galaxy.DriveRange;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Site;
import dev.primordia.core.galaxy.Star;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * The six finds that do something (planets brief P3), and the share each player takes from a find's chest. Finding a
 * find is each player's ({@link SurveyRules}); using one is each team's, once, so a second team never comes to a spent
 * find. A team is a town, or a player with none. Pure; the game side is {@code neoforge.voyage.Finds}.
 */
public final class FindRules {
    private FindRules() {}

    /** What a find does when it is worked. */
    public enum Use {
        /** The observatory's sight glass charts one star the team hasn't, in range of this one. */
        CHART,
        /** The garden gives its strange plant's seeds. */
        SEED,
        /** The beacon, lit with fire, shows the planet's other finds to the team for a day. */
        LIGHT,
        /** The ring wakes a guardian for a team that steps in; beating it pays everyone in the ring. */
        GUARDIAN,
        /** The ice tomb, read with the Survey Lens, is a species for the journal. */
        SPECIMEN,
        /** The archive's one whole tablet names a star where a people lives. */
        CLUE
    }

    public static Optional<Use> use(Site.Kind kind) {
        return Optional.ofNullable(switch (kind) {
            case OBSERVATORY -> Use.CHART;
            case GARDEN -> Use.SEED;
            case BEACON -> Use.LIGHT;
            case RING -> Use.GUARDIAN;
            case ICE_TOMB -> Use.SPECIMEN;
            case ARCHIVE -> Use.CLUE;
            default -> null;
        });
    }

    /** Whether a kind is worked by right-clicking a block of its own; the ring wakes as you step in, the tomb takes the lens. */
    public static boolean byBlock(Site.Kind kind) {
        return use(kind).map(u -> u == Use.CHART || u == Use.SEED || u == Use.LIGHT || u == Use.CLUE).orElse(false);
    }

    // ---- what is kept ---------------------------------------------------------------------------------------------

    /** A team has used a planet's find number i: {@code USED} followed by it. Kept per team and planet. */
    public static final String USED = "used:";
    /** A player has taken their share of a find's chest: {@code LOOT} followed by its number. Kept with their firsts. */
    public static final String LOOT = "loot:";
    /** A player was in a ring when its champion fell, and was paid: {@code RING} followed by its number. Kept with their firsts. */
    public static final String RING = "ring:";

    // ---- the chest: a share for each player -----------------------------------------------------------------------

    /**
     * The seed of one player's share of one find's chest. Each player who opens it gets their own, and the same one
     * however often it is asked for, so there is no race to the chest and nothing to roll again.
     */
    public static long shareSeed(long planetSeed, int find, long findSeed, UUID player) {
        return new SplittableRandom(planetSeed * 0x9E3779B97F4A7C15L ^ findSeed ^ (long) find * 0xC2B2AE3D27D4EB4FL
                ^ player.getMostSignificantBits() * 31 ^ player.getLeastSignificantBits()).nextLong();
    }

    // ---- the observatory ------------------------------------------------------------------------------------------

    /** How far from its own star an observatory sees a star to chart: a drive of level four's hop. */
    public static final double SIGHT = DriveRange.of(4);

    /**
     * The star an observatory charts: the nearest the team hasn't charted, within {@link #SIGHT} of the planet's star.
     * The Gloam's stars are hidden from it. Empty when there is none left in sight.
     */
    public static OptionalInt chartable(Galaxy g, Star from, Set<Integer> charted) {
        return g.stars().stream().filter(s -> s.address() != from.address() && !charted.contains(s.address()) && !g.gloam(s) && s.distance(from) <= SIGHT)
                .min(Comparator.comparingDouble((Star s) -> s.distance(from)).thenComparingInt(Star::address))
                .map(s -> OptionalInt.of(s.address())).orElse(OptionalInt.empty());
    }

    // ---- the garden -----------------------------------------------------------------------------------------------

    /** How many of its seeds a garden gives a team. */
    public static final int SEEDS = 4;

    /** Plants a garden may grow: each a block, and the item that plants it. All are plants a colony's food web counts. */
    public static final List<String[]> GARDEN_PLANTS = List.of(
            new String[]{"minecraft:torchflower", "minecraft:torchflower_seeds"},
            new String[]{"minecraft:blue_orchid", "minecraft:blue_orchid"},
            new String[]{"minecraft:allium", "minecraft:allium"},
            new String[]{"minecraft:cornflower", "minecraft:cornflower"},
            new String[]{"minecraft:lily_of_the_valley", "minecraft:lily_of_the_valley"},
            new String[]{"minecraft:azure_bluet", "minecraft:azure_bluet"},
            new String[]{"minecraft:pink_petals", "minecraft:pink_petals"},
            new String[]{"minecraft:sweet_berry_bush", "minecraft:sweet_berries"},
            new String[]{"minecraft:azalea", "minecraft:azalea"},
            new String[]{"minecraft:flowering_azalea", "minecraft:flowering_azalea"},
            new String[]{"minecraft:cherry_sapling", "minecraft:cherry_sapling"});

    /**
     * The plant a garden grows, as {block, seed item}: one the planet grows nowhere else, so the garden is the only place
     * to get it. The same for the same garden.
     *
     * @param planetBlocks every block the planet's own ground and plants are made of
     */
    public static String[] gardenPlant(long findSeed, Set<String> planetBlocks) {
        List<String[]> fit = GARDEN_PLANTS.stream().filter(p -> !planetBlocks.contains(p[0])).toList();
        List<String[]> from = fit.isEmpty() ? GARDEN_PLANTS : fit;
        return from.get((int) Math.floorMod(new SplittableRandom(findSeed ^ 0x6A09E667F3BCC908L).nextLong(), (long) from.size()));
    }

    // ---- the beacon -----------------------------------------------------------------------------------------------

    /** How long a lit beacon shows a team the planet's finds: a day, in ticks. */
    public static final long BEACON_TICKS = 24000;

    /** Whether a team's beacon is lit now. */
    public static boolean lit(long until, long now) {
        return now < until;
    }

    // ---- the ring -------------------------------------------------------------------------------------------------

    /** What beating a ring's guardian pays each player in the ring, once each. */
    public static final int RING_DNA = 80;
    /** How long a guardian waits with nobody of its team in the ring before it goes back to sleep, in seconds. */
    public static final int RING_PATIENCE = 30;

    /** Why a ring doesn't wake for a player stepping in. */
    public enum Quiet {
        /** Their team has beaten this ring's guardian. */
        BEATEN,
        /** Another team's fight is on here. */
        BUSY,
        /** Their own team's fight is on already. */
        AWAKE
    }

    /**
     * Whether a ring wakes for a player of {@code team} who steps in.
     *
     * @param fighting the team whose fight is on, or null
     */
    public static Optional<Quiet> wakes(boolean beaten, UUID team, UUID fighting) {
        if (fighting != null) return Optional.of(fighting.equals(team) ? Quiet.AWAKE : Quiet.BUSY);
        if (beaten) return Optional.of(Quiet.BEATEN);
        return Optional.empty();
    }

    // ---- the ice tomb ---------------------------------------------------------------------------------------------

    /**
     * A planet's species are numbered from 0; the creature in an ice tomb is one that no longer lives there, so it is
     * numbered from here, by the find's number, and never meets a living one.
     */
    public static final int EXTINCT = 90;

    public static int extinct(int find) {
        return EXTINCT + find;
    }

    // ---- the archive ----------------------------------------------------------------------------------------------

    /** How far off a star an archive names for its people can be: past that, it names a nearer one with planets. */
    public static final double PEOPLE_WITHIN = 150;

    /**
     * The star an archive names: the nearest held by an empire the team hasn't charted, not too far off; failing that, the nearest star
     * with planets the team hasn't charted. Empty when the team knows them all.
     *
     * @param holders empire id by star address
     */
    public static OptionalInt clue(Galaxy g, Star from, Map<Integer, String> holders, Set<Integer> charted) {
        Comparator<Star> near = Comparator.comparingDouble((Star s) -> s.distance(from)).thenComparingInt(Star::address);
        Optional<Star> people = g.stars().stream().filter(s -> s.distance(from) <= PEOPLE_WITHIN && holders.containsKey(s.address()) && !charted.contains(s.address())).min(near);
        if (people.isEmpty())
            people = g.stars().stream().filter(s -> s.address() != from.address() && !s.planets().isEmpty() && !charted.contains(s.address())).min(near);
        return people.map(s -> OptionalInt.of(s.address())).orElse(OptionalInt.empty());
    }
}
