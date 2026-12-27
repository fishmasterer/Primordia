package dev.primordia.neoforge.client;

import dev.primordia.neoforge.civ.rival.Atlas;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.WarMaps;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.function.Consumer;

/**
 * {@code -Pshots=atlas}: a town founded in fresh, natural land, a walk to three of its rival cities, one of them won, and
 * then the Atlas: as it opens, dragged and zoomed with the game's own mouse input, beside a city, in the smallest window,
 * with its wars, and from as far off as it goes.
 */
final class AtlasShots {
    private AtlasShots() {}

    /** One client tick; the walk visits a spot every {@link #STAY} ticks so the land round it loads and is read. */
    static final int STAY = 60, LEGS = 24;
    private static int tick = -1;

    static void tick(Minecraft mc) {
        tick++;
        int walked = 260 + STAY * LEGS;
        if (tick == 20) {
            mc.getWindow().setWindowed(1280, 720);
            mc.options.guiScale().set(3);
            mc.options.renderDistance().set(8);
            mc.resizeDisplay();
            mc.player.connection.sendCommand("primordia test stage civilization");
        }
        if (tick == 200) server(mc, p -> RivalCities.townOf(p.server, p.getUUID()).ifPresent(t -> RivalCities.ensureRing(p.server, t)));
        if (tick >= 260 && tick < walked && (tick - 260) % STAY == 0) {
            int leg = (tick - 260) / STAY;
            server(mc, p -> walk(p, leg));
        }
        if (tick == walked) server(mc, AtlasShots::win);
        if (tick == walked + 20) server(mc, Atlas::open);
        if (tick > walked + 20 && !(mc.screen instanceof AtlasScreen)) {
            if (tick > walked + 200) mc.stop();
            return;
        }
        int t = tick - walked;
        if (t < 100) return;
        AtlasScreen s = (AtlasScreen) mc.screen;
        double x = s.width / 2.0, y = s.height / 2.0;
        switch (t) {
            case 100 -> DevShots.shot(mc, "atlas-1-open");
            case 105 -> { for (int i = 0; i < 4; i++) s.mouseScrolled(x, y, 0, 1); }
            case 125 -> {
                s.mouseClicked(x, y, 0);
                s.mouseDragged(x - 40, y - 20, 0, -40, -20);
                s.mouseReleased(x - 40, y - 20, 0);
            }
            case 170 -> DevShots.shot(mc, "atlas-2-closer");
            case 175 -> s.show(true);
            case 250 -> DevShots.shot(mc, "atlas-3-beside");
            case 255 -> small(mc, true);
            case 290 -> DevShots.shot(mc, "atlas-4-beside-small");
            case 295 -> s.show(false);
            case 340 -> DevShots.shot(mc, "atlas-5-small");
            case 345 -> small(mc, false);
            case 350 -> server(mc, p -> {
                WarMaps.pin(p, p.getBlockX() + 150, p.getBlockZ() - 120, "Siege here at dusk");
                Atlas.open(p, true);
            });
            case 420 -> DevShots.shot(mc, "atlas-6-war");
            case 425 -> { for (int i = 0; i < 12; i++) s.mouseScrolled(x, y, 0, -1); }
            case 500 -> DevShots.shot(mc, "atlas-7-far");
            case 505 -> {
                org.slf4j.LoggerFactory.getLogger("Primordia").info("Shots: the Atlas at {} frames a second", mc.getFps());
                mc.stop();
            }
            default -> {}
        }
    }

    /** The smallest window there is, and back. */
    private static void small(Minecraft mc, boolean on) {
        mc.getWindow().setWindowed(on ? 640 : 1280, on ? 480 : 720);
        mc.options.guiScale().set(on ? 2 : 3);
        mc.resizeDisplay();
    }

    /** Eight steps out to each of the first three cities. */
    private static void walk(ServerPlayer p, int leg) {
        var town = RivalCities.townOf(p.server, p.getUUID()).orElseThrow();
        var data = RivalCityData.get(p.server);
        var city = data.get(data.atlas(town.id()).get(leg / 8)).orElseThrow();
        double t = (leg % 8 + 1) / 8.0;
        int x = (int) (town.hall().x() + (city.x() - town.hall().x()) * t), z = (int) (town.hall().z() + (city.z() - town.hall().z()) * t);
        p.serverLevel().getChunk(x >> 4, z >> 4);
        p.teleportTo(x + 0.5, p.serverLevel().getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + 20, z + 0.5);
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
        RivalCities.meet(p);
    }

    private static void win(ServerPlayer p) {
        var town = RivalCities.townOf(p.server, p.getUUID()).orElseThrow();
        var data = RivalCityData.get(p.server);
        var first = data.atlas(town.id()).get(0);
        data.put(data.standing(first, town.id(), 0).won(new dev.primordia.core.civ.rival.CityStanding.Held(
                dev.primordia.core.civ.rival.HeldKind.PARTNER, 0, false, true), 70));
        p.teleportTo(town.hall().x() + 60.5, p.serverLevel().getHeight(Heightmap.Types.MOTION_BLOCKING, town.hall().x() + 60, town.hall().z()) + 5, town.hall().z() + 0.5);
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> act) {
        var server = mc.getSingleplayerServer();
        var me = mc.player.getUUID();
        server.execute(() -> act.accept(server.getPlayerList().getPlayer(me)));
    }
}
