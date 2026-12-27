package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.Bearings;
import dev.primordia.core.voyage.Bearings.Mark;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.TeammatesPayload;
import dev.primordia.neoforge.voyage.PlanetCompass;
import dev.primordia.neoforge.voyage.ShipEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

import java.util.List;

/**
 * The compass strip at the top of the screen while you walk a planet (docs/small-finds.md, "The compass"): the points of
 * the compass, your ship, beacon and teammates, what you have found, and question marks for what you haven't. The one
 * you look at says what it is and how far. The server says what is on it ({@link PlanetCompass}).
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class CompassHud {
    private CompassHud() {}

    private static final int W = 180, H = 13;
    private static final String[] POINTS = {"south", "west", "north", "east"};

    private static boolean on;
    private static List<PlanetCompass.Entry> entries = List.of();
    private static Object level;

    public static void set(PlanetCompass.Payload msg) {
        on = msg.on();
        entries = msg.entries();
        level = Minecraft.getInstance().level;
    }

    @SubscribeEvent
    public static void left(ClientPlayerNetworkEvent.LoggingOut e) {
        on = false;
        entries = List.of();
        PartyScreen.forget();
        RecruitsScreen.forget();
    }

    /** One thing on the strip this frame. */
    private record Drawn(String name, double off, double far) {}

    /** Draws the strip under {@code top}; how far down it reaches, or {@code top} when there is none. */
    static int render(GuiGraphics g, Font font, Minecraft mc, int top) {
        List<SideLineClient.Felt> felt = SideLineClient.felt(mc);
        boolean walks = on && mc.level == level;
        if (!walks && felt == null || mc.player.getVehicle() instanceof ShipEntity || !PrimordiaConfig.get(PrimordiaClientConfig.PLANET_COMPASS)) return top;
        float part = mc.getTimer().getGameTimeDeltaPartialTick(false);
        double px = net.minecraft.util.Mth.lerp(part, mc.player.xo, mc.player.getX()), pz = net.minecraft.util.Mth.lerp(part, mc.player.zo, mc.player.getZ());
        float yaw = mc.player.getViewYRot(part);
        int mid = g.guiWidth() / 2, x0 = mid - W / 2, y = Math.max(2, top + 2);
        // A strip that thins out toward its ends, so it reads as part of a round and not as a bar.
        for (int i = 0; i < 6; i++) g.fill(x0 + i * 5, y, x0 + W - i * 5, y + H, 0x1C070D10);
        g.fill(x0 + 15, y + H, x0 + W - 15, y + H + 1, 0x60000000 | Tidepool.GILT & 0xFFFFFF);
        for (int deg = 0; deg < 360; deg += 15) {
            double off = Bearings.wrap(deg - yaw);
            if (!Bearings.shown(off)) continue;
            int x = mid + Bearings.at(off, W), a = alpha(off);
            if (deg % 90 == 0) {
                String s = Tidepool.tr("compass." + POINTS[deg / 90]);
                g.drawString(font, s, x - font.width(s) / 2, y + 3, a << 24 | 0xE6F4EF, true);
            } else g.fill(x, y + (deg % 45 == 0 ? 8 : 10), x + 1, y + H, a / 2 << 24 | 0xB8C4C0);
        }
        Drawn named = null;
        if (felt != null) for (SideLineClient.Felt f : felt)
            named = nearer(named, put(g, mid, y, f.school() ? "compass_school" : "compass_big", Tidepool.tr(f.school() ? "compass.school" : "compass.big"), f.at().x - px, f.at().z - pz, yaw, false));
        if (walks) for (Mark kind : Mark.values()) for (PlanetCompass.Entry e : entries) if (e.mark() == kind.ordinal()) {
            // The ship is always on the strip, at its end when it is behind you: the way back is never lost.
            Drawn d = put(g, mid, y, "compass_" + kind.id, kind == Mark.WRECK ? Tidepool.tr("compass.wreck", e.name()) : kind == Mark.FIND ? net.minecraft.client.resources.language.I18n.get("primordia.msg.voyage.life.site." + e.name()) : Tidepool.tr("compass." + kind.id),
                    e.x() + 0.5 - px, e.z() + 0.5 - pz, yaw, kind == Mark.SHIP);
            named = nearer(named, d);
        }
        for (TeammatesPayload.Mate m : ClientState.teammates.mates()) named = nearer(named, put(g, mid, y, "compass_mate", m.name(), m.x() + 0.5 - px, m.z() + 0.5 - pz, yaw, false));
        if (named != null) {
            String says = Tidepool.tr("compass.far", named.name(), (int) Math.round(named.far()));
            Tidepool.centred(g, font, says, mid, y + H + 3, Tidepool.GILT, true);
        }
        return y + H + 12; // the line under it keeps its room, so nothing jumps as you look round
    }

    private static Drawn nearer(Drawn a, Drawn b) {
        if (b == null || Math.abs(b.off()) > Bearings.NAMED) return a;
        return a == null || Math.abs(b.off()) < Math.abs(a.off()) ? b : a;
    }

    private static Drawn put(GuiGraphics g, int mid, int y, String icon, String name, double dx, double dz, float yaw, boolean always) {
        double far = Math.hypot(dx, dz);
        if (far < 3) return null; // you are there
        double off = Bearings.off(dx, dz, yaw);
        if (!Bearings.shown(off)) {
            if (!always) return null;
            off = Math.copySign(Bearings.SPAN / 2, off);
        }
        g.setColor(1, 1, 1, Math.max(always ? 0.55f : 0.2f, alpha(off) / 255f));
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        Tidepool.icon(g, icon, mid + Bearings.at(off, W) - 4, y + 2);
        g.setColor(1, 1, 1, 1);
        return new Drawn(name, off, far);
    }

    /** Fades toward the strip's ends. */
    private static int alpha(double off) {
        double t = 1 - Math.abs(off) / (Bearings.SPAN / 2);
        return (int) (Math.max(0.05, Math.min(1, t * 3)) * 255);
    }
}
