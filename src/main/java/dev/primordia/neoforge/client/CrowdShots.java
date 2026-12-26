package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.species.SpeciesRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

import java.util.List;
import java.util.UUID;

/** {@code -Pshots=crowd}: a full rival city on flat land and its 80 citizens: from above, on an avenue, at the square, by a ward, at dusk. */
final class CrowdShots {
    private CrowdShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final UUID CITY = UUID.fromString("00000000-0000-4000-8000-0000000c0d1e");
    /** Where to stand and look, as offsets from the bell stone, the time of day, and the picture's name. */
    private record View(double x, double y, double z, double tx, double ty, double tz, int time, String name) {}

    private static final List<View> VIEWS = List.of(new View(0, 46, 44, 0, 0, 2, 2500, "crowd-1-above"), new View(0, 3, 33, 0, 1, 0, 3500, "crowd-2-avenue"),
            new View(9, 4, 9, -4, 1, -4, 4500, "crowd-3-square"), new View(-19, 3, 19, 6, 1, 20, 6000, "crowd-4-street"),
            new View(19, 12, 19, 32, 1, -8, 8000, "crowd-5-wards"), new View(0, 46, 44, 0, 0, 2, 11600, "crowd-6-dusk"));
    private static final int SETTLE = 700, EACH = 260;

    static void tick(Minecraft mc, int tick) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        if (tick == 20) { mc.options.renderDistance().set(8); mc.options.hideGui = true; }
        server.execute(() -> run(server.getPlayerList().getPlayer(mc.player.getUUID()), tick));
        int n = (tick - SETTLE) / EACH;
        if (tick < SETTLE) return;
        if (n >= VIEWS.size()) { mc.stop(); return; }
        if ((tick - SETTLE) % EACH == EACH - 5) {
            LOG.info("Shots: {} at {} frames a second", VIEWS.get(n).name, mc.getFps());
            Screenshot.grab(mc.gameDirectory, VIEWS.get(n).name + ".png", mc.getMainRenderTarget(), m -> {});
        }
    }

    private static void run(ServerPlayer p, int tick) {
        if (p == null) return;
        ServerLevel level = p.serverLevel();
        var data = RivalCityData.get(p.server);
        if (tick == 30) {
            var body = Presets.ALL.get("hexapod").apply(UUID.randomUUID());
            SpeciesRegistry.get(p.server).ensureWild(body, body.name());
            var s = RivalCityRules.start(4);
            data.put(new RivalCity(CITY, "Crowdholm", body.id(), 0, RivalTrait.MERCHANT, level.dimension().location().toString(), p.getBlockX(), RivalCity.UNPLACED, p.getBlockZ(),
                    4, 4, s.citizens(), s.buildings(), s.stock(), 0, 0, 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false));
        }
        var c = data.get(CITY).orElse(null);
        if (c == null) return;
        if (tick < SETTLE) {
            if (tick % 20 != 0 || tick < 60) return;
            if (!c.placed()) RivalCityWorld.lay(level, c, 9);
            else if (RivalCityWorld.builtSize(data.shown(CITY)).isEmpty()) RivalCityWorld.grow(level, c);
            CivShotsWorld.view(p, c.x(), c.y() + 40, c.z() + 40, c.x(), c.y(), c.z());
            level.setDayTime(2000);
            return;
        }
        int n = (tick - SETTLE) / EACH;
        if (n >= VIEWS.size()) return;
        View v = VIEWS.get(n);
        level.setDayTime(v.time + (tick - SETTLE) % EACH);
        if ((tick - SETTLE) % EACH == 0) {
            CivShotsWorld.view(p, c.x() + 0.5 + v.x, c.y() + 1 + v.y, c.z() + 0.5 + v.z, c.x() + 0.5 + v.tx, c.y() + 1 + v.ty, c.z() + 0.5 + v.tz);
            LOG.info("Shots: {} citizens out", RivalCityWorld.citizens(p.server, CITY).size());
        }
    }
}
