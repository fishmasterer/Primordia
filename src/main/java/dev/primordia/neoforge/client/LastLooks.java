package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Ending;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.voyage.ColonyRules;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Relics;
import dev.primordia.neoforge.civ.Endings;
import dev.primordia.neoforge.civ.Spire;
import dev.primordia.neoforge.civ.rival.FreeCities;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.client.moment.VoyageMoment;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.test.FirstSpaceScene;
import dev.primordia.neoforge.voyage.Climates;
import dev.primordia.neoforge.voyage.Depots;
import dev.primordia.neoforge.voyage.EmpireShips;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Jumps;
import dev.primordia.neoforge.voyage.Outposts;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.RelicHunt;
import dev.primordia.neoforge.voyage.SpaceTests;
import dev.primordia.neoforge.voyage.StarWars;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.util.Optional;
import java.util.UUID;
import java.util.stream.StreamSupport;

/**
 * The end of {@link HomeShots}: one picture each of what else is new in space. The board after the Kiln, a colony at a star just won by war, what
 * the worlds a cargo link joins are good for, a Depot, an ally's ship on a union's first flight, and a relic an empire would buy. Development only.
 */
final class LastLooks {
    private LastLooks() {}

    private static final Logger LOG = LogUtils.getLogger();
    /** Loft: a story planet of another star, so its colony has a gift and the flight there leaves home. */
    private static final String WORLD = "primordia:loft", SETUP = "world_highlands";

    /** Written by the server's thread: what the step at hand waits for. */
    private static volatile boolean there;

    /** What the player held, how their town's stage had ended, and the city that became its ally. The server's thread only. */
    private static ItemStack held = ItemStack.EMPTY;
    private static Optional<Ending> ended = Optional.empty();
    private static CityStanding stood;

    static void script(Minecraft mc) {
        CameraType camera = mc.options.getCameraType();
        // The board once the Kiln is lit, on the made-up map.
        HomeShots.step("look board", 20, false, () -> mc.setScreen(new GalaxyMapScreen(Galaxies.devKindled())));
        HomeShots.await("look board drawn", 1200, () -> mc.screen instanceof GalaxyMapScreen s && s.devReady());
        HomeShots.step("look-kiln-board", 40, true, () -> { if (mc.screen instanceof GalaxyMapScreen s) s.devCrossing(); });

        // A colony whose star was won today.
        HomeShots.step("look colony", 100, false, () -> {
            mc.setScreen(null);
            HomeShots.server(mc, p -> LOG.info("Last looks: {}", SpaceTests.setUp(p, SETUP)));
        });
        HomeShots.step("look won", 40, false, () -> HomeShots.server(mc, p -> {
            Outpost o = colony(p);
            Climates.forTestsLevel(p.server, WORLD, 2);
            StarWars.forTestsWon(p.server, o.town(), StarWars.star(p.server, WORLD), WorldClock.day(p.server));
            Outposts.forTestsUse(p, p.serverLevel(), new BlockPos(o.x(), o.y(), o.z()));
        }));
        HomeShots.await("look colony's page", 200, () -> mc.screen instanceof ColonySceneScreen);
        HomeShots.step("look-star-won", 40, true, () -> { if (mc.screen instanceof ColonySceneScreen s && !s.chosen().equals("spice")) s.show("spice"); });
        HomeShots.step("look cargo", 5, false, () -> { if (mc.screen instanceof ColonySceneScreen s) mc.setScreen(new ColonyScreen(s.data, ColonyScreen.CARGO)); });
        HomeShots.step("look-world-gifts", 20, true, () -> {
            if (!(mc.screen instanceof ColonyScreen s)) return;
            double[] at = s.devLink();
            DevShots.point(mc, at[0], at[1]);
        });

        // A Depot: what it is, and then a ship that has waited over it.
        HomeShots.step("look colony again", 10, false, () -> { if (mc.screen instanceof ColonyScreen s) s.onClose(); });
        HomeShots.step("look plan", 1, false, () -> { if (mc.screen instanceof ColonySceneScreen s) s.send("plan", ""); });
        HomeShots.await("look plan's page", 200, () -> mc.screen instanceof ColonyBuildScreen);
        HomeShots.step("look-depot-plan", 40, true, () -> { if (mc.screen instanceof ColonyBuildScreen s && !s.chosen().equals("depot")) s.show("depot"); });
        HomeShots.step("look ship", 60, false, () -> {
            mc.setScreen(null);
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            HomeShots.server(mc, p -> {
                Outpost o = colony(p);
                if (!o.has(TownBuilding.DEPOT)) Outposts.add(p.server, o, new TownBuilding.Placed(TownBuilding.DEPOT, CityPlan.plots(ColonyRules.RINGS).get(0), UUID.randomUUID(), true));
                unite(p);
                LOG.info("Last looks: {}", SpaceTests.toShip(p));
            });
        });
        HomeShots.step("look helm", 40, false, () -> HomeShots.server(mc, FirstSpaceScene::board));
        HomeShots.step("look flight", 40, false, () -> HomeShots.server(mc, p -> LOG.info("Last looks: {}", SpaceTests.orbit(p, star(p)))));
        HomeShots.await("look ally", 400, () -> mc.level != null && StreamSupport.stream(mc.level.entitiesForRendering().spliterator(), false).anyMatch(e -> e instanceof EmpireShips.AllyShip));
        HomeShots.await("look arrival", 1200, () -> !VoyageMoment.due());
        HomeShots.step("look-union-flight", 60, true, () -> {});
        HomeShots.step("look over the depot", 40, false, () -> {
            there = false;
            HomeShots.server(mc, LastLooks::wait);
        });
        boolean[] asked = new boolean[1];
        HomeShots.await("look served", 600, () -> {
            if (asked[0] = !asked[0]) HomeShots.server(mc, p -> there = FirstSpaceScene.ship(p).filter(s -> Deep.is(s.level()) && s.getHealth() == s.getMaxHealth()).isPresent());
            return there;
        });
        HomeShots.step("look-depot-served", 10, true, () -> {});

        // A relic in hand, on an empire's Trade page.
        HomeShots.step("look relic", 20, false, () -> HomeShots.server(mc, p -> {
            part(p);
            held = p.getMainHandItem().copy();
            p.setItemInHand(InteractionHand.MAIN_HAND, RelicHunt.RelicItem.of(Relics.all().get(0)));
            LOG.info("Last looks: {}", SpaceTests.hail(p));
        }));
        HomeShots.await("look call", 400, () -> mc.screen instanceof HailScreen && !VoyageMoment.due());
        // A town that never spoke to them chooses its first words before it trades.
        HomeShots.step("look first words", 20, false, () -> { if (mc.screen instanceof HailScreen s) s.send("tone_plain", ""); });
        HomeShots.step("look-relic-trade", 40, true, () -> { if (mc.screen instanceof HailScreen s) s.devTab(0); });
        HomeShots.step("look over", 20, false, () -> {
            mc.setScreen(null);
            mc.options.setCameraType(camera);
            HomeShots.server(mc, p -> p.setItemInHand(InteractionHand.MAIN_HAND, held));
        });
    }

