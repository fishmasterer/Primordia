package dev.primordia.neoforge.test;

import dev.primordia.core.arena.LairDen;
import dev.primordia.core.companion.ArenaRules;
import dev.primordia.core.progress.StageGoals.Rank;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.progress.Arenas;
import dev.primordia.neoforge.progress.Dens;
import dev.primordia.neoforge.progress.Goals;
import dev.primordia.neoforge.progress.LairSites;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The home of an apex in the Overworld ({@link Dens}), and how it keeps to it. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class LairHomeGameTests {
    private LairHomeGameTests() {}

    private static CreatureEntity apex(BossStuckGameTests.Arena a, ApexDesigns.Lair land, BlockPos at) {
        CreatureEntity c = Primordia.CREATURE.get().create(a.level());
        c.setGenome(ApexDesigns.load(a.level(), land.design));
        c.setRank(Rank.APEX);
        c.moveTo(Vec3.atBottomCenterOf(at));
        a.level().addFreshEntity(c);
        return c;
    }

    /** A home is laid over the ring that stands, leaves what players made, and is found again as the lair it is. */
    @GameTest(template = "floor", batch = "lairHome", timeoutTicks = 4000)
    public static void aHomeIsLaidOverTheRing(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        for (ApexDesigns.Lair land : new ApexDesigns.Lair[]{ApexDesigns.Lair.PLAINS, ApexDesigns.Lair.SNOWY, ApexDesigns.Lair.FOREST}) {
            a.fill(-22, 0, -22, 22, LairDen.HIGH + 3, 22, Blocks.AIR);
            a.fill(-22, -1, -22, 22, -1, 22, Blocks.STONE);
            a.fill(-22, -5, 8, 22, -1, 22, Blocks.AIR); // half of it over a slope
            BlockPos lair = Arenas.build(a.level(), a.mid(), land), floor = lair.below();
            BlockPos chest = floor.offset(12, 1, 12), hut = floor.offset(-13, 1, 10);
            a.level().setBlock(chest, Blocks.CHEST.defaultBlockState(), 2);
            a.level().setBlock(hut, Blocks.OAK_PLANKS.defaultBlockState(), 2);
            Dens.lay(a.level(), floor, land);
            helper.assertTrue(a.level().getBlockState(chest).is(Blocks.CHEST) && a.level().getBlockState(hut).is(Blocks.OAK_PLANKS), land + ": what a player made stays");
            for (BlockPos kept : new BlockPos[]{chest, hut}) for (BlockPos p : BlockPos.betweenClosed(kept.offset(-1, 1, -1), kept.offset(1, LairDen.HIGH, 1)))
                helper.assertTrue(a.level().getBlockState(p).isAir() || p.getY() <= floor.getY() + ArenaRules.RING_HEIGHT, land + ": and nothing is put over it: " + p.subtract(floor));
            int tall = 0, hung = 0;
            for (int x = -18; x <= 18; x++) for (int z = -18; z <= 18; z++) {
                if (!a.level().getBlockState(floor.offset(x, 8, z)).isAir()) tall++;
                if (Math.hypot(x, z) > ArenaRules.RADIUS + 0.5 && !a.level().getBlockState(floor.offset(x, 1, z)).isAir() && a.level().getBlockState(floor.offset(x, 0, z)).isAir()
                        && !floor.offset(x, 1, z).equals(chest) && !floor.offset(x, 1, z).equals(hut)) hung++;
                if (Math.abs(x) <= 2 || Math.abs(z) <= 2) for (int y = 1; y <= 6; y++)
                    helper.assertTrue(a.level().getBlockState(floor.offset(x, y, z)).getCollisionShape(a.level(), floor.offset(x, y, z)).isEmpty() || Math.hypot(x, z) < 12, land + ": the ways in are open: " + x + " " + z);
            }
            helper.assertTrue(tall >= 12, land + ": it can be seen from afar: " + tall);
            helper.assertTrue(hung == 0, land + ": nothing hangs over the slope: " + hung);
            helper.assertTrue(Goals.lair(a.level(), lair.getX() + 4, lair.getZ() - 4).centre().equals(lair), land + ": the lair is found again");
        }
        a.fill(-24, 0, -24, 24, LairDen.HIGH + 8, 24, Blocks.AIR); // higher than others clear
        a.done();
    }

    /** An apex rests and prowls in its ring, comes back if it is found outside, looks at who comes near and scares what is wild. It still harms nobody. */
    @GameTest(template = "floor", batch = "lairLife", timeoutTicks = 4000)
    public static void anApexKeepsToItsHome(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(a.awake(), "Waiting for the arena to load")).thenExecute(() -> live(helper, a));
    }

    private static void live(GameTestHelper helper, BossStuckGameTests.Arena a) {
        BlockPos lair = Arenas.build(a.level(), a.mid(), ApexDesigns.Lair.PLAINS);
        CreatureEntity apex = apex(a, ApexDesigns.Lair.PLAINS, lair);
        LairSites.settle(a.level(), apex, lair, lair, lair, ArenaRules.RADIUS);
        helper.assertTrue(apex.presence(), "It is at home");
        apex.moveTo(Vec3.atBottomCenterOf(lair.offset(0, 0, 18)));
        Sheep sheep = EntityType.SHEEP.create(a.level());
        sheep.moveTo(Vec3.atBottomCenterOf(lair.offset(6, 0, 0)));
        a.level().addFreshEntity(sheep);
        ServerPlayer[] p = {null};
        int[] in = {0};
        helper.onEachTick(() -> {
            double far = Math.hypot(apex.getX() - lair.getX() - 0.5, apex.getZ() - lair.getZ() - 0.5);
            if (far < ArenaRules.RADIUS - 3) in[0]++;
            helper.assertTrue(in[0] == 0 || far < ArenaRules.RADIUS - 1, "Once back it never leaves its ring: " + a.where(apex));
        });
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(in[0] > 300, "It comes home and stays: " + a.where(apex));
            helper.assertTrue(sheep.distanceTo(apex) > 14, "The sheep has run: " + a.where(apex) + ", " + sheep.distanceTo(apex));
            helper.assertTrue(a.level().getBlockState(lair.below()).is(Blocks.HAY_BLOCK), "Its bed is made");
        }).thenExecute(() -> {
            p[0] = a.player(0, lair.getY() - a.mid().getY(), 11);
        }).thenWaitUntil(() -> helper.assertTrue(apex.watching() == p[0] && apex.talk() == dev.primordia.core.anim.BodyTalk.PROUD, "It roars at who comes near")).thenExecuteAfter(100, () -> {
            helper.assertTrue(apex.watching() == p[0] && apex.talk() == dev.primordia.core.anim.BodyTalk.NONE && p[0].getHealth() == p[0].getMaxHealth(), "once, and only looks at them after: " + apex.talk());
            sheep.discard();
            a.fill(-24, 0, -24, 24, LairDen.HIGH + 8, 24, Blocks.AIR); // higher than others clear
            a.done(apex);
        });
    }

    /** An apex from a save older than rings has nowhere to live: it is given a lair, with its home in it. */
    @GameTest(template = "floor", batch = "lairHoused", timeoutTicks = 400)
    public static void anApexFromAnOldSaveIsHoused(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity apex = apex(a, ApexDesigns.Lair.SNOWY, a.mid());
        apex.bossUnstick().setLair(a.mid());
        Dens.house(a.level(), apex);
        BlockPos lair = apex.bossUnstick().lair();
        helper.assertTrue(apex.bossUnstick().ring().ring() == ArenaRules.RADIUS && lair.closerThan(a.mid(), 40), "It has a ring now");
        helper.assertTrue(Goals.lair(a.level(), lair.getX(), lair.getZ()).centre().equals(lair), "that stands: " + lair.subtract(a.mid()));
        Dens.tend(apex);
        helper.assertTrue(a.level().getBlockState(lair.below()).is(Blocks.STONE), "and its bed");
        Dens.house(a.level(), apex);
        helper.assertTrue(lair.equals(apex.bossUnstick().lair()), "It is housed once");
        a.fill(-24, 0, -24, 24, LairDen.HIGH + 8, 24, Blocks.AIR); // higher than others clear
        a.done(apex);
    }

    /** Every lair map somebody carries leads to a lair, not only the newest, and also once that land is dealt with. */
    @GameTest(template = "floor", batch = "lairCarried", timeoutTicks = 400)
    public static void anOlderLairMapStillLeadsToItsLair(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(a.awake(), "Waiting for the arena to load")).thenExecute(() -> {
            ServerPlayer p = a.player(0, 0, 4);
            var d = Evolution.get(p);
            var hunts = d.goals().hunts().withDealt("PLAINS").to("SNOWY"); // since sent somewhere else, far off
            Evolution.set(p, d.withGoals(d.goals().withApexDealt().withLair(a.mid().getX() + 5000, a.mid().getZ()).withHunts(hunts)));
            java.util.function.Supplier<java.util.List<CreatureEntity>> here = () -> a.level().getEntitiesOfClass(CreatureEntity.class,
                    new net.minecraft.world.phys.AABB(a.mid()).inflate(40), c -> c.isApex() && c.land() == ApexDesigns.Lair.PLAINS);
            Goals.tick(p);
            helper.assertTrue(here.get().isEmpty(), "Nothing comes without the map");
            p.getInventory().setItem(20, dev.primordia.neoforge.progress.LairMaps.create(a.level(), a.mid(), ApexDesigns.Lair.PLAINS));
            Goals.tick(p);
            Goals.tick(p);
            var found = here.get();
            helper.assertTrue(found.size() == 1 && found.get(0).presence() && found.get(0).bossUnstick().ring().ring() == ArenaRules.RADIUS, "One apex in its ring: " + found);
            a.fill(-24, 0, -24, 24, LairDen.HIGH + 8, 24, Blocks.AIR); // higher than others clear
            a.done(found.get(0));
        }).thenSucceed();
    }

    /** In the middle of a land with a lair, the map still leads somewhere else, and not always to the same side. */
    @GameTest(template = "floor", batch = "lairWalk", timeoutTicks = 100)
    public static void aLairMapLeadsAWalkAway(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        p.moveTo(Vec3.atBottomCenterOf(at));
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID())));
        helper.assertTrue(ApexDesigns.Lair.of(helper.getLevel().getBiome(at)) != null, "An apex's land is right here: " + helper.getLevel().getBiome(at));
        java.util.Set<BlockPos> sides = new java.util.HashSet<>();
        int least = dev.primordia.core.progress.StageGoals.LAIR_MAP_LEAST;
        for (int i = 0; i < 8; i++) {
            p.getInventory().clearContent();
            helper.assertTrue(Goals.giveLairMap(p), "There is a map");
            var g = Evolution.get(p).goals();
            BlockPos lair = new BlockPos(g.lairX(), 0, g.lairZ());
            double far = Math.hypot(lair.getX() - p.getX(), lair.getZ() - p.getZ());
            helper.assertTrue(far >= least - 1 && far < 2 * least, "A walk away: " + far);
            sides.add(lair);
        }
        helper.assertTrue(sides.size() > 1, "Not always the same way: " + sides);
        helper.succeed();
    }

    /** A skeleton in the land isn't taken for an old lair, and a lair beside one is laid clear of it, with its whole ring and a level floor. */
    @GameTest(template = "floor", batch = "lairBones", timeoutTicks = 400)
    public static void oldBonesAreNoLair(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        a.fill(-21, 0, -11, -21, 6, -11, Blocks.BONE_BLOCK); // just where a small old ring would have its two
        a.fill(-11, 0, -21, -11, 6, -21, Blocks.BONE_BLOCK);
        whole(helper, a, Goals.lair(a.level(), a.mid().getX(), a.mid().getZ()), "near a skeleton");

        a.fill(-24, 0, -24, 24, LairDen.HIGH + 8, 24, Blocks.AIR);
        a.fill(-24, -14, -24, 24, -1, 24, Blocks.STONE);
        a.fill(-22, 0, -10, -20, 6, 10, Blocks.BONE_BLOCK);
        for (int step = 1; step <= 4; step++) a.fill(-16, 0, -24 + step * 4, 24, step, -21 + step * 4, Blocks.STONE); // and the ground is a slope, with a river
        a.fill(-16, -3, 12, 24, -1, 15, Blocks.WATER);
        whole(helper, a, Goals.lair(a.level(), a.mid().getX() - 12, a.mid().getZ()), "with its mark in one");
        for (int z = -10; z <= 10; z++) for (int y = 0; y <= 6; y++) helper.assertTrue(a.level().getBlockState(a.at(-20, y, z)).is(Blocks.BONE_BLOCK), "The skeleton is left alone");
        a.fill(-24, 0, -24, 24, LairDen.HIGH + 8, 24, Blocks.AIR); // higher than others clear
        a.done();
    }

    private static void whole(GameTestHelper helper, BossStuckGameTests.Arena a, Goals.Lair lair, String where) {
        helper.assertTrue(lair.ring() == ArenaRules.RADIUS, where + ": a real lair");
        BlockPos floor = lair.centre().below();
        for (int x = -ArenaRules.RADIUS; x <= ArenaRules.RADIUS; x++) for (int z = -ArenaRules.RADIUS; z <= ArenaRules.RADIUS; z++) {
            double d = Math.hypot(x, z);
            if (d > ArenaRules.RADIUS + 0.5) continue;
            BlockPos p = floor.offset(x, 0, z);
            String at = where + ", at " + x + " " + z + " of " + floor.subtract(a.mid());
            helper.assertTrue(a.level().getBlockState(p).isCollisionShapeFullBlock(a.level(), p), "A floor " + at);
            if (d <= ArenaRules.RADIUS - 1 || Math.abs(x) <= 2 || Math.abs(z) <= 2) continue;
            for (int y = 1; y <= ArenaRules.RING_HEIGHT; y++) helper.assertFalse(a.level().getBlockState(p.above(y)).isAir(), "The ring stands " + at);
        }
    }
}
