package dev.primordia.neoforge.test;

import com.mojang.logging.LogUtils;
import dev.primordia.neoforge.Primordia;
import dev.primordia.core.civ.CastlePlan;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.Union;
import dev.primordia.neoforge.civ.rival.Fiefs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.war.SiegeLadders;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.Storm;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.claim.Claims;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** Castles in a siege (docs/castles.md): one gate and a second behind it, a wall that is no square, and what it is to hold one. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class CastleGameTests {
    private CastleGameTests() {}

    @GameTest(template = "floor", batch = "castle_siege", timeoutTicks = 2400)
    public static void aCastleIsBesiegedAndTaken(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        ServerLevel level = helper.getLevel();
        level.setDayTime(Math.floorDiv(level.getDayTime(), 24_000L) * 24_000L + 1_000);
        MinecraftServer server = level.getServer();
        RivalCityData data = RivalCityData.get(server);
        String dim = level.dimension().location().toString();
        BlockPos hall = helper.absolutePos(new BlockPos(2, 1, 2)), at = helper.absolutePos(new BlockPos(3, 0, 3)).offset(0, 0, 18000);
        Town t = new Town(UUID.randomUUID(), p.getUUID(), "Rammington", new Town.Hall(dim, hall.getX(), hall.getY(), hall.getZ()), TownStyle.MERCANTILE, 14, 0);
        TownSavedData.get(server).put(t);
        UUID lord = RivalCities.ensureRing(server, t).get(0);
        var s = RivalCityRules.castleStart(2);
        // A Builder's: the inner gate that holds the square of a Builder's city must not hold this one's.
        RivalCity c = new RivalCity(UUID.randomUUID(), "Testkeep", data.get(lord).orElseThrow().species(), 0, RivalTrait.BUILDER, dim, at.getX(), RivalCity.UNPLACED, at.getZ(), 1, 2,
                s.citizens(), s.buildings(), s.stock(), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false).newCastle();
        data.put(c);
        data.setLord(c.id(), lord);
        int half = data.half(c);
        for (var ch : RivalCityWorld.chunks(dim, c.x(), c.z(), half)) Claims.map(server).ownerAt(ch).ifPresent(o -> Claims.unclaim(server, ch, o));
        force(level, c, half + 32, true);
        helper.onEachTick(() -> {
            RivalCity now = data.get(c.id()).orElse(null);
            if (now == null || helper.getTick() % 4 != 0 || RivalCityWorld.builtSize(data.shown(c.id())).isPresent()) return;
            java.util.concurrent.locks.LockSupport.parkNanos(20_000_000); // a test server ticks faster than ground is made
            if (!now.placed()) RivalCityWorld.lay(level, now); else RivalCityWorld.forTestsWide(level, now);
        });
        String[] failed = {null}; // what failed once isn't tried again on a castle half taken
        helper.succeedWhen(() -> {
            helper.assertTrue(failed[0] == null, failed[0]);
            helper.assertTrue(RivalCityWorld.builtSize(data.shown(c.id())).filter(CitySize.CASTLE::equals).isPresent(), "It stands");
            try {
                siege(helper, level, p, t, data.get(c.id()).orElseThrow(), lord);
            } catch (net.minecraft.gametest.framework.GameTestAssertException e) {
                failed[0] = e.getMessage();
                throw e;
            } finally {
                Sieges.forTestsForget(server, c.id());
                force(level, c, half + 32, false);
                TownSavedData.get(server).remove(t.id());
                for (UUID id : data.atlas(t.id())) RivalCityWorld.forget(server, id);
                data.forgetTown(t.id());
                RivalCityWorld.forget(server, c.id());
            }
        });
    }

    /** A town's leader gives a castle it holds to a member, who has a quarter of what it pays until it is taken back, or the town loses it. */
    @GameTest(template = "floor", batch = "castle_fief", timeoutTicks = 100)
    public static void aCastleIsGivenToAMember(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper), q = TestPlayers.mock(helper), stranger = TestPlayers.mock(helper);
        MinecraftServer server = p.server;
        RivalCityData data = RivalCityData.get(server);
        BlockPos hall = helper.absolutePos(new BlockPos(2, 1, 2));
        String dim = helper.getLevel().dimension().location().toString();
        Town t = new Town(UUID.randomUUID(), p.getUUID(), "Fiefton", new Town.Hall(dim, hall.getX(), hall.getY(), hall.getZ()), TownStyle.MERCANTILE, 14, 0);
        TownSavedData.get(server).put(t);
        UUID lord = RivalCities.ensureRing(server, t).get(0);
        var s = RivalCityRules.castleStart(2);
        RivalCity c = new RivalCity(UUID.randomUUID(), "Giftkeep", data.get(lord).orElseThrow().species(), 0, RivalTrait.BUILDER, dim, hall.getX() + 9000, 64, hall.getZ(), 1, 2,
                s.citizens(), s.buildings(), s.stock(), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false).newCastle();
        data.put(c);
        String asks = Fiefs.PICK + c.id();
        UUID nobody = new UUID(0, 0);
        try {
            dev.primordia.neoforge.team.Teams.offer(p, q);
            dev.primordia.neoforge.team.Teams.offer(q, p);
            helper.assertTrue(RivalCities.members(server, t).contains(q.getUUID()), "They live in the town");
            helper.assertTrue(!Fiefs.give(p, q.getUUID(), asks), "Nobody gives what the town doesn't hold");
            RivalCities.join(server, c.id(), t.id(), dev.primordia.core.civ.rival.HeldKind.OCCUPIED, 50);
            int whole = RivalCities.pay(server, t);
            helper.assertTrue(!Fiefs.give(q, q.getUUID(), asks) && !Fiefs.give(p, stranger.getUUID(), asks) && !Fiefs.give(p, p.getUUID(), asks) && !Fiefs.give(p, q.getUUID(), Fiefs.PICK + "x"),
                    "Only the leader gives, and only to another member");
            helper.assertTrue(Fiefs.give(p, q.getUUID(), asks) && Fiefs.of(server, t, c.id()).filter(f -> f.member().equals(q.getUUID())).isPresent() && Fiefs.forTestsReadsBack(server), "Given, and kept as written");
            int had = dev.primordia.neoforge.money.Money.balance(q);
            helper.assertTrue(Fiefs.forTestsDawn(server, t, c.id(), 200) == 150 && dev.primordia.neoforge.money.Money.balance(q) == had + 50, "A quarter is theirs at dawn: " + (dev.primordia.neoforge.money.Money.balance(q) - had));
            helper.assertTrue(RivalCities.pay(server, t) == whole - dev.primordia.core.civ.rival.FiefRules.share(whole), "and the town reckons with the rest");
            helper.assertTrue(!Fiefs.give(p, nobody, asks), "It isn't taken back at once");
            Fiefs.forTestsLater(server, c.id(), dev.primordia.core.civ.rival.FiefRules.KEEPS);
            helper.assertTrue(Fiefs.give(p, nobody, asks) && Fiefs.of(server, t, c.id()).isEmpty() && !Fiefs.give(p, nobody, asks), "but after five days it is");
            helper.assertTrue(Fiefs.give(p, q.getUUID(), asks), "and given again");
            RivalCities.leave(server, c.id(), t.id(), 0, "the test let it go");
            helper.assertTrue(Fiefs.of(server, t, c.id()).isEmpty() && Fiefs.forTestsDawn(server, t, c.id(), 200) == 200, "Lost by the town, it is nobody's");
            Fiefs.forTestsTidy(server);
            RivalCities.join(server, c.id(), t.id(), dev.primordia.core.civ.rival.HeldKind.OCCUPIED, 50);
            helper.assertTrue(Fiefs.of(server, t, c.id()).isEmpty(), "and stays so when the town wins it back");
        } finally {
            dev.primordia.neoforge.team.Teams.leave(q);
            for (UUID id : data.atlas(t.id())) RivalCityWorld.forget(server, id);
            RivalCityWorld.forget(server, c.id());
            data.forgetTown(t.id());
            TownSavedData.get(server).remove(t.id());
        }
        helper.succeed();
    }

    private static void force(ServerLevel level, RivalCity c, int reach, boolean on) {
        for (int x = c.x() - reach >> 4; x <= c.x() + reach >> 4; x++) for (int z = c.z() - reach >> 4; z <= c.z() + reach >> 4; z++) level.setChunkForced(x, z, on);
    }

    private static void siege(GameTestHelper helper, ServerLevel level, ServerPlayer p, Town t, RivalCity c, UUID lord) {
        MinecraftServer server = level.getServer();
        RivalCityData data = RivalCityData.get(server);
        int ring = CastlePlan.RING, inner = ring - CastlePlan.INNER_GATE;
        BlockPos o = new BlockPos(c.x(), c.y(), c.z());
        // The banner: near its one gate, and nowhere behind it.
        helper.assertTrue(!Sieges.declare(p, o.offset(0, 1, -90), true), "Behind it there is no gate to plant a banner before");
        helper.assertTrue(Sieges.declare(p, o.offset(5, 1, ring + 25), true), "Declared before its gate");
        helper.assertTrue(dev.primordia.neoforge.faction.Relations.get(server, dev.primordia.core.faction.Side.town(t.id()), dev.primordia.core.faction.Side.city(lord)).meter() <= SiegeRules.DECLARE_CITY, "The city its lord rules takes it as done to itself");
        // The camp's catapults have brought the wall down: the gap is in the plain stretch on the camp's side.
        Sieges.forTestsWear(server, c.id(), 1);
        Sieges.forTestsStep(server, c.id(), false);
        BlockPos gap = Sieges.forTestsBreach(server, c.id()).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("The wall has a gap"));
        helper.assertTrue(gap.equals(o.offset(26, 0, ring)) && level.getBlockState(gap.above(3)).isAir(), "It lies between the gate and the corner: " + gap.subtract(o));

        stand(p, o.offset(2, 1, ring + 9));
        Storm.forTestsAssault(server, c.id());
        Sieges.forTestsStep(server, c.id(), false);
        helper.assertTrue(gate(level, o, ring) && gate(level, o, inner), "Both of its gates are shut");
        List<CreatureEntity> all = Sieges.forTestsDefenders(level, c.id());
        long front = all.stream().filter(e -> e.getZ() > o.getZ() + ring - 4 && e.getY() > o.getY() + 4).count(), off = all.stream().filter(e -> CastlePlan.out(e.getX() - o.getX() - 0.5, e.getZ() - o.getZ() - 0.5) > 3).count();
        LogUtils.getLogger().info("The castle's garrison: {} of {}, {} on the attacked wall, {} outside", all.size(), Sieges.forTestsGarrison(c.id()), front, off);
        helper.assertTrue(all.size() >= 12 && front >= 3 && off == 0, "Its garrison stands inside, and mans the wall that is attacked first: " + all.size() + ", " + front + ", " + off);

        // Ladders: on the plain wall of any side, each facing the way that side does, but not beside a tower or at the gatehouse.
        helper.assertTrue(ladder(p, level, o, -26, ring, Direction.SOUTH) && SiegeLadders.forTestsCount(server, c.id()) == 1, "A ladder goes up beside the gate");
        helper.assertTrue(!ladder(p, level, o, CastlePlan.GATE_TOWERS, ring, Direction.SOUTH), "but not against a tower");
        helper.assertTrue(!ladder(p, level, o, 4, ring, Direction.SOUTH), "nor on the gatehouse");
        helper.assertTrue(ladder(p, level, o, -66, 25, Direction.WEST) && SiegeLadders.forTestsCount(server, c.id()) == 2, "The wall further back takes one too");

        // Past the gap nothing holds the court, though both gates are shut.
        stand(p, o.offset(3, 1, 4));
        Sieges.forTestsStep(server, c.id(), false);
        helper.assertTrue(Storm.forTestsWave(c.id()) == 1, "The first wave meets whoever is in the court, with the inner gate still shut");

        var union = Union.count(server, t);
        Sieges.forTestsWin(level, c.id());
        helper.assertTrue(RivalCities.holder(server, c.id()).equals(java.util.Optional.of(t.id())), "Taken");
        helper.assertTrue(!gate(level, o, ring) && !gate(level, o, inner) && !level.getBlockState(gap.above(3)).isAir(), "Its gates are open again, and its wall is whole");
        helper.assertTrue(data.lord(c.id()).isEmpty() && data.citiesOf(t.id()).contains(c.id()) && !data.atlas(t.id()).contains(c.id()), "The town holds it, and its old lord doesn't");
        helper.assertTrue(data.held(t.id()) == 0 && Union.count(server, t).equals(union), "It is no city: it counts for nothing that cities count for");
        helper.assertTrue(RivalCities.pay(server, t) > 0 && RivalCities.pay(server, t) <= dev.primordia.core.civ.CivTuning.money(RivalCityRules.CASTLE_PAYS), "It pays a little: " + RivalCities.pay(server, t));
        data.put(data.get(lord).orElseThrow().at(c.x() + 400, c.y(), c.z())); // its old lord's city stands
        RivalCities.leave(server, c.id(), t.id(), 0, "the test let it go");
        dev.primordia.neoforge.civ.rival.Castles.forTestsDay(server, c.lastDay() + 1);
        helper.assertTrue(data.lord(c.id()).isPresent(), "Let go, it is the nearest lord's by dawn");
    }

    private static void stand(ServerPlayer p, BlockPos at) {
        p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
    }

    /** Whether a gate's bars are down. */
    private static boolean gate(ServerLevel level, BlockPos o, int ring) {
        int[] f = SiegeRules.Gate.SOUTH.face(ring, 0);
        return level.getBlockState(o.offset(f[0], 2, f[1])).is(Sieges.CITY_GATE.get());
    }

    /** Raises a ladder against the wall's outer face at an offset from the middle. */
    private static boolean ladder(ServerPlayer p, ServerLevel level, BlockPos o, int dx, int dz, Direction out) {
        for (int i = 3; i >= 0; i--) { // the outer face stands two or three out
            BlockPos wall = o.offset(dx + out.getStepX() * i, 3, dz + out.getStepZ() * i);
            if (!level.getBlockState(wall).getCollisionShape(level, wall).isEmpty()) return SiegeLadders.forTestsRaise(p, wall, out);
        }
        return false;
    }
}
