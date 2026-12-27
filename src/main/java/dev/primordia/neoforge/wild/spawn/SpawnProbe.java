package dev.primordia.neoforge.wild.spawn;

import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.core.wild.spawn.SpawnConditions;
import dev.primordia.core.wild.spawn.SpawnPoint;
import dev.primordia.core.wild.spawn.TimeOfDay;
import dev.primordia.core.wild.spawn.Weather;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Looks at one column of the world and turns what it finds into {@link SpawnConditions} for the core rules: the
 * ground surface, a cave floor below it, the water surface, a point under water, a perch, and the cave floors.
 */
public final class SpawnProbe {
    private SpawnProbe() {}

    /** How high a perch must stand above the ground beside it to count as a cliff edge. */
    static final int PERCH_DROP = 8;
    /** A floor this far under the ground, where no daylight comes, is a cave's. */
    static final int CAVE_DEPTH = 8;
    /** A cave is measured no higher than this. */
    static final int ROOM = 24;

    /**
     * The biome id a biome's species are keyed on. A planet has several regions, each a biome of its own, but one
     * set of species: every biome with the planet's tag answers with the planet's home biome, so its four species
     * are the same in its crater fields as on its plains.
     */
    public static String biomeId(Holder<Biome> biome) {
        String id = biome.unwrapKey().map(k -> k.location().toString()).orElse("unknown");
        for (var entry : dev.primordia.neoforge.voyage.Planets.all().entrySet()) {
            var life = entry.getValue().life();
            if (life.biome().isEmpty() || life.biome().equals(id)) continue;
            // A planet with no life of its own names no tag; its regions carry is_<planet> all the same.
            ResourceLocation planet = ResourceLocation.tryParse(entry.getKey());
            ResourceLocation tag = !life.tag().isEmpty() ? ResourceLocation.tryParse(life.tag())
                    : planet == null ? null : ResourceLocation.fromNamespaceAndPath(planet.getNamespace(), "is_" + planet.getPath());
            if (tag != null && biome.is(TagKey.create(Registries.BIOME, tag))) return life.biome();
        }
        return id;
    }

    /** Whether a biome has a tag, by tag id without the {@code #}. */
    public static Predicate<String> biomeTags(Holder<Biome> biome) {
        return tag -> {
            ResourceLocation rl = ResourceLocation.tryParse(tag);
            return rl != null && biome.is(TagKey.create(Registries.BIOME, rl));
        };
    }

    public static TimeOfDay time(ServerLevel level) {
        return level.dimensionType().hasFixedTime() ? null : TimeOfDay.of(dev.primordia.neoforge.worldgen.PlanetDays.hours(level));
    }

    public static Weather weather(ServerLevel level) {
        return level.isThundering() ? Weather.THUNDER : level.isRaining() ? Weather.RAIN : Weather.CLEAR;
    }

    /** The weather at a column: on a generated planet, its storm there if any. */
    public static Weather weather(ServerLevel level, int x, int z) {
        if (!(level instanceof dev.primordia.neoforge.worldgen.PlanetLevel)) return weather(level);
        return switch (dev.primordia.neoforge.worldgen.PlanetWeathers.kindAt(level, new net.minecraft.core.BlockPos(x, 64, z))) {
            case THUNDER -> Weather.THUNDER;
            case RAIN -> Weather.RAIN;
            default -> Weather.CLEAR;
        };
    }

    /** The conditions in the column at x, z between two heights (scanned top down). */
    public static SpawnConditions conditions(ServerLevel level, int x, int z, int bottomY, int topY) {
        return new SpawnConditions(time(level), weather(level, x, z), points(level, x, z, bottomY, topY));
    }

