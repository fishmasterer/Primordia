package dev.primordia.neoforge.client.ground;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.DeathFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.core.fx.FxPen;
import dev.primordia.core.fx.MireFx;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.client.moment.GrantMoment;
import dev.primordia.neoforge.network.ApexFxPayload;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.effect.MobEffects;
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
        if (msg.what() == ApexFx.MOORED && msg.v().length > 1 && msg.v()[1] == 0) {
            SHOWN.removeIf(s -> s.what == ApexFx.MOORED && s.id == msg.id());
            return;
        }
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
            if (s.what != ApexFx.TONGUE) return s.since > (s.what == ApexFx.MOORED ? ApexFx.MOORED_GONE : ApexFxPayload.GONE);
            if (s.slack < 0 && s.since > ApexFxPayload.EVERY + 1) s.slack = 0;
            return s.slack >= 0 && s.slack++ >= MireFx.LETS_GO_TICKS;
        });
        for (Entity a : world.entitiesForRendering()) if (a instanceof CreatureEntity c && c.deathTime > 0 && c.isApex() && c.fallsDead() && !GrantMoment.actor(c)) dies(c);
    }

    /** The world's pieces of one frame, by what they are drawn from. */
    private static final class Pen extends FxPen {
        record Piece(float[] p, float u0, float v0, float u1, float v1, int argb, int light) {}

        int light;
        /** By the block they are cut from. */
        final Map<String, List<Piece>> blocks = new HashMap<>();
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

        /** The block one would stand on there, or the top of the water, up to so many blocks over or under it; none where something stands in the way. */
        @Override
        protected Ground ground(int column, int row, double y) {
            int from = Mth.floor(y + cam.y + 0.1);
            return known.computeIfAbsent(BlockPos.asLong(column, from, row), k -> {
                BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
                for (int up = GROUND_NEAR; up >= -GROUND_NEAR; up--) {
                    var state = level.getBlockState(at.set(column, from + up, row));
                    var water = state.getFluidState();
                    if (up < GROUND_NEAR && !water.isEmpty() && level.getFluidState(at.above()).isEmpty()) return new Ground(at.getY() + water.getOwnHeight() - cam.y - y, WATER);
                    if (!state.isCollisionShapeFullBlock(level, at)) continue;
                    if (up == GROUND_NEAR) return null;
                    return new Ground(at.getY() + 1 - cam.y - y, Minecraft.getInstance().getBlockRenderer().getBlockModelShaper().getParticleIcon(state).contents().name().toString());
                }
                return null;
            });
        }
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || SHOWN.isEmpty() && !staged() || mc.level == null || mc.level != world && !staged()) return;
        var buffers = mc.renderBuffers().bufferSource();
        // Minecraft's own Darkness hides what makes the moves and never the signs of them, or nobody could step aside.
        float fog = RenderSystem.getShaderFogStart(), fogEnds = RenderSystem.getShaderFogEnd();
        if (inTheDark(mc)) {
            RenderSystem.setShaderFogStart(Float.MAX_VALUE / 2);
            RenderSystem.setShaderFogEnd(Float.MAX_VALUE);
        }
        laidOut(mc.level, e.getCamera(), e.getPartialTick().getGameTimeDeltaPartialTick(false)).blocks.forEach((block, all) -> put(buffers, RenderType.entityCutout(texture(block)), all, Dye.isWater(block) ? net.minecraft.client.renderer.BiomeColors.getAverageWaterColor(mc.level, e.getCamera().getBlockPosition()) : -1));
        RenderSystem.setShaderFogStart(fog);
        RenderSystem.setShaderFogEnd(fogEnds);
    }

    private static boolean staged() { return GrantMoment.on() || dev.primordia.neoforge.client.moment.CityMoment.on() || dev.primordia.neoforge.client.moment.ActMoment.on() || dev.primordia.neoforge.client.moment.VoyageMoment.on() || dev.primordia.neoforge.client.moment.GateScenes.on() || dev.primordia.neoforge.client.moment.RivalScenes.on() || dev.primordia.neoforge.client.moment.EndingMoment.on() || dev.primordia.neoforge.client.EndingsScreen.on(); }

    private static boolean inTheDark(Minecraft mc) { return mc.player != null && mc.player.hasEffect(MobEffects.DARKNESS); }

    /** @param dye the colour all of it is dyed, as water is, or -1 */
    private static void put(MultiBufferSource.BufferSource buffers, RenderType type, List<Pen.Piece> all, int dye) {
        VertexConsumer vc = buffers.getBuffer(type);
        for (Pen.Piece q : all) for (int i = 0; i < 4; i++)
            vc.addVertex(q.p[i * 3], q.p[i * 3 + 1], q.p[i * 3 + 2]).setColor(dye == -1 ? q.argb : net.minecraft.util.FastColor.ARGB32.multiply(q.argb, dye | 0xFF000000)).setUv(i < 2 ? q.u0 : q.u1, i == 0 || i == 3 ? q.v0 : q.v1)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(q.light).setNormal(0, 1, 0);
        buffers.endBatch(type);
    }

    /** How far over and under an effect the ground may be that it moves, blocks. */
    private static final int GROUND_NEAR = 2;
    /** What the top of water is lifted as. */
    private static final String WATER = "minecraft:block/" + Dye.WATER_ITSELF;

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
            pen.light = inTheDark(Minecraft.getInstance()) ? LightTexture.FULL_BRIGHT : LevelRenderer.getLightColor(level, on);
            Vec3 at = s.was.lerp(s.at, partial).subtract(cam);
            double age = s.age + partial;
            s.what.draw(pen, s.dye, at.x, at.y, at.z, s.what == ApexFx.TONGUE ? tongue(level, s, at, age, cam, partial) : s.v, age, s.id, s.open);
        }
        pen.light = GrantMoment.light();
        GrantMoment.props(pen, cam, partial);
        if (dev.primordia.neoforge.client.EndingsScreen.on()) {
            pen.light = dev.primordia.neoforge.client.EndingsScreen.light();
            dev.primordia.neoforge.client.EndingsScreen.props(pen, cam, partial);
        }
        if (dev.primordia.neoforge.client.moment.EndingMoment.on()) {
            pen.light = dev.primordia.neoforge.client.moment.EndingMoment.light();
            dev.primordia.neoforge.client.moment.EndingMoment.props(pen, cam, partial);
        }
        if (dev.primordia.neoforge.client.moment.CityMoment.on()) {
            pen.light = dev.primordia.neoforge.client.moment.CityMoment.light();
            dev.primordia.neoforge.client.moment.CityMoment.props(pen, cam, partial);
        }
        if (dev.primordia.neoforge.client.moment.ActMoment.on()) dev.primordia.neoforge.client.moment.ActMoment.props(pen, l -> pen.light = l, cam, partial);
        if (dev.primordia.neoforge.client.moment.VoyageMoment.on()) {
            pen.light = dev.primordia.neoforge.client.moment.VoyageMoment.light();
            dev.primordia.neoforge.client.moment.VoyageMoment.props(pen, cam, partial);
        }
        dev.primordia.neoforge.client.moment.GateScenes.props(pen, cam, partial, light -> pen.light = light);
        dev.primordia.neoforge.client.moment.RivalScenes.props(pen, cam, partial, light -> pen.light = light);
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
