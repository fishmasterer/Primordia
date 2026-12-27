package dev.primordia.neoforge.client.ground;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.DeathFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.core.fx.FxPen;
import dev.primordia.core.fx.FxSheet;
import dev.primordia.core.fx.MireFx;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.ApexFxPayload;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Draws the apexes' effects ({@link ApexFx}) where the server says there are any ({@link ApexFxPayload}), and what is seen as one of them dies ({@link DeathFx}). */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class ApexFxClient {
    private ApexFxClient() {}

    private static final class Shown {
        final ApexFx what;
        final Dye dye;
        final int id;
        int target = -1;
        float[] v;
        Vec3 at, was, to;
        /** Ticks it has been there, and since it was last told of. */
        int age, since;
        /** How long after it was let go the tongue is drawn in, or -1 while it is out. */
        int slack = -1;
        /** For one nobody tells of again: when it goes, or -1, and how fast it rises. */
        int until = -1;
        double rises;
        /** How far the way is open in every direction, if that matters. */
        double[] open;

        Shown(ApexFx what, Dye dye, int id, Vec3 at, float[] v) {
            this.what = what;
            this.dye = dye;
            this.id = id;
            this.at = was = to = at;
            this.v = Arrays.copyOf(v, ApexFx.MOST);
        }
    }

    private static final List<Shown> SHOWN = new ArrayList<>();
    private static ClientLevel world;

    private static void here() {
        if (Minecraft.getInstance().level == world) return;
        SHOWN.clear();
        world = Minecraft.getInstance().level;
    }

    public static void told(ApexFxPayload msg) {
        here();
        if (msg.what() == ApexFx.POP) SHOWN.removeIf(s -> s.what == ApexFx.BUBBLE && s.id == msg.id());
        Vec3 at = new Vec3(msg.x(), msg.y(), msg.z());
        if (msg.what().lasts) for (Shown s : SHOWN) if (s.what == msg.what() && s.id == msg.id() && s.slack < 0 && s.until < 0) {
            s.to = at;
            s.v = Arrays.copyOf(msg.v(), ApexFx.MOST);
            s.target = msg.target();
            s.since = 0;
            return;
        }
        Shown s = new Shown(msg.what(), msg.dye(), msg.id(), at, msg.v());
        s.target = msg.target();
        add(s);
    }

    private static void add(Shown s) {
        if (s.what.stopped() && world != null) s.open = open(world, s.at.add(0, 0.6, 0), s.v[1]);
        SHOWN.add(s);
    }

    /** Shows what begins now as an apex dies. */
    private static void dies(CreatureEntity e) {
        int i = 0;
        for (DeathFx.Cue c : DeathFx.of(e.apexBody(), e.getBbWidth() / 2)) {
            i++;
            if (c.from() != e.deathTime) continue;
            double a = Math.toRadians(e.getYRot()), sin = Math.sin(a), cos = Math.cos(a);
            Shown s = new Shown(c.what(), c.dye(), e.getId() * 31 + i, e.position().add(-sin * c.ahead() - cos * c.side(), c.up(), cos * c.ahead() - sin * c.side()), c.what().turned(c.v(), e.getYRot()));
            if (c.what().lasts) s.until = c.until() - c.from();
            s.rises = c.rises();
            add(s);
        }
    }

    /** How far there is nothing in the way, by direction: from +z towards +x. */
    private static double[] open(ClientLevel level, Vec3 from, double far) {
        double[] out = new double[48];
        for (int i = 0; i < out.length; i++) {
            double a = 2 * Math.PI * i / out.length;
            Vec3 to = from.add(Math.sin(a) * far, 0, Math.cos(a) * far);
            out[i] = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getLocation().distanceTo(from);
        }
        return out;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        here();
        if (world == null || mc.isPaused()) return;
        SHOWN.removeIf(s -> {
            s.age++;
            s.since++;
            s.was = s.at;
            if (s.rises != 0) s.to = s.to.add(0, s.rises, 0);
            s.at = s.rises != 0 ? s.to : s.at.lerp(s.to, 0.5); // it is told of every few ticks and glides between
            if (!s.what.lasts) return s.age >= s.what.ticks(s.v);
            if (s.until >= 0) return s.age >= s.until;
            if (s.what != ApexFx.TONGUE) return s.since > ApexFxPayload.GONE;
            if (s.slack < 0 && s.since > ApexFxPayload.EVERY + 1) s.slack = 0;
            return s.slack >= 0 && s.slack++ >= MireFx.LETS_GO_TICKS;
        });
        for (Entity a : world.entitiesForRendering()) if (a instanceof CreatureEntity c && c.deathTime > 0 && c.isApex() && c.fallsDead()) dies(c);
    }

    /** One texture, by what it is drawn on. */
    private record Sheet(FxSheet sheet, ResourceLocation file) {}

    /** The world's pieces of one frame, by what they are drawn from. */
    private static final class Pen extends FxPen {
        record Piece(float[] p, float u0, float v0, float u1, float v1, int argb, int light) {}

        /** In the order the sheets are drawn. */
        final Map<Sheet, List<Piece>> ground = new java.util.TreeMap<>(ORDER), air = new java.util.TreeMap<>(ORDER);
        int light, shade;
        /** Solid pieces, by the block they are cut from. */
        final Map<String, List<Piece>> blocks = new java.util.TreeMap<>();
        private final ClientLevel level;
        private final Vec3 cam;
        private final Map<Long, Ground> known = new HashMap<>();

        Pen(ClientLevel level, Vec3 cam) {
            this.level = level;
            this.cam = cam;
            wx = cam.x;
            wz = cam.z;
        }

        @Override
        protected void side(String block, float[] p, float u0, float v0, float u1, float v1, int argb, boolean bright) {
            blocks.computeIfAbsent(block, k -> new ArrayList<>()).add(new Piece(p, u0, v0, u1, v1, argb, bright ? LightTexture.FULL_BRIGHT : light));
        }

        /** The block one would stand on there, up to so many blocks over or under it; none where something stands in the way. */
        @Override
        protected Ground ground(int column, int row, double y) {
            int from = Mth.floor(y + cam.y + 0.1);
            return known.computeIfAbsent(BlockPos.asLong(column, from, row), k -> {
                BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
                for (int up = GROUND_NEAR; up >= -GROUND_NEAR; up--) {
                    var state = level.getBlockState(at.set(column, from + up, row));
                    if (!state.isCollisionShapeFullBlock(level, at)) continue;
                    if (up == GROUND_NEAR) return null;
                    return new Ground(at.getY() + 1 - cam.y - y, Minecraft.getInstance().getBlockRenderer().getBlockModelShaper().getParticleIcon(state).contents().name().toString());
                }
                return null;
            });
        }

        @Override
        protected void quad(FxSheet sheet, Dye dye, float[] p, float u0, float v0, float u1, float v1, int argb, boolean onGround) {
            boolean bright = dye != null && dye.bright() && sheet.dyes.contains(dye);
            if (onGround && !bright) argb = argb & 0xFF000000 | (argb >> 16 & 255) * shade / 255 << 16 | (argb >> 8 & 255) * shade / 255 << 8 | (argb & 255) * shade / 255;
            (onGround ? ground : air).computeIfAbsent(sheet(sheet, dye), k -> new ArrayList<>()).add(new Piece(p, u0, v0, u1, v1, argb, bright ? LightTexture.FULL_BRIGHT : light));
        }
    }

    private static final java.util.Comparator<Sheet> ORDER = java.util.Comparator.comparing(Sheet::sheet).thenComparing(Sheet::file);
    private static final Map<String, Sheet> SHEETS = new HashMap<>();

    private static Sheet sheet(FxSheet sheet, Dye dye) {
        return SHEETS.computeIfAbsent(sheet.file(dye), f -> new Sheet(sheet, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/fx/" + f + ".png")));
    }

    private static Pen pen;

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        boolean ground = e.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES;
        if (!ground && e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (SHOWN.isEmpty() || mc.level == null || mc.level != world) {
            pen = null;
            return;
        }
        if (ground) pen = laidOut(mc.level, e.getCamera(), e.getPartialTick().getGameTimeDeltaPartialTick(false));
        if (pen == null) return;
        // What lies on the ground first; the rest once the water is there, or it would be drawn over them.
        var buffers = mc.renderBuffers().bufferSource();
        if (ground) pen.blocks.forEach((block, all) -> put(buffers, RenderType.entityCutout(texture(block)), all));
        (ground ? pen.ground : pen.air).forEach((sheet, all) -> put(buffers, ground ? RenderType.entityShadow(sheet.file)
                : (sheet.sheet.soft ? GroundTypes.SOFT : GroundTypes.FIRM).apply(sheet.file), all));
        if (!ground) pen = null;
    }

    private static void put(MultiBufferSource.BufferSource buffers, RenderType type, List<Pen.Piece> all) {
        VertexConsumer vc = buffers.getBuffer(type);
        for (Pen.Piece q : all) for (int i = 0; i < 4; i++)
            vc.addVertex(q.p[i * 3], q.p[i * 3 + 1], q.p[i * 3 + 2]).setColor(q.argb).setUv(i == 0 || i == 3 ? q.u0 : q.u1, i < 2 ? q.v0 : q.v1)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(q.light).setNormal(0, 1, 0);
        buffers.endBatch(type);
    }

    /** How far over and under an effect the ground may be that it moves, blocks. */
    private static final int GROUND_NEAR = 2;

    /** The file of a block's texture, which may be another mod's. */
    private static ResourceLocation texture(String block) { return ResourceLocation.parse(block).withPath(p -> "textures/" + p + ".png"); }

    private static Pen laidOut(ClientLevel level, Camera camera, float partial) {
        Pen pen = new Pen(level, camera.getPosition());
        var left = camera.getLeftVector();
        var up = camera.getUpVector();
        pen.view(-left.x(), -left.y(), -left.z(), up.x(), up.y(), up.z());
        Vec3 cam = camera.getPosition();
        for (Shown s : SHOWN) {
            BlockPos on = BlockPos.containing(s.at.x, s.at.y + 0.5, s.at.z);
            pen.light = LevelRenderer.getLightColor(level, on);
            pen.shade = Prints.shaded(level, on, 0xFFFFFF) & 255;
            Vec3 at = s.was.lerp(s.at, partial).subtract(cam);
            double age = s.age + partial;
            s.what.draw(pen, s.dye, at.x, at.y, at.z, s.what == ApexFx.TONGUE ? tongue(level, s, at, age, cam, partial) : s.v, age, s.id, s.open);
        }
        return pen;
    }

    /** To the end of a tongue that is out, whoever it holds, and how taut it is. */
    private static float[] tongue(ClientLevel level, Shown s, Vec3 mouth, double age, Vec3 cam, float partial) {
        Entity held = s.target < 0 ? null : level.getEntity(s.target);
        Vec3 way = held == null ? new Vec3(s.v[0], s.v[1], s.v[2]) : held.getPosition(partial).add(0, held.getBbHeight() * 0.55, 0).subtract(cam).subtract(mouth);
        if (held != null && way.length() > held.getBbWidth() / 2) way = way.scale(1 - held.getBbWidth() / 2 / way.length()); // it sticks to its side
        double back = s.slack < 0 ? 0 : Mth.clamp((s.slack - 1 + partial) / MireFx.LETS_GO_TICKS, 0, 1);
        way = way.scale(Math.min(1, (age + 0.5) / 2) * (1 - back));
        return new float[]{(float) way.x, (float) way.y, (float) way.z, (float) (1 - back)};
    }
}
