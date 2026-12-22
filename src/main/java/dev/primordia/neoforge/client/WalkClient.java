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
        if (msg.plan().isEmpty()) {
            PLANS.remove(msg.ship());
            BUILDERS.remove(msg.ship());
        } else ShipLayout.decode(msg.plan()).ifPresent(l -> {
            PLANS.put(msg.ship(), l);
            BUILDERS.put(msg.ship(), msg.walkers());
        });
        GHOSTS.remove(msg.ship());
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
        while (PlayerFormClient.STYLE_ABILITY.consumeClick()) {
            turn = turn + 1 & 3;
            Tidepool.click();
        }
        while (mc.options.keySwapOffhand.consumeClick()) {
            flip = !flip;
            Tidepool.click();
        }
        while (mc.options.keyDrop.consumeClick()) {
            String id = slot(selected());
            if (!id.isEmpty()) {
                hold(WalkRules.next(id, found, built));
                Tidepool.click();
            }
        }
        while (DeepClient.MAP.consumeClick()) {
            mirror = !mirror;
            Tidepool.click();
        }
        while (ShipPowerClient.SEAT.consumeClick()) {
            PrimordiaClientConfig.WALK_DARK.set(!PrimordiaClientConfig.WALK_DARK.get());
            Tidepool.click();
        }
        while (mc.options.keyInventory.consumeClick()) mc.setScreen(new WalkListScreen());
        aim(mc);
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
        } else if (e.isPickBlock() && hit != null) {
            plan().at(hit.x(), hit.y(), hit.z()).filter(p -> WalkRules.mayUse(p.id(), found, built)).ifPresent(p -> {
                hold(p.id());
                turn = p.turn();
                flip = p.flip();
                Tidepool.click();
            });
        }
    }

    // ---- aiming -----------------------------------------------------------------------------------------------

    /** The look, in cells of the build space: where the eye is and which way it looks. */
    static double[][] lookInCells(ShipEntity s, Vec3 eye, Vec3 look) {
        float[] o = ShipMesh.model(s.design()).origin();
        double yaw = s.getYRot() * Mth.DEG_TO_RAD;
        Vec3 rig = eye.subtract(s.position()).yRot((float) yaw), dir = look.yRot((float) yaw);
        double k = 16.0 / ShipLayout.PIXELS;
        return new double[][]{{(rig.x * 16 - o[0]) / ShipLayout.PIXELS, (rig.y * 16 - o[1]) / ShipLayout.PIXELS, (rig.z * 16 - o[2]) / ShipLayout.PIXELS},
                {dir.x * k, dir.y * k, dir.z * k}};
    }

    private static void aim(Minecraft mc) {
        ShipEntity s = ship();
        hit = null;
        ghost = null;
        if (s == null || mc.player == null) return;
        double[][] look = lookInCells(s, mc.player.getEyePosition(), mc.player.getViewVector(1));
        ShipLayout plan = plan();
        hit = WalkRules.look(plan, look[0], look[1], WalkRules.REACH * 16 / ShipLayout.PIXELS).orElse(null);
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
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        if (fade > 0) shade(e.getModelViewMatrix(), e.getCamera().getPosition(), fade, false);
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
            double c = ShipLayout.PIXELS / 16.0;
            var box = new net.minecraft.world.phys.AABB(ghost.x() * c, ghost.y() * c, ghost.z() * c, (ghost.x() + 1) * c, (ghost.y() + 1) * c, (ghost.z() + 1) * c).inflate(0.02);
            int rgb = ghostOk ? 0xFFD65A : 0xFF4A3A;
            net.minecraft.client.renderer.LevelRenderer.renderLineBox(pose, buffers.getBuffer(RenderType.lines()), box, (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, 0.9f);
            pose.popPose();
        }
        buffers.endBatch();
    }

    /** The dark yard's colour. */
    private static final int YARD = 0x050B0F;

    /**
     * The dark yard drawn over the world: a box round the eye that hides the sky, sun and stars (drawn right after the sky,
     * so the land and the ship come in front of it), or a dark floor at the pad's foot that hides the ground round it.
     */
    private static void shade(org.joml.Matrix4f view, Vec3 cam, float fade, boolean sky) {
        var tess = com.mojang.blaze3d.vertex.Tesselator.getInstance();
        var b = tess.begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR);
        int argb = (int) (fade * (sky ? 255 : 235)) << 24 | YARD;
        if (sky) {
            float r = 60;
            float[][] c = {{-r, -r, -r}, {r, -r, -r}, {r, r, -r}, {-r, r, -r}, {-r, -r, r}, {r, -r, r}, {r, r, r}, {-r, r, r}};
            int[][] faces = {{0, 1, 2, 3}, {5, 4, 7, 6}, {4, 0, 3, 7}, {1, 5, 6, 2}, {3, 2, 6, 7}, {4, 5, 1, 0}};
            for (int[] f : faces) for (int i : f) b.addVertex(view, c[i][0], c[i][1], c[i][2]).setColor(argb);
        } else {
            // Just over the top of the ground the pad stands on, under the deck's plates.
            float y = (float) (pad.getY() + 0.02 - cam.y), x = (float) (pad.getX() + 0.5 - cam.x), z = (float) (pad.getZ() + 0.5 - cam.z), r = 64;
            for (float[] v : new float[][]{{x - r, z - r}, {x - r, z + r}, {x + r, z + r}, {x + r, z - r}}) b.addVertex(view, v[0], y, v[1]).setColor(argb);
        }
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        com.mojang.blaze3d.systems.RenderSystem.disableCull();
        com.mojang.blaze3d.systems.RenderSystem.depthMask(false);
        if (sky) com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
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
        if (on && (e.getName().equals(VanillaGuiLayers.HOTBAR) || e.getName().equals(VanillaGuiLayers.SELECTED_ITEM_NAME))) e.setCanceled(true);
    }

    @SubscribeEvent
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

    private static final int SLOT = 20;

    /** The nine module slots where the hotbar is, the card of what the plan changes, and what the keys do. */
    static void hud(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (!on || mc.player == null || mc.options.hideGui) return;
        var font = mc.font;
        int w = g.guiWidth(), h = g.guiHeight(), x0 = w / 2 - SLOT * WalkRules.SLOTS / 2, y0 = h - SLOT - 2, sel = selected();
        g.fill(x0 - 2, y0 - 2, x0 + SLOT * WalkRules.SLOTS + 2, y0 + SLOT + 1, 0xB0081218);
        for (int i = 0; i < WalkRules.SLOTS; i++) {
            int x = x0 + i * SLOT;
            String id = slot(i);
            Optional<ModuleVariant> v = Modules.get(id);
            g.fill(x + 1, y0 + 1, x + SLOT - 1, y0 + SLOT - 1, i == sel ? 0xFF2A4A55 : 0xFF132229);
            if (v.isPresent()) {
                int c = kindColour(v.get().kind());
                g.fill(x + 4, y0 + 4, x + SLOT - 4, y0 + SLOT - 4, 0xFF000000 | c);
                String tag = v.get().name().substring(0, Math.min(2, v.get().name().length()));
                g.drawCenteredString(font, tag, x + SLOT / 2, y0 + 6, 0xFFFFFFFF);
            }
            if (i == sel) g.renderOutline(x, y0, SLOT, SLOT, 0xFFFFD65A);
            g.drawString(font, String.valueOf(i + 1), x + 2, y0 + 1, 0x80FFFFFF, false);
        }
        // Over the slots: the module in hand, and how it is turned.
        String id = slot(sel);
        String held = Modules.get(id).map(ModuleVariant::name).orElse(Tidepool.tr("voyage.walk.empty_slot"));
        String way = Tidepool.tr("voyage.walk.way", turn * 90, Tidepool.tr(flip ? "voyage.walk.flipped" : "voyage.walk.not_flipped"),
                Tidepool.tr(mirror ? "voyage.walk.mirror_on" : "voyage.walk.mirror_off"));
        g.drawCenteredString(font, held, w / 2, y0 - 22, ghost != null && !ghostOk ? 0xFFFF7A6A : 0xFFFFE9B0);
        g.drawCenteredString(font, way, w / 2, y0 - 12, 0xFFB8CCD2);

        // Top left: Walk mode, what the plan changes, and the flight check.
        ShipLayout plan = plan();
        WalkRules.Changes c = WalkRules.changes(built, plan);
        List<String> lines = new ArrayList<>();
        lines.add(Tidepool.tr("voyage.walk.title"));
        lines.add(c.count() == 0 ? Tidepool.tr("voyage.walk.no_changes") : Tidepool.tr("voyage.walk.changes", c.added().size(), c.removed().size()));
        int others = BUILDERS.getOrDefault(shipId, 1) - 1;
        if (others > 0) lines.add(Tidepool.tr("voyage.walk.others", others));
        for (Map.Entry<String, double[]> e : WalkRules.moved(built, plan).entrySet()) {
            double[] v = e.getValue();
            boolean better = e.getKey().equals("mass") ? v[1] < v[0] : v[1] > v[0];
            lines.add((better ? "§a" : "§c") + Tidepool.tr("voyage.walk.number." + e.getKey(), (int) Math.round(v[0]), (int) Math.round(v[1])));
        }
        List<FlightCheck.Issue> issues = FlightCheck.of(plan, found, built, FlightCheck.Aboard.NOTHING);
        Optional<FlightCheck.Issue> error = FlightCheck.error(issues);
        if (error.isPresent()) lines.add("§c" + error.get().text());
        else if (c.count() > 0) lines.add("§a" + Tidepool.tr("voyage.walk.ready"));
        int cw = 0;
        for (String l : lines) cw = Math.max(cw, font.width(l));
        cw = Math.min(cw, w / 2 - 12);
        g.fill(4, 4, 12 + cw, 8 + lines.size() * 10, 0xB0081218);
        for (int i = 0; i < lines.size(); i++) g.drawString(font, font.plainSubstrByWidth(lines.get(i), cw), 8, 7 + i * 10, i == 0 ? 0xFFFFD65A : 0xFFE0ECEF, false);

        // The keys, small, over the right of the slots.
        String keys = Tidepool.tr("voyage.walk.keys", mc.options.keyUse.getTranslatedKeyMessage().getString(), mc.options.keyAttack.getTranslatedKeyMessage().getString(),
                PlayerFormClient.STYLE_ABILITY.getTranslatedKeyMessage().getString(), mc.options.keySwapOffhand.getTranslatedKeyMessage().getString(),
                mc.options.keyDrop.getTranslatedKeyMessage().getString(), mc.options.keyInventory.getTranslatedKeyMessage().getString(),
                DeepClient.MAP.getTranslatedKeyMessage().getString(), ShipPowerClient.SEAT.getTranslatedKeyMessage().getString());
        List<net.minecraft.util.FormattedCharSequence> split = font.split(net.minecraft.network.chat.Component.literal(keys), Math.max(100, w - 16));
        for (int i = 0; i < split.size(); i++) g.drawCenteredString(font, split.get(i), w / 2, y0 - 34 - (split.size() - 1 - i) * 10, 0xA0FFFFFF);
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
