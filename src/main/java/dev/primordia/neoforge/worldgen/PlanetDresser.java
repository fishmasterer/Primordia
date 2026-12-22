package dev.primordia.neoforge.worldgen;

import dev.primordia.core.terrain.Dressing;
import dev.primordia.core.terrain.Dressing.Shape;
import dev.primordia.core.terrain.Dressing.Thing;
import dev.primordia.core.terrain.DressingField;
import dev.primordia.core.terrain.ThingShapes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.HashMap;
import java.util.Map;

/**
 * Dresses one chunk of a rolled planet (docs/generated-planets.md): its ground's blocks, its lakes, and its rocks and
 * plants.
 *
 * <p>It writes inside its own chunk only, since a pruned chunk is made again beside neighbours that are not
 * (docs/runtime-planets.md). A tree over a chunk's edge is therefore built by both chunks, each its own part. Both
 * must agree on where the tree stands, so that is worked out from the planet's generator and never read from blocks.
 */
final class PlanetDresser {
    private final WorldGenLevel level;
    private final ChunkGenerator generator;
    private final RandomState random;
    private final TerrainScriptFunction ground;
    private final DressingField dress;
    private final int chunkX, chunkZ, x0, z0;
    private final Map<String, BlockState> states = new HashMap<>();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    /** The ground's top block in each column, before anything stands on it. */
    private final int[] tops = new int[256];

    PlanetDresser(WorldGenLevel level, ChunkGenerator generator, RandomState random, TerrainScriptFunction ground, int chunkX, int chunkZ) {
        this.level = level;
        this.generator = generator;
        this.random = random;
        this.ground = ground;
        this.dress = ground.dress().orElseThrow();
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.x0 = chunkX << 4;
        this.z0 = chunkZ << 4;
    }

    void dress() {
        ground();
        for (int cx = chunkX - 1; cx <= chunkX + 1; cx++) for (int cz = chunkZ - 1; cz <= chunkZ + 1; cz++) {
            boolean own = cx == chunkX && cz == chunkZ;
            dress.things(cx, cz, ground, (thing, x, z, size, seed) -> {
                if (thing.shape() != Shape.COVER) stand(thing, x, z, size, seed);
                else if (own) sprout(thing, x, z);
            });
        }
    }

    private BlockState state(String id) {
        return states.computeIfAbsent(id, i -> {
            BlockState s = StampPaintFeature.block(i);
            // Leaves nobody grew: they must not wither for want of a log.
            return s.hasProperty(LeavesBlock.PERSISTENT) ? s.setValue(LeavesBlock.PERSISTENT, true) : s;
        });
    }

    private void ground() {
        // The ground's height every second block, from three blocks outside the chunk: how steep each spot is, and how
        // far down a cliff at it shows.
        double[][] h = new double[11][11];
        for (int i = 0; i < 11; i++) for (int j = 0; j < 11; j++) h[i][j] = ground.height(x0 + i * 2 - 3, z0 + j * 2 - 3);
        for (int dx = 0; dx < 16; dx++) for (int dz = 0; dz < 16; dz++) {
            int x = x0 + dx, z = z0 + dz, i = (dx + 3) / 2, j = (dz + 3) / 2;
            int top = tops[dx << 4 | dz] = mendPad(x, z, level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1);
            if (top > level.getMinBuildHeight()) {
                double slope = Math.hypot(h[i + 1][j] - h[i - 1][j], h[i][j + 1] - h[i][j - 1]) / 4, low = h[i][j];
                for (int a = i - 1; a <= i + 1; a++) for (int b = j - 1; b <= j + 1; b++) low = Math.min(low, h[a][b]);
                paint(x, z, top, dress.surface(x, z, top + 1, slope), (int) low - 1);
            }
            StampPaintFeature.fill(level, ground.field().fill(x, z), ground::plainGround, x, z);
        }
    }

    /** Closes a cave or a ravine that has opened under a landing pad. Gives back the ground's top block. */
    private int mendPad(int x, int z, int top) {
        for (var pad : ground.script().pads()) {
            int dx = x - pad.x(), dz = z - pad.z(), keep = pad.radius() + 2;
            if (dx * dx + dz * dz > keep * keep) continue;
            int level = (int) Math.floor(ground.height(x, z)) - 1;
            for (int y = top + 1; y <= level; y++) this.level.setBlock(pos.set(x, y, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            return Math.max(top, level);
        }
        return top;
    }

    /**
     * Down from the surface: the top blocks, three of what lies under them, then the planet's bands of rock for as far
     * as a cliff here is open to the air. Air, fluids and bedrock are passed over.
     */
    private void paint(int x, int z, int top, DressingField.Surface s, int cliffFoot) {
        int under = s.under().isEmpty() ? 0 : 3, laid = 0;
        for (int y = top; y > level.getMinBuildHeight() && (laid < s.depth() + under && y > top - s.depth() - under - 8 || y >= cliffFoot); y--) {
            BlockState there = level.getBlockState(pos.set(x, y, z));
            if (there.isAir() || !there.getFluidState().isEmpty() || there.is(Blocks.BEDROCK)) continue;
            String block = laid < s.depth() ? s.top() : laid < s.depth() + under && y > top - s.depth() - under - 8 ? s.under() : Dressing.BANDS;
            if (block.equals(Dressing.BANDS)) block = dress.band(s.region(), x, y, z);
            if (!block.isEmpty()) level.setBlock(pos, state(block), Block.UPDATE_CLIENTS);
            laid++;
        }
    }

    /** Builds the part of a rock or a plant that lies in this chunk. */
    private void stand(Thing thing, int footX, int footZ, int size, long seed) {
        int reach = Thing.REACH;
        if (footX + reach < x0 || footX - reach > x0 + 15 || footZ + reach < z0 || footZ - reach > z0 + 15) return;
        int foot = generator.getBaseHeight(footX, footZ, Heightmap.Types.OCEAN_FLOOR_WG, level, random);
        // A cave has opened under it.
        if (foot < ground.height(footX, footZ) - 6) return;
        BlockState body = state(thing.body()), accent = thing.accent().isEmpty() ? body : state(thing.accent());
        ThingShapes.build(thing.shape(), size, seed, (dx, dy, dz, tip) -> {
            int x = footX + dx, y = foot + dy, z = footZ + dz;
            if (x < x0 || x > x0 + 15 || z < z0 || z > z0 + 15 || y <= level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) return;
            if (level.getBlockState(pos.set(x, y, z)).canBeReplaced()) level.setBlock(pos, tip ? accent : body, Block.UPDATE_CLIENTS);
        });
    }

    /** Sets one small plant, where such a plant can live. */
    private void sprout(Thing thing, int x, int z) {
        BlockState plant = state(thing.body());
        pos.set(x, tops[(x & 15) << 4 | z & 15] + 1, z);
        if (level.getBlockState(pos).isAir() && plant.canSurvive(level, pos)) level.setBlock(pos, plant, Block.UPDATE_CLIENTS);
    }
}
