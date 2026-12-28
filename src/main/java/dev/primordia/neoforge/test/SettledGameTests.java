package dev.primordia.neoforge.test;

import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.core.wild.FarHerds;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.core.wild.spawn.SpawnerRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.wild.FarHerdSender;
import dev.primordia.neoforge.wild.HerdNestBlockEntity;
import dev.primordia.neoforge.wild.HerdNests;
import dev.primordia.neoforge.wild.Settled;
import dev.primordia.neoforge.wild.spawn.WildMark;
import dev.primordia.neoforge.wild.spawn.WildSpawner;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Wildlife passes through cities and camps and never settles there. Each test has a batch of its own: its city stands on the test's ground. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class SettledGameTests {
    private SettledGameTests() {}

    private static final BlockPos NEST = new BlockPos(3, 1, 3);

    private static void inCity(GameTestHelper helper, Runnable checks) { inCity(helper, helper.absolutePos(NEST), checks); }

    private static void inCity(GameTestHelper helper, BlockPos at, Runnable checks) {
        var server = helper.getLevel().getServer();
        UUID folk = UUID.randomUUID(), maker = UUID.randomUUID();
        var body = Presets.ALL.get("starter").apply(maker);
        SpeciesRegistry.get(server).player(maker, folk, body, body, body.name(), "TRIBAL");
        RivalCity c = new RivalCity(UUID.randomUUID(), "Fernhaven", folk, 0, RivalTrait.BUILDER, helper.getLevel().dimension().location().toString(),
                at.getX(), at.getY(), at.getZ(), 2, 2, 24, RivalCityRules.start(2).buildings(), Stockpile.of(Map.of(Resource.FOOD, 432L), Stockpile.DEFAULT_CAP),
                0, -1, List.of(), "minecraft:clay_ball", WorldClock.day(server), Long.MAX_VALUE, true);
        RivalCityData.get(server).put(c);
        try {
            checks.run();
        } finally {
            RivalCityWorld.forget(server, c.id());
        }
    }

    private static CreatureEntity wild(GameTestHelper helper, WildMark mark) {
        CreatureEntity c = Primordia.CREATURE.get().create(helper.getLevel()); // helper.spawn would make it one that never goes
        c.moveTo(helper.absoluteVec(new Vec3(2.5, 1, 5.5)));
        c.setNoAi(true);
        c.setWildMark(mark);
        helper.getLevel().addFreshEntity(c);
        return c;
    }

    private static WildMark mark(GameTestHelper helper, Niche.Context where) {
        return new WildMark(5150, "test_grazers", where, helper.getLevel().getGameTime());
    }

    /** The country round here is empty: cities, camps and claims that earlier tests left standing are gone. */
    private static void alone(net.minecraft.server.level.ServerLevel level, BlockPos at) {
        for (RivalCity c : List.copyOf(RivalCityData.get(level.getServer()).places()))
            if (c.beyond(at.getX(), at.getZ()) < 200) dev.primordia.neoforge.civ.rival.RivalCityWorld.forget(level.getServer(), c.id());
        var tribes = dev.primordia.neoforge.tribe.RivalSavedData.get(level.getServer());
        for (var r : List.copyOf(tribes.all())) if (r.camp() != null && Math.hypot(r.camp().x() - at.getX(), r.camp().z() - at.getZ()) < 300) tribes.remove(r.id());
        for (int x = -200; x <= 200; x += 16) for (int z = -200; z <= 200; z += 16)
            dev.primordia.neoforge.claim.Claims.ownerAt(level.getServer(), level.dimension(), at.offset(x, 0, z)).ifPresent(o -> dev.primordia.neoforge.claim.Claims.releaseAll(level.getServer(), o));
    }

    /** Herds spawn neither in a city nor right beside it, and do again once it is gone. */
    @GameTest(template = "floor", batch = "settled_spawns")
    public static void noHerdSpawnsInACity(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(NEST).offset(-80000, 0, 0); // where no other test has left a city, a camp or a claim
        helper.assertFalse(Settled.refusesHerds(level, at.getX(), at.getZ()), "Wild ground takes herds");
        inCity(helper, at, () -> {
            RivalCity c = RivalCityData.get(level.getServer()).places().stream().filter(o -> o.x() == at.getX() && o.z() == at.getZ()).findFirst().orElseThrow();
            helper.assertTrue(Settled.refusesHerds(level, at.getX(), at.getZ()), "None by the bell stone");
            helper.assertTrue(Settled.refusesHerds(level, at.getX() + c.reach() + 4, at.getZ()), "None just outside the edge");
            helper.assertFalse(Settled.at(level, at.offset(c.reach() + 4, 0, 0)), "Though that is no longer the city");
            helper.assertTrue(!Settled.refusesHerds(level, at.getX() + c.reach() + 40, at.getZ()), "The land beyond keeps its herds");
        });
        helper.assertFalse(Settled.refusesHerds(level, at.getX(), at.getZ()), "A city that is gone keeps nothing out");
        helper.succeed();
    }

    /** The herds seen far off keep to open country: none has a member on a roof. */
    @GameTest(template = "floor", batch = "settled_far")
    public static void noFarHerdStandsOnACity(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(NEST);
        alone(level, at);
        alone(level, at);
        var inside = new FarHerds.Spot(at.getX() + 10, at.getZ(), 0, 9, 7);
        helper.assertTrue(FarHerdSender.shows(level, inside), "Open country shows its herds");
        inCity(helper, () -> {
            RivalCity c = RivalCityData.get(level.getServer()).places().stream().filter(o -> o.x() == at.getX() && o.z() == at.getZ()).findFirst().orElseThrow();
            helper.assertFalse(FarHerdSender.shows(level, inside), "None among the houses");
            helper.assertFalse(FarHerdSender.shows(level, new FarHerds.Spot(at.getX() + c.reach() + 30, at.getZ(), 0, 9, 7)), "None that would stray in");
            helper.assertTrue(FarHerdSender.shows(level, new FarHerds.Spot(at.getX() + c.reach() + 60, at.getZ(), 0, 9, 7)), "The land beyond shows its own");
        });
        helper.succeed();
    }

    /** A city built round a herd nest: the nest goes, and its herd is free to leave, all but the one somebody befriended. */
    @GameTest(template = "floor", batch = "settled_nest")
    public static void aHerdLeavesANestInsideACity(GameTestHelper helper) {
        var level = helper.getLevel();
        helper.setBlock(NEST, HerdNests.HERD_NEST.get());
        HerdNestBlockEntity nest = (HerdNestBlockEntity) helper.getBlockEntity(NEST);
        nest.resolve(level);
        CreatureEntity wild = nest.raise(level), friend = nest.raise(level);
        helper.assertTrue(wild != null && friend != null, "The nest raises two");
        wild.setNoAi(true);
        friend.setNoAi(true);
        var p = TestPlayers.mock(helper);
        p.moveTo(helper.absoluteVec(new Vec3(3.5, 1, 5.5)));
        friend.tame(p);
        Settled.leaveNest(wild, level);
        helper.assertTrue(wild.homeNest() != null, "In the wild it stays by its nest");
        inCity(helper, () -> nest.tickForTest(level));
        helper.assertBlockNotPresent(HerdNests.HERD_NEST.get(), NEST);
        helper.assertTrue(wild.homeNest() == null && !wild.hasRestriction() && wild.wildMark() != null, "It has no nest to stay by");
        helper.assertTrue(friend.isAlive() && friend.isTame() && friend.wildMark() == null, "The befriended one is left alone");
        wild.discard();
        friend.discard();
        helper.succeed();
    }

    /** One that crosses a city is left be; one that stays goes when nobody is by. What is kept, and what lives below, stays. */
    @GameTest(template = "floor", batch = "settled_stay")
    public static void oneThatStaysInACityGoesUnseen(GameTestHelper helper) {
        var level = helper.getLevel();
        for (var p : List.copyOf(level.players())) if (p.getGameProfile().getName().equals("test-mock-player")) p.discard();
        CreatureEntity c = wild(helper, mark(helper, Niche.Context.LAND)), cave = wild(helper, mark(helper, Niche.Context.CAVE));
        int checks = SpawnerRules.TOWN_TICKS / SpawnerRules.TOWN_CHECK;
        for (int i = 0; i < checks; i++) helper.assertFalse(Settled.overstayed(c, level), "Nothing ends its stay in the wild");
        inCity(helper, () -> {
            for (int i = 1; i < checks; i++) helper.assertFalse(Settled.overstayed(c, level), "It may pass through");
            var p = TestPlayers.mock(helper);
            p.moveTo(c.position().add(3, 0, 0));
            helper.assertFalse(Settled.overstayed(c, level), "It never goes before somebody's eyes");
            p.moveTo(c.position().add(5000, 0, 0));
            helper.assertTrue(Settled.overstayed(c, level), "It goes once nobody is by");
            for (int i = 0; i <= checks; i++) helper.assertFalse(Settled.overstayed(cave, level), "A cave under the city is no street");
        });
        c.remember();
        helper.assertTrue("remembered".equals(WildSpawner.keepReason(c, level)), "One somebody fed is kept");
        c.discard();
        cave.discard();
        helper.succeed();
    }

    /** A herd in a city walks away from its middle, whatever the hour. */
    @GameTest(template = "floor", batch = "settled_leave")
    public static void aHerdWalksOutOfACity(GameTestHelper helper) {
        CreatureEntity c = wild(helper, mark(helper, Niche.Context.LAND));
        c.setNoAi(false);
        c.setOnGround(true);
        var goal = dev.primordia.neoforge.wild.spawn.HerdRhythmGoal.of(c).orElseThrow();
        inCity(helper, () -> {
            goal.start();
            Vec3 middle = Settled.middle(helper.getLevel(), c.getX(), c.getZ(), 0);
            boolean off = false;
            for (int i = 0; i < 400 && !off; i++) {
                goal.tick();
                off = !c.getNavigation().isDone();
            }
            helper.assertTrue(off, "It sets off");
            helper.assertTrue(c.getNavigation().getTargetPos().getCenter().distanceTo(middle) > c.position().distanceTo(middle), "Away from the middle");
        });
        c.discard();
        helper.succeed();
    }
}
