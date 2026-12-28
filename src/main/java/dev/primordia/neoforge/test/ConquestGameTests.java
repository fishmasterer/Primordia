package dev.primordia.neoforge.test;

import dev.primordia.core.faction.Side;
import dev.primordia.neoforge.civ.Diplomacy;
import dev.primordia.neoforge.civ.war.TownWars;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.neoforge.civ.Spire;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.Conquest;
import dev.primordia.neoforge.civ.rival.ConquestTowns;
import dev.primordia.neoforge.civ.rival.WorldKing;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.war.TownSides;
import dev.primordia.neoforge.clock.WorldClock;
import net.minecraft.server.level.ServerPlayer;
import dev.primordia.core.civ.rival.ConquestRules;
import dev.primordia.core.civ.rival.ConquestRules.Place;
import dev.primordia.core.civ.rival.ConquestRules.Stage;
import dev.primordia.core.civ.rival.ConquestRules.Status;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static dev.primordia.neoforge.civ.rival.Conquest.forTestsOpen;
import static dev.primordia.neoforge.civ.rival.Conquest.forTestsReadsBack;
import static dev.primordia.neoforge.civ.rival.Conquest.forTestsSet;
import static dev.primordia.neoforge.civ.rival.Conquest.forTestsStart;
import static dev.primordia.neoforge.civ.rival.Conquest.state;

