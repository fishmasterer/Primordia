package dev.primordia.core.galaxy;

import dev.primordia.core.terrain.Dressing;
import dev.primordia.core.terrain.Land;
import dev.primordia.core.terrain.TerrainScript;

import java.util.List;

/**
 * The quiet world every galaxy hides (Spore parity C3): far out on an arm, a yellow star whose first planet is small,
 * blue and made of the overworld's own ground, with nothing on it but an empty campsite, a jukebox and a sign. Finding
 * it gives a badge and a line in the Journal, and nothing else. Worked out from the galaxy, so it is never saved: the
 * same seed hides it at the same star.
 */
public final class HiddenHome {
    private HiddenHome() {}

    /** Its biome and archetype: the overworld's colours over plain grass. */
    public static final String ARCHETYPE = "rolled_home";
    /** The first Survey Lens line, as saved among a player's firsts. */
    public static final String FIRST = "home";
    /** Where the camp is, from the landing pad at the middle, and how near counts as finding it. */
    public static final int CAMP_X = 22, CAMP_Z = 9, REACH = 7;
    public static final int SEA = 63;

    /** The star it is at: the core's farthest yellow star from the centre that has planets and no part in the story; -1 for none. */
    public static int star(Galaxy g) {
        Star best = null;
        double far = -1;
        for (Star s : g.core().stars()) {
            if (s.kind() != Star.Kind.YELLOW || s.role() != Star.Role.NONE || s.planets().isEmpty()) continue;
            double d = s.x() * s.x() + s.y() * s.y();
            if (d > far) {
                far = d;
                best = s;
            }
        }
        return best == null ? -1 : best.address();
    }

    public static boolean is(PlanetRecipe r) {
        return r.archetype().equals(ARCHETYPE);
    }

    /** The planet that stands in place of a rolled one: its id, name and seed, and everything else the overworld's. */
    public static PlanetRecipe planet(PlanetRecipe rolled) {
        long seed = rolled.seed();
        Land land = new Land(seed, 52, 67, 84, 220, 5, 40, 26, 0, 0, 0);
        Dressing dress = new Dressing("minecraft:grass_block", "minecraft:dirt", "minecraft:sand", SEA, List.of(
                new Dressing.Patch("minecraft:gravel", "", 0.06, 24)),
                "minecraft:stone", 1.7, List.of(), List.of(
                new Dressing.Thing("oak", Dressing.Shape.ROUND, "minecraft:oak_log", "minecraft:oak_leaves", 1.2, 4, 6, 0.45, 72, false),
                new Dressing.Thing("birch", Dressing.Shape.ROUND, "minecraft:birch_log", "minecraft:birch_leaves", 0.6, 5, 7, 0.3, 64, false),
                new Dressing.Thing("grass", Dressing.Shape.COVER, "minecraft:short_grass", "", 9, 1, 1, 1, 0, false),
                new Dressing.Thing("flowers", Dressing.Shape.COVER, "minecraft:dandelion", "", 1.5, 1, 1, 0.5, 48, false),
                new Dressing.Thing("poppies", Dressing.Shape.COVER, "minecraft:poppy", "", 1.2, 1, 1, 0.4, 40, false),
                new Dressing.Thing("weed", Dressing.Shape.COVER, "minecraft:seagrass", "", 4, 1, 1, 1, 0, true)));
        TerrainScript script = new TerrainScript(List.of(), List.of(new TerrainScript.Pad(0, 0, 16, 28, SEA + 3)), List.of(), land, dress);
        return new PlanetRecipe(rolled.id(), rolled.name(), seed, ARCHETYPE, 1.0, List.of(), SEA, "minecraft:water",
                new PlanetRecipe.Palette("minecraft:stone", "minecraft:grass_block", "minecraft:dirt"), 0x78A7FF, 0xC0D8FF,
                new PlanetRecipe.Ground(land.mid(), 0, 0, 0), script, PlanetRecipe.Life.NONE, "", List.of());
    }

    /** Whether someone at x, z on it has found the camp. */
    public static boolean atCamp(double x, double z) {
        double dx = x - CAMP_X, dz = z - CAMP_Z;
        return dx * dx + dz * dz <= REACH * REACH;
    }

    /** What a block of the camp is; the world picks the block. */
    public enum Part { GROUND, CANVAS, POLE, FIRE, JUKEBOX, SIGN, SEAT, AIR }

    /** The camp, block by block: y 0 is the first block above the ground at its middle. Later blocks replace earlier ones. */
    public static void camp(Sink out) {
        // Level ground and clear air over it.
        for (int x = -6; x <= 6; x++) for (int z = -5; z <= 5; z++) {
            if (x * x + z * z > 40) continue;
            out.put(x, -1, z, Part.GROUND);
            for (int y = 0; y <= 5; y++) out.put(x, y, z, Part.AIR);
        }
        // A small ridge tent to the west, open to the fire.
        for (int z = -1; z <= 1; z++) {
            out.put(-4, 0, z, Part.CANVAS);
            out.put(-2, 0, z, Part.CANVAS);
            out.put(-4, 1, z, Part.CANVAS);
            out.put(-2, 1, z, Part.CANVAS);
            out.put(-3, 2, z, Part.CANVAS);
        }
        out.put(-3, 0, -2, Part.POLE);
        out.put(-3, 1, -2, Part.POLE);
        // The fire, out, with logs to sit on.
        out.put(1, 0, 0, Part.FIRE);
        out.put(1, 0, 2, Part.SEAT);
        out.put(3, 0, 0, Part.SEAT);
        // The jukebox, and the sign beside it.
        out.put(1, 0, -3, Part.JUKEBOX);
        out.put(2, 0, -3, Part.SIGN);
    }

    @FunctionalInterface
    public interface Sink {
        void put(int x, int y, int z, Part part);
    }
}
