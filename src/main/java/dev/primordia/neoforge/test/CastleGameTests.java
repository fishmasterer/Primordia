package dev.primordia.neoforge.test;

import com.mojang.logging.LogUtils;
import dev.primordia.neoforge.Primordia;
import dev.primordia.core.civ.CastlePlan;
import dev.primordia.core.civ.CityDress;
import dev.primordia.core.civ.CityGrid;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.GreatHall;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.Union;
import dev.primordia.neoforge.civ.rival.Fiefs;
import dev.primordia.neoforge.civ.rival.HallCourt;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.war.Climbs;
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
import net.minecraft.world.level.block.Blocks;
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
        keep(helper, level, c);
        court(helper, level, p, c, List.of("court:CASTELLAN", "court:GUEST", "court:GUARD", "court:OTHER_GUARD"));
        guards(helper, level, p, t, c, lord);
        int ring = CastlePlan.RING, inner = ring - CastlePlan.INNER_GATE;
        BlockPos o = new BlockPos(c.x(), c.y(), c.z());
        // The banner: near its one gate, and nowhere behind it.
        helper.assertTrue(!Sieges.declare(p, o.offset(0, 1, -90), true), "Behind it there is no gate to plant a banner before");
        helper.assertTrue(Sieges.declare(p, o.offset(5, 1, ring + 25), true), "Declared before its gate");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Opinions.of(server, lord, t.id()) <= SiegeRules.DECLARE_CITY, "The city its lord rules takes it as done to itself");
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

        // The plain wall of any side can be climbed, but not beside a tower or at the gatehouse.
        helper.assertTrue(climbs(level, c.id(), o, -26, ring, Direction.SOUTH), "One climbs beside the gate");
        helper.assertTrue(!climbs(level, c.id(), o, CastlePlan.GATE_TOWERS, ring, Direction.SOUTH), "but not against a tower");
        helper.assertTrue(!climbs(level, c.id(), o, 4, ring, Direction.SOUTH), "nor on the gatehouse");
        helper.assertTrue(climbs(level, c.id(), o, -66, 25, Direction.WEST), "The wall further back can be climbed too");

        // Whoever is in the court has won nothing by it.
        stand(p, o.offset(3, 1, 4));
        Sieges.forTestsStep(server, c.id(), false);
        helper.assertTrue(Sieges.on(server, c.id()).orElseThrow().meter() == 0, "The court is not what is fought for");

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

    /** One that stands from before castles had a great hall gets it, and what somebody built where it goes up stays. */
    private static void keep(GameTestHelper helper, ServerLevel level, RivalCity c) {
        RivalCityData data = RivalCityData.get(level.getServer());
        List<String> pieces = dev.primordia.neoforge.civ.rival.CityLooks.pieces(level, c);
        int seed = (int) c.id().getLeastSignificantBits();
        var was = CityDress.before(pieces, CitySize.CASTLE, seed, java.util.Map.of(), 3);
        var now = CityDress.plan(pieces, CitySize.CASTLE, seed);
        for (var ch : CityDress.changes(now, was)) {
            BlockPos at = new BlockPos(c.x() + ch.x(), c.y() + ch.y(), c.z() + ch.z());
            level.setBlock(at, ch.now() == null ? Blocks.AIR.defaultBlockState() : dev.primordia.neoforge.work.Building.stateOf(ch.now()).orElseThrow(), 2 | 16 | 32);
        }
        helper.assertFalse(RivalCityWorld.unfinished(data, c), "One built today has nothing to mend");
        data.setShown(c.id(), 0, CitySize.CASTLE.ordinal() + 1, 3);
        helper.assertTrue(RivalCityWorld.unfinished(data, c) && HallCourt.place(level.getServer(), c).isEmpty(), "An older one has no great hall yet, and is come back to");
        BlockPos theirs = new BlockPos(c.x() + 13, c.y() + 5, c.z() + CityGrid.HALL_Z0 - 8);
        level.setBlock(theirs, Blocks.BRICKS.defaultBlockState(), 2 | 16 | 32);
        for (int i = 0; i < 200 && RivalCityWorld.unfinished(data, c); i++) {
            RivalCityWorld.forTestsWide(level, c);
            java.util.concurrent.locks.LockSupport.parkNanos(50_000_000); // its plans are drawn beside the game
        }
        var hall = HallCourt.place(level.getServer(), c).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("It gets one"));
        int[] wrong = {0, 0};
        now.forEach((x, y, z, b) -> {
            BlockPos at = new BlockPos(c.x() + x, c.y() + y, c.z() + z);
            if (y < 1 || Math.abs(x) > 18 || z > -10 || z < -39 || at.equals(theirs)) return;
            wrong[1]++;
            var is = level.getBlockState(at);
            if (b.equals("air") ? !is.isAir() : !is.is(dev.primordia.neoforge.work.Building.stateOf(b).orElseThrow().getBlock())) wrong[0]++;
        });
        helper.assertTrue(wrong[1] > 5000 && wrong[0] == 0, "It stands as it is drawn: " + wrong[0] + " of " + wrong[1] + " blocks are something else");
        helper.assertTrue(level.getBlockState(theirs).is(Blocks.BRICKS), "What somebody built stays");
        helper.assertTrue(level.getBlockState(HallCourt.at(c, hall, new GreatHall.Spot(0, 5, 0))).is(Blocks.IRON_BARS), "The grating is over its door");
    }

    /** Whoever is in a great hall stands in their place, once each, and answers. */
    static void court(GameTestHelper helper, ServerLevel level, ServerPlayer p, RivalCity c, List<String> roles) {
        MinecraftServer server = level.getServer();
        for (int i = 0; i < 2; i++) RivalCityWorld.forTestsHall(level, c);
        var hall = HallCourt.place(server, c).orElseThrow();
        List<net.minecraft.world.entity.Entity> there = new java.util.ArrayList<>(RivalCityWorld.folk(server, c.id()).stream().filter(e -> !role(e).equals("citizen") && (role(e).startsWith("court:") || role(e).startsWith("lord:"))).toList());
        helper.assertTrue(there.stream().map(CastleGameTests::role).sorted().toList().equals(roles.stream().sorted().toList()), "In the hall: " + there.stream().map(CastleGameTests::role).toList());
        var box = net.minecraft.world.phys.AABB.encapsulatingFullBlocks(HallCourt.at(c, hall, new GreatHall.Spot(-10, 1, -25)), HallCourt.at(c, hall, new GreatHall.Spot(10, 4, 3)));
        for (var e : there) helper.assertTrue(box.contains(e.position()) && level.noCollision(e, e.getBoundingBox().move(0, 0.1, 0)), role(e) + " has room: " + e.position());
        for (var e : there) {
            p.teleportTo(level, e.getX() + 1, e.getY(), e.getZ(), 0, 0);
            String read = dev.primordia.neoforge.network.LookQueryPayload.answer(p, e.getId()).orElseThrow().role();
            helper.assertTrue(List.of("lord", "court", "castellan", "guard").contains(read), "Read as " + read);
            dev.primordia.neoforge.civ.rival.CityTalk.act(p, e.getId(), role(e).startsWith("lord:") ? "hall:about" : "court:lord");
        }
    }

    /** Strangers are put out until they pay, enemies until they slip in, and friends walk in. */
    private static void guards(GameTestHelper helper, ServerLevel level, ServerPlayer p, Town t, RivalCity c, UUID lord) {
        MinecraftServer server = level.getServer();
        RivalCityData data = RivalCityData.get(server);
        var hall = HallCourt.place(server, c).orElseThrow();
        BlockPos inside = HallCourt.at(c, hall, GreatHall.HOLDING), step = HallCourt.at(c, hall, GreatHall.DOORSTEP);
        java.util.function.IntConsumer liked = n -> RivalCities.addRelation(server, lord, t.id(), n - RivalCities.relation(server, data.get(lord).orElseThrow(), t), "test");
        java.util.function.BooleanSupplier stays = () -> {
            stand(p, inside);
            HallCourt.forTestsWatch(level, c);
            boolean in = p.blockPosition().equals(inside);
            helper.assertTrue(in || p.blockPosition().equals(step), "Inside, or on the doorstep: " + p.blockPosition());
            return in;
        };
        int had = RivalCities.relation(server, data.get(lord).orElseThrow(), t);
        liked.accept(40);
        helper.assertTrue(stays.getAsBoolean(), "A friend walks in");
        liked.accept(-60);
        helper.assertTrue(!stays.getAsBoolean(), "An enemy is put out: " + RivalCities.relation(server, data.get(lord).orElseThrow(), t));
        helper.assertTrue(HallCourt.forTestsSneak(p, c, 0.99) && !stays.getAsBoolean(), "and is caught");
        helper.assertTrue(!HallCourt.forTestsSneak(p, c, 0), "Only once a day");
        liked.accept(0);
        helper.assertTrue(!stays.getAsBoolean(), "A stranger is put out");
        var guard = RivalCityWorld.folk(server, c.id()).stream().filter(e -> role(e).equals("court:GUARD")).findFirst().orElseThrow();
        java.util.function.IntSupplier purse = () -> dev.primordia.neoforge.money.Money.balance(p);
        dev.primordia.neoforge.money.Money.pay(p, purse.getAsInt(), "test");
        stand(p, step);
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, guard.getId(), "court:bribe");
        helper.assertTrue(!stays.getAsBoolean(), "Without money nobody looks away");
        dev.primordia.neoforge.money.Money.earn(p, 10_000, "test");
        int full = purse.getAsInt();
        stand(p, step);
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, guard.getId(), "court:bribe");
        helper.assertTrue(purse.getAsInt() < full && stays.getAsBoolean(), "Paid, a stranger gets in: " + purse.getAsInt());
        liked.accept(had);
    }

    private static String role(net.minecraft.world.entity.Entity e) {
        return e.getPersistentData().getString("PrimordiaCityRole");
    }

    private static void stand(ServerPlayer p, BlockPos at) {
        p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
    }

    /** Whether a gate's bars are down. */
    private static boolean gate(ServerLevel level, BlockPos o, int ring) {
        int[] f = SiegeRules.Gate.SOUTH.face(ring, 0);
        return level.getBlockState(o.offset(f[0], 2, f[1])).is(Sieges.CITY_GATE.get());
    }

    /** Whether the wall's outer face at an offset from the middle can be climbed. */
    private static boolean climbs(ServerLevel level, java.util.UUID city, BlockPos o, int dx, int dz, Direction out) {
        for (int i = 3; i >= 0; i--) { // the outer face stands two or three out
            BlockPos wall = o.offset(dx + out.getStepX() * i, 3, dz + out.getStepZ() * i);
            if (!level.getBlockState(wall).getCollisionShape(level, wall).isEmpty()) {
                BlockPos foot = wall.relative(out);
                while (level.getBlockState(foot.below()).isAir()) foot = foot.below();
                BlockPos at = foot;
                return Climbs.forTestsPlace(level, city, net.minecraft.world.phys.Vec3.atBottomCenterOf(at)).filter(l -> Math.hypot(l[0].x - at.getX() - 0.5, l[0].z - at.getZ() - 0.5) < 0.1).isPresent();
            }
        }
        return false;
    }
}
