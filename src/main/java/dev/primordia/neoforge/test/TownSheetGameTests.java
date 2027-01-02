package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.sheet.SheetRow;
import dev.primordia.core.civ.sheet.StandingWork;
import dev.primordia.core.civ.sheet.TownSheet;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Moods;
import dev.primordia.neoforge.civ.SheetTags;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.TownSheets;
import dev.primordia.neoforge.civ.rival.CitySheets;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.save.SaveFiles;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The town sheet in the world (docs/town-sheet.md). The rules themselves are in {@code SheetTests}. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class TownSheetGameTests {
    private TownSheetGameTests() {}

    private static SheetTags.Shown row(ServerPlayer p, Town t, SheetRow.Kind kind) {
        return TownSheets.rows(p.server, t).stream().filter(r -> r.row().kind() == kind).findFirst().orElseThrow();
    }

    private static int food(ServerPlayer p, Town t) {
        return TribeSavedData.get(p.server).get(t.id()).orElseThrow().food();
    }

    /** So many of the idle become builders, or idle again. */
    private static void builders(ServerPlayer p, Town t, List<UUID> who, String role) {
        Tribe tribe = TribeSavedData.get(p.server).get(t.id()).orElseThrow();
        for (UUID id : who) tribe = tribe.withRole(id, role);
        TribeSavedData.get(p.server).put(tribe);
    }

    /** Idle builders do the one work the town picked, and only a member with a say picks it. */
    @GameTest(template = "floor", batch = "town_sheet_work", timeoutTicks = 100)
    public static void idleBuildersDoStandingWork(GameTestHelper helper) {
        var at = GarrisonGameTests.place(helper, "Sheetford", 2, 6);
        ServerPlayer p = at.p(), stranger = TestPlayers.mock(helper);
        Town t = at.town();
        var server = p.server;
        var data = TownSavedData.get(server);
        builders(p, t, at.citizens().subList(2, 5), Roles.BUILDER);
        int idle = TownSheets.idle(server, t.id());
        helper.assertTrue(idle == 3, "Three builders with nothing to build: " + idle);
        helper.assertTrue(data.sheet(t.id()).equals(TownSheet.NEW), "A new town has the defaults");

        int fund = Money.fund(server, t.id()), store = food(p, t);
        TownSheets.dawn(server, t);
        helper.assertTrue(food(p, t) == store + 12 && Money.fund(server, t.id()) == fund, "Fields bring 4 food each: " + store + " to " + food(p, t));
        helper.assertTrue(!TownSheets.pick(stranger, t, StandingWork.COIN) && data.sheet(t.id()).work() == StandingWork.FIELDS, "A stranger picks nothing");
        helper.assertTrue(TownSheets.pick(p, t, StandingWork.COIN), "The leader picks");
        store = food(p, t);
        TownSheets.dawn(server, t);
        helper.assertTrue(food(p, t) == store && Money.fund(server, t.id()) == fund + 60, "Coin brings 20 each, and no food: " + fund + " to " + Money.fund(server, t.id()));

        double before = Moods.tomorrow(server, t);
        TownSheets.pick(p, t, StandingWork.DRILL);
        helper.assertTrue(TownSheets.gives(server, t, StandingWork.DRILL) == 3, "The drill adds to the militia");
        TownSheets.pick(p, t, StandingWork.FEAST);
        helper.assertTrue(Moods.tomorrow(server, t) > before, "A feast makes them happier");
        builders(p, t, at.citizens().subList(2, 5), Roles.IDLE);
        helper.assertTrue(TownSheets.gives(server, t, StandingWork.FEAST) == 0, "Nobody builds, nobody feasts");
        helper.succeed();
    }

    /** The town's screen opens on the step that needs the player, and says what threatens the town. */
    @GameTest(template = "floor", batch = "town_sheet_loop", timeoutTicks = 100)
    public static void theTownsScreenShowsTheLoop(GameTestHelper helper) {
        var at = GarrisonGameTests.place(helper, "Loopford", 2, 6);
        Town t = at.town();
        CompoundTag loop = TownSheets.view(at.p(), t).getCompound("Loop");
        helper.assertTrue(loop.getString("Next").equals("INCOME") && loop.getString("SayINCOME").equals("income.works"), "A town without Works is told to build them: " + loop);
        helper.assertTrue(loop.getInt("Springs") == 0 && loop.getInt("Vehicles") == 0 && loop.getInt("Held") == 0 && loop.getInt("Room") != 0, "It holds nothing yet: " + loop);
        helper.assertTrue(loop.getString("SayBUILD").equals("build.yard"), "Vehicles need a Workshop: " + loop);
        helper.assertTrue(loop.getCompound("Kinds").getIntArray("LAND").length == 2 && !loop.getCompound("Kinds").contains("AIR"), "Each kind of vehicle has its own room, and none that can't be built is named: " + loop);
        String says = loop.getString("SayCITIES");
        helper.assertTrue(!says.contains("look") && (loop.contains("Ways") ? loop.getCompound("Ways").size() == 3 : !says.contains("open")), "Only a city somebody has been to shows its three ways in: " + loop);
        int most = dev.primordia.core.civ.vehicle.FleetTuning.now().most();
        helper.assertTrue(loop.getInt("Room") <= most, "Never room for more than all kinds may be together: " + loop);
        helper.assertTrue(!loop.contains("Raid"), "Nobody comes for it: " + loop);
        helper.assertTrue(!loop.contains("CityAt") || !loop.getString("SayCITIES").equals("cities.meet"), "Where a city is stays unknown until somebody has met it: " + loop);
        helper.succeed();
    }

    /** What the sheet says of tomorrow is what the dawn does. */
    @GameTest(template = "floor", batch = "town_sheet_says", timeoutTicks = 100)
    public static void theSheetSaysWhatTheDawnDoes(GameTestHelper helper) {
        var at = GarrisonGameTests.place(helper, "Truehold", 2, 6);
        ServerPlayer p = at.p();
        Town t = at.town();
        var server = p.server;
        Moods.dawn(server, t); // the dawn counts the lamps and flowers in sight, those of an arena next door too; the sheet goes by the last count
        SheetRow loyalty;
        SheetRow defenders = row(p, t, SheetRow.Kind.DEFENDERS).row();
        helper.assertTrue(defenders.value() == dev.primordia.neoforge.civ.war.Defences.of(server, t.id()) && defenders.value() >= 2, "Its two guards are two Defenders at least: " + defenders);
        double safe = TownSheets.security(server, t);
        TownSheets.dawn(server, t);
        builders(p, t, at.citizens().subList(0, 2), Roles.IDLE);
        helper.assertTrue(row(p, t, SheetRow.Kind.DEFENDERS).row().value() < defenders.value(), "Two who stop guarding are missed at once");
        TownSheets.dawn(server, t);
        helper.assertTrue(TownSheets.security(server, t) < safe, "And how well it is watched falls at the dawn");
        loyalty = row(p, t, SheetRow.Kind.LOYALTY).row();
        TownSavedData.get(server).tickOnlineDay(t.id());
        Moods.dawn(server, t);
        double mood = Moods.of(server, t.id()).mood();
        helper.assertTrue(Math.abs(mood - loyalty.value() - loyalty.change()) < 1e-6, "So does loyalty: " + loyalty + ", and it is " + mood);
        CompoundTag sheet = TownSheets.view(p, t);
        helper.assertTrue(SheetTags.rows(sheet).size() == 4 && sheet.getList("Places", Tag.TAG_COMPOUND).size() == 1 && sheet.getBoolean("May"), "Four numbers, and nowhere else to go: " + sheet);
        helper.assertTrue(sheet.contains("Sites"), "And the places in town they hang over: " + sheet);
        helper.assertTrue(SheetTags.rows(sheet).get(3).row().equals(row(p, t, SheetRow.Kind.DEFENDERS).row()), "A row reads as it was sent");
        helper.succeed();
    }

    /** A city nobody met has no sheet; one only seen has words; one that is known, or held, has numbers. */
    @GameTest(template = "floor", batch = "town_sheet_city", timeoutTicks = 100)
    public static void aRivalsSheetShowsWhatWasSeen(GameTestHelper helper) {
        var at = GarrisonGameTests.place(helper, "Lookout", 0, 2);
        ServerPlayer p = at.p();
        Town t = at.town();
        var data = RivalCityData.get(p.server);
        var body = dev.primordia.neoforge.civ.rival.RivalCities.people(helper.getLevel(), helper.getLevel().getBiome(helper.absolutePos(net.minecraft.core.BlockPos.ZERO)), 7);
        RivalCity c = CivilizationGameTests.city(helper, t, "Farholm", 0, 12).withSpecies(body.id());
        data.put(c);
        try {
            helper.assertTrue(CitySheets.view(p, t, UUID.randomUUID()).isEmpty(), "No sheet for a city it never met");
            CityStanding met = data.existing(c.id(), t.id()).orElseThrow();
            data.put(CityStanding.fresh(c.id(), t.id(), 0));
            helper.assertTrue(CitySheets.view(p, t, c.id()).isEmpty(), "Nor for one it only heard of");
            data.put(met);
            CompoundTag seen = CitySheets.view(p, t, c.id()).orElseThrow();
            helper.assertTrue(seen.getString("Kind").equals("rival") && !seen.getBoolean("Known"), "It is a rival it has only seen: " + seen);
            helper.assertTrue(SheetTags.rows(seen).size() == 4 && SheetTags.rows(seen).stream().allMatch(r -> !r.word().isEmpty() && r.row().value() == 0 && r.row().causes().isEmpty()), "And no number is sent: " + seen);
            CompoundTag folk = seen.getCompound("Folk");
            helper.assertTrue(!folk.getString("Way").isEmpty() && !folk.getString("Contest").isEmpty() && !folk.getString("Waking").isEmpty() && !folk.getString("Class").isEmpty() && !folk.contains("Likes") && !folk.contains("Dislikes") && !folk.contains("Food"), "How its people live, and not what they like: " + seen);
            var atlas = dev.primordia.neoforge.civ.rival.Atlas.view(p).orElseThrow().cities().stream().filter(x -> x.name().equals("Farholm")).findFirst().orElseThrow();
            helper.assertTrue(atlas.people().equals(folk), "The Atlas says the same: " + atlas.people());
            data.put(met.withLoyalty(60).withHeld(Optional.of(new CityStanding.Held(HeldKind.KINDRED, 0, false, true))));
            CompoundTag held = CitySheets.view(p, t, c.id()).orElseThrow();
            helper.assertTrue(held.getString("Kind").equals("held") && held.getBoolean("Known") && held.getList("Places", Tag.TAG_COMPOUND).size() == 2, "Held, with arrows back to the town: " + held);
            helper.assertTrue(SheetTags.rows(held).stream().allMatch(r -> r.word().isEmpty()) && SheetTags.rows(held).get(2).row().value() == 60, "All of its numbers: " + held);
            CompoundTag theirs = held.getCompound("Folk");
            helper.assertTrue(theirs.getString("Way").equals(folk.getString("Way")) && theirs.getList("Likes", Tag.TAG_STRING).size() == 2 && !theirs.getString("Dislikes").isEmpty() && !theirs.getString("Food").isEmpty(), "And what its people like: " + held);
            helper.assertTrue(SheetTags.rows(held).get(3).row().value() == dev.primordia.neoforge.civ.war.Defences.ofCity(p.server, c.id()), "Its Defenders are those Force goes by: " + held);
            RivalCity other = CivilizationGameTests.city(helper, t, "Goldmere", 6, 12);
            var lead = new dev.primordia.core.civ.rival.CityRace.Lead(other.id(), 1_500);
            data.setRace(c.id(), new dev.primordia.core.civ.rival.CityRace(java.util.Map.of(dev.primordia.core.civ.rival.Bar.TRADE, lead)));
            helper.assertTrue(!TownSheets.loop(p.server, t).contains("Rival"), "15 of 100 is no danger yet");
            data.setRace(c.id(), new dev.primordia.core.civ.rival.CityRace(java.util.Map.of(dev.primordia.core.civ.rival.Bar.TRADE, new dev.primordia.core.civ.rival.CityRace.Lead(other.id(), 4_000))));
            CompoundTag loop = TownSheets.loop(p.server, t);
            helper.assertTrue(loop.getString("Rival").equals("Goldmere") && loop.getString("RivalBar").equals("trade") && loop.getString("RivalAt").equals("Farholm"), "Who is buying the city it holds is told in red: " + loop);
        } finally {
            CivilizationGameTests.cleanUp(helper, t); // a city left here would be raided in other tests
        }
        helper.succeed();
    }

    /** A town saved by 0.40.1 has no sheet: it loads with the defaults, and what it keeps from then on is read back. */
    @GameTest(template = "floor", batch = "town_sheet_saves")
    public static void anOlderTownGetsASheet(GameTestHelper helper) throws Exception {
        CompoundTag old = SaveCorpus.read(SaveCorpus.root().resolve("0.40.1/world/primordia_towns.snbt"));
        var provider = helper.getLevel().registryAccess();
        var file = SaveFiles.WORLD.get("primordia_towns");
        helper.assertTrue(!old.contains("Sheets") && !old.getList("Towns", Tag.TAG_COMPOUND).isEmpty(), "0.40.1 knew no sheets");
        TownSavedData data = (TownSavedData) file.factory().deserializer().apply(old.copy(), provider);
        UUID town = data.all().iterator().next().id();
        helper.assertTrue(data.sheet(town).equals(TownSheet.NEW), "It has the defaults: " + data.sheet(town));
        CompoundTag same = data.save(new CompoundTag(), provider);
        helper.assertTrue(!same.contains("Sheets"), "And saves none while nothing changed");
        TownSheet kept = new TownSheet(42.5, StandingWork.DRILL, java.util.Map.of(Roles.GATHERER, 12));
        data.putSheet(town, kept);
        CompoundTag now = data.save(new CompoundTag(), provider);
        TownSavedData again = (TownSavedData) file.factory().deserializer().apply(now.copy(), provider);
        helper.assertTrue(again.sheet(town).equals(kept) && again.get(town).equals(data.get(town)), "What it keeps is read back: " + again.sheet(town));
        now.remove("Sheets");
        helper.assertTrue(now.equals(same), "And nothing else in the file changed");
        helper.succeed();
    }

    /** A lost raid takes less from a safe town: the same rule for its goods, its money and its food. */
    @GameTest(template = "floor", batch = "town_sheet_raid", timeoutTicks = 100)
    public static void securityKeepsGoodsFromRaiders(GameTestHelper helper) {
        var at = GarrisonGameTests.place(helper, "Safehold", 0, 2);
        ServerPlayer p = at.p();
        Town t = at.town();
        var data = TownSavedData.get(p.server);
        RivalCity c = CivilizationGameTests.city(helper, t, "Grabholt", 0, 12);
        try {
            long[] lost = new long[2];
            for (int i = 0; i < 2; i++) {
                data.putSheet(t.id(), new TownSheet(100 * i, StandingWork.FIELDS, java.util.Map.of()));
                data.putLedger(t.id(), data.ledger(t.id()).receive(Resource.MATERIALS, 400 - data.ledger(t.id()).amount(Resource.MATERIALS)));
                long before = data.ledger(t.id()).amount(Resource.MATERIALS);
                dev.primordia.neoforge.civ.war.TownRaids.forTestsPlunder(p.server, t, c.id());
                lost[i] = before - data.ledger(t.id()).amount(Resource.MATERIALS);
            }
            helper.assertTrue(lost[0] > 0 && lost[1] == lost[0] / 2, "Half as much: " + lost[0] + ", then " + lost[1]);
        } finally {
            CivilizationGameTests.cleanUp(helper, t); // a city left here would be raided in other tests
        }
        helper.succeed();
    }

    /** The Goods page finds the town's own chest, the nearest one to the Hall, and says nothing of a place the town doesn't have. */
    @GameTest(template = "floor", batch = "town_sheet_goods", timeoutTicks = 100)
    public static void theGoodsPageFindsTheTownsChest(GameTestHelper helper) {
        var at = GarrisonGameTests.place(helper, "Chestford", 0, 2);
        Town t = at.town();
        var level = helper.getLevel();
        CompoundTag none = TownSheets.goodSites(level, t);
        helper.assertTrue(!none.contains("food") && !none.contains("money"), "A new town has no Granary and no Works: " + none);
        var hall = new net.minecraft.core.BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
        var near = hall.offset(2, 0, 0);
        var far = hall.offset(4, 0, 0);
        level.setBlockAndUpdate(far, Primordia.TOWN_CHEST.get().defaultBlockState());
        level.setBlockAndUpdate(near, Primordia.TOWN_CHEST.get().defaultBlockState());
        CompoundTag sites = TownSheets.goodSites(level, t);
        for (var chest : List.of(near, far)) level.removeBlock(chest, false); // or the next town founded near has them
        helper.assertTrue(sites.contains("materials") && sites.getLong("materials") == near.asLong(), "The one nearest the Hall: " + sites);
        helper.assertTrue(dev.primordia.neoforge.civ.Towns.goods(level.getServer(), t.id()).stream().map(g -> g.id()).toList().equals(List.of("food", "materials", "money")), "The page goes by these names");
        helper.succeed();
    }
}
