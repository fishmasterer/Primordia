package dev.primordia.neoforge.nest;

import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.nest.NestPlace;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.tribe.CampGround;
import dev.primordia.neoforge.tribe.TribeGoals;
import dev.primordia.neoforge.wild.CaveMeals;
import dev.primordia.neoforge.wild.SeaMeals;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SeaPickleBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * The layer a Nest stands in on the server (docs/nest.md, "A home in any layer"): read from the blocks round it by the
 * rules of {@link NestPlace}, and what its residents walk on and find to eat there.
 */
public final class NestPlaces {
    private NestPlaces() {}

    /** The layer a Nest at {@code pos} is in, or would be. Only loaded ground is read. */
    public static Dwelling at(ServerLevel level, BlockPos pos) {
        return NestPlace.of(water(level, pos), sky(level, pos), rock(level, pos));
    }

    /** Water from the Nest up. Its own block counts when there is water on it, as an old Nest keeps an air pocket. */
    private static int water(Level level, BlockPos pos) {
        int n = 0;
        while (n < NestPlace.REEF_DEPTH && under(level, pos.above(n + 1))) n++;
        return n == 0 ? 0 : n + 1;
    }

    /** In the water, or part of a Totem on the Nest with water beside it: a camp in the sea is still in the sea. */
    private static boolean under(Level level, BlockPos p) {
        if (!(level.getBlockState(p).getBlock() instanceof dev.primordia.neoforge.tribe.TotemBlock)) return level.getFluidState(p).is(FluidTags.WATER);
        for (Direction d : Direction.Plane.HORIZONTAL) if (level.getFluidState(p.relative(d)).is(FluidTags.WATER)) return true;
        return false;
    }

    private static boolean sky(Level level, BlockPos pos) {
        return !level.dimensionType().hasSkyLight() || level.getBrightness(LightLayer.SKY, pos.above()) > 0 || level.getBrightness(LightLayer.SKY, pos) > 0;
    }

    /** The fewest solid blocks over the Nest and four spots round it, counted no further than matters. */
    private static int rock(Level level, BlockPos pos) {
        int least = over(level, pos);
        for (Direction d : Direction.Plane.HORIZONTAL) if (least >= NestPlace.DEN_ROCK) least = Math.min(least, over(level, pos.relative(d, NestPlace.DEN_SIDES)));
        return least;
    }

