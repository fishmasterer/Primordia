package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.WardPlan;
import dev.primordia.neoforge.civ.CivTests;
import dev.primordia.neoforge.civ.Planner;
import dev.primordia.neoforge.civ.Towns;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * {@code -Pshots=town_plan}: the planner's map mode over the town that the test menu's Town planner makes, at 427 by 240, then at 320 by 240, large,
 * and with a view distance too short for it. {@link PlannerShots} has the drawn map. Development only.
 */
final class TownPlanShots {
    private TownPlanShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final int FROM = 700, STEP = 30;

    /** One picture: its name, and what to do {@link #STEP} ticks before it. */
    private record Shot(String name, Consumer<Minecraft> act) {}

    private static final List<Shot> ALL = List.of(
            new Shot("town", mc -> TownPlanShots.open(mc)),
            new Shot("point", on(s -> s.point(TownBuilding.TEMPLE))),
            new Shot("house", on(s -> { s.show(0, TownBuilding.HOUSE); s.point(null); })),
            new Shot("ordered", on(s -> { s.pointer = new int[]{175, 85}; s.press(0, 0, 0); })),
            new Shot("menu-by-click", on(s -> { s.show(0, null); s.point(TownBuilding.TEMPLE); s.press(0, 0, 0); })),
            new Shot("dropped-and-dragged", on(s -> { s.press(1, 0, 0); s.pointer = new int[]{100, 150}; s.press(0, 60, 20); s.press(1, 80, 0); })),
            new Shot("menu", on(s -> { s.pointer = new int[]{5, 200}; s.showBuilding(TownBuilding.MARKET); })),
            new Shot("draft", on(s -> { s.showDraft(TownBuilding.WORKS); s.point(null); })),
            new Shot("wards", on(s -> { s.showWards(WardPlan.Purpose.HOMES, new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 2, 2)); s.point(null); })),
            new Shot("near", on(s -> { s.show(0, null); PlannerView.zoom(6); PlannerView.turn(60); s.point(TownBuilding.MARKET); })),
            new Shot("small", mc -> { size(mc, 960, 720, 3); at(mc, s -> s.point(TownBuilding.HOUSE)); }),
            new Shot("large", mc -> { size(mc, 1600, 900, 2); at(mc, s -> s.show(0, TownBuilding.GARDEN)); }),
            new Shot("short-sight", mc -> { mc.setScreen(null); mc.options.renderDistance().set(4); size(mc, 1280, 720, 3); open(mc); }));

    private static Consumer<Minecraft> on(Consumer<PlannerScreen> act) {
        return mc -> at(mc, act);
    }

    private static void at(Minecraft mc, Consumer<PlannerScreen> act) {
        if (mc.screen instanceof PlannerScreen s) act.accept(s);
        else LOG.warn("Shots: no planner, but {}", mc.screen);
    }

    /** Runs the scene; true once it is over. */
    static boolean run(Minecraft mc, int tick) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) return false;
        mc.getToasts().clear();
        if (tick == 20) {
            mc.options.renderDistance().set(12);
            size(mc, 1280, 720, 3);
            server(mc, p -> LOG.info("Shots: {}", CivTests.setUp(p, "planner")));
        }
        if (tick == 180) {
            mc.player.connection.sendCommand("weather clear");
            mc.player.connection.sendCommand("time set 4000");
        }
        List<TownBuilding> more = List.of(TownBuilding.WORKS, TownBuilding.HOUSE, TownBuilding.FOUNTAIN, TownBuilding.HOUSE, TownBuilding.BARRACKS, TownBuilding.GARDEN, TownBuilding.HOUSE, TownBuilding.GRANARY, TownBuilding.TEMPLE);
        if (tick >= 200 && (tick - 200) / 40 < more.size()) {
            if (tick % 40 == 0) server(mc, p -> CivShotsWorld.build(p, more.get((tick - 200) / 40)));
            if (tick % 40 == 20) mc.player.connection.sendCommand("primordia finish");
        }
        if (tick == FROM - 100) server(mc, TownPlanShots::pencil);
        int n = (tick - FROM) / STEP;
        if (tick < FROM || (tick - FROM) % STEP != 0) return false;
        if (n > 0 && n <= ALL.size()) DevShots.shot(mc, "plan-" + String.format("%02d-", n) + ALL.get(n - 1).name());
        if (n < ALL.size()) ALL.get(n).act().accept(mc);
        return n > ALL.size();
    }

    /** A draft on a few free plots, and a few painted wards. */
    private static void pencil(ServerPlayer p) {
        var h = Towns.ledBy(p).orElseThrow().hall();
        BlockPos hall = new BlockPos(h.x(), h.y(), h.z());
        p.teleportTo(p.serverLevel(), h.x() + 0.5, h.y(), h.z() + 2.5, 180, 0);
        int n = 0;
        for (CityPlan.Plot q : CityPlan.plots(4)) {
            String at = q.quarter().name() + " " + q.ex() + " " + q.ez();
            if (WardPlan.key(q).filter(q::equals).isPresent()) Planner.act(p, hall, "", "ward", "paint " + WardPlan.Purpose.values()[n++ % 6].id + " mine " + at);
            else if (q.ex() == q.ez()) Planner.act(p, hall, "", "draft", "add " + (n % 2 == 0 ? "house" : "garden") + " " + at);
        }
        p.server.execute(() -> Minecraft.getInstance().execute(() -> Minecraft.getInstance().setScreen(null)));
    }

    private static void size(Minecraft mc, int w, int h, int scale) {
        mc.getWindow().setWindowed(w, h);
        mc.options.guiScale().set(scale);
        mc.resizeDisplay();
    }

    private static void open(Minecraft mc) {
        server(mc, p -> {
            var h = Towns.ledBy(p).orElseThrow().hall();
            Planner.open(p, new BlockPos(h.x(), h.y(), h.z()));
        });
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> act) {
        MinecraftServer server = mc.getSingleplayerServer();
        UUID me = mc.player.getUUID();
        server.execute(() -> {
            try {
                act.accept(server.getPlayerList().getPlayer(me));
            } catch (RuntimeException e) {
                LOG.error("Shots: the server's part failed", e);
            }
        });
    }
}
