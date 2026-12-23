package dev.primordia.core.galaxy;

import dev.primordia.core.terrain.DressingField;
import dev.primordia.core.terrain.Ground;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeSet;

/** Where a generated planet's {@link Site}s lie, and what their builders built with. Rolled once and kept in its recipe. */
public final class PlanetSites {
    private PlanetSites() {}

    /** A planet has one to three finds: one on half of them, two on three in ten, three on the rest. */
    public static final int FEWEST = 1, MOST = 3;
    /** Not on a landing's doorstep, nor out by the edge, nor in sight of one another. In blocks. */
    static final int FROM_PAD = 110, FROM_MIDDLE = 760, APART = 200, FROM_LAIR = 70;
    private static final int TRIES = 500;
    /**
     * Every kind found on land once, in the order of the deck's first round. Fixed: changing it changes the finds of every planet
     * nobody has landed on yet (a landed one keeps its own, in its recipe).
     */
    public static final List<Site.Kind> DECK;

    static {
        List<Site.Kind> deck = new ArrayList<>(List.of(Site.Kind.values()));
        deck.removeIf(Site.Kind::sunk); // dealt beside the deck, so the deal never moves
        Collections.shuffle(deck, new Random(0x5173D3A1L));
        DECK = List.copyOf(deck);
    }

    /**
     * How many cards in a row never repeat a kind, wherever they fall: the deck holds eighteen, and each shuffle keeps
     * the new round's first cards away from the old round's last three.
     */
    public static final int FRESH = 15;
    /** Places in the deal beyond this come round again; no galaxy has nearly so many planets. */
    static final int PLACES = 1 << 14;

    /**
     * How many finds a planet at a place in the deal is dealt: one at half the places, two at three in ten, three at
     * one in five. From the place alone, so the deal can be counted out without rolling a single planet.
     */
    public static int wanted(long place) {
        long h = Math.floorMod(place, PLACES) * 0x9E3779B97F4A7C15L + 0x6A09E667F3BCC909L;
        h = (h ^ h >>> 31) * 0xBF58476D1CE4E5B9L;
        double k = ((h ^ h >>> 29) >>> 11) * 0x1.0p-53;
        return k < 0.5 ? 1 : k < 0.8 ? 2 : 3;
    }

    /** The cards dealt before each place, counted out as far as is asked for. */
    private static int[] before = {0};
    /** The deck's order for each round of eighteen cards, worked out from the last; grown as far as is asked for. */
    private static final List<List<Site.Kind>> ROUNDS = new ArrayList<>(List.of(DECK));

    /**
     * The cards a planet is dealt, by its place in the deal: the next {@link #wanted} cards after the last planet's. The
     * deck is shuffled between rounds so the same few don't keep coming back together, and any {@link #FRESH} cards in
     * a row are of different kinds, so the planets met one after another don't repeat a find for a long while.
     *
     * @param place the planet's place in the deal ({@link Galaxy#deal}); a planet with none (a test planet) is dealt
     *              from its seed
     */
    public static synchronized List<Site.Kind> cards(long place) {
        int at = (int) Math.floorMod(place, PLACES);
        if (before.length <= at + 1) {
            int[] grown = java.util.Arrays.copyOf(before, Math.max(at + 2, before.length * 2));
            for (int i = before.length; i < grown.length; i++) grown[i] = grown[i - 1] + wanted(i - 1);
            before = grown;
        }
        List<Site.Kind> out = new ArrayList<>();
        for (int n = before[at]; n < before[at + 1]; n++) {
            int round = n / DECK.size();
            while (ROUNDS.size() <= round) ROUNDS.add(next(ROUNDS.get(ROUNDS.size() - 1), ROUNDS.size()));
            out.add(ROUNDS.get(round).get(n % DECK.size()));
        }
        return out;
    }

    /**
     * The next round's order. Any {@link #FRESH} cards in a row across the change take some from the end of one round
     * and j from the start of the next, so the next round's first j cards must come from the old round's first j + 3.
     * Its cards are drawn one at a time from a pool that starts with the old round's first four and gains its next
     * card before each draw.
     */
    private static List<Site.Kind> next(List<Site.Kind> last, int round) {
        Random r = new Random(0x2545F4914F6CDD1DL * (round + 1));
        int spare = DECK.size() - FRESH;
        List<Site.Kind> out = new ArrayList<>(DECK.size()), pool = new ArrayList<>(last.subList(0, spare + 1));
        for (int j = 0; j < DECK.size(); j++) {
            if (j > 0 && j + spare < last.size()) pool.add(last.get(j + spare));
            out.add(pool.remove(r.nextInt(pool.size())));
        }
        return List.copyOf(out);
    }

    /** As {@link #roll(PlanetRecipe, long)}, for a planet with no place in the deal: it is dealt from its seed. */
    public static List<Site> roll(PlanetRecipe planet) {
        return roll(planet, Math.floorMod(planet.seed() >>> 17, (long) PLACES));
    }

