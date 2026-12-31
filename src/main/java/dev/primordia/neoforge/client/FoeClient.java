package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.fight.AimRules;
import dev.primordia.core.voyage.fight.FoeState;
import dev.primordia.core.voyage.ship.PowerSystem;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipTools;
import dev.primordia.neoforge.voyage.VoyagePayloads.Foe;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import java.util.List;

/**
 * The ship your crew fights ({@link Foe}): brackets round it, a cross and a sound for each hit, and over the power panel its
 * shield, its hull, its systems and what to do next. The server tells of it while it is marked, so when it goes quiet the
 * fight is over.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class FoeClient {
    private FoeClient() {}

    private static final int WIDE = 132, INK = 0xB0081420, LINE = 0xFF2A4666, TEXT = 0xFFE4EEF8, DIM = 0xFF8AA4BC, SHIELD = 0xFF6AD8F8, HULL = 0xFFF08A5A,
            GOLD = 0xFFF2C14E, EMPTY = 0xFF24435A, OUT = 0xFFE05A4A;
    /** How long after the last word of it the panel stays, and a hit's cross, in milliseconds. */
    private static final long STAYS = 2500, CROSS = 450;
    /** The top of the power panel at its tallest, over the bottom of the screen: this one sits on it. */
    private static final int FLOOR = 118;

    private static Foe foe;
    private static ShipEntity ship;
    private static String name = "";
    private static long toldAt = -STAYS, hitAt = -CROSS;
    private static int hit;
    private static boolean down;

    static {
        ShipTools.clientFoe = s -> s == ship && live() && !down && FoeState.of(foe.state()).ordinal() < FoeState.STRUCK.ordinal();
    }

    /** Whether the panel is up. */
    static boolean live() {
        return foe != null && Util.getMillis() - toldAt < STAYS;
    }

    public static void told(Foe msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        long now = Util.getMillis();
        if (foe == null || msg.ship() != foe.ship()) {
            ship = null;
            name = "";
        }
        foe = msg;
        toldAt = now;
        down = msg.event() == Foe.DOWN;
        if (mc.level.getEntity(msg.ship()) instanceof ShipEntity s) {
            ship = s;
            name = s.getDisplayName().getString();
        }
        if (msg.event() == Foe.NOTHING) return;
        hit = msg.event();
        hitAt = now;
        var sound = switch (hit) {
            case Foe.SHIELD_BROKE -> SimpleSoundInstance.forUI(SoundEvents.SHIELD_BREAK, 0.8f, 0.7f);
            case Foe.SYSTEM -> SimpleSoundInstance.forUI(PrimordiaSounds.MARK_OUT.get(), 1, 0.5f);
            default -> SimpleSoundInstance.forUI(PrimordiaSounds.MARK_HIT.get(), hit == Foe.SHIELD ? 1.5f : hit == Foe.DOWN ? 0.75f : 1, 0.5f);
        };
        mc.getSoundManager().play(sound);
    }

    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent e) {
        e.registerAbove(VanillaGuiLayers.HOTBAR, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_foe"), FoeClient::hud);
    }

    private static void hud(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.options.hideGui || !(mc.player.getVehicle() instanceof ShipEntity mine)) return;
        long since = Util.getMillis() - hitAt;
        if (since < CROSS) {
            double[] at = HelmClient.aimedAt(g);
            cross(g, (int) Math.round(at[0]), (int) Math.round(at[1]), 5 + (int) (since / 90), (int) (255 * (1 - since / (double) CROSS)) << 24 | colour(hit) & 0xFFFFFF);
        }
        if (!live()) return;
        FoeState state = FoeState.of(foe.state());
        boolean there = ship != null && !ship.isRemoved() && ship.level() == mc.level;
        double far = there ? ship.distanceToHull(mc.player.getEyePosition()) : 0;
        if (there && !down) {
            float partial = dt.getGameTimeDeltaPartialTick(true);
            Vec3 middle = ship.getPosition(partial).add(0, ship.getBbHeight() / 2, 0);
            brackets(g, middle.subtract(mc.gameRenderer.getMainCamera().getPosition()), Math.max(ship.getBbHeight(), ship.model().frame().hw() + ship.model().frame().hl()) * 0.6,
                    foe.shield() > 0 ? SHIELD : HULL);
        }
        AimRules.Aim aim = AimRules.Aim.values()[Math.floorMod(foe.aim(), AimRules.Aim.values().length)];
        double range = BeltClient.range(mine);
        boolean near = far <= range;
        String advice = down ? Tidepool.tr("voyage.foe.down") : !there ? Tidepool.tr(state == FoeState.RUNNING ? "voyage.foe.jumped" : "voyage.foe.gone")
                : Tidepool.tr("voyage.foe." + state.advice(foe.shield() > 0, foe.canDisable(), aim, near), ShipPowerClient.MARK.getTranslatedKeyMessage().getString(),
                        mc.options.keyUse.getTranslatedKeyMessage().getString());
        int[] pips = new int[PowerSystem.values().length], out = pips.clone();
        if (there) for (PowerSystem s : PowerSystem.values()) {
            pips[s.ordinal()] = ship.power().of(s);
            out[s.ordinal()] = ship.knocked(s);
        }
        draw(g, name, there && !down ? Tidepool.tr("voyage.foe.far", (int) Math.round(far)) : "", near, down ? 0 : foe.shield(), foe.shieldMax(),
                there && !down ? ship.getHealth() : 0, there ? ship.getMaxHealth() : 1, pips, out, foe.canDisable() ? aim : AimRules.Aim.HULL, foe.canDisable(), foe.strain(), advice);
    }

    /** The panel: a name and how far off, a bar each for the shield and the hull, the systems that can be aimed at, and the advice. */
    static void draw(GuiGraphics g, String name, String far, boolean near, float shield, float shieldMax, float hull, float hullMax,
                     int[] pips, int[] out, AimRules.Aim aim, boolean systems, float strain, String advice) {
        Font font = Tidepool.font();
        List<FormattedCharSequence> says = font.split(net.minecraft.network.chat.Component.literal(advice), WIDE - 8);
        int high = 15 + (shieldMax > 0 ? 15 : 0) + 15 + (systems ? 18 : 0) + says.size() * 10 + 3, x = g.guiWidth() - WIDE - 4, y = Math.max(4, g.guiHeight() - FLOOR - high);
        g.fill(x, y, x + WIDE, y + high, INK);
        g.renderOutline(x, y, WIDE, high, LINE);
        g.drawString(font, Tidepool.fit(font, name, WIDE - 14 - font.width(far)), x + 4, y + 4, TEXT, true);
        g.drawString(font, far, x + WIDE - 4 - font.width(far), y + 4, near ? DIM : OUT, true);
        int at = y + 15;
        if (shieldMax > 0) {
            bar(g, font, "voyage.foe.bar_shield", x, at, shield, shieldMax, SHIELD);
            at += 15;
        }
        bar(g, font, "voyage.foe.bar_hull", x, at, hull, hullMax, HULL);
        at += 15;
        if (systems) {
            AimRules.Aim[] aims = {AimRules.Aim.ENGINES, AimRules.Aim.WEAPONS, AimRules.Aim.SHIELD, AimRules.Aim.DRIVE};
            int column = (WIDE - 8) / aims.length;
            for (int i = 0; i < aims.length; i++) {
                PowerSystem s = aims[i].system().orElseThrow();
                int cx = x + 4 + i * column, n = pips[s.ordinal()], lost = Math.min(n, out[s.ordinal()]), w = Math.max(2, Math.min(5, (column - 4) / Math.max(1, n)));
                boolean on = aims[i] == aim;
                g.drawString(font, Tidepool.tr("voyage.power." + s.id()), cx + 1, at, on ? GOLD : lost >= n && n > 0 ? OUT : TEXT, true);
                for (int k = 0; k < n; k++) g.fill(cx + 1 + k * w, at + 10, cx + k * w + w, at + 13, k >= n - lost ? OUT : GOLD);
                // The engines wear out a pip at a time: the next one to go shows how far it is.
                if (s == PowerSystem.ENGINES && lost < n && strain > 0) {
                    int right = cx + (n - lost) * w;
                    g.fill(right - Math.max(1, Math.round((w - 1) * Math.min(1, strain))), at + 10, right, at + 13, OUT);
                }
                if (on) g.renderOutline(cx - 1, at - 2, column - 1, 17, GOLD);
            }
            at += 18;
        }
        for (FormattedCharSequence line : says) {
            g.drawString(font, line, x + 4, at, TEXT, true);
            at += 10;
        }
    }

    private static void bar(GuiGraphics g, Font font, String key, int x, int y, float has, float most, int colour) {
        // Rounded up: what is left of a hull is never shown as none.
        g.drawString(font, Tidepool.tr(key), x + 4, y, DIM, true);
        String n = (int) Math.ceil(has) + "/" + (int) Math.ceil(most);
        g.drawString(font, n, x + WIDE - 4 - font.width(n), y, TEXT, true);
        g.fill(x + 4, y + 9, x + WIDE - 4, y + 12, EMPTY);
        g.fill(x + 4, y + 9, x + 4 + (int) Math.ceil((WIDE - 8) * Math.max(0, Math.min(1, has / Math.max(0.01f, most)))), y + 12, colour);
    }

    private static int colour(int event) {
        return switch (event) {
            case Foe.SHIELD, Foe.SHIELD_BROKE -> SHIELD;
            case Foe.SYSTEM -> GOLD;
            case Foe.DOWN -> OUT;
            default -> 0xFFFFFFFF;
        };
    }

    /** Four short slanting strokes round where the shots go. */
    private static void cross(GuiGraphics g, int x, int y, int gap, int argb) {
        if (argb >>> 24 < 8) return;
        for (int i = 0; i < 5; i++) for (int k = 0; k < 4; k++) {
            int px = x + ((k & 1) * 2 - 1) * (gap + i), py = y + ((k >> 1) * 2 - 1) * (gap + i);
            g.fill(px, py, px + 1, py + 1, argb);
        }
    }

    /** Corners round the ship, or an arrow at the side of the view it is off. */
    private static void brackets(GuiGraphics g, Vec3 off, double size, int colour) {
        double[] at = HelmClient.onScreen(g, off);
        if (at == null) {
            double[] way = HelmClient.wayTo(off);
            int x = g.guiWidth() / 2 + (int) (way[0] * 70), y = g.guiHeight() / 2 + (int) (way[1] * 70);
            g.fill(x - 3, y - 3, x + 4, y + 4, INK);
            g.fill(x - 2, y - 2, x + 3, y + 3, colour);
            g.fill(x + (int) (way[0] * 6) - 1, y + (int) (way[1] * 6) - 1, x + (int) (way[0] * 6) + 2, y + (int) (way[1] * 6) + 2, colour);
            return;
        }
        int r = (int) Math.max(8, Math.min(60, size * HelmClient.scale(g, off))), x = (int) Math.round(at[0]), y = (int) Math.round(at[1]), arm = Math.max(3, r / 3);
        for (int k = 0; k < 4; k++) {
            int sx = (k & 1) * 2 - 1, sy = (k >> 1) * 2 - 1, cx = x + sx * r, cy = y + sy * r;
            g.fill(Math.min(cx, cx - sx * arm), cy, Math.max(cx, cx - sx * arm) + 1, cy + 1, colour);
            g.fill(cx, Math.min(cy, cy - sy * arm), cx + 1, Math.max(cy, cy - sy * arm) + 1, colour);
        }
    }
}
