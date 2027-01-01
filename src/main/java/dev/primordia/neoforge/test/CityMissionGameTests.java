package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.mood.MoodState;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.rival.CityMissions;
import dev.primordia.core.civ.rival.CityMissions.Kind;
import dev.primordia.core.civ.rival.CityMissions.Mission;
import dev.primordia.core.civ.rival.CityMissions.State;
import dev.primordia.core.civ.rival.CityNeeds;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Moods;
import dev.primordia.neoforge.civ.SellBack;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.rival.CityAsks;
import dev.primordia.neoforge.civ.rival.GapAsks;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.rival.TraderEscort;
import dev.primordia.neoforge.civ.war.WorldSight;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.skill.Tracks;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.voyage.Adventures;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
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
        Place w = new Place(p, p.server, tribe, t, ring);
        clearStrip(w);
        return w;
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

    // ---- what a city's own people can't do --------------------------------------------------------------------------

    private static Mission mission(Place w, int i) {
        List<Mission> l = CityAsks.all(w.server, w.town.id()).stream().filter(m -> m.giver().equals(w.ring.get(i))).toList();
        return l.get(l.size() - 1);
    }

    private static void step(Place w, int i, int times) {
        for (int n = 0; n < times && w.state(i) == State.ACTIVE; n++) GapAsks.step(w.server, w.town, mission(w, i));
    }

    private static CreatureEntity thing(Place w, int i) {
        return (CreatureEntity) GapAsks.forTestsThing(w.town.id(), w.ring.get(i)).orElseThrow();
    }

    /** From a Hall south to the middle of the free strip between its row of arenas and the next. */
    private static final int STRIP = 7;

    /**
     * On open ground so far east of the Hall, in the strip between two rows of arenas. Straight east of it stand the arenas of whichever tests come
     * later, each walled and roofed with barriers: one place would be on a roof and the next on the ground behind its wall, out of each other's sight.
     */
    private static BlockPos off(Place w, int x) {
        return w.hall().offset(x, -1, STRIP); // an arena's floor lies a block above the land
    }

    /** Takes out of the strip what earlier tests built there, and fills what they dug, as far as these tests reach. */
    private static void clearStrip(Place w) {
        var level = w.p.serverLevel();
        for (BlockPos b : BlockPos.betweenClosed(off(w, 0).offset(0, -1, -1), off(w, 64).offset(0, 12, 1))) {
            boolean floor = b.getY() < off(w, 0).getY();
            if (floor ? !level.getBlockState(b).isFaceSturdy(level, b, net.minecraft.core.Direction.UP) : !level.getBlockState(b).isAir())
                level.setBlock(b, (floor ? Blocks.STONE : Blocks.AIR).defaultBlockState(), 2 | 16);
        }
    }

    private static void go(ServerPlayer p, BlockPos at) {
        p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
    }

    private static void body(ServerPlayer p, String... parts) {
        var g = Presets.ALL.get("starter").apply(p.getUUID());
        for (String part : parts) g = dev.primordia.core.genome.GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:" + part).orElseThrow());
        Forms.set(p, Optional.of(g));
    }

    private static boolean teaches(Place w, int i, Kind k) {
        return RivalCityData.get(w.server).existing(w.ring.get(i), w.town.id()).map(s -> CityNeeds.teaches(s, k)).orElse(true);
    }

    /** Cities without people near ask for what is somewhere: the place is in its ring, on nobody's land, and the same after a restart. */
    @GameTest(template = "floor", batch = "asks_offer")
    public static void whatAPeopleLackIsAskedForWhereItIs(GameTestHelper helper) {
        Place w = place(helper, "Gaphold");
        for (int i = 0; i < w.ring.size(); i++) RivalCities.addRelation(w.server, w.ring.get(i), w.town.id(), 40 - w.relation(i), "a test");
        int gaps = 0, old = 0;
        for (int day = 0; day < 45 && gaps < 3; day++, TownSavedData.get(w.server).tickOnlineDay(w.town.id())) for (int i = 0; i < w.ring.size() && gaps < 3; i++) {
            RivalCity c = w.city(i);
            var a = CityAsks.offer(w.server, c, w.town);
            if (a.isEmpty()) continue;
            if (!a.get().kind().gap()) {
                old++;
                continue;
            }
            helper.assertTrue(a.equals(CityAsks.offer(w.server, c, w.town)), "The same ask");
            helper.assertTrue(CityAsks.accept(w.p, c, w.town, w.hall()), "Taken on: " + a);
            gaps++;
            Mission m = mission(w, i);
            BlockPos at = BlockPos.of(m.at());
            double d = Math.hypot(at.getX() - c.x(), at.getZ() - c.z());
            int[] ring = m.kind() == Kind.FETCH ? CityNeeds.FETCH : m.kind() == Kind.FIND ? CityNeeds.LOST : CityNeeds.HUNTER;
            helper.assertTrue(m.kind() == a.get().kind() && d >= ring[0] - 2 && d <= ring[1] + c.reach() + 30, m + " lies " + d + " off");
            helper.assertTrue(dev.primordia.neoforge.claim.Claims.ownerAt(w.server, helper.getLevel().dimension(), at).isEmpty(), "On nobody's land");
            helper.assertTrue(GapAsks.forTestsMarks(w.server, w.town).stream().anyMatch(s -> s.kind() == (m.kind() == Kind.FIND ? WorldSight.Kind.CIRCLE : WorldSight.Kind.ASKED)), "On the Atlas");
            GapAsks.forTestsRestart(w.server);
            helper.assertTrue(mission(w, i).equals(m), "Kept by a save");
        }
        helper.assertTrue(gaps == 3, "Three of them in forty-five days: " + gaps + ", and " + old + " others");
        TownGameTests.cleanUp(helper, w.tribe);
        helper.succeed();
    }

    /** What was asked for is gathered by staying at it, not by night if the sun has to shine on it, and handed in like a delivery. */
    @GameTest(template = "floor", batch = "asks_fetch")
    public static void aThingIsFetchedAndHandedIn(GameTestHelper helper) {
        Place w = place(helper, "Fetchhold");
        body(w.p);
        BlockPos at = off(w, 20);
        CityAsks.forTestsTake(w.server, w.town, w.city(0), Kind.FETCH, "sky|minecraft:poppy", at);
        int fund = Money.fund(w.server, w.town.id());
        w.p.getInventory().add(new ItemStack(Items.POPPY, 8));
        helper.assertTrue(!CityAsks.handOver(w.p, w.city(0), w.town) && w.p.getInventory().countItem(Items.POPPY) == 8, "Eight from anywhere else won't do before it is fetched");
        w.p.getInventory().clearContent();
        go(w.p, off(w, 30));
        SkillGameTests.byDay(helper.getLevel(), () -> {
            step(w, 0, 1);
            helper.assertTrue(GapAsks.forTestsThing(w.town.id(), w.ring.get(0)).isPresent(), "It is there when somebody comes near");
            step(w, 0, 60);
            helper.assertTrue(!mission(w, 0).sprung(), "From ten blocks off nobody gathers it");
        });
        go(w.p, BlockPos.of(mission(w, 0).at()));
        SkillGameTests.atNight(helper.getLevel(), () -> step(w, 0, 60));
        helper.assertTrue(!mission(w, 0).sprung(), "Nor by night");
        GapAsks.forTestsRestart(w.server);
        SkillGameTests.byDay(helper.getLevel(), () -> {
            step(w, 0, 8);
            helper.assertTrue(!mission(w, 0).sprung(), "Not at once");
            step(w, 0, 6);
        });
        helper.assertTrue(mission(w, 0).sprung() && w.p.getInventory().countItem(Items.POPPY) == 8, "With legs, in six seconds: " + mission(w, 0));
        helper.assertTrue(GapAsks.forTestsThing(w.town.id(), w.ring.get(0)).isEmpty() && GapAsks.forTestsMarks(w.server, w.town).isEmpty(), "Nothing of it is left there");
        GapAsks.forTestsRestart(w.server);
        step(w, 0, 20);
        helper.assertTrue(w.p.getInventory().countItem(Items.POPPY) == 8 && teaches(w, 0, Kind.FETCH), "Once");
        int steps = Adventures.forTestsSteps(w.p);
        helper.assertTrue(GapAsks.forTestsTeaches(w.p, w.city(0), w.town).isPresent(), "Its people still have a part to teach");
        helper.assertTrue(CityAsks.handOver(w.p, w.city(0), w.town) && w.state(0) == State.DONE && w.p.getInventory().countItem(Items.POPPY) == 0, "Handed in");
        int pay = SellBack.difficulty(w.server).pays(CityMissions.pay(Kind.FETCH));
        helper.assertTrue(Money.fund(w.server, w.town.id()) == fund + pay, "For " + pay);
        helper.assertTrue(!teaches(w, 0, Kind.FETCH) && teaches(w, 0, Kind.FIND) && teaches(w, 1, Kind.FETCH), "The first of its kind for this city taught them something");
        helper.assertTrue(Adventures.forTestsSteps(w.p) == steps + 1, "A step to a part: " + steps + " to " + Adventures.forTestsSteps(w.p));
        // Without a body made for it, by any means at all, it only takes longer.
        CityAsks.forTestsTake(w.server, w.town, w.city(1), Kind.FETCH, "high|minecraft:apple", off(w, 24));
        Forms.set(w.p, Optional.empty());
        body(w.p);
        CityAsks.forTestsTake(w.server, w.town, w.city(2), Kind.FETCH, "deep|minecraft:kelp", off(w, 28));
        go(w.p, off(w, 28));
        step(w, 2, 1);
        go(w.p, BlockPos.of(mission(w, 2).at()));
        step(w, 2, 40);
        helper.assertTrue(!mission(w, 2).sprung(), "No gills: not in twenty seconds");
        step(w, 2, 12);
        helper.assertTrue(mission(w, 2).sprung(), "but in twenty-four");
        TownGameTests.cleanUp(helper, w.tribe);
        helper.succeed();
    }

    /** By night a nose follows the scent from the edge of the circle to who is lost, who then walks after them to the governor. */
    @GameTest(template = "floor", batch = "asks_find", timeoutTicks = 900)
    public static void aLostOneIsSmeltAndLedHome(GameTestHelper helper) {
        Place w = place(helper, "Noseholm");
        var level = helper.getLevel();
        String dim = level.dimension().location().toString();
        body(w.p, "chin_barbels");
        BlockPos lost = off(w, 40);
        CityAsks.forTestsTake(w.server, w.town, w.city(0), Kind.FIND, Long.toString(lost.asLong()), lost);
        int fund = Money.fund(w.server, w.town.id());
        var way = CityNeeds.scent(lost.getX(), lost.getZ());
        Tracks.forTestsForget();
        SkillGameTests.atNight(level, () -> {
            // On the level of the ground all the way, not over the roofs of the arenas between.
            go(w.p, BlockPos.containing(way.get(0).x(), lost.getY(), way.get(0).z()));
            int turns = 0, known = 0;
            for (; turns < 15 && !mission(w, 0).sprung(); turns++) {
                step(w, 0, 1);
                var smelt = Tracks.found(w.p, dim);
                helper.assertTrue(!smelt.isEmpty() || mission(w, 0).sprung(), "A nose smells them");
                if (mission(w, 0).sprung()) break;
                // On to the last of what was smelt, and past it the way it went.
                var last = smelt.get(smelt.size() - 1);
                double dx = last.toX() - last.x(), dz = last.toZ() - last.z(), on = smelt.size() > known ? 0 : 8 / Math.hypot(dx, dz);
                known = smelt.size();
                go(w.p, BlockPos.containing(last.x() + dx * on, lost.getY(), last.z() + dz * on));
            }
            helper.assertTrue(mission(w, 0).sprung() && turns > 1, "Found by following it: " + turns);
            helper.assertTrue(Tracks.found(w.p, dim).isEmpty(), "and the scent is of no more use");
        });
        GapAsks.forTestsRestart(w.server);
        step(w, 0, 1);
        CreatureEntity e = thing(w, 0);
        helper.assertTrue(mission(w, 0).sprung() && e.distanceTo(w.p) < 40, "Still found after a restart");
        float health = e.getHealth();
        e.hurt(level.damageSources().playerAttack(w.p), 5);
        helper.assertTrue(e.getHealth() == health, "No player hurts them");
        // The governor of a city that isn't built here.
        BlockPos home = off(w, 20);
        CreatureEntity chief = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1, 2, 1));
        chief.setGenome(Presets.ALL.get("starter").apply(UUID.randomUUID()));
        chief.setNoAi(true);
        chief.moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5);
        chief.getPersistentData().putString(RivalCityWorld.TAG_ROLE, "chief");
        chief.getPersistentData().putUUID(RivalCityWorld.TAG_CITY, w.ring.get(0));
        go(w.p, home);
        helper.succeedWhen(() -> {
            helper.assertTrue(w.state(0) == State.DONE, "Not home yet: " + GapAsks.forTestsThing(w.town.id(), w.ring.get(0)).map(x -> x.position().toString()).orElse("gone"));
            helper.assertTrue(Money.fund(w.server, w.town.id()) == fund + SellBack.difficulty(w.server).pays(1000), "In full");
            helper.assertTrue(e.isRemoved() && !teaches(w, 0, Kind.FIND), "They are home, and taught their friends something");
            chief.discard();
            TownGameTests.cleanUp(helper, w.tribe);
        });
    }

    /** Ears and heat tell where they are; guarded for five minutes where they were, they are fetched by their own, for two thirds. */
    @GameTest(template = "floor", batch = "asks_guard")
    public static void aLostOneIsGuardedOrCarried(GameTestHelper helper) {
        Place w = place(helper, "Guardholm");
        body(w.p, "eyes_slit");
        BlockPos lost = off(w, 30);
        CityAsks.forTestsTake(w.server, w.town, w.city(0), Kind.FIND, Long.toString(lost.asLong()), lost);
        int fund = Money.fund(w.server, w.town.id());
        go(w.p, off(w, 2));
        SkillGameTests.atNight(helper.getLevel(), () -> {
            step(w, 0, 3);
            helper.assertTrue(!mission(w, 0).sprung() && GapAsks.forTestsMarks(w.server, w.town).size() == 2, "Their heat puts them on the Atlas");
        });
        CreatureEntity hidden = thing(w, 0);
        hidden.hurt(helper.getLevel().damageSources().mobAttack(hidden), 1000);
        helper.assertTrue(hidden.isAlive() && w.state(0) == State.ACTIVE, "Nothing takes them while nobody has found them");
        go(w.p, off(w, 28));
        step(w, 0, 300);
        helper.assertTrue(mission(w, 0).sprung() && w.state(0) == State.ACTIVE && mission(w, 0).from() >= 130, "Halfway: " + mission(w, 0) + ", " + w.p.position() + " and " + hidden.position());
        GapAsks.forTestsRestart(w.server);
        step(w, 0, 200);
        helper.assertTrue(w.state(0) == State.ACTIVE, "Not yet");
        go(w.p, off(w, 60));
        step(w, 0, 30);
        int then = mission(w, 0).from();
        step(w, 0, 200);
        helper.assertTrue(w.state(0) == State.ACTIVE && mission(w, 0).from() == then, "Nobody guards from afar");
        go(w.p, off(w, 28));
        step(w, 0, 130);
        helper.assertTrue(w.state(0) == State.DONE, "Guarded: " + mission(w, 0));
        helper.assertTrue(Money.fund(w.server, w.town.id()) == fund + SellBack.difficulty(w.server).pays(667), "For two thirds");

        // A body large enough takes them on its back.
        CityAsks.forTestsTake(w.server, w.town, w.city(1), Kind.FIND, Long.toString(lost.asLong()), lost);
        step(w, 1, 2);
        CreatureEntity e = thing(w, 1);
        e.setGenome(Presets.ALL.get("starter").apply(UUID.randomUUID())); // the city's own species may be of any size
        go(w.p, e.blockPosition());
        w.p.setShiftKeyDown(true);
        step(w, 1, 5);
        helper.assertTrue(!e.isPassenger(), "Not somebody of its own size");
        w.p.setShiftKeyDown(false);
        step(w, 1, 1);
        e.setGenome(small(e.genome().orElseThrow()));
        w.p.setShiftKeyDown(true);
        step(w, 1, 5);
        helper.assertTrue(e.getVehicle() == w.p, "On their back");
        step(w, 1, 5);
        helper.assertTrue(e.getVehicle() == w.p, "Until they crouch again");
        w.p.setShiftKeyDown(false);
        step(w, 1, 1);
        w.p.setShiftKeyDown(true);
        step(w, 1, 5);
        helper.assertTrue(!e.isPassenger(), "and down again");
        int relation = w.relation(1);
        e.hurt(helper.getLevel().damageSources().genericKill(), 100_000);
        helper.assertTrue(w.state(1) == State.FAILED && w.relation(1) == relation - 10, "Once found they can be lost for good");
        TownGameTests.cleanUp(helper, w.tribe);
        helper.succeed();
    }

    private static dev.primordia.core.genome.Genome small(dev.primordia.core.genome.Genome g) {
        return g.withParts(List.of()).withSegments(g.segments().stream().map(x -> x.withRadius(0.08)).toList());
    }

    /** A hunter is killed, won over or frightened off; each is as good. */
    @GameTest(template = "floor", batch = "asks_drive", timeoutTicks = 400)
    public static void aHunterIsDrivenOffInThreeWays(GameTestHelper helper) {
        Place w = place(helper, "Hunthold");
        var level = helper.getLevel();
        body(w.p, "detail_horns");
        int fund = Money.fund(w.server, w.town.id()), pay = SellBack.difficulty(w.server).pays(CityMissions.pay(Kind.DRIVE));
        for (int i = 0; i < 3; i++) CityAsks.forTestsTake(w.server, w.town, w.city(i), Kind.DRIVE, i == 0 ? "event" : "0", off(w, 24 + 12 * i));
        go(w.p, off(w, 10));
        for (int i = 0; i < 3; i++) step(w, i, 1);
        CreatureEntity red = thing(w, 0), green = thing(w, 1);
        helper.assertTrue(red.isAlpha() && green.isAlpha() && !red.isTame(), "Hunters that lead");
        red.hurt(level.damageSources().playerAttack(w.p), 100_000);
        helper.assertTrue(w.state(0) == State.DONE && Money.fund(w.server, w.town.id()) == fund + pay, "Killed");
        green.markImpressedBy(w.p.getUUID());
        step(w, 1, 1);
        helper.assertTrue(w.state(1) == State.DONE && green.isAlive(), "Befriended, and it lives");
        green.discard();
        GapAsks.forTestsRestart(w.server);
        helper.assertTrue(w.state(2) == State.ACTIVE && GapAsks.forTestsThing(w.town.id(), w.ring.get(2)).isEmpty(), "A restart leaves nothing in the world");
        step(w, 2, 1);
        CreatureEntity blue = thing(w, 2);
        blue.setNoAi(true);
        blue.setHealth(blue.getMaxHealth());
        go(w.p, blue.blockPosition().offset(3, 0, 0));
        GapAsks.roared(w.p);
        helper.assertTrue(w.state(2) == State.ACTIVE, "Whole, it fears nobody of their size");
        blue.setHealth(blue.getMaxHealth() * 0.4f);
        go(w.p, off(w, 10));
        GapAsks.roared(w.p);
        helper.assertTrue(w.state(2) == State.ACTIVE, "From afar it doesn't run");
        go(w.p, blue.blockPosition().offset(3, 0, 0));
        body(w.p);
        GapAsks.roared(w.p);
        helper.assertTrue(w.state(2) == State.ACTIVE, "Nor from a body that frightens nobody");
        body(w.p, "detail_horns");
        GapAsks.roared(w.p);
        helper.assertTrue(w.state(2) == State.DONE && Money.fund(w.server, w.town.id()) == fund + 3 * pay && blue.isAlive(), "Hurt, it runs");
        helper.succeedWhen(() -> {
            helper.assertTrue(blue.isRemoved(), "Still in sight");
            TownGameTests.cleanUp(helper, w.tribe);
        });
    }

    /** What nobody does in its days is lost, and nothing of it stays in the world. */
    @GameTest(template = "floor", batch = "asks_late")
    public static void anAskOfTheirsRunsOut(GameTestHelper helper) {
        Place w = place(helper, "Lateholm");
        body(w.p);
        Kind[] kinds = {Kind.FETCH, Kind.FIND, Kind.DRIVE};
        int[] before = new int[3];
        for (int i = 0; i < 3; i++) {
            BlockPos at = off(w, 30 + 3 * i);
            CityAsks.forTestsTake(w.server, w.town, w.city(i), kinds[i], i == 0 ? "high|minecraft:apple" : i == 1 ? Long.toString(at.asLong()) : "event", at);
            before[i] = w.relation(i);
        }
        go(w.p, off(w, 10));
        for (int i = 0; i < 3; i++) step(w, i, 1);
        var things = java.util.stream.IntStream.range(0, 3).mapToObj(i -> GapAsks.forTestsThing(w.town.id(), w.ring.get(i)).orElseThrow()).toList();
        for (int day = 1; day <= 5; day++) {
            TownSavedData.get(w.server).tickOnlineDay(w.town.id());
            CityAsks.dawn(w.server, w.town);
            for (int i = 0; i < 3; i++) helper.assertTrue(w.state(i) == (day > (i == 2 ? 4 : 3) ? State.FAILED : State.ACTIVE), kinds[i] + " on day " + day + ": " + w.state(i));
        }
        for (int i = 0; i < 3; i++) helper.assertTrue(w.relation(i) == before[i] - 10 && teaches(w, i, kinds[i]), "Each costs standing and teaches nothing");
        helper.runAfterDelay(25, () -> {
            helper.assertTrue(things.stream().allMatch(net.minecraft.world.entity.Entity::isRemoved), "Gone from the world");
            TownGameTests.cleanUp(helper, w.tribe);
            helper.succeed();
        });
    }

    /** In the land the overworld really has, most cities find each kind of ground in their ring, and looking is quick. */
    @GameTest(template = "floor", batch = "asks_land", timeoutTicks = 1200)
    public static void theOverworldHasGroundForEachAsk(GameTestHelper helper) {
        var access = helper.getLevel().registryAccess();
        var settings = access.registryOrThrow(net.minecraft.core.registries.Registries.NOISE_SETTINGS).getHolderOrThrow(net.minecraft.world.level.levelgen.NoiseGeneratorSettings.OVERWORLD);
        var gen = new net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator(net.minecraft.world.level.biome.MultiNoiseBiomeSource.createFromPreset(
                access.registryOrThrow(net.minecraft.core.registries.Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getHolderOrThrow(net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists.OVERWORLD)), settings);
        var shape = settings.value().noiseSettings();
        var noise = net.minecraft.world.level.levelgen.RandomState.create(settings.value(), access.lookupOrThrow(net.minecraft.core.registries.Registries.NOISE), 20260701L);
        var tall = net.minecraft.world.level.LevelHeightAccessor.create(shape.minY(), shape.height());
        int cities = 0;
        int[] found = new int[CityNeeds.Reach.values().length];
        long[] took = new long[found.length];
        for (int i = 0; i < 200 && cities < 60; i++) {
            int x = i % 20 * 700, z = i / 20 * 700;
            if (gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, tall, noise) < gen.getSeaLevel()) continue;
            cities++;
            for (var r : CityNeeds.Reach.values()) {
                long from = System.nanoTime();
                var at = GapAsks.forTestsLook(gen, noise, tall, r, x, z, i * 31L);
                took[r.ordinal()] += System.nanoTime() - from;
                if (at.isPresent()) found[r.ordinal()]++;
            }
        }
        StringBuilder said = new StringBuilder("Ground for asks, of " + cities + " cities on land:");
        for (var r : CityNeeds.Reach.values()) said.append(' ').append(r.id()).append(' ').append(found[r.ordinal()]).append(" (").append(took[r.ordinal()] / cities / 1000).append(" us)");
        com.mojang.logging.LogUtils.getLogger().info(said.toString());
        helper.assertTrue(found[CityNeeds.Reach.SKY.ordinal()] >= cities * 9 / 10 && found[CityNeeds.Reach.DARK.ordinal()] >= cities / 2 && found[CityNeeds.Reach.DEEP.ordinal()] >= cities / 5, said.toString());
        helper.succeed();
    }
}
