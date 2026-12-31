package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownGoods;
import dev.primordia.core.civ.mood.MoodState;
import dev.primordia.core.civ.mood.MoodValue;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.companion.StatusBoard;
import dev.primordia.core.job.DayRoutine;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Moods;
import dev.primordia.neoforge.civ.TownBuildings;
import dev.primordia.neoforge.civ.TownChests;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/** Town moods in the world (docs/town-mood.md). The rules themselves are in {@code MoodTests}. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class MoodGameTests {
    private MoodGameTests() {}

    /** A founded town with {@code n} citizens beside its Hall, all idle. */
    static List<CreatureEntity> citizens(GameTestHelper helper, Tribe t, ServerPlayer p, int n) {
        List<CreatureEntity> out = new ArrayList<>();
        List<TribeMember> members = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1 + i, 1, 6));
            c.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
            Ownership.assign(c, Owner.settlement(t.id()));
            out.add(c);
            members.add(new TribeMember(c.getUUID(), TribeMember.Kind.KIN, Roles.IDLE, 1));
        }
        TribeSavedData.get(p.server).put(new Tribe(t.id(), t.chief(), t.name(), t.totem(), t.copy(), 0, members, 0, 0, t.finishedHuts(),
                t.freeHatched(), Long.MAX_VALUE, 0, t.foundedDay(), n));
        return out;
    }

    private static MoodState protest(double mood, long day) {
        return new MoodState(mood, 0, 4, TownMood.Civic.NONE, MoodState.Timed.NONE,
                new MoodState.Unrest(MoodState.Kind.PROTEST, day, 0, false, TownMood.Source.FOOD, -15), java.util.Optional.empty());
    }

    /** With no food the mood falls day by day until citizens stand in the square at noon with signs; a promise sends them home. */
    @GameTest(template = "floor", batch = "town_mood_protest", timeoutTicks = 500) // own batch: it moves the clock
    public static void hungryCitizensProtestAtNoon(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper), stranger = TestPlayers.mock(helper);
        Tribe tribe = TownGameTests.chief(helper, p);
        dev.primordia.neoforge.stage.Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), "Moodhold").orElseThrow();
        List<CreatureEntity> kin = citizens(helper, tribe, p, 4);
        var server = p.server;
        TownSavedData data = TownSavedData.get(server);
        helper.assertTrue(data.mood(town.id()).equals(MoodState.NEW), "A new town is neutral");

        int days = 0;
        while (data.mood(town.id()).unrest().kind() == MoodState.Kind.CALM && days++ < 40) {
            if (data.mood(town.id()).mood() > 35 && days > 3) data.putMood(town.id(), MoodState.of(30)); // the slow way down is MoodTests'
            data.tickOnlineDay(town.id());
            Moods.dawn(server, town);
        }
        MoodState s = data.mood(town.id());
        helper.assertTrue(s.unrest().kind() == MoodState.Kind.PROTEST && s.unrest().cause() == TownMood.Source.FOOD, "Weary for days, they protest for food: " + s);

        var level = helper.getLevel();
        long was = level.getDayTime(), day = was - Math.floorMod(was, 24_000L);
        level.setDayTime(day + 3_000);
        Moods.tick(server, town);
        helper.assertTrue(kin.stream().noneMatch(c -> Moods.square(town.id(), c.getUUID()).isPresent()), "Not before noon");
        level.setDayTime(day + 7_000);
        Moods.tick(server, town);
        List<CreatureEntity> out = kin.stream().filter(c -> Moods.square(town.id(), c.getUUID()).isPresent()).toList();
        helper.assertTrue(out.size() == 2, "Two of four stand in the square: " + out.size());
        helper.assertTrue(Moods.showing(server, town.id()) == dev.primordia.core.moment.SquareShow.Kind.PROTEST, "With signs round the Hall");
        helper.succeedWhen(() -> {
            level.setDayTime(day + 7_000);
            for (CreatureEntity c : out) {
                helper.assertTrue(c.tribeTool().equals(Moods.SIGN), "It holds a sign");
                helper.assertTrue(c.status().reason() == StatusBoard.Reason.MOOD && c.status().detail().equals("food"), "It shows what is missing: " + c.status());
            }
            Moods.tick(server, town);
            helper.assertTrue(data.mood(town.id()).unrest().held(), "It stood where a member could see it");
            helper.assertTrue(!Moods.promise(stranger, town) && data.mood(town.id()).promise().isEmpty(), "A player of no part in the town can't promise for it");
            helper.assertTrue(!Moods.party(stranger, town), "Nor throw its party");
            helper.assertTrue(Moods.promise(p, town), "The leader promises food");
            helper.assertTrue(Moods.showing(server, town.id()) == dev.primordia.core.moment.SquareShow.Kind.NONE, "The signs come down");
            for (CreatureEntity c : out)
                helper.assertTrue(DayRoutine.Doing.PROTEST != dev.primordia.neoforge.tribe.TribeDay.doing(c, TribeSavedData.get(server).get(tribe.id()).orElseThrow()), "They go home");
            level.setDayTime(was);
            TownGameTests.cleanUp(helper, tribe);
        });
    }

    /** A party doubles the wealth a happy town's chests take in and a riot halves an unhappy one's; a party costs food and money. */
    @GameTest(template = "floor", batch = "town_mood_pay", timeoutTicks = 100) // own batch: it moves the clock
    public static void partiesDoubleWealthAndRiotsHalveIt(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = TownGameTests.chief(helper, p);
        dev.primordia.neoforge.stage.Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), "Feasthold").orElseThrow();
        citizens(helper, tribe, p, 5);
        var server = p.server;
        var level = helper.getLevel();
        long was = level.getDayTime();
        level.setDayTime(was - Math.floorMod(was, 24_000L) + 3_000);
        TownSavedData data = TownSavedData.get(server);
        data.tickOnlineDay(town.id());
        int usual = TownGoods.dailyCap(Resource.WEALTH, TownChests.capCitizens(server, town.id()), TownChests.players(server, town.id()));
        data.putMood(town.id(), MoodState.of(60));
        helper.assertTrue(TownChests.room(server, town.id(), Resource.WEALTH) == usual, "A content town takes in the usual wealth");

        helper.assertTrue(!Moods.party(p, town), "No party without food");
        Tribes.storeFood(server, tribe.id(), 60);
        int food = TribeSavedData.get(server).get(tribe.id()).orElseThrow().food();
        Money.earn(p, 5_000, dev.primordia.core.money.MoneyRules.DEBUG);
        int money = Money.balance(p);
        helper.assertTrue(Moods.party(p, town), "A party is thrown");
        helper.assertTrue(Moods.showing(server, town.id()) == dev.primordia.core.moment.SquareShow.Kind.PARTY, "With lanterns over the square");
        helper.assertTrue(TribeSavedData.get(server).get(tribe.id()).orElseThrow().food() == food - MoodValue.PARTY_FOOD.whole()
                && Money.balance(p) == money - MoodValue.PARTY_CREDITS.whole(), "It costs food and money");
        helper.assertTrue(TownChests.room(server, town.id(), Resource.WEALTH) == 2 * usual, "Twice the wealth on a party's day");
        helper.assertTrue(!Moods.party(p, town) && Money.balance(p) == money - MoodValue.PARTY_CREDITS.whole(), "One party every few days");

        long online = data.onlineDays(town.id());
        data.putMood(town.id(), new MoodState(40, 0, 0, TownMood.Civic.NONE, MoodState.Timed.NONE,
                new MoodState.Unrest(MoodState.Kind.RIOT, online, 3, false, TownMood.Source.FOOD, -15), java.util.Optional.empty()));
        double pay = 0.5;
        helper.assertTrue(Math.abs(Moods.pay(server, town) - pay) < 1e-9 && TownChests.room(server, town.id(), Resource.WEALTH) == Math.max(1, Math.round(usual * pay)),
                "Half of an unhappy town's in a riot: " + Moods.pay(server, town));
        helper.assertTrue(!Moods.promise(p, town) && !Moods.party(p, town), "A riot isn't talked down");

        // A protest ends with the party, and what was saved reads back the same.
        data.putMood(town.id(), protest(30, online));
        helper.assertTrue(Moods.party(p, town) && data.mood(town.id()).unrest().kind() == MoodState.Kind.CALM, "A party ends a protest");
        CompoundTag saved = data.save(new CompoundTag(), server.registryAccess());
        TownSavedData back = TownSavedData.FACTORY.deserializer().apply(saved, server.registryAccess());
        helper.assertTrue(back.mood(town.id()).equals(data.mood(town.id())), "The mood survives a restart: " + back.mood(town.id()));

        // Before moods, no town had one: they start a little happy.
        CompoundTag old = saved.copy();
        old.remove("Moods");
        CompoundTag now = SaveFormats.TOWNS.upgrade(1, old);
        helper.assertTrue(now.getList("Moods", Tag.TAG_COMPOUND).size() == now.getList("Towns", Tag.TAG_COMPOUND).size()
                && TownSavedData.KIND.factory().deserializer().apply(dev.primordia.neoforge.save.Versioned.stamp(now, SaveFormats.TOWNS), server.registryAccess())
                .mood(town.id()).equals(MoodState.of(60)), "Towns from before start at 60");

        // Before moods had six sources, citizens could protest for work: they go home, and the mood is as it was.
        CompoundTag five = saved.copy(), mood = null;
        for (Tag m : five.getList("Moods", Tag.TAG_COMPOUND)) if (((CompoundTag) m).getUUID("Town").equals(town.id())) mood = (CompoundTag) m;
        CompoundTag unrest = new CompoundTag(), promise = new CompoundTag();
        unrest.putString("Kind", "PROTEST");
        unrest.putString("Cause", "WORK");
        unrest.putInt("Value", -10);
        promise.putString("Source", "WORK");
        mood.putDouble("Mood", 27);
        mood.putInt("Low", 4);
        mood.putBoolean("Walls", true);
        mood.put("Unrest", unrest);
        mood.put("Promise", promise);
        MoodState kept = TownSavedData.KIND.factory().deserializer().apply(dev.primordia.neoforge.save.Versioned.stamp(SaveFormats.TOWNS.upgrade(4, five), SaveFormats.TOWNS), server.registryAccess()).mood(town.id());
        helper.assertTrue(kept.mood() == 27 && kept.unrest().equals(MoodState.Unrest.NONE) && kept.low() == 0 && kept.promise().isEmpty(), "A protest for work is over, the mood kept: " + kept);
        level.setDayTime(was);
        TownGameTests.cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A Fountain is paid for, built with its water in, and counts once in the mood, and lamps of its own aren't counted twice. */
    @GameTest(template = "floor", batch = "town_civic_objects", timeoutTicks = 200)
    public static void aFountainPleasesOnceItStands(GameTestHelper helper) {
        TownLookGameTests.Place at = TownLookGameTests.place(helper, 11400); // clean ground, away from the other tests' walls
        at.people(6);
        ServerPlayer p = at.leader();
        Town town = at.town();
        ServerLevel level = at.level();
        var server = p.server;
        TownSavedData data = TownSavedData.get(server);
        for (var k : dev.primordia.core.civ.TownBuilding.values())
            helper.assertTrue(dev.primordia.neoforge.work.Blueprints.get(k.blueprint()).isPresent(), "A blueprint for the " + k.displayName);

        data.putLedger(town.id(), data.ledger(town.id()).receive(Resource.MATERIALS, 100));
        long before = data.ledger(town.id()).amount(Resource.MATERIALS);
        BlockPos plot = at.hall().offset(14, 0, 7);
        var order = TownBuildings.place(p, level, dev.primordia.core.civ.TownBuilding.FOUNTAIN, plot).orElseThrow();
        helper.assertTrue(before - data.ledger(town.id()).amount(Resource.MATERIALS) == dev.primordia.core.civ.TownBuilding.FOUNTAIN.materials, "It is paid from the stockpile");
        helper.assertTrue(row(server, town, TownMood.Source.CIVIC).have() == 0, "It pleases nobody before it stands");
        var bp = dev.primordia.neoforge.work.Blueprints.get(order.blueprint()).orElseThrow();
        dev.primordia.neoforge.work.Building.placeAll(level, bp, new BlockPos(order.x(), order.y(), order.z()), order.turns());
        int water = 0;
        for (var c : dev.primordia.neoforge.work.Building.steps(bp, order.turns()))
            if (c.id().equals("minecraft:water") && level.getFluidState(dev.primordia.neoforge.work.Building.posOf(order, c)).isSource()) water++;
        helper.assertTrue(water == 8, "Its basin holds water: " + water);
        data.putBuilding(town.id(), data.buildings(town.id()).get(0).finished());
        helper.assertTrue(row(server, town, TownMood.Source.CIVIC).have() == 1, "It counts once it stands");
        TownMood.Civic round = Moods.scan(server, town, TownMood.Civic.NONE);
        data.removeBuilding(town.id(), order.id());
        helper.assertTrue(Moods.scan(server, town, TownMood.Civic.NONE).all() > round.all(), "Its own lamp and stonework weren't counted beside it");

        for (var b : data.buildings(town.id())) data.removeBuilding(town.id(), b.order());
        dev.primordia.neoforge.work.Building.takeDown(level, order);
        order.retire();
        TownLookGameTests.done(helper, at);
    }

    private static TownMood.Row row(net.minecraft.server.MinecraftServer server, Town town, TownMood.Source s) {
        return Moods.rows(server, town).stream().filter(r -> r.source() == s).findFirst().orElseThrow();
    }

    /** Nobody of the town is on: its mood doesn't move. */
    @GameTest(template = "floor", batch = "town_mood_offline")
    public static void anOfflineTownsMoodStandsStill(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = TownGameTests.chief(helper, p);
        dev.primordia.neoforge.stage.Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), "Stillhold").orElseThrow();
        TownSavedData data = TownSavedData.get(p.server);
        MoodState before = protest(30, 0);
        data.putMood(town.id(), before);
        java.util.UUID away = java.util.UUID.randomUUID(); // a leader who isn't here
        data.put(new Town(town.id(), away, town.name(), town.hall(), town.style(), town.citizensAtFounding(), town.foundedDay(), town.level()));
        long days = data.onlineDays(town.id());
        dev.primordia.neoforge.civ.ClaimPosts.newDay(p.server);
        Moods.tick(p.server, data.get(town.id()).orElseThrow());
        helper.assertTrue(data.onlineDays(town.id()) == days && data.mood(town.id()).equals(before), "Nothing changed while they were away: " + data.mood(town.id()));
        TownGameTests.cleanUp(helper, tribe);
        helper.succeed();
    }
}
