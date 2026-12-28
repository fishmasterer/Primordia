package dev.primordia.neoforge.client.ground;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.arena.LairAura;
import dev.primordia.core.look.EyeLights;
import dev.primordia.core.look.Img;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.CampView;
import dev.primordia.neoforge.client.look.CreatureLooks;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * What an apex at its Overworld lair does to the place, as this client shows it ({@link LairAura}): eyes that burn from far off and leave
 * a short trail, a slow glow behind it, mist and drifting things of its land's colour, and the distance leaning to that colour. It
 * all swells and sinks slowly and nothing flashes. Only the nearest apex has any, so the cost is a few dozen soft pictures.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class LairPresence {
    private LairPresence() {}

    /** The apex is looked for this often, ticks. */
    private static final int LOOK = 10;
    /** Its mist stays where it is until it has gone this far from the middle of it, blocks. */
    private static final double DRAGS = 7;
    /** Places of its eyes kept for their trail, one each tick. */
    private static final int TRAIL = 6;
    /** No darker than this block light at its lair: it could not be seen at night. */
    private static final int LIT = 7;

    /** One of its eyes in the world. */
    private record Eye(Vec3 at, double size, int rgb) {}

    @Nullable private static CreatureEntity apex;
    @Nullable private static LairAura aura;
    @Nullable private static Vec3 middle;
    private static double near, wasNear, night;
    private static final ArrayDeque<List<Eye>> TRAILS = new ArrayDeque<>();
    private static List<Eye> eyes = List.of();
    private static long drawn;
    /** The glow sheet of the apex now shown, and where on it the lights are. */
    @Nullable private static Img sheet;
    @Nullable private static EyeLights lights;

    static void forget() {
        apex = null;
        aura = null;
        middle = null;
        near = wasNear = 0;
        TRAILS.clear();
        eyes = List.of();
        lights = null;
        sheet = null;
    }

    /** Whether it is an apex at home in the Overworld, as far as a client can tell. */
    private static boolean home(CreatureEntity c) { return c.isApex() && !c.isTame() && c.isAlive() && Air.home(c.level()) && c.land() != null; }

    /** How much of an apex's air the camera is in now, 0 to 1. */
    public static double near() { return Grounding.on() ? near : 0; }

    /** The light a body is drawn in: an apex at its lair is never lost in the dark. */
    public static int light(CreatureEntity c, int light) {
        return c.isApex() && home(c) ? LightTexture.pack(Math.max(LIT, LightTexture.block(light)), LightTexture.sky(light)) : light;
    }

    static void tick(ClientLevel level, Vec3 eye, long now) {
        if (now % LOOK == 0 || apex != null && (apex.isRemoved() || !home(apex))) {
            CreatureEntity best = null;
            double least = LairAura.EYES * LairAura.EYES;
            if (Air.home(level)) for (Entity e : level.entitiesForRendering()) {
                if (!(e instanceof CreatureEntity c) || !c.isApex() || !home(c) || Grounding.hidden(c)) continue;
                double d = c.distanceToSqr(eye);
                if (d >= least) continue;
                least = d;
                best = c;
            }
            if (best != apex) {
                forgetEyes();
                middle = best == null ? null : best.position();
                if (best != null) aura = LairAura.of(best.land().name());
            }
            apex = best;
        }
        wasNear = near;
        double want = apex == null ? 0 : LairAura.near(apex.position().distanceTo(eye));
        near += (want - near) * 0.06;
        if (near < 0.002 && want == 0) near = 0;
        if (apex == null || aura == null) return;
        double day = Mth.clamp((level.getSkyDarken(1) - 0.2) / 0.8, 0, 1) * level.getBrightness(LightLayer.SKY, apex.blockPosition().above(3)) / 15.0;
        night = 1 - day;
        Vec3 off = apex.position().subtract(middle);
        if (off.length() > DRAGS) middle = middle.add(off.scale(0.02));
        TRAILS.addFirst(eyes);
        while (TRAILS.size() > TRAIL) TRAILS.removeLast();
        if (now - drawn > 3) eyes = List.of();
        drift(level, aura, level.random);
    }

    private static void forgetEyes() {
        TRAILS.clear();
        eyes = List.of();
    }

    /** What its land's air carries, all about the lair. */
    private static void drift(ClientLevel level, LairAura a, RandomSource r) {
        if (near < 0.05) return;
        double many = near * switch (a.drift) {
            case EMBER -> 0.9;
            case STREAK -> 1.1;
            case BUBBLE -> 0.6;
            case FIREFLY, GLOWDUST, SPORE -> 0.35;
            case SEED -> 0.25;
        };
        if (r.nextDouble() >= many) return;
        double way = r.nextDouble() * Math.PI * 2, far = 15 * Math.sqrt(r.nextDouble());
        double x = middle.x + Math.cos(way) * far, y = middle.y + 0.3 + r.nextDouble() * 6, z = middle.z + Math.sin(way) * far;
        switch (a.drift) {
            case EMBER -> MoteParticle.ambient(Motes.EMBER, x, y - 0.2, z, r.nextGaussian() * 0.01, 0.02 + r.nextDouble() * 0.03, r.nextGaussian() * 0.01, a.driftRgb);
            case STREAK -> MoteParticle.ambient(Motes.STREAK, x, y, z, 0.16 + r.nextDouble() * 0.1, -0.01, 0.05, a.driftRgb);
            case FIREFLY -> MoteParticle.ambient(Motes.FIREFLY, x, y, z, 0, 0, 0, a.driftRgb);
            case GLOWDUST -> MoteParticle.ambient(Motes.GLOWDUST, x, y, z, 0, 0.004, 0, a.driftRgb);
            case SPORE -> MoteParticle.ambient(Motes.SPORE, x, y, z, 0, 0.004, 0, a.driftRgb);
            case SEED -> MoteParticle.ambient(Motes.SEED, x, y + 1, z, 0.02, 0, 0, a.driftRgb);
            case BUBBLE -> { if (apex.isInWater()) MoteParticle.ambient(Motes.BUBBLE, x, y, z, 0, 0.03, 0, a.driftRgb); }
        }
    }

    // ---- the distance ----------------------------------------------------------------------------------------------

    /** A colour of the distance leaning to the lair's. */
    static Vec3 lean(Vec3 c, double much) {
        double k = near() * much;
        if (k <= 0 || aura == null) return c;
        double bright = Mth.lerp(night, 0.62, 0.2);
        return c.lerp(Vec3.fromRGB24(aura.mist).scale(bright), k * Mth.lerp(night, 0.55, 0.8));
    }

    /** How far one can see in its air, of {@code far}. */
    static float sight(float far) { return (float) Mth.lerp(near(), far, Math.min(far, 80)); }

    // ---- its eyes, taken from its body as it is drawn ----------------------------------------------------------------

    static void body(CreatureEntity c, List<OrientedBox> boxes, @Nullable CreatureLooks.Entry look, PoseStack.Pose last, double size, Vec3 cam, long now) {
        if (c != apex || look == null || look.look() == null || !look.look().glows() || c.isInvisible()) return;
        if (lights == null || sheet != look.look().glow()) lights = new EyeLights(sheet = look.look().glow());
        List<Eye> at = new ArrayList<>();
        for (EyeLights.Light l : lights.of(boxes)) {
            Vector3f p = last.pose().transformPosition(new Vector3f((float) l.at().x(), (float) l.at().y(), (float) l.at().z()));
            at.add(new Eye(new Vec3(p.x + cam.x, p.y + cam.y, p.z + cam.z), l.size() * size, l.rgb()));
        }
        eyes = at;
        drawn = now;
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || CampView.picture() || apex == null || aura == null || mc.level == null || apex.level() != mc.level || !Grounding.on()) return;
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        Camera camera = e.getCamera();
        Vec3 cam = camera.getPosition(), at = apex.getPosition(partial);
        double far = at.distanceTo(cam), seen = Mth.clamp((LairAura.EYES - far) / 90, 0, 1), seconds = (mc.level.getGameTime() % 1_000_000 + partial) / 20;
        if (seen <= 0) return;
        RenderType type = RenderType.eyes(GroundTypes.soft());
        var buffers = mc.renderBuffers().bufferSource();
        Pen pen = new Pen(buffers.getBuffer(type), camera);
        int mist = aura.mist;
        if (!ShaderPack.on()) { // a shader pack has air of its own, and would light these up
            double in = Mth.lerp(partial, wasNear, near), back = Mth.lerp(night, 0.12, 0.5) * LairAura.breath(seconds) * Math.max(in, 0.35) * seen;
            Vec3 away = at.subtract(cam).multiply(1, 0, 1);
            if (away.lengthSqr() > 1) pen.put(at.add(away.normalize().scale(3.2)).add(0, apex.getBbHeight() * 0.55, 0), 13, mist, back);
            double thick = Mth.lerp(night, 0.06, 0.2) * seen;
            for (int i = 0; i < LairAura.BANKS; i++) {
                LairAura.Bank b = LairAura.bank(i, seconds);
                Vec3 p = middle.add(b.x(), b.y(), b.z());
                // One is never in the middle of a bank: it thins out before the camera.
                pen.put(p, b.size(), mist, thick * b.thick() * Mth.clamp((p.distanceTo(cam) - 2) / 5, 0, 1));
            }
        }
        boolean roars = apex.talk() == dev.primordia.core.anim.BodyTalk.PROUD;
        int k = 0;
        for (List<Eye> was : TRAILS) if (++k > (night < 0.5 ? 1 : 0)) for (Eye o : was) pen.eye(o, 1.6, 0.1 * (1 - k / (TRAIL + 1.0)) * night * seen);
        for (Eye o : eyes) {
            pen.eye(o, 4.2, Mth.lerp(night, 0.18, 0.62) * (roars ? 1.4 : 1) * seen);
            pen.eye(o, 1.5, Mth.lerp(night, 0.3, 0.95) * seen);
        }
        buffers.endBatch(type);
    }

    /** Puts soft round lights in the world, turned to the camera. */
    private record Pen(VertexConsumer vc, Vec3 cam, Vector3f left, Vector3f up) {
        Pen(VertexConsumer vc, Camera c) { this(vc, c.getPosition(), c.getLeftVector(), c.getUpVector()); }

        /** An eye's light: no smaller on the screen than some way off, and a little before the face it is in. */
        void eye(Eye o, double wide, double bright) {
            Vec3 to = cam.subtract(o.at);
            double far = to.length();
            if (far > 0.5) put(o.at.add(to.scale(0.35 / far)), o.size * wide * Math.max(1, far / 26), o.rgb, bright);
        }

        void put(Vec3 at, double size, int rgb, double bright) {
            if (bright < 0.004) return;
            float h = (float) (size / 2), x = (float) (at.x - cam.x), y = (float) (at.y - cam.y), z = (float) (at.z - cam.z), k = (float) Math.min(1, bright);
            int c = 0xFF000000 | (int) ((rgb >> 16 & 255) * k) << 16 | (int) ((rgb >> 8 & 255) * k) << 8 | (int) ((rgb & 255) * k);
            for (int i = 0; i < 4; i++) { // round against the clock, as the camera sees it
                float s = i == 0 || i == 3 ? h : -h, t = i < 2 ? -h : h;
                vc.addVertex(x + left.x() * s + up.x() * t, y + left.y() * s + up.y() * t, z + left.z() * s + up.z() * t).setColor(c).setUv(s > 0 ? 0 : 1, t > 0 ? 0 : 1)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
            }
        }
    }
}
