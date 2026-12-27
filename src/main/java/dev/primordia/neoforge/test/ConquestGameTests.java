package dev.primordia.neoforge.test;

import dev.primordia.core.civ.rival.ConquestRules;
import dev.primordia.core.civ.rival.ConquestRules.Conquest;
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
    private static Conquest planned(GameTestHelper helper) {
        BlockPos hall = helper.absolutePos(BlockPos.ZERO);
        Conquest c = Conquest.plan(4242, UUID.randomUUID(), hall.getX(), hall.getZ(), 3, 16, 2);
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
        forTestsSet(server, Conquest.NONE);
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
                Conquest c = stage == Stage.NONE ? Conquest.NONE : planned(helper).at(stage).change(ConquestRules.seed(4242, 3), p -> p.dropped("somebody was there first"));
                if (stage == Stage.WON) c = c.joinedBy(List.of(new ConquestRules.Member(UUID.randomUUID(), 4, List.of(UUID.randomUUID()), 9, 19, 1_700_000_000_000L)));
                forTestsSet(server, c);
                helper.assertTrue(forTestsReadsBack(server), "A record that is " + stage + " reads back as it was");
            }
        } finally {
            forTestsSet(server, Conquest.NONE);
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
            forTestsSet(server, Conquest.NONE);
            forTestsStart(server);
            helper.assertTrue(state(server).stage() == Stage.OPEN && state(server).count(false) == 15 && state(server).count(true) == 2, "A lost record is made again from the places");
            helper.assertTrue(new HashSet<>(state(server).empires()).equals(empires), "With its empires");
            helper.assertTrue(!dev.primordia.neoforge.civ.rival.Conquest.begin(server), "It can't be opened twice");
            Set<UUID> before = standing(server);
            forTestsStart(server);
            helper.assertTrue(standing(server).equals(before) && data.get(changed.id()).orElseThrow().y() == 77, "Nothing is made twice from it");
            helper.assertTrue(dev.primordia.neoforge.civ.rival.Conquest.apart(server, state(server).empires().get(0), UUID.randomUUID())
                    && !dev.primordia.neoforge.civ.rival.Conquest.apart(server, state(server).empires().get(0), state(server).empires().get(1)), "Its empires meet each other and nobody else");
        } finally {
            clean(server);
        }
        helper.succeed();
    }
}
