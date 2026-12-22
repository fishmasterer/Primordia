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

    public static final int FEWEST = 3, MOST = 5;
    /** Not on a landing's doorstep, nor out by the edge, nor in sight of one another. In blocks. */
    static final int FROM_PAD = 110, FROM_MIDDLE = 760, APART = 200, FROM_LAIR = 70;
    private static final int TRIES = 500;

    /**
     * A planet's sites: no two of a kind, and in as many of its regions as can hold one. A planet with little level dry
     * ground may have fewer, or none.
     */
    public static List<Site> roll(PlanetRecipe planet) {
        Random r = new Random(new SplittableRandom(planet.seed() ^ 0x71374491428A2F98L).nextLong());
        Ground ground = new Ground(planet.script());
        DressingField dress = new DressingField(ground.field());
        List<Site.Kind> kinds = new ArrayList<>(List.of(Site.Kind.values()));
        Collections.shuffle(kinds, r);
        int want = FEWEST + r.nextInt(MOST - FEWEST + 1);
        List<Site> out = new ArrayList<>();
        Set<Integer> regions = new TreeSet<>();
        for (int i = 0; i < TRIES && out.size() < want; i++) {
            int x = r.nextInt(FROM_MIDDLE * 2 + 1) - FROM_MIDDLE, z = r.nextInt(FROM_MIDDLE * 2 + 1) - FROM_MIDDLE;
            Site.Kind kind = kinds.get(out.size());
            if (!clear(planet, out, x, z) || !lies(planet, ground, kind, x, z)) continue;
            // For the first half of the tries, only in a region that has none yet.
            int region = dress.region(x, z, ground.height(x, z));
            if (i < TRIES / 2 && regions.contains(region)) continue;
            regions.add(region);
            out.add(new Site(kind, x, z, r.nextInt(4), r.nextLong()));
        }
        return out;
    }

    private static boolean clear(PlanetRecipe planet, List<Site> others, int x, int z) {
        for (var pad : planet.script().pads()) if (Math.hypot(pad.x() - x, pad.z() - z) < FROM_PAD) return false;
        for (Site s : others) if (Math.hypot(s.x() - x, s.z() - z) < APART) return false;
        return !planet.life().apex() || Math.hypot(planet.life().lairX() - x, planet.life().lairZ() - z) >= FROM_LAIR;
    }

    /** Whether the ground there is dry, and level enough to have been built on. */
    private static boolean lies(PlanetRecipe planet, Ground ground, Site.Kind kind, int x, int z) {
        double low = Double.MAX_VALUE, high = -Double.MAX_VALUE;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            double y = ground.height(x + dx * (kind.radius - 2), z + dz * (kind.radius - 2));
            if (ground.field().fill(x + dx * (kind.radius - 2), z + dz * (kind.radius - 2)) != null) return false; // a pool in a crater
            low = Math.min(low, y);
            high = Math.max(high, y);
            if (high - low > kind.level) return false;
        }
        boolean fluid = !planet.fluid().equals("minecraft:air");
        return !fluid || low > planet.seaLevel() + 1;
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
