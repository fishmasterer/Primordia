package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.PledgeRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.TownName;
import dev.primordia.core.civ.rival.VillageRules;
import dev.primordia.core.civ.rival.Voice;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.Castles;
import dev.primordia.neoforge.civ.rival.CityVoices;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.Dealings;
import dev.primordia.neoforge.civ.rival.Markets;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.rival.TownNames;
import dev.primordia.neoforge.civ.war.LordCaptives;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.tribe.Pledges;
import dev.primordia.neoforge.tribe.RivalMusic;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.VillageRaids;
import dev.primordia.neoforge.tribe.Villages;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The tribes that belong to rival cities (docs/villages.md). Each test has a city of its own, far from every other test's. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class VillageGameTests {
    private VillageGameTests() {}

    private static final int AWAY = 83000;

    private static void with(GameTestHelper helper, int row, Consumer<RivalCity> checks) {
        MinecraftServer server = helper.getLevel().getServer();
        UUID maker = UUID.randomUUID(), folk = UUID.randomUUID();
        var body = Presets.ALL.get("starter").apply(maker);
        SpeciesRegistry.get(server).player(maker, folk, body, body, body.name(), "TRIBAL");
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2)).offset(AWAY, 0, row * 3000);
        RivalCity c = new RivalCity(UUID.randomUUID(), "Fernhaven", folk, 0, RivalTrait.BUILDER, helper.getLevel().dimension().location().toString(), at.getX(), at.getY(), at.getZ(), 2, 2, 24,
                RivalCityRules.start(2).buildings(), Stockpile.of(Map.of(Resource.FOOD, 432L), Stockpile.DEFAULT_CAP), 0, -1, List.of(), "minecraft:clay_ball", WorldClock.day(server), Long.MAX_VALUE, true);
        RivalCityData.get(server).put(c);
        try {
            checks.accept(c);
        } finally {
            List<RivalTribe> left = Villages.of(server, c.id());
            Markets.forTestsForget(server, c.id());
            RivalCityWorld.forget(server, c.id());
            left.forEach(r -> RivalSavedData.get(server).remove(r.id()));
        }
        helper.succeed();
    }

    private static RivalTribe tribe(GameTestHelper helper, RivalCity c, int dx) {
        return Villages.forTests(helper.getLevel(), c, new BlockPos(c.x() + dx, c.y(), c.z()));
    }

    /** It feeds its city while it has people and a Totem, and its cart brings its good every other day. */
    @GameTest(template = "floor", batch = "village_gives")
    public static void aCitysTribesFeedIt(GameTestHelper helper) {
        with(helper, 0, c -> {
            MinecraftServer server = helper.getLevel().getServer();
            helper.assertTrue(Villages.share(server, c.id()) == 1, "A city with no tribes feeds itself");
            RivalTribe a = tribe(helper, c, 150), b = tribe(helper, c, -150);
            helper.assertTrue(a.isFree() && Villages.of(server, c.id()).size() == 2 && Villages.city(server, a.id()).orElseThrow().id().equals(c.id()), "Both are free tribes that belong to the city");
            helper.assertTrue(Villages.onTheirOwn(server).stream().noneMatch(r -> r.id().equals(a.id())), "and nobody takes them on as rivals");
            helper.assertTrue(Villages.share(server, c.id()) == 1, "Both give");
            RivalSavedData.get(server).put(a.freeTotemLost());
            helper.assertTrue(Villages.share(server, c.id()) == 0.5, "One with its Totem down gives nothing");

            String good = Villages.good(server, b.id()).orElseThrow(), other = Villages.good(server, a.id()).orElseThrow();
            helper.assertTrue(RivalCityRules.GOODS.contains(good), "It makes something markets deal in: " + good);
            double had = Markets.stock(server, c, good);
            Villages.newDay(server);
            helper.assertTrue(Markets.stock(server, c, good) == had, "No cart on the day it settled");
            Villages.forTestsCartDue(server, a.id());
            Villages.forTestsCartDue(server, b.id());
            Villages.newDay(server);
            Villages.newDay(server);
            helper.assertTrue(Math.abs(Markets.stock(server, c, good) - had - VillageRules.CRATES) < 1e-6, "One cart, from the one that has something to give (" + other + ", " + good + "): " + had + " to " + Markets.stock(server, c, good));
            helper.assertTrue(Villages.forTestsReadsBack(server), "Kept as written");
        });
    }

    /** Whoever holds the city has its tribes too, and a city that is gone leaves them on their own. */
    @GameTest(template = "floor", batch = "village_hands")
    public static void theyGoWithTheirCity(GameTestHelper helper) {
        with(helper, 1, c -> {
            MinecraftServer server = helper.getLevel().getServer();
            var p = TestPlayers.mock(helper);
            TownGameTests.chief(helper, p);
            Town t = HeroGameTests.town(helper, p, "Hearth");
            RivalTribe built = tribe(helper, c, 150).placedAt(c.y()), unbuilt = tribe(helper, c, -150);
            RivalSavedData.get(server).put(built);
            var stranger = dev.primordia.neoforge.civ.war.Recruits.view(p, built.id(), true);
            helper.assertTrue(Rivals.whyNoDeal(p, built).getString().contains(c.name()), "They say whom they answer to");
            CityStanding s = RivalCityData.get(server).standing(c.id(), t.id(), 0);
            RivalCityData.get(server).put(s.won(new CityStanding.Held(HeldKind.PARTNER, 0, true, true), 100));
            var holder = dev.primordia.neoforge.civ.war.Recruits.view(p, built.id(), true);
            helper.assertTrue(!stranger.equals(holder), "A town that holds the city is a friend there");
            helper.assertTrue(RivalCities.holder(server, Villages.city(server, built.id()).orElseThrow().id()).isPresent(), "It is held with its city");
            RivalCityWorld.forget(server, c.id());
            helper.assertTrue(Villages.city(server, built.id()).isEmpty() && Villages.onTheirOwn(server).stream().anyMatch(r -> r.id().equals(built.id())), "With the city gone it is on its own");
            helper.assertTrue(RivalSavedData.get(server).get(unbuilt.id()).isEmpty(), "and one that was never built is gone");
            RivalSavedData.get(server).remove(built.id());
        });
    }

    /** A raid takes a tribe's goods, and it gives nothing for 8 days. Nobody raids their own, or one that has nothing left. */
    @GameTest(template = "floor", batch = "village_raid")
    public static void aTribeIsRaided(GameTestHelper helper) {
        with(helper, 3, c -> {
            MinecraftServer server = helper.getLevel().getServer();
            var p = TestPlayers.mock(helper);
            BlockPos here = helper.absolutePos(new BlockPos(4, 1, 4));
            RivalTribe r = Villages.forTests(helper.getLevel(), c, here).placedAt(here.getY());
            RivalSavedData.get(server).put(r);
            helper.assertTrue(VillageRaids.forTestsRefusal(p, r).isPresent(), "A creature without a town raids nobody");
            TownGameTests.chief(helper, p);
            Town t = HeroGameTests.town(helper, p, "Hearth");
            p.teleportTo(here.getX() + 3, here.getY(), here.getZ());
            CityStanding s = RivalCityData.get(server).standing(c.id(), t.id(), 0);
            RivalCityData.get(server).put(s.won(new CityStanding.Held(HeldKind.PARTNER, 0, true, true), 100));
            helper.assertTrue(VillageRaids.forTestsRefusal(p, r).isPresent(), "Nor does a town raid its own");
            RivalCityData.get(server).put(s);
            helper.assertTrue(VillageRaids.forTestsRefusal(p, r).isEmpty(), "Any other city's it may");
            double half = VillageRaids.forTestsRaid(p, r, 225);
            helper.assertTrue(Math.abs(half - 0.5) < 0.01, "Alone it is half done after 3 minutes and 45 seconds: " + half);
            helper.assertTrue(Villages.gives(server, r) && Villages.unsafe(server, c.id(), 0) == 0, "Until it is done the tribe gives as before");
            helper.assertTrue(VillageRaids.forTestsRaid(p, r, 226) == 1, "Then it is over");
            helper.assertTrue(!Villages.gives(server, r) && Villages.mends(server, r.id()) == VillageRules.MENDS && Villages.share(server, c.id()) == 0, "It gives nothing for 8 days");
            helper.assertTrue(Villages.unsafe(server, c.id(), 0) == VillageRules.UNSAFE && Villages.unsafe(server, c.id(), 1) == 2 * VillageRules.UNSAFE, "Its city is less safe each day");
            helper.assertTrue(VillageRaids.forTestsRefusal(p, r).isPresent() && Villages.forTestsReadsBack(server), "Nobody raids it again until then, and it is kept");
            helper.assertTrue(!helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(here).inflate(6)).isEmpty(), "Its goods lie by the Totem");
            RivalTribe left = RivalSavedData.get(server).get(r.id()).orElseThrow();
            helper.assertTrue(left.size() == VillageRules.raided(r.size()) && left.size() < r.size() && left.members() <= left.size(), "Some of its people are gone for good: " + r.size() + " to " + left.size());
            helper.assertTrue(TownNames.of(server, t.id()).points(TownName.Side.MERCY) == TownName.Deed.RAIDED_TRIBE.by, "People speak of the raid: " + TownNames.of(server, t.id()));
            Villages.helped(server, r.id());
            helper.assertTrue(RivalSavedData.get(server).get(r.id()).orElseThrow().size() == left.size() + 1, "Helped, one of them comes back");
        });
    }

    private static int bar(MinecraftServer server, RivalCity c, Town t, Bar way) {
        return RivalCityData.get(server).race(c.id()).at(way, t.id()) / dev.primordia.core.civ.rival.CityRace.POINT;
    }

    /** A town wins a city's tribes with songs, with what they are short of or with a raid, each once, and the city's bar for that way moves. */
    @GameTest(template = "floor", batch = "village_won")
    public static void aTownWinsACitysTribes(GameTestHelper helper) {
        with(helper, 4, c -> {
            MinecraftServer server = helper.getLevel().getServer();
            var p = TestPlayers.mock(helper);
            BlockPos here = helper.absolutePos(new BlockPos(4, 1, 4));
            RivalTribe[] all = new RivalTribe[3];
            for (int i = 0; i < 3; i++) {
                all[i] = Villages.forTests(helper.getLevel(), c, here.offset(i, 0, 0)).placedAt(here.getY());
                RivalSavedData.get(server).put(all[i]);
            }
            p.teleportTo(here.getX() + 1, here.getY(), here.getZ());
            String lacks = Pledges.forTestsLacks(server, all[0]).orElseThrow();
            var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(lacks));
            var two = PledgeRules.LOAD * 2 + 3;
            Pledges.forTestsLoad(p, all[0]);
            TownGameTests.chief(helper, p);
            Town t = HeroGameTests.town(helper, p, "Hearth");
            p.getInventory().clearContent();
            for (int left = two; left > 0; left -= item.getDefaultMaxStackSize()) p.getInventory().add(new net.minecraft.world.item.ItemStack(item, Math.min(left, item.getDefaultMaxStackSize())));
            helper.assertTrue(p.getInventory().countItem(item) == two, "They bring " + two + " " + lacks);
            Pledges.forTestsLoad(p, all[0]);
            helper.assertTrue(Pledges.of(server, all[0].id(), t.id()).loads() == 1 && p.getInventory().countItem(item) == two - PledgeRules.LOAD, "One load is handed over");
            helper.assertTrue(bar(server, c, t, Bar.TRADE) == 0, "and moves nothing yet");
            Pledges.forTestsLoad(p, all[0]);
            helper.assertTrue(Pledges.of(server, all[0].id(), t.id()).way().equals(java.util.Optional.of(Bar.TRADE)), "The second wins them");
            helper.assertTrue(bar(server, c, t, Bar.TRADE) == 11, "A third of a third: " + bar(server, c, t, Bar.TRADE));
            helper.assertTrue(VillageRaids.forTestsRefusal(p, all[0]).isPresent() && VillageRaids.forTestsRefusal(p, all[1]).isEmpty(), "Nobody raids friends, but may raid the others");
            Pledges.forTestsLoad(p, all[0]);
            helper.assertTrue(p.getInventory().countItem(item) == 3, "They take no more");

            for (int song = 0; song < PledgeRules.SONGS; song++) {
                RivalMusic.forTestsRun(server, p.getUUID(), all[1].id(), 4);
                for (int i = 0; i < 4; i++) RivalMusic.forTestsAnswer(p, true);
                helper.assertTrue(Pledges.of(server, all[1].id(), t.id()).songs() == song + 1, "A good song counts: " + Pledges.of(server, all[1].id(), t.id()));
            }
            helper.assertTrue(bar(server, c, t, Bar.SWAY) == 11, "Songs move Influence: " + bar(server, c, t, Bar.SWAY));
            VillageRaids.forTestsRaid(p, all[2], 451);
            helper.assertTrue(Pledges.won(server, c.id(), t.id()).equals(Map.of(Bar.TRADE, 1, Bar.SWAY, 1, Bar.FORCE, 1)), "A raid is the third way: " + Pledges.won(server, c.id(), t.id()));
            helper.assertTrue(bar(server, c, t, Bar.FORCE) == 11 && Math.abs(Pledges.share(server, c.id(), t.id(), Bar.FORCE) - 1 / 3.0) < 1e-9, "and moves Force");
            helper.assertTrue(Pledges.forTestsReadsBack(server), "Kept as written");
            helper.assertTrue(Pledges.next(server, c.id(), t).isEmpty(), "None is left to win");
            Pledges.forget(server, t.id());
            helper.assertTrue(Pledges.next(server, c.id(), t).isPresent(), "To a new town all are");
            helper.assertTrue(Pledges.won(server, c.id(), t.id()).isEmpty(), "A town that is gone has won nobody");
        });
    }

    /** What a town is known for changes what a city's ruler and voices think of it and say to it, and is kept. */
    @GameTest(template = "floor", batch = "village_name")
    public static void aTownIsKnownByItsDeeds(GameTestHelper helper) {
        with(helper, 7, made -> {
            MinecraftServer server = helper.getLevel().getServer();
            var p = TestPlayers.mock(helper);
            TownGameTests.chief(helper, p);
            Town t = HeroGameTests.town(helper, p, "Hearth");
            RivalCityData data = RivalCityData.get(server);
            RivalCity c = data.get(made.id()).orElseThrow();
            data.put(data.standing(c.id(), t.id(), 0));
            TownName.Side cares = TownName.Side.of(c.trait()).orElseThrow();
            int was = RivalCities.relation(server, c, t);
            helper.assertTrue(TownNames.known(server, t.id()).isEmpty() && TownNames.lord(server, c, t).isEmpty(), "Nobody has heard of a new town");
            TownNames.forTestsPut(server, t.id(), new TownName(Map.of(cares, 80), Map.of()));
            helper.assertTrue(RivalCities.relation(server, c, t) == was + 2 * TownName.RULER, "Its ruler thinks better of it: " + was + " to " + RivalCities.relation(server, c, t));
            helper.assertTrue(RivalCities.feeling(server, c, t).stream().anyMatch(l -> l.contains(TownNames.known(server, t.id()))), "And the card says why: " + RivalCities.feeling(server, c, t));
            String kind = TownNames.lord(server, c, t).orElseThrow().getString();
            helper.assertTrue(kind.contains(t.name()), "They say so: " + kind);
            TownNames.forTestsPut(server, t.id(), new TownName(Map.of(cares, -80), Map.of()));
            helper.assertTrue(RivalCities.relation(server, c, t) == was - 2 * TownName.RULER && !TownNames.lord(server, c, t).orElseThrow().getString().equals(kind), "Or the other way round");

            // A voice goes by its own two tempers.
            var v = c.roster().voices().stream().filter(x -> x.role() == Voice.Role.CAPTAIN).findFirst().orElseThrow();
            var temper = v.tempers().getFirst();
            TownName.Side side = TownName.Side.of(temper.mark);
            TownNames.forTestsPut(server, t.id(), new TownName(Map.of(side, 80 * temper.way), Map.of()));
            int likes = CityVoices.opinion(server, c, t, v.role()) - RivalCities.relation(server, c, t);
            TownNames.forTestsPut(server, t.id(), new TownName(Map.of(side, -80 * temper.way), Map.of()));
            int minds = CityVoices.opinion(server, c, t, v.role()) - RivalCities.relation(server, c, t);
            helper.assertTrue(likes == 2 * TownName.VOICE && minds == -2 * TownName.VOICE, "The captain likes it, and minds the opposite: " + likes + ", " + minds);

            // Deeds make the name, where they happen.
            TownNames.forTestsPut(server, t.id(), TownName.NONE);
            data.put(data.standing(c.id(), t.id(), 0).withTreaty(true));
            Dealings.forTestsAttacked(server, c.id(), t.id());
            helper.assertTrue(TownNames.of(server, t.id()).level(TownName.Side.FAITH) == -1, "A broken treaty gets round: " + TownNames.of(server, t.id()));
            LordCaptives.take(server, c.id(), t);
            LordCaptives.release(server, c.id(), true);
            helper.assertTrue(TownNames.of(server, t.id()).points(TownName.Side.MERCY) == TownName.Deed.FREED_LEADER.by, "So does a leader let go");
            helper.assertTrue(TownNames.forTestsReadsBack(server), "It is kept");
        });
    }

    /** A tribe that many left feeds its city less and sends it less, and a large one feeds it more. */
    @GameTest(template = "floor", batch = "village_size")
    public static void aTribeGivesByItsSize(GameTestHelper helper) {
        with(helper, 5, c -> {
            MinecraftServer server = helper.getLevel().getServer();
            RivalTribe a = tribe(helper, c, 150), b = tribe(helper, c, -150);
            String good = Villages.good(server, a.id()).orElseThrow();
            RivalSavedData.get(server).put(b.freeTotemLost());
            RivalSavedData.get(server).put(a.freeShrunk(3));
            helper.assertTrue(Villages.share(server, c.id()) == 0.25, "Half of what one of two brings: " + Villages.share(server, c.id()));
            double had = Markets.stock(server, c, good);
            Villages.forTestsCartDue(server, a.id());
            Villages.newDay(server);
            helper.assertTrue(Math.abs(Markets.stock(server, c, good) - had - 1) < 1e-6, "A small cart: " + had + " to " + Markets.stock(server, c, good));
            RivalTribe large = a;
            while (large.size() < VillageRules.LARGE) large = large.freeGrown();
            RivalSavedData.get(server).put(large);
            helper.assertTrue(Villages.share(server, c.id()) == 0.75, "Half as much again: " + Villages.share(server, c.id()));
            had = Markets.stock(server, c, good);
            Villages.forTestsCartDue(server, a.id());
            Villages.newDay(server);
            helper.assertTrue(Math.abs(Markets.stock(server, c, good) - had - 2) < 1e-6, "A whole cart: " + had + " to " + Markets.stock(server, c, good));
        });
    }

    /** A lord's castle finds its ground near their city, is on their side, has tribes of its own and goes to nobody when they are gone. */
    @GameTest(template = "floor", batch = "castle_places")
    public static void aLordHasACastle(GameTestHelper helper) {
        with(helper, 2, c -> {
            MinecraftServer server = helper.getLevel().getServer();
            RivalCityData data = RivalCityData.get(server);
            long from = System.nanoTime();
            RivalCity castle = Castles.forTestsFound(helper.getLevel(), c).orElseThrow();
            com.mojang.logging.LogUtils.getLogger().info("A castle's ground was found in {} ms", (System.nanoTime() - from) / 1_000_000);
            try {
                helper.assertTrue(castle.castle() && !castle.placed() && castle.distanceTo(c.x(), c.z()) >= 220 && castle.distanceTo(c.x(), c.z()) <= RivalCityRules.CASTLE_REACH, "Noted near its lord's city");
                helper.assertTrue(data.castles().contains(castle) && !data.all().contains(castle) && Castles.of(server, c.id()).equals(java.util.List.of(castle)), "apart from the cities");
                helper.assertTrue(dev.primordia.neoforge.civ.war.RealmWars.side(server, castle.id()).equals(dev.primordia.neoforge.civ.war.RealmWars.side(server, c.id()))
                        && Civilizations.seat(server, castle.id()).equals(Civilizations.seat(server, c.id())), "It is on its lord's side");
                for (RivalTribe r : Villages.forTestsSettle(server, castle)) {
                    double d = Math.hypot(r.camp().x() - castle.x(), r.camp().z() - castle.z());
                    helper.assertTrue(d >= data.half(castle) + 70, "Its tribes stand clear of its wall: " + d);
                }
                Castles.forTestsDay(server, castle.lastDay() + 1);
                helper.assertTrue(data.get(castle.id()).orElseThrow().lastDay() == castle.lastDay() + 1 && data.lord(castle.id()).filter(c.id()::equals).isPresent(), "It has its day, and its lord keeps it");
                data.setLord(castle.id(), null);
                helper.assertTrue(dev.primordia.neoforge.civ.war.RealmWars.side(server, castle.id()).equals(castle.id()), "Nobody's castle stands alone");
            } finally {
                RivalCityWorld.forget(server, castle.id());
            }
        });
    }

    /** A search never waits for land that is still being read, however long that takes, and goes on once it is there. */
    @GameTest(template = "floor", batch = "village_places")
    public static void aSearchNeverWaitsForTheLand(GameTestHelper helper) {
        var land = new dev.primordia.neoforge.util.LandReads();
        var held = new java.util.concurrent.CountDownLatch(1);
        java.util.function.BooleanSupplier ask = () -> land.ask(List.of("here"), false, () -> {
            try {
                return held.await(60, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                return false;
            }
        });
        for (int i = 0; i < 2; i++) {
            boolean waits = false;
            try {
                ask.getAsBoolean();
            } catch (dev.primordia.neoforge.util.LandReads.NotYet e) {
                waits = true;
            }
            helper.assertTrue(waits && !land.ready(), "It is told to come again");
        }
        held.countDown();
        helper.succeedWhen(() -> helper.assertTrue(land.ready() && ask.getAsBoolean(), "And then has its answer"));
    }

    /** Looking for places round a real city finds dry ones at the right distance, or gives them up for good. */
    @GameTest(template = "floor", batch = "village_places")
    public static void theyStandRoundTheirCity(GameTestHelper helper) {
        with(helper, 2, c -> {
            MinecraftServer server = helper.getLevel().getServer();
            var search = Villages.forTestsSearch(server, c); // as the game does it, never waiting for the land
            int turns = 1;
            for (long limit = System.nanoTime() + 60_000_000_000L; !search.getAsBoolean(); turns++) {
                helper.assertTrue(System.nanoTime() < limit, "The search comes to an end");
                java.util.concurrent.locks.LockSupport.parkNanos(200_000);
            }
            List<String> spread = Villages.of(server, c.id()).stream().map(r -> r.name() + " " + r.camp()).toList();
            Villages.forget(server, c.id());
            List<RivalTribe> found = Villages.forTestsSettle(server, c);
            helper.assertTrue(found.stream().map(r -> r.name() + " " + r.camp()).toList().equals(spread), "The same tribes in " + turns + " turns: " + spread + " and " + found);
            helper.assertTrue(Villages.state(server).places().get(c.id()) == 2 && found.size() <= 2, "Two are looked for");
            for (RivalTribe r : found) {
                double d = Math.hypot(r.camp().x() - c.x(), r.camp().z() - c.z());
                helper.assertTrue(!r.placed() && d >= VillageRules.FROM && d <= VillageRules.TO && r.members() >= 5 && r.members() <= 7, "Noted, not built, near its city: " + r);
            }
            helper.assertTrue(Villages.share(server, c.id()) == 1, "The city makes up for one that found no land");
        });
    }
}
