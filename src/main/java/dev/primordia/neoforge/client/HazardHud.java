package dev.primordia.neoforge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.primordia.core.voyage.Hazard;
import dev.primordia.core.voyage.HazardSense;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.client.ui.HudAnim;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * What a planet's hazard is doing to your body. Over the food bar, where Minecraft shows breath under water, is a row
 * of what the hazard takes: breath, water, inner fire, shell or sight. Beside it, for a moment when it changes, is how
 * it feels, and from halfway the seconds left. The hazard also closes in from the edge of the screen. All of it is
 * gone while nothing is happening to you. Art: tools/art/make_hazards.py.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class HazardHud {
    private HazardHud() {}

    /** How long a word stays once it has been said, and how long it takes to go. */
    private static final long SAY_MS = 3500, FADE_MS = 500;
    private static final int TEXT = 0xD8E4EE, ALARM = 0xFF8A6A, RELIEF = 0xB9E08A;

    private static double before, meter;
    private static Hazard hazard;
    private static HazardSense.Feel feel;
    private static long saidAt;

    /** The server's exposure meter for this player, 0 to 1, and the hazard filling it: once a second while it isn't empty. */
    public static void exposure(VoyagePayloads.Exposure msg) {
        Hazard now = Hazard.byId(msg.hazard()).orElse(hazard);
        before = meter;
        meter = msg.meter();
        HazardSense.Feel next = HazardSense.feel(feel, before, meter);
        if (next != feel || now != hazard) saidAt = Util.getMillis();
        feel = next;
        hazard = now;
    }

    @SubscribeEvent
    public static void left(ClientPlayerNetworkEvent.LoggingOut e) {
        before = meter = 0;
        hazard = null;
        feel = null;
    }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        /** The edge goes under the whole HUD. The row goes under Minecraft's own breath and the stamina bar, which stack over it. */
        @SubscribeEvent
        public static void layers(RegisterGuiLayersEvent e) {
            e.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "hazard_edge"), HazardHud::edge);
            e.registerBelow(VanillaGuiLayers.AIR_LEVEL, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "exposure"), HazardHud::row);
        }
    }

    /** The meter as drawn, which glides between the server's seconds; 0 when there is nothing to show. */
    private static double shown(Minecraft mc) {
        if (hazard == null || mc.player == null || mc.options.hideGui || mc.gameMode == null || !mc.gameMode.canHurtPlayer()) return 0;
        double m = HudAnim.of("exposure", meter).shown();
        return m < 0.002 ? 0 : m;
    }

    private static void edge(GuiGraphics g, DeltaTracker delta) {
        double m = shown(Minecraft.getInstance());
        if (m <= 0 || !PrimordiaConfig.get(PrimordiaClientConfig.HAZARD_EDGES)) return;
        // Each closes in at its own pace: a gasp, a shimmer, a heavy push. Ice and the dark only creep.
        double beat = switch (hazard) {
            case NO_AIR -> 0.14 * wave(2600);
            case HEAT -> 0.16 * wave(1700);
            case PRESSURE -> 0.2 * Math.pow(wave(2000), 3);
            case COLD, DARK -> 0;
        };
        double a = HazardSense.edge(m) * (1 - beat);
        if (a <= 0.01) return;
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        g.setColor(1, 1, 1, (float) a);
        int w = g.guiWidth(), h = g.guiHeight();
        g.blit(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/misc/hazard_" + hazard.id + ".png"), 0, 0, -90, 0, 0, w, h, w, h);
        g.setColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    private static double wave(long period) {
        return 0.5 - 0.5 * Math.cos(Util.getMillis() % period / (double) period * 2 * Math.PI);
    }

    private static void row(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        double m = shown(mc);
        if (m <= 0) return;
        int end = g.guiWidth() / 2 + 91, y = g.guiHeight() - mc.gui.rightHeight;
        boolean failing = feel == HazardSense.Feel.FAILING || feel == HazardSense.Feel.GONE;
        for (int i = 0; i < HazardSense.MARKS; i++) {
            HazardSense.Mark mark = HazardSense.mark(m, i);
            // Near the end the row shivers, as an empty food bar does.
            int shake = m > 0.75 && failing && (mc.player.tickCount / 3 + i * 7) % 5 == 0 ? -1 : 0;
            Tidepool.icon(g, "hazard_" + hazard.id + mark.suffix, end - 9 - i * 8, y + shake);
        }
        mc.gui.rightHeight += 10;
        if (feel == null) return;
        long age = Util.getMillis() - saidAt;
        double alpha = failing ? 1 : 1 - (age - SAY_MS) / (double) FADE_MS;
        if (alpha <= 0.05) return;
        String says = Tidepool.tr("voyage.hazard." + hazard.id + "." + feel.id);
        int left = feel == HazardSense.Feel.FAILING ? HazardSense.secondsLeft(before, meter) : -1;
        if (left > 0) says = Tidepool.tr("voyage.hazard.seconds", says, left);
        int colour = failing ? ALARM : feel == HazardSense.Feel.EASING ? RELIEF : TEXT;
        Font font = Tidepool.font();
        int x = end + 6;
        // No room beside the row, or a ship's power panel is there: over it instead.
        if (x + font.width(says) + 4 > g.guiWidth() || mc.player.getVehicle() instanceof ShipEntity) {
            x = end - font.width(says);
            y -= 10;
            mc.gui.rightHeight += 10;
        }
        // A dark strip behind, as the words may lie on snow or on the glow of the heat.
        g.fill(x - 3, y - 1, x + font.width(says) + 2, y + 10, (int) (Math.min(1, alpha) * 150) << 24 | 0x070D10);
        g.drawString(font, says, x, y + 1, (int) (Math.min(1, alpha) * 255) << 24 | colour, true);
    }

    // ---- for development screenshots (DevShots) ----------------------------------------------------------------

    /** Pretends the server sent these two seconds running. */
    static void devShow(Hazard h, double was, double now) {
        exposure(new VoyagePayloads.Exposure((float) was, h.id));
        exposure(new VoyagePayloads.Exposure((float) now, h.id));
    }
}
