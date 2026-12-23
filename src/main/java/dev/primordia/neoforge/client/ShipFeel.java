package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ship.ShipAnim;
import dev.primordia.core.voyage.ship.SpeedFeel;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Matrix4f;

/**
 * Speed you can feel (parts-and-flight.md 5b), drawn on each player's own game from what every ship already sends: puffs from
 * the small jets, the ground kicked up below, vapour off the wing tips, streaks of wind past the glass, a pale cone at the nose
 * at top speed, a wider view, a shake on a boost, and in the Deep the stars bunched ahead and drawn into lines
 * ({@link DeepSky}). The server sends nothing for any of it. Each part has a client setting.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class ShipFeel {
    private ShipFeel() {}

    /** Ships further off than this, in blocks, make no puffs or dust. */
    private static final double NEAR = 96;

    static boolean flames() {
        return PrimordiaConfig.get(PrimordiaClientConfig.SHIP_FLAMES);
    }

    static boolean wind() {
        return PrimordiaConfig.get(PrimordiaClientConfig.SHIP_WIND);
    }

    static boolean light() {
        return PrimordiaConfig.get(PrimordiaClientConfig.SHIP_LIGHT) && !shaders();
    }

    private static Boolean shaders;

    /** Another mod's shaders draw the sky their own way: the bent light and the pull are left to them. */
    private static boolean shaders() {
        if (shaders == null) shaders = ModList.get().isLoaded("iris") || ModList.get().isLoaded("oculus");
        return shaders;
    }

    // ---- the ship you are in ----------------------------------------------------------------------------------

    /** The share of its top speed the ship you are in goes, eased; whether it is in air; whether it boosts; its spool. */
    private static double speed, speedWas, widened, widenedWas;
    private static boolean air, boost;
    private static float spool;
    /** Which way it goes, as a unit, in the world. */
    private static Vec3 way = new Vec3(0, 0, 1);

    /** The ship the player rides, or null. */
    static ShipEntity mine() {
        var p = Minecraft.getInstance().player;
        return p != null && p.getVehicle() instanceof ShipEntity s ? s : null;
    }

    /** How hard the stars bend round the ship you are in, 0 for none, and the way it goes ({@link DeepSky}). */
    static double bend() {
        return mine() == null || !light() ? 0 : SpeedFeel.bend(speed, boost, spool);
    }

    static Vec3 way() {
        return way;
    }

    static boolean boosting() {
        return boost;
    }

    /** How hard a ship shakes as it is drawn, 0 to 1: a little on a boost, more as a jump is about to go. */
    static float shake(ShipEntity s, float partial) {
        if (!PrimordiaConfig.get(PrimordiaClientConfig.SCREEN_SHAKE)) return 0;
        float k = s.boosting() ? 0.5f : 0;
        float sp = s.spool();
        if (sp > 0.85f) k = Math.max(k, (sp - 0.85f) / 0.15f);
        return k;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        ShipEntity me = mine();
        speedWas = speed;
        widenedWas = widened;
        if (me != null) {
            double[] g = me.going();
            double now = Math.sqrt(g[0] * g[0] + g[1] * g[1] + g[2] * g[2]);
            speed += (now - speed) * 0.3;
            air = !Deep.is(me.level());
            boost = me.boosting();
            spool = me.spool();
            Vec3 v = me.position().subtract(me.xo, me.yo, me.zo);
            if (v.lengthSqr() > 1e-6) way = way.lerp(v.normalize(), 0.3).normalize();
        } else {
            speed *= 0.8;
            boost = false;
            spool = 0;
        }
        widened += ((me == null ? 0 : SpeedFeel.wider(speed, boost)) - widened) * 0.15;
        if (wind() && me != null && air) streaks(mc, me);
        else if (gusts != null) java.util.Arrays.fill(live, false);
        RandomSource r = mc.level.random;
        for (Entity en : mc.level.entitiesForRendering()) {
            if (!(en instanceof ShipEntity s) || s.work() != null || s.distanceToSqr(mc.player) > NEAR * NEAR) continue;
            jets(mc, s, r);
            if (wind() && !Deep.is(s.level())) {
                wash(mc, s, r);
                vapour(mc, s, r);
            }
        }
        ShipSounds.tick(mc, me);
    }

    // ---- the small jets ---------------------------------------------------------------------------------------

    /** Puffs from the jets on the side away from where the ship is pushed: a slide, a climb, a brake or a hard turn. */
    private static void jets(Minecraft mc, ShipEntity s, RandomSource r) {
        if (s.getControllingPassenger() == null || s.onGround()) return;
        var jets = s.model().jets();
        if (jets.size() < 8) return;
        double[] p = s.pushed();
        double turn = s.anim.at(1).get(ShipAnim.On.TURN);
        boolean[] fire = new boolean[8];
        double kick = 0.012;
        if (p[0] > kick) fire[2] = fire[3] = true;
        if (p[0] < -kick) fire[0] = fire[1] = true;
        if (p[1] > kick) fire[4] = fire[5] = true;
        if (p[2] < -kick * 1.5) fire[6] = fire[7] = true;
        if (turn > 0.5 && r.nextInt(3) == 0) fire[2] = fire[1] = true;
        if (turn < -0.5 && r.nextInt(3) == 0) fire[0] = fire[3] = true;
        Vec3 v = s.position().subtract(s.xo, s.yo, s.zo);
        for (int i = 0; i < 8; i++) {
            if (!fire[i]) continue;
            ShipMesh.Jet j = jets.get(i);
            double[] at = {j.at()[0], j.at()[1], j.at()[2]};
            Vec3 from = HelmClient.onShip(s, at, 1);
            Vec3 out = HelmClient.onShip(s, new double[]{at[0] + j.way()[0], at[1] + j.way()[1], at[2] + j.way()[2]}, 1).subtract(from);
            for (int k = 0; k < 2; k++) {
                Vec3 go = v.add(out.scale(0.18 + r.nextDouble() * 0.08)).add(r.nextGaussian() * 0.02, r.nextGaussian() * 0.02, r.nextGaussian() * 0.02);
                mc.level.addParticle(ParticleTypes.WHITE_SMOKE, from.x, from.y, from.z, go.x, go.y, go.z);
            }
        }
    }

    // ---- what the ship kicks up -------------------------------------------------------------------------------

    /** Within {@link SpeedFeel#WASH} blocks of the ground, the ship blows up what it flies over: dust, snow, spray or leaves. */
    private static void wash(Minecraft mc, ShipEntity s, RandomSource r) {
        if (s.onGround() || s.getControllingPassenger() == null) return;
        double push = Math.max(s.thrust(), Math.min(1, s.position().subtract(s.xo, s.yo, s.zo).length() / Math.max(0.01, s.fullSpeed(false))));
        if (push < 0.2) return;
        Vec3 at = s.position();
        BlockHitResult hit = mc.level.clip(new ClipContext(at.add(0, 0.2, 0), at.add(0, -SpeedFeel.WASH, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, s));
        if (hit.getType() == HitResult.Type.MISS) return;
        double close = 1 - (at.y - hit.getLocation().y) / SpeedFeel.WASH;
        int n = (int) Math.round((1 + 5 * close) * push);
        BlockPos below = hit.getBlockPos();
        BlockState state = mc.level.getBlockState(below);
        boolean water = !mc.level.getFluidState(below).isEmpty();
        ParticleOptions what = water ? ParticleTypes.SPLASH
                : state.is(BlockTags.LEAVES) ? new BlockParticleOption(ParticleTypes.BLOCK, state)
                : state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.POWDER_SNOW) ? ParticleTypes.SNOWFLAKE
                : new BlockParticleOption(ParticleTypes.DUST_PILLAR, state);
        double wide = s.model().frame().hw() + 1;
        Vec3 ground = hit.getLocation();
        for (int i = 0; i < n; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = wide * (0.6 + r.nextDouble() * 0.6), out = 0.25 + 0.35 * close;
            mc.level.addParticle(what, ground.x + Math.cos(a) * d, ground.y + 0.1, ground.z + Math.sin(a) * d, Math.cos(a) * out, 0.1 + r.nextDouble() * 0.2, Math.sin(a) * out);
            if (water && r.nextInt(3) == 0) mc.level.addParticle(ParticleTypes.CLOUD, ground.x + Math.cos(a) * d, ground.y + 0.3, ground.z + Math.sin(a) * d, Math.cos(a) * 0.1, 0.05, Math.sin(a) * 0.1);
        }
    }

    /** Vapour off the wing tips in a hard turn or a steep climb, and a wake through cloud height. */
    private static void vapour(Minecraft mc, ShipEntity s, RandomSource r) {
        if (s.onGround() || s.getControllingPassenger() == null) return;
        ShipAnim.Moment m = s.anim.at(1);
        double sp = m.get(ShipAnim.On.SPEED), hard = Math.max(Math.abs(m.get(ShipAnim.On.TURN)), Math.abs(m.get(ShipAnim.On.CLIMB)));
        ShipMesh.Frame f = s.model().frame();
        if (sp > 0.45 && hard > 0.55) for (int side : new int[]{-1, 1}) {
            Vec3 tip = HelmClient.onShip(s, new double[]{side * f.hw(), f.high() * 0.45, -f.hl() * 0.2}, 1);
            mc.level.addParticle(ParticleTypes.CLOUD, tip.x, tip.y, tip.z, 0, 0, 0);
        }
        float clouds = mc.level.effects().getCloudHeight();
        if (!Float.isNaN(clouds) && Math.abs(s.getY() + f.high() / 2 - clouds) < 3 && sp > 0.3) for (int i = 0; i < 3; i++) {
            Vec3 tail = HelmClient.onShip(s, new double[]{(r.nextDouble() - 0.5) * f.hw() * 2, f.high() * r.nextDouble(), -f.hl() - r.nextDouble() * 2}, 1);
            mc.level.addParticle(ParticleTypes.CLOUD, tail.x, tail.y, tail.z, 0, 0, 0);
        }
    }

    // ---- wind past the glass ----------------------------------------------------------------------------------

    private static final int GUSTS = 70;
    private static Vec3[] gusts;
    private static final boolean[] live = new boolean[GUSTS];

    /** Keeps the streaks round the view: each stays where it was in the air, so the ship runs past it, and one left behind starts again ahead. */
    private static void streaks(Minecraft mc, ShipEntity me) {
        if (gusts == null) gusts = new Vec3[GUSTS];
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        double room = 7 + me.model().frame().hl();
        RandomSource r = mc.level.random;
        double k = SpeedFeel.wind(speed, boost);
        for (int i = 0; i < GUSTS; i++) {
            boolean wanted = i < GUSTS * k;
            Vec3 g = gusts[i];
            boolean lost = g == null || !live[i] || g.subtract(eye).dot(way) < -room || g.distanceToSqr(eye) > room * room * 4;
            if (wanted && lost) {
                // Ahead, off to a side: never in the middle of the view.
                Vec3 side = way.cross(new Vec3(0, 1, 0));
                if (side.lengthSqr() < 1e-4) side = new Vec3(1, 0, 0);
                side = side.normalize();
                Vec3 up = side.cross(way).normalize();
                double a = r.nextDouble() * Math.PI * 2, d = 1.5 + r.nextDouble() * (room * 0.6);
                gusts[i] = eye.add(way.scale(room * (0.3 + r.nextDouble()))).add(side.scale(Math.cos(a) * d)).add(up.scale(Math.sin(a) * d));
                live[i] = true;
            } else if (!wanted) live[i] = false;
        }
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || gusts == null) return;
        Minecraft mc = Minecraft.getInstance();
        ShipEntity me = mine();
        if (me == null || !air || !wind()) return;
        double k = SpeedFeel.wind(speed, boost);
        if (k <= 0) return;
        Vec3 eye = e.getCamera().getPosition();
        boolean rain = mc.level.isRainingAt(me.blockPosition().above(4));
        int rgb = rain ? 0x9EC4E8 : 0xE8F2FF;
        float alpha = (float) (0.22 * k + (rain ? 0.12 : 0));
        double length = 0.6 + 4.5 * k + (boost ? 2 : 0), width = 0.018 + 0.02 * k;
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer vc = buffers.getBuffer(RenderType.lightning());
        PoseStack pose = e.getPoseStack();
        pose.pushPose();
        Matrix4f m = pose.last().pose();
        for (int i = 0; i < GUSTS; i++) {
            if (!live[i] || gusts[i] == null) continue;
            Vec3 head = gusts[i].subtract(eye), tail = head.subtract(way.scale(length));
            Vec3 side = way.cross(head).normalize().scale(width);
            if (!Double.isFinite(side.x)) continue;
            // Fades in toward the view and out at its far end.
            float near = (float) Mth.clamp(1.2 - head.length() / 18, 0, 1) * alpha;
            int c1 = (int) (255 * near) << 24 | rgb, c0 = rgb;
            vc.addVertex(m, (float) (head.x - side.x), (float) (head.y - side.y), (float) (head.z - side.z)).setColor(c1);
            vc.addVertex(m, (float) (head.x + side.x), (float) (head.y + side.y), (float) (head.z + side.z)).setColor(c1);
            vc.addVertex(m, (float) (tail.x + side.x), (float) (tail.y + side.y), (float) (tail.z + side.z)).setColor(c0);
            vc.addVertex(m, (float) (tail.x - side.x), (float) (tail.y - side.y), (float) (tail.z - side.z)).setColor(c0);
        }
        pose.popPose();
        buffers.endBatch(RenderType.lightning());
    }

    // ---- the cone at the nose ---------------------------------------------------------------------------------

    /** At top speed and on a boost, in air, a pale cone flickers round the nose. Drawn in the ship's own frame. */
    static void cone(ShipEntity s, ShipAnim.Moment m, PoseStack pose, MultiBufferSource buffers) {
        if (!wind() || m.isStill() || Deep.is(s.level())) return;
        double k = Mth.clamp((m.get(ShipAnim.On.SPEED) - 0.9) / 0.1, 0, 1) * 0.6 + m.get(ShipAnim.On.BOOST) * 0.6;
        if (k < 0.05) return;
        ShipMesh.Frame f = s.model().frame();
        double t = m.time();
        float flick = (float) (0.7 + 0.2 * Math.sin(t * 2.1) + 0.1 * Math.sin(t * 5.3));
        // A ring of vapour seen end on is only a disc in the middle of the view: it shows from the side, and fades from behind or ahead.
        org.joml.Vector3f nose = pose.last().normal().transform(new org.joml.Vector3f(0, 0, 1)).normalize();
        float look = nose.dot(Minecraft.getInstance().gameRenderer.getMainCamera().getLookVector());
        float side = (float) Math.sqrt(Math.max(0, 1 - look * look));
        int alpha = (int) (255 * Math.min(1, k) * 0.22 * flick * side * side);
        if (alpha <= 2) return;
        float r = (float) (Math.max(f.hw(), f.high() / 2) * 1.05), y = (float) (f.high() / 2), z0 = (float) (f.hl() - 0.6), z1 = (float) (f.hl() + 1.5 + 2.5 * k);
        VertexConsumer vc = buffers.getBuffer(RenderType.lightning());
        Matrix4f mat = pose.last().pose();
        int edge = 0x00C8E6FF, tip = alpha << 24 | 0xDDEEFF;
        int n = 14;
        for (int i = 0; i < n; i++) {
            double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
            vc.addVertex(mat, (float) Math.cos(a0) * r, y + (float) Math.sin(a0) * r, z0).setColor(edge);
            vc.addVertex(mat, (float) Math.cos(a1) * r, y + (float) Math.sin(a1) * r, z0).setColor(edge);
            vc.addVertex(mat, 0, y, z1).setColor(tip);
            vc.addVertex(mat, 0, y, z1).setColor(tip);
        }
    }

    // ---- the view ---------------------------------------------------------------------------------------------

    /** The view widens a little with speed, never more than {@link SpeedFeel#MOST_WIDER} degrees, by the game's own FOV effects. */
    @SubscribeEvent
    public static void fov(ViewportEvent.ComputeFov e) {
        if (!e.usedConfiguredFov() || mine() == null) return;
        double w = Mth.lerp(e.getPartialTick(), widenedWas, widened) * Minecraft.getInstance().options.fovEffectScale().get();
        if (w > 0.01) e.setFOV(e.getFOV() + w);
    }

    /** A small shake for those aboard on a boost, and a harder one as a jump is about to go. */
    @SubscribeEvent
    public static void angles(ViewportEvent.ComputeCameraAngles e) {
        ShipEntity me = mine();
        if (me == null) return;
        float k = shake(me, (float) e.getPartialTick());
        if (k <= 0) return;
        double deg = k * 0.45 * Minecraft.getInstance().options.damageTiltStrength().get();
        double t = (me.tickCount + e.getPartialTick()) * 2.3;
        e.setPitch((float) (e.getPitch() + Math.sin(t * 1.7) * deg * 0.5));
        e.setRoll((float) (e.getRoll() + Math.sin(t * 1.1 + 2) * deg));
    }

    // ---- the pull of a jump -----------------------------------------------------------------------------------

    @SubscribeEvent
    public static void layers(net.neoforged.neoforge.client.event.RegisterGuiLayersEvent e) {
        e.registerBelowAll(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_pull"), ShipFeel::pull);
    }

    /** As a jump charges, the picture pulls toward a point ahead: lines run in from the edges, faster and brighter to the end. */
    static void pull(net.minecraft.client.gui.GuiGraphics g, net.minecraft.client.DeltaTracker dt) {
        ShipEntity me = mine();
        if (me == null || !light()) return;
        float sp = me.spool();
        if (sp <= 0.02f) return;
        int w = g.guiWidth(), h = g.guiHeight();
        float cx = w / 2f, cy = h / 2f, reach = (float) Math.hypot(cx, cy);
        double t = (me.tickCount + dt.getGameTimeDeltaPartialTick(false)) / 20.0;
        Matrix4f m = g.pose().last().pose();
        VertexConsumer vc = g.bufferSource().getBuffer(RenderType.gui());
        int n = (int) (20 + 60 * sp);
        for (int i = 0; i < n; i++) {
            long seed = i * 0x9E3779B97F4A7C15L;
            double a = ((seed >>> 11) & 1023) / 1023.0 * Math.PI * 2;
            double run = ((((seed >>> 23) & 1023) / 1023.0) + t * (0.4 + 1.6 * sp)) % 1.0;
            float out = reach * (float) (1 - run * run * 0.85), len = reach * (0.04f + 0.18f * sp * sp), in = Math.max(0, out - len);
            float wide = 0.6f + 1.2f * sp;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a), px = -sa * wide, py = ca * wide;
            int c = (int) (255 * Math.min(1, sp * sp * 0.55 * (float) run * 2)) << 24 | 0xD8E8FF;
            vc.addVertex(m, cx + ca * out - px, cy + sa * out - py, 0).setColor(c);
            vc.addVertex(m, cx + ca * out + px, cy + sa * out + py, 0).setColor(c);
            vc.addVertex(m, cx + ca * in, cy + sa * in, 0).setColor(c & 0x00FFFFFF);
            vc.addVertex(m, cx + ca * in, cy + sa * in, 0).setColor(c & 0x00FFFFFF);
        }
        g.flush();
    }
}
