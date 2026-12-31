package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.sheet.SheetRow.Kind;
import dev.primordia.neoforge.civ.HallDoors;
import dev.primordia.neoforge.civ.TownHallBlockEntity;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.TownSheets;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * {@code -Pshots=town_sheet}: the town sheet of the town {@link PeopleShots} founds, everything it can show, the sheets of a city it
 * holds and of one it has only seen, the fund's card and the pages it leads to, at 427 by 240, then the sheet again at 320 by 240 and large. Development only.
 */
final class TownSheetShots {
    private TownSheetShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final int FROM = 400, STEP = 25;
    /** What the numbers hang over, built before the pictures are taken. */
    private static final List<dev.primordia.core.civ.TownBuilding> BUILT = List.of(dev.primordia.core.civ.TownBuilding.HOUSE, dev.primordia.core.civ.TownBuilding.GRANARY, dev.primordia.core.civ.TownBuilding.WATCHTOWER, dev.primordia.core.civ.TownBuilding.BARRACKS, dev.primordia.core.civ.TownBuilding.WORKS, dev.primordia.core.civ.TownBuilding.WORKSHOP);
    /** Whether the server has done what the last picture asked for, and for how many ticks it hadn't: the pictures wait for one that is behind. */
    private static boolean answered = true;
    private static int late;

    /** One picture: its name, and what to do {@link #STEP} ticks before it. */
    private record Shot(String name, Consumer<Minecraft> act) {}

    private static final List<Shot> ALL = List.of(
            new Shot("needs", TownSheetShots::open),
            new Shot("spice", mc -> TownSheetScreen.show("step:SPICE")),
            new Shot("income", mc -> TownSheetScreen.show("step:INCOME")),
            new Shot("build", mc -> TownSheetScreen.show("step:BUILD")),
            new Shot("cities", mc -> TownSheetScreen.show("step:CITIES")),
            new Shot("people", mc -> TownSheetScreen.show(Kind.PEOPLE.name())),
            new Shot("food", mc -> TownSheetScreen.show(Kind.FOOD.name())),
            new Shot("loyalty", mc -> TownSheetScreen.show(Kind.LOYALTY.name())),
            new Shot("security", mc -> TownSheetScreen.show(Kind.SECURITY.name())),
            new Shot("militia", mc -> TownSheetScreen.show(Kind.MILITIA.name())),
            new Shot("day", mc -> TownSheetScreen.show("money")),
            new Shot("town", mc -> TownSheetScreen.show("town")),
            new Shot("work", mc -> TownSheetScreen.show("work")),
            new Shot("rename", mc -> TownSheetScreen.show("rename")),
            new Shot("reshape", mc -> TownSheetScreen.show("reshape")),
            new Shot("governor-pick", mc -> { open(mc); TownSheetScreen.show("governor"); after(mc, () -> choose(mc)); }),
            new Shot("governor", TownSheetShots::choose),
            new Shot("held", mc -> city(mc, 0)),
            new Shot("held-loyalty", mc -> TownSheetScreen.show(Kind.LOYALTY.name())),
            new Shot("rival", mc -> city(mc, 1)),
            new Shot("fund", mc -> MoneyScreen.askFund(mc.screen)),
            new Shot("town-again", TownSheetShots::open),
            new Shot("goods", mc -> TownTabs.go(HallDoors.GOODS)),
            new Shot("goods-materials", mc -> TownGoodsScreen.show("materials")),
            new Shot("goods-fund", mc -> TownGoodsScreen.show("money")),
            new Shot("look", mc -> TownTabs.go(HallDoors.LOOK)),
            new Shot("citizens", mc -> TownTabs.go(HallDoors.CITIZENS)),
            new Shot("jobs", mc -> TownTabs.go(HallDoors.JOBS)),
            new Shot("nest", mc -> TownTabs.go(HallDoors.NEST)),
            new Shot("small-needs", mc -> { size(mc, 960, 720, 3); open(mc); }),
            new Shot("small-cities", mc -> TownSheetScreen.show("step:CITIES")),
            new Shot("small-loyalty", mc -> TownSheetScreen.show(Kind.LOYALTY.name())),
            new Shot("small-town", mc -> TownSheetScreen.show("town")),
            new Shot("small-held", mc -> city(mc, 0)),
            new Shot("small-again", TownSheetShots::open),
            new Shot("small-goods", mc -> TownTabs.go(HallDoors.GOODS)),
            new Shot("small-goods-fund", mc -> TownGoodsScreen.show("money")),
            new Shot("large-food", mc -> { size(mc, 1600, 900, 2); open(mc); TownSheetScreen.show(Kind.FOOD.name()); }),
            new Shot("large-town", mc -> TownSheetScreen.show("town")),
            new Shot("square-party", mc -> { open(mc); square(mc, dev.primordia.core.moment.SquareShow.Kind.PARTY); }),
            new Shot("square-riot", mc -> square(mc, dev.primordia.core.moment.SquareShow.Kind.RIOT)),
            new Shot("square-riot-later", mc -> { }),
            new Shot("square-coins", mc -> { square(mc, dev.primordia.core.moment.SquareShow.Kind.NONE); square(mc, dev.primordia.core.moment.SquareShow.Kind.COINS); }),
            new Shot("recap", mc -> mc.setScreen(null)), // the stage's card has waited for the screens to close
            new Shot("recap-2", mc -> { }));

