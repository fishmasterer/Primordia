package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.tidepool.MicroSwimmers.Kind;
import dev.primordia.core.tidepool.PoolLife;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.tidepool.MicroSwimmer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Now and then something swims by at the edge of the murk: a big Gulper, or a shoal of Glimmerfry, as a dark shape and
 * no more. They are the pool's own animals but not really there: only this client draws them, they can't be met,
 * bitten or heard, and they turn away before you are close enough to find out ({@link PoolLife}).
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
final class PoolPasser {
    private PoolPasser() {}

    private static final int SHOAL = 11;
    /** How much bigger than its kind a shape is, to be a shape at all from so far off. */
    private static final double GREAT = 2.2;

    private static final List<MicroSwimmer> SHAPES = new ArrayList<>();
    /** How much of its colour a shape keeps. No light at all is not enough: a Spawnling's eyes ({@link PoolView#sight}) lift that to most of full by day. */
    private static final float SHOWS = 0.12f;
    /** Where the middle of them is, the way it goes, and the way it came in, along which a shoal is drawn out. */
    private static Vec3 at = Vec3.ZERO, way = Vec3.ZERO, line = Vec3.ZERO;
    private static int left, wait = 200;

    /** Whether this is a passing shape, which is always dark. */
    static boolean is(Entity e) {
        return !SHAPES.isEmpty() && e instanceof MicroSwimmer m && SHAPES.contains(m);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        LocalPlayer p = PoolView.spawnling(mc);
        if (p == null || !PoolView.on() || !PoolWater.rich() || !p.isUnderWater()) {
            SHAPES.clear();
            return;
        }
        if (SHAPES.isEmpty()) {
            if (--wait > 0) return;
            wait = PoolLife.PASS_LEAST + p.getRandom().nextInt(PoolLife.PASS_MOST - PoolLife.PASS_LEAST);
            // With no room for it here, it is looked for again soon.
            if (!start(p, PoolLife.big(p.getRandom().nextDouble()), p.getRandom().nextDouble() * Math.PI * 2)) wait = 100;
            return;
        }
        Vec3 from = at.subtract(p.getEyePosition());
        double off = from.horizontalDistance(), murk = PoolView.murk();
        if (off < murk * PoolLife.PASS_SHY) way = way.scale(0.9).add(new Vec3(from.x, 0, from.z).normalize().scale(PoolLife.PASS_SPEED * 0.25));
        at = at.add(way);
        if (--left <= 0 || off > murk * 1.1 || !water(p.level(), at.add(way.normalize().scale(1.5)))) {
            SHAPES.clear();
            return;
        }
        place(p.level(), false);
    }

    /** Sends one across the view, this way round from the eyes. False with no open water there. */
    static boolean start(LocalPlayer p, boolean big, double angle) {
        double far = PoolView.murk() * PoolLife.PASS_AT, half = PoolView.murk() * 0.6;
        Vec3 out = new Vec3(Math.cos(angle), 0, Math.sin(angle)), along = new Vec3(-out.z, 0, out.x);
        Vec3 mid = p.getEyePosition().add(out.scale(far)).add(0, big ? 0.8 : 1.2, 0), first = null;
        // It comes in where the water is open the whole way to the middle.
        for (double s = 0; s <= half && water(p.level(), mid.subtract(along.scale(s))); s += 1) first = mid.subtract(along.scale(s));
        if (first == null || !water(p.level(), mid.add(along.scale(3)))) return false;
        at = first;
        line = along;
        way = along.scale(PoolLife.PASS_SPEED);
        left = (int) (half * 2 / PoolLife.PASS_SPEED);
        SHAPES.clear();
        for (int i = 0; i < (big ? 1 : SHOAL); i++) {
            MicroSwimmer m = MicroSwimmer.create(p.level(), at, big ? Kind.GULPER : Kind.GRAZER);
            var scale = m.getAttribute(Attributes.SCALE);
            if (scale != null) scale.setBaseValue(scale.getBaseValue() * GREAT);
            SHAPES.add(m);
        }
        place(p.level(), true);
        return true;
    }

    private static boolean water(Level level, Vec3 at) {
        return level.getFluidState(BlockPos.containing(at)).is(FluidTags.WATER);
    }

    /** Puts every shape where it is this tick, facing the way it goes itself, and has it swim. */
    private static void place(Level level, boolean first) {
        // Where each has its place does not turn with the way they go, or the shoal would wheel round like one body.
        Vec3 on = line, across = new Vec3(-on.z, 0, on.x);
        double now = level.getGameTime() / 20.0;
        for (int i = 0; i < SHAPES.size(); i++) {
            MicroSwimmer m = SHAPES.get(i);
            Vec3 by = beside(i, now, on, across), to = at.add(by);
            // Its own way: the shoal's, and how it moves about in it.
            Vec3 goes = way.add(by.subtract(beside(i, now - 0.05, on, across)));
            float heads = (float) Math.toDegrees(Math.atan2(-goes.x, goes.z)), yaw = first ? heads : Mth.rotLerp(PoolLife.turns(i), m.yBodyRot, heads);
            m.setOldPosAndRot();
            m.yBodyRotO = first ? yaw : m.yBodyRot;
            m.yHeadRotO = first ? yaw : m.yHeadRot;
            m.setPos(to);
            m.setYRot(yaw);
            m.yBodyRot = m.yHeadRot = yaw;
            if (first) m.setOldPosAndRot();
            m.setDeltaMovement(way);
            // The game never ticks these, so their bodies are told to swim here.
            for (int n = first ? PoolLife.swum(i) : 1; n > 0; n--) m.swimsAlong(goes, first ? 0 : Mth.wrapDegrees(yaw - m.yBodyRotO));
            m.tickCount++;
        }
    }

    /** Where one of them is, from the middle of them all. */
    private static Vec3 beside(int i, double seconds, Vec3 on, Vec3 across) {
        if (SHAPES.size() == 1) return Vec3.ZERO;
        double[] by = PoolLife.place(i, seconds);
        return on.scale(by[0] * GREAT).add(0, by[1] * GREAT, 0).add(across.scale(by[2] * GREAT));
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent e) {
        if (SHAPES.isEmpty() || e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || !PoolView.inPool(e.getCamera())) return;
        Minecraft mc = Minecraft.getInstance();
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = e.getCamera().getPosition();
        PoseStack ps = e.getPoseStack();
        var buffers = mc.renderBuffers().bufferSource();
        MultiBufferSource dark = type -> new Dark(buffers.getBuffer(type));
        for (MicroSwimmer m : SHAPES) {
            Vec3 to = m.getPosition(partial).subtract(cam);
            ps.pushPose();
            ps.translate(to.x, to.y, to.z);
            mc.getEntityRenderDispatcher().getRenderer(m).render(m, m.getYRot(), partial, ps, dark, 0);
            ps.popPose();
        }
        buffers.endBatch();
    }

    /** Takes the colour out of all that is drawn through it, eyes and glowing parts too. */
    private record Dark(VertexConsumer to) implements VertexConsumer {
        @Override public VertexConsumer addVertex(float x, float y, float z) { to.addVertex(x, y, z); return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { to.setColor((int) (r * SHOWS), (int) (g * SHOWS), (int) (b * SHOWS), a); return this; }
        @Override public VertexConsumer setUv(float u, float v) { to.setUv(u, v); return this; }
        @Override public VertexConsumer setUv1(int u, int v) { to.setUv1(u, v); return this; }
        @Override public VertexConsumer setUv2(int u, int v) { to.setUv2(u, v); return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { to.setNormal(x, y, z); return this; }
    }
}
