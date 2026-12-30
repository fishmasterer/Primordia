package dev.primordia.neoforge.client;

import dev.primordia.core.text.Coords;
import dev.primordia.core.voyage.Bearings;
import dev.primordia.core.voyage.Bearings.Mark;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.PhoneHerePayload;
import dev.primordia.neoforge.network.TeammatesPayload;
import dev.primordia.neoforge.tidepool.MicroSwimmer;
import dev.primordia.neoforge.voyage.PlanetCompass;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.apache.commons.lang3.StringUtils;

import java.util.List;

/**
 * The compass strip at the top of the screen while you walk a planet (docs/small-finds.md, "The compass"): the points of
 * the compass, your ship, beacon and teammates, what you have found, and question marks for what you haven't. The one
 * you look at says what it is and how far. The server says what is on it ({@link PlanetCompass}).
 *
 * <p>On a phone it is there everywhere, and larger (docs/phone.md, "The compass"): the next goal stays on it wherever it lies, with its
 * distance under the strip until something else is looked at, and the coordinates can be kept there from the pause menu.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class CompassHud {
    private CompassHud() {}

    /** GUI pixels; on a phone the strip is narrower but every one of its pixels larger. */
    private static final int W = 180, PHONE_W = 150, H = 13;
    private static final String[] POINTS = {"south", "west", "north", "east"};

    private static boolean on;
    private static List<PlanetCompass.Entry> entries = List.of();
    private static Object level;
    /** What the server has been told of a phone since this player joined. */
    private static boolean told;

    public static void set(PlanetCompass.Payload msg) {
        on = msg.on();
        entries = msg.entries();
        level = Minecraft.getInstance().level;
    }

    @SubscribeEvent
    public static void left(ClientPlayerNetworkEvent.LoggingOut e) {
        on = false;
        entries = List.of();
        told = false;
        PartyScreen.forget();
        RecruitsScreen.forget();
    }

    /** Tells the server whether a phone is here, so that it says what is on the strip off the planets too. */
    @SubscribeEvent
    static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) return;
        boolean here = PhoneBridge.connected() && PrimordiaConfig.get(PrimordiaClientConfig.PLANET_COMPASS);
        if (here == told) return;
        told = here;
        PacketDistributor.sendToServer(new PhoneHerePayload(here));
    }

    /** On a phone the pause menu says where you are, and a touch keeps it on the screen. */
    @SubscribeEvent
    static void menu(ScreenEvent.Init.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (!Touch.on() || mc.player == null || !(e.getScreen() instanceof PauseScreen s) || !s.showsPauseMenu()) return;
        e.addListener(Button.builder(coordsLabel(mc), b -> {
            PrimordiaClientConfig.PHONE_COORDS.set(!PrimordiaConfig.get(PrimordiaClientConfig.PHONE_COORDS));
            PrimordiaClientConfig.PHONE_COORDS.save();
            b.setMessage(coordsLabel(mc));
        }).bounds(s.width / 2 - 102, 8, 204, 20).build());
    }

    private static Component coordsLabel(Minecraft mc) {
        return Component.literal(Tidepool.tr(PrimordiaConfig.get(PrimordiaClientConfig.PHONE_COORDS) ? "compass.coords_hide" : "compass.coords_show", coords(mc)));
    }

    private static String coords(Minecraft mc) {
        return Coords.of(mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ());
    }

    /** How long the strip takes to go or to come back, milliseconds. */
    private static final double FADE = 400;
    private static float shown = 1;
    private static long last;

    /** Nobody looks for the way in the middle of an apex's arena: the strip goes while its bar is up there, and comes back after. */
    private static float shown(Minecraft mc) {
        long now = net.minecraft.Util.getMillis();
        float by = (float) (Math.clamp(now - last, 0, 100) / FADE);
        last = now;
        boolean fight = dev.primordia.neoforge.arena.ArenaLevel.is(mc.level) && BossBars.apex();
        return shown = Math.clamp(shown + (fight ? -by : by), 0, 1);
    }

    /** One thing on the strip this frame. */
    private record Drawn(String name, double off, double far) {}

    /** Draws the strip under {@code top}; how far down it reaches, or {@code top} when there is none. */
    static int render(GuiGraphics g, Font font, Minecraft mc, int top) {
        float seen = shown(mc);
        if (seen <= 0) return top;
        g.setColor(1, 1, 1, seen);
        try {
            int bottom = drawn(g, font, mc, top);
            return top + Math.round((bottom - top) * seen); // what hangs under it slides up into its place
        } finally {
            g.setColor(1, 1, 1, 1);
        }
    }

    private static int drawn(GuiGraphics g, Font font, Minecraft mc, int top) {
        boolean phone = Touch.on();
        if (!phone) return strip(g, font, mc, top, W, false);
        if (Hud.covered(mc) || RhythmClient.active() || Deep.is(mc.level)) return top;
        // One more of the screen's own pixels to each pixel of it, so that it is larger and as sharp.
        double gui = mc.getWindow().getGuiScale();
        float k = (float) ((gui + 1) / gui);
        g.pose().pushPose();
        g.pose().scale(k, k, 1);
        try {
            int under = (int) Math.ceil(top / k), bottom = strip(g, font, mc, under, PHONE_W, true);
            return bottom == under ? top : (int) Math.ceil(bottom * k);
        } finally {
            g.pose().popPose();
        }
    }

    private static int strip(GuiGraphics g, Font font, Minecraft mc, int top, int wide, boolean phone) {
        List<SideLineClient.Felt> felt = SideLineClient.felt(mc);
        boolean walks = on && mc.level == level;
        if (!phone && !walks && felt == null || mc.player.getVehicle() instanceof ShipEntity || !PrimordiaConfig.get(PrimordiaClientConfig.PLANET_COMPASS)) return top;
        float part = mc.getTimer().getGameTimeDeltaPartialTick(false);
        double px = net.minecraft.util.Mth.lerp(part, mc.player.xo, mc.player.getX()), pz = net.minecraft.util.Mth.lerp(part, mc.player.zo, mc.player.getZ());
        float yaw = mc.player.getViewYRot(part);
        int mid = phone ? Math.round(g.guiWidth() / g.pose().last().pose().m00() / 2) : g.guiWidth() / 2, x0 = mid - wide / 2, y = Math.max(2, top + 2);
        // A strip that thins out toward its ends, so it reads as part of a round and not as a bar.
        for (int i = 0; i < 6; i++) g.fill(x0 + i * 5, y, x0 + wide - i * 5, y + H, 0x1C070D10);
        g.fill(x0 + 15, y + H, x0 + wide - 15, y + H + 1, 0x60000000 | Tidepool.GILT & 0xFFFFFF);
        for (int deg = 0; deg < 360; deg += 15) {
            double off = Bearings.wrap(deg - yaw);
            if (!Bearings.shown(off)) continue;
            int x = mid + Bearings.at(off, wide), a = alpha(off);
            if (deg % 90 == 0) {
                String s = Tidepool.tr("compass." + POINTS[deg / 90]);
                g.drawString(font, s, x - font.width(s) / 2, y + 3, a << 24 | 0xE6F4EF, true);
            } else g.fill(x, y + (deg % 45 == 0 ? 8 : 10), x + 1, y + H, a / 2 << 24 | 0xB8C4C0);
        }
        Drawn named = null, goal = null;
        if (felt != null) for (SideLineClient.Felt f : felt)
            named = nearer(named, put(g, mid, y, wide, f.school() ? "compass_school" : "compass_big", Tidepool.tr(f.school() ? "compass.school" : "compass.big"), f.at().x - px, f.at().z - pz, yaw, false));
        if (walks) for (Mark kind : Mark.values()) for (PlanetCompass.Entry e : entries) if (e.mark() == kind.ordinal()) {
            // The ship is always on the strip, at its end when it is behind you: the way back is never lost.
            Drawn d = put(g, mid, y, wide, "compass_" + kind.id, kind == Mark.HOME || kind == Mark.GOAL && !e.name().isEmpty() ? StringUtils.capitalize(e.name()) : kind == Mark.WRECK ? Tidepool.tr("compass.wreck", e.name()) : kind == Mark.FIND ? net.minecraft.client.resources.language.I18n.get("primordia.msg.voyage.life.site." + e.name()) : Tidepool.tr("compass." + kind.id),
                    e.x() + 0.5 - px, e.z() + 0.5 - pz, yaw, kind == Mark.SHIP || phone && kind == Mark.GOAL);
            if (kind == Mark.GOAL && d != null && (goal == null || d.far() < goal.far())) goal = d;
            named = nearer(named, d);
        }
        for (TeammatesPayload.Mate m : ClientState.teammates.mates()) named = nearer(named, put(g, mid, y, wide, "compass_mate", m.name(), m.x() + 0.5 - px, m.z() + 0.5 - pz, yaw, false));
        MicroSwimmer partner = phone ? MateMark.mine(mc) : null; // the one a Spawnling called
        if (partner != null) named = nearer(named, put(g, mid, y, wide, "heart_social", Tidepool.tr("compass.partner"), partner.getX() - px, partner.getZ() - pz, yaw, true));
        if (named == null && phone) named = goal;
        if (named != null) {
            String says = Tidepool.tr("compass.far", named.name(), (int) Math.round(named.far()));
            Tidepool.centred(g, font, says, mid, y + H + 3, Tidepool.GILT, true);
        }
        if (phone && PrimordiaConfig.get(PrimordiaClientConfig.PHONE_COORDS)) {
            Tidepool.centred(g, font, coords(mc), mid, y + H + 13, 0xFFE6F4EF, true);
            return y + H + 22;
        }
        return y + H + 12; // the line under it keeps its room, so nothing jumps as you look round
    }

    private static Drawn nearer(Drawn a, Drawn b) {
        if (b == null || Math.abs(b.off()) > Bearings.NAMED) return a;
        return a == null || Math.abs(b.off()) < Math.abs(a.off()) ? b : a;
    }

    private static Drawn put(GuiGraphics g, int mid, int y, int wide, String icon, String name, double dx, double dz, float yaw, boolean always) {
        double far = Math.hypot(dx, dz);
        if (far < 3) return null; // you are there
        double off = Bearings.off(dx, dz, yaw);
        if (!Bearings.shown(off)) {
            if (!always) return null;
            off = Math.copySign(Bearings.SPAN / 2, off);
        }
        g.setColor(1, 1, 1, Math.max(always ? 0.55f : 0.2f, alpha(off) / 255f) * shown);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        Tidepool.icon(g, icon, mid + Bearings.at(off, wide) - 4, y + 2);
        g.setColor(1, 1, 1, shown);
        return new Drawn(name, off, far);
    }

    /** Fades toward the strip's ends. */
    private static int alpha(double off) {
        double t = 1 - Math.abs(off) / (Bearings.SPAN / 2);
        return (int) (Math.max(0.05, Math.min(1, t * 3)) * 255);
    }
}
