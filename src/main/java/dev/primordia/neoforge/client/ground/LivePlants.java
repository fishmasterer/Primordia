package dev.primordia.neoforge.client.ground;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.ground.PlantBend;
import dev.primordia.core.ground.PlantLean;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.AzaleaBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.DeadBushBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.FungusBlock;
import net.minecraft.world.level.block.MushroomBlock;
import net.minecraft.world.level.block.PinkPetalsBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.SeaPickleBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.WaterlilyBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Grass, flowers, bushes and seagrass that bend as bodies go through them. The land's own mesh can't move, so the plants round a body near the
 * camera are taken out of it and drawn here by themselves, before the body reaches them, and are put back once they stand still
 * again. Only this client's picture changes: the blocks are never touched.
 */
public final class LivePlants {
    private LivePlants() {}

    /** Bodies this near the camera bend plants, and the most plants that are live at once. */
    static final double NEAR = 16;
    static final int MOST = 160;
    /** How far ahead of a body plants are made ready, in blocks. */
    static final double AHEAD = 1.6;
    /** Ticks a plant stands still before it goes back, and how long both are drawn while the land's mesh is made again. */
    static final int REST = 30, OVERLAP = 20;
    /** Sections of land made again in one tick at most. */
    static final int REMESH = 2;

    private static final class Plant {
        final PlantLean lean;
        final long pos;
        final boolean tall;
        /** Ticks left until it goes, once it is back in the land's mesh; -1 before that. */
        int leaving = -1;
        /** What is drawn, lower half first, looked up now and then rather than each frame. */
        final Half[] halves = new Half[2];
        long looked = -100;

        /** Where in its block it stands. */
        final Vec3 off;

        Plant(long pos, boolean tall, PlantLean.Kind kind, Vec3 off) {
            this.pos = pos;
            this.tall = tall;
            this.off = off;
            lean = new PlantLean(kind, pos);
        }
    }

    /** Half of a plant, or all of a low one: its faces, their corners for {@link PlantBend}, its light and its colour. */
    private record Half(List<BakedQuad> quads, double[][] corners, int light, float r, float g, float b) {}

    private static final Long2ObjectOpenHashMap<Plant> PLANTS = new Long2ObjectOpenHashMap<>();
    /** The blocks left out of the land's mesh. Read by the threads that make it, so it is never changed, only swapped. */
    private static volatile LongSet out = LongSet.of();
    private static boolean changed;
    private static final LongLinkedOpenHashSet SECTIONS = new LongLinkedOpenHashSet();

    static boolean bends(Block b) {
        // Not those that lie flat, and not those one stands on.
        return b instanceof BushBlock && !(b instanceof WaterlilyBlock || b instanceof PinkPetalsBlock || b instanceof AzaleaBlock || b instanceof SeaPickleBlock);
    }

    private static PlantLean.Kind kind(BlockState s) {
        Block b = s.getBlock();
        if (!s.getFluidState().isEmpty()) return PlantLean.Kind.WATER;
        return b instanceof DeadBushBlock || b instanceof SaplingBlock || b instanceof SweetBerryBushBlock || b instanceof FungusBlock || b instanceof MushroomBlock
                || s.is(Blocks.ROSE_BUSH) || s.is(Blocks.LILAC) || s.is(Blocks.PEONY) ? PlantLean.Kind.WOOD
                : b instanceof FlowerBlock || s.is(Blocks.SUNFLOWER) ? PlantLean.Kind.FLOWER : PlantLean.Kind.GRASS;
    }

    private static final Map<BlockState, Boolean> FLAT = new IdentityHashMap<>();

    /** Whether a plant is only crossed pictures, lit the same all over. One with a shape of its own would change its shading when drawn here. */
    private static boolean flat(Minecraft mc, BlockState s) {
        return FLAT.computeIfAbsent(s, k -> {
            BakedModel model = mc.getBlockRenderer().getBlockModel(k);
            for (Direction side : SIDES) for (BakedQuad q : model.getQuads(k, side, RandomSource.create(0), ModelData.EMPTY, null)) if (q.isShade()) return false;
            return true;
        });
    }