    /** Spawn points in a column: up to two land points (surface and cave floor), up to two cave floors, water surface, deepest water, perches. */
    public static List<SpawnPoint> points(ServerLevel level, int x, int z, int bottomY, int topY) {
        bottomY = Math.max(bottomY, level.getMinBuildHeight() + 1);
        topY = Math.min(topY, level.getMaxBuildHeight() - 2);
        List<SpawnPoint> out = new ArrayList<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int land = 0, caves = level.dimensionType().hasCeiling() ? 2 : 0; // under a roof nothing counts as a cave
        boolean surface = false;
        int waterTop = Integer.MIN_VALUE; // top of the water body being scanned, if any
        for (int y = topY; y >= bottomY - 1; y--) {
            pos.set(x, y, z);
            BlockState state = level.getBlockState(pos);
            boolean water = y >= bottomY && level.getFluidState(pos).is(FluidTags.WATER);
            if (water) {
                if (waterTop == Integer.MIN_VALUE) {
                    waterTop = y;
                    if (!surface && level.getBlockState(pos.above()).isAir()) {
                        out.add(point(level, Niche.Context.SURFACE, pos.immutable(), 1, false));
                        surface = true;
                    }
                }
                continue;
            }
            if (waterTop != Integer.MIN_VALUE) { // just left a body of water: its deepest block is y + 1
                out.add(point(level, Niche.Context.WATER, new BlockPos(x, y + 1, z), waterTop - y, false));
                waterTop = Integer.MIN_VALUE;
            }
            if (y < bottomY) break;
            if (land >= 2 && caves >= 2 || !state.getCollisionShape(level, pos).isEmpty() || !level.getFluidState(pos).isEmpty()) continue;
            BlockPos below = pos.below();
            BlockState ground = level.getBlockState(below);
            if (!ground.isFaceSturdy(level, below, Direction.UP) && !ground.is(BlockTags.LEAVES)) continue;
            if (!level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()) continue;
            BlockPos at = pos.immutable();
            boolean perch = isPerch(level, at, ground);
            boolean open = land < 2; // floors below these are only looked at for caves
            if (open && !ground.is(BlockTags.LEAVES)) {
                out.add(point(level, Niche.Context.LAND, at, 0, perch));
                land++;
            }
            if (open && perch) out.add(point(level, Niche.Context.AIR, at, 0, true));
            if (caves < 2 && inCave(level, at)) {
                out.add(point(level, Niche.Context.CAVE, at, room(level, at), perch));
                caves++;
            }
            y--; // the block below is solid
        }
        return out;
    }

    /** Whether a spot is deep in the ground: far under the top of the land, and no daylight reaches it. In a world with a roof nothing is. */
    public static boolean inCave(ServerLevel level, BlockPos at) {
        return !level.dimensionType().hasCeiling() && level.getBrightness(net.minecraft.world.level.LightLayer.SKY, at) == 0
                && level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, at.getX(), at.getZ()) - at.getY() >= CAVE_DEPTH;
    }

    /** How high the room over a cave's floor is, up to {@value #ROOM}. */
    private static int room(ServerLevel level, BlockPos at) {
        int n = 0;
        while (n < ROOM && level.getBlockState(at.above(n)).getCollisionShape(level, at.above(n)).isEmpty()) n++;
        return n;
    }

    /** Leaves, or a spot with a drop of at least {@link #PERCH_DROP} blocks beside it. */
    static boolean isPerch(ServerLevel level, BlockPos at, BlockState ground) {
        if (ground.is(BlockTags.LEAVES)) return true;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos side = at.relative(d, 2);
            boolean drop = true;
            for (int i = 0; i <= PERCH_DROP && drop; i++)
                if (!level.getBlockState(side.below(i)).getCollisionShape(level, side.below(i)).isEmpty()) drop = false;
            if (drop) return true;
        }
        return false;
    }

    public static SpawnPoint point(ServerLevel level, Niche.Context context, BlockPos pos, int depth, boolean perch) {
        BlockState below = level.getBlockState(pos.below());
        Map<String, Boolean> near = new HashMap<>(), fluids = new HashMap<>();
        return new SpawnPoint(context, pos.getY(), level.getMaxLocalRawBrightness(pos), context != Niche.Context.CAVE && depth > 1 ? openWater(level, pos) : level.canSeeSky(pos), depth, perch,
                id -> blockIs(below, id),
                id -> near.computeIfAbsent(id, k -> scan(level, pos, 4, 2, s -> blockIs(s, k))),
                id -> fluids.computeIfAbsent(id, k -> scanFluid(level, pos, k)));
    }

    /** Whether water has only the sky over it: a sea or a lake, not a flooded cave. Ice over it changes nothing. Light under water doesn't tell. */
    static boolean openWater(ServerLevel level, BlockPos pos) {
        BlockPos.MutableBlockPos p = pos.mutable();
        while (level.getFluidState(p).is(FluidTags.WATER) || level.getBlockState(p).is(BlockTags.ICE)) p.move(Direction.UP);
        return level.canSeeSky(p);
    }

    static boolean blockIs(BlockState state, String id) {
        if (id.startsWith("#")) {
            ResourceLocation rl = ResourceLocation.tryParse(id.substring(1));
            return rl != null && state.is(TagKey.create(Registries.BLOCK, rl));
        }
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals(id);
    }

    static boolean scan(ServerLevel level, BlockPos at, int r, int h, Predicate<BlockState> test) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dy = -h; dy <= h; dy++)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    p.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz);
                    if (level.isLoaded(p) && test.test(level.getBlockState(p))) return true;
                }
        return false;
    }

    static boolean scanFluid(ServerLevel level, BlockPos at, String fluid) {
        TagKey<net.minecraft.world.level.material.Fluid> tag = switch (fluid) {
            case "water" -> FluidTags.WATER;
            case "lava" -> FluidTags.LAVA;
            default -> null;
        };
        if (tag == null) return false;
        return scan(level, at, 8, 3, s -> s.getFluidState().is(tag));
    }
}
