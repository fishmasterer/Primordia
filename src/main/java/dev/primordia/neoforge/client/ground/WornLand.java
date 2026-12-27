package dev.primordia.neoforge.client.ground;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.ground.Trail;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.wild.HerdNestBlockEntity;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What wild life does to the land it lives on, drawn over the blocks and never in them: bare ground round a herd's nest, a path from
 * there to the nearest water, claw marks on the trees at the edge of its ground, and bones where a creature died. Each client
 * works it out from the nests and trees it can see, so nothing is sent or saved.
 */
final class WornLand {
    private WornLand() {}

    /** How far off it is drawn and where it starts to fade; how far off nests are looked for, in chunks. */
    private static final double FAR = 56, FADE = 38;
    private static final int CHUNKS = 5;
    /** Ticks between looks for nests, and after which a nest's land is worked out anew: more of it may have loaded. */
    private static final int LOOK = 40, AGAIN = 400;
    /** Bones lie this long; the most of them; the most marked trees round a nest. */
    private static final int BONES_LIE = 20 * 60 * 20, MOST_BONES = 40, TREES = 5;

    /** One mark: a block's top, or the side of a tree if {@code side} is one. */
    private static final class Mark {
        BlockPos on;
        BlockState was;
        double y;
        int picture, rgb, sky, block;
        Direction side;
        long until = Long.MAX_VALUE;
    }

    private static final class Land {
        final List<Mark> ground = new ArrayList<>(), things = new ArrayList<>();
        long made;
        /** How far from the nest its furthest mark is. */
        double reach;

        void measure(BlockPos nest) {
            for (List<Mark> all : List.of(ground, things)) for (Mark m : all) reach = Math.max(reach, Math.sqrt(m.on.distSqr(nest)) + 1);
        }

        boolean far(BlockPos nest, Vec3 cam) { return Math.sqrt(nest.distToCenterSqr(cam.x, cam.y, cam.z)) > FAR + reach; }
    }

    private static final Map<BlockPos, Land> LANDS = new HashMap<>();
    private static final ArrayDeque<Mark> BONES = new ArrayDeque<>();
    private static final ArrayDeque<BlockPos> TODO = new ArrayDeque<>();

    static void clear() {
        LANDS.clear();
        BONES.clear();
        TODO.clear();
    }

    static void tick(ClientLevel level, Vec3 eye, long now) {
        if (now % LOOK == 0) {
            int cx = Mth.floor(eye.x) >> 4, cz = Mth.floor(eye.z) >> 4;
            TODO.clear();
            List<BlockPos> seen = new ArrayList<>();
            for (int x = cx - CHUNKS; x <= cx + CHUNKS; x++) for (int z = cz - CHUNKS; z <= cz + CHUNKS; z++) {
                if (!level.hasChunk(x, z)) continue;
                for (var be : level.getChunk(x, z).getBlockEntities().values()) if (be instanceof HerdNestBlockEntity) seen.add(be.getBlockPos().immutable());
            }
            LANDS.keySet().retainAll(seen);
            for (BlockPos p : seen) if (!LANDS.containsKey(p) || now - LANDS.get(p).made > AGAIN) TODO.add(p);
        }
        if (!TODO.isEmpty()) { // one a tick
            BlockPos nest = TODO.poll();
            Land land = wear(level, nest, now);
            land.measure(nest);
            LANDS.put(nest, land);
        }
        for (Land l : LANDS.values()) {
            check(level, l.ground, now);
            check(level, l.things, now);
        }
        if (now % 20 == 0) BONES.removeIf(b -> now > b.until || !fits(level, b));
        for (Entity e : level.entitiesForRendering())
            if (e instanceof CreatureEntity c && c.deathTime == 12 && c.distanceToSqr(eye) < FAR * FAR && !c.isInWater()) {
                Mark m = top(level, c.getBlockX(), c.getY(), c.getBlockZ(), 2);
                if (m == null) continue;
                bones(m, c.getId());
                m.until = now + BONES_LIE;
                BONES.removeIf(b -> b.on.equals(m.on));
                BONES.add(m);
                if (BONES.size() > MOST_BONES) BONES.poll();
            }
    }

    /** A part of them each tick: a mark goes with its block, and takes the light its place has now. */
    private static void check(ClientLevel level, List<Mark> marks, long now) {
        for (int i = marks.size() - 1; i >= 0; i--) if ((i + now) % 20 == 0 && !fits(level, marks.get(i))) marks.remove(i);
    }

    private static boolean fits(ClientLevel level, Mark m) {
        if (level.getBlockState(m.on) != m.was) return false;
        BlockPos open = m.side == null ? m.on.above() : m.on.relative(m.side);
        if (level.getBlockState(open).isCollisionShapeFullBlock(level, open)) return false;
        light(level, m, open);
        return true;
    }

    private static void light(ClientLevel level, Mark m, BlockPos open) {
        int l = LevelRenderer.getLightColor(level, open);
        m.sky = LightTexture.sky(l);
        m.block = LightTexture.block(l);
    }

