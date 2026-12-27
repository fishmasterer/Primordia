package dev.primordia.neoforge.client.moment;

import dev.primordia.core.moment.Place;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;

/**
 * The land the sleep dresses, looked up once as it begins: the tops the snow lies on, as far as the one outside view can see,
 * and the spots by the Nest where grass climbs. Nothing here touches the world.
 */
record SleepLand(List<Top> tops, List<Tuft> tufts) {
    static final SleepLand NONE = new SleepLand(List.of(), List.of());
    /** How far off snow lies, and how far the grass climbs. */
    private static final int SNOW = 88, GRASS = 9;

    /** One column's top. {@code beside}: how far the ground falls to its east, west, south and north side, up to a block. */
    record Top(int x, float y, int z, boolean water, int light, float[] beside) {}

    record Tuft(float x, float y, float z, int colour, int light, float high, boolean fern) {}

    static SleepLand of(ClientLevel level, Place p, double[] spot) {
        List<Top> tops = new ArrayList<>();
        List<Tuft> tufts = new ArrayList<>();
        double[] eye = spot == null ? p.at(0, 1, 0) : spot;
        double fx = p.at(0, 0, 1)[0] - p.x(), fz = p.at(0, 0, 1)[2] - p.z();
        if (spot != null) {
            double far = Math.max(0.1, Math.hypot(p.x() - spot[0], p.z() - spot[2]));
            fx = (p.x() - spot[0]) / far;
            fz = (p.z() - spot[2]) / far;
        }
        int ex = Mth.floor(eye[0]), ez = Mth.floor(eye[2]);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = ex - SNOW; x <= ex + SNOW; x++) for (int z = ez - SNOW; z <= ez + SNOW; z++) {
            double dx = x + 0.5 - eye[0], dz = z + 0.5 - eye[2], d = Math.hypot(dx, dz);
            if (d > SNOW || d > 6 && (dx * fx + dz * fz) / d < 0.45 || !level.hasChunk(x >> 4, z >> 4)) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            if (Math.abs(y - eye[1]) > 90) continue;
            BlockState under = level.getBlockState(at.set(x, y - 1, z));
            boolean water = under.getFluidState().is(FluidTags.WATER);
            double high = water ? 0.89 : under.getShape(level, at).max(net.minecraft.core.Direction.Axis.Y);
            float[] beside = new float[4];
            int[][] ways = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (int i = 0; i < 4; i++) beside[i] = Mth.clamp(y - level.getHeight(Heightmap.Types.MOTION_BLOCKING, x + ways[i][0], z + ways[i][1]), 0, 1);
            boolean nest = Math.hypot(x + 0.5 - p.x(), z + 0.5 - p.z()) < 0.5;
            if (!nest && high > 0) tops.add(new Top(x, (float) (y - 1 + high), z, water, LevelRenderer.getLightColor(level, at.set(x, y, z)), beside));
        }
        for (int x = -GRASS; x <= GRASS; x++) for (int z = -GRASS; z <= GRASS; z++) {
            int bx = Mth.floor(p.x()) + x, bz = Mth.floor(p.z()) + z, y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
            double d = Math.hypot(x, z);
            if (d < 1.9 || d > GRASS || OpeningArt.random(bx, bz) > 1.05 - d / GRASS * 0.6 || Math.hypot(bx + 0.5 - eye[0], bz + 0.5 - eye[2]) < 1.6) continue;
            if (!level.getBlockState(at.set(bx, y - 1, bz)).is(Blocks.GRASS_BLOCK)) continue;
            int colour = BiomeColors.getAverageGrassColor(level, at), light = LevelRenderer.getLightColor(level, at.set(bx, y, bz));
            tufts.add(new Tuft(bx + 0.3f + 0.4f * OpeningArt.random(bz, bx), y, bz + 0.3f + 0.4f * OpeningArt.random(bx + 9, bz), colour, light,
                    0.7f + 0.6f * OpeningArt.random(bx, bz + 5), OpeningArt.random(bx + 3, bz + 3) < 0.4));
        }
        return new SleepLand(List.copyOf(tops), List.copyOf(tufts));
    }
}
