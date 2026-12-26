package dev.primordia.neoforge.client;

import dev.primordia.core.tidepool.FeedingSpots;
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
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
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
 * step, daylight above as it nears full size, and the moment it crawls out, when the eyes rise to land height in
 * dazzling light. Drawn for the Spawnling alone; anyone else in the same water sees the ordinary sea.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class PoolView {
    private PoolView() {}

    /** The growth step the view has eased to, now and a tick ago; -1 while not a Spawnling. */
    private static double shown = -1, shownWas = -1;
    private static double clarity;
    /** Blocks of water over the eyes, eased, and how light the sky is. */
    private static double depth = PoolSenses.SURFACE_DEPTH, day;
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
            if (out > PoolSenses.DAZZLE_TICKS) out = -1;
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
        depth += (overhead(p) - depth) * 0.1;
        day = p.clientLevel.getSkyDarken(1);
    }

    /** Blocks of water between the eyes and open air, up to where the surface's light no longer shows. */
    private static double overhead(LocalPlayer p) {
        BlockPos eye = BlockPos.containing(p.getEyePosition());
        BlockPos.MutableBlockPos at = eye.mutable();
        for (int i = 0; i < PoolSenses.SURFACE_DEPTH; i++, at.move(0, 1, 0))
            if (!p.level().getFluidState(at).is(FluidTags.WATER)) return p.level().canSeeSky(at) ? i : PoolSenses.SURFACE_DEPTH;
        return PoolSenses.SURFACE_DEPTH;
    }

    private static double shown(double partial) {
        return Mth.lerp(partial, shownWas, shown);
    }

    private static boolean inPool(Camera camera) {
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

    /** Green and thick for a hatchling, clearing to the water's own colour; near full size the surface shines from above. */
    @SubscribeEvent
    public static void fogColour(ViewportEvent.ComputeFogColor e) {
        if (!inPool(e.getCamera())) return;
        double s = shown(e.getPartialTick());
        float r = e.getRed(), g = e.getGreen(), b = e.getBlue();
        float most = Math.max(r, Math.max(g, b)), green = (float) (0.6 * (1 - PoolSenses.grown(s)));
        r = Mth.lerp(green, r, most * 0.12f);
        g = Mth.lerp(green, g, most * 0.36f);
        b = Mth.lerp(green, b, most * 0.36f);
        float light = (float) (0.6 * PoolSenses.surface(s, -Math.sin(Math.toRadians(e.getCamera().getXRot())), depth) * day);
        e.setRed(Mth.lerp(light, r, 0.70f));
        e.setGreen(Mth.lerp(light, g, 0.93f));
        e.setBlue(Mth.lerp(light, b, 0.96f));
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

    private static void dazzle(GuiGraphics g, DeltaTracker dt) {
        if (out < 0 || !on()) return;
        double k = PoolSenses.dazzle(out + dt.getGameTimeDeltaPartialTick(false));
        int alpha = (int) (150 * k * Math.max(0.25, day));
        if (alpha > 3) g.fill(0, 0, g.guiWidth(), g.guiHeight(), alpha << 24 | 0xFFF8E0);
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
