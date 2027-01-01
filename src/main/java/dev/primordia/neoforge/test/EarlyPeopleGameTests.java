package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.faction.Side;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.CityShoo;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.EarlyCities;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.tribe.EarlyDeeds;
import dev.primordia.neoforge.tribe.EarlyPeoples;
import dev.primordia.neoforge.tribe.RivalCamps;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/**
 * The peoples a world starts with (docs/early-peoples.md). Each test has a batch to itself and takes its peoples
 * away again ({@link #clean}): a tribe in another test would take them on as rivals.
 */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class EarlyPeopleGameTests {
    private EarlyPeopleGameTests() {}

    /** A free tribe with its Totem standing at {@code camp}. */
    static RivalTribe free(GameTestHelper helper, BlockPos camp, int size) {
        BlockPos at = helper.absolutePos(camp);
        RivalTribe r = EarlyPeoples.forTests(helper.getLevel(), at, size).placedAt(at.getY());
        RivalSavedData.get(helper.getLevel().getServer()).put(r);
        helper.setBlock(camp, Primordia.RIVAL_TOTEM.get());
        return r;
    }

    /** Takes away what a failed test here may have left: its free tribes would be counted, or taken on, by the next. */
    private static void clear(MinecraftServer server) {
        RivalSavedData.get(server).free().forEach(r -> {
            RivalCamps.forTestsHide(server, r.id());
            RivalSavedData.get(server).remove(r.id());
        });
        EarlyCities.all(server).forEach(c -> RivalCityWorld.forget(server, c.id()));
        EarlyPeoples.forTestsUnplace(server);
        EarlyDeeds.forTestsClear(server);
    }

    /** Runs a test's checks between two clean-ups, so one that fails never fails the others. */
    static void clean(GameTestHelper helper, Runnable checks) {
        MinecraftServer server = helper.getLevel().getServer();
        clear(server);
        try {
            checks.run();
        } finally {
            clear(server);
        }
        helper.succeed();
    }

    /** At any height: what an earlier test left hanging over this spot is ground too, and a camp's folk are put down on it. */
    static List<CreatureEntity> folk(GameTestHelper helper, UUID tribe) {
        return helper.getLevel().getEntitiesOfClass(CreatureEntity.class, new AABB(helper.absolutePos(new BlockPos(3, 1, 3))).inflate(32, 400, 32),
                c -> c.isAlive() && RivalCamps.rivalOf(c).filter(tribe::equals).isPresent());
    }

    private static RivalTribe now(MinecraftServer server, RivalTribe r) {
        return RivalSavedData.get(server).get(r.id()).orElseThrow();
    }

    /** It holds no route and no feeling, loses who falls, makes one good a dusk, and is saved as it is. */
    @GameTest(template = "floor", batch = "early_free")
    public static void aFreeTribeKeepsToItself(GameTestHelper helper) {
        clean(helper, () -> {
            var server = helper.getLevel().getServer();
            RivalTribe r = free(helper, new BlockPos(3, 1, 3), 4);
            var p = TestPlayers.mock(helper);
            p.moveTo(helper.absoluteVec(new Vec3(1, 1, 1)));
            RivalCamps.forTestsShow(server, r);
            List<CreatureEntity> folk = folk(helper, r.id());
            CreatureEntity chief = folk.stream().filter(RivalCamps::isChief).findFirst().orElseThrow();
            helper.assertTrue(folk.size() == 5 && folk.stream().allMatch(RivalCamps::isFree), "A chief and four, saw " + folk.size());
            helper.assertTrue(chief.getMaxHealth() < 200, "Its chief is no champion: " + chief.getMaxHealth());
            helper.assertFalse(Rivals.mayDeal(p, r) || Rivals.mayConquer(p, r), "Nobody deals with it or conquers it");

            CreatureEntity guard = folk.stream().filter(c -> !RivalCamps.isChief(c)).findFirst().orElseThrow();
            guard.hurt(helper.getLevel().damageSources().playerAttack(p), 10_000);
            RivalTribe after = now(server, r);
            helper.assertTrue(after.members() == 3 && after.raid().equals(RivalTribe.Raid.NONE), "One fewer, and no raid begun: " + after);
            RivalCamps.forTestsShow(server, after);
            helper.assertTrue(folk(helper, r.id()).size() == 4, "Nobody takes the place of the fallen at once");
            helper.assertTrue(Rivals.meter(server, after) == 0 && Relations.saved(server, Side.tribe(RivalTribe.NOBODY), Side.tribe(r.id())).meter() == 0, "It holds nothing on a ledger");
            chief.hurt(helper.getLevel().damageSources().playerAttack(p), 10_000);
            RivalCamps.forTestsShow(server, now(server, r));
            helper.assertTrue(folk(helper, r.id()).stream().noneMatch(RivalCamps::isChief), "Nor of the chief");

            RivalSavedData again = RivalSavedData.load(RivalSavedData.get(server).save(new CompoundTag(), server.registryAccess()), server.registryAccess());
            helper.assertTrue(again.get(r.id()).orElseThrow().equals(now(server, r)) && again.free().stream().anyMatch(o -> o.id().equals(r.id())), "It is saved as it is");
            Rivals.forTestsDusk(server);
            helper.assertTrue(now(server, r).members() == 4, "One is made good at dusk");
            helper.setBlock(new BlockPos(3, 1, 3), net.minecraft.world.level.block.Blocks.AIR);
            helper.assertFalse(now(server, r).totemStanding(), "Its Totem can be broken");
            Rivals.forTestsDusk(server);
            helper.assertTrue(now(server, r).totemStanding() && helper.getBlockState(new BlockPos(3, 1, 3)).is(Primordia.RIVAL_TOTEM.get()), "and stands again at dusk");
            RivalSavedData.get(server).forgetTribe(RivalTribe.NOBODY);
            helper.assertTrue(RivalSavedData.get(server).of(RivalTribe.NOBODY).isEmpty() && RivalSavedData.get(server).get(r.id()).isPresent(), "Nobody's rivals are nobody's to list or forget");
        });
    }

    /** Whoever a camp shows stands on the ground among its huts, and one who got onto a hut comes down (0.43.0 playtest: "why their chief on the roof"). */
    @GameTest(template = "floor", batch = "early_roofs", timeoutTicks = 400)
    public static void aCampsPeopleStandOnTheGround(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        clear(server);
        BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3)).offset(300, 0, 0);
        for (int cx = at.getX() - 64 >> 4; cx <= at.getX() + 64 >> 4; cx++) for (int cz = at.getZ() - 64 >> 4; cz <= at.getZ() + 64 >> 4; cz++) level.setChunkForced(cx, cz, true);
        Runnable away = () -> {
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-40, 0, -40), at.offset(40, 30, 40))) if (!level.getBlockState(p).isAir()) level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
            for (int cx = at.getX() - 64 >> 4; cx <= at.getX() + 64 >> 4; cx++) for (int cz = at.getZ() - 64 >> 4; cz <= at.getZ() + 64 >> 4; cz++) level.setChunkForced(cx, cz, false);
            clear(server);
        };
        CreatureEntity[] up = {null};
        var p = TestPlayers.mock(helper); // or the camp is put away
        p.setNoGravity(true);
        p.moveTo(at.getX() + 20, at.getY(), at.getZ());
        helper.runAfterDelay(40, () -> {
            RivalTribe r = EarlyPeoples.forTests(level, at, 6);
            r = r.placedAt(dev.primordia.neoforge.tribe.RivalCampBuilder.build(level, r, at.getX(), at.getZ()).getY());
            RivalSavedData.get(server).put(r);
            int floor = r.camp().y(), high = 0;
            BlockPos hut = null;
            for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) {
                BlockPos top = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.offset(x, 0, z));
                if (top.getY() <= floor + 3) continue;
                high++;
                hut = top;
            }
            System.out.println("Camp: " + high + " of 121 spots are on a hut");
            helper.assertTrue(hut != null, "It has huts by its Totem");
            for (int i = 0; i < 25; i++) {
                RivalCamps.forTestsHide(server, r.id());
                RivalCamps.forTestsShow(server, r);
                for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, new AABB(at).inflate(48), c -> c.isAlive() && RivalCamps.rivalOf(c).isPresent()))
                    helper.assertTrue(c.getY() <= floor + 3, "Nobody is put on a hut: " + c.position().subtract(Vec3.atLowerCornerOf(at)) + ", " + level.getBlockState(c.blockPosition().below()));
            }
            up[0] = RivalCamps.chief(server, r.id());
            helper.assertTrue(up[0] != null, "Its chief is there");
            up[0].moveTo(Vec3.atBottomCenterOf(hut));
        });
        helper.runAfterDelay(260, () -> {
            boolean down = up[0].isAlive() && up[0].getY() <= at.getY() + 4;
            Vec3 where = up[0].position().subtract(Vec3.atLowerCornerOf(at));
            away.run();
            helper.assertTrue(down, "The chief came down: " + where);
            helper.succeed();
        });
    }

    /** It lets go of whoever is far from the camp, and calls it even. */
    @GameTest(template = "floor", batch = "early_chase")
    public static void aFreeCampChasesNobodyFar(GameTestHelper helper) {
        clean(helper, () -> {
            var server = helper.getLevel().getServer();
            RivalTribe r = free(helper, new BlockPos(3, 1, 3), 2);
            var p = TestPlayers.survival(helper);
            p.moveTo(helper.absoluteVec(new Vec3(1, 1, 1)));
            RivalCamps.forTestsShow(server, r);
            CreatureEntity guard = folk(helper, r.id()).stream().filter(c -> !RivalCamps.isChief(c)).findFirst().orElseThrow();
            guard.hurt(helper.getLevel().damageSources().playerAttack(p), 0.5f);
            RivalCamps.forTestsDefend(server, r);
            helper.assertTrue(guard.getTarget() == p, "It fights whoever struck it");
            p.moveTo(helper.absoluteVec(new Vec3(1 + 60, 1, 1)));
            RivalCamps.forTestsDefend(server, r);
            helper.assertTrue(guard.getTarget() == null, "and lets them go past 48 blocks");
            p.moveTo(helper.absoluteVec(new Vec3(1, 1, 1)));
            RivalCamps.forTestsDefend(server, r);
            helper.assertTrue(guard.getTarget() == null, "for good");
        });
    }

    /** A free tribe near a new Totem takes the first place that is due; the rest are made as ever. */
    @GameTest(template = "floor", batch = "early_adopt")
    public static void aNewTribeTakesOnItsNeighbours(GameTestHelper helper) {
        clean(helper, () -> {
            var server = helper.getLevel().getServer();
            RivalTribe near = free(helper, new BlockPos(5, 1, 5), 4);
            // Softened by a creature that means to found a tribe here: no Totem, no chief and one member left.
            helper.setBlock(new BlockPos(5, 1, 5), net.minecraft.world.level.block.Blocks.AIR);
            helper.assertFalse(now(server, near).totemStanding(), "Its Totem is down");
            RivalSavedData.get(server).put(now(server, near).freeMemberLost().freeMemberLost().freeMemberLost().freeChiefLost(server.overworld().getGameTime()));
            RivalTribe far = EarlyPeoples.forTests(helper.getLevel(), helper.absolutePos(new BlockPos(1 + 600, 1, 1)), 5);
            Tribe nobody = RivalGameTests.tribe(helper, 0);
            helper.assertTrue(Rivals.appear(server, nobody).isEmpty() && now(server, near).isFree(), "It waits until a place is due");
            Tribe t = RivalGameTests.tribe(helper, 3);
            List<RivalTribe> rivals = Rivals.appear(server, t);
            helper.assertTrue(rivals.size() == 5 && rivals.get(0).id().equals(near.id()), "Five rivals, the neighbour first");
            RivalTribe r = now(server, near);
            helper.assertTrue(r.tribe().equals(t.id()) && r.index() == 0 && r.members() == 6 && r.size() == 6, "It keeps its camp and is a first rival's size: " + r);
            helper.assertTrue(r.totemStanding() && r.chiefHome(server.overworld().getGameTime()) && helper.getBlockState(new BlockPos(5, 1, 5)).is(Primordia.RIVAL_TOTEM.get()), "Whole, whatever was done to it before");
            helper.assertTrue(rivals.get(1).size() == 8 && rivals.get(4).size() == 12, "The others are the sizes they always were");
            int first = r.startMeter();
            helper.assertTrue(Rivals.meter(server, r) == first, "It feels as a first rival does: " + Rivals.meter(server, r));
            helper.assertTrue(now(server, far).isFree(), "One 600 blocks off sleeps on");
            helper.assertTrue(Rivals.appear(server, t).size() == 5, "And nothing more on a second look");
            RivalSavedData.get(server).forgetTribe(t.id());
            RivalSavedData.get(server).remove(far.id());
            TribeSavedData.get(server).remove(t.id());
            TribeSavedData.get(server).remove(nobody.id());
        });
    }

    /** Placed once, by the seed, as records only; ground that was made before is passed over. */
    @GameTest(template = "floor", batch = "early_place")
    public static void aWorldGetsItsPeoplesOnce(GameTestHelper helper) {
        clean(helper, () -> {
            var server = helper.getLevel().getServer();
            EarlyPeoples.place(server);
            List<RivalTribe> placed = RivalSavedData.get(server).free();
            helper.assertTrue(placed.size() == 3, "Three tribes, got " + placed.size());
            BlockPos spawn = server.overworld().getSharedSpawnPos();
            for (RivalTribe r : placed) {
                double d = Math.hypot(r.camp().x() - spawn.getX(), r.camp().z() - spawn.getZ());
                helper.assertTrue(d >= 300 && d <= 2400 && !r.placed() && r.members() >= 4 && r.members() <= 6, "Out in the world, not built yet: " + r);
            }
            List<RivalCity> cities = EarlyCities.all(server);
            helper.assertTrue(cities.size() == 2, "Two villages, got " + cities.size());
            RivalCity a = cities.get(0), b = cities.get(1);
            for (RivalCity c : cities) {
                double d = c.distanceTo(spawn.getX(), spawn.getZ());
                helper.assertTrue(d >= 1000 && d <= 3000 && !c.placed() && c.level() == 1 && EarlyCities.asleep(server, c.id()), "A sleeping village, not built yet: " + c);
            }
            double apart = a.distanceTo(b.x(), b.z());
            double rule = RivalCityData.get(server).rings().usual(apart);
            helper.assertTrue(rule >= 299 && rule <= 501, "300 to 500 blocks apart, as this world's rings count: " + apart);
            helper.assertTrue(Civilizations.together(server, a.id(), b.id()) && Civilizations.of(server, a.id()).orElseThrow().cities().size() == 2, "One civilization of two");

            placed.forEach(r -> RivalSavedData.get(server).remove(r.id()));
            EarlyPeoples.place(server);
            helper.assertTrue(RivalSavedData.get(server).free().isEmpty() && EarlyCities.all(server).size() == 2, "Never a second time");
        });
    }

    /** Made ground is read from the region files' heads. */
    @GameTest(template = "floor", batch = "early_place")
    public static void madeGroundIsReadWithoutLoadingIt(GameTestHelper helper) throws Exception {
        Path file = Files.createTempFile("primordia", ".mca");
        try (var out = new DataOutputStream(Files.newOutputStream(file))) {
            for (int i = 0; i < 2048; i++) out.writeInt(i == 5 + 3 * 32 ? 0x201 : 0);
        }
        int[] made = EarlyPeoples.forTestsMade(file);
        Files.delete(file);
        helper.assertTrue(made[5 + 3 * 32] != 0 && java.util.Arrays.stream(made).filter(i -> i != 0).count() == 1, "One chunk made in that region");
        helper.assertTrue(java.util.Arrays.stream(EarlyPeoples.forTestsMade(file)).allMatch(i -> i == 0), "None where there is no file");
        helper.succeed();
    }

    /** A sleeping village stays as it is and acts for nobody; a town's Atlas wakes it, with room to grow as its band does. */
    @GameTest(template = "floor", batch = "early_city", timeoutTicks = 200)
    public static void aVillageSleepsUntilItIsOnAnAtlas(GameTestHelper helper) {
        clean(helper, () -> {
            var server = helper.getLevel().getServer();
            var data = RivalCityData.get(server);
            BlockPos here = helper.absolutePos(new BlockPos(1, 1, 1));
            // Cities other tests left in reach would take its place on the Atlas.
            for (RivalCity c : List.copyOf(data.all())) if (c.distanceTo(here.getX(), here.getZ()) < 1600) RivalCityWorld.forget(server, c.id());
            RivalCity first = EarlyCities.forTests(helper.getLevel(), here.offset(700, 0, 0)).get(0);
            // The other one just outside the ring, and the ruler's seat: the town must meet the ruler all the same.
            RivalCity other = EarlyCities.all(server).get(1);
            data.put(other.at(here.getX() + 1250, other.y(), here.getZ()));
            // Built, as far as the records go, and stocked well enough to grow at once.
            data.put(first.at(first.x(), here.getY(), first.z()).withStock(first.stock().add(Resource.FOOD, 5000).add(Resource.MATERIALS, 5000).add(Resource.WEALTH, 5000))
                    .withLastDay(WorldClock.day(server) - 3));
            RivalCity before = data.get(first.id()).orElseThrow();
            RivalCities.newDay(server);
            RivalCity after = data.get(first.id()).orElseThrow();
            helper.assertTrue(after.stock().equals(before.stock()) && after.level() == 1 && after.citizens() == before.citizens() && after.lastDay() == WorldClock.day(server), "It grows nothing: " + after);
            helper.assertFalse(RivalActs.free(server, first.id()) || RivalActs.act(server, after, 1000), "Nor does it act, or answer for itself to other cities");
            helper.assertTrue(EarlyCities.tooNear(helper.getLevel(), here.offset(400, 0, 0)).isPresent() && EarlyCities.tooNear(helper.getLevel(), here.offset(-600, 0, 0)).isEmpty(), "No Totem at its gates");

            var tribe = RivalGameTests.tribe(helper, 0);
            Town town = new Town(tribe.id(), tribe.chief(), "Oakmere", new Town.Hall(first.dim(), here.getX(), here.getY(), here.getZ()), TownStyle.MERCANTILE, 1, 0);
            TownSavedData.get(server).put(town);
            try {
                List<UUID> ring = RivalCities.ensureRing(server, town);
                helper.assertTrue(ring.size() == 7 && ring.contains(first.id()), "One of its seven, not an eighth: " + ring.size());
                helper.assertTrue(ring.contains(other.id()) && !EarlyCities.asleep(server, other.id()) && ring.contains(Civilizations.seat(server, first.id())), "The other village wakes with it, and their ruler is on the Atlas");
                RivalCity awake = data.get(first.id()).orElseThrow();
                helper.assertTrue(!EarlyCities.asleep(server, first.id()) && RivalActs.free(server, first.id()), "It is awake");
                helper.assertTrue(awake.ringLevel() == 2 && awake.level() == 1, "Still a village, with a middle band city's room to grow: " + awake);
                helper.assertTrue(EarlyCities.tooNear(helper.getLevel(), here.offset(400, 0, 0)).filter(c -> c.id().equals(first.id())).isEmpty(), "Neighbours may settle by it as by any city");
                data.put(awake.withLastDay(WorldClock.day(server) - 1));
                RivalCities.newDay(server);
                helper.assertTrue(data.get(first.id()).orElseThrow().level() > 1 || data.get(first.id()).orElseThrow().buildings().size() > awake.buildings().size(), "And grows from its next day on");
                ring.forEach(id -> RivalCityWorld.forget(server, id));
            } finally {
                data.forgetTown(town.id());
                TownSavedData.get(server).remove(town.id());
                TribeSavedData.get(server).remove(tribe.id());
            }
        });
    }

    /** A creature on city land is shoved off it, unhurt; one of the city's people has to be there to do it. */
    @GameTest(template = "floor", batch = "early_shoo")
    public static void aCityShoosACreature(GameTestHelper helper) {
        clean(helper, () -> {
            var server = helper.getLevel().getServer();
            BlockPos here = helper.absolutePos(new BlockPos(1, 1, 1));
            RivalCity made = EarlyCities.forTests(helper.getLevel(), here).get(0);
            RivalCity city = made.at(here.getX(), here.getY(), here.getZ());
            RivalCityData.get(server).put(city);
            var p = TestPlayers.survival(helper);
            p.moveTo(helper.absoluteVec(new Vec3(4.5, 1, 1.5)));
            float health = p.getHealth();
            helper.assertFalse(CityShoo.shoo(p, city), "Nobody about, nobody to shoo it");
            CreatureEntity folk = RivalCityWorld.spawn(helper.getLevel(), city, "keeper", helper.absolutePos(new BlockPos(3, 1, 1)));
            helper.assertTrue(folk != null && CityShoo.shoo(p, city), "One of its people shoves");
            helper.assertTrue(p.getDeltaMovement().x > 0.2 && p.getHealth() == health, "away from the middle, and it doesn't hurt: " + p.getDeltaMovement());
            folk.discard();
        });
    }
}