    static void tick(Minecraft mc, ClientLevel level, Vec3 eye) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof CreatureEntity || e == mc.player || Grounding.form(e) != null) || Grounding.hidden(e) || e.isPassenger() || e.distanceToSqr(eye) > NEAR * NEAR || e.isSpectator()) continue;
            double reach = e.getBbWidth() * 0.5 + PlantLean.TOUCH, look = reach + AHEAD, vx = e.getX() - e.xo, vz = e.getZ() - e.zo;
            boolean stands = vx * vx + vz * vz < 1e-5;
            int y = Mth.floor(e.getY() + 0.1);
            for (int x = Mth.floor(e.getX() - look); x <= Mth.floor(e.getX() + look); x++)
                for (int z = Mth.floor(e.getZ() - look); z <= Mth.floor(e.getZ() + look); z++)
                    for (int dy = -1; dy <= 1; dy++) {
                        long key = BlockPos.asLong(x, y + dy, z);
                        Plant p = PLANTS.get(key);
                        double dx = e.getX() - x - 0.5, dz = e.getZ() - z - 0.5;
                        if (p == null || p.leaving >= 0) {
                            if (stands && dx * dx + dz * dz > (reach + 0.75) * (reach + 0.75)) continue; // its stems can be nearer than its middle
                            if ((p = live(mc, level, at, x, y + dy, z, p)) == null) continue;
                        }
                        if (e.getY() < y + dy + (p.tall ? 1.9 : 0.9) && e.getY() + e.getBbHeight() > y + dy) p.lean.push(dx - p.off.x, dz - p.off.z, vx, vz, reach);
                    }
        }
        blow(mc, level, eye, at);
        var all = PLANTS.values().iterator();
        while (all.hasNext()) {
            Plant p = all.next();
            p.lean.step();
            boolean plant = bends(level.getBlockState(at.set(p.pos)).getBlock());
            if (p.leaving > 0) p.leaving--;
            else if (p.leaving == 0) all.remove();
            else if (!plant || p.lean.idle() > REST) {
                p.leaving = plant ? OVERLAP : 0;
                mark(p);
            }
        }
        if (changed) {
            changed = false;
            LongOpenHashSet now = new LongOpenHashSet(PLANTS.size() * 2);
            for (Plant p : PLANTS.values()) if (p.leaving < 0) {
                now.add(p.pos);
                if (p.tall) now.add(BlockPos.offset(p.pos, Direction.UP));
            }
            out = now;
        }
        for (int i = 0; i < REMESH && !SECTIONS.isEmpty(); i++) {
            long s = SECTIONS.removeFirstLong();
            mc.levelRenderer.setSectionDirty(SectionPos.x(s), SectionPos.y(s), SectionPos.z(s));
        }
    }

    /** The plant at a place, taken out of the land's mesh if it was in it; null if there is none that bends, or no room for more. */
    private static Plant live(Minecraft mc, ClientLevel level, BlockPos.MutableBlockPos at, int x, int y, int z, Plant p) {
        BlockState s = level.getBlockState(at.set(x, y, z));
        if (!bends(s.getBlock()) || !flat(mc, s) || s.hasProperty(DoublePlantBlock.HALF) && s.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.UPPER) return null;
        if (p == null) {
            if (PLANTS.size() >= MOST) return null;
            long key = BlockPos.asLong(x, y, z);
            PLANTS.put(key, p = new Plant(key, s.getBlock() instanceof DoublePlantBlock, kind(s), s.getOffset(level, at)));
        }
        p.leaving = -1;
        mark(p);
        return p;
    }

    /** How near the camera a wind bends plants. */
    private static final int BLOWN = 9;
    private static Vec3 gust;
    private static double gustFar, gustHard;

    /** A wind that runs out from a place: how far it has come, and how hard it blows. Holds for one tick. */
    public static void gust(Vec3 from, double far, double hard) {
        gust = from;
        gustFar = far;
        gustHard = hard;
    }

    private static void blow(Minecraft mc, ClientLevel level, Vec3 eye, BlockPos.MutableBlockPos at) {
        Vec3 from = gust;
        gust = null;
        if (from == null || gustHard < 0.05) return;
        int ex = Mth.floor(eye.x), ey = Mth.floor(eye.y), ez = Mth.floor(eye.z);
        // From the player outwards, so that what there is room for is what is near.
        for (int far = 0; far <= BLOWN; far++) for (int x = ex - far; x <= ex + far; x++) for (int z = ez - far; z <= ez + far; z += Math.abs(x - ex) == far ? 1 : Math.max(1, 2 * far)) {
            double dx = x + 0.5 - from.x, dz = z + 0.5 - from.z, d = Math.hypot(dx, dz);
            if (d > gustFar || d < 0.5) continue;
            for (int y = ey - 4; y <= ey + 1; y++) {
                Plant p = PLANTS.get(BlockPos.asLong(x, y, z));
                if (p == null && PLANTS.size() >= MOST * 3 / 4) continue; // the rest is for bodies
                if ((p == null || p.leaving >= 0) && (p = live(mc, level, at, x, y, z, p)) == null) continue;
                // Waves in it, so that a field ripples and doesn't just lie down.
                p.lean.blow(dx / d, dz / d, gustHard * (0.55 + 0.45 * Math.sin((gustFar - d) * 0.9)));
            }
        }
    }

    private static void mark(Plant p) {
        changed = true;
        SECTIONS.add(SectionPos.blockToSection(p.pos));
        if (p.tall) SECTIONS.add(SectionPos.blockToSection(BlockPos.offset(p.pos, Direction.UP)));
    }

    /** Within this many blocks of the camera a face is cut into blades of two pixels, beyond it of four. */
    private static final double CLOSE = 5;

    static void draw(Minecraft mc, MultiBufferSource.BufferSource buffers, Vec3 cam, float partial) {
        if (PLANTS.isEmpty()) return;
        PoseStack pose = new PoseStack();
        VertexConsumer vc = buffers.getBuffer(RenderType.cutout());
        long now = mc.level.getGameTime();
        for (Plant p : PLANTS.values()) {
            if (now - p.looked >= 10 || now < p.looked) look(mc, p, now);
            double x = BlockPos.getX(p.pos) + p.off.x - cam.x, y = BlockPos.getY(p.pos) + p.off.y - cam.y, z = BlockPos.getZ(p.pos) + p.off.z - cam.z;
            boolean straight = p.lean.straight();
            int cuts = x * x + y * y + z * z < CLOSE * CLOSE ? 8 : 4;
            for (int half = 0; half < 2; half++) {
                Half h = p.halves[half];
                if (h == null) break;
                double floor = half;
                for (int i = 0; i < h.quads.size(); i++) {
                    BakedQuad q = h.quads.get(i);
                    boolean tint = q.isTinted();
                    float r = tint ? h.r : 1, g = tint ? h.g : 1, b = tint ? h.b : 1;
                    if (straight) {
                        pose.pushPose();
                        pose.translate(x, y + floor, z);
                        vc.putBulkData(pose.last(), q, r, g, b, 1, h.light, OverlayTexture.NO_OVERLAY);
                        pose.popPose();
                        continue;
                    }
                    int colour = FastColor.ARGB32.colorFromFloat(1, r, g, b);
                    var n = q.getDirection().getNormal();
                    PlantBend.face(h.corners[i], p.lean, partial, cuts, cuts / 2, floor, p.tall ? 2 : 1, (cx, cy, cz, u, v) ->
                            vc.addVertex((float) (x + cx), (float) (y + floor + cy), (float) (z + cz), colour, (float) u, (float) v, OverlayTexture.NO_OVERLAY, h.light, n.getX(), n.getY(), n.getZ()));
                }
            }
        }
        buffers.endBatch(RenderType.cutout());
    }

    private static void look(Minecraft mc, Plant p, long now) {
        p.looked = now - (p.looked < 0 ? Math.floorMod(p.pos, 10) : 0); // not all of them in the same tick later on
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        RandomSource random = RandomSource.create();
        for (int half = 0; half < 2; half++) {
            p.halves[half] = null;
            BlockState s = mc.level.getBlockState(at.set(p.pos).move(0, half, 0));
            if (half > 0 && !p.tall || !bends(s.getBlock())) return;
            List<BakedQuad> quads = new ArrayList<>();
            BakedModel model = mc.getBlockRenderer().getBlockModel(s);
            long seed = s.getSeed(at);
            for (Direction side : SIDES) {
                random.setSeed(seed);
                quads.addAll(model.getQuads(s, side, random, ModelData.EMPTY, null));
            }
            int tint = mc.getBlockColors().getColor(s, mc.level, at, 0);
            p.halves[half] = new Half(quads, quads.stream().map(LivePlants::corners).toArray(double[][]::new), LevelRenderer.getLightColor(mc.level, s, at),
                    (tint >> 16 & 255) / 255f, (tint >> 8 & 255) / 255f, (tint & 255) / 255f);
        }
    }

    private static double[] corners(BakedQuad q) {
        int[] v = q.getVertices();
        double[] c = new double[20];
        for (int i = 0; i < 4; i++) {
            int from = i * v.length / 4;
            for (int k = 0; k < 3; k++) c[i * 5 + k] = Float.intBitsToFloat(v[from + k]);
            for (int k = 0; k < 2; k++) c[i * 5 + 3 + k] = Float.intBitsToFloat(v[from + 4 + k]); // after the colour
        }
        return c;
    }

    /** A model's faces by side, and those on none. */
    private static final Direction[] SIDES = {null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

    /** Puts every plant back in the land's mesh, when this is turned off. */
    static void letGo(Minecraft mc) {
        if (PLANTS.isEmpty() && out.isEmpty()) return;
        for (Plant p : PLANTS.values()) mark(p);
        PLANTS.clear();
        out = LongSet.of();
        changed = false;
        SECTIONS.forEach(s -> mc.levelRenderer.setSectionDirty(SectionPos.x(s), SectionPos.y(s), SectionPos.z(s)));
        SECTIONS.clear();
    }

    static void clear() {
        FLAT.clear();
        PLANTS.clear();
        SECTIONS.clear();
        out = LongSet.of();
        changed = false;
    }

    // ---- the land's own mesh -------------------------------------------------------------------------------------

    private static final ModelProperty<Boolean> LEFT_OUT = new ModelProperty<>();
    private static final ModelData GONE = ModelData.builder().with(LEFT_OUT, true).build();

    /** A plant's model, which is empty where the plant is drawn by itself. */
    private static final class Bendable extends BakedModelWrapper<BakedModel> {
        Bendable(BakedModel model) { super(model); }

        @Override
        public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
            return out.contains(pos.asLong()) ? GONE : super.getModelData(level, pos, state, data);
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand, ModelData data, @Nullable RenderType type) {
            return data.has(LEFT_OUT) ? List.of() : super.getQuads(state, side, rand, data, type);
        }
    }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    static final class Models {
        @SubscribeEvent
        static void baked(ModelEvent.ModifyBakingResult e) {
            for (var id : new ArrayList<>(e.getModels().keySet())) {
                if (id.getVariant().equals("inventory") || id.getVariant().equals("standalone")) continue;
                Block b = BuiltInRegistries.BLOCK.getOptional(id.id()).orElse(null);
                if (b != null && bends(b)) e.getModels().computeIfPresent(id, (k, m) -> new Bendable(m));
            }
        }
    }
}