    private static Outpost colony(ServerPlayer p) {
        return Voyage.Data.get(p.server).outposts(Voyage.town(p).orElseThrow().id()).values().stream().filter(o -> o.planet().equals(WORLD)).findFirst().orElseThrow();
    }

    /** A story planet's star is known by its role. */
    private static Star star(ServerPlayer p) { return Galaxies.galaxy(p.server).role(Planets.get(WORLD).orElseThrow().starRole()); }

    /** The town's stage ended in a union today, with one city beside it. */
    private static void unite(ServerPlayer p) {
        Town town = Voyage.town(p).orElseThrow();
        RivalCityData cities = RivalCityData.get(p.server);
        ended = Endings.of(p.server, town.id());
        RivalCities.ensureRing(p.server, town).stream().filter(id -> !FreeCities.is(p.server, id)).findFirst().ifPresent(id -> {
            stood = cities.standing(id, town.id(), 0);
            cities.put(stood.withTreaty(true));
        });
        Spire.forTestsEnded(p.server, town.id(), Ending.UNION);
    }

    /** As it was before {@link #unite}. */
    private static void part(ServerPlayer p) {
        UUID town = Voyage.town(p).orElseThrow().id();
        if (stood != null) RivalCityData.get(p.server).put(stood);
        stood = null;
        if (ended.isPresent()) Spire.forTestsEnded(p.server, town, ended.get());
        else Spire.forTestsRaised(p.server, town, false);
    }

    /** The ship, nearly empty and badly hurt, stands still over the colony's planet. */
    private static void wait(ServerPlayer p) {
        SystemLayout l = Deep.layout(p.server, star(p));
        SystemLayout.Body b = l.body(WORLD).orElseThrow();
        Voyage.Data d = Voyage.Data.get(p.server);
        Depots.forTestsNewDay(p.server, p.getUUID());
        d.ship(p.getUUID()).ifPresent(r -> d.putShip(r.withFuel(1)));
        FirstSpaceScene.ship(p).flatMap(s -> Jumps.carry(p, s, Deep.level(p.server), new Vec3(b.x() + b.air() + 30, b.y(), b.z()), 90, 0, 0)).ifPresent(s -> s.setHealth(s.getMaxHealth() / 4));
    }
}
