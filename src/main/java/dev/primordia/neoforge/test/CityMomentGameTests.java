package dev.primordia.neoforge.test;

import dev.primordia.api.event.RivalEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.MoveRules;
import dev.primordia.core.civ.rival.RivalMove;
import dev.primordia.core.civ.rival.RivalShow.What;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.CityFronts;
import dev.primordia.neoforge.civ.rival.CityMoments;
import dev.primordia.neoforge.civ.rival.RivalMinds;
import dev.primordia.neoforge.civ.rival.RivalShows;
import dev.primordia.neoforge.civ.rival.Shoring;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** Who is shown that a city changed hands, and that nothing hurts them while they watch (docs/city-moments.md). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class CityMomentGameTests {
    private CityMomentGameTests() {}

    private record Field(GameTestHelper helper, ServerPlayer p, Town town, RivalCity city) {
        static Field of(GameTestHelper helper, int offset) {
            RivalCity c = RivalCityGameTests.city(helper, offset);
            var level = helper.getLevel();
            var site = RivalCityWorld.lay(level, c);
            for (int i = 0; i < 400 && site == null; i++) {
                java.util.concurrent.locks.LockSupport.parkNanos(1_000_000); // its ground is read a bit at a time
                site = RivalCityWorld.lay(level, c);
            }
            c = RivalCityData.get(level.getServer()).get(c.id()).orElseThrow();
            helper.assertTrue(c.placed(), "The city stands: " + site);
            ServerPlayer p = TestPlayers.survival(helper);
            TestPlayers.ready(p);
            Town t = new Town(UUID.randomUUID(), p.getUUID(), "Watchton", new Town.Hall(level.dimension().location().toString(), c.x() + 900, c.y(), c.z()), TownStyle.MERCANTILE, 14, 0);
            TownSavedData.get(level.getServer()).put(t);
            Field f = new Field(helper, p, t, c);
            f.stands(10);
            return f;
        }

        void stands(int off) { p.moveTo(city.x() + off + 0.5, city.y() + 1, city.z() + 0.5); }

        boolean wins(RivalCity c, HeldKind kind) { return RivalCities.join(p.server, c.id(), town.id(), kind, 80); }

        boolean hurt() {
            p.invulnerableTime = 0;
            float was = p.getHealth();
            p.hurt(p.damageSources().generic(), 1);
            boolean hurt = p.getHealth() < was;
            p.setHealth(p.getMaxHealth());
            return hurt;
        }

        void over() {
            CityMoments.watches(p, false);
            RivalCityWorld.forget(p.server, city.id());
            for (int up = 1; up <= 2; up++) p.serverLevel().removeBlock(new net.minecraft.core.BlockPos(city.x(), city.y() + up, city.z()), false); // its bell stone, so that the ground is free for another run
            TownSavedData.get(p.server).remove(town.id());
        }
    }

    @GameTest(template = "floor", batch = "city_moment_near", timeoutTicks = 200)
    public static void oneWhoIsThereSeesTheirCityWon(GameTestHelper helper) {
        Field f = Field.of(helper, 61_000);
        CityMoments.watches(f.p, true);
        helper.assertTrue(!CityMoments.safe(f.p) && f.hurt(), "Saying one watches is not enough: there must be something to see");
        helper.assertTrue(f.wins(f.city, HeldKind.OCCUPIED), "Won");
        helper.assertTrue(RivalCityData.get(f.p.server).existing(f.city.id(), f.town.id()).filter(s -> s.holds()).isPresent() && !CityMoments.forTestsOffered(f.p),
                "The city is theirs before anything is shown");
        helper.runAfterDelay(3, () -> {
            try {
                helper.assertTrue(CityMoments.forTestsOffered(f.p) && !CityMoments.safe(f.p) && f.hurt(), "It is shown, and until it begins they are in the world as ever");
                CityMoments.watches(f.p, true);
                helper.assertTrue(CityMoments.safe(f.p) && !f.hurt(), "Nothing hurts one who watches");
                CityMoments.watches(f.p, false);
                helper.assertTrue(!CityMoments.safe(f.p) && f.hurt(), "Over");
                CityMoments.watches(f.p, true);
                helper.assertTrue(!CityMoments.safe(f.p) && f.hurt(), "And once only");
            } finally {
                f.over();
            }
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "city_moment_far", timeoutTicks = 200)
    public static void oneWhoIsAwayIsLeftAlone(GameTestHelper helper) {
        Field f = Field.of(helper, 62_000);
        f.stands((int) CityMoments.NEAR + 20);
        helper.assertTrue(f.wins(f.city, HeldKind.PARTNER), "Won from afar");
        helper.runAfterDelay(3, () -> {
            try {
                helper.assertTrue(!CityMoments.forTestsOffered(f.p), "No scene of a place they aren't at");
            } finally {
                f.over();
            }
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "city_moment_joined", timeoutTicks = 200)
    public static void aCityThatComesAlongHasNoScene(GameTestHelper helper) {
        Field f = Field.of(helper, 63_000);
        helper.assertTrue(f.wins(f.city, HeldKind.JOINED), "It came along");
        helper.runAfterDelay(3, () -> {
            try {
                helper.assertTrue(!CityMoments.forTestsOffered(f.p), "Nobody won it, so there is nothing to see");
            } finally {
                f.over();
            }
            helper.succeed();
        });
    }

    /** What a last act does: several in one tick. The player is in one of them, and sees that one. */
    @GameTest(template = "floor", batch = "city_moment_many", timeoutTicks = 200)
    public static void citiesThatJoinAtOnceMakeOneScene(GameTestHelper helper) {
        Field f = Field.of(helper, 64_000);
        RivalCity other = RivalCityGameTests.city(helper, 64_600);
        int before = CityMoments.forTestsScenes();
        helper.assertTrue(f.wins(other, HeldKind.KINDRED) && f.wins(f.city, HeldKind.KINDRED), "Both won");
        helper.runAfterDelay(3, () -> {
            try {
                helper.assertTrue(CityMoments.forTestsOffered(f.p) && CityMoments.forTestsScenes() == before + 1, "One scene, not two");
            } finally {
                RivalCityWorld.forget(f.p.server, other.id());
                f.over();
            }
            helper.succeed();
        });
    }

    /** A rival takes it: seen by who is there. One that is let go is nobody's, and a town that wins it from another sees its own scene instead. */
    @GameTest(template = "floor", batch = "city_moment_lost", timeoutTicks = 200)
    public static void aCityTakenIsSeenToFall(GameTestHelper helper) {
        Field f = Field.of(helper, 65_000);
        var server = f.p.server;
        ServerPlayer q = TestPlayers.survival(helper);
        q.moveTo(f.p.position());
        Town theirs = new Town(UUID.randomUUID(), q.getUUID(), "Takerton", f.town.hall(), TownStyle.MERCANTILE, 14, 0);
        TownSavedData.get(server).put(theirs);
        helper.assertTrue(f.wins(f.city, HeldKind.PARTNER), "Theirs");
        int[] before = {CityMoments.forTestsFalls()};
        RivalCities.leave(server, f.city.id(), f.town.id(), 0, "let go");
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(CityMoments.forTestsFalls() == before[0], "Nobody took it");
            helper.assertTrue(f.wins(f.city, HeldKind.PARTNER), "Theirs again");
            RivalCities.leave(server, f.city.id(), f.town.id(), 0, "taken", f.city.id(), Bar.FORCE);
        });
        helper.runAfterDelay(6, () -> {
            helper.assertTrue(CityMoments.forTestsFalls() == before[0] + 2, "Both who are there see it: " + (CityMoments.forTestsFalls() - before[0]));
            helper.assertTrue(f.wins(f.city, HeldKind.PARTNER), "Theirs once more");
            RivalCities.leave(server, f.city.id(), f.town.id(), 0, "taken", theirs.id(), Bar.TRADE);
            helper.assertTrue(RivalCities.join(server, f.city.id(), theirs.id(), HeldKind.PARTNER, 80), "The other town's");
        });
        helper.runAfterDelay(9, () -> {
            try {
                helper.assertTrue(CityMoments.forTestsFalls() == before[0] + 3 && CityMoments.forTestsOffered(q), "One sees it lost, the other won");
            } finally {
                TownSavedData.get(server).remove(theirs.id());
                f.over();
            }
            helper.succeed();
        });
    }

    /** A last act that ends the stage: its cities have no scene of their own, and the town that loses one still sees it fall. */
    @GameTest(template = "floor", batch = "city_moment_quiet", timeoutTicks = 200)
    public static void aStageThatEndsHasOneSceneForItAll(GameTestHelper helper) {
        Field f = Field.of(helper, 69_000);
        var server = f.p.server;
        ServerPlayer q = TestPlayers.survival(helper);
        q.moveTo(f.p.position());
        Town theirs = new Town(UUID.randomUUID(), q.getUUID(), "Loserton", f.town.hall(), TownStyle.MERCANTILE, 14, 0);
        TownSavedData.get(server).put(theirs);
        helper.assertTrue(RivalCities.join(server, f.city.id(), theirs.id(), HeldKind.PARTNER, 80), "Theirs first");
        helper.runAfterDelay(3, () -> {
            CityMoments.watches(q, true); // their own scene is over with
            CityMoments.watches(q, false);
            int falls = CityMoments.forTestsFalls();
            RivalCities.leave(server, f.city.id(), theirs.id(), 0, "taken", f.town.id(), Bar.FORCE);
            helper.assertTrue(f.wins(f.city, HeldKind.OCCUPIED), "Taken");
            helper.assertTrue(CityMoments.quiet(f.town.id()).keySet().equals(java.util.Set.of(f.city.id())), "Only what was won now");
            helper.runAfterDelay(3, () -> {
                try {
                    helper.assertTrue(!CityMoments.forTestsOffered(f.p), "No scene of the city");
                    helper.assertTrue(CityMoments.forTestsFalls() == falls + 1, "The loser sees it fall, and the winner doesn't: " + (CityMoments.forTestsFalls() - falls));
                } finally {
                    TownSavedData.get(server).remove(theirs.id());
                    f.over();
                }
                helper.succeed();
            });
        });
    }

    /** What stands before a rival's gate is told to whoever is near, and is gone once the city is somebody's. */
    @GameTest(template = "floor", batch = "city_moment_front", timeoutTicks = 200)
    public static void aRivalsGateShowsWhatItIs(GameTestHelper helper) {
        Field f = Field.of(helper, 65_800);
        var front = CityFronts.before(f.p, f.city);
        helper.assertTrue(front.isPresent(), "A free city has something before its gate");
        var m = front.get();
        var kind = dev.primordia.core.civ.rival.CityFront.of(f.city.trait(), RivalMinds.leaning(f.p.server, f.city));
        helper.assertTrue(m.kind() == kind.ordinal() && m.people().isPresent() == dev.primordia.neoforge.species.SpeciesRegistry.get(f.p.server).find(f.city.species()).isPresent() && !m.dye().isEmpty(), "Its own kind, people and colour: " + m);
        double in = Math.hypot(m.gate().getX() - f.city.x(), m.gate().getZ() - f.city.z()), out = Math.hypot(m.gate().getX() + m.outX() - f.city.x(), m.gate().getZ() + m.outZ() - f.city.z());
        helper.assertTrue(out > in, "The way out leads away from the city");
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        dev.primordia.neoforge.network.GatePayload.STREAM_CODEC.encode(buf, m);
        helper.assertTrue(dev.primordia.neoforge.network.GatePayload.STREAM_CODEC.decode(buf).equals(m) && !buf.isReadable(), "It arrives as it was sent");
        try {
            if (!f.city.size().atLeast(dev.primordia.core.civ.CitySize.CITY)) {
                var level = helper.getLevel();
                java.util.List<net.minecraft.core.BlockPos> hill = new java.util.ArrayList<>();
                for (int side = -6; side <= 6; side++) for (int o = 0; o <= 14; o++) for (int y = 0; y < 5; y++) hill.add(m.gate().offset(o * m.outX() + side * m.outZ(), y, o * m.outZ() - side * m.outX()));
                hill.removeIf(b -> !level.getBlockState(b).isAir());
                hill.forEach(b -> level.setBlock(b, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2));
                var other = CityFronts.before(f.p, f.city).orElseThrow();
                hill.forEach(b -> level.setBlock(b, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2));
                helper.assertTrue(!other.gate().equals(m.gate()), "With a hill before its great gate it is before another: " + other.gate());
                helper.assertTrue(CityFronts.before(f.p, f.city).orElseThrow().gate().equals(m.gate()), "And before the great one again without");
            }
            helper.assertTrue(f.wins(f.city, HeldKind.PARTNER), "Won");
            helper.assertTrue(CityFronts.before(f.p, f.city).isEmpty(), "A city that is somebody's has nothing of a rival's before its gate");
        } finally {
            f.over();
        }
        helper.succeed();
    }

    /** What a rival does at a place is seen there, turns into what is left of it, and ends. */
    @GameTest(template = "floor", batch = "city_moment_rival", timeoutTicks = 500)
    public static void aRivalsMoveIsSeenAndEnds(GameTestHelper helper) {
        Field f = Field.of(helper, 66_400);
        RivalCity by = RivalCityGameTests.city(helper, 67_000);
        var server = f.p.server;
        UUID move = UUID.randomUUID(), other = UUID.randomUUID(), scorn = UUID.randomUUID();
        RivalShows.show(server, move, What.CHOSEN, Bar.TRADE, by.id(), f.city.id(), 0);
        RivalShows.show(server, other, What.CHOSEN, Bar.FORCE, by.id(), f.city.id(), 0);
        var m = RivalShows.forTestsTold(server, move).orElseThrow();
        helper.assertTrue(m.way() == Bar.TRADE.ordinal() && m.nth() == 0 && RivalShows.forTestsTold(server, other).orElseThrow().nth() == 1, "Two warnings stand beside each other");
        helper.assertTrue(CityFronts.before(f.p, f.city).filter(g -> !g.gate().closerThan(m.at(), 10)).isPresent(), "And clear of what the city has before its gate itself");
        var genome = new dev.primordia.neoforge.network.RivalShowPayload(m.id(), m.what(), m.way(), m.kind(), m.amount(), m.nth(), m.at(), m.outX(), m.outZ(), m.bell(), m.far(), m.age(), m.dye(), m.rgb(), m.own(),
                java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(UUID.randomUUID())), m.dress(), m.crown(), java.util.Optional.empty());
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        dev.primordia.neoforge.network.RivalShowPayload.STREAM_CODEC.encode(buf, genome);
        helper.assertTrue(dev.primordia.neoforge.network.RivalShowPayload.STREAM_CODEC.decode(buf).equals(genome) && !buf.isReadable(), "It arrives as it was sent");
        RivalShows.show(server, move, What.LEADING, Bar.TRADE, by.id(), f.city.id(), 4);
        helper.assertTrue(RivalShows.showing(move).orElse(null) == What.LEADING && RivalShows.forTestsTold(server, move).orElseThrow().at().getX() == f.city.x(), "It settles on the square");
        RivalShows.show(server, move, What.BEATEN, Bar.TRADE, by.id(), f.city.id(), 0);
        RivalShows.show(server, scorn, What.NEMESIS, Bar.FORCE, by.id(), f.city.id(), 0);
        RivalShows.end(other);
        helper.assertTrue(RivalShows.showing(other).isEmpty(), "Dropped, it is gone");
        helper.runAfterDelay((long) (What.NEMESIS.seconds * 20) + 30, () -> {
            try {
                helper.assertTrue(RivalShows.showing(move).orElse(null) == What.BROKEN, "Beaten back, its banner lies there");
                helper.assertTrue(RivalShows.showing(scorn).orElse(null) == What.SCORNED, "Its ruler has gone and left its own");
            } finally {
                RivalShows.end(move);
                RivalShows.end(scorn);
                RivalCityWorld.forget(server, by.id());
                f.over();
            }
            helper.succeed();
        });
    }

    /** Moves and a nemesis are shown from what rivals say of them. */
    @GameTest(template = "floor", batch = "city_moment_rival_events", timeoutTicks = 200)
    public static void whatRivalsDecideIsShown(GameTestHelper helper) {
        Field f = Field.of(helper, 67_600);
        RivalCity by = RivalCityGameTests.city(helper, 68_200);
        var server = f.p.server;
        var bus = net.neoforged.neoforge.common.NeoForge.EVENT_BUS;
        UUID nation = by.id();
        var move = new RivalMove(UUID.randomUUID(), by.id(), f.town.id(), f.city.id(), Bar.SWAY, 0, 3);
        var home = new RivalMove(UUID.randomUUID(), by.id(), f.town.id(), f.town.id(), Bar.SWAY, 0, 3);
        try {
            bus.post(new RivalEvent.Moved(server, nation, move, null, RivalMove.Stage.CHOSEN, 1));
            helper.assertTrue(RivalShows.showing(move.id()).orElse(null) == What.CHOSEN, "Warned");
            bus.post(new RivalEvent.Moved(server, nation, move, RivalMove.Stage.CHOSEN, RivalMove.Stage.ROAD, 1));
            helper.assertTrue(RivalShows.showing(move.id()).isEmpty(), "On the road its own party is what one sees");
            bus.post(new RivalEvent.Moved(server, nation, move, RivalMove.Stage.ROAD, RivalMove.Stage.LEADING, 0.5));
            helper.assertTrue(RivalShows.forTestsTold(server, move.id()).filter(m -> m.what() == What.LEADING.ordinal() && m.amount() == 2).isPresent(), "Half of what it had is half its pieces");
            bus.post(new RivalEvent.Moved(server, nation, move, RivalMove.Stage.LEADING, RivalMove.Stage.LAST_PUSH, 1));
            helper.assertTrue(RivalShows.showing(move.id()).orElse(null) == What.LAST_PUSH, "The last push");
            bus.post(new RivalEvent.Moved(server, nation, home, RivalMove.Stage.LEADING, RivalMove.Stage.LAST_PUSH, 1));
            helper.assertTrue(RivalShows.showing(home.id()).orElse(null) == What.LEADING, "A first town can't be taken, so it has none");
            bus.post(new RivalEvent.Moved(server, nation, move, RivalMove.Stage.LAST_PUSH, RivalMove.Stage.BEATEN, 0));
            bus.post(new RivalEvent.Moved(server, nation, home, RivalMove.Stage.LEADING, RivalMove.Stage.DROPPED, 0));
            helper.assertTrue(RivalShows.showing(move.id()).orElse(null) == What.BEATEN && RivalShows.showing(home.id()).isEmpty(), "One turned back, one dropped");

            UUID shore = Shoring.id(f.city.id());
            bus.post(new RivalEvent.Shored(server, f.city.id(), f.city.id(), shore, Bar.FORCE, 2));
            helper.assertTrue(RivalShows.forTestsTold(server, shore).filter(m -> m.what() == What.SHORED.ordinal() && m.amount() == 2).isPresent(), "A neighbour digs in, twice over");
            bus.post(new RivalEvent.Shored(server, f.city.id(), f.city.id(), shore, Bar.FORCE, 0));
            helper.assertTrue(RivalShows.showing(shore).isEmpty(), "And stops");
            for (var offer : MoveRules.Offer.values()) {
                bus.post(new RivalEvent.Offered(server, nation, by.id(), UUID.randomUUID(), f.town.id(), offer, true, false));
                helper.assertTrue(RivalShows.forTestsAt(f.town.id()).contains(What.GIVES_IN) == (offer == MoveRules.Offer.GIVES_IN), "Only one who gives in lays its banner down: " + offer);
                bus.post(new RivalEvent.Offered(server, nation, by.id(), UUID.randomUUID(), f.town.id(), offer, false, true));
                helper.assertTrue(!RivalShows.forTestsAt(f.town.id()).contains(What.GIVES_IN), "Over");
            }

            bus.post(new RivalEvent.NemesisChosen(server, nation, by.id(), null, f.town.id()));
            helper.assertTrue(RivalShows.forTestsDusk(server, nation, f.town.id()).isEmpty(), "Nobody is at home to see its ruler");
            f.stands(900);
            helper.assertTrue(RivalShows.forTestsDusk(server, nation, f.town.id()).orElse(null) == What.NEMESIS, "It comes at the first dusk that finds somebody there");
            RivalShows.end(RivalShows.scorn(nation, f.town.id()));
            helper.assertTrue(RivalShows.forTestsDusk(server, nation, f.town.id()).isEmpty(), "Once");
            bus.post(new RivalEvent.NemesisChosen(server, nation, by.id(), null, f.town.id()));
            bus.post(new RivalEvent.NemesisChosen(server, nation, by.id(), f.town.id(), null));
            helper.assertTrue(RivalShows.forTestsDusk(server, nation, f.town.id()).isEmpty(), "One that let go again before dusk stays at home");
        } finally {
            RivalShows.end(move.id());
            RivalShows.end(home.id());
            RivalShows.end(RivalShows.scorn(nation, f.town.id()));
            RivalCityWorld.forget(server, by.id());
            f.over();
        }
        helper.succeed();
    }
}
