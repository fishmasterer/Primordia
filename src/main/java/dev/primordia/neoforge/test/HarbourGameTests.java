package dev.primordia.neoforge.test;

import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.errand.Captains;
import dev.primordia.core.voyage.errand.Errand;
import dev.primordia.core.voyage.errand.ErrandBook;
import dev.primordia.core.voyage.errand.ErrandRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Errands;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Harbour;
import dev.primordia.neoforge.voyage.Hunts;
import dev.primordia.neoforge.voyage.Jobs;
import dev.primordia.neoforge.voyage.ShipHails;
import dev.primordia.neoforge.voyage.Voids.CorsairEntity;
import dev.primordia.neoforge.voyage.headquarters.HqVisits;
import dev.primordia.neoforge.voyage.headquarters.Stations;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Empires' ships at their headquarters: they wait there, leave from there and come back, and one who doesn't is looked for. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class HarbourGameTests {
    private HarbourGameTests() {}

    @GameTest(template = "floor", batch = "errands_harbour", timeoutTicks = 60000, skyAccess = true)
    public static void shipsWaitAtTheirHeadquarters(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel deep = Deep.level(server);
        Star home = EmpireRealms.realms(server).values().stream().map(r -> Galaxies.galaxy(server).star(r.home()).orElseThrow()).filter(s -> Stations.forTestsDue(server, s)).findFirst().orElseThrow();
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        r.p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        Set<ChunkPos> held = new HashSet<>();
        helper.startSequence().thenWaitUntil(() -> {
            Stations.forTestsLook(server, home);
            HqVisits.Here h = Stations.standing(server, home.address()).orElse(null);
            helper.assertTrue(h != null, "Waiting for the station");
            for (int i = 0; i < Captains.EACH; i++) {
                BlockPos at = BlockPos.containing(Harbour.forTestsPlace(h, i).orElseThrow());
                if (held.add(new ChunkPos(at))) deep.setChunkForced(at.getX() >> 4, at.getZ() >> 4, true);
                helper.assertTrue(deep.areEntitiesLoaded(ChunkPos.asLong(at)) && deep.isPositionEntityTicking(at), "Waiting for the place to load");
            }
        }).thenExecute(() -> {
            HqVisits.Here h = Stations.standing(server, home.address()).orElseThrow();
            String empire = h.empire();
            Vec3 place = Harbour.forTestsPlace(h, 1).orElseThrow();
            Star other = Galaxies.galaxy(server).star(EmpireRealms.forTestsBorderStar(server, empire)).orElseThrow();
            String spice = Empires.wants(server, Galaxies.STAR + home.address()).iterator().next().id;
            try {
                Errands.forTestsSet(server, ErrandBook.EMPTY.start(new Errand(0, empire, home.address(), other.address(), spice, ErrandRules.LOTS, 200, false)));
                r.flyTo(deep, BlockPos.containing(place).above(40));
                Harbour.forTestsSecond(server, r.p);
                CorsairEntity c = Harbour.forTestsShip(empire, 1);
                helper.assertTrue(c != null && c.position().distanceTo(place) < 1 && deep.noCollision(c), "The ship that is to leave lies at its place, clear of the station: " + c);
                for (int i = 0; i < Captains.EACH; i++) helper.assertTrue(Harbour.forTestsPlace(h, i).filter(v -> v.distanceTo(r.p.position()) > 150).isPresent() || Harbour.forTestsShip(empire, i) != null, "And so do those with nothing to do: " + i);
                helper.assertTrue(ShipHails.forTestsTalk(r.p, c).notes().toString().contains("waits_for"), "Hailed, it says where it is to go");
                helper.assertTrue(Harbour.forTestsLines(server, r.town.id(), empire).size() == Captains.EACH, "All three are on the board: " + Harbour.forTestsLines(server, r.town.id(), empire));
                // It leaves.
                Errands.forTestsSet(server, Errands.forTestsBook(server).pass(220, Set.of()));
                Errands.forTestsSecond(server, r.p);
                Harbour.forTestsSecond(server, r.p);
                CorsairEntity out = Errands.forTestsShip(1);
                helper.assertTrue(Harbour.forTestsShip(empire, 1) == null && c.isRemoved() && out != null && out.position().distanceTo(place) < 60, "It sets out from there: " + out);
                // It lands far away, and comes back.
                Errands.forTestsSet(server, Errands.forTestsBook(server).pass(ErrandRules.TRIP, Set.of()));
                Errands.forTestsSecond(server);
                List<Errand> back = Errands.forTestsBook(server).out();
                helper.assertTrue(back.size() == 1 && back.get(0).kind() == Errand.Kind.HOME && back.get(0).to() == home.address() && Captains.of(back.get(0)) == 1, "It is on its way home: " + back);
                Errands.forTestsSet(server, Errands.forTestsBook(server).pass(ErrandRules.TRIP - 40, Set.of()));
                helper.assertTrue(Errands.forTestsAt(server, back.get(0).id()).filter(v -> v.distanceTo(place) < 60).isPresent(), "To its own place");
                Errands.forTestsSet(server, Errands.forTestsBook(server).pass(40, Set.of()));
                Errands.forTestsSecond(server);
                Harbour.forTestsSecond(server, r.p);
                helper.assertTrue(Errands.forTestsBook(server).out().isEmpty() && Harbour.forTestsShip(empire, 1) != null, "Where it lies again");
                // Another time it doesn't come back.
                Errand lost = new Errand(1, empire, home.address(), other.address(), spice, 4, 0, false);
                Errands.forTestsSet(server, Errands.forTestsBook(server).miss(lost, other.address()));
                Harbour.forTestsSecond(server, r.p);
                helper.assertTrue(Harbour.forTestsShip(empire, 1) == null, "Its place is empty");
                ErrandBook b = Errands.forTestsBook(server);
                helper.assertTrue(Errands.forTestsReload(server).get().equals(b), "Which is saved");
                Jobs.forTestsPut(server, r.town.id(), empire, List.of());
                helper.assertTrue(Harbour.forTestsFind(server, r.town.id(), b.missing().get(0)) && !Harbour.forTestsFind(server, r.town.id(), b.missing().get(0)), "They ask the town to look, once");
                EmpireJob j = Jobs.forTestsOpen(server, r.town.id(), empire).stream().filter(x -> x.kind() == EmpireJob.Kind.SEEK).findFirst().orElseThrow();
                helper.assertTrue(!j.clues().isEmpty() && !j.text().isEmpty(), "With clues, and why");
                Jobs.forTestsPut(server, r.town.id(), empire, List.of(j));
                r.p.getInventory().add(Hunts.forTestsFound(server, Hunts.key(r.town.id(), empire, j), EmpireJob.Kind.SEEK));
                helper.assertTrue(Jobs.forTestsFinish(r.p, r.town.id(), empire), "The log is handed in");
                Harbour.forTestsSecond(server, r.p);
                helper.assertTrue(Errands.forTestsBook(server).missing().isEmpty() && Harbour.forTestsShip(empire, 1) != null, "And the captain is home");
                helper.assertTrue(ShipHails.forTestsTalk(r.p, Harbour.forTestsShip(empire, 1)).said().toString().contains("home_helped"), "Who knows whom to thank");
                // The headquarters is taken.
                Errands.forTestsSet(server, Errands.forTestsBook(server).start(new Errand(0, empire, home.address(), other.address(), spice, 4, Errands.forTestsBook(server).clock() + 9000, false)));
                EmpireRealms.forTestsLand(server).put(home.address(), EmpireLand.TOWN + r.town.id());
                try {
                    Harbour.forTestsSecond(server, r.p);
                    Errands.forTestsLook(server);
                    helper.assertTrue(java.util.stream.IntStream.range(0, Captains.EACH).allMatch(i -> Harbour.forTestsShip(empire, i) == null) && Errands.forTestsBook(server).out().stream().noneMatch(e -> e.empire().equals(empire)), "Its ships are gone, and go nowhere: " + Errands.forTestsBook(server).out());
                    helper.assertTrue(Errands.forTestsCarries(server, empire, new dev.primordia.core.voyage.mind.EmpireMind.Choice(dev.primordia.core.voyage.mind.EmpireMind.Act.ALLY, other.address(), empire, 1))
                            && Errands.forTestsBook(server).out().stream().noneMatch(e -> e.empire().equals(empire)), "What it picks isn't done");
                } finally {
                    EmpireRealms.forTestsLand(server).put(home.address(), empire);
                }
            } finally {
                Errands.forTestsSet(server, ErrandBook.EMPTY);
                r.flyTo(deep, BlockPos.containing(place).above(2000));
                Harbour.forTestsSecond(server);
                r.cleanUp();
                Empires.forTestsForget(server, r.town.id(), r.p.getUUID());
                Empires.forTestsClearGlut(server, Galaxies.STAR + other.address());
                held.forEach(x -> deep.setChunkForced(x.x, x.z, false));
            }
        }).thenSucceed();
    }
}
