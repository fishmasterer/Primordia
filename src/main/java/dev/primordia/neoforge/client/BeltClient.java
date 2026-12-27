package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.voyage.BeltRules;
import dev.primordia.core.voyage.Sculpt;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipTools;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The ship's tool belt in the hands of its crew. While you sit in a crew seat the hotbar shows the belt: number keys and
 * the scroll wheel (on a controller, the bumpers) pick a tool, attack fires a weapon, use works any other tool, and the swap-hands key puts the belt
 * away so your own hotbar comes back. This only sends which slot and which button; the server decides
 * ({@link ShipTools}).
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class BeltClient {
    private BeltClient() {}

    /** Slot size on the hotbar, as vanilla's. */
    private static final int SLOT = 20;

    private static int selected;
    /** What the Shaper does next. */
    private static Sculpt.Mode mode = Sculpt.Mode.RAISE;
    /** What the Tinter may paint here, and which of it is in hand. */
    private static List<String> tints = List.of();
    private static int tint;
    /** Put away: the player's own hotbar shows and their own hands work. Back out on the next ship. */
    private static boolean away;
    /** The slot of the player's own hotbar while the belt is out, which it goes back to when something moves it; -1 when the belt isn't out. */
    private static int own = -1;
    private static ShipEntity ship;
    /** The button held on a tool, or null, and the slot it was pressed with. */
    private static KeyMapping held;
    /** When each tool on this ship's belt was last used, and for how long it cools. */
    private static final Map<ShipPart, long[]> COOLING = new HashMap<>();

    /** Puts the belt away, or takes it out again. */
    static void swap() {
        release();
        away = !away;
    }

    /** What to call the button that swaps the belt and the hotbar: the Controlify bridge names a controller's while one is in use. */
    public static Supplier<Optional<Component>> padSwap = Optional::empty;

    /** Whether you sit where the hotbar shows a ship's belt, out or put away. */
    public static boolean crewing() {
        return belt(Minecraft.getInstance()) != null;
    }

    /** The ship whose belt the hotbar shows now, or null. */
    private static ShipEntity belt(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.player.isSpectator()) return null;
        return ShipTools.crewed(mc.player).orElse(null);
    }

    /** The ship whose belt is out and yours to work, or null. */
    static ShipEntity working() {
        return away ? null : belt(Minecraft.getInstance());
    }

    /** The tool in hand while the belt is out, or null. */
    static ShipPart inHand() {
        ShipEntity s = working();
        return s == null ? null : s.design().onBelt(selected);
    }

    public static void tints(List<String> biomes) {
        tints = biomes;
        tint = Math.min(tint, Math.max(0, biomes.size() - 1));
    }

    static Sculpt.Mode mode() {
        return mode;
    }

    // ---- from the server --------------------------------------------------------------------------------------

    public static void used(VoyagePayloads.ToolUsed msg) {
        var mc = Minecraft.getInstance();
        if (mc.level != null) ShipPart.byId(msg.part()).ifPresent(p -> COOLING.put(p, new long[]{mc.level.getGameTime(), msg.cooldown()}));
    }

    public static void openSpecimens(VoyagePayloads.SpecimenList msg) {
        var mc = Minecraft.getInstance();
        if (mc.screen instanceof SpecimenScreen open) open.refresh(msg.list());
        else mc.setScreen(new SpecimenScreen(msg.list()));
    }

    // ---- input ------------------------------------------------------------------------------------------------

    /**
     * Before Minecraft reads its keys this tick, so what the belt takes never reaches the hotbar or your hands, and after
     * Controlify has pressed them.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(ClientTickEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        ShipEntity now = belt(mc);
        if (now != ship) {
            ship = now;
            selected = 0;
            away = false;
            held = null;
            own = -1;
            COOLING.clear();
        }
        if (now == null) return;
        if (held != null && (!held.isDown() || mc.screen != null)) release();
        if (mc.screen != null) return;
        while (mc.options.keySwapOffhand.consumeClick()) swap();
        if (away) {
            own = -1;
            return;
        }
        int size = now.design().belt().size();
        var inventory = mc.player.getInventory();
        int step = own < 0 ? 0 : BeltRules.hotbarStep(own, inventory.selected);
        if (step != 0) {
            step(step, now);
            inventory.selected = own;
        }
        own = inventory.selected;
        for (int i = 0; i < mc.options.keyHotbarSlots.length; i++)
            while (mc.options.keyHotbarSlots[i].consumeClick()) if (i < size) select(i);
        selected = Math.min(selected, size - 1);
        while (mc.options.keyAttack.consumeClick()) press(now, mc.options.keyAttack, true);
        while (mc.options.keyUse.consumeClick()) press(now, mc.options.keyUse, false);
    }

    /** A held button never breaks a block or uses an item while the belt is out. */
    @SubscribeEvent
    public static void hands(InputEvent.InteractionKeyMappingTriggered e) {
        if (away || belt(Minecraft.getInstance()) == null || !(e.isAttack() || e.isUseItem())) return;
        e.setSwingHand(false);
        e.setCanceled(true);
    }

    @SubscribeEvent
    public static void scroll(InputEvent.MouseScrollingEvent e) {
        ShipEntity s = belt(Minecraft.getInstance());
        if (s == null || away || e.getScrollDeltaY() == 0) return;
        step(-(int) Math.signum(e.getScrollDeltaY()), s);
        e.setCanceled(true);
    }

    /** One step of the wheel or a bumper: the next tool, but each of the Shaper's modes and the Tinter's biomes on the way counts as one. */
    private static void step(int by, ShipEntity s) {
        List<ShipPart> belt = s.design().belt();
        ShipPart now = s.design().onBelt(selected);
        int to = chosen(now) + by;
        if (to >= 0 && to < modes(now)) {
            release();
            choose(now, to);
            return;
        }
        int next = Math.floorMod(selected + by, belt.size());
        release();
        choose(belt.get(next), by > 0 ? 0 : modes(belt.get(next)) - 1);
        select(next);
    }

    /** How many things a tool can be set to; 1 for most. */
    private static int modes(ShipPart p) {
        return p == ShipPart.SHAPER ? Sculpt.Mode.values().length : p == ShipPart.TINTER ? Math.max(1, tints.size()) : 1;
    }

    private static int chosen(ShipPart p) {
        return p == ShipPart.SHAPER ? mode.ordinal() : p == ShipPart.TINTER ? tint : 0;
    }

    private static void choose(ShipPart p, int to) {
        if (p == ShipPart.SHAPER) mode = Sculpt.Mode.of(to);
        if (p == ShipPart.TINTER) tint = to;
    }

    private static void select(int i) {
        if (i == selected) return;
        release();
        selected = i;
    }

    private static void release() {
        if (held != null) PacketDistributor.sendToServer(new VoyagePayloads.UseTool(selected, VoyagePayloads.UseTool.RELEASE, 0));
        held = null;
    }

    /**
     * Attack works the tool in hand if it is a weapon (or the Lift beam, which sets a creature down), else the first
     * weapon on the belt; use works the tool in hand if it is no weapon, else the first tool that isn't one.
     */
    private static void press(ShipEntity s, KeyMapping key, boolean attack) {
        List<ShipPart> belt = s.design().belt();
        Predicate<ShipPart> takes = p -> BeltRules.tool(p).weapon() == attack;
        ShipPart inHand = belt.get(selected);
        int slot = takes.test(inHand) || attack && inHand == ShipPart.LIFT_BEAM ? selected : -1;
        for (int i = 0; i < belt.size() && slot < 0; i++) if (takes.test(belt.get(i))) slot = i;
        if (slot < 0) return;
        release();
        if (BeltRules.tool(belt.get(slot)).held()) held = key;
        PacketDistributor.sendToServer(new VoyagePayloads.UseTool(slot, attack ? VoyagePayloads.UseTool.ATTACK : VoyagePayloads.UseTool.USE, chosen(belt.get(slot))));
    }

    /** How far the weapon that would fire now reaches, in blocks, or 64 with none. */
    static double range(ShipEntity s) {
        var d = s.design();
        List<ShipPart> belt = d.belt();
        if (selected < belt.size() && d.tool(belt.get(selected)).weapon() && d.tool(belt.get(selected)).range() > 0) return d.tool(belt.get(selected)).range();
        for (ShipPart p : belt) if (d.tool(p).weapon() && d.tool(p).range() > 0) return d.tool(p).range();
        return 64;
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void hotbar(RenderGuiLayerEvent.Pre e) {
        if (!e.getName().equals(VanillaGuiLayers.HOTBAR)) return;
        Minecraft mc = Minecraft.getInstance();
        if (!mc.options.hideGui && mc.player != null && mc.player.getVehicle() instanceof ShipEntity in && in.crippled()) crippled(mc, e.getGuiGraphics(), in.getControllingPassenger() == mc.player);
        ShipEntity s = belt(mc);
        if (s == null || mc.options.hideGui) return;
        GuiGraphics g = e.getGuiGraphics();
        if (away) {
            Component back = Component.translatable("primordia.ui.voyage.belt.back", padSwap.get().orElseGet(mc.options.keySwapOffhand::getTranslatedKeyMessage));
            g.drawString(mc.font, back, g.guiWidth() / 2 + 96, g.guiHeight() - 14, 0xFFB8D8DC, true);
            return;
        }
        long now = mc.level.getGameTime();
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(true);
        Map<ShipPart, Float> cooling = new HashMap<>();
        COOLING.forEach((p, c) -> {
            float left = 1 - (now - c[0] + partial) / Math.max(1f, c[1]);
            if (left > 0) cooling.put(p, Math.min(1, left));
        });
        draw(g, s.design(), Math.min(selected, s.design().belt().size() - 1), cooling, s.energyShown(), s.stats().tank() * BeltRules.UNIT,
                s.wardUp(), s.loadShown(), s.stats().room(), ShipClient.speciesPaint(mc.player), s.shieldMax() <= 0 ? 1 : s.shieldPool() / s.shieldMax());
        e.setCanceled(true);
    }

    /** What a crippled ship can still do, over the belt for as long as it is. */
    private static void crippled(Minecraft mc, GuiGraphics g, boolean pilot) {
        Component says = pilot ? Component.translatable("primordia.ui.voyage.crippled.pilot", PlayerFormClient.SHIP_POWER.getTranslatedKeyMessage()) : Component.translatable("primordia.ui.voyage.crippled");
        int w = mc.font.width(says), x = (g.guiWidth() - w) / 2, y = g.guiHeight() - 86;
        g.fill(x - 4, y - 3, x + w + 4, y + 11, 0xB0301010);
        g.drawString(mc.font, says, x, y, 0xFFFFB090, true);
    }

    /**
     * The belt where the hotbar was: a slot for each tool with its key, a sweep over what is cooling, the tool in hand and
     * the tank to its right, and the Ward shield and the creatures aboard to its left.
     *
     * @param cooling how much of each tool's cooldown is left, 0 to 1
     * @param energy  hundredths of a unit in the tank, of {@code full}
     */
    static void draw(GuiGraphics g, dev.primordia.core.voyage.ship.ShipLayout d, int inHand, Map<ShipPart, Float> cooling, int energy, int full,
                     boolean ward, int load, int bay, int paint) {
        draw(g, d, inHand, cooling, energy, full, ward, load, bay, paint, 1);
    }

    /** @param pool how full the raised Ward shield's pool is, 0 to 1 */
    static void draw(GuiGraphics g, dev.primordia.core.voyage.ship.ShipLayout d, int inHand, Map<ShipPart, Float> cooling, int energy, int full,
                     boolean ward, int load, int bay, int paint, float pool) {
        Font font = Minecraft.getInstance().font;
        int n = d.belt().size(), w = n * SLOT + 2, x = (g.guiWidth() - w) / 2, y = g.guiHeight() - 22;
        g.fill(x, y, x + w, y + 22, 0xD0081C24);
        g.renderOutline(x, y, w, 22, 0xFF2E6A74);
        for (int i = 0; i < n; i++) {
            ShipPart p = d.belt().get(i);
            int sx = x + 1 + i * SLOT, sy = y + 1;
            boolean poor = energy < d.tool(p).energy(), up = p == ShipPart.WARD_SHIELD && ward;
            g.fill(sx + 1, sy + 1, sx + SLOT - 1, sy + SLOT - 1, up ? 0xFF3C98A8 : 0xFF45707C);
            thumb(g, p, sx + SLOT / 2 + 1, sy + SLOT / 2 + 2, 21, d.trimPaint() >= 0 ? d.trimPaint() : paint, d.hullPaint());
            g.pose().pushPose();
            g.pose().translate(0, 0, 250); // over the 3D picture
            int sweep = Math.round((SLOT - 2) * cooling.getOrDefault(p, 0f));
            if (poor) g.fill(sx + 1, sy + 1, sx + SLOT - 1, sy + SLOT - 1, 0xA0301010);
            else if (sweep > 0) g.fill(sx + 1, sy + SLOT - 1 - sweep, sx + SLOT - 1, sy + SLOT - 1, 0x90000A10);
            g.drawString(font, String.valueOf(i + 1), sx + 2, sy + 2, 0xFFFFFFFF, true);
            if (i == inHand) {
                g.renderOutline(sx - 1, sy - 1, SLOT + 2, SLOT + 2, 0xFFFFFFFF);
                g.renderOutline(sx, sy, SLOT, SLOT, BeltRules.tool(p).weapon() ? 0xFFF08A5A : 0xFF6AE0E8);
            }
            g.pose().popPose();
        }
        int side = x - 12, rx = x + w + 6;
        String name = d.belt().get(inHand) == ShipPart.TINTER ? tintName() : d.belt().get(inHand) != ShipPart.SHAPER ? d.called(d.belt().get(inHand)) : switch (mode) {
            case RAISE -> Tidepool.tr("voyage.belt.shaper.raise");
            case LOWER -> Tidepool.tr("voyage.belt.shaper.lower");
            case LEVEL -> Tidepool.tr("voyage.belt.shaper.level");
            case SMOOTH -> Tidepool.tr("voyage.belt.shaper.smooth");
        };
        g.drawString(font, Tidepool.fit(font, name, side), rx, y + 1, 0xFFF2F8F8, true);
        String amount = String.format(Locale.ROOT, "%.1f / %d", energy / (float) BeltRules.UNIT, full / BeltRules.UNIT);
        int bw = Math.max(20, Math.min(60, side - font.width(amount) - 4));
        g.fill(rx, y + 13, rx + bw, y + 19, 0xFF081C24);
        int fill = full <= 0 ? 0 : Math.round((bw - 2) * Math.min(1f, energy / (float) full));
        g.fill(rx + 1, y + 14, rx + 1 + fill, y + 18, energy < BeltRules.UNIT ? 0xFFF08A5A : 0xFF7CE0A0);
        g.drawString(font, amount, rx + bw + 4, y + 12, 0xFFB8D8DC, true);
        int ly = y + 1;
        if (ward) {
            left(g, font, Tidepool.tr("voyage.belt.ward", Math.round(100 * Math.max(0, Math.min(1, pool)))), x - 6, ly, side, pool < 0.25f ? 0xFFF08A5A : 0xFF8AE8F8);
            ly += 11;
        }
        if (load > 0) left(g, font, Tidepool.tr("voyage.belt.load", load, bay), x - 6, ly, side, 0xFFF2F8F8);
    }

    private static String tintName() {
        if (tints.isEmpty()) return ShipPart.TINTER.title;
        String biome = tints.get(tint);
        return biome.isEmpty() ? Tidepool.tr("voyage.belt.tinter.own")
                : Tidepool.tr("voyage.belt.tinter", Component.translatable(ResourceLocation.parse(biome).toLanguageKey("biome")).getString());
    }

    private static void left(GuiGraphics g, Font font, String s, int right, int y, int w, int colour) {
        String t = Tidepool.fit(font, s, w);
        g.drawString(font, t, right - font.width(t), y, colour, true);
    }

    /** A small 3D picture of a part, centred on (cx, cy). */
    static void thumb(GuiGraphics g, ShipPart p, int cx, int cy, int size, int trim, int plates) {
        thumb(g, ShipMesh.partFaces(p), ShipClient.ShipRenderer.PARTS, ShipMesh.partsSheet(), cx, cy, size, trim, plates);
    }

    /** A small 3D picture of a model, centred on (cx, cy). */
    static void thumb(GuiGraphics g, List<ShipMesh.Face> faces, ResourceLocation texture, ShipMesh.Sheet sheet, int cx, int cy, int size, int trim, int plates) {
        thumb(g, faces, texture, sheet, cx, cy, size, trim, plates, 1);
    }

    /** As above, drawn {@code tall} times as high as its faces are. */
    static void thumb(GuiGraphics g, List<ShipMesh.Face> faces, ResourceLocation texture, ShipMesh.Sheet sheet, int cx, int cy, int size, int trim, int plates, float tall) {
        float[] lo = {1e9f, 1e9f, 1e9f}, hi = {-1e9f, -1e9f, -1e9f};
        for (ShipMesh.Face f : faces) for (float[] c : f.corners()) for (int k = 0; k < 3; k++) {
            lo[k] = Math.min(lo[k], c[k]);
            hi[k] = Math.max(hi[k], c[k]);
        }
        float span = Math.max(1, Math.max(hi[0] - lo[0], Math.max((hi[1] - lo[1]) * tall, hi[2] - lo[2]))) / 16f;
        float scale = size * 0.72f / span;
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(cx, cy, 120);
        ps.scale(scale, scale, -scale);
        ps.mulPose(Axis.ZP.rotationDegrees(180));
        ps.mulPose(Axis.XP.rotationDegrees(-22));
        ps.mulPose(Axis.YP.rotationDegrees(215));
        ps.scale(-1, tall, 1);
        ps.translate(-(lo[0] + hi[0]) / 32f, -(lo[1] + hi[1]) / 32f, -(lo[2] + hi[2]) / 32f);
        Lighting.setupForEntityInInventory();
        ShipClient.ShipRenderer.quads(g.bufferSource().getBuffer(RenderType.entityCutoutNoCull(texture)), ps, faces, sheet,
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, trim, plates, tall);
        g.flush();
        Lighting.setupFor3DItems();
        ps.popPose();
    }
}