    private static int over(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return NestPlace.DEN_ROCK;
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()), n = 0;
        BlockPos.MutableBlockPos p = pos.mutable();
        for (int y = pos.getY() + 1; y < top && n < NestPlace.DEN_ROCK; y++) if (level.getBlockState(p.setY(y)).isSolidRender(level, p)) n++;
        return n;
    }

    // ---- where one may stand -------------------------------------------------------------------------------------

    /** Why no Nest may stand at {@code pos} because of its layer, as a {@code primordia.msg.} key, or "". */
    static String refusal(ServerLevel level, BlockPos pos) {
        Dwelling place = at(level, pos);
        return NestPlace.refusal(place, place == Dwelling.WATER && monumentNear(level, pos), place == Dwelling.UNDERGROUND && level.getBiome(pos).is(Biomes.DEEP_DARK));
    }

    /** Whether an ocean monument stands within {@link NestPlace#MONUMENT} blocks. Only the few chunks that could hold one are asked. */
    private static boolean monumentNear(ServerLevel level, BlockPos pos) {
        var monument = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(BuiltinStructures.OCEAN_MONUMENT);
        var set = level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).get(BuiltinStructureSets.OCEAN_MONUMENTS);
        if (monument == null || set == null || !(set.placement() instanceof RandomSpreadStructurePlacement spread)
                || !level.getServer().getWorldData().worldGenOptions().generateStructures()) return false;
        long seed = level.getChunkSource().getGeneratorState().getLevelSeed();
        ChunkPos at = new ChunkPos(pos);
        int far = NestPlace.MONUMENT / 16 + 4; // a monument reaches some three chunks out from its own
        Set<ChunkPos> could = new HashSet<>();
        for (int dx : new int[]{-far, 0, far}) for (int dz : new int[]{-far, 0, far}) could.add(spread.getPotentialStructureChunk(seed, at.x + dx, at.z + dz));
        for (ChunkPos c : could) {
            if (c.getChessboardDistance(at) > far) continue;
            StructureStart start = level.getChunk(c.x, c.z, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(monument);
            if (start != null && start.isValid() && start.getBoundingBox().inflatedBy(NestPlace.MONUMENT).isInside(pos)) return true;
        }
        return false;
    }

    // ---- the ground ----------------------------------------------------------------------------------------------

    /**
     * A spot of a Nest's ground in the column {@code dx, dz} off it: on the land there, over the seabed for a Reef Nest,
     * and for a Den the floor nearest to it that can be walked to. Empty where nothing is loaded or can be reached.
     */
    static Optional<BlockPos> spot(ServerLevel level, NestBlockEntity nest, int dx, int dz) {
        BlockPos at = nest.getBlockPos().offset(dx, 0, dz);
        if (!level.isLoaded(at)) return Optional.empty();
        return switch (nest.place()) {
            case WATER -> Optional.of(level.getHeightmapPos(Heightmap.Types.OCEAN_FLOOR, at).above()).filter(p -> level.getFluidState(p).is(FluidTags.WATER));
            case UNDERGROUND -> floors(level, nest).nearest(at, Set.of());
            case LAND, AIR -> Optional.of(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at));
        };
    }

    /** A spot to walk to on a round, {@code r} blocks out at angle {@code a}; nearer in where the ground ends before that, as in a small bay. */
    static Optional<BlockPos> round(ServerLevel level, NestBlockEntity nest, double a, double r) {
        Optional<BlockPos> p = Optional.empty();
        for (double d = r; p.isEmpty() && d >= 4; d /= 2) p = spot(level, nest, (int) Math.round(Math.cos(a) * d), (int) Math.round(Math.sin(a) * d));
        return p;
    }

    /** The floors of a Den: what can be walked to from it. */
    static CampGround.Reach floors(ServerLevel level, NestBlockEntity nest) {
        return CampGround.reach(level, nest.getBlockPos(), nest.radius());
    }

    /**
     * Where {@code c} looks for something on the ground from: the bed below it at a Reef Nest, as a swimmer may hang far over it, else
     * where it is.
     */
    static BlockPos footing(ServerLevel level, NestBlockEntity nest, CreatureEntity c) {
        BlockPos at = c.blockPosition(), n = nest.getBlockPos();
        return nest.place() == Dwelling.WATER ? spot(level, nest, at.getX() - n.getX(), at.getZ() - n.getZ()).orElse(at) : at;
    }

    /** How far up and down loose goods are looked for: at a Reef Nest what floats goes up to the top of the water. */
    static int looseUp(Dwelling place) { return place == Dwelling.WATER ? 40 : 12; }

    // ---- food ----------------------------------------------------------------------------------------------------

    /** Could this block be something to pick at a Nest in this layer? */
    static boolean plant(Dwelling place, BlockState s) {
        return place == Dwelling.WATER ? s.is(Blocks.KELP) || s.is(Blocks.SEA_PICKLE) || s.is(SeaMeals.SHELL_BED.get())
                : NestGoals.PLANT.test(s) || place == Dwelling.UNDERGROUND && s.is(CaveMeals.GRUB_NEST.get());
    }

    /** How far up and down plants are looked for: kelp is picked at its top, far over the bed. */
    static int plantsUp(Dwelling place) { return place == Dwelling.WATER ? 40 : 8; }

    /** Whether the plant at {@code p} can be picked and grow again. The lowest of a kelp and the last pickle of a cluster stay. */
    static boolean ripe(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (s.is(Blocks.KELP)) return level.getBlockState(p.below()).is(Blocks.KELP_PLANT);
        if (s.is(SeaMeals.SHELL_BED.get())) return SeaMeals.ShellBed.full(s);
        if (s.is(CaveMeals.GRUB_NEST.get())) return CaveMeals.GrubNest.full(s);
        if (s.is(Blocks.SEA_PICKLE)) return s.getValue(SeaPickleBlock.PICKLES) > 1;
        return NestGoals.ripe(level, p);
    }

    /** What is found at {@code p} where nothing is ripe, or null for nothing. It is never used up. */
    static Item forage(Dwelling place, ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (place == Dwelling.WATER) return s.is(Blocks.SEAGRASS) || s.is(Blocks.TALL_SEAGRASS) ? Items.SEAGRASS : null;
        if (TribeGoals.forageValue(level, p) > 0) return s.getFluidState().is(FluidTags.WATER) ? Items.COD : Items.BEETROOT;
        if (place != Dwelling.UNDERGROUND) return null;
        if (s.is(Blocks.RED_MUSHROOM)) return Items.RED_MUSHROOM;
        return s.is(Blocks.BROWN_MUSHROOM) || (s.is(Blocks.MOSS_BLOCK) || s.is(Blocks.MYCELIUM)) && level.getBlockState(p.above()).isAir() ? Items.BROWN_MUSHROOM : null;
    }

    // ---- who works there -----------------------------------------------------------------------------------------

    /** Whether a loaded resident can't go down to its Nest, as one from before that mattered, or whose Nest was flooded since. */
    static boolean breathless(ServerLevel level, NestBlockEntity nest, java.util.UUID id) {
        return level.getEntity(id) instanceof CreatureEntity c && !c.elements().canLiveAt(nest.place());
    }

    /** How fast {@code c} works at its Nest for what it can see there. */
    public static double sight(ServerLevel level, NestBlockEntity nest, CreatureEntity c) {
        if (nest.place() != Dwelling.UNDERGROUND || !dev.primordia.neoforge.dwell.PlayerElements.on()) return 1;
        return NestPlace.speed(nest.place(), c.elements().body().seesInDark(), light(level, nest));
    }

    /** The light at a Nest. */
    static int light(ServerLevel level, NestBlockEntity nest) {
        return level.getMaxLocalRawBrightness(nest.getBlockPos().above());
    }
}
