package dev.primordia.neoforge.worldgen;

import com.mojang.serialization.Codec;
import dev.primordia.core.wild.Reefs;
import dev.primordia.core.wild.Reefs.Reef;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.QuartPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.BaseCoralWallFanBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.KelpBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.SeaPickleBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.List;

/**
 * The feature {@code primordia:reefs}: the part of a reef ({@link Reefs}) that lies in one chunk of the home world's sea.
 * It writes in its own chunk and only where there is water, and keeps clear of wrecks, ruins and monuments.
 */
public class ReefsFeature extends Feature<NoneFeatureConfiguration> {
    /** Blocks between a reef and a building of the sea. */
    private static final int CLEAR = 3;

    public ReefsFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        if (level.getLevel().dimension() != Level.OVERWORLD || !PrimordiaConfig.get(PrimordiaConfig.REEFS)) return false;
        int x0 = context.origin().getX() & ~15, z0 = context.origin().getZ() & ~15;
        var made = context.chunkGenerator();
        var random = level.getLevel().getChunkSource().randomState();
        boolean any = false;
        for (Reefs.Spot s : Reefs.near(level.getSeed(), x0, z0)) {
            // Asked of the generator, as the middle may be in a chunk that isn't there yet.
            var biome = made.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(s.x()), QuartPos.fromBlock(made.getSeaLevel()), QuartPos.fromBlock(s.z()), random.sampler());
            Reefs.Kind kind = biome.unwrapKey().map(k -> k.location()).filter(k -> k.getNamespace().equals("minecraft")).map(k -> Reefs.of(k.getPath())).orElse(null);
            if (kind == null) continue;
            int floor = made.getBaseHeight(s.x(), s.z(), Heightmap.Types.OCEAN_FLOOR_WG, level, random) - 1, room = made.getSeaLevel() - 1 - floor;
            if (room >= Reefs.LEAST) any |= lay(level, new Reef(s.seed(), kind, room), new BlockPos(s.x(), floor, s.z()), x0, z0, buildings(level, x0, z0));
        }
        return any;
    }

    /** The buildings of the sea with a part near a chunk. */
    private static List<BoundingBox> buildings(WorldGenLevel level, int x0, int z0) {
        List<BoundingBox> out = new ArrayList<>();
        if (!(level instanceof WorldGenRegion region)) return out;
        StructureManager all = level.getLevel().structureManager().forWorldGenRegion(region);
        all.getAllStructuresAt(new BlockPos(x0, 0, z0)).forEach((kind, starts) -> {
            if (kind.step() == GenerationStep.Decoration.SURFACE_STRUCTURES) all.fillStartsForStructure(kind, starts, s -> out.add(s.getBoundingBox().inflatedBy(CLEAR)));
        });
        return out;
    }

    /** Lays what a reef has in one chunk. {@code middle}: the seabed under the middle of it. */
    public static boolean lay(WorldGenLevel level, Reef reef, BlockPos middle, int x0, int z0, List<BoundingBox> clear) {
        return new Part(level, reef, middle, x0, z0, clear).lay();
    }

    private record Part(WorldGenLevel level, Reef reef, BlockPos middle, int x0, int z0, List<BoundingBox> clear) {
        boolean lay() {
            int high = middle.getY() + reef.top;
            int[] ground = new int[256];
            var pos = new BlockPos.MutableBlockPos();
            boolean any = false;
            for (int i = 0; i < 256; i++) {
                int x = x0 + (i & 15), z = z0 + (i >> 4), dx = x - middle.getX(), dz = z - middle.getZ();
                ground[i] = Integer.MAX_VALUE;
                if (dx * dx + dz * dz > Reefs.REACH * Reefs.REACH || clear.stream().anyMatch(b -> x >= b.minX() && x <= b.maxX() && z >= b.minZ() && z <= b.maxZ())) continue;
                int y = high;
                while (y > level.getMinBuildHeight() && water(pos.set(x, y, z))) y--;
                if (y == high) continue;
                ground[i] = y;
                for (int up = y + 1; up <= high; up++) {
                    int dy = up - middle.getY();
                    if (!reef.rock(dx, dy, dz) || !water(pos.set(x, up, z))) continue;
                    boolean side = false;
                    for (Direction d : Direction.Plane.HORIZONTAL) side |= !reef.rock(dx + d.getStepX(), dy, dz + d.getStepZ());
                    set(pos, block(reef.block(dx, dy, dz, !reef.rock(dx, dy + 1, dz), side)));
                    any = true;
                }
            }
            for (int i = 0; i < 256; i++) if (ground[i] != Integer.MAX_VALUE)
                for (int up = ground[i] + 1; up <= high; up++) dress(x0 + (i & 15), up, z0 + (i >> 4), ground[i]);
            return any;
        }

        private boolean water(BlockPos p) { return level.getBlockState(p).is(Blocks.WATER); }

        private void set(BlockPos p, BlockState s) { level.setBlock(p, s, Block.UPDATE_CLIENTS); }

        private void put(BlockPos p, BlockState s) {
            if (s.hasProperty(BlockStateProperties.WATERLOGGED)) s = s.setValue(BlockStateProperties.WATERLOGGED, true);
            if (s.canSurvive(level, p)) set(p, s);
        }

        /** What grows in one spot of water. */
        private void dress(int x, int y, int z, int ground) {
            BlockPos p = new BlockPos(x, y, z);
            if (!water(p)) return;
            int dx = x - middle.getX(), dy = y - middle.getY(), dz = z - middle.getZ();
            boolean onRock = reef.rock(dx, dy - 1, dz);
            if (onRock || y == ground + 1) {
                String what = reef.growth(dx, dy, dz, onRock);
                if (what == null) return;
                switch (what) {
                    case "coral", "fan" -> put(p, block(reef.coral(dx, dy, dz) + (what.equals("fan") ? "_coral_fan" : "_coral")));
                    case "sea_pickle" -> put(p, Blocks.SEA_PICKLE.defaultBlockState().setValue(SeaPickleBlock.PICKLES, 1 + (int) (reef.roll(dx, dy, dz, 20) * 4)));
                    case "kelp" -> kelp(p, reef.kelp(dx, dz));
                    default -> put(p, what.contains("_") ? own(what) : block(what));
                }
                return;
            }
            if (reef.rock(dx, dy + 1, dz) && reef.lit(dx, dy, dz)) {
                put(p, lichen(Direction.UP));
                return;
            }
            String what = reef.side(dx, dy, dz);
            if (what == null) return;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                // Only against rock of this chunk: the next one may not be there yet.
                if ((x + d.getStepX() & ~15) != x0 || (z + d.getStepZ() & ~15) != z0 || !reef.rock(dx + d.getStepX(), dy, dz + d.getStepZ())) continue;
                put(p, what.equals("fan") ? block(reef.coral(dx, dy, dz) + "_coral_wall_fan").setValue(BaseCoralWallFanBlock.FACING, d.getOpposite()) : lichen(d));
                return;
            }
        }

        private static BlockState lichen(Direction to) { return Blocks.GLOW_LICHEN.defaultBlockState().setValue(MultifaceBlock.getFaceProperty(to), true); }

        private void kelp(BlockPos from, int tall) {
            int room = 0;
            while (room <= tall && water(from.above(room))) room++;
            // The highest block of water stays clear, so that weed never stands in the surface.
            room = Math.min(tall, room - 1);
            for (int i = 0; i < room; i++)
                set(from.above(i), i < room - 1 ? Blocks.KELP_PLANT.defaultBlockState() : Blocks.KELP.defaultBlockState().setValue(KelpBlock.AGE, 20 + tall % 5));
        }

        private static BlockState block(String name) { return BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(name)).defaultBlockState(); }

        private static BlockState own(String name) { return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, name)).defaultBlockState(); }
    }
}