    private static Mark top(ClientLevel level, int x, double y, int z, int down) {
        if (!level.hasChunk(x >> 4, z >> 4)) return null;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        double top = Surface.top(level, at, x, y, z, down);
        if (Double.isNaN(top)) return null;
        Mark m = new Mark();
        m.on = at.immutable();
        m.was = level.getBlockState(at);
        m.y = top;
        light(level, m, m.on.above());
        return m;
    }

    private static void bones(Mark m, int kind) {
        m.picture = GroundTypes.BONES + Math.floorMod(kind, GroundTypes.BONE_KINDS);
        m.rgb = 0xE9E2CC;
    }

    /** What bare ground looks like there, or 0: feet leave no mark on it. */
    private static int bare(BlockState s) {
        if (s.is(BlockTags.SNOW)) return 0xBFCDE0;
        if (s.is(BlockTags.SAND)) return s.is(net.minecraft.world.level.block.Blocks.RED_SAND) ? 0x9C5522 : 0xBBA873;
        return s.is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK) || s.is(net.minecraft.world.level.block.Blocks.PODZOL) || s.is(net.minecraft.world.level.block.Blocks.MYCELIUM) ? 0x80603F : 0;
    }

    private static Land wear(ClientLevel level, BlockPos nest, long now) {
        Land land = new Land();
        land.made = now;
        double nx = nest.getX() + 0.5, nz = nest.getZ() + 0.5;
        long seed = nest.asLong();
        BlockPos water = water(level, nest);
        Trail path = water == null ? null : new Trail(nx, nz, water.getX() + 0.5, water.getZ() + 0.5, seed);
        int x0 = nest.getX() - 6, x1 = nest.getX() + 6, z0 = nest.getZ() - 6, z1 = nest.getZ() + 6;
        if (path != null) {
            x0 = Math.min(x0, water.getX() - 5);
            x1 = Math.max(x1, water.getX() + 5);
            z0 = Math.min(z0, water.getZ() - 5);
            z1 = Math.max(z1, water.getZ() + 5);
        }
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            double wear = Math.max(Trail.patch(Math.hypot(x + 0.5 - nx, z + 0.5 - nz)), path == null ? 0 : path.wear(x + 0.5, z + 0.5));
            int step = Trail.step(wear);
            if (step == 0 || !level.hasChunk(x >> 4, z >> 4)) continue;
            // From above, for a path goes up and down with the land.
            int h = height(level, x, z);
            if (Math.abs(h - nest.getY()) > 12) continue;
            Mark m = top(level, x, h, z, 1);
            if (m == null || (m.rgb = bare(m.was)) == 0) continue;
            m.picture = step - 1;
            land.ground.add(m);
        }
        trees(level, nest, land);
        if (Math.floorMod(seed * 31, 3) == 0) for (int i = 0; i < 2; i++) { // somebody ate here once
            int bx = nest.getX() + (i == 0 ? 3 : -2), bz = nest.getZ() + (i == 0 ? -2 : 4);
            Mark m = top(level, bx, height(level, bx, bz), bz, 1);
            if (m == null || Math.abs(m.y - nest.getY()) > 3) continue;
            bones(m, (int) seed + i);
            land.things.add(m);
        }
        return land;
    }

    /** The ground's height in a column, under any trees. */
    private static int height(ClientLevel level, int x, int z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, z);
        for (int i = 0; i < 24; i++, at.move(0, -1, 0)) {
            BlockState s = level.getBlockState(at);
            if (!s.isAir() && !s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS) && !s.getCollisionShape(level, at).isEmpty() || !s.getFluidState().isEmpty()) break;
        }
        return at.getY() + 1;
    }

    /** The nearest open water a herd could walk to, or null. */
    private static BlockPos water(ClientLevel level, BlockPos nest) {
        BlockPos best = null;
        double near = Trail.REACH;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int dx = -Trail.REACH; dx <= Trail.REACH; dx += 2) for (int dz = -Trail.REACH; dz <= Trail.REACH; dz += 2) {
            double d = Math.hypot(dx, dz);
            int x = nest.getX() + dx, z = nest.getZ() + dz;
            if (d >= near || d < 6 || !level.hasChunk(x >> 4, z >> 4)) continue;
            at.set(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, z);
            if (Math.abs(at.getY() - nest.getY()) > 10 || !level.getFluidState(at).is(FluidTags.WATER)) continue;
            near = d;
            best = at.immutable();
        }
        return best;
    }

    /** Claw marks low on the trees about as far off as the herd holds its ground. */
    private static void trees(ClientLevel level, BlockPos nest, Land land) {
        double edge = dev.primordia.core.wild.HerdNestRules.TERRITORY;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        List<Mark> found = new ArrayList<>();
        for (int dx = -15; dx <= 15; dx++) for (int dz = -15; dz <= 15; dz++) {
            double d = Math.hypot(dx, dz);
            if (d < edge - 3 || d > edge + 5 || !level.hasChunk(nest.getX() + dx >> 4, nest.getZ() + dz >> 4)) continue;
            for (int dy = -4; dy <= 5; dy++) {
                BlockState s = level.getBlockState(at.set(nest.getX() + dx, nest.getY() + dy, nest.getZ() + dz));
                if (!s.is(BlockTags.LOGS) || !s.isCollisionShapeFullBlock(level, at) || !level.getBlockState(at.below()).is(BlockTags.DIRT)) continue;
                Direction out = Direction.getNearest(dx, 0, dz);
                BlockPos on = at.above(), open = on.relative(out);
                BlockState log = level.getBlockState(on);
                if (!log.is(BlockTags.LOGS) || level.getBlockState(open).isCollisionShapeFullBlock(level, open)) break;
                Mark m = new Mark();
                m.on = on.immutable();
                m.was = log;
                m.side = out;
                m.y = on.getY() - 0.25;
                m.picture = GroundTypes.CLAWS;
                m.rgb = 0xD8BC8C;
                light(level, m, open);
                found.add(m);
                break;
            }
        }
        found.sort(java.util.Comparator.comparingDouble(m -> Math.abs(Math.sqrt(m.on.distSqr(nest)) - edge)));
        land.things.addAll(found.subList(0, Math.min(TREES, found.size())));
    }

    // ---- drawing -------------------------------------------------------------------------------------------------

    static void draw(ClientLevel level, MultiBufferSource.BufferSource buffers, Vec3 cam) {
        if (LANDS.isEmpty() && BONES.isEmpty()) return;
        float day = level.getSkyDarken(1);
        RenderType worn = RenderType.entityShadow(GroundTypes.worn());
        VertexConsumer vc = buffers.getBuffer(worn);
        for (var l : LANDS.entrySet()) if (!l.getValue().far(l.getKey(), cam)) for (Mark m : l.getValue().ground) {
            int argb = colour(m, cam, day, 0.92);
            if (argb == 0) continue;
            double x = m.on.getX() - cam.x, z = m.on.getZ() - cam.z;
            float u = (m.on.getX() & 3) / 4f, v = ((m.on.getZ() & 3) + 4 * m.picture) / (4f * Trail.STEPS);
            Prints.quad(vc, x, z, x + 1, z + 1, m.y - cam.y + 0.002, u, v, u + 0.25f, v + 1 / (4f * Trail.STEPS), argb);
        }
        buffers.endBatch(worn);
        RenderType things = RenderType.entityShadow(GroundTypes.things());
        vc = buffers.getBuffer(things);
        for (var l : LANDS.entrySet()) if (!l.getValue().far(l.getKey(), cam)) for (Mark m : l.getValue().things) thing(vc, m, cam, day);
        for (Mark m : BONES) thing(vc, m, cam, day);
        buffers.endBatch(things);
    }

    private static int colour(Mark m, Vec3 cam, float day, double full) {
        double d = Math.sqrt(m.on.distToCenterSqr(cam.x, cam.y, cam.z));
        if (d > FAR) return 0;
        float k = Math.max(0.12f, Math.max(m.block / 15f, m.sky / 15f * day)) * (m.side == null ? 1 : m.side.getAxis() == Direction.Axis.X ? 0.6f : 0.8f);
        int a = (int) (255 * full * Math.min(1, (FAR - d) / (FAR - FADE)));
        return a << 24 | (int) ((m.rgb >> 16 & 255) * k) << 16 | (int) ((m.rgb >> 8 & 255) * k) << 8 | (int) ((m.rgb & 255) * k);
    }

    private static void thing(VertexConsumer vc, Mark m, Vec3 cam, float day) {
        int argb = colour(m, cam, day, 1);
        if (argb == 0) return;
        double x = m.on.getX() - cam.x, y = m.y - cam.y, z = m.on.getZ() - cam.z;
        float u0 = (float) m.picture / GroundTypes.THINGS, u1 = (float) (m.picture + 1) / GroundTypes.THINGS;
        if (m.side == null) {
            Prints.quad(vc, x, z, x + 1, z + 1, y + 0.005, u0, 0, u1, 1, argb);
            return;
        }
        // The side's face, seen from outside with its left to the left.
        Direction left = m.side.getClockWise();
        double mx = x + 0.5 + m.side.getStepX() * 0.504, mz = z + 0.5 + m.side.getStepZ() * 0.504, lx = left.getStepX() * 0.5, lz = left.getStepZ() * 0.5;
        for (int i = 0; i < 4; i++) {
            boolean right = i == 2 || i == 3, low = i == 1 || i == 2;
            vc.addVertex((float) (mx + (right ? -lx : lx)), (float) (y + (low ? 0 : 1)), (float) (mz + (right ? -lz : lz))).setColor(argb).setUv(right ? u1 : u0, low ? 1 : 0)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
        }
    }
}
