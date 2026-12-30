package dev.primordia.neoforge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import dev.primordia.core.tidepool.MicroSwimmers;
import dev.primordia.core.tidepool.PoolJoy;
import dev.primordia.core.tidepool.PoolJoy.Moment;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.network.SpawnlingJoyPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tidepool.DriftMorsel;
import dev.primordia.neoforge.tidepool.MicroSwimmer;
import dev.primordia.neoforge.tidepool.TidePool;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Matrix4fStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * The show when a Spawnling eats, grows and wins ({@link PoolJoy}): sparks, a swelling body, a glow round the screen, a view that
 * widens for a moment, DNA flying to its count, and the light of the glowing morsels. Only this player sees and hears it. The setting
 * {@code spawnlingRewards} says how strong it is; at 0 only the sounds are left.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class PoolJoys {
    private PoolJoys() {}

    /** One spark: where it started, how far and which way it flies, the tick it was born and how long it lasts, its size, colour and picture, and whether it stays round this player's own body, from which {@code from} then counts. */
    private record Spark(Vec3 from, Vec3 fly, double born, int lasts, double size, float[] rgb, int picture, boolean mine) {}

    private static final int STAR = 0, RING = 1, HALO = 2, MOST = 500;
    private static final ArrayDeque<Spark> SPARKS = new ArrayDeque<>();
    private static final List<DriftMorsel> GLOWING = new ArrayList<>();
    private static final float[] LEAF = {0.55f, 1f, 0.4f}, FLESH = {1f, 0.5f, 0.36f}, GOLD = {1f, 0.82f, 0.36f}, PALE = {0.8f, 0.95f, 1f}, SILVER = {0.75f, 0.95f, 1f};

    private static int run;
    private static long bitAt = -1000;
    private static double swell, swellWas, swelling;
    private static PoolJoy.Ease edge = PoolJoy.Ease.REST, wide = PoolJoy.Ease.REST;
    private static double edgeWas, wideWas;
    private static float[] edgeColour = GOLD;
    /** The DNA count last seen (-1: none yet), and the ticks its flying bits left at. */
    private static int dnaWas = -1;
    private static final ArrayDeque<Long> FLYING = new ArrayDeque<>();
    private static long landed = -1000;
    private static int landedInRow;

    private static double strength() {
        return PrimordiaConfig.get(PrimordiaClientConfig.POOL_REWARDS) / 100.0;
    }

    private static void clear() {
        SPARKS.clear();
        GLOWING.clear();
        FLYING.clear();
        run = 0;
        swell = swellWas = swelling = edgeWas = wideWas = 0;
        edge = wide = PoolJoy.Ease.REST;
        dnaWas = -1;
    }

    // ---- a moment ---------------------------------------------------------------------------------------------

    static void on(SpawnlingJoyPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (!SeaLifeClient.active(mc)) return;
        LocalPlayer p = mc.player;
        Moment what = Moment.of(msg.moment());
        Vec3 at = new Vec3(msg.x(), msg.y(), msg.z());
        double tall = p.getBbHeight(), much = strength();
        float[] mine = colour(p);
        long now = p.level().getGameTime();
        switch (what) {
            case PLANT, MEAT -> {
                run = PoolJoy.run(run, now - bitAt);
                bitAt = now;
                double rich = PoolJoy.rich(run);
                float[] c = mix(what == Moment.MEAT ? FLESH : LEAF, GOLD, 0.75 * rich);
                play(what == Moment.MEAT ? PrimordiaSounds.TIDE_SNAP.get() : PrimordiaSounds.TIDE_CRUNCH.get(), 0.94f + 0.12f * p.getRandom().nextFloat(), 0.55f);
                // Bites close together ring up the scale. A run just ends: nothing says so.
                if (run > 0) play(PrimordiaSounds.TIDE_NOTE.get(), PoolJoy.note(run - 1), (float) (0.16 + 0.24 * rich));
                burst(at, (int) (what.sparks * (1 + 1.6 * rich)), tall * (1.1 + rich), tall * 0.32, c, STAR, PoolJoy.SPARK_TICKS, now, 0);
            }
            case WEEDS -> {
                burst(at, what.sparks, 0.7, 0.07, LEAF, STAR, PoolJoy.SPARK_TICKS + 10, now, 0.15);
                burst(at, what.sparks / 2, 0.5, 0.035, PALE, RING, PoolJoy.STEP_SPARK_TICKS, now, 0.5);
            }
            case KILL, DRIVEN -> {
                float[] c = what == Moment.KILL ? mix(FLESH, GOLD, 0.4) : PALE;
                double big = 0.35;
                if (p.level().getEntity(msg.entity()) instanceof MicroSwimmer m) {
                    big = Math.max(0.25, m.getBbHeight());
                    if (what == Moment.DRIVEN) m.pales();
                }
                burst(at, what.sparks, big * 1.8, 0.05 + big * 0.12, c, STAR, PoolJoy.SPARK_TICKS, now, 0);
                hoop(at, 12, big * 1.6, 0.03 + big * 0.05, c, RING, now);
                // The small ones break apart in a shimmer.
                int step = TidePool.data(p).step(), looks = TidePool.seenStep(p);
                for (MicroSwimmer m : p.clientLevel.getEntitiesOfClass(MicroSwimmer.class, p.getBoundingBox().inflate(MicroSwimmers.SCATTER_RANGE + 4)))
                    if (!m.isMate() && m.getId() != msg.entity() && m.kind().flees(step, looks) && m.position().distanceTo(at) <= MicroSwimmers.SCATTER_RANGE)
                        burst(m.getBoundingBox().getCenter(), 7, 0.5, 0.05, SILVER, STAR, PoolJoy.SPARK_TICKS + 8, now, 0);
            }
            case SIZE -> {
                play(PrimordiaSounds.TIDE_POP.get(), PoolJoy.note(msg.value()), 0.8f);
                burst(null, what.sparks, tall * 3.2, tall * 0.42, mix(mine, GOLD, 0.35), STAR, PoolJoy.SPARK_TICKS + 6, now, 0);
                hoop(null, 18, tall * 2.6, tall * 0.2, PALE, RING, now);
            }
            case GLOW -> {
                play(PrimordiaSounds.TIDE_GLOW.get(), 1, 0.9f);
                burst(at, what.sparks, 0.5 + tall * 3, 0.03 + tall * 0.4, GOLD, STAR, PoolJoy.STEP_SPARK_TICKS, now, 0.35);
                add(new Spark(at, Vec3.ZERO, now, 24, 0.5 + tall * 2, GOLD, HALO, false));
            }
            case STEP -> {
                play(PrimordiaSounds.TIDE_STEP.get(), 1, 1);
                burst(null, what.sparks, 0.6 + tall * 5, 0.04 + tall * 0.45, mix(mine, GOLD, 0.5), STAR, PoolJoy.STEP_SPARK_TICKS, now, 0.2);
                for (int i = 0; i < 3; i++) hoop(null, 26, (0.4 + tall * 3) * (1 + i * 0.7), 0.02 + tall * 0.2, i == 1 ? GOLD : PALE, RING, now + i * 4);
                add(new Spark(Vec3.ZERO, Vec3.ZERO, now, 40, 0.8 + tall * 3, mix(mine, GOLD, 0.4), HALO, true));
            }
        }
        swelling += PoolJoy.push(what.swell * (what == Moment.PLANT || what == Moment.MEAT ? 1 + PoolJoy.rich(run) : 1)) * much;
        edge = edge.push(what.edge * Math.min(1.4, much));
        wide = wide.push(what.wide * much);
        if (what.edge > 0) edgeColour = switch (what) {
            case GLOW -> GOLD;
            case DRIVEN -> PALE;
            case KILL -> mix(FLESH, GOLD, 0.4);
            default -> mix(mine, GOLD, 0.25);
        };
    }

    private static void play(SoundEvent sound, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    /** The colour of this player's own body, bright enough to be light. */
    private static float[] colour(Player p) {
        int c = ClientForms.get(p).map(f -> f.genome.paint().base()).orElse(0x7FD8C8);
        float r = (c >> 16 & 255) / 255f, g = (c >> 8 & 255) / 255f, b = (c & 255) / 255f, most = Math.max(0.05f, Math.max(r, Math.max(g, b)));
        return new float[]{r / most, g / most, b / most};
    }

    private static float[] mix(float[] a, float[] b, double by) {
        float t = (float) Math.clamp(by, 0, 1);
        return new float[]{Mth.lerp(t, a[0], b[0]), Mth.lerp(t, a[1], b[1]), Mth.lerp(t, a[2], b[2])};
    }

    /** Sparks flying all ways from here, or with this player's own body where that is null. {@code rise}: how far they drift up as well. */
    private static void burst(Vec3 at, int n, double far, double size, float[] c, int picture, int lasts, double now, double rise) {
        int most = (int) Math.round(n * Math.min(1.6, strength()));
        for (int i = 0; i < most; i++) {
            double[] w = PoolJoy.way(i, most);
            double reach = far * (0.55 + 0.45 * ((i * 5) % 7) / 6.0);
            add(new Spark(at == null ? Vec3.ZERO : at, new Vec3(w[0] * reach, w[1] * reach + rise, w[2] * reach), now, lasts - (i * 3) % 7, size * (0.7 + 0.6 * ((i * 3) % 5) / 4.0), c, picture, at == null));
        }
    }

    /** A ring of bubbles opening flat round here, or round this player's own body where that is null. */
    private static void hoop(Vec3 at, int n, double far, double size, float[] c, int picture, double now) {
        if (strength() <= 0) return;
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            add(new Spark(at == null ? Vec3.ZERO : at, new Vec3(Math.cos(a) * far, 0.04 * far, Math.sin(a) * far), now, PoolJoy.SPARK_TICKS + 4, size, c, picture, at == null));
        }
    }

    private static void add(Spark s) {
        if (strength() <= 0) return;
        if (SPARKS.size() >= MOST) SPARKS.pollFirst();
        SPARKS.addLast(s);
    }

    // ---- time -------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (!SeaLifeClient.active(mc)) {
            if (dnaWas >= 0 || !SPARKS.isEmpty()) clear();
            return;
        }
        if (mc.isPaused()) return;
        long now = mc.level.getGameTime();
        SPARKS.removeIf(s -> now - s.born > s.lasts || s.born > now + 40);
        swellWas = swell;
        double[] sprung = PoolJoy.spring(swell, swelling);
        swell = sprung[0];
        swelling = sprung[1];
        edgeWas = edge.now();
        edge = edge.tick(PoolJoy.EDGE_QUICK, PoolJoy.EDGE_FADE);
        wideWas = wide.now();
        wide = wide.tick(PoolJoy.WIDE_QUICK, PoolJoy.WIDE_FADE);
        if (now % 5 == 0) {
            GLOWING.clear();
            GLOWING.addAll(mc.level.getEntitiesOfClass(DriftMorsel.class, mc.player.getBoundingBox().inflate(PoolJoy.GLOW_SEEN), DriftMorsel::isGlow));
        }
        int dna = ClientState.dna();
        if (dnaWas >= 0 && dna > dnaWas && strength() > 0)
            for (int i = 0, n = PoolJoy.flying(dna - dnaWas); i < n && FLYING.size() < 2 * PoolJoy.FLY_MOST; i++) FLYING.addLast(now + 4 + (long) i * PoolJoy.FLY_GAP);
        dnaWas = dna;
        while (!FLYING.isEmpty() && (now - FLYING.peekFirst() >= PoolJoy.FLY_TICKS || FLYING.peekFirst() > now + 200)) {
            FLYING.pollFirst();
            landedInRow = now - landed < 12 ? landedInRow + 1 : 0;
            landed = now;
            play(PrimordiaSounds.TIDE_SPARK.get(), PoolJoy.note(2 + landedInRow / 2), 0.3f);
        }
    }

    /** How much bigger than itself this body is drawn now. */
    static float swell(Player p, float partial) {
        return p == Minecraft.getInstance().player ? (float) Math.max(0.7, 1 + Mth.lerp(partial, swellWas, swell)) : 1;
    }

    /** The view widens for a moment, as far as the player's own FOV Effects setting lets it change. */
    @SubscribeEvent
    public static void fov(ViewportEvent.ComputeFov e) {
        double by = Mth.lerp(e.getPartialTick(), wideWas, wide.now());
        if (by < 1e-4 || !e.usedConfiguredFov() || !SeaLifeClient.active(Minecraft.getInstance())) return;
        e.setFOV(e.getFOV() * (1 + by * Minecraft.getInstance().options.fovEffectScale().get()));
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    /** After {@link PoolWater}, whose light is behind these. */
    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || SPARKS.isEmpty() && GLOWING.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (!SeaLifeClient.active(mc)) return;
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = mc.level.getGameTime() + partial;
        Vec3 cam = e.getCamera().getPosition(), look = new Vec3(e.getCamera().getLookVector());
        Vec3 right = new Vec3(-look.z, 0, look.x);
        right = right.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = right.cross(look).normalize(), me = mc.player.getPosition(partial).add(0, mc.player.getBbHeight() / 2, 0);
        Matrix4fStack view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        view.set(e.getModelViewMatrix());
        RenderSystem.applyModelViewMatrix();
        RenderSystem.enableBlend();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        PoolWater.adds();
        try {
            for (int picture = 0; picture < 3; picture++) {
                BufferBuilder b = PoolWater.pictured(PoolMotes.picture(picture));
                for (Spark s : SPARKS) {
                    if (s.picture != picture || now < s.born) continue;
                    double share = (now - s.born) / s.lasts, a = PoolJoy.bright(share);
                    if (a <= 0) continue;
                    Vec3 at = (s.mine ? me.add(s.from) : s.from).add(s.fly.scale(PoolJoy.out(share)));
                    double size = s.size * (picture == HALO ? 0.5 + 0.7 * PoolJoy.out(share) : 1 - 0.35 * share), far = cam.distanceTo(at);
                    if (picture != HALO) size = PoolJoy.sized(size, far);
                    PoolMotes.spot(b, cam, right, up, at.x, at.y, at.z, size, s.rgb, (picture == HALO ? 0.4 : 1) * a * near(far));
                }
                for (DriftMorsel m : GLOWING) if (m.isAlive()) beacon(b, picture, m, cam, right, up, now, partial);
                PoolWater.finish(b);
            }
        } finally {
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            view.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    /** A glowing morsel's own light: a slow warm shine with a star in it, and motes that rise from it. It has the same strength at any setting, or nobody could find it. */
    private static void beacon(BufferBuilder b, int picture, DriftMorsel m, Vec3 cam, Vec3 right, Vec3 up, double now, float partial) {
        Vec3 at = m.getPosition(partial).add(0, m.getBbHeight() / 2, 0);
        double far = cam.distanceTo(at), a = Mth.clamp((PoolJoy.GLOW_SEEN - far) / 5, 0, 1) * near(far), breath = 0.85 + 0.15 * Math.sin(now * 0.09);
        // It keeps a size on the screen that can be found from far off.
        double size = 0.22 + 0.05 * far;
        if (picture == HALO) PoolMotes.spot(b, cam, right, up, at.x, at.y, at.z, size * breath, GOLD, 0.7 * a);
        else if (picture == STAR) {
            PoolMotes.spot(b, cam, right, up, at.x, at.y, at.z, size * 0.9, PALE, a * breath);
            for (int i = 0; i < 6; i++) {
                double t = (now / 60 + i / 6.0) % 1, turn = i * 2.4 + t * 2;
                PoolMotes.spot(b, cam, right, up, at.x + Math.cos(turn) * 0.16, at.y + t * 1.3, at.z + Math.sin(turn) * 0.16, 0.05 + 0.006 * far, GOLD, a * Math.sin(Math.PI * t));
            }
        }
    }

    /** What is right at the eyes fades out, or it would fill the view. */
    private static double near(double far) {
        return Mth.clamp((far - 0.15) / 0.4, 0, 1);
    }

    /** A soft glow from the edges of the screen, never over its middle. */
    private static void edges(GuiGraphics g, DeltaTracker dt) {
        double much = Mth.lerp(dt.getGameTimeDeltaPartialTick(false), edgeWas, edge.now());
        if (much < 0.01 || !SeaLifeClient.active(Minecraft.getInstance())) return;
        int w = g.guiWidth(), h = g.guiHeight(), deep = Math.min(w, h) / 4, a = (int) (Math.min(1, much) * 130);
        if (a < 4) return;
        int c = (int) (edgeColour[0] * 255) << 16 | (int) (edgeColour[1] * 255) << 8 | (int) (edgeColour[2] * 255), full = a << 24 | c;
        g.fillGradient(0, 0, w, deep, full, c);
        g.fillGradient(0, h - deep, w, h, c, full);
        // The game only shades from top to bottom, so the sides are turned.
        for (int side = 0; side < 2; side++) {
            g.pose().pushPose();
            g.pose().translate(side == 0 ? 0 : w, side == 0 ? h : 0, 0);
            g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(side == 0 ? -90 : 90));
            g.fillGradient(0, 0, h, deep, full, c);
            g.pose().popPose();
        }
    }

    /** DNA on its way from the body to the count, which jumps a little as each bit lands. {@code x}, {@code y}: the count, in fine pixels. */
    static void flying(Fine f, double x, double y, float partial) {
        if (FLYING.isEmpty()) return;
        double now = Minecraft.getInstance().level.getGameTime() + partial, x0 = f.w / 2, y0 = f.h * 0.55;
        int i = 0;
        for (long left : FLYING) {
            double share = (now - left) / PoolJoy.FLY_TICKS;
            i++;
            if (share < 0 || share > 1) continue;
            double[] way = PoolJoy.fly(i, share);
            f.icon("dna", Mth.lerp(way[0], x0, x) + way[1] * 34, Mth.lerp(way[0], y0, y) - Math.sin(Math.PI * share) * 18);
        }
    }

    /** How far up the count stands now, in fine pixels: it hops as DNA lands. */
    static double hop(float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return 0;
        double t = (mc.level.getGameTime() + partial - landed) / 6;
        return t < 0 || t > 1 ? 0 : Math.sin(Math.PI * t) * 2;
    }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Layers {
        private Layers() {}

        @SubscribeEvent
        public static void layers(RegisterGuiLayersEvent e) {
            e.registerBelowAll(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "pool_joy"), PoolJoys::edges);
        }
    }
}
