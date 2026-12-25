package dev.primordia.neoforge.client;

import dev.primordia.core.galaxy.deep.Descent;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterDimensionTransitionScreenEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import java.util.function.BooleanSupplier;

/**
 * The air a ship goes through between space and a planet's sky ({@link Descent}): it thickens as the ship comes near,
 * covers the change from one world to the other in place of the game's loading screen, and clears over the new sky.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class DescentClient {
    private DescentClient() {}

    /** Air this long out of sight is forgotten, in milliseconds: the next change of world wasn't flown to. */
    private static final long FORGOTTEN = 5000;
    private static final int SKY = 0x9CC8FF;

    private static Descent.Air air = new Descent.Air(SKY, true);
    private static long seen = -FORGOTTEN, cleared = -FORGOTTEN;

    /** How thick the air is round the ship the player is in, for where it goes. */
    private static double near() {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.player != null && mc.level != null && mc.player.getVehicle() instanceof ShipEntity s)) return 0;
        double k;
        Descent.Air now;
        if (Deep.is(mc.level)) {
            Descent.Aim aim = DeepClient.aim();
            if (aim == null) return 0;
            k = Descent.down(aim, DeepClient.pace());
            now = new Descent.Air(DeepClient.look(aim.body()).air(), true);
        } else {
            if (!Deep.leaves(mc.level)) return 0;
            float part = mc.getTimer().getGameTimeDeltaPartialTick(false);
            k = Descent.up(s.getPosition(part).y, (s.getY() - s.yo) * 20);
            Vec3 c = mc.level.getSkyColor(s.position(), part);
            boolean bare = Planets.at(mc.level).filter(p -> p.hazards().contains("no_air")).isPresent();
            now = new Descent.Air(bare ? -1 : (int) (c.x * 255) << 16 | (int) (c.y * 255) << 8 | (int) (c.z * 255), false);
        }
        if (k > 0) {
            air = now;
            seen = Util.getMillis();
        }
        return k;
    }

    private static void draw(GuiGraphics g, DeltaTracker dt) {
        double k = Math.max(near(), Descent.after((Util.getMillis() - cleared) / 1000.0));
        if (k > 0) paint(g, k);
    }

    private static void paint(GuiGraphics g, double k) {
        Descent.paint(g::fill, g.guiWidth(), g.guiHeight(), k, Util.getMillis() % 1_000_000 / 1000.0, air);
    }

    /** In place of the game's own loading screen, down from the Deep and up into it. */
    private static final class Cover extends ReceivingLevelScreen {
        Cover(BooleanSupplier there, Reason why) {
            super(there, why);
            if (Util.getMillis() - seen > FORGOTTEN) air = new Descent.Air(SKY, true);
        }

        @Override
        public void render(GuiGraphics g, int x, int y, float partial) {
            paint(g, 1);
        }

        @Override
        public void onClose() {
            super.onClose();
            cleared = Util.getMillis();
        }
    }

    @SubscribeEvent
    public static void left(ClientPlayerNetworkEvent.LoggingOut e) {
        seen = cleared = Util.getMillis() - FORGOTTEN;
    }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    static final class Setup {
        @SubscribeEvent
        public static void screens(RegisterDimensionTransitionScreenEvent e) {
            e.registerIncomingEffect(Deep.KEY, Cover::new);
            e.registerOutgoingEffect(Deep.KEY, Cover::new);
        }

        @SubscribeEvent
        public static void layers(RegisterGuiLayersEvent e) {
            // Under the rest of what is on the screen, so the planet's name shows over it.
            e.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "descent"), DescentClient::draw);
        }
    }
}