    /**
     * A planet's finds: one of each card it was dealt, in as many of its regions as can hold one. A planet with little
     * level dry ground may have fewer, or none, and a dock needs a sea; a card that can't be placed is lost, never
     * swapped for another, so the deal stays as it was counted out.
     */
    public static List<Site> roll(PlanetRecipe planet, long place) {
        Random r = new Random(new SplittableRandom(planet.seed() ^ 0x71374491428A2F98L).nextLong());
        Ground ground = new Ground(planet.script());
        DressingField dress = new DressingField(ground.field());
        List<Site.Kind> kinds = cards(place);
        List<Site> out = new ArrayList<>();
        Set<Integer> regions = new TreeSet<>();
        for (Site.Kind kind : kinds) place(planet, ground, dress, r, kind, out, regions).ifPresent(out::add);
        sea(planet, ground, dress, out).ifPresent(out::add);
        return out;
    }

    /** The three that lie under a sea. */
    public static final List<Site.Kind> SUNK = List.of(Site.Kind.DOME, Site.Kind.SHELL, Site.Kind.VENTS);
    /** How much water stands over the floor where one lies, at least and at most. */
    static final int SHALLOW = 12, DARK = 45;

    /** What lies under a planet's sea, if it has one deep enough: one find beside those it was dealt, by rolls of its own. */
    private static java.util.Optional<Site> sea(PlanetRecipe planet, Ground ground, DressingField dress, List<Site> out) {
        if (!planet.sea()) return java.util.Optional.empty();
        Random r = new Random(planet.seed() ^ 0x23EF65CD2F328943L);
        return place(planet, ground, dress, r, SUNK.get(r.nextInt(SUNK.size())), out, new TreeSet<>());
    }

    /** One find of a kind on a planet, wherever it fits, beside none other: for tests and the sample pictures. */
    public static java.util.Optional<Site> one(PlanetRecipe planet, Site.Kind kind) {
        Ground ground = new Ground(planet.script());
        return place(planet, ground, new DressingField(ground.field()), new Random(planet.seed() ^ kind.ordinal()), kind, List.of(), new TreeSet<>());
    }

    /** Where a find of a kind goes, if it goes anywhere: on a planet that already has {@code out}. */
    private static java.util.Optional<Site> place(PlanetRecipe planet, Ground ground, DressingField dress, Random r, Site.Kind kind, List<Site> out, Set<Integer> regions) {
        if ((kind == Site.Kind.DOCK || kind.sunk()) && !planet.sea()) return java.util.Optional.empty();
        for (int i = 0; i < TRIES; i++) {
            int x = r.nextInt(FROM_MIDDLE * 2 + 1) - FROM_MIDDLE, z = r.nextInt(FROM_MIDDLE * 2 + 1) - FROM_MIDDLE, turn = r.nextInt(4);
            if (!clear(planet, out, kind, x, z)) continue;
            int fits = -1;
            for (int t = 0; t < 4 && fits < 0; t++) if (lies(planet, ground, kind, x, z, (turn + t) % 4)) fits = (turn + t) % 4;
            if (fits < 0) continue;
            // For the first half of the tries, only in a region that has none yet.
            int region = dress.region(x, z, ground.height(x, z));
            if (i < TRIES / 2 && regions.contains(region)) continue;
            regions.add(region);
            return java.util.Optional.of(new Site(kind, x, z, fits, r.nextLong()));
        }
        return java.util.Optional.empty();
    }

    private static boolean clear(PlanetRecipe planet, List<Site> others, Site.Kind kind, int x, int z) {
        for (var pad : planet.script().pads()) if (Math.hypot(pad.x() - x, pad.z() - z) < Math.max(FROM_PAD, pad.radius() + kind.radius + 30)) return false;
        for (Site s : others) if (Math.hypot(s.x() - x, s.z() - z) < APART + Math.max(0, kind.radius - 22)) return false;
        if (Math.max(Math.abs(x), Math.abs(z)) + kind.radius >= PlanetRecipe.EDGE - 20) return false;
        return !planet.life().apex() || Math.hypot(planet.life().lairX() - x, planet.life().lairZ() - z) >= FROM_LAIR + Math.max(0, kind.radius - 22);
    }

    /** Whether the ground there is dry, and level enough to have been built on; a dock wants a shore on its east. */
    static boolean lies(PlanetRecipe planet, Ground ground, Site.Kind kind, int x, int z, int turn) {
        boolean fluid = !planet.fluid().equals("minecraft:air");
        if (kind == Site.Kind.DOCK) return shore(planet, ground, x, z, turn);
        double low = Double.MAX_VALUE, high = -Double.MAX_VALUE;
        // A long kind is looked at along its length, a round one across a square of nine.
        int[][] at = kind.wide > 0 ? along(kind, turn) : square(kind);
        for (int[] d : at) {
            int px = x + d[0], pz = z + d[1];
            double y = ground.height(px, pz);
            if (ground.field().fill(px, pz) != null) return false; // a pool in a crater
            if (kind.sunk()) {
                if (y > planet.seaLevel() - SHALLOW || y < planet.seaLevel() - DARK) return false;
            } else if (fluid && y <= planet.seaLevel() + 1 && kind != Site.Kind.CAUSEWAY) return false;
            low = Math.min(low, y);
            high = Math.max(high, y);
            if (high - low > kind.level) return false;
        }
        if (kind == Site.Kind.CAUSEWAY) {
            // Its arches stand on dry ground at the land end, and may span water further out.
            double mid = ground.height(x, z);
            return !fluid || mid > planet.seaLevel() + 1;
        }
        return kind.sunk() || !fluid || low > planet.seaLevel() + 1;
    }

