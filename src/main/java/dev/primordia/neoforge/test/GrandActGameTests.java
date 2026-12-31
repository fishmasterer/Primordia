package dev.primordia.neoforge.test;

import dev.primordia.api.event.CityEvent;
import dev.primordia.core.civ.Ending;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.act.GrandAct;
import dev.primordia.core.civ.act.GrandActRules;
import dev.primordia.core.civ.mood.MoodState;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.lineage.LineageRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.core.civ.CivLesson;
import dev.primordia.neoforge.civ.CivLessons;
import dev.primordia.neoforge.civ.CivHints;
import dev.primordia.neoforge.civ.EndingChoice;
import dev.primordia.neoforge.civ.Endings;
import dev.primordia.neoforge.civ.Spire;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.act.ActCalls;
import dev.primordia.neoforge.civ.act.GrandActs;
import dev.primordia.neoforge.civ.rival.CityLooks;
import dev.primordia.neoforge.civ.rival.Contest;
import dev.primordia.neoforge.civ.rival.Races;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.war.CityEngines;
import dev.primordia.neoforge.civ.war.SiegeActs;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.TownWars;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.team.Teams;
import net.minecraft.core.BlockPos;
import dev.primordia.neoforge.network.ActRowPayload;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The grand acts (docs/grand-acts.md): what each does, when one waits or is paid back, who may be struck, and the vote on a last act. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class GrandActGameTests {
    private GrandActGameTests() {}

    private static final String TEST_MONEY = "debug";

    /** Joins the town's Atlas cities from the second on, one for each way of winning given. */
    private static void win(MinecraftServer server, Town t, HeldKind... kinds) {
        List<UUID> atlas = RivalCityData.get(server).atlas(t.id());
        for (int i = 0; i < kinds.length; i++) RivalCities.join(server, atlas.get(i + 1), t.id(), kinds[i], 100);
    }

    /** A finished Spire where the player stands, and money. Returns the stone's place. */
    private static BlockPos spire(ServerPlayer p, Town t, int money) {
        BlockPos stone = p.blockPosition();
        Spire.forTestsBuilt(p.server, t.id(), p.level().dimension().location().toString(), stone);
        Money.earnFund(p.server, t.id(), money, TEST_MONEY);
        past(p, t);
        return stone;
    }

    /** One who has played every stage in every way: the town may use every act its cities allow. */
    private static void past(ServerPlayer p, Town t) {
        GrandActs.forTestsPast(p.server, t.id(), p.getUUID(), LineageRules.Mark.values());
    }

    private static void stand(ServerPlayer p, BlockPos at) {
        p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
    }

    @GameTest(template = "floor", batch = "grand_acts_siege", timeoutTicks = 400)
    public static void actsStrikeTheTownsOwnSiege(GameTestHelper helper) {
        SiegeGameTests.Field f = SiegeGameTests.Field.of(helper, 11800);
        MinecraftServer server = f.server();
        ServerPlayer p = f.p();
        Town t = f.town();
        helper.runAfterDelay(5, () -> {
            try {
                BlockPos stone = spire(p, t, 100_000);
                helper.assertTrue(GrandActs.forTestsRefusal(server, t, GrandAct.STONEFALL).isPresent(), "No city held, no act");
                win(server, t, HeldKind.OCCUPIED, HeldKind.OCCUPIED, HeldKind.KINDRED, HeldKind.PARTNER);
                stand(p, stone.offset(40, 0, 0));
                helper.assertTrue(GrandActs.forTestsCall(p, t, GrandAct.STONEFALL, f.city()), "Called by day, from anywhere");
                helper.assertTrue(GrandActs.forTestsCall(p, t, GrandAct.DARK_SKY, f.city()) && GrandActs.forTestsCall(p, t, GrandAct.FAT_PURSE, f.city()), "And two more");
                helper.assertTrue(Money.fund(server, t.id()) == 100_000 - 4000 - 16000 - 4000, "Paid by the fund: " + Money.fund(server, t.id()));
                helper.assertFalse(GrandActs.forTestsCall(p, t, GrandAct.STONEFALL, f.city()), "Not twice");
                helper.assertTrue(GrandActs.of(server, t.id()).waiting().size() == 3, "All three wait for the night");

                stand(p, f.before(3));
                f.night();
                f.night();
                GrandActs.forTestsTick(server);
                var siege = Sieges.on(server, f.city()).orElseThrow();
                helper.assertTrue(CityEngines.forTestsPlaces(server, f.city()).stream().allMatch(x -> CityEngines.forTestsState(server, f.city(), x).out()), "Every engine is out");
                for (SiegeRules.Gate g : SiegeRules.Gate.values())
                    helper.assertTrue(siege.gate(g) >= 0.75 && !siege.open(g), "Its gates are cracked, not open: " + siege.gate(g));
                helper.assertTrue(SiegeActs.forTestsPaidOff(f.city()), "Nobody comes to help it");
                helper.assertTrue(!SiegeActs.forTestsDark(server, f.city()) && GrandActs.of(server, t.id()).waiting().size() == 1, "The dark waits for a way in");

                List<CreatureEntity> guards = Sieges.forTestsDefenders(f.level(), f.city());
                helper.assertTrue(!guards.isEmpty() && guards.stream().noneMatch(CreatureEntity::isDowned), "The garrison stands");
                helper.assertTrue(SiegeActs.fall(server, t.id(), f.city(), GrandAct.BROKEN_GATES) == SiegeActs.Fall.DONE, "Broken Gates, in the middle of a war's fight");
                for (SiegeRules.Gate g : SiegeRules.Gate.values()) helper.assertTrue(siege.open(g), "Open: " + g);
                helper.assertTrue(guards.stream().allMatch(g -> g.isAlive() && g.isDowned()), "The guards are down, and nobody died");
                GrandActs.forTestsTick(server);
                helper.assertTrue(SiegeActs.forTestsDark(server, f.city()) && GrandActs.of(server, t.id()).waiting().isEmpty(), "Now the sky goes dark");
                Sieges.forTestsReload(server, f.city());
                helper.assertTrue(SiegeActs.forTestsDark(server, f.city()), "And stays dark through a restart");

                RivalCityData.get(server).get(f.city()).ifPresent(c -> { for (GrandAct a : GrandAct.values()) GrandActs.forTestsShow(server, c, a); });

                // A guard on its feet in the square doesn't hold it in the dark.
                CreatureEntity guard = guards.get(0);
                guard.getUp(1);
                BlockPos square = f.centre().above();
                guard.moveTo(square.getX() + 2.5, square.getY(), square.getZ() + 0.5);
                stand(p, square);
                f.night();
                helper.assertTrue(Sieges.on(server, f.city()).orElseThrow().meter() > 0, "The square fills");
                helper.assertTrue(GrandActs.forTestsRefusal(server, t, GrandAct.STONEFALL).isPresent(), "It rests");
            } finally {
                GrandActs.forget(server, t.id());
                Spire.Data.get(server).forget(t.id());
                f.done();
            }
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "grand_acts_back", timeoutTicks = 400)
    public static void anActWithNoSiegeLeftIsPaidBack(GameTestHelper helper) {
        SiegeGameTests.Field f = SiegeGameTests.Field.of(helper, 12200);
        MinecraftServer server = f.server();
        ServerPlayer p = f.p();
        Town t = f.town();
        try {
            stand(p, new BlockPos(t.hall().x(), t.hall().y(), t.hall().z()));
            spire(p, t, 30_000);
            win(server, t, HeldKind.OCCUPIED, HeldKind.OCCUPIED);
            helper.assertTrue(GrandActs.forTestsCall(p, t, GrandAct.STONEFALL, f.city()) && Money.fund(server, t.id()) == 26_000, "Called and paid");
            Sieges.forTestsForget(server, f.city());
            GrandActs.forTestsTick(server);
            helper.assertTrue(Money.fund(server, t.id()) == 30_000 && GrandActs.of(server, t.id()).waiting().isEmpty()
                    && !GrandActs.of(server, t.id()).ready().containsKey(GrandAct.STONEFALL), "Paid back, and ready again");
            helper.assertTrue(GrandActs.targets(server, t, GrandAct.STONEFALL).isEmpty(), "Nothing to strike until a city is met");

            // The two that need no siege.
            var towns = TownSavedData.get(server);
            win(server, t, HeldKind.OCCUPIED, HeldKind.OCCUPIED, HeldKind.KINDRED, HeldKind.PARTNER);
            towns.putMood(t.id(), MoodState.of(10));
            p.setHealth(2);
            helper.assertTrue(GrandActs.forTestsCall(p, t, GrandAct.QUIET_DAY, null), "A Quiet Day");
            helper.assertTrue(towns.mood(t.id()).mood() == 60 && p.getHealth() == p.getMaxHealth(), "The town is calm and healed: " + towns.mood(t.id()).mood());

            var data = RivalCityData.get(server);
            helper.assertTrue(GrandActs.targets(server, t, GrandAct.GOLDEN_WEEK).isEmpty(), "No city met, none to trade with");
            data.put(TownGameTests.withTrait(data.get(f.city()).orElseThrow(), RivalTrait.DEVOUT));
            data.put(data.standing(f.city(), t.id(), 0).metNow());
            helper.assertTrue(GrandActs.forTestsCall(p, t, GrandAct.GOLDEN_WEEK, f.city()), "A Golden Week");
            CityStanding s = data.existing(f.city(), t.id()).orElseThrow();
            helper.assertTrue(GrandActs.priceShare(server, f.city(), t.id()) == 0.75, "The first offer is cheaper");
            GrandActs.offered(server, f.city(), t.id());
            helper.assertTrue(GrandActs.priceShare(server, f.city(), t.id()) == 1, "And only the first");
            helper.assertTrue(s.bar(Bar.TRADE) == 100 && s.bar(Bar.SWAY) == 0 && !s.holds(), "All of the Trade bar and no other, so the city is for sale: " + s.bars());
        } finally {
            GrandActs.forget(server, t.id());
            Spire.Data.get(server).forget(t.id());
            f.done();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "grand_acts_free", timeoutTicks = 400)
    public static void actsStrikeARivalCityAtAnyTime(GameTestHelper helper) {
        SiegeGameTests.Field f = SiegeGameTests.Field.of(helper, 14200);
        MinecraftServer server = f.server();
        ServerPlayer p = f.p();
        Town t = f.town();
        var data = RivalCityData.get(server);
        UUID city = f.city();
        try {
            Sieges.forTestsForget(server, city);
            Money.earnFund(server, t.id(), 200_000, TEST_MONEY);
            win(server, t, HeldKind.PARTNER, HeldKind.PARTNER, HeldKind.PARTNER);
            data.put(data.standing(city, t.id(), 0).metNow());
            UUID other = RivalCityData.get(server).atlas(t.id()).get(5);
            data.put(data.standing(other, t.id(), 0).metNow());
            helper.assertTrue(GrandActs.forTestsRefusal(server, t, GrandAct.STONEFALL).isPresent() && GrandActs.forTestsRefusal(server, t, GrandAct.GOLDEN_WEEK).isEmpty(),
                    "Without a past, only what the town's own style gives: " + GrandActs.marks(server, t));
            GrandActs.forTestsPast(server, t.id(), p.getUUID(), LineageRules.Mark.values());

            var ship = f.vehicle(p.blockPosition(), VehiclePart.CART, VehiclePart.WHEELS);
            helper.assertTrue(GrandActs.forTestsCall(p, t, GrandAct.HARD_HULLS, null) && !ship.hurt(f.level().damageSources().generic(), 5) && ship.getHealth() == ship.getMaxHealth(), "Nothing harms its vehicles");
            ship.discard();

            RivalCities.addRelation(server, city, t.id(), -80, "test");
            helper.assertTrue(RivalCities.relation(server, data.get(city).orElseThrow(), t) < 0, "It dislikes the town");
            var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), helper.getLevel().registryAccess());
            ActRowPayload.STREAM_CODEC.encode(buf, GrandActs.forTestsRows(p, t));
            ActRowPayload rows = ActRowPayload.STREAM_CODEC.decode(buf);
            helper.assertTrue(rows.rows().size() == 10 && rows.cities() == 4 && rows.may() && rows.rows().getLast().any() && rows.rows().getLast().state() == ActRowPayload.State.CITIES, "Every act and a last one to come: " + rows);
            ActRowPayload.Row hulls = rows.rows().stream().filter(r -> r.act() == GrandAct.HARD_HULLS).findFirst().orElseThrow(), word = rows.rows().stream().filter(r -> r.act() == GrandAct.GOOD_WORD).findFirst().orElseThrow();
            helper.assertTrue(hulls.state() == ActRowPayload.State.RESTS && hulls.n() == 3 && hulls.on().isEmpty() && word.state() == ActRowPayload.State.READY && word.pays(), "One rests and one is ready: " + hulls + word);
            var standing = word.on().stream().filter(x -> x.city().equals(city)).findFirst().orElseThrow().changes().getFirst();
            helper.assertTrue(standing.before().band() < standing.after().band(), "It says what would be different: " + standing);
            helper.assertTrue(GrandActs.forTestsCall(p, t, GrandAct.GOOD_WORD, city) && RivalCities.relation(server, data.get(city).orElseThrow(), t) == 50, "A Good Word makes it a friend for a while");

            helper.assertTrue(GrandActs.forTestsCall(p, t, GrandAct.FAT_PURSE, city) && GrandActs.staysIn(server, city) && !GrandActs.calm(server, city), "It sends nobody out");
            helper.assertTrue(GrandActs.forTestsCall(p, t, GrandAct.DEAD_CALM, city) && GrandActs.calm(server, city), "Its work stops");
            helper.assertTrue(GrandActs.forTestsCall(p, t, GrandAct.DARK_SKY, city) && GrandActs.mood(server, data.get(city).orElseThrow()) <= 20, "Its people are angry");

            int guards = data.get(city).orElseThrow().guards(WorldClock.day(server));
            helper.assertTrue(GrandActs.forTestsCall(p, t, GrandAct.STONEFALL, city) && GrandActs.of(server, t.id()).waiting().isEmpty(), "Stonefall, with no siege to wait for");
            helper.assertTrue(CityLooks.ruins(server, city).size() == 4 && data.get(city).orElseThrow().guards(WorldClock.day(server)) == (guards + 1) / 2, "Four buildings and half its guards are down: " + CityLooks.ruins(server, city));
            helper.assertFalse(GrandActs.forTestsCall(p, t, GrandAct.STONEFALL, city), "Not again until it has rested");
            helper.assertTrue(GrandActs.of(server, t.id()).running().stream().anyMatch(r -> r.act() == GrandAct.STONEFALL && r.until() == WorldClock.day(server) + 1), "Its smoke stays until the next dawn");

            helper.assertTrue(GrandActs.paidOff(server, city, UUID.randomUUID()) && !GrandActs.paidOff(server, city, t.id()), "Nobody else's goods count there");
            helper.assertFalse(GrandActs.forTestsCall(p, t, GrandAct.BROKEN_GATES, city), "One big act in five days");
            GrandActs.forTestsRested(server, t.id());
            int before = RivalCities.relation(server, data.get(other).orElseThrow(), t);
            helper.assertTrue(GrandActs.forTestsCall(p, t, GrandAct.BROKEN_GATES, city), "Broken Gates");
            helper.assertTrue(data.existing(city, t.id()).orElseThrow().held().orElseThrow().kind() == HeldKind.OCCUPIED && CityLooks.standing(server, data.get(city).orElseThrow()) == 0, "takes the city, wrecked");
            int after = RivalCities.relation(server, data.get(other).orElseThrow(), t);
            helper.assertTrue(after <= Math.max(-100, before - 90) + 1, "and the others think the worse of it: " + before + " to " + after);
            helper.assertTrue(Money.fund(server, t.id()) == 200_000 - 2000 - 4000 - 4000 - 2000 - 16000 - 4000 - 16000, "All paid: " + Money.fund(server, t.id()));
        } finally {
            GrandActs.forget(server, t.id());
            Contest.forTestsForget(server, t.id());
            f.done();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "grand_acts_helps", timeoutTicks = 400)
    public static void theTrackerNamesTheActThatWouldHelp(GameTestHelper helper) {
        SiegeGameTests.Field f = SiegeGameTests.Field.of(helper, 14600);
        MinecraftServer server = f.server();
        ServerPlayer p = f.p();
        Town t = f.town();
        var data = RivalCityData.get(server);
        UUID city = f.city();
        try {
            Sieges.forTestsForget(server, city);
            win(server, t, HeldKind.PARTNER, HeldKind.PARTNER, HeldKind.PARTNER);
            data.put(data.standing(city, t.id(), 0).metNow());
            past(p, t);
            var goal = data.get(city);
            RivalCities.addRelation(server, city, t.id(), -80, "test");
            helper.assertTrue(ActCalls.now(p, t, goal, Optional.of(Bar.TRADE)).isEmpty(), "Nothing it can't pay for");
            Money.earnFund(server, t.id(), 200_000, TEST_MONEY);
            helper.assertTrue(ActCalls.now(p, t, goal, Optional.empty()).isEmpty(), "Nothing while no way is picked and all is well: " + ActCalls.now(p, t, goal, Optional.empty()));
            helps(helper, p, t, city, Bar.TRADE, GrandAct.GOOD_WORD);
            helps(helper, p, t, city, Bar.FORCE, GrandAct.BROKEN_GATES);
            helper.assertTrue(GrandActs.forTestsCall(p, t, GrandAct.GOOD_WORD, city), "A Good Word");
            helps(helper, p, t, city, Bar.TRADE, GrandAct.GOLDEN_WEEK);

            UUID mine = data.atlas(t.id()).get(1);
            data.setRace(mine, data.race(mine).set(Bar.SWAY, Races.nation(server, city), 3000));
            helps(helper, p, t, city, Bar.TRADE, GrandAct.GOLDEN_WEEK);
            ActCalls.forTestsLed(GrandActRules.LED_DAYS);
            helps(helper, p, t, city, Bar.TRADE, GrandAct.FAT_PURSE);

            var ship = f.vehicle(p.blockPosition(), VehiclePart.CART, VehiclePart.WHEELS);
            helper.assertTrue(ship.hurt(f.level().damageSources().genericKill(), 2), "It is struck");
            helps(helper, p, t, city, Bar.TRADE, GrandAct.FAT_PURSE);
            ship.setHealth(ship.getMaxHealth() * 0.4f);
            helps(helper, p, t, city, Bar.TRADE, GrandAct.HARD_HULLS);
            helper.assertTrue(GrandActs.forTestsCall(p, t, GrandAct.HARD_HULLS, null), "Hard Hulls");
            helps(helper, p, t, city, Bar.TRADE, GrandAct.FAT_PURSE);
            ship.discard();
        } finally {
            GrandActs.forget(server, t.id());
            Contest.forTestsForget(server, t.id());
            f.done();
        }
        helper.succeed();
    }

    private static void helps(GameTestHelper helper, ServerPlayer p, Town t, UUID city, Bar way, GrandAct act) {
        var now = ActCalls.now(p, t, RivalCityData.get(p.server).get(city), Optional.of(way));
        helper.assertTrue(now.equals(Optional.of(act)), "By " + way + " it is time for " + act + ": " + now);
    }

    @GameTest(template = "floor", batch = "grand_acts_war", timeoutTicks = 400)
    public static void anothersCityIsStruckOnlyInAWarForIt(GameTestHelper helper) {
        SiegeGameTests.Field f = SiegeGameTests.Field.of(helper, 12600);
        MinecraftServer server = f.server();
        ServerPlayer p = f.p();
        Town t = f.town(), other = new Town(UUID.randomUUID(), UUID.randomUUID(), "Rivalton", t.hall(), TownStyle.MERCANTILE, 14, 0);
        var data = RivalCityData.get(server);
        try {
            TownSavedData.get(server).put(other);
            data.addToAtlas(other.id(), f.city());
            spire(p, t, 100_000);
            win(server, t, HeldKind.OCCUPIED, HeldKind.OCCUPIED, HeldKind.PARTNER, HeldKind.KINDRED);
            helper.assertTrue(RivalCities.join(server, f.city(), other.id(), HeldKind.PARTNER, 80), "Rivalton holds the city");
            data.put(data.standing(f.city(), t.id(), 0).metNow());

            TownWars.forTestsSwitch = true;
            for (GrandAct a : GrandAct.values()) if (a.siege)
                helper.assertTrue(GrandActs.targets(server, t, a).isEmpty(), "Not without a war: " + a);
            helper.assertTrue(GrandActs.targets(server, t, GrandAct.GOLDEN_WEEK).stream().noneMatch(c -> c.id().equals(f.city()))
                    && GrandActs.targets(server, t, GrandAct.LAST_MARCH).stream().noneMatch(c -> c.id().equals(f.city())), "And never by the others");

            TownWars.forTestsWar(server, t.id(), other.id(), f.city(), WorldClock.day(server) - 1);
            Sieges.forTestsInWar(server, f.city());
            helper.assertTrue(GrandActs.forTestsCall(p, t, GrandAct.STONEFALL, f.city()), "In a war for the city it can be");
            helper.assertTrue(GrandActs.targets(server, t, GrandAct.LAST_MARCH).stream().noneMatch(c -> c.id().equals(f.city())), "A last act still can't");

            // The switch goes off before it falls: the siege is over, and so is the act.
            TownWars.forTestsSwitch = false;
            helper.assertTrue(GrandActs.targets(server, t, GrandAct.DARK_SKY).isEmpty(), "Off means off");
            f.night();
            GrandActs.forTestsTick(server);
            helper.assertTrue(Sieges.on(server, f.city()).isEmpty() && Money.fund(server, t.id()) == 100_000, "Paid back: " + Money.fund(server, t.id()));
            helper.assertTrue(data.existing(f.city(), other.id()).orElseThrow().holds(), "Rivalton keeps its city");
        } finally {
            TownWars.forTestsSwitch = null;
            TownWars.forTestsForget(server, t.id());
            Contest.forTestsForget(server, t.id());
            Contest.forTestsForget(server, other.id());
            GrandActs.forget(server, t.id());
            Spire.Data.get(server).forget(t.id());
            data.forgetTown(other.id());
            TownSavedData.get(server).remove(other.id());
            f.done();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "grand_acts_last", timeoutTicks = 400)
    public static void aLastActNeedsAVoteAndTakesOnlyCitiesNobodyHolds(GameTestHelper helper) {
        SiegeGameTests.Field f = SiegeGameTests.Field.of(helper, 13000);
        MinecraftServer server = f.server();
        ServerPlayer p = f.p(), mate = TestPlayers.mock(helper), third = TestPlayers.mock(helper);
        Town t = f.town(), other = new Town(UUID.randomUUID(), UUID.randomUUID(), "Rivalton", t.hall(), TownStyle.MERCANTILE, 14, 0);
        var data = RivalCityData.get(server);
        var towns = TownSavedData.get(server);
        try {
            team(server, p, mate, third);
            towns.put(other);
            spire(p, t, 100_000);
            // Three members: 11 cities. Seven held, one another town's, one taken in by the besieged one, and two alone.
            List<UUID> atlas = RivalCities.ensureRing(server, t);
            helper.assertTrue(atlas.size() == 11, "A ring for three: " + atlas.size());
            win(server, t, HeldKind.OCCUPIED, HeldKind.OCCUPIED, HeldKind.OCCUPIED, HeldKind.OCCUPIED);
            helper.assertTrue(GrandActs.forTestsRefusal(server, t, GrandAct.LAST_MARCH).isPresent(), "Four cities and the town are too few");
            win(server, t, HeldKind.OCCUPIED, HeldKind.OCCUPIED, HeldKind.OCCUPIED, HeldKind.OCCUPIED, HeldKind.PARTNER, HeldKind.PARTNER, HeldKind.PARTNER);
            UUID theirs = atlas.get(8);
            data.addToAtlas(other.id(), theirs);
            helper.assertTrue(RivalCities.join(server, theirs, other.id(), HeldKind.KINDRED, 40), "Another town holds one");
            helper.assertTrue(GrandActs.forTestsRefusal(server, t, GrandAct.GRAND_BARGAIN).isPresent(), "Force leads, not Trade");
            List<UUID> left = GrandActs.targets(server, t, GrandAct.LAST_MARCH).stream().map(c -> c.id()).toList();
            helper.assertTrue(left.size() == 3 && !left.contains(theirs) && left.contains(f.city()), "Three are left to take: " + left.size());

            helper.assertFalse(GrandActs.forTestsCall(mate, t, GrandAct.LAST_MARCH, null), "A citizen can't call it");
            helper.assertTrue(GrandActs.forTestsCall(p, t, GrandAct.LAST_MARCH, null) && GrandActs.forTestsVote(t.id()).isPresent(), "The leader calls the vote");
            helper.assertTrue(Money.fund(server, t.id()) == 100_000 && !RivalCities.heldByAnother(server, f.city(), other.id()), "Nothing is paid or taken yet");
            helper.assertFalse(GrandActs.forTestsCall(p, t, GrandAct.LAST_MARCH, null), "One vote at a time");
            GrandActs.forTestsTimeUp(server, t);
            helper.assertTrue(GrandActs.forTestsVote(t.id()).isEmpty() && GrandActs.of(server, t.id()).last().isEmpty() && Money.fund(server, t.id()) == 100_000, "No answer is a no");
            helper.assertFalse(GrandActs.forTestsCall(p, t, GrandAct.LAST_MARCH, null), "Not again on the same day");

            GrandActs.forget(server, t.id()); // as if a day had passed
            past(p, t);
            helper.assertTrue(GrandActs.forTestsCall(p, t, GrandAct.LAST_MARCH, null), "Called again");
            // While they vote, another town wins one of the three.
            UUID lost = left.stream().filter(c -> !c.equals(f.city())).findFirst().orElseThrow();
            helper.assertTrue(RivalCities.join(server, lost, other.id(), HeldKind.PARTNER, 90), "Rivalton wins one meanwhile");
            helper.assertTrue(GrandActs.forTestsAnswer(mate, true), "Two of three say yes");
            for (UUID c : left) helper.assertTrue(data.existing(c, t.id()).map(CityStanding::holds).orElse(false) != c.equals(lost), "Taken, but for the one Rivalton won");
            helper.assertTrue(data.existing(lost, other.id()).orElseThrow().holds() && data.existing(theirs, other.id()).orElseThrow().holds(), "Rivalton keeps both of its cities");
            CityStanding s = data.existing(f.city(), t.id()).orElseThrow();
            helper.assertTrue(s.held().orElseThrow().kind() == HeldKind.OCCUPIED && s.loyalty() == 50, "Held as if won by Force: " + s.loyalty());
            helper.assertTrue(Money.fund(server, t.id()) == 100_000 - 2 * 12_000, "Paid for two: " + Money.fund(server, t.id()));
            helper.assertTrue(Sieges.on(server, f.city()).isEmpty(), "The town's own siege there is over");
            helper.assertTrue(Spire.raised(server, t.id()) && Endings.of(server, t.id()).equals(java.util.Optional.of(Ending.LAST_ACT)), "The cities Rivalton holds are excused, so every banner is in and the stage ends");
            helper.assertTrue(GrandActs.forTestsRefusal(server, t, GrandAct.LAST_MARCH).isPresent() && GrandActs.of(server, t.id()).last().orElseThrow().act() == GrandAct.LAST_MARCH, "Once ever");
            helper.assertTrue(GrandActs.held(server, t).equals(new GrandActRules.Held(9, java.util.Map.of(Bar.FORCE, 6, Bar.TRADE, 3))), "Nine banners: " + GrandActs.held(server, t));
        } finally {
            for (ServerPlayer x : List.of(p, mate, third)) Teams.roster(server).leave(x.getUUID());
            GrandActs.forget(server, t.id());
            Spire.Data.get(server).forget(t.id());
            Contest.forTestsForget(server, t.id());
            Contest.forTestsForget(server, other.id());
            data.forgetTown(other.id());
            towns.remove(other.id());
            f.done();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "grand_acts_absorbed", timeoutTicks = 400)
    public static void aTownOfOneNeedsNoVoteAndAnAbsorbedCityJoins(GameTestHelper helper) {
        SiegeGameTests.Field f = SiegeGameTests.Field.of(helper, 13400);
        MinecraftServer server = f.server();
        ServerPlayer p = f.p();
        Town t = f.town();
        var data = RivalCityData.get(server);
        try {
            spire(p, t, 5_000);
            win(server, t, HeldKind.KINDRED, HeldKind.KINDRED, HeldKind.KINDRED, HeldKind.KINDRED, HeldKind.KINDRED, HeldKind.KINDRED);
            helper.assertFalse(GrandActs.forTestsCall(p, t, GrandAct.GREAT_CHORUS, null), "Too poor");
            dev.primordia.neoforge.network.EndingChoicePayload v = EndingChoice.forTestsView(p, t);
            helper.assertTrue(EndingChoice.open(server, t) && v.held() == 7 && v.all() == 8 && v.left().size() == 1 && v.act().equals("great_chorus") && v.price() == 12_000 && v.no().isEmpty() && !v.united() && v.aim().isEmpty(),
                    "Seven of eight, and the way most were won by: " + v);
            p.setData(dev.primordia.neoforge.Primordia.FORM, dev.primordia.neoforge.form.Forms.get(p).withStage(dev.primordia.core.stage.Stage.CIVILIZATION));
            // Its cities were handed to it, so there is nothing to govern, hear or hold here.
            for (CivLesson l : CivLesson.values()) if (l != CivLesson.ENDINGS) dev.primordia.neoforge.data.Journals.update(p, j -> j.learn(l.mark()));
            helper.assertTrue(CivLessons.open(p, CivLesson.ENDINGS), "Being shown them is a lesson: " + CivLessons.open(p));
            CivLessons.step(p, t);
            helper.assertTrue(CivHints.waiting(p) == 1 && !CivLessons.done(p, CivLesson.ENDINGS), "With one toast");
            helper.assertTrue(EndingChoice.open(p), "The screen opens");
            CivLessons.step(p, t);
            helper.assertTrue(CivLessons.done(p, CivLesson.ENDINGS) && CivHints.waiting(p) == 1, "Which is all there is to it");
            EndingChoice.press(p, "aim:union");
            var toUnion = dev.primordia.neoforge.civ.Towns.goals(server, t.id());
            helper.assertTrue(toUnion.get(0).text().startsWith("Make an ally") && toUnion.get(1).text().contains(v.left().get(0)), "Toward a union the tracker names who is left: " + toUnion);
            EndingChoice.press(p, "aim:last_act");
            helper.assertTrue(EndingChoice.aim(server, t).equals(java.util.Optional.of(Ending.LAST_ACT)) && !Spire.raised(server, t.id())
                    && dev.primordia.neoforge.civ.Towns.goals(server, t.id()).get(0).need() == 12_000, "Working toward one only sets the goal line: " + dev.primordia.neoforge.civ.Towns.goals(server, t.id()));
            Money.earnFund(server, t.id(), 10_000, TEST_MONEY);
            helper.assertTrue(dev.primordia.neoforge.civ.Towns.goals(server, t.id()).get(0).text().contains("is ready"), "Once it can be paid it is ready: " + dev.primordia.neoforge.civ.Towns.goals(server, t.id()));
            RivalActs.Data.get(server).forTestsAbsorb(UUID.randomUUID(), f.city());
            helper.assertTrue(RivalActs.absorbedAway(server, f.city(), t.id()), "A city from outside the Atlas took it in");
            helper.assertTrue(GrandActs.forTestsCall(p, t, GrandAct.GREAT_CHORUS, null), "The leader of a town of one calls it");
            CityStanding s = data.existing(f.city(), t.id()).orElseThrow();
            helper.assertTrue(s.held().map(h -> h.kind() == HeldKind.KINDRED).orElse(false) && s.loyalty() == 100, "It joins at once, as Befriended");
            helper.assertTrue(Spire.count(server, t).full() && Spire.raised(server, t.id()) && Money.fund(server, t.id()) == 3_000, "Every banner is in, so the stage ends with it");
            helper.assertTrue(Endings.of(server, t.id()).equals(java.util.Optional.of(Ending.LAST_ACT)), "By a last act");
            helper.assertTrue(Spire.Data.get(server).gifts(t.id()).taken().equals(java.util.Set.of(f.city())), "The city it took is known");
            for (int i = 0; i < 2; i++) dev.primordia.neoforge.voyage.EndingGifts.forTestsPad(server, t);
            var back = dev.primordia.neoforge.voyage.Voyage.Data.get(server).depot(t.id());
            helper.assertTrue(back.equals(java.util.Map.of("minecraft:iron_block", 1, "minecraft:obsidian", 2)), "Half of the Launch Pad comes back, once: " + back);
            dev.primordia.neoforge.voyage.EndingGifts.forTestsClear(server, t.id());
            Spire.Data.get(server).forget(t.id());
            Spire.forTestsEnded(server, t.id(), Ending.LAST_ACT); // as a world of 0.47.0 has it: the ending is kept, and nothing about gifts
            var voyage = dev.primordia.neoforge.voyage.Voyage.Data.get(server);
            voyage.setPad(t.id(), new dev.primordia.neoforge.voyage.Voyage.Site(t.hall().dim(), new net.minecraft.core.BlockPos(t.hall().x(), t.hall().y(), t.hall().z())));
            dev.primordia.neoforge.voyage.EndingGifts.dawn(server);
            helper.assertTrue(voyage.depot(t.id()).getOrDefault("minecraft:obsidian", 0) == 2 && Spire.Data.get(server).gifts(t.id()).taken().contains(f.city()),
                    "The next dawn makes up for it: " + voyage.depot(t.id()) + ", " + Spire.Data.get(server).gifts(t.id()).taken());
            dev.primordia.neoforge.voyage.EndingGifts.forTestsClear(server, t.id());
            Spire.Data.get(server).forget(t.id());
            Spire.forTestsRaised(server, t.id(), true); // as a world from before the ending was kept has it
            helper.assertTrue(Endings.old(server, t.id()) && Endings.of(server, t.id()).equals(java.util.Optional.of(Ending.LAST_ACT)), "An old world tells it by the act");
        } finally {
            RivalActs.Data.get(server).free(f.city());
            GrandActs.forget(server, t.id());
            Spire.Data.get(server).forget(t.id());
            f.done();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "grand_acts_refund", timeoutTicks = 400)
    public static void aStewardAloneCantCallItAndACityThatDoesntJoinIsPaidBack(GameTestHelper helper) {
        SiegeGameTests.Field f = SiegeGameTests.Field.of(helper, 13800);
        MinecraftServer server = f.server();
        ServerPlayer p = f.p();
        Town t = f.town(), other = new Town(UUID.randomUUID(), UUID.randomUUID(), "Rivalton", t.hall(), TownStyle.MERCANTILE, 14, 0);
        UUID away = UUID.randomUUID();
        var data = RivalCityData.get(server);
        var towns = TownSavedData.get(server);
        List<UUID> left = new ArrayList<>();
        // The moment the first city joins, another town wins the last one.
        java.util.function.Consumer<CityEvent.Joined> thief = e -> {
            if (e.getTown().equals(t.id()) && left.size() > 1 && e.getCity().equals(left.get(0))) RivalCities.join(server, left.get(left.size() - 1), other.id(), HeldKind.PARTNER, 90);
        };
        try {
            Teams.roster(server).restore(UUID.randomUUID(), List.of(p.getUUID(), away), "Actors", p.getUUID());
            dev.primordia.neoforge.civ.Roles.Data.get(server).grew(away);
            towns.put(other);
            spire(p, t, 100_000);
            RivalCities.ensureRing(server, t);
            win(server, t, HeldKind.OCCUPIED, HeldKind.OCCUPIED, HeldKind.OCCUPIED, HeldKind.OCCUPIED, HeldKind.OCCUPIED, HeldKind.OCCUPIED);
            GrandActs.targets(server, t, GrandAct.LAST_MARCH).forEach(c -> left.add(c.id()));
            helper.assertTrue(left.size() == 3, "Three left: " + left.size());

            Town led = new Town(t.id(), away, t.name(), t.hall(), t.style(), t.citizensAtFounding(), t.foundedDay(), t.level());
            towns.put(led);
            helper.assertFalse(GrandActs.forTestsCall(p, led, GrandAct.LAST_MARCH, null), "Not a steward with nobody else on");
            helper.assertTrue(GrandActs.forTestsVote(t.id()).isEmpty() && GrandActs.of(server, t.id()).last().isEmpty(), "No vote, nothing used");
            towns.put(t);

            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.NORMAL, false, CityEvent.Joined.class, thief);
            helper.assertTrue(GrandActs.forTestsCall(p, t, GrandAct.LAST_MARCH, null), "Their leader may, alone");
            helper.assertTrue(data.existing(left.get(0), t.id()).orElseThrow().holds() && data.existing(left.get(1), t.id()).orElseThrow().holds()
                    && data.existing(left.get(2), other.id()).orElseThrow().holds() && !data.existing(left.get(2), t.id()).map(CityStanding::holds).orElse(false), "Two join, the third is another town's");
            helper.assertTrue(Money.fund(server, t.id()) == 100_000 - 2 * 12_000, "Only two are paid for: " + Money.fund(server, t.id()));
        } finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(thief);
            Teams.roster(server).leave(p.getUUID());
            Teams.roster(server).leave(away);
            GrandActs.forget(server, t.id());
            Spire.Data.get(server).forget(t.id());
            Contest.forTestsForget(server, t.id());
            Contest.forTestsForget(server, other.id());
            data.forgetTown(other.id());
            towns.remove(other.id());
            f.done();
        }
        helper.succeed();
    }

    private static void team(MinecraftServer server, ServerPlayer... players) {
        List<UUID> ids = new ArrayList<>();
        for (ServerPlayer p : players) ids.add(p.getUUID());
        Teams.roster(server).restore(UUID.randomUUID(), ids, "Actors", ids.get(0));
        ids.forEach(dev.primordia.neoforge.civ.Roles.Data.get(server)::grew); // an Atlas grows for those who came to Civilization
    }
}
