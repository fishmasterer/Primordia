package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.primordia.core.voyage.BeltRules;
import dev.primordia.core.voyage.ship.PowerRules;
import dev.primordia.core.voyage.ship.PowerSystem;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipHails;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderBlockScreenEffectEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Sharing out a ship's power, and your seat aboard: the keys, and the corner of the screen that shows both. The pilot and
 * the engineer see a column of pips for each system. This only asks; the server checks who sits where and what the reactor
 * makes ({@link dev.primordia.neoforge.voyage.ShipTools#shiftPower}).
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class ShipPowerClient {
    private ShipPowerClient() {}

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.primordia." + name, InputConstants.Type.KEYSYM, code, "key.categories.primordia");
    }

    public static final KeyMapping LEFT = key("power_left", GLFW.GLFW_KEY_LEFT), RIGHT = key("power_right", GLFW.GLFW_KEY_RIGHT),
            MORE = key("power_more", GLFW.GLFW_KEY_UP), LESS = key("power_less", GLFW.GLFW_KEY_DOWN), SEAT = key("next_seat", GLFW.GLFW_KEY_B),
            INSIDE = key("go_inside", GLFW.GLFW_KEY_I), DOCK = key("dock", GLFW.GLFW_KEY_O),
            /** Marks the ship on the pilot's line; again, steps the aim through its hull and systems. Turrets fire at the mark too. */
            MARK = key("mark", GLFW.GLFW_KEY_V),
            /** Hails the empire's freighter the pilot looks at, or the nearest. */
            HAIL = key("hail", GLFW.GLFW_KEY_Y);

    private static final int INK = 0xB0081420, LINE = 0xFF2A4666, GOLD = 0xFFF2C14E, TEAL = 0xFF7FE3D4, TEXT = 0xFFE4EEF8, DIM = 0xFF8AA4BC, EMPTY = 0xFF24435A, KNOCKED = 0xFFE05A4A;
    private static final int COLUMN = 21, WIDE = PowerSystem.values().length * COLUMN + 7;
    /** Which ships may call, as the server was last told; -1 off a ship. */
    private static int radio = -1;
    /** For the Controlify bridge: aboard a ship; at its helm; and where its power is shared out. */
    public static boolean aboard() {
        Player p = Minecraft.getInstance().player;
        return p != null && p.getVehicle() instanceof ShipEntity;
    }

    public static boolean pilot() {
        Player p = Minecraft.getInstance().player;
        return p != null && p.getVehicle() instanceof ShipEntity s && s.getControllingPassenger() == p;
    }

    public static boolean engineer() {
        Player p = Minecraft.getInstance().player;
        return p != null && p.getVehicle() instanceof ShipEntity s && s.engineer(p);
    }

    /** The keys are named for this long after you sit down, in milliseconds. */
    private static final long HINT = 12000;

    private static int picked;
    private static ShipEntity ship;
    private static int seat = -1;
    private static long satAt, tickedAt;

    @SubscribeEvent
    public static void keys(RegisterKeyMappingsEvent e) {
        for (KeyMapping k : new KeyMapping[]{LEFT, RIGHT, MORE, LESS, SEAT, INSIDE, DOCK, MARK, HAIL}) e.register(k);
    }

    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent e) {
        e.registerAbove(VanillaGuiLayers.HOTBAR, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_power"), ShipPowerClient::hud);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Player p = Minecraft.getInstance().player;
        ShipEntity now = p != null && p.getVehicle() instanceof ShipEntity s ? s : null;
        int at = now == null ? -1 : now.seatOf(p);
        long time = Util.getMillis();
        if (now != ship || at != seat) satAt = time;
        else if (showsKeys() && !Turns.may(dev.primordia.core.moment.Turn.SHIP_KEYS)) satAt += time - tickedAt; // the keys wait for what is read first
        tickedAt = time;
        ship = now;
        seat = at;
        int set = now == null ? -1 : PrimordiaConfig.get(PrimordiaClientConfig.SHIP_RADIO).ordinal(); // told anew each time you board
        if (set != radio && set >= 0) PacketDistributor.sendToServer(new ShipHails.Radio(set));
        radio = set;
        int side = 0, pips = 0;
        while (LEFT.consumeClick()) side--;
        while (RIGHT.consumeClick()) side++;
        while (MORE.consumeClick()) pips++;
        while (LESS.consumeClick()) pips--;
        boolean move = false, inside = false, dock = false, mark = false, hail = false;
        while (MARK.consumeClick()) mark = true;
        while (HAIL.consumeClick()) hail = true;
        while (SEAT.consumeClick()) move = true;
        while (INSIDE.consumeClick()) inside = true;
        while (DOCK.consumeClick()) dock = true;
        if (now == null) return;
        if (inside) PacketDistributor.sendToServer(new VoyagePayloads.GoInside());
        if (dock) PacketDistributor.sendToServer(new VoyagePayloads.AskDock(false));
        if (mark && (at == 0 || at == dev.primordia.core.voyage.BeltRules.GUNNER)) PacketDistributor.sendToServer(new VoyagePayloads.Mark());
        if (hail) PacketDistributor.sendToServer(new ShipHails.Ask());
        if (move) PacketDistributor.sendToServer(new VoyagePayloads.NextSeat());
        if (!now.engineer(p)) return;
        picked = Math.floorMod(picked + side, PowerSystem.values().length);
        for (int i = 0; i < Math.abs(pips); i++) PacketDistributor.sendToServer(new VoyagePayloads.ShiftPower(picked, pips > 0));
    }

    /** A long ship's nose can stand in a hill while its body doesn't: the view stays clear. */
    @SubscribeEvent
    public static void inWall(RenderBlockScreenEffectEvent e) {
        if (e.getOverlayType() == RenderBlockScreenEffectEvent.OverlayType.BLOCK && e.getPlayer().getVehicle() instanceof ShipEntity) e.setCanceled(true);
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    /** Whether the keys are on show at the top of the view, just after sitting down: the goal lines wait until they are gone. */
    static boolean showsKeys() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.getVehicle() instanceof ShipEntity && Util.getMillis() - satAt < HINT;
    }

    private static void hud(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.player.isSpectator() || !(mc.player.getVehicle() instanceof ShipEntity s)) return;
        if (s.getControllingPassenger() == mc.player && s.docked() == 0) throttle(g, s);
        boolean hint = showsKeys() && Turns.may(dev.primordia.core.moment.Turn.SHIP_KEYS) && !FoeClient.live(), power = s.engineer(mc.player);
        String name = Tidepool.tr("voyage.seat." + seatName(s, mc.player));
        // The owner has the helm and stays there.
        String keys = hint && s.seatOf(mc.player) != 0 ? Tidepool.tr("voyage.seat.next", SEAT.getTranslatedKeyMessage().getString()) : "";
        if (power) draw(g, name, s.power(), s.powerWanted(), s.stats().powerMade(), picked, java.util.Arrays.stream(PowerSystem.values()).mapToInt(s::knocked).toArray(),
                hint && s.getControllingPassenger() != mc.player ? Tidepool.tr("voyage.power.keys", LEFT.getTranslatedKeyMessage().getString(), RIGHT.getTranslatedKeyMessage().getString(),
                        MORE.getTranslatedKeyMessage().getString(), LESS.getTranslatedKeyMessage().getString()) : "");
        int top = Math.max(g.guiHeight() / 5 - 12, Hud.bossBottom() + 4); // four lines, under any boss bars
        if (hint) g.drawCenteredString(Tidepool.font(), Tidepool.tr("voyage.seat.inside", INSIDE.getTranslatedKeyMessage().getString(), mc.options.keyShift.getTranslatedKeyMessage().getString()), g.guiWidth() / 2, top + 36, TEXT);
        if (hint && s.getControllingPassenger() == mc.player) {
            String fly = Tidepool.tr(dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaClientConfig.STEER_BY_LOOKING) ? "voyage.helm.look" : "voyage.helm.keys",
                    HelmClient.LOOK.getTranslatedKeyMessage().getString(), mc.options.keyJump.getTranslatedKeyMessage().getString(), mc.options.keySprint.getTranslatedKeyMessage().getString());
            String go = Tidepool.tr("voyage.helm.throttle", mc.options.keyUp.getTranslatedKeyMessage().getString(), mc.options.keyDown.getTranslatedKeyMessage().getString(),
                    HelmClient.CUT.getTranslatedKeyMessage().getString(), HelmClient.BOOST.getTranslatedKeyMessage().getString());
            g.drawCenteredString(Tidepool.font(), go, g.guiWidth() / 2, top, TEXT);
            // The cockpit's dash is where the panel's own hint would be: up here both are over the sky.
            if (power) g.drawCenteredString(Tidepool.font(), Tidepool.tr("voyage.power.keys", LEFT.getTranslatedKeyMessage().getString(), RIGHT.getTranslatedKeyMessage().getString(),
                    MORE.getTranslatedKeyMessage().getString(), LESS.getTranslatedKeyMessage().getString()), g.guiWidth() / 2, top + 24, DIM);
            g.drawCenteredString(Tidepool.font(), fly, g.guiWidth() / 2, top + 12, TEXT);
        }
        if (power) return;
        Font font = Tidepool.font();
        int y = g.guiHeight() - 38;
        g.drawString(font, name, g.guiWidth() - 6 - font.width(name), y, TEXT, true);
        if (!keys.isEmpty()) g.drawString(font, keys, g.guiWidth() - 6 - font.width(keys), y - 11, DIM, true);
    }

    private static final int GAUGE = 60;

    /** Either side of the middle: the throttle with the stretch where the ship turns best, and what there is of the next boost. */
    private static void throttle(GuiGraphics g, ShipEntity s) {
        int floor = g.guiHeight() / 2 + GAUGE / 2, x = g.guiWidth() / 2 - 78, right = g.guiWidth() / 2 + 74;
        double top = s.fullSpeed(dev.primordia.neoforge.voyage.space.Deep.is(s.level())), pace = s.getDeltaMovement().length() / Math.max(0.01, top);
        g.fill(x, floor - GAUGE, x + 4, floor, INK);
        int from = (int) (GAUGE * dev.primordia.core.voyage.ship.FlightRules.BEST_FROM), to = (int) (GAUGE * dev.primordia.core.voyage.ship.FlightRules.BEST_TO);
        g.fill(x - 2, floor - to, x - 1, floor - from, TEAL);
        int at = (int) Math.round(GAUGE * Math.abs(s.throttle())), went = (int) Math.min(GAUGE, Math.round(GAUGE * pace));
        g.fill(x, floor - at, x + 4, floor, s.throttle() < 0 ? 0xFFE08A5A : GOLD);
        g.fill(x - 1, floor - went, x + 6, floor - went + 1, TEXT); // how fast it goes, against what is asked for
        Font font = Tidepool.font();
        String speed = String.valueOf(Math.round(pace * s.stats().speed()));
        g.drawString(font, speed, x + 2 - font.width(speed) / 2, floor + 3, TEXT, true);
        double ready = s.boosting() ? 1 : s.boostReady();
        if (ready >= 1 && !s.boosting()) return;
        g.fill(right, floor - GAUGE, right + 4, floor, INK);
        g.fill(right, floor - (int) (GAUGE * ready), right + 4, floor, s.boosting() ? GOLD : TEAL);
    }

    static String seatName(ShipEntity s, Player p) {
        if (s.getControllingPassenger() == p) return "helm";
        int at = s.seatOf(p);
        if (at != 0 && !s.works(at)) return "passenger";
        return at == s.stationSeat() ? "engineer" : at == BeltRules.GUNNER ? "gunner" : at == BeltRules.OPERATOR ? "operator" : "passenger";
    }

    /**
     * The power panel in the bottom right corner: a column for each system, its pips from the bottom. Gold is power it has,
     * dark is power it wants, and teal is a boost past that.
     *
     * @param hint which keys to use, or "" when they have been shown long enough
     */
    static void draw(GuiGraphics g, String seat, PowerRules.Sharing now, PowerRules.Sharing wants, int made, int picked, String hint) {
        draw(g, seat, now, wants, made, picked, new int[PowerSystem.values().length], hint);
    }

    /** @param knocked pips a hit has knocked out of each system, drawn red at the top of what it has until they mend */
    static void draw(GuiGraphics g, String seat, PowerRules.Sharing now, PowerRules.Sharing wants, int made, int picked, int[] knocked, String hint) {
        Font font = Tidepool.font();
        int most = 1;
        for (PowerSystem s : PowerSystem.values()) most = Math.max(most, wants.of(s) + PowerRules.BOOST);
        int pip = Mth.clamp(44 / most, 3, 6), high = 14 + most * pip + 13, x = g.guiWidth() - WIDE - 4, y = g.guiHeight() - 28 - high;
        g.fill(x, y, x + WIDE, y + high, INK);
        g.renderOutline(x, y, WIDE, high, LINE);
        g.drawString(font, seat, x + 4, y + 3, TEXT, true);
        String spare = Tidepool.tr("voyage.power.spare", made - now.sum(), made);
        g.drawString(font, spare, x + WIDE - 4 - font.width(spare), y + 3, made > now.sum() ? GOLD : DIM, true);
        int floor = y + 14 + most * pip;
        for (PowerSystem s : PowerSystem.values()) {
            int cx = x + 4 + s.ordinal() * COLUMN;
            for (int i = 0; i < wants.of(s) + PowerRules.BOOST; i++) {
                int top = floor - (i + 1) * pip + 1, bottom = floor - i * pip;
                boolean has = i < now.of(s), boost = i >= wants.of(s);
                boolean out = has && i >= now.of(s) - knocked[s.ordinal()];
                if (has) g.fill(cx + 2, top, cx + COLUMN - 3, bottom, out ? KNOCKED : boost ? TEAL : GOLD);
                else if (!boost) g.fill(cx + 2, top, cx + COLUMN - 3, bottom, EMPTY);
                else g.fill(cx + 8, bottom - 1, cx + COLUMN - 9, bottom, EMPTY);
            }
            boolean on = s.ordinal() == picked;
            String label = Tidepool.tr("voyage.power." + s.id());
            g.drawString(font, label, cx + (COLUMN - 1 - font.width(label)) / 2, floor + 2, on ? TEAL : TEXT, true);
            if (on) g.fill(cx + 1, floor + 11, cx + COLUMN - 2, floor + 12, TEAL);
        }
        if (!hint.isEmpty()) g.drawString(font, hint, g.guiWidth() - 6 - font.width(hint), y - 11, DIM, true);
    }
}
