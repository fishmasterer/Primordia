package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RoadParties;
import dev.primordia.core.tribe.Contracts;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.EarlyCities;
import dev.primordia.neoforge.civ.rival.Opinions;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalRoads;
import dev.primordia.neoforge.civ.rival.TribeContracts;
import dev.primordia.neoforge.civ.travel.Waystations;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.tribe.EarlyHunters;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;

/** A player's tribe for hire (docs/early-peoples.md). Each test has a batch to itself, as {@link EarlyPeopleGameTests}'. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class TribeContractGameTests {
    private TribeContractGameTests() {}

    /** A tribe of eight led by a player beside its Totem, by day; all of it goes again afterwards. */
    private static void withTribe(GameTestHelper helper, BiConsumer<ServerPlayer, Tribe> test) {
        PackFightGameTests.field(helper, 24);
        EarlyPeopleGameTests.clean(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            long time = server.overworld().getDayTime();
            Tribe t = RivalGameTests.tribe(helper, 8);
            ServerPlayer p = TestPlayers.survival(helper);
            t = new Tribe(t.id(), p.getUUID(), t.name(), t.totem(), t.copy(), 0, t.members(), 4, 0, 0, t.freeHatched(), t.nextFreeHatch(), 0, t.foundedDay(), 8);
            TribeSavedData.get(server).put(t);
            p.moveTo(helper.absoluteVec(new Vec3(3.5, 1, 3.5)));
            server.overworld().setDayTime(Math.floorDiv(time, 24_000L) * 24_000 + 2_000);
            var spawning = server.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING); // off in the test world, and robbers follow it
            boolean was = spawning.get();
            var difficulty = server.getWorldData().getDifficulty();
            spawning.set(true, server);
            server.setDifficulty(Difficulty.NORMAL, true);
            try {
                test.accept(p, t);
            } finally {
                spawning.set(was, server);
                server.setDifficulty(difficulty, true);
                server.overworld().setDayTime(time);
                TribeContracts.forget(server, t.id());
                RivalSavedData.get(server).forgetTribe(t.id());
                TribeSavedData.get(server).remove(t.id());
            }
        });
    }

    private static void strike(ServerPlayer p, UUID hire) {
        for (CreatureEntity c : EarlyHunters.forTestsHunters(hire)) c.hurt(p.serverLevel().damageSources().playerAttack(p), 10_000);
        EarlyHunters.forTestsTick(p.server);
    }

    /** A city sends its messenger by itself, once, and rests. Nobody is hired below eight members. */
    @GameTest(template = "floor", batch = "hire_offer")
    public static void aMessengerComesToATribeOfEight(GameTestHelper helper) {
        withTribe(helper, (p, t) -> {
            MinecraftServer server = p.server;
            EarlyCities.forTests(helper.getLevel(), p.blockPosition().offset(900, 0, 0));
            Tribe seven = new Tribe(t.id(), t.chief(), t.name(), t.totem(), t.copy(), 0, t.members().subList(0, 7), 4, 0, 0, t.freeHatched(), t.nextFreeHatch(), 0, t.foundedDay(), 8);
            TribeSavedData.get(server).put(seven);
            TribeContracts.forTestsTick(server);
            helper.assertTrue(TribeContracts.hire(server, t.id()).isEmpty(), "Seven are too few");
            TribeSavedData.get(server).put(t);
            TribeContracts.forTestsTick(server);
            helper.assertTrue(TribeContracts.hire(server, t.id()).filter(h -> !h.taken()).isPresent(), "Eight are hired");
            TribeContracts.forTestsTick(server);
            CreatureEntity m = TribeContracts.forTestsMessenger(t.id()).orElseThrow(() -> new IllegalStateException("The messenger walks in"));
            p.moveTo(p.position().add(200, 0, 0));
            TribeContracts.forTestsTick(server);
            helper.assertTrue(m.isRemoved() && TribeContracts.hire(server, t.id()).isPresent(), "It waits only while the chief is at home");
            server.overworld().setDayTime(server.overworld().getDayTime() + 24_000);
            TribeContracts.forTestsTick(server);
            helper.assertTrue(TribeContracts.hire(server, t.id()).isEmpty(), "An offer stands for its day");
        });
    }

    /** The lair: the whole pack beaten pays food, an axe one tier up and standing, and the town it founds has all of it. */
    @GameTest(template = "floor", batch = "hire_lair")
    public static void aTribeClearsALairAndItsTownIsRemembered(GameTestHelper helper) {
        withTribe(helper, (p, t) -> {
            MinecraftServer server = p.server;
            helper.assertTrue(TribeContracts.forTests(p, Contracts.Work.LAIR, 6).isEmpty(), "Offered");
            p.getInventory().add(Items.STONE_PICKAXE.getDefaultInstance());
            TribeContracts.forTestsTake(p);
            Contracts.Hire h = TribeContracts.hire(server, t.id()).orElseThrow();
            helper.assertTrue(h.taken() && TribeContracts.forTestsMessenger(t.id()).isEmpty() && p.getInventory().contains(s -> s.is(Items.FILLED_MAP)), "Taken, with a map");
            TribeContracts.forTestsTick(server);
            helper.assertTrue(!EarlyHunters.forTestsHunters(h.id()).isEmpty(), "The pack comes out");
            strike(p, h.id());
            helper.assertTrue(TribeContracts.hire(server, t.id()).isEmpty() && p.getInventory().contains(s -> s.is(Items.IRON_AXE)), "Paid with an iron axe");
            helper.assertTrue(TribeSavedData.get(server).get(t.id()).orElseThrow().food() > 0, "and food");

            UUID city = UUID.fromString(h.hirer().id());
            helper.assertTrue(TribeContracts.bank(server, t.id()).standing().get(Civilizations.of(server, city).orElseThrow().id()) == 5, "and standing with its civilization");
            RivalCity c = RivalCityData.get(server).get(city).orElseThrow();
            Town town = new Town(t.id(), p.getUUID(), "Oakmere", new Town.Hall(c.dim(), c.x() + 400, 64, c.z()), TownStyle.MERCANTILE, 1, 0);
            TownSavedData.get(server).put(town);
            try {
                int fund = Money.fund(server, town.id());
                TribeContracts.founded(p, town);
                helper.assertTrue(Money.fund(server, town.id()) == fund + Contracts.CREDITS, "The purse is in the town's fund");
                TribeContracts.founded(p, town);
                helper.assertTrue(Money.fund(server, town.id()) == fund + Contracts.CREDITS, "once");
                RivalCityData.get(server).addToAtlas(town.id(), city);
                RivalCityData.get(server).put(c.at(c.x(), 79, c.z())); // it stands: nobody is met on bare ground
                p.moveTo(c.x(), 80, c.z());
                RivalCities.meet(p);
                helper.assertTrue(Opinions.of(server, city, town.id()) == 5, "and the city thinks better of it from the start");
            } finally {
                RivalCityData.get(server).forgetTown(town.id());
                TownSavedData.get(server).remove(town.id());
            }
        });
    }

    /** A waystation is put up, held for one whole night against robbers, and taken away again. */
    @GameTest(template = "floor", batch = "hire_watch")
    public static void aTribeHoldsAWaystationForANight(GameTestHelper helper) {
        withTribe(helper, (p, t) -> {
            MinecraftServer server = p.server;
            helper.assertTrue(TribeContracts.forTests(p, Contracts.Work.WAYSTATION, 6).isEmpty(), "Offered");
            TribeContracts.forTestsTake(p);
            TribeContracts.forTestsTick(server);
            Contracts.Hire h = TribeContracts.hire(server, t.id()).orElseThrow();
            BlockPos at = new BlockPos(h.x(), h.y(), h.z());
            helper.assertTrue(helper.getLevel().getBlockState(at).is(Waystations.WAYSTATION.get()), "The waystation stands");
            long day = server.overworld().getDayTime() / 24_000 * 24_000;
            int waves = 0;
            for (int night = 0; night < 2; night++) {
                server.overworld().setDayTime(day + night * 24_000 + Contracts.DUSK);
                for (int i = 0; i < (night == 0 ? 20 : Contracts.NIGHT_TICKS / 20); i++) {
                    TribeContracts.forTestsTick(server);
                    if (EarlyHunters.out(h.id())) {
                        waves++;
                        strike(p, h.id());
                    }
                }
                server.overworld().setDayTime(day + night * 24_000 + Contracts.DAWN);
                TribeContracts.forTestsTick(server);
                helper.assertTrue(TribeContracts.hire(server, t.id()).isPresent() == (night == 0), night == 0 ? "A short watch is not a night" : "A whole night is");
            }
            helper.assertTrue(waves == 2, "Robbers came twice: " + waves);
            helper.assertTrue(helper.getLevel().getBlockState(at).isAir() && TribeContracts.bank(server, t.id()).credits() == Contracts.CREDITS, "Paid, and the waystation is gone");
        });
    }

    /** A cart walked with for most of its way, robbers and all, until it arrives. */
    @GameTest(template = "floor", batch = "hire_escort")
    public static void aTribeWalksACartToTheNextCity(GameTestHelper helper) {
        withTribe(helper, (p, t) -> {
            MinecraftServer server = p.server;
            helper.assertTrue(TribeContracts.forTests(p, Contracts.Work.ESCORT).isEmpty(), "Offered");
            TribeContracts.forTestsTake(p);
            Contracts.Hire h = TribeContracts.hire(server, t.id()).orElseThrow();
            RivalCityData data = RivalCityData.get(server);
            RivalCity a = data.get(UUID.fromString(h.hirer().id())).orElseThrow(), b = EarlyCities.all(server).stream().filter(c -> !c.id().equals(a.id())).reduce((x, y) -> y).orElseThrow();
            // Close enough together that the whole way is in sight.
            int out = RivalCityLayout.footprint(a.size()) + 8 + 20;
            RivalCity from = a.at(p.getBlockX() - out, RivalCity.UNPLACED, p.getBlockZ()), to = b.at(p.getBlockX() + out, RivalCity.UNPLACED, p.getBlockZ());
            data.put(from);
            data.put(to);
            boolean robbers = false;
            for (int gone = 1; gone < 40; gone += 3) {
                RivalRoads.forTestsSend(server, RoadParties.Kind.TRADE, from, to, gone);
                RivalRoads.forTestsTick(server);
                TribeContracts.forTestsTick(server);
                if (EarlyHunters.out(h.id())) {
                    robbers = true;
                    strike(p, h.id());
                }
                RivalRoads.forTestsVehicle(RoadParties.Kind.TRADE, from.id()).ifPresent(v -> {
                    v.getPassengers().forEach(net.minecraft.world.entity.Entity::discard);
                    v.discard();
                });
            }
            helper.assertTrue(robbers && TribeContracts.hire(server, t.id()).isPresent(), "Robbers came: " + robbers);
            RivalRoads.forTestsSend(server, RoadParties.Kind.TRADE, from, to, 42);
            TribeContracts.forTestsTick(server);
            helper.assertTrue(TribeContracts.hire(server, t.id()).isEmpty() && TribeContracts.bank(server, t.id()).credits() == Contracts.CREDITS, "It arrived, and the tribe is paid");
        });
    }

    /** A raid for hire counts when the tribe conquers that very rival, and a veteran joins. */
    @GameTest(template = "floor", batch = "hire_raid")
    public static void aTribeRaidsForHire(GameTestHelper helper) {
        withTribe(helper, (p, t) -> {
            MinecraftServer server = p.server;
            RivalTribe r = dev.primordia.neoforge.tribe.Rivals.appear(server, t).get(0);
            helper.assertTrue(TribeContracts.forTests(p, Contracts.Work.RAID).isEmpty(), "Offered");
            TribeContracts.forTestsTake(p);
            UUID target = TribeContracts.hire(server, t.id()).orElseThrow().target().orElseThrow();
            TribeContracts.raided(server, t, new UUID(1, 1));
            helper.assertTrue(TribeContracts.hire(server, t.id()).isPresent(), "Not just any camp");
            TribeContracts.raided(server, t, target);
            Tribe now = TribeSavedData.get(server).get(t.id()).orElseThrow();
            helper.assertTrue(TribeContracts.hire(server, t.id()).isEmpty() && now.population() == t.population() + 1, "A veteran joins: " + now.population() + " of " + r.name());
            for (var m : now.members()) if (helper.getLevel().getEntity(m.id()) instanceof CreatureEntity c) c.discard();
        });
    }
}