    /** Runs the scene; true once it is over. */
    static boolean run(Minecraft mc, int tick) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) return false;
        mc.getToasts().clear();
        if (tick == 20) {
            size(mc, 1280, 720, 3);
            server(mc, PeopleShots::town);
        }
        if (!answered) {
            late++;
            return false;
        }
        tick -= late;
        if (tick >= 100 && (tick - 100) / 60 < BUILT.size()) {
            var kind = BUILT.get((tick - 100) / 60);
            if ((tick - 100) % 60 == 0) server(mc, p -> CivShotsWorld.build(p, kind));
            if ((tick - 100) % 60 == 30) mc.player.connection.sendCommand("primordia finish");
        }
        if (tick == FROM - 30) server(mc, TownSheetShots::cities);
        int n = (tick - FROM) / STEP;
        if (tick < FROM || (tick - FROM) % STEP != 0) return false;
        if (n > 0 && n <= ALL.size()) DevShots.shot(mc, "sheet-" + String.format("%02d-", n) + ALL.get(n - 1).name());
        if (n < ALL.size()) {
            ALL.get(n).act().accept(mc);
            answered = false;
            after(mc, () -> answered = true);
        }
        return n > ALL.size();
    }

    /** Presses the gold button: Choose a governor on the sheet, and then to let the one shown govern. */
    private static void choose(Minecraft mc) {
        mc.screen.children().stream().filter(dev.primordia.neoforge.client.ui.FinePress.class::isInstance).map(dev.primordia.neoforge.client.ui.FinePress.class::cast)
                .filter(b -> b.bone() && b.active).findFirst().ifPresentOrElse(dev.primordia.neoforge.client.ui.FinePress::onPress, () -> LOG.warn("Shots: no governor can be chosen"));
    }

    /** Once the server has answered what was asked of it before. */
    private static void after(Minecraft mc, Runnable then) {
        mc.getSingleplayerServer().execute(() -> mc.execute(() -> mc.execute(then)));
    }

    private static void size(Minecraft mc, int w, int h, int scale) {
        mc.getWindow().setWindowed(w, h);
        mc.options.guiScale().set(scale);
        mc.resizeDisplay();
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

    /** Shows what a street party and a riot put in the square, from above. */
    private static void square(Minecraft mc, dev.primordia.core.moment.SquareShow.Kind kind) {
        if (mc.screen instanceof TownSheetScreen s) dev.primordia.neoforge.client.moment.SquareScene.told(new dev.primordia.neoforge.network.SquarePayload(s.place(), kind.ordinal()));
    }

    private static void open(Minecraft mc) {
        mc.setScreen(null);
        server(mc, p -> {
            BlockPos hall = PeopleShots.hall();
            p.teleportTo(p.serverLevel(), hall.getX() + 0.5, hall.getY(), hall.getZ() + 2.5, 180, 8);
            if (p.serverLevel().getBlockEntity(hall) instanceof TownHallBlockEntity be) Towns.openScreen(p, be);
        });
    }

    /** The town holds the first city it knows of, and has seen the second. */
    private static void cities(ServerPlayer p) {
        Town t = Towns.ledBy(p).orElseThrow();
        RivalCityData data = RivalCityData.get(p.server);
        List<UUID> ring = RivalCities.ensureRing(p.server, t);
        for (int i = 0; i < 2; i++) data.put(data.standing(ring.get(i), t.id(), 0).metNow());
        data.put(data.standing(ring.get(0), t.id(), 0).withLoyalty(60).withHeld(Optional.of(new CityStanding.Held(HeldKind.KINDRED, 0, false, true))));
        // Two heroes, who know how to govern.
        int heroes = 0;
        for (var c : p.serverLevel().getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, p.getBoundingBox().inflate(48))) if (heroes < 2 && dev.primordia.neoforge.civ.hero.Heroes.name(p, c)) heroes++;
        for (var h : dev.primordia.neoforge.civ.hero.Heroes.owned(p.server, p.getUUID()))
            dev.primordia.neoforge.civ.hero.Heroes.forTestsPut(p.server, h.withSkill(dev.primordia.core.skill.Skill.PROVIDING, 300));
        TownSavedData.get(p.server).tickOnlineDay(t.id());
        // As if they came to know it four days ago: what a visit tells is forgotten.
        for (int i = 0; i < 4; i++) TownSavedData.get(p.server).tickOnlineDay(t.id());
    }

    private static void city(Minecraft mc, int n) {
        server(mc, p -> {
            Town t = Towns.ledBy(p).orElseThrow();
            RivalCity c = RivalCityData.get(p.server).get(RivalCities.ensureRing(p.server, t).get(n)).orElseThrow();
            BlockPos hall = PeopleShots.hall();
            if (n == 0) Towns.action(p, hall, dev.primordia.neoforge.network.TownHallActionPayload.SHEET, c.id().toString());
            else TownSheets.openCity(p, t, c.id().toString());
        });
    }
}
