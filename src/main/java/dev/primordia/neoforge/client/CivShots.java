package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.vehicle.VehicleStarter;
import dev.primordia.neoforge.civ.Anthems;
import dev.primordia.neoforge.civ.HallDoors;
import dev.primordia.neoforge.civ.TownBuildings;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.TownsMenu;
import dev.primordia.neoforge.civ.rival.Atlas;
import dev.primordia.neoforge.civ.rival.CityTalk;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * {@code -Pshots=civ}: the Civilization stage in a world that is already there, {@code run/saves/primordia-old}, whose
 * player leads a town: its money, the Hall's pages, the Towns menu, the Atlas, a keeper and a chief, the grand acts,
 * the Workshop, new buildings, vehicles and two rival cities. Put a world the last release saved there to see that it
 * comes through. Every step is one entry of {@link #STEPS}; one that fails is logged and the rest go on.
 */
final class CivShots {
    private CivShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    static final String WORLD = "primordia-old";

    /** What to do, how many ticks to wait after it, and the picture to take then, if any. */
    private record Step(int ticks, @Nullable String shot, Runnable act) {}

    private static final List<Step> STEPS = new ArrayList<>();
    private static boolean opened;
    private static int at = -1, left, ticks, waited;
    /** The city the next step waits for, or -1, and how long it waits at most. */
    private static int waitFor = -1;
    private static final int MOST_WAIT = 3_000;

    private static void step(int ticks, @Nullable String shot, Runnable act) {
        STEPS.add(new Step(ticks, shot, act));
    }

    /** One client tick. */
    static void tick(Minecraft mc) {
        if (!opened) {
            if (mc.screen instanceof AccessibilityOnboardingScreen) mc.setScreen(new TitleScreen());
            else if (mc.screen instanceof TitleScreen) {
                opened = true;
                mc.getWindow().setWindowed(1280, 720);
                mc.options.guiScale().set(3); // 427 by 240, the smallest a screen has to fit
                mc.resizeDisplay();
                mc.createWorldOpenFlows().openWorld(WORLD, () -> mc.setScreen(new TitleScreen()));
            }
            return;
        }
        if (at < 0) {
            // A world made elsewhere asks first; its button is the one that doesn't make a backup.
            if (mc.screen instanceof net.minecraft.client.gui.screens.BackupConfirmScreen) press(mc, "I know");
            if (mc.player == null || mc.level == null || mc.screen != null) return;
            plan(mc);
            at = 0;
            var players = mc.getSingleplayerServer().getPlayerList();
            server(mc, p -> {
                players.setAllowCommandsForAllPlayers(true);
                players.sendPlayerPermissionLevel(p);
            });
            left = 100;
            return;
        }
        // The cities round the town rise with nobody by them while the first pictures are taken.
        if (++ticks % 40 == 0) server(mc, CivShotsWorld::raiseCities);
        if (--left > 0) return;
        if (waitFor >= 0 && CivShotsWorld.BUILT.get(waitFor) == 0 && ++waited < MOST_WAIT) return;
        waitFor = -1;
        if (at > 0 && STEPS.get(at - 1).shot() != null) {
            DevShots.shot(mc, STEPS.get(at - 1).shot());
            LOG.info("Shots: {} with {}", STEPS.get(at - 1).shot(), mc.screen);
        }
        if (at >= STEPS.size()) {
            mc.stop();
            return;
        }
        Step s = STEPS.get(at++);
        left = s.ticks();
        try {
            s.act().run();
        } catch (RuntimeException e) {
            LOG.error("Shots: step {} ({}) failed", at - 1, s.shot(), e);
        }
    }

    // ---- what the steps are made of --------------------------------------------------------------------------------

    private static void server(Minecraft mc, Consumer<ServerPlayer> act) {
        var server = mc.getSingleplayerServer();
        UUID me = mc.player.getUUID();
        if (server != null) server.execute(() -> {
            try {
                act.accept(server.getPlayerList().getPlayer(me));
            } catch (RuntimeException e) {
                LOG.error("Shots: the server's part failed", e);
            }
        });
    }

    private static void command(Minecraft mc, String line) {
        mc.player.connection.sendCommand(line);
    }

    /** Presses the button of the open screen whose words start like this. */
    private static void press(Minecraft mc, String words) {
        Screen s = mc.screen;
        if (s != null) for (var w : s.children())
            if (w instanceof AbstractWidget b && b.getMessage().getString().startsWith(words)) {
                b.mouseClicked(b.getX() + b.getWidth() / 2.0, b.getY() + b.getHeight() / 2.0, 0);
                return;
            }
        LOG.warn("Shots: no button {} on {}", words, s);
    }

    // ---- the steps -------------------------------------------------------------------------------------------------

    private static void plan(Minecraft mc) {
        step(60, "civ-01-arrival", () -> {
            server(mc, p -> CivShotsWorld.money(p, "on arrival"));
            command(mc, "time set 5000");
            command(mc, "weather clear");
        });
        // Money
        step(25, "civ-02-purse", () -> MoneyScreen.ask(null));
        step(25, "civ-03-fund", () -> MoneyScreen.askFund(null));
        // The Hall and what it opens
        step(10, null, () -> { mc.setScreen(null); server(mc, p -> CivShotsWorld.look(p, 0, 0, 3, 0, 1, 0)); });
        step(30, "civ-04-hall", () -> server(mc, CivShotsWorld::openHall));
        step(20, "civ-05-hall-loyalty", () -> press(mc, "Loyalty"));
        step(5, null, () -> mc.setScreen(null));
        step(20, null, () -> server(mc, CivShotsWorld::openHall));
        step(20, "civ-06-hall-look", () -> TownTabs.go(HallDoors.LOOK));
        step(5, null, () -> mc.setScreen(null));
        step(20, null, () -> server(mc, CivShotsWorld::openHall));
        step(20, "civ-07-hall-held-city", () -> press(mc, "\u2192"));
        step(5, null, () -> mc.setScreen(null));
        step(20, null, () -> server(mc, CivShotsWorld::openHall));
        step(40, "civ-07b-planner", () -> press(mc, "Plan"));
        step(20, "civ-07c-planner-house", () -> { if (mc.screen instanceof PlannerScreen s) s.show(0, TownBuilding.HOUSE); });
        step(20, "civ-07d-planner-building", () -> { if (mc.screen instanceof PlannerScreen s) s.showBuilding(TownBuilding.MARKET); });
        step(5, null, () -> mc.setScreen(null));
        step(30, "civ-08-towns", () -> server(mc, TownsMenu::open));
        step(30, "civ-09-towns-held-city", () -> server(mc, p -> CivShotsWorld.city(p, 0).ifPresent(c -> TownsMenu.open(p, c.id().toString()))));
        step(30, "civ-10-towns-other-city", () -> server(mc, p -> CivShotsWorld.city(p, 1).ifPresent(c -> TownsMenu.open(p, c.id().toString()))));
        step(20, "civ-10b-towns-own", () -> press(mc, "Your own town"));
        step(5, null, () -> mc.setScreen(null));
        step(40, "civ-11-atlas", () -> server(mc, Atlas::open));
        step(60, "civ-11b-atlas-beside", () -> { if (mc.screen instanceof AtlasScreen s) s.show(true); });
        step(40, "civ-11c-atlas-back", () -> { if (mc.screen instanceof AtlasScreen s) s.show(false); });
        step(5, null, () -> mc.setScreen(null));
        step(40, "civ-12-keeper", () -> server(mc, p -> CityTalk.forTestsKeeper(p, p)));
        step(5, null, () -> mc.setScreen(null));
        step(20, null, () -> server(mc, p -> {
            for (var goods : List.of(net.minecraft.world.item.Items.WHEAT, net.minecraft.world.item.Items.COAL, net.minecraft.world.item.Items.OAK_LOG)) p.getInventory().add(new net.minecraft.world.item.ItemStack(goods, 64));
            dev.primordia.neoforge.civ.rival.MarketDesk.forTestsOpen(p, p);
        }));
        step(20, "civ-12b-market", () -> { if (mc.screen instanceof MarketScreen s) s.forShots(); });
        step(5, null, () -> mc.setScreen(null));
        step(30, "civ-13-anthem", () -> server(mc, p -> Anthems.open(p, CivShotsWorld.hall(p))));
        step(5, null, () -> mc.setScreen(null));
        step(40, "civ-14-grand-acts", () -> command(mc, "town act"));
        step(5, null, () -> mc.setScreen(null));
        // The Workshop, with what the old world's vehicle became
        step(20, null, () -> server(mc, p -> p.serverLevel().setBlockAndUpdate(CivShotsWorld.hall(p).offset(3, 0, 5), Vehicles.WORKSHOP.get().defaultBlockState())));
        step(50, "civ-15-workshop", () -> server(mc, p -> Vehicles.openWorkshop(p, CivShotsWorld.hall(p).offset(3, 0, 5))));
        step(5, null, () -> mc.setScreen(null));
        // The town, then new buildings in it
        step(80, "civ-20-town-above", () -> server(mc, p -> CivShotsWorld.look(p, 42, 34, 42, 0, 0, 0)));
        step(60, "civ-21-square", () -> server(mc, p -> CivShotsWorld.look(p, 9, 2, 9, 0, 2, 0)));
        for (TownBuilding kind : List.of(TownBuilding.PLAYHOUSE, TownBuilding.WORKS, TownBuilding.FOUNTAIN, TownBuilding.STATUE, TownBuilding.GARDEN)) {
            step(5, null, () -> { command(mc, "primordia stock materials 10000"); command(mc, "primordia stock wealth 10000"); });
            step(10, null, () -> server(mc, p -> CivShotsWorld.build(p, kind)));
            step(20, null, () -> command(mc, "primordia finish"));
        }
        step(80, "civ-22-town-built", () -> server(mc, p -> CivShotsWorld.look(p, 42, 34, 42, 0, 0, 0)));
        step(60, "civ-23-town-other-side", () -> server(mc, p -> CivShotsWorld.look(p, -36, 26, -36, 0, 0, 0)));
        for (TownBuilding kind : List.of(TownBuilding.PLAYHOUSE, TownBuilding.WORKS, TownBuilding.FOUNTAIN, TownBuilding.STATUE, TownBuilding.GARDEN))
            step(40, "civ-24-" + kind.id, () -> server(mc, p -> TownSavedData.get(p.server).buildings(CivShotsWorld.town(p).id()).stream().filter(b -> b.kind() == kind).findFirst().ifPresentOrElse(b -> {
                BlockPos o = TownBuildings.origin(CivShotsWorld.hall(p), b, CivShotsWorld.hall(p).getY());
                int back = b.ward() ? 18 : 11;
                double sx = Math.signum(CivShotsWorld.hall(p).getX() - o.getX()), sz = Math.signum(CivShotsWorld.hall(p).getZ() - o.getZ());
                CivShotsWorld.view(p, o.getX() + 0.5 + sx * back, o.getY() + 7, o.getZ() + 0.5 + sz * back, o.getX() + 0.5, o.getY() + 3, o.getZ() + 0.5);
            }, () -> LOG.warn("Shots: no {} in the town", kind))));
        // Vehicles: the old world's, then one of each new kind
        step(60, "civ-30-old-vehicle", () -> server(mc, p -> {
            List<VehicleEntity> all = p.serverLevel().getEntitiesOfClass(VehicleEntity.class, new AABB(CivShotsWorld.hall(p)).inflate(64));
            LOG.info("Shots: {} vehicles by the Hall: {}", all.size(), all.stream().map(v -> v.design().encode()).toList());
            if (!all.isEmpty()) CivShotsWorld.view(p, all.get(0).getX() + 5, all.get(0).getY() + 2, all.get(0).getZ() + 5, all.get(0).getX(), all.get(0).getY() + 1, all.get(0).getZ());
        }));
        step(60, "civ-31-vehicles", () -> server(mc, p -> {
            CivShotsWorld.park(p, VehicleStarter.RAM_WAGON, -12, 18);
            CivShotsWorld.park(p, VehicleStarter.BANNER_CART, -4, 18);
            CivShotsWorld.park(p, VehicleStarter.BALLOON, 4, 18);
            CivShotsWorld.park(p, VehicleStarter.PLANE, 12, 18);
            CivShotsWorld.look(p, 0, 6, 34, 0, 1, 18);
        }));
        step(80, "civ-32-balloon-ride", () -> {
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            server(mc, p -> p.serverLevel().getEntitiesOfClass(VehicleEntity.class, new AABB(CivShotsWorld.hall(p)).inflate(64), v -> v.flies() != null).stream().findFirst().ifPresent(v -> v.interact(p, InteractionHand.MAIN_HAND)));
        });
        step(60, "civ-33-balloon-aboard", () -> mc.options.setCameraType(CameraType.FIRST_PERSON));
        // What a day brings
        step(5, null, () -> server(mc, p -> { p.stopRiding(); CivShotsWorld.money(p, "before a day"); CivShotsWorld.look(p, 0, 0, 3, 0, 1, 0); }));
        step(60, null, () -> command(mc, "primordia days 1"));
        step(40, "civ-34-after-a-day", () -> { command(mc, "time set 5000"); server(mc, p -> CivShotsWorld.money(p, "after a day")); });
        step(25, "civ-35-fund-after-a-day", () -> MoneyScreen.askFund(null));
        step(5, null, () -> mc.setScreen(null));
        step(30, "civ-36-hall-after-a-day", () -> server(mc, CivShotsWorld::openHall));
        step(5, null, () -> mc.setScreen(null));
        // Two rival cities: one the town holds and one it doesn't
        for (int i = 0; i < 2; i++) {
            int n = i;
            step(5, null, () -> waitFor = n);
            step(240, "civ-4" + n + "a-city-above", () -> server(mc, p -> CivShotsWorld.city(p, n).ifPresent(c -> {
                LOG.info("Shots: city {} at {} {} {}", c.name(), c.x(), c.y(), c.z());
                CivShotsWorld.view(p, c.x() + 45, c.y() + 36, c.z() + 45, c.x(), c.y(), c.z());
            })));
            step(80, "civ-4" + n + "b-city-square", () -> server(mc, p -> CivShotsWorld.city(p, n).ifPresent(c -> CivShotsWorld.view(p, c.x() + 10, c.y() + 3, c.z() + 10, c.x(), c.y() + 2, c.z()))));
            step(50, "civ-4" + n + "c-chief", () -> server(mc, p -> {
                var chief = p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(64),
                        e -> "chief".equals(e.getPersistentData().getString(RivalCityWorld.TAG_ROLE))).stream().findFirst();
                if (chief.isEmpty()) LOG.warn("Shots: no chief in the city");
                chief.ifPresent(e -> {
                    p.teleportTo(e.getX() + 2, e.getY(), e.getZ());
                    p.interactOn(e, InteractionHand.MAIN_HAND);
                });
            }));
            step(5, null, () -> mc.setScreen(null));
        }
        // Planning in the city the town holds, now that it stands
        step(60, null, () -> server(mc, p -> CivShotsWorld.look(p, 0, 0, 3, 0, 1, 0)));
        step(30, null, () -> server(mc, CivShotsWorld::openHall));
        step(40, null, () -> press(mc, "Plan"));
        step(20, "civ-45-planner-held-city", () -> { if (mc.screen instanceof PlannerScreen s) s.show(1, TownBuilding.HOUSE); });
        step(5, null, () -> mc.setScreen(null));
        // The big galaxy's map
        step(60, "civ-50-galaxy", () -> mc.setScreen(new GalaxyMapScreen(dev.primordia.neoforge.voyage.Galaxies.devChart(false))));
        step(40, "civ-51-galaxy-whole", () -> { if (mc.screen instanceof GalaxyMapScreen s) s.devShow(false, 0, 1e9); });
        step(20, null, () -> mc.setScreen(null));
    }
}
