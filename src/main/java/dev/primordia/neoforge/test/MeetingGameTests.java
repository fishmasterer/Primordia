package dev.primordia.neoforge.test;

import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.errand.Captains;
import dev.primordia.core.voyage.errand.Errand;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.Docking;
import dev.primordia.neoforge.voyage.Errands;
import dev.primordia.neoforge.voyage.Harbour;
import dev.primordia.neoforge.voyage.ShipHails;
import dev.primordia.neoforge.voyage.headquarters.HqVisits;
import dev.primordia.neoforge.voyage.headquarters.Stations;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** What the pictures of meetings in space are taken of ({@link MeetingScene}): every scene is there to be filmed, and all is put back after. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class MeetingGameTests {
    private MeetingGameTests() {}

    private static final class Chunks {
        final ServerLevel deep;
        final Set<ChunkPos> held = new HashSet<>();

        Chunks(ServerLevel deep) { this.deep = deep; }

        boolean ready(Vec3 at) {
            BlockPos b = BlockPos.containing(at);
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                ChunkPos c = new ChunkPos((b.getX() >> 4) + x, (b.getZ() >> 4) + z);
                if (held.add(c)) deep.setChunkForced(c.x, c.z, true);
            }
            return deep.areEntitiesLoaded(ChunkPos.asLong(b)) && deep.isPositionEntityTicking(b);
        }

        void free() { held.forEach(c -> deep.setChunkForced(c.x, c.z, false)); }
    }

    @GameTest(template = "floor", batch = "meetings_pictures", timeoutTicks = 60000, skyAccess = true)
    public static void everyMeetingIsThereToFilm(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        ServerPlayer p = r.p;
        p.setGameMode(GameType.SURVIVAL);
        var book = Errands.forTestsBook(server);
        String said = MeetingScene.begin(p);
        helper.assertTrue(said.startsWith("Cast"), said);
        MeetingScene.meet(p, Errand.Kind.FREIGHT);
        Vec3 way = MeetingScene.way(server);
        Chunks chunks = new Chunks(Deep.level(server));
        Runnable done = () -> {
            Errands.forTestsOnline = null;
            MeetingScene.end(p);
            chunks.free();
            r.cleanUp();
        };
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(chunks.ready(way) & chunks.ready(way.add(24, 0, 0)), "Waiting for the way")).thenExecute(() -> part(done, () -> {
            for (Errand.Kind kind : List.of(Errand.Kind.FREIGHT, Errand.Kind.SETTLERS, Errand.Kind.PATROL)) {
                MeetingScene.seat(p);
                helper.assertTrue(MeetingScene.seated(p), "At the helm");
                MeetingScene.meet(p, kind);
                Errands.forTestsSecond(server, p);
                var c = Errands.forTestsShip(1);
                helper.assertTrue(c != null && c.distanceTo(p) < 96, "A ship to hail: " + kind + " " + c + " from " + p.position() + " in " + p.level().dimension().location() + ", on its way at " + MeetingScene.way(server));
                String says = ShipHails.forTestsTalk(p, c).said().getString();
                helper.assertTrue(kind != Errand.Kind.PATROL || says.contains("ours"), "A patrol asks for its spice: " + says);
                var ids = ShipHails.forTestsTalk(p, c).actions().stream().map(a -> a.id()).toList();
                helper.assertTrue(ids.contains(kind == Errand.Kind.FREIGHT ? "buy" : kind == Errand.Kind.PATROL ? "give_back" : "turn_back"), kind + " answers with " + ids);
            }
            MeetingScene.leaveShip(p);
            MeetingScene.meet(p, Errand.Kind.FLEET);
            Errands.forTestsSecond(server, p);
            helper.assertTrue(Errands.forTestsWings(1).size() == 2 && MeetingScene.formation(server).isPresent(), "Three fly in formation");

            Errands.forTestsOnline = true;
            helper.assertTrue(MeetingScene.load(p) && !MeetingScene.paid(server), "A load goes aboard");
            MeetingScene.land(server);
            Errands.forTestsSecond(server, p);
            helper.assertTrue(MeetingScene.paid(server), "And lands");

            Vec3 open = MeetingScene.open(server);
            MeetingScene.fly(p, open, open.add(9, 0, 0));
            MeetingScene.seat(p);
            helper.assertTrue(MeetingScene.adrift(p), "One is shot adrift");
            MeetingScene.mark(server);
            MeetingScene.join(p);
            helper.assertTrue(MeetingScene.joined(server) && MeetingScene.collar(server).isPresent(), "The collar joins");
            Docking.forTestsArrive(server);
            helper.assertTrue(MeetingScene.hatch(p), "The hatch stands open");
            MeetingScene.cross(p);
            helper.assertTrue(MeetingScene.across(p), "Across");
        })).thenIdle(20).thenExecute(() -> part(done, () -> {
            helper.assertTrue(MeetingScene.crew(p), "One of the crew is seen across a room");
            MeetingScene.win(p);
        })).thenIdle(100).thenExecute(() -> part(done, () -> {
            helper.assertTrue(MeetingScene.hulk(p).isPresent(), "Won, the ship lies there");
            MeetingScene.beside(p);
            helper.assertTrue(p.canInteractWithEntity(MeetingScene.hulk(p).get(), 0), "Near enough to use");
            MeetingScene.toStation(p);
        })).thenWaitUntil(() -> {
            Star home = MeetingScene.home();
            Stations.forTestsLook(server, home);
            HqVisits.Here h = Stations.standing(server, home.address()).orElse(null);
            helper.assertTrue(h != null, "Waiting for the station");
            for (int i = 0; i < Captains.EACH; i++) helper.assertTrue(chunks.ready(Harbour.forTestsPlace(h, i).orElseThrow()), "Waiting for its berths");
        }).thenExecute(() -> part(done, () -> {
            Harbour.forTestsSecond(server, p);
            helper.assertTrue(Harbour.forTestsShip(MeetingScene.empire(), 1) != null && MeetingScene.berths(server).isPresent(), "Its ships lie there");
            MeetingScene.depart(server);
            Errands.forTestsSecond(server, p);
            Harbour.forTestsSecond(server, p);
            helper.assertTrue(MeetingScene.departed(server), "And one leaves");
            MeetingScene.end(p);
            helper.assertTrue(p.level() == helper.getLevel() && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && Errands.forTestsBook(server).equals(book) && MeetingScene.hulk(p).isEmpty(), "All is put back");
            r.ship = dev.primordia.neoforge.voyage.Voyage.forTestsBody(p).orElseThrow();
            done.run();
        })).thenSucceed();
    }

    /** Whatever goes wrong, the world is left as it was. */
    private static void part(Runnable done, Runnable what) {
        boolean fine = false;
        try {
            what.run();
            fine = true;
        } finally {
            if (!fine) done.run();
        }
    }
}
