package dev.primordia.neoforge.client;

import dev.primordia.core.tidepool.FeedingSpots;
import dev.primordia.core.tidepool.PoolLight;
import dev.primordia.core.tidepool.PoolSenses;
import dev.primordia.core.tidepool.TidePoolRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tidepool.TidePool;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * The view from inside a Spawnling ({@link PoolSenses}): a narrow look into close murk that widens with every growth
 * step, and the moment it crawls out, when the eyes rise to land height in
 * dazzling light. Drawn for the Spawnling alone; anyone else in the same water sees the ordinary sea.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class PoolView {
    private PoolView() {}

    /** The growth step the view has eased to, now and a tick ago; -1 while not a Spawnling. */
    private static double shown = -1, shownWas = -1;
    private static double clarity;
    /** How light the sky is, how much of it reaches the eyes (eased, both 0 to 1), and the water's colours by them. */
    private static double day, open;
    private static PoolLight.Water water = PoolLight.water(0, 1, 1, 0x3F76E4);
    /** The Spawnling's last eye height and step, and the ticks since it crawled out (-1: it hasn't just now). */
    private static float eyeWas;
    private static int stepWas = -1, out = -1;
    private static int playerWas;

    static boolean on() {
        return PrimordiaConfig.get(PrimordiaClientConfig.POOL_VIEW);
    }

    /** The local player, if they are a Spawnling looking through their own eyes. */
    static LocalPlayer spawnling(Minecraft mc) {
        return SeaLifeClient.active(mc) && mc.getCameraEntity() == mc.player ? mc.player : null;
    }

    /** Blocks to where nothing shows any more, for this client's Spawnling. */
    static double murk() {
        return PoolSenses.murk(Math.max(0, shown), clarity);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            shown = shownWas = -1;
            stepWas = out = -1;
            return;
        }
        if (mc.isPaused()) return;
        if (out >= 0) {
            if (++out == PoolSenses.BREATH_TICKS - 12) mc.getSoundManager().play(SimpleSoundInstance.forUI(PrimordiaSounds.TIDE_BREATH.get(), 1f, 0.8f));
            if (out > PoolSenses.RUN_TICKS) out = -1;
        }
        LocalPlayer p = spawnling(mc);
        if (p == null) {
            // Full grown a tick ago and a land creature now, in the same body and the same place: it crawled out.
            if (stepWas >= TidePoolRules.STEPS && mc.player.getId() == playerWas && mc.player.isAlive() && !mc.player.isSpectator()
                    && !dev.primordia.neoforge.stage.Stages.isSpawnling(mc.player)) out = 0;
            shown = shownWas = -1;
            stepWas = -1;
            return;
        }
        int step = TidePool.data(p).step();
        shownWas = shown;
        if (shown < 0) shown = shownWas = step;
        else shown = PoolSenses.widen(shown, step);
        stepWas = step;
        playerWas = p.getId();
        eyeWas = p.getEyeHeight();
        if (p.tickCount % 10 == 0 || shownWas < 0)
            clarity = ClientForms.self().map(f -> PoolSenses.clarity(FeedingSpots.senseRange(f.genome))).orElse(0.0);
        day = Mth.clamp((p.clientLevel.getSkyDarken(1) - 0.2) / 0.8, 0, 1);
        double sky = p.clientLevel.getBrightness(LightLayer.SKY, BlockPos.containing(p.getEyePosition())) / 15.0;
        // Water dims the sky a level a block: ten blocks down is still open sea.
        double reaches = Mth.clamp(sky * 3, 0, 1);
        open = shownWas < 0 ? reaches : open + (reaches - open) * 0.1;
        water = PoolLight.water(PoolSenses.grown(shown), day, open, p.clientLevel.getBiome(p.blockPosition()).value().getWaterColor());
    }

    /** The water's colours round this client's Spawnling. */
    static PoolLight.Water water() {
        return water;
    }

    /** How much brighter than the game's own light these eyes see the water round them, 0 to 1; 0 for anyone but a Spawnling under water. */
    public static float sight() {
        Minecraft mc = Minecraft.getInstance();
        if (shown < 0 || !on() || mc.player == null || !mc.player.isEyeInFluid(net.minecraft.tags.FluidTags.WATER) || mc.player.hasEffect(MobEffects.CONDUIT_POWER)) return 0;
        return (float) (open * (0.18 + 0.27 * day));
    }

    /** Whether the local player is a Spawnling with its eyes under water. */
    static boolean under() {
        Minecraft mc = Minecraft.getInstance();
        return shown >= 0 && on() && mc.player != null && mc.player.isEyeInFluid(net.minecraft.tags.FluidTags.WATER);
    }

    /** How strongly the sun shines into the water here, 0 to 1: a little at night, for the moon. */
    static double sun() {
        return open * (0.12 + 0.88 * day);
    }

    /** How strongly things glow here, 0 to 1: by night, and by day where no light comes down. */
    static double glow() {
        return 1 - open * day;
    }

    private static double shown(double partial) {
        return Mth.lerp(partial, shownWas, shown);
    }

    /** Whether this camera looks through a Spawnling's eyes, under water. */
    static boolean inPool(Camera camera) {
        return shown >= 0 && camera.getFluidInCamera() == FogType.WATER && on() && spawnling(Minecraft.getInstance()) != null;
    }

    // ---- the murk ---------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void fog(ViewportEvent.RenderFog e) {
        if (!inPool(e.getCamera())) return;
        double s = shown(e.getPartialTick());
        float far = (float) PoolSenses.murk(s, clarity);
        // Blindness, or eyes still getting used to deep water, already see less than this.
        if (e.getFarPlaneDistance() <= far) return;
        e.setFarPlaneDistance(far);
        e.setNearPlaneDistance((float) PoolSenses.murkStart(s));
        e.setFogShape(com.mojang.blaze3d.shaders.FogShape.SPHERE);
        e.setCanceled(true);
    }

    /** Green and thick for a hatchling, clearing to blue ({@link PoolLight}): one colour, which {@link PoolWater} shades up and down. */
    @SubscribeEvent
    public static void fogColour(ViewportEvent.ComputeFogColor e) {
        if (!inPool(e.getCamera())) return;
        float[] c = water.level();
        e.setRed(c[0]);
        e.setGreen(c[1]);
        e.setBlue(c[2]);
    }

    /** The narrow view, as far as the player's own FOV Effects setting lets it change. */
    @SubscribeEvent
    public static void fov(ViewportEvent.ComputeFov e) {
        if (!e.usedConfiguredFov() || shown < 0 || !on() || spawnling(Minecraft.getInstance()) == null) return;
        double effects = Minecraft.getInstance().options.fovEffectScale().get();
        e.setFOV(e.getFOV() * Mth.lerp(effects, 1, PoolSenses.view(shown(e.getPartialTick()))));
    }

    // ---- crawling out -----------------------------------------------------------------------------------------

    /** Where the camera stands while the eyes rise from the water's edge to land height, or null to leave it. */
    public static Vec3 rising(Camera camera, Entity viewer, boolean detached, float partial) {
        if (out < 0 || out >= PoolSenses.RISE_TICKS || detached || !on() || viewer != Minecraft.getInstance().player) return null;
        double feet = Mth.lerp(partial, viewer.yo, viewer.getY());
        double eye = Mth.lerp(PoolSenses.rise(out + partial), eyeWas, viewer.getEyeHeight());
        Vec3 at = camera.getPosition();
        return feet + eye < at.y ? new Vec3(at.x, feet + eye, at.z) : null;
    }

    /** Whether the breath after crawling out is still held: nothing stands on the screen until it is let go. */
    static boolean breath() {
        return out >= 0 && out < PoolSenses.BREATH_TICKS && on();
    }

    /** The first pulls on new legs, as far as the player's own Distortion Effects setting lets the view be moved. */
    @SubscribeEvent
    public static void heave(ViewportEvent.ComputeCameraAngles e) {
        Minecraft mc = Minecraft.getInstance();
        if (out < 0 || !on() || mc.getCameraEntity() != mc.player || e.getCamera().isDetached()) return;
        double[] by = PoolSenses.heave(out + e.getPartialTick());
        double most = mc.options.screenEffectScale().get();
        e.setPitch((float) (e.getPitch() + by[0] * most));
        e.setRoll((float) (e.getRoll() + by[1] * most));
    }

    /** Daylight in eyes that never saw it, and the sea running off them. */
    private static void dazzle(GuiGraphics g, DeltaTracker dt) {
        if (out < 0 || !on()) return;
        double ticks = out + dt.getGameTimeDeltaPartialTick(false);
        int w = g.guiWidth(), h = g.guiHeight(), alpha = (int) (150 * PoolSenses.dazzle(ticks) * Math.max(0.25, day));
        if (alpha > 3) g.fill(0, 0, w, h, alpha << 24 | 0xFFF8E0);
        // The last of the sea slides down the view, bright along its edge.
        double sheet = PoolSenses.sheet(ticks);
        if (sheet > 0.01) {
            int top = (int) (h * (1 - sheet));
            float[] c = water.up();
            int sea = (int) (c[0] * 255) << 16 | (int) (c[1] * 255) << 8 | (int) (c[2] * 255);
            for (int x = 0; x < w; x += 4) {
                int y = top + (int) (5 * Math.sin(x * 0.05 + ticks * 0.6) + 3 * Math.sin(x * 0.13 - ticks * 0.4));
                g.fillGradient(x, y, x + 4, h, 0x90000000 | sea, 0xD0000000 | sea);
                g.fill(x, y - 1, x + 4, y + 1, 0xB0F0FFFF);
            }
        }
        for (int i = 0; i < PoolSenses.DROPS; i++) {
            PoolSenses.Drop d = PoolSenses.drop(i, ticks);
            if (d.solid() < 0.05) continue;
            int x = (int) (d.x() * w), y = (int) (d.y() * h), wide = 2 + i % 3, trail = (int) (d.trail() * h), a = (int) (d.solid() * 90);
            if (trail > 1) g.fillGradient(x, y - trail, x + wide, y, 0x08D8F0FF, a << 24 | 0xD8F0FF);
            g.fill(x - 1, y, x + wide + 1, y + wide + 2, a << 24 | 0xB8E0F8);
            g.fill(x, y + wide + 2, x + wide, y + wide + 3, a << 24 | 0x7FB4D8);
            g.fill(x, y + 1, x + 1, y + 2, a * 2 << 24 | 0xFFFFFF);
        }
    }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Layers {
        private Layers() {}

        @SubscribeEvent
        public static void layers(RegisterGuiLayersEvent e) {
            e.registerBelowAll(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "pool_dazzle"), PoolView::dazzle);
        }
    }
}