    private static int[][] square(Site.Kind kind) {
        int[][] out = new int[9][];
        int k = 0;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) out[k++] = new int[]{dx * (kind.radius - 2), dz * (kind.radius - 2)};
        return out;
    }

    /** Every twelve blocks along a long kind, its middle line, turned. */
    private static int[][] along(Site.Kind kind, int turn) {
        List<int[]> out = new ArrayList<>();
        for (int a = -kind.radius + 2; a <= kind.radius - 2; a += 12) out.add(turn % 2 == 0 ? new int[]{a, 0} : new int[]{0, a});
        return out.toArray(new int[0][]);
    }

    /**
     * Whether a dock fits: its quay on dry land a little above the sea, and deep water a few steps out on the side it
     * faces ({@link SiteShapes}: east before it is turned).
     */
    private static boolean shore(PlanetRecipe planet, Ground ground, int x, int z, int turn) {
        int sea = planet.seaLevel();
        for (int s = -1; s <= 1; s++) { // the land end of the quay, across its width
            int[] side = turned(-6, s * 4, turn);
            double y = ground.height(x + side[0], z + side[1]);
            if (y <= sea + 1 || y > sea + 5 || ground.field().fill(x + side[0], z + side[1]) != null) return false;
        }
        for (int out = 6; out <= 12; out += 3) { // where the hull lies
            int[] at = turned(out, 0, turn);
            if (ground.height(x + at[0], z + at[1]) > sea - 4) return false;
        }
        return true;
    }

    /** A place on a site before it is turned, as it lies once it is; the same as {@link SiteShapes#build}'s. */
    static int[] turned(int x, int z, int turn) {
        return switch (Math.floorMod(turn, 4)) {
            case 0 -> new int[]{x, z};
            case 1 -> new int[]{-z, x};
            case 2 -> new int[]{-x, -z};
            default -> new int[]{z, -x};
        };
    }

    // ---- what they built with ----------------------------------------------------------------------------------

    /**
     * The blocks of a planet's lost builders.
     *
     * @param wall  has stairs too, named {@code stairs}
     * @param light what still burns there
     */
    public record Blocks(String wall, String stairs, String trim, String light) {}

    private static final List<Blocks> BUILDERS = List.of(
            new Blocks("minecraft:deepslate_bricks", "minecraft:deepslate_brick_stairs", "minecraft:chiseled_deepslate", "minecraft:pearlescent_froglight"),
            new Blocks("minecraft:polished_blackstone_bricks", "minecraft:polished_blackstone_brick_stairs", "minecraft:chiseled_polished_blackstone", "minecraft:shroomlight"),
            new Blocks("minecraft:stone_bricks", "minecraft:stone_brick_stairs", "minecraft:chiseled_stone_bricks", "minecraft:verdant_froglight"),
            new Blocks("minecraft:end_stone_bricks", "minecraft:end_stone_brick_stairs", "minecraft:purpur_pillar", "minecraft:pearlescent_froglight"),
            new Blocks("minecraft:prismarine_bricks", "minecraft:prismarine_brick_stairs", "minecraft:dark_prismarine", "minecraft:sea_lantern"),
            new Blocks("minecraft:mud_bricks", "minecraft:mud_brick_stairs", "minecraft:chiseled_red_sandstone", "minecraft:ochre_froglight"),
            new Blocks("minecraft:tuff_bricks", "minecraft:tuff_brick_stairs", "minecraft:chiseled_tuff_bricks", "minecraft:ochre_froglight"),
            new Blocks("minecraft:red_nether_bricks", "minecraft:red_nether_brick_stairs", "minecraft:chiseled_nether_bricks", "minecraft:shroomlight"));

    /** One people built all of a planet's ruins, and never of the ground's own blocks, or you would walk past them. */
    public static Blocks builders(PlanetRecipe planet) {
        Set<String> ground = planet.script().groundBlocks();
        List<Blocks> fit = BUILDERS.stream().filter(b -> !ground.contains(b.wall()) && !ground.contains(b.trim())).toList();
        List<Blocks> from = fit.isEmpty() ? BUILDERS : fit;
        return from.get(new SplittableRandom(planet.seed() ^ 0x59F111F1B605D019L).nextInt(from.size()));
    }
}