/** The conquest of the world (docs/conquest.md): its record, and what each start of the server makes of it. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ConquestGameTests {
    private ConquestGameTests() {}

    /** Sixteen cities and two castles far away, as they are when the leader may open the map. */
    private static ConquestRules.Conquest planned(GameTestHelper helper) {
        BlockPos hall = helper.absolutePos(BlockPos.ZERO);
        ConquestRules.Conquest c = ConquestRules.Conquest.plan(4242, UUID.randomUUID(), hall.getX(), hall.getZ(), 3, 16, 2);
        for (int k = 0; k < 16; k++) {
            double a = 2 * Math.PI * k / 16;
            c = c.with(new Place(false, ConquestRules.seed(c.seed(), k), (int) (c.x() + Math.cos(a) * 9000), (int) (c.z() + Math.sin(a) * 9000), ConquestRules.level(k), 0, 0, Status.PLANNED, ""));
        }
        for (int k = 0; k < 2; k++) {
            Place lord = c.places().get(k * 5);
            c = c.with(new Place(true, ConquestRules.seed(c.seed(), 5000 + k), lord.x() + 400, lord.z(), ConquestRules.CASTLE_LEVEL, lord.seed(), 0, Status.PLANNED, ""));
        }
        return c.with(ConquestRules.share(c.places(), c.x(), c.z(), ConquestRules.EMPIRES)).at(Stage.READY);
    }

    private static void clean(MinecraftServer server) {
        for (UUID id : List.copyOf(RivalCityData.get(server).conquest())) RivalCityWorld.forget(server, id);
        forTestsSet(server, ConquestRules.Conquest.NONE);
    }

    /** What stands of it, whatever the record says. */
    private static Set<UUID> standing(MinecraftServer server) {
        return new HashSet<>(RivalCityData.get(server).conquest());
    }

    @GameTest(template = "floor", batch = "conquest_record", timeoutTicks = 100)
    public static void theConquestsRecordIsKept(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        helper.assertTrue(state(server).stage() == Stage.NONE, "A world nobody asked it in has none");
        try {
            for (Stage stage : Stage.values()) {
                ConquestRules.Conquest c = stage == Stage.NONE ? ConquestRules.Conquest.NONE : planned(helper).at(stage).change(ConquestRules.seed(4242, 3), p -> p.dropped("somebody was there first"));
                if (stage == Stage.WON) c = c.joinedBy(List.of(new ConquestRules.Member(UUID.randomUUID(), 4, List.of(UUID.randomUUID()), 9, 19, 1_700_000_000_000L)));
                forTestsSet(server, c);
                helper.assertTrue(forTestsReadsBack(server), "A record that is " + stage + " reads back as it was");
            }
        } finally {
            forTestsSet(server, ConquestRules.Conquest.NONE);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "conquest_open", timeoutTicks = 100)
    public static void theConquestOpensAndIsMended(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        RivalCityData data = RivalCityData.get(server);
        try {
            forTestsSet(server, planned(helper));
            helper.assertTrue(standing(server).isEmpty(), "Nothing of a plan is in the world");
            forTestsOpen(server);
            Set<UUID> all = standing(server);
            helper.assertTrue(state(server).stage() == Stage.OPEN && all.size() == 18, "It opens with all its places, not " + all.size());
            helper.assertTrue(state(server).places().stream().allMatch(p -> p.status() == Status.STANDS), "The record knows that they stand");
            Set<UUID> empires = new HashSet<>();
            for (UUID id : all) if (!data.get(id).orElseThrow().castle()) empires.add(Civilizations.of(server, id).orElseThrow().id());
            helper.assertTrue(empires.size() == 8 && empires.equals(new HashSet<>(state(server).empires())), "Its cities are under eight empires, not " + empires.size());
            UUID castle = all.stream().filter(id -> data.get(id).orElseThrow().castle()).findFirst().orElseThrow();
            helper.assertTrue(data.lord(castle).filter(all::contains).isPresent(), "A castle has its lord");

            // One is gone from the save, and another isn't as it was founded.
            List<UUID> cities = all.stream().filter(id -> !data.get(id).orElseThrow().castle() && data.lord(castle).filter(id::equals).isEmpty()).toList();
            RivalCity changed = data.get(cities.get(0)).orElseThrow(), gone = data.get(cities.get(1)).orElseThrow();
            data.put(changed.at(changed.x(), 77, changed.z()));
            data.forgetCity(gone.id());
            forTestsStart(server);
            helper.assertTrue(standing(server).equals(all), "The next start brings back what went missing");
            helper.assertTrue(data.get(gone.id()).filter(x -> x.x() == gone.x() && x.z() == gone.z() && x.name().equals(gone.name())).isPresent(), "It is the same city as before");
            helper.assertTrue(data.get(changed.id()).orElseThrow().y() == 77, "What stands isn't touched");

            // The server stopped in the middle of the opening.
            data.forgetCity(gone.id());
            forTestsSet(server, state(server).at(Stage.OPENING));
            forTestsStart(server);
            helper.assertTrue(state(server).stage() == Stage.OPEN && standing(server).equals(all), "An opening that was cut short is finished");

            // Given up for good.
            RivalCityWorld.forget(server, gone.id());
            forTestsStart(server);
            helper.assertTrue(data.get(gone.id()).isEmpty() && state(server).count(false) == 15, "A place given up stays away");

            // The record is lost.
            forTestsSet(server, ConquestRules.Conquest.NONE);
            forTestsStart(server);
            helper.assertTrue(state(server).stage() == Stage.OPEN && state(server).count(false) == 15 && state(server).count(true) == 2, "A lost record is made again from the places");
            helper.assertTrue(new HashSet<>(state(server).empires()).equals(empires), "With its empires");
            helper.assertTrue(!Conquest.begin(server), "It can't be opened twice");
            Set<UUID> before = standing(server);
            forTestsStart(server);
            helper.assertTrue(standing(server).equals(before) && data.get(changed.id()).orElseThrow().y() == 77, "Nothing is made twice from it");
            helper.assertTrue(Conquest.apart(server, state(server).empires().get(0), UUID.randomUUID())
                    && !Conquest.apart(server, state(server).empires().get(0), state(server).empires().get(1)), "Its empires meet each other and nobody else");
        } finally {
            clean(server);
        }
        helper.succeed();
    }

    private static Town town(GameTestHelper helper, UUID leader, String name, int off) {
        BlockPos hall = helper.absolutePos(new BlockPos(2, 1, 2));
        Town t = new Town(UUID.randomUUID(), leader, name, new Town.Hall(helper.getLevel().dimension().location().toString(), hall.getX() + off, hall.getY(), hall.getZ()), TownStyle.MERCANTILE, 14, 0);
        TownSavedData.get(helper.getLevel().getServer()).put(t);
        return t;
    }

    private static boolean may(MinecraftServer server, Town t, UUID place) {
        return ConquestTowns.refusal(server, t.id(), place).isEmpty();
    }

    /** Joining and leaving the conquest, and which places each side has to leave alone. */
    @GameTest(template = "floor", batch = "conquest_towns", timeoutTicks = 100)
    public static void aTownJoinsTheConquestAndLeaves(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        MinecraftServer server = p.server;
        RivalCityData data = RivalCityData.get(server);
        Town t = town(helper, p.getUUID(), "Joinham", 0), away = town(helper, UUID.randomUUID(), "Farley", 5000), outside = town(helper, UUID.randomUUID(), "Stillwick", -5000);
        try {
            UUID mine = RivalCities.ensureRing(server, t).get(0), theirs = RivalCities.ensureRing(server, outside).get(0);
            int stage = data.atlas(t.id()).size();
            RivalCities.join(server, mine, t.id(), HeldKind.JOINED, 60);
            helper.assertTrue(ConquestTowns.joinRefusal(p, t).isPresent(), "There is no conquest to join");
            forTestsSet(server, planned(helper));
            forTestsOpen(server);
            List<UUID> cities = data.conquest().stream().filter(id -> !data.get(id).orElseThrow().castle()).toList();
            UUID one = cities.get(0), two = cities.get(1);

            helper.assertTrue(!may(server, t, one) && !RivalCities.join(server, one, t.id(), HeldKind.JOINED, 60), "A town outside can't take a place of the conquest");
            helper.assertTrue(!ConquestTowns.join(p, t), "Nor join before its stage is over");
            Spire.forTestsRaised(server, t.id(), true);
            helper.assertTrue(ConquestTowns.join(p, t) && ConquestTowns.in(server, t.id()), "Then it may");
            helper.assertTrue(data.atlas(t.id()).size() == stage + 16 && data.stageAtlas(t.id()).size() == stage, "Its Atlas shows the conquest's cities, and its stage counts its own alone");
            helper.assertTrue(Spire.count(server, t).atlas() == stage, "So does its Spire");
            helper.assertTrue(may(server, t, one) && !may(server, t, theirs), "It may take the conquest's places, and not another town's stage");
            RivalCity empire = data.get(one).orElseThrow();
            helper.assertTrue(Conquest.sheltered(server, empire, data.get(mine).orElseThrow()) && Conquest.sheltered(server, empire, data.get(theirs).orElseThrow())
                    && !Conquest.sheltered(server, empire, data.get(two).orElseThrow()), "No lord of an empire goes for a town's own places");

            // Another town in it, with nobody on.
            RivalCities.join(server, data.stageAtlas(away.id()).stream().findFirst().orElseGet(() -> RivalCities.ensureRing(server, away).get(0)), away.id(), HeldKind.JOINED, 60);
            UUID home = data.stageAtlas(away.id()).get(0);
            ConquestTowns.forTestsEnter(server, away);
            helper.assertTrue(RivalCities.join(server, two, away.id(), HeldKind.JOINED, 60), "It conquers a city");
            helper.assertTrue(!may(server, t, two) && !may(server, t, home), "Nobody touches what it has while it is away");
            ConquestTowns.forTestsLastOn(server, away.id(), System.currentTimeMillis() - 8 * 86_400_000L);
            helper.assertTrue(may(server, t, two) && !may(server, t, home), "After a week what it conquered may be attacked, and what it entered with still not");

            // Leaving.
            helper.assertTrue(RivalCities.join(server, one, t.id(), HeldKind.JOINED, 60), "The first town conquers one too");
            helper.assertTrue(!ConquestTowns.leave(p, t), "It stays for 5 days");
            ConquestTowns.forTestsJoined(server, t.id(), WorldClock.day(server) - 5);
            helper.assertTrue(ConquestTowns.leave(p, t) && !ConquestTowns.in(server, t.id()), "Then it may leave");
            helper.assertTrue(RivalCities.holder(server, one).isEmpty() && RivalCities.holder(server, mine).filter(t.id()::equals).isPresent(), "It gives back what it conquered and keeps what it came with");
            helper.assertTrue(data.atlas(t.id()).size() == stage && !ConquestTowns.join(p, t), "Its Atlas is as before, and it can't come back at once");
        } finally {
            done(server, List.of(t, away, outside));
        }
        helper.succeed();
    }

    /** A town may be in the conquest and in space: a Launch Pad takes nothing from it, and doesn't keep its conquests from towns without one. */
    @GameTest(template = "floor", batch = "conquest_pad", timeoutTicks = 100)
    public static void aTownInTheConquestGoesToSpaceToo(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper), q = TestPlayers.mock(helper);
        MinecraftServer server = p.server;
        Town t = town(helper, p.getUUID(), "Skyward", 0), other = town(helper, q.getUUID(), "Groundham", 5000);
        BlockPos pad = helper.absolutePos(new BlockPos(1, 2, 1));
        try {
            TownWars.forTestsSwitch = true;
            Diplomacy.meet(server, t.id(), other.id());
            forTestsSet(server, planned(helper));
            forTestsOpen(server);
            Voyage.forTestsSetPad(helper.getLevel(), t.id(), pad);
            Spire.forTestsRaised(server, t.id(), true);
            Spire.forTestsRaised(server, other.id(), true);
            helper.assertTrue(ConquestTowns.join(p, t) && ConquestTowns.in(server, t.id()), "A town with a pad may join");
            List<UUID> all = List.copyOf(standing(server));
            RivalCities.ensureRing(server, t);
            UUID place = all.get(0), stage = RivalCityData.get(server).stageAtlas(t.id()).get(0);
            RivalCities.join(server, place, t.id(), HeldKind.JOINED, 60);

            helper.assertTrue(pads(server, t, other, place) && pads(server, other, t, place), "No war over it with a town outside");
            ConquestTowns.forTestsEnter(server, other);
            helper.assertTrue(!pads(server, t, other, place) && !pads(server, other, t, place), "With both in it, either may go to war for its places");
            helper.assertTrue(pads(server, other, t, null) && pads(server, other, t, stage), "But not for tribute, nor for a city of the stage before");

            long today = WorldClock.day(server);
            TownWars.forTestsWar(server, other.id(), t.id(), place, today);
            Voyage.forTestsForget(server, t.id(), List.of());
            helper.assertTrue(TownWars.padWarning(p, t).isEmpty(), "Its leader is asked nothing for a pad");
            Voyage.forTestsSetPad(helper.getLevel(), t.id(), pad);
            TownWars.padPlaced(server, t.id());
            helper.assertTrue(TownWars.war(server, t.id(), other.id()).isPresent() && ConquestTowns.in(server, t.id())
                    && RivalCities.holder(server, place).filter(t.id()::equals).isPresent(), "A pad ends no such war and gives back nothing");

            ConquestTowns.forTestsJoined(server, t.id(), today - ConquestRules.STAY_DAYS);
            helper.assertTrue(ConquestTowns.leave(p, t) && RivalCities.holder(server, place).isEmpty() && TownWars.war(server, t.id(), other.id()).isEmpty(), "Leaving gives it back and ends the war for it");
        } finally {
            TownWars.forTestsSwitch = null;
            TownWars.forTestsForget(server, t.id());
            for (Town x : List.of(t, other)) {
                Diplomacy.Data.get(server).forget(x.id());
                Relations.forget(server, Side.town(x.id()));
            }
            Voyage.forTestsForget(server, t.id(), List.of());
            done(server, List.of(t, other));
        }
        helper.succeed();
    }

    /** Whether it is their Launch Pads that keep one town from going to war with another. */
    private static boolean pads(MinecraftServer server, Town t, Town o, UUID city) {
        return TownWars.refusal(server, t, o, city).filter(s -> s.contains("Launch Pad")).isPresent();
    }

    /** It is won by the side that holds every place of it, and only then. */
    @GameTest(template = "floor", batch = "conquest_won", timeoutTicks = 100)
    public static void theConquestIsWon(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        MinecraftServer server = p.server;
        Town t = town(helper, p.getUUID(), "Allham", 0);
        try {
            forTestsSet(server, planned(helper));
            forTestsOpen(server);
            ConquestTowns.forTestsEnter(server, t);
            List<UUID> all = List.copyOf(standing(server));
            for (UUID id : all.subList(1, all.size())) helper.assertTrue(RivalCities.join(server, id, t.id(), HeldKind.JOINED, 60), "It takes " + id);
            ConquestTowns.forTestsTick(server);
            helper.assertTrue(state(server).stage() == Stage.OPEN, "One place is still missing");
            helper.assertTrue(Conquest.tooMuch(server, TownSides.id(server, t.id())), "It has more than half of the cities");
            RivalCities.join(server, all.get(0), t.id(), HeldKind.JOINED, 60);
            ConquestTowns.forTestsTick(server);
            helper.assertTrue(state(server).stage() == Stage.WON && ConquestTowns.conqueror(server, t.id()), "With the last it is won");
            ServerPlayer q = TestPlayers.mock(helper);
            for (int i = 0; i < 2; i++) for (ServerPlayer who : List.of(p, q)) WorldKing.forTestsTick(who);
            helper.assertTrue(WorldKing.crowned(p) && !WorldKing.is(q), "Its leader is King of the world, and nobody else");
            helper.assertTrue(p.getInventory().countItem(WorldKing.MONUMENT_ITEM.get()) == 1 && q.getInventory().countItem(WorldKing.MONUMENT_ITEM.get()) == 0, "They get one monument");
            helper.assertTrue(p.getDisplayName().getString().contains(", King of the world"), "Their name says so: " + p.getDisplayName().getString());
            WorldKing.forTestsUse(q);
            helper.assertTrue(WorldKing.crowned(p), "Another's hand leaves the crown where it is");
            WorldKing.forTestsUse(p);
            helper.assertTrue(WorldKing.is(p) && !WorldKing.crowned(p), "The monument takes it off");
            WorldKing.forTestsUse(p);
            helper.assertTrue(WorldKing.crowned(p), "And puts it on");
        } finally {
            done(server, List.of(t));
        }
        helper.succeed();
    }

    /** What the leader is offered on the Towns page, from the last banner on. */
    @GameTest(template = "floor", batch = "conquest_choice", timeoutTicks = 100)
    public static void theLeaderChoosesTheConquest(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper), q = TestPlayers.mock(helper);
        MinecraftServer server = p.server;
        Town t = town(helper, p.getUUID(), "Choosing", 0), other = town(helper, q.getUUID(), "Watching", 5000);
        try {
            helper.assertTrue(ConquestTowns.choice(p, t).isEmpty(), "Nothing is offered before the stage is over");
            Spire.forTestsRaised(server, t.id(), true);
            Spire.forTestsRaised(server, other.id(), true);
            offers(helper, p, t, ConquestTowns.ASK, true);
            helper.assertTrue(ConquestTowns.press(p, ConquestTowns.ASK) && state(server).stage() == Stage.PLANNING, "One press begins the search");
            offers(helper, p, t, ConquestTowns.OPEN, false);
            offers(helper, q, other, ConquestTowns.ASK, false);
            helper.assertTrue(standing(server).isEmpty() && Conquest.dismiss(server), "Nothing is in the world yet");

            forTestsSet(server, planned(helper)); // sixteen cities are too few
            helper.assertTrue(!Conquest.begin(server) && state(server).stage() == Stage.READY, "Too few places can't be opened");
            forTestsOpen(server);
            offers(helper, q, other, ConquestTowns.JOIN, true);
            helper.assertTrue(!ConquestTowns.press(q, ConquestTowns.JOIN) && !ConquestTowns.in(server, other.id()), "The first press asks");
            helper.assertTrue(ConquestTowns.press(q, ConquestTowns.JOIN) && ConquestTowns.in(server, other.id()), "The second joins");
            offers(helper, q, other, ConquestTowns.LEAVE, false);
        } finally {
            done(server, List.of(t, other));
        }
        helper.succeed();
    }

    private static void offers(GameTestHelper helper, ServerPlayer p, Town t, String what, boolean enabled) {
        var c = ConquestTowns.choice(p, t).orElse(null);
        helper.assertTrue(c != null && c.what().equals(what) && c.enabled() == enabled, t.name() + " is offered " + what + ", not " + c);
    }

    private static void done(MinecraftServer server, List<Town> towns) {
        clean(server);
        RivalCityData data = RivalCityData.get(server);
        for (Town t : towns) {
            Spire.forTestsRaised(server, t.id(), false);
            for (UUID id : data.atlas(t.id())) RivalCityWorld.forget(server, id);
            data.forgetTown(t.id());
            TownSavedData.get(server).remove(t.id());
        }
    }
}
