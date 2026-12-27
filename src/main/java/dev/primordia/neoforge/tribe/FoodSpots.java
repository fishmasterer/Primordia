package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeWorkRules;
import dev.primordia.neoforge.util.ServerScoped;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongPredicate;
import java.util.function.Predicate;

/**
 * Where a tribe's or town's gatherers find food: one look at the land for all of them, kept for {@link #KEPT} ticks. Each
 * gatherer used to look for itself, over some 120,000 blocks when nothing was ripe, which froze a town of 40 for a fifth of
 * a second every few seconds. A gatherer picks the nearest spot of the list, and a spot that is no longer good is dropped.
 */
final class FoodSpots {
    /** How long a look is kept, in ticks: a gatherer that finds nothing asks again after about as long. */
    static final int KEPT = 100;
    /** How far above and below the Totem the look goes. */
    private static final int UP_DOWN = 10;

    private static final ServerScoped<Map<UUID, FoodSpots>> LOOKS = ServerScoped.of(HashMap::new); // memory-only: read from the world again every few seconds

    private final long at;
    private final BlockPos totem;
    private LongArrayList ripe, wild;

    private FoodSpots(long at, BlockPos totem) {
        this.at = at;
        this.totem = totem;
    }

    /** The tribe's look at its land, a new one when the last is old. */
    static FoodSpots of(ServerLevel level, Tribe t) {
        long now = level.getGameTime();
        BlockPos totem = Tribes.totemPos(t);
        Map<UUID, FoodSpots> all = LOOKS.get();
        FoodSpots have = all.get(t.id());
        if (have != null && now - have.at < KEPT && now >= have.at && have.totem.equals(totem)) return have;
        all.values().removeIf(o -> now - o.at >= KEPT || now < o.at);
        FoodSpots f = new FoodSpots(now, totem);
        all.put(t.id(), f);
        return f;
    }

    /** The nearest ripe crop or fruit to {@code from} that {@code free} allows, or null. */
    BlockPos ripe(ServerLevel level, BlockPos from, LongPredicate free) {
        Predicate<BlockPos> good = p -> TribeGoals.harvestValue(level, p, level.getBlockState(p), CampGround.wet(level, totem)) > 0;
        if (ripe == null) ripe = look(level, TribeWorkRules.WORK_RANGE, FoodSpots::mayBeRipe, good);
        return nearest(ripe, from, free, good);
    }

    /** The nearest open water or grass to {@code from}, at most {@link TribeWorkRules#FORAGE_RANGE} off, that {@code free} allows, or null. */
    BlockPos wild(ServerLevel level, BlockPos from, LongPredicate free) {
        Predicate<BlockPos> good = p -> TribeGoals.forageValue(level, p, CampGround.wet(level, totem)) > 0;
        if (wild == null) wild = look(level, TribeWorkRules.FORAGE_RANGE + 8, FoodSpots::mayBeWild, good);
        // Not across the whole camp for a mouthful of grass: near them, unless it is on another floor.
        LongPredicate near = p -> free.test(p) && (Math.abs(BlockPos.getY(p) - totem.getY()) > UP_DOWN - 2
                || Math.abs(BlockPos.getX(p) - from.getX()) <= TribeWorkRules.FORAGE_RANGE && Math.abs(BlockPos.getZ(p) - from.getZ()) <= TribeWorkRules.FORAGE_RANGE
                && totem.distSqr(BlockPos.of(p)) < (TribeWorkRules.FORAGE_RANGE + 8) * (TribeWorkRules.FORAGE_RANGE + 8));
        return nearest(wild, from, near, good);
    }

    private static boolean mayBeRipe(BlockState s) {
        return s.getBlock() instanceof CropBlock || s.getBlock() instanceof SweetBerryBushBlock || CaveVines.hasGlowBerries(s)
                || s.is(dev.primordia.neoforge.wild.SeaMeals.SHELL_BED.get()) || s.is(dev.primordia.neoforge.wild.CaveMeals.GRUB_NEST.get()) || s.is(Blocks.MELON) || s.is(Blocks.PUMPKIN);
    }

    private static boolean mayBeWild(BlockState s) {
        return s.getFluidState().is(FluidTags.WATER) || s.is(Blocks.SHORT_GRASS) || s.is(Blocks.TALL_GRASS) || s.is(Blocks.FERN) || s.is(Blocks.LARGE_FERN);
    }

    /** Every good spot round the Totem, and beside the camp's other floors. Sections without any such block are passed over whole. */
    private LongArrayList look(ServerLevel level, int range, Predicate<BlockState> may, Predicate<BlockPos> good) {
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayList out = new LongArrayList();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int x0 = totem.getX() - range, x1 = totem.getX() + range, z0 = totem.getZ() - range, z1 = totem.getZ() + range;
        int y0 = Math.max(level.getMinBuildHeight(), totem.getY() - UP_DOWN), y1 = Math.min(level.getMaxBuildHeight() - 1, totem.getY() + UP_DOWN);
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
            if (chunk == null) continue;
            for (int sy = y0 >> 4; sy <= y1 >> 4; sy++) {
                LevelChunkSection section = chunk.getSection(level.getSectionIndexFromSectionY(sy));
                if (section.hasOnlyAir() || !section.maybeHas(may)) continue;
                int bx = SectionPos.sectionToBlockCoord(cx), by = SectionPos.sectionToBlockCoord(sy), bz = SectionPos.sectionToBlockCoord(cz);
                for (int y = Math.max(y0, by); y <= Math.min(y1, by + 15); y++)
                    for (int x = Math.max(x0, bx); x <= Math.min(x1, bx + 15); x++)
                        for (int z = Math.max(z0, bz); z <= Math.min(z1, bz + 15); z++)
                            if (may.test(section.getBlockState(x & 15, y & 15, z & 15)) && good.test(p.set(x, y, z)) && seen.add(p.asLong())) out.add(p.asLong());
            }
        }
        // A farm or pond on another floor of the camp, up a stair or down a tunnel.
        for (BlockPos floor : CampGround.reach(level, totem, TribeWorkRules.WORK_RANGE).spots()) {
            if (Math.abs(floor.getY() - totem.getY()) < UP_DOWN - 2) continue; // looked at already, or too far out for this look
            for (BlockPos b : CampGround.beside(level, floor)) if (good.test(b) && seen.add(b.asLong())) out.add(b.asLong());
        }
        return out;
    }

    private static BlockPos nearest(LongArrayList spots, BlockPos from, LongPredicate free, Predicate<BlockPos> good) {
        while (true) {
            int best = -1;
            double bestD = Double.MAX_VALUE;
            for (int i = 0; i < spots.size(); i++) {
                long s = spots.getLong(i);
                double dx = BlockPos.getX(s) - from.getX(), dy = BlockPos.getY(s) - from.getY(), dz = BlockPos.getZ(s) - from.getZ();
                double d = dx * dx + dy * dy + dz * dz;
                if (d < bestD && free.test(s)) {
                    best = i;
                    bestD = d;
                }
            }
            if (best < 0) return null;
            BlockPos p = BlockPos.of(spots.getLong(best));
            if (good.test(p)) return p;
            spots.set(best, spots.getLong(spots.size() - 1)); // picked or gone since the look
            spots.removeLong(spots.size() - 1);
        }
    }
}
