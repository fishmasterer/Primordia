package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.mood.MoodState;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.rival.CityMissions;
import dev.primordia.core.civ.rival.CityMissions.Kind;
import dev.primordia.core.civ.rival.CityMissions.Mission;
import dev.primordia.core.civ.rival.CityMissions.State;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Moods;
import dev.primordia.neoforge.civ.SellBack;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.rival.CityAsks;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.TraderEscort;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.stage.Stages;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** What cities ask of a town, in the world (docs/city-missions.md). The rules themselves are in {@code CityMissionTests}. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class CityMissionGameTests {
    private CityMissionGameTests() {}

    /** A town, and the nearest cities of its ring, standing as if they were built a little way off. */
    private record Place(ServerPlayer p, MinecraftServer server, Tribe tribe, Town town, List<UUID> ring) {
        RivalCity city(int i) {
            return RivalCityData.get(server).get(ring.get(i)).orElseThrow();
        }

        State state(int i) {
            List<Mission> l = CityAsks.all(server, town.id()).stream().filter(m -> m.giver().equals(ring.get(i))).toList();
            return l.get(l.size() - 1).state();
        }

        int relation(int i) {
            return RivalCities.relation(server, city(i), town);
        }

        BlockPos hall() {
            return new BlockPos(town.hall().x(), town.hall().y(), town.hall().z());
        }
    }

    private static Place place(GameTestHelper helper, String name) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        Town t = Towns.found(p, TownGameTests.hall(helper, p), name).orElseThrow();
        List<UUID> ring = RivalCities.ensureRing(p.server, t);
        RivalCityData data = RivalCityData.get(p.server);
        for (UUID id : ring) data.get(id).ifPresent(c -> data.put(c.at(c.x(), 64, c.z())));
        return new Place(p, p.server, tribe, t, ring);
    }

    /** A delivery is taken from as many stacks as it needs, pays the fund once and lifts the relation; one never made costs it. */
    @GameTest(template = "floor", batch = "mission_deliver")
    public static void aDeliveryPaysOnceAndALateOneCosts(GameTestHelper helper) {
        Place w = place(helper, "Askhold");
        CityAsks.forTestsTake(w.server, w.town, w.city(0), Kind.DELIVER, "minecraft:sand", BlockPos.ZERO);
        CityAsks.forTestsTake(w.server, w.town, w.city(1), Kind.DELIVER, "minecraft:sand", BlockPos.ZERO);
        int relation = w.relation(0), other = w.relation(1), fund = Money.fund(w.server, w.town.id());
        w.p.getInventory().add(new ItemStack(Items.SAND, 10));
        helper.assertTrue(!CityAsks.handOver(w.p, w.city(0), w.town) && w.p.getInventory().countItem(Items.SAND) == 10, "Ten are too few, and stay yours");
        w.p.getInventory().items.set(20, new ItemStack(Items.SAND, 10));
        helper.assertTrue(CityAsks.handOver(w.p, w.city(0), w.town) && w.p.getInventory().countItem(Items.SAND) == 4, "Sixteen from two stacks");
        int pay = SellBack.difficulty(w.server).pays(CityMissions.pay(Kind.DELIVER));
        helper.assertTrue(w.state(0) == State.DONE && Money.fund(w.server, w.town.id()) == fund + pay, "The fund is paid " + pay);
        helper.assertTrue(w.relation(0) == relation + 5, "and the city likes the town more: " + relation + " to " + w.relation(0));
        w.p.getInventory().add(new ItemStack(Items.SAND, 32));
        helper.assertTrue(!CityAsks.handOver(w.p, w.city(0), w.town) && Money.fund(w.server, w.town.id()) == fund + pay, "Only once");
        helper.assertTrue(CityAsks.goals(w.server, w.town.id()).size() == 1, "The other is still on the tracker");
        for (int i = 0; i < 3; i++) {
            TownSavedData.get(w.server).tickOnlineDay(w.town.id());
            CityAsks.dawn(w.server, w.town);
        }
        helper.assertTrue(w.state(1) == State.ACTIVE, "Its last day");
        TownSavedData.get(w.server).tickOnlineDay(w.town.id());
        CityAsks.dawn(w.server, w.town);
        helper.assertTrue(w.state(1) == State.FAILED && w.relation(1) == other - 10, "Late: " + w.state(1) + ", " + other + " to " + w.relation(1));
        TownGameTests.cleanUp(helper, w.tribe);
        helper.succeed();
    }

    /** What the chief asks is the same each time, is not asked again once turned down, and only those who may spend the fund turn it down. */
    @GameTest(template = "floor", batch = "mission_offer")
    public static void aChiefAsksOnceInItsDays(GameTestHelper helper) {
        Place w = place(helper, "Hearhold");
        ServerPlayer stranger = TestPlayers.mock(helper);
        for (int i = 0; i < w.ring.size(); i++) RivalCities.addRelation(w.server, w.ring.get(i), w.town.id(), 40 - w.relation(i), "a test");
        int asked = -1;
        for (int day = 0; day < 30 && asked < 0; day++) {
            for (int i = 0; i < w.ring.size() && asked < 0; i++) if (CityAsks.offer(w.server, w.city(i), w.town).isPresent()) asked = i;
            if (asked < 0) TownSavedData.get(w.server).tickOnlineDay(w.town.id());
        }
        helper.assertTrue(asked >= 0, "Some city asks for something within thirty days");
        RivalCity c = w.city(asked);
        helper.assertTrue(CityAsks.offer(w.server, c, w.town).equals(CityAsks.offer(w.server, c, w.town)), "The same ask");
        helper.assertTrue(!CityAsks.refuse(stranger, c, w.town) && CityAsks.offer(w.server, c, w.town).isPresent(), "Someone from elsewhere can't turn it down");
        int relation = w.relation(asked);
        helper.assertTrue(CityAsks.refuse(w.p, c, w.town) && w.relation(asked) == relation - 1, "Turned down, for a little of the city's favour");
        helper.assertTrue(CityAsks.offer(w.server, c, w.town).isEmpty() && !CityAsks.accept(w.p, c, w.town, w.hall()), "and not asked again in these days");
        TownGameTests.cleanUp(helper, w.tribe);
        helper.succeed();
    }

    /** The trader walks after a member to the Hall, and the city pays. */
    @GameTest(template = "floor", batch = "mission_escort", timeoutTicks = 600)
    public static void aTraderIsSeenToTheHall(GameTestHelper helper) {
        Place w = place(helper, "Walkhold");
        var level = helper.getLevel();
        BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, w.hall().offset(14, 0, 0));
        w.p.moveTo(w.hall().getX() + 2.5, w.hall().getY(), w.hall().getZ() + 0.5);
        CityAsks.forTestsTake(w.server, w.town, w.city(0), Kind.ESCORT, "", at);
        int fund = Money.fund(w.server, w.town.id());
        boolean[] seen = {false};
        helper.onEachTick(() -> TraderEscort.trader(w.town.id(), w.ring.get(0)).ifPresent(e -> seen[0] = true));
        helper.succeedWhen(() -> {
            helper.assertTrue(seen[0], "The trader is not on the road yet");
            helper.assertTrue(w.state(0) == State.DONE, "Not there yet: " + TraderEscort.trader(w.town.id(), w.ring.get(0)).map(e -> e.position().toString()).orElse("gone"));
            helper.assertTrue(Money.fund(w.server, w.town.id()) > fund, "Paid");
            TownGameTests.cleanUp(helper, w.tribe);
        });
    }

    /** Robbers go for the trader; no player can hurt it, and if it dies the city holds it against the town. */
    @GameTest(template = "floor", batch = "mission_escort_lost", timeoutTicks = 200)
    public static void aLostTraderIsHeldAgainstTheTown(GameTestHelper helper) {
        Place w = place(helper, "Losthold");
        var level = helper.getLevel();
        BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, w.hall().offset(30, 0, 0));
        w.p.moveTo(at.getX() + 1.5, at.getY(), at.getZ() + 0.5);
        CityAsks.forTestsTake(w.server, w.town, w.city(0), Kind.ESCORT, "", at);
        int relation = w.relation(0);
        helper.runAfterDelay(15, () -> {
            var trader = TraderEscort.trader(w.town.id(), w.ring.get(0)).orElseThrow();
            float health = trader.getHealth();
            trader.hurt(level.damageSources().playerAttack(w.p), 5);
            helper.assertTrue(trader.getHealth() == health, "A member's stray swing does nothing");
            TraderEscort.forTestsAmbush(level, w.town, w.ring.get(0), w.city(1));
            var robbers = TraderEscort.robbers(w.town.id(), w.ring.get(0));
            helper.assertTrue(robbers.size() >= 2 && robbers.stream().allMatch(r -> r.getTarget() == trader), "Robbers are after it: " + robbers.size());
            trader.hurt(level.damageSources().genericKill(), 100_000);
            helper.assertTrue(w.state(0) == State.FAILED && w.relation(0) == relation - 10, "Lost: " + w.state(0));
            helper.assertTrue(robbers.stream().allMatch(net.minecraft.world.entity.Entity::isRemoved), "The robbers go");
            TownGameTests.cleanUp(helper, w.tribe);
            helper.succeed();
        });
    }

    /** A city taken by force, and a festival with its guest of honour, are what was asked; taken by other means, the ask is void. */
    @GameTest(template = "floor", batch = "mission_siege")
    public static void aWarAndAFestivalAreSeenToBeDone(GameTestHelper helper) {
        Place w = place(helper, "Warhold");
        CityAsks.forTestsTake(w.server, w.town, w.city(0), Kind.SIEGE, w.ring.get(2).toString(), BlockPos.ZERO);
        CityAsks.forTestsTake(w.server, w.town, w.city(1), Kind.SIEGE, w.ring.get(3).toString(), BlockPos.ZERO);
        CityAsks.forTestsTake(w.server, w.town, w.city(4), Kind.FESTIVAL, "", BlockPos.ZERO);
        helper.assertTrue(RivalCities.join(w.server, w.ring.get(2), w.town.id(), HeldKind.OCCUPIED, 40) && w.state(0) == State.DONE, "Taken by force");
        helper.assertTrue(RivalCities.join(w.server, w.ring.get(3), w.town.id(), HeldKind.PARTNER, 60) && w.state(1) == State.CLOSED, "Won over: nobody's fault");
        CityAsks.festival(w.server, w.town, Set.of(w.ring.get(4)), 0);
        CityAsks.festival(w.server, w.town, Set.of(w.ring.get(1)), 5);
        helper.assertTrue(w.state(4) == State.ACTIVE, "A festival with no star, or without the city, is not enough");
        CityAsks.festival(w.server, w.town, Set.of(w.ring.get(4)), 1);
        helper.assertTrue(w.state(4) == State.DONE, "Its guest of honour, and a star");
        TownGameTests.cleanUp(helper, w.tribe);
        helper.succeed();
    }

    /** Unhappy citizens ask for what they miss most; putting it right lifts the mood a band at once. */
    @GameTest(template = "floor", batch = "mission_spirits")
    public static void unhappyCitizensAskForWhatTheyMiss(GameTestHelper helper) {
        Place w = place(helper, "Glumhold");
        MoodGameTests.citizens(helper, w.tribe, w.p, 4); // and nothing to eat
        TownSavedData data = TownSavedData.get(w.server);
        data.putMood(w.town.id(), MoodState.of(60));
        CityAsks.dawn(w.server, w.town);
        helper.assertTrue(CityAsks.all(w.server, w.town.id()).isEmpty(), "A content town asks nothing");
        data.putMood(w.town.id(), MoodState.of(25));
        CityAsks.dawn(w.server, w.town);
        CityAsks.dawn(w.server, w.town);
        List<Mission> all = CityAsks.all(w.server, w.town.id());
        helper.assertTrue(all.size() == 1 && all.get(0).kind() == Kind.SPIRITS && all.get(0).from() < 0, "One mission: " + all);
        List<TownMood.Row> rows = Moods.rows(w.server, w.town);
        MoodState s = data.mood(w.town.id());
        helper.assertTrue(CityAsks.cheered(w.server, w.town, s, rows).isEmpty(), "Nothing is put right yet");
        List<TownMood.Row> better = rows.stream().map(r -> r.source().id().equals(all.get(0).target()) ? new TownMood.Row(r.source(), 0, r.have(), r.need()) : r).toList();
        helper.assertTrue(CityAsks.cheered(w.server, w.town, s, better).orElseThrow().band() == TownMood.Band.RESTLESS, "Up from Weary to Restless");
        helper.assertTrue(CityAsks.cheered(w.server, w.town, s, better).isEmpty(), "Once");
        CityAsks.dawn(w.server, w.town);
        helper.assertTrue(CityAsks.all(w.server, w.town.id()).stream().noneMatch(Mission::active), "and not again in the same days");
        TownGameTests.cleanUp(helper, w.tribe);
        helper.succeed();
    }
}
