package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ship.FlightCheck;
import dev.primordia.core.voyage.ship.ModuleVariant;
import dev.primordia.core.voyage.ship.Modules;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;
import dev.primordia.core.voyage.ship.WalkRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.Walks;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Walk mode on the builder's game (Shipyard step 6c): the crosshair finds a face of the ship, the module in the hotbar's slot
 * shows as a ghost beyond it, Use asks the server to put it there and Attack to take off what is looked at. The hotbar of
 * modules and a small card of what the plan changes are drawn over the game's own; the player's inventory is never touched.
 * Everyone who sees a ship with a plan sees what it adds in blue and what it takes off in red. While building, the world
 * fades to a dark yard round the ship ({@link PrimordiaClientConfig#WALK_DARK}), on this game only.
 *
 * <p>Keys, while in it: Use places, Attack takes off, Pick block takes up the module looked at, the wheel or 1 to 9 picks a
 * slot, R turns, the swap-hands key flips, Drop steps through the modules of a kind, the map key turns the mirror on or off,
 * the inventory key opens the list (and Build, Overview and Leave), and the seat key turns the dark yard on or off.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class WalkClient {
    private WalkClient() {}

    // ---- what the server said --------------------------------------------------------------------------------

    private static boolean on;
    private static UUID owner;
    private static int shipId = -1;
    private static BlockPos pad = BlockPos.ZERO;
    private static ShipLayout built = ShipLayout.empty("");
    private static Set<String> found = Set.of();
    /** The plan for each ship this game sees, by the ship's entity id, and how many are building it. */
    private static final Map<Integer, ShipLayout> PLANS = new HashMap<>();
    private static final Map<Integer, Integer> BUILDERS = new HashMap<>();

    // ---- what the builder holds ---------------------------------------------------------------------------------

    /** The modules in the nine slots, "" for an empty one. Kept between visits, for this game. */
    private static final List<String> HOTBAR = new ArrayList<>();
    private static int turn;
    private static boolean flip, mirror = true;
    /** How dark the yard is now, 0 to 1, easing toward on or off. */
    private static float dark, darkWas;
    /** What the crosshair is on, worked out each tick. */
    @Nullable private static WalkRules.Hit hit;
    @Nullable private static Placed ghost;
    private static boolean ghostOk;

    public static boolean on() {
        return on;
    }

    public static void state(Walks.State msg) {
        on = msg.on();
        if (!on) {
            hit = null;
            ghost = null;
            if (Minecraft.getInstance().screen instanceof WalkListScreen) Minecraft.getInstance().setScreen(null);
            return;
        }
        owner = msg.owner();
        shipId = msg.ship();
        pad = msg.pad();
        built = ShipLayout.decode(msg.built()).orElse(ShipLayout.empty(""));
        found = Set.copyOf(msg.found());
        // A slot keeps what was put in it, while the builder may still use it; the rest start as the kinds a ship needs.
        List<String> fresh = WalkRules.hotbar(found, built);
        while (HOTBAR.size() < WalkRules.SLOTS) HOTBAR.add("");
        for (int i = 0; i < WalkRules.SLOTS; i++) if (HOTBAR.get(i).isEmpty() || !WalkRules.mayUse(HOTBAR.get(i), found, built)) HOTBAR.set(i, fresh.get(i));
        turn = 0;
        flip = false;
        Tidepool.click();
    }

    public static void plan(Walks.Plan msg) {
        Optional<ShipLayout> plan = msg.plan().isEmpty() ? Optional.empty() : ShipLayout.decode(msg.plan());
        if (plan.isPresent()) PLANS.put(msg.ship(), plan.get());
        else PLANS.remove(msg.ship());
        if (msg.walkers() > 0) BUILDERS.put(msg.ship(), msg.walkers());
        else BUILDERS.remove(msg.ship());
        GHOSTS.remove(msg.ship());
        // The Shipyard's Overview, open on the same ship, keeps to the same plan.
        if (Minecraft.getInstance().screen instanceof ShipEditorScreen yard) yard.planned(msg.ship(), plan.orElse(null), msg.walkers(), msg.rev(), msg.reset());
    }

    /** How many are building a ship in first person now, by its entity id. */
    static int builders(int ship) {
        return BUILDERS.getOrDefault(ship, 0);
    }

    /** A ship that goes out of sight takes its plan with it: the next body with that number may be another ship. */
    @SubscribeEvent
    public static void gone(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent e) {
        if (!e.getLevel().isClientSide() || !(e.getEntity() instanceof ShipEntity s)) return;
        PLANS.remove(s.getId());
        BUILDERS.remove(s.getId());
        GHOSTS.remove(s.getId());
    }

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut e) {
        on = false;
        PLANS.clear();
        BUILDERS.clear();
        GHOSTS.clear();
        dark = darkWas = 0;
    }

    @Nullable
    static ShipEntity ship() {
        var level = Minecraft.getInstance().level;
        return on && level != null && level.getEntity(shipId) instanceof ShipEntity s ? s : null;
    }

    /** The plan the builder works on: the server's, or the ship as built when there is none yet. */
    static ShipLayout plan() {
        return PLANS.getOrDefault(shipId, built);
    }

    static String slot(int i) {
        return i >= 0 && i < HOTBAR.size() ? HOTBAR.get(i) : "";
    }

    static int selected() {
        var p = Minecraft.getInstance().player;
        return p == null ? 0 : p.getInventory().selected;
    }

    /** Puts a module in the slot that is picked (from the list). */
    static void hold(String id) {
        while (HOTBAR.size() < WalkRules.SLOTS) HOTBAR.add("");
        HOTBAR.set(selected(), id);
    }

    static Set<String> found() {
        return found;
    }

    static ShipLayout built() {
        return built;
    }

    static boolean mirror() {
        return mirror;
    }

    static void mirror(boolean m) {
        mirror = m;
    }

    static void send(String act, String text, int x, int y, int z, int way) {
        PacketDistributor.sendToServer(new Walks.Act(pad, owner == null ? new UUID(0, 0) : owner, act, text, x, y, z, way));
    }

    // ---- keys -----------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void keys(ClientTickEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        darkWas = dark;
        boolean wantDark = on && PrimordiaClientConfig.WALK_DARK.get();
        dark = Mth.clamp(dark + (wantDark ? 0.1f : -0.1f), 0, 1); // about half a second
        if (!on || mc.player == null) return;
        if (mc.screen != null) return;
        // Taken before the rest of the game hears them: these keys do other things in Walk mode.
        while (PlayerFormClient.STYLE_ABILITY.consumeClick()) turnHeld();
        while (mc.options.keySwapOffhand.consumeClick()) flipHeld();
        while (mc.options.keyDrop.consumeClick()) nextHeld();
        while (DeepClient.MAP.consumeClick()) mirrorBoth();
        while (ShipPowerClient.SEAT.consumeClick()) darken();
        while (mc.options.keyInventory.consumeClick()) mc.setScreen(new WalkListScreen());
        aim(mc);
    }

    // What the keys do; a controller has buttons of its own for them.

    public static void turnHeld() {
        turn = turn + 1 & 3;
        Tidepool.click();
    }

    public static void flipHeld() {
        flip = !flip;
        Tidepool.click();
    }

    /** The next module of the same kind, in the slot that is picked. */
    public static void nextHeld() {
        String id = slot(selected());
        if (id.isEmpty()) return;
        hold(WalkRules.next(id, found, built));
        Tidepool.click();
    }

    public static void mirrorBoth() {
        mirror = !mirror;
        Tidepool.click();
    }

    static void darken() {
        PrimordiaClientConfig.WALK_DARK.set(!PrimordiaClientConfig.WALK_DARK.get());
        Tidepool.click();
    }

    /** Takes up the module the crosshair is on, turned as it is there. */
    public static void pick() {
        if (hit != null) plan().at(hit.x(), hit.y(), hit.z()).filter(p -> WalkRules.mayUse(p.id(), found, built)).ifPresent(p -> {
            hold(p.id());
            turn = p.turn();
            flip = p.flip();
            Tidepool.click();
        });
    }

    /** A controller opens the inventory without its key: in Walk mode that is the list too. */
    @SubscribeEvent
    public static void opening(net.neoforged.neoforge.client.event.ScreenEvent.Opening e) {
        if (on && e.getNewScreen() instanceof net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen<?>) e.setNewScreen(new WalkListScreen());
    }

    /** Use places, Attack takes off, Pick block takes up: never on the world while building. */
    @SubscribeEvent
    public static void interact(InputEvent.InteractionKeyMappingTriggered e) {
        if (!on) return;
        e.setCanceled(true);
        e.setSwingHand(false);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (e.isUseItem()) {
            if (ghost != null && ghostOk) {
                send("place", ghost.id(), ghost.x(), ghost.y(), ghost.z(), ghost.turn() | (ghost.flip() ? 4 : 0) | (mirror ? 8 : 0));
                mc.player.playSound(net.minecraft.sounds.SoundEvents.ANVIL_PLACE, 0.25f, 1.6f);
            } else if (ghost != null) mc.player.playSound(net.minecraft.sounds.SoundEvents.VILLAGER_NO, 0.4f, 1.2f);
        } else if (e.isAttack()) {
            if (hit != null) {
                send("take", "", hit.x(), hit.y(), hit.z(), mirror ? 8 : 0);
                mc.player.playSound(net.minecraft.sounds.SoundEvents.ITEM_PICKUP, 0.4f, 0.8f);
            }
        } else if (e.isPickBlock()) pick();
    }

    // ---- aiming -----------------------------------------------------------------------------------------------

    /** The look, in cells of the build space: where the eye is and which way it looks. */
    static double[][] lookInCells(ShipEntity s, Vec3 eye, Vec3 look) {
        float[] o = ShipMesh.model(s.design()).origin();
        double yaw = s.getYRot() * Mth.DEG_TO_RAD;
        Vec3 rig = eye.subtract(s.position()).yRot((float) yaw), dir = look.yRot((float) yaw);
        return new double[][]{{(rig.x * 16 - o[0]) / ShipLayout.WIDE, (rig.y * 16 - o[1]) / ShipLayout.HIGH, (rig.z * 16 - o[2]) / ShipLayout.WIDE},
                {dir.x / ShipLayout.ACROSS, dir.y / ShipLayout.UP, dir.z / ShipLayout.ACROSS}};
    }

    private static void aim(Minecraft mc) {
        ShipEntity s = ship();
        hit = null;
        ghost = null;
        if (s == null || mc.player == null) return;
        double[][] look = lookInCells(s, mc.player.getEyePosition(), mc.player.getViewVector(1));
        ShipLayout plan = plan();
        hit = WalkRules.look(plan, look[0], look[1], WalkRules.REACH * Math.sqrt(look[1][0] * look[1][0] + look[1][1] * look[1][1] + look[1][2] * look[1][2])).orElse(null);
        String id = slot(selected());
        if (hit == null || id.isEmpty()) return;
        int[] at = hit.beyond();
        Optional<ShipLayout> next = WalkRules.place(plan, id, at[0], at[1], at[2], turn, flip, false, found, built);
        // Shown where it would snap, turned the way that joins; red where it can't go.
        ghost = next.flatMap(l -> l.at(at[0], at[1], at[2])).orElse(new Placed(id, at[0], at[1], at[2], turn, flip));
        ghostOk = next.isPresent();
    }

    // ---- drawing in the world ---------------------------------------------------------------------------------

    /** What a plan adds and takes off, ready to draw on its ship. */
    private record Ghosts(ShipLayout built, ShipLayout plan, ShipMesh.Model added, float[] shift, ShipMesh.Model removed) {}

    private static final Map<Integer, Ghosts> GHOSTS = new HashMap<>();

    /** The colours of a plan on a ship: blue for what it adds, red for what it takes off. */
    static final int ADDED = 0x4A9CFF, REMOVED = 0xFF4A3A;

    /** Draws a ship's plan, if it has one, in the ship's own frame (the renderer has laid the ship out). */
    static void drawPlan(ShipEntity s, PoseStack pose, MultiBufferSource buffers) {
        ShipLayout plan = PLANS.get(s.getId());
        if (plan == null) return;
        ShipLayout b = s.design();
        Ghosts g = GHOSTS.get(s.getId());
        if (g == null || !g.built.equals(b) || !g.plan.equals(plan)) {
            WalkRules.Changes c = WalkRules.changes(b, plan);
            List<Placed> keep = new ArrayList<>(plan.modules());
            keep.removeAll(c.added());
            ShipMesh.Model added = c.added().isEmpty() ? null : ShipMesh.without(plan, keep);
            List<Placed> stay = new ArrayList<>(b.modules());
            stay.removeAll(c.removed());
            ShipMesh.Model removed = c.removed().isEmpty() ? null : ShipMesh.without(b, stay);
            float[] ob = ShipMesh.model(b).origin(), op = ShipMesh.model(plan).origin();
            g = new Ghosts(b, plan, added, new float[]{(ob[0] - op[0]) / 16, (ob[1] - op[1]) / 16, (ob[2] - op[2]) / 16}, removed);
            GHOSTS.put(s.getId(), g);
        }
        float pulse = 0.55f + 0.15f * Mth.sin((float) (net.minecraft.Util.getMillis() / 300.0));
        if (g.removed != null) ShipClient.ShipRenderer.ghost(g.removed, pose, buffers, REMOVED, (int) (pulse * 200));
        if (g.added != null) {
            pose.pushPose();
            pose.translate(g.shift[0], g.shift[1], g.shift[2]);
            ShipClient.ShipRenderer.ghost(g.added, pose, buffers, ADDED, (int) (pulse * 255));
            pose.popPose();
        }
    }

    /** Whether a ship is drawn full bright: the one being built in a dark yard, so its colours read true at night too. */
    static boolean lit(ShipEntity s) {
        return dark > 0.01f && s.getId() == shipId;
    }

    @SubscribeEvent
    public static void world(RenderLevelStageEvent e) {
        Minecraft mc = Minecraft.getInstance();
        float fade = Mth.lerp(e.getPartialTick().getGameTimeDeltaPartialTick(false), darkWas, dark);
        if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            if (fade > 0) shade(e.getModelViewMatrix(), e.getCamera().getPosition(), fade, true);
            return;
        }
        // Over the land once it is drawn and before anything that stands on it: the ground, hills and trees go dark whatever
        // their height, and the ship, the builders and the plan are drawn after, in full light.
        if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS) {
            if (fade > 0) shade(e.getModelViewMatrix(), e.getCamera().getPosition(), fade, false);
            return;
        }
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        ShipEntity s = ship();
        if (s == null && fade <= 0) return;
        PoseStack pose = e.getPoseStack();
        Vec3 cam = e.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        if (fade > 0) grid(pose, buffers, cam, fade);
        if (s != null && ghost != null) {
            float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
            Vec3 at = s.getPosition(partial);
            pose.pushPose();
            pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
            pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, s.yRotO, s.getYRot())));
            ShipLayout one = new ShipLayout("", List.of(ghost), List.of(), ShipLayout.STOCK, ShipLayout.STOCK);
            float[] ob = ShipMesh.model(s.design()).origin(), og = ShipMesh.model(one).origin();
            pose.translate((ob[0] - og[0]) / 16, (ob[1] - og[1]) / 16, (ob[2] - og[2]) / 16);
            float pulse = 0.5f + 0.2f * Mth.sin((float) (net.minecraft.Util.getMillis() / 200.0));
            ShipClient.ShipRenderer.ghost(ShipMesh.model(one), pose, buffers, ghostOk ? 0xFFD65A : 0xFF4A3A, (int) (pulse * 255));
            pose.popPose();
            // The face looked at, lit gold.
            pose.pushPose();
            pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
            pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, s.yRotO, s.getYRot())));
            pose.translate(ob[0] / 16, ob[1] / 16, ob[2] / 16);
            double c = ShipLayout.ACROSS, up = ShipLayout.UP;
            var box = new net.minecraft.world.phys.AABB(ghost.x() * c, ghost.y() * up, ghost.z() * c, (ghost.x() + 1) * c, (ghost.y() + 1) * up, (ghost.z() + 1) * c).inflate(0.02);
            int rgb = ghostOk ? 0xFFD65A : 0xFF4A3A;
            net.minecraft.client.renderer.LevelRenderer.renderLineBox(pose, buffers.getBuffer(RenderType.lines()), box, (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, 0.9f);
            pose.popPose();
        }
        buffers.endBatch();
    }

    /** The dark yard's colour. */
    private static final int YARD = 0x050B0F;

    /**
     * The dark yard drawn over the world: a box round the eye, through everything drawn so far. Right after the sky it hides
     * the sky, sun and stars; right after the land it darkens the land, all but a hint of its shape.
     */
    private static void shade(org.joml.Matrix4f view, Vec3 cam, float fade, boolean sky) {
        var tess = com.mojang.blaze3d.vertex.Tesselator.getInstance();
        var b = tess.begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR);
        int argb = (int) (fade * (sky ? 255 : 228)) << 24 | YARD;
        float r = 60;
        float[][] c = {{-r, -r, -r}, {r, -r, -r}, {r, r, -r}, {-r, r, -r}, {-r, -r, r}, {r, -r, r}, {r, r, r}, {-r, r, r}};
        int[][] faces = {{0, 1, 2, 3}, {5, 4, 7, 6}, {4, 0, 3, 7}, {1, 5, 6, 2}, {3, 2, 6, 7}, {4, 5, 1, 0}};
        for (int[] f : faces) for (int i : f) b.addVertex(view, c[i][0], c[i][1], c[i][2]).setColor(argb);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        com.mojang.blaze3d.systems.RenderSystem.disableCull();
        com.mojang.blaze3d.systems.RenderSystem.depthMask(false);
        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
        com.mojang.blaze3d.systems.RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(b.buildOrThrow());
        com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
        com.mojang.blaze3d.systems.RenderSystem.depthMask(true);
        com.mojang.blaze3d.systems.RenderSystem.enableCull();
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    }

    /** The dark yard's floor: a faint glowing grid at the pad's height, two blocks to a square. */
    private static void grid(PoseStack pose, MultiBufferSource buffers, Vec3 cam, float fade) {
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        var last = pose.last();
        double y = pad.getY() + 0.04 - cam.y, cx = pad.getX() + 0.5 - cam.x, cz = pad.getZ() + 0.5 - cam.z;
        int r = 20;
        for (int i = -r; i <= r; i += 2) {
            float edge = 1 - Math.abs(i) / (float) (r + 2);
            int a = (int) (fade * 120 * edge);
            int argb = a << 24 | 0x35B8C8;
            line(lines, last, cx + i, y, cz - r, cx + i, y, cz + r, argb, 0, 0, 1);
            line(lines, last, cx - r, y, cz + i, cx + r, y, cz + i, argb, 1, 0, 0);
        }
    }

    private static void line(VertexConsumer vc, PoseStack.Pose last, double x0, double y0, double z0, double x1, double y1, double z1, int argb, float nx, float ny, float nz) {
        vc.addVertex(last, (float) x0, (float) y0, (float) z0).setColor(argb).setNormal(last, nx, ny, nz);
        vc.addVertex(last, (float) x1, (float) y1, (float) z1).setColor(argb).setNormal(last, nx, ny, nz);
    }

    // ---- the dark yard ------------------------------------------------------------------------------------------

    private static float fade(double partial) {
        return Mth.lerp((float) partial, darkWas, dark);
    }

    @SubscribeEvent
    public static void fogColour(ViewportEvent.ComputeFogColor e) {
        float f = fade(e.getPartialTick());
        if (f <= 0) return;
        float k = 1 - f * 0.97f;
        e.setRed(e.getRed() * k + 0.01f * f);
        e.setGreen(e.getGreen() * k + 0.025f * f);
        e.setBlue(e.getBlue() * k + 0.035f * f);
    }

    @SubscribeEvent
    public static void fog(ViewportEvent.RenderFog e) {
        float f = fade(e.getPartialTick());
        if (f <= 0) return;
        // The sky goes dark as it does when blinded; the land fades out just past where a builder may hover.
        boolean sky = e.getMode() == net.minecraft.client.renderer.FogRenderer.FogMode.FOG_SKY;
        Vec3 cam = e.getCamera().getPosition();
        // Just past the far side of the ship from where the builder is.
        float off = (float) Math.sqrt(cam.distanceToSqr(pad.getX() + 0.5, pad.getY() + 1, pad.getZ() + 0.5));
        float near = sky ? 0 : off + 10, far = sky ? 2 : off + 26;
        e.setNearPlaneDistance(Mth.lerp(f, e.getNearPlaneDistance(), near));
        e.setFarPlaneDistance(Mth.lerp(f, e.getFarPlaneDistance(), far));
        e.setCanceled(true);
    }

    // ---- the screen -------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void hideHotbar(RenderGuiLayerEvent.Pre e) {
        if (on && (e.getName().equals(VanillaGuiLayers.HOTBAR) || e.getName().equals(VanillaGuiLayers.SELECTED_ITEM_NAME)
                || e.getName().equals(VanillaGuiLayers.EXPERIENCE_BAR) || e.getName().equals(VanillaGuiLayers.EXPERIENCE_LEVEL))) e.setCanceled(true);
    }

    /** Before PlayerFormClient, which draws a creature's own limb in the hand's place. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void hideHand(RenderHandEvent e) {
        if (on) e.setCanceled(true);
    }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Layers {
        private Layers() {}

        @SubscribeEvent
        public static void layers(RegisterGuiLayersEvent e) {
            e.registerAbove(VanillaGuiLayers.HOTBAR, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "walk"), WalkClient::hud);
        }
    }

    private static final int SLOT_W = 30, SLOT_H = 22, GOLD = 0xFFFFD65A, INK = 0xFFE0ECEF, QUIET = 0xFFB8CCD2, GOOD = 0xFF7DE08A, BAD = 0xFFFF7A6A, WARN = 0xFFFFC24A;

    /** A plate of the HUD with lines of text on it, each in its colour. {@code right}: its right edge is at x. */
    private static void plate(GuiGraphics g, net.minecraft.client.gui.Font font, int x, int y, boolean right, boolean up, int max, List<String> lines, List<Integer> colours) {
        if (lines.isEmpty()) return;
        int w = 0;
        for (String l : lines) w = Math.max(w, font.width(l));
        w = Math.min(w, max) + 10;
        int h = lines.size() * 10 + 7, left = right ? x - w : x, top = up ? y - h : y;
        Tidepool.hudPanel(g, left, top, w, h);
        for (int i = 0; i < lines.size(); i++) g.drawString(font, Tidepool.fit(font, lines.get(i), w - 10), left + 5, top + 4 + i * 10, colours.get(i), false);
    }

    /** A key's cap and what it does, as the Shipyard's strip draws them. @return its width */
    private static int hint(GuiGraphics g, net.minecraft.client.gui.Font font, int x, int y, String cap, String says, boolean on) {
        int cw = font.width(cap) + 4;
        g.fill(x, y - 1, x + cw, y + 9, 0xFFDCE8F0);
        g.drawString(font, cap, x + 2, y, 0xFF0A1A22, false);
        g.drawString(font, says, x + cw + 3, y, on ? GOLD : INK, true);
        return cw + 3 + font.width(says);
    }

    private static String key(net.minecraft.client.KeyMapping k) {
        String s = k.getTranslatedKeyMessage().getString();
        return switch (s) {
            case "Right Button" -> "RMB";
            case "Left Button" -> "LMB";
            case "Middle Button" -> "MMB";
            default -> s.startsWith("D-pad ") ? s.substring(6) : s.length() > 6 && !Touch.on() && PadKeys.button(k).isEmpty() ? s.substring(0, 6) : s;
        };
    }

    /**
     * The builder's HUD, laid out as the Shipyard's Overview is so the two read alike: what is planned top left, the flight
     * check top right, the numbers that moved bottom left, the keys bottom right, and the nine module slots where the hotbar
     * is, with the module in hand and how it is turned over them.
     */
    static void hud(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (!on || mc.player == null || mc.options.hideGui) return;
        var font = Tidepool.font();
        int w = g.guiWidth(), h = g.guiHeight(), sel = selected();
        boolean narrow = w < 400;
        int sw = narrow ? 22 : SLOT_W, x0 = w / 2 - sw * WalkRules.SLOTS / 2, y0 = h - SLOT_H - 3;

        // The slots.
        Tidepool.hudPanel(g, x0 - 3, y0 - 3, sw * WalkRules.SLOTS + 6, SLOT_H + 6);
        for (int i = 0; i < WalkRules.SLOTS; i++) {
            int x = x0 + i * sw;
            Optional<ModuleVariant> v = Modules.get(slot(i));
            g.fill(x + 1, y0 + 1, x + sw - 1, y0 + SLOT_H - 1, i == sel ? 0xFF2A4A55 : 0xC0101C22);
            if (v.isPresent()) {
                g.fill(x + 1, y0 + 1, x + sw - 1, y0 + 4, 0xFF000000 | kindColour(v.get().kind()));
                String name = v.get().name();
                // The first word that fits says most: "Ember engine" is an "Ember", and its colour says engine.
                String tag = font.width(name) <= sw - 4 ? name : font.plainSubstrByWidth(name.split(" ")[0], sw - 4);
                g.drawCenteredString(font, tag, x + sw / 2, y0 + 9, i == sel ? 0xFFFFFFFF : INK);
            } else g.drawCenteredString(font, String.valueOf(i + 1), x + sw / 2, y0 + 9, 0x60FFFFFF);
            if (i == sel) g.renderOutline(x, y0, sw, SLOT_H, GOLD);
        }

        // Over the slots: the module in hand and what it would do, then how it is turned.
        String id = slot(sel);
        Optional<ModuleVariant> held = Modules.get(id);
        boolean refused = ghost != null && !ghostOk;
        String name = held.map(ModuleVariant::name).orElse(Tidepool.tr("voyage.walk.empty_slot", key(mc.options.keyInventory)));
        if (held.isPresent() && refused) name = Tidepool.tr("voyage.walk.cant_go", name);
        g.drawCenteredString(font, name, w / 2, y0 - 26, refused ? BAD : 0xFFFFE9B0);
        if (held.isPresent()) {
            String[][] ways = {{key(PlayerFormClient.STYLE_ABILITY), Tidepool.tr("voyage.walk.turned", turn * 90)}, {key(mc.options.keySwapOffhand), Tidepool.tr("voyage.walk.flip")},
                    {key(DeepClient.MAP), Tidepool.tr("voyage.walk.mirror")}, {key(mc.options.keyDrop), Tidepool.tr("voyage.walk.next", held.get().kind().title)}};
            boolean[] lit = {turn != 0, flip, mirror, false};
            int total = 0;
            for (String[] s : ways) total += font.width(s[0]) + 7 + font.width(s[1]) + 8;
            int x = w / 2 - (total - 8) / 2;
            if (total < w - 8) for (int i = 0; i < ways.length; i++) x += hint(g, font, x, y0 - 15, ways[i][0], ways[i][1], lit[i]) + 8;
        }

        // Top left: what this is, and what is planned.
        ShipLayout plan = plan();
        WalkRules.Changes c = WalkRules.changes(built, plan);
        List<String> lines = new ArrayList<>();
        List<Integer> colours = new ArrayList<>();
        lines.add(Tidepool.tr("voyage.walk.title"));
        colours.add(GOLD);
        lines.add(c.count() == 0 ? Tidepool.tr("voyage.walk.no_changes") : Tidepool.tr("voyage.walk.changes", c.added().size(), c.removed().size()));
        colours.add(INK);
        int others = BUILDERS.getOrDefault(shipId, 1) - 1;
        if (others > 0) {
            lines.add(Tidepool.tr("voyage.walk.others", others));
            colours.add(0xFF8AC8FF);
        }
        plate(g, font, 4, 4, false, false, w / 2 - 12, lines, colours);

        // Top right: the flight check, worst first, as the Shipyard words it.
        lines = new ArrayList<>();
        colours = new ArrayList<>();
        lines.add(Tidepool.tr("voyage.walk.check"));
        colours.add(GOLD);
        List<FlightCheck.Issue> issues = new ArrayList<>(FlightCheck.of(plan, found, built, FlightCheck.Aboard.NOTHING));
        issues.sort(java.util.Comparator.comparing(i -> !i.error()));
        boolean errors = issues.stream().anyMatch(FlightCheck.Issue::error);
        for (int i = 0; i < Math.min(3, issues.size()); i++) {
            lines.add((issues.get(i).error() ? "! " : "· ") + issues.get(i).text());
            colours.add(issues.get(i).error() ? BAD : WARN);
        }
        if (issues.size() > 3) {
            lines.add(Tidepool.tr("voyage.walk.more", issues.size() - 3));
            colours.add(QUIET);
        }
        if (!errors) {
            lines.add(Tidepool.tr(c.count() > 0 ? "voyage.walk.ready" : "voyage.walk.fit"));
            colours.add(GOOD);
        }
        if (!errors && c.count() > 0) {
            lines.add(Tidepool.tr("voyage.walk.build_how", key(mc.options.keyInventory)));
            colours.add(INK);
        }
        plate(g, font, w - 4, 4, true, false, w / 2 - 12, lines, colours);

        // Bottom left: the numbers the plan moves.
        lines = new ArrayList<>();
        colours = new ArrayList<>();
        for (Map.Entry<String, double[]> e : WalkRules.moved(built, plan).entrySet()) {
            double[] v = e.getValue();
            boolean better = e.getKey().equals("mass") ? v[1] < v[0] : v[1] > v[0];
            lines.add(Tidepool.tr("voyage.walk.number." + e.getKey(), (int) Math.round(v[0]), (int) Math.round(v[1])));
            colours.add(better ? GOOD : BAD);
        }
        plate(g, font, 4, h - 4, false, true, x0 - 12, lines, colours);

        // Bottom right: the keys. Left out where there is no room beside the slots.
        if (!narrow) {
            String[][] keys = {{key(mc.options.keyUse), Tidepool.tr("voyage.walk.key.place")}, {key(mc.options.keyAttack), Tidepool.tr("voyage.walk.key.take")},
                    {key(mc.options.keyPickItem), Tidepool.tr("voyage.walk.key.pick")}, {key(mc.options.keyInventory), Tidepool.tr("voyage.walk.key.list")},
                    {key(ShipPowerClient.SEAT), Tidepool.tr("voyage.walk.key.dark")}};
            int kw = 0;
            for (String[] k : keys) kw = Math.max(kw, font.width(k[0]) + 7 + font.width(k[1]));
            int room = w - (x0 + sw * WalkRules.SLOTS + 3) - 8;
            if (kw + 10 <= room) {
                int kx = w - 4 - kw - 10, ky = h - 4 - keys.length * 11 - 6;
                Tidepool.hudPanel(g, kx, ky, kw + 10, keys.length * 11 + 6);
                for (int i = 0; i < keys.length; i++) hint(g, font, kx + 5, ky + 5 + i * 11, keys[i][0], keys[i][1], i == 4 && PrimordiaClientConfig.WALK_DARK.get());
            }
        }
    }

    /** A colour for each kind of module in the slots, so a glance says what is where. */
    static int kindColour(dev.primordia.core.voyage.ship.ModuleKind k) {
        return switch (k) {
            case COCKPIT -> 0x3A88C8;
            case REACTOR -> 0xD8A23A;
            case DRIVE -> 0x8A5AD8;
            case ENGINE -> 0xD8603A;
            case CELL -> 0x3AC890;
            case HOLD, PEN -> 0x8A6A4A;
            case CABIN, STATION -> 0x5AA8A8;
            case GEAR -> 0x707A80;
            case HARDPOINT, TOOL_MOUNT, SHIELD -> 0xC83A4A;
            default -> 0x9AA4AA;
        };
    }

    /** Whether the plan as it stands could be built (for the list's Build button). */
    static boolean buildable() {
        ShipLayout plan = plan();
        return !plan.equals(built) && FlightCheck.error(FlightCheck.of(plan, found, built, FlightCheck.Aboard.NOTHING)).isEmpty();
    }
}
