package dev.primordia.neoforge.test;

import dev.primordia.core.tidepool.MicroSwimmers.Kind;
import dev.primordia.core.tidepool.PoolFinds;
import dev.primordia.core.tidepool.TidePoolLife;
import dev.primordia.core.tidepool.TidePoolRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.tidepool.Leeches;
import dev.primordia.neoforge.tidepool.MicroSwimmer;
import dev.primordia.neoforge.tidepool.PoolFind;
import dev.primordia.neoforge.tidepool.SwimSpine;
import dev.primordia.neoforge.tidepool.TidePool;
import dev.primordia.neoforge.tidepool.WaterPowers;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Brief O in a real world: the Leechling's latch, the Spitfry's spine on kelp, and the spark gland's zap. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class TidePoolLifeGameTests {
    private TidePoolLifeGameTests() {}

    private static final BlockPos NEST = new BlockPos(0, 1, 0);

    /** Water from (1,1,1) to (size,2,size) with a Nest at the corner. */
    private static void pool(GameTestHelper helper, int size) {
        for (int x = 0; x <= size + 1; x++) for (int y = 1; y < 4; y++) for (int z = 0; z <= size + 1; z++)
            helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int x = 1; x <= size; x++) for (int y = 1; y <= 2; y++) for (int z = 1; z <= size; z++)
            helper.setBlock(new BlockPos(x, y, z), Blocks.WATER);
        helper.setBlock(NEST, Primordia.NEST.get());
    }

    private static ServerPlayer spawnling(GameTestHelper helper, int step, Vec3 at) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.moveTo(helper.absoluteVec(new Vec3(0.5, 2, 0.5)));
        helper.assertTrue(TidePool.startInSea(p, helper.absolutePos(NEST)), "Sea start by a pool");
        TidePool.set(p, TidePool.data(p).withGrowth(TidePoolRules.growthFor(step)));
        p.moveTo(helper.absoluteVec(at));
        return p;
    }

    private static void done(GameTestHelper helper, ServerPlayer p) {
        helper.getLevel().getServer().getPlayerList().remove(p);
        helper.succeed();
    }

    private static MicroSwimmer micro(GameTestHelper helper, Kind kind, Vec3 at) {
        MicroSwimmer m = MicroSwimmer.create(helper.getLevel(), helper.absoluteVec(at), kind);
        helper.getLevel().addFreshEntity(m);
        return m;
    }

    /** Swaps the mock Spawnling's body for its own plus these parts. */
    private static void wear(ServerPlayer p, String... ids) {
        var body = dev.primordia.neoforge.form.Forms.get(p).genome().orElseThrow();
        var parts = new java.util.ArrayList<>(body.parts());
        for (String id : ids) parts.add(new dev.primordia.core.genome.PartPlacement(id, 0.5, 0, dev.primordia.core.anim.Vec3.ZERO, 1.0, false));
        p.setData(Primordia.FORM, dev.primordia.neoforge.form.Forms.get(p).withBody(java.util.Optional.of(body.withParts(parts))));
    }

    private static PoolFind find(GameTestHelper helper, PoolFinds.Find what, boolean meat, Kind kind, Vec3 at) {
        PoolFind f = PoolFind.create(helper.getLevel(), helper.absoluteVec(at), what, meat, kind);
        helper.getLevel().addFreshEntity(f);
        return f;
    }

    private static int bits(GameTestHelper helper, PoolFind f) {
        return helper.getLevel().getEntitiesOfClass(dev.primordia.neoforge.tidepool.DriftMorsel.class, f.getBoundingBox().inflate(1.5)).size();
    }

    /** A hatchling's click bounces off a lump of food; its charge cracks it. Nobody from the land can touch it. */
    @GameTest(template = "floor", batch = "tide_pool_life")
    public static void aLumpIsTooBigForAHatchling(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper, 0, new Vec3(2.5, 1.2, 3.5));
        PoolFind lump = find(helper, PoolFinds.Find.LUMP, false, Kind.GRAZER, new Vec3(3.4, 1.1, 3.5));
        p.setSprinting(false);
        p.attack(lump);
        helper.assertTrue(lump.opened() == 0 && bits(helper, lump) == 0, "A bite bounces off: " + lump.opened());
        ServerPlayer land = TestPlayers.mock(helper);
        land.moveTo(p.position());
        land.setSprinting(true);
        land.attack(lump);
        helper.assertFalse(lump.bite(land, true), "Nobody from the land can bite it");
        helper.assertTrue(lump.opened() == 0, "It holds against them");
        for (int i = 1; i <= PoolFinds.Find.LUMP.tough; i++) lump.bite(p, true);
        helper.assertTrue(lump.isRemoved(), "Three charges break it");
        int bits = bits(helper, lump);
        helper.assertTrue(bits == 3 * PoolFinds.CRACK_BITS + PoolFinds.BROKEN_BITS, "And all of it is there to eat: " + bits);
        done(helper, p);
    }

    /** A swimmer that eats such food gnaws a lump, so a hatchling has its crumbs. */
    @GameTest(template = "floor", batch = "tide_pool_life", timeoutTicks = 500)
    public static void aSwimmerGnawsALump(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper, 0, new Vec3(1.5, 1.2, 1.5));
        PoolFind lump = find(helper, PoolFinds.Find.LUMP, false, Kind.GRAZER, new Vec3(4.5, 1.0, 4.5));
        micro(helper, Kind.SHELLMITE, new Vec3(4.5, 1.0, 4.5)).setNoAi(true); // it is beside it already: how it swims there is its own affair
        helper.succeedWhen(() -> {
            helper.assertTrue(lump.opened() > 0 || lump.isRemoved(), "It is gnawed");
            helper.getLevel().getServer().getPlayerList().remove(p);
        });
    }

    /** Eggs that somebody keeps by hatch, and nobody ate them. */
    @GameTest(template = "floor", batch = "tide_pool_life", timeoutTicks = 600)
    public static void eggsHatchForWhoKeepsBy(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper, 1, new Vec3(2.5, 1.2, 3.5));
        PoolFind eggs = find(helper, PoolFinds.Find.EGGS, false, Kind.SHELLMITE, new Vec3(3.5, 1.0, 3.5));
        helper.runAfterDelay(PoolFinds.HATCH_TICKS - 40, () -> helper.assertFalse(eggs.isRemoved(), "Not yet"));
        helper.runAfterDelay(PoolFinds.HATCH_TICKS + 30, () -> {
            helper.assertTrue(eggs.isRemoved(), "They hatched");
            int young = helper.getLevel().getEntitiesOfClass(MicroSwimmer.class, eggs.getBoundingBox().inflate(6), m -> m.kind() == Kind.SHELLMITE).size();
            helper.assertTrue(young == PoolFinds.HATCHLINGS, "Into two of their kind: " + young);
            done(helper, p);
        });
    }

    /** Ice melts against a warm body, and a zap does more. */
    @GameTest(template = "floor", batch = "tide_pool_life", timeoutTicks = 200)
    public static void iceMeltsAgainstASpawnling(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper, 1, new Vec3(3.1, 1.2, 3.5));
        PoolFind ice = find(helper, PoolFinds.Find.ICE, false, Kind.HUNTER, new Vec3(3.5, 1.3, 3.5));
        ice.bite(p, false);
        ice.setDeltaMovement(Vec3.ZERO);
        helper.assertTrue(ice.opened() == 0, "Too hard to bite");
        helper.runAfterDelay(50, () -> {
            int by = ice.opened();
            helper.assertTrue(by >= 1 && by <= 3, "A little each second: " + by);
            PoolFind.zapped(p, 1.5);
            helper.assertTrue(ice.opened() == by + PoolFinds.ZAP_MELT, "Much for a zap: " + ice.opened());
            PoolFind.zapped(p, 1.5);
            helper.assertTrue(ice.isRemoved() && bits(helper, ice) == PoolFinds.ICE_BITS, "Then it is open, with food in it: " + bits(helper, ice));
            done(helper, p);
        });
    }

    @GameTest(template = "floor", batch = "tide_pool_life")
    public static void aDashShakesOffALeechling(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper, 3, new Vec3(3.5, 1.2, 3.5));
        int growth = TidePool.data(p).growth();
        MicroSwimmer leech = micro(helper, Kind.LEECHLING, new Vec3(3.5, 1.4, 3.0));
        helper.assertTrue(Leeches.latch(leech, p), "Latches onto a swimming Spawnling");
        helper.assertTrue(leech.isLatched() && Leeches.carried(p) == leech, "Rides its back");
        MicroSwimmer second = micro(helper, Kind.LEECHLING, new Vec3(3.0, 1.4, 3.5));
        helper.assertFalse(Leeches.latch(second, p), "At most one on you");
        helper.assertFalse(Leeches.shakes(leech, p, 0.05, false, false), "A slow swim doesn't shake it");
        helper.assertTrue(TidePool.data(p).growth() == growth, "Its step's floor holds: nothing to drain at the start of a step");
        helper.assertTrue(Leeches.shakes(leech, p, 0.3, true, false), "A dash shakes it off");
        helper.assertTrue(!leech.isLatched() && leech.isStunned(), "Shaken off, it is stunned: an easy meal");
        // An idle player is never latched onto.
        WaterPowers.setStillTicks(p, TidePoolLife.STILL_TICKS);
        helper.assertFalse(Leeches.mayLatch(p), "Never onto a player standing still for 30 seconds");
        done(helper, p);
    }

    @GameTest(template = "floor", batch = "tide_pool_life")
    public static void aSpineBreaksOnKelp(GameTestHelper helper) {
        pool(helper, 5);
        helper.setBlock(new BlockPos(2, 0, 1), Blocks.STONE);
        helper.setBlock(new BlockPos(2, 1, 1), Blocks.KELP_PLANT);
        helper.setBlock(new BlockPos(2, 2, 1), Blocks.KELP);
        ServerPlayer p = spawnling(helper, 2, new Vec3(1.5, 1.2, 1.5));
        MicroSwimmer spit = micro(helper, Kind.SPITFRY, new Vec3(5.5, 1.5, 4.5));
        float health = p.getHealth();
        SwimSpine spine = SwimSpine.fireAlong(spit, helper.absoluteVec(new Vec3(4.5, 1.5, 1.5)), new Vec3(-TidePoolLife.SPINE_SPEED, 0, 0));
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(spine.isRemoved(), "The spine is gone");
            helper.assertTrue(spine.getX() > helper.absoluteVec(new Vec3(2.0, 0, 0)).x, "It broke on the kelp, not past it");
            helper.assertTrue(p.getHealth() == health, "The Spawnling behind the kelp is unhurt");
            done(helper, p);
        });
    }

    @GameTest(template = "floor", batch = "tide_pool_life")
    public static void aZapStunsANeedlemaw(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper, 1, new Vec3(3.5, 1.2, 3.5));
        wear(p, "primordia:spark_gland");
        MicroSwimmer needle = micro(helper, Kind.HUNTER, new Vec3(4.3, 1.3, 3.5));
        float hp = needle.getHealth();
        WaterPowers.recharge(p);
        helper.assertTrue(WaterPowers.use(p, TidePoolLife.Power.SPARK.key), "The first key zaps");
        helper.assertTrue(needle.isStunned(), "The Needlemaw is stunned");
        helper.assertTrue(needle.getHealth() < hp, "And hurt");
        helper.assertFalse(WaterPowers.use(p, TidePoolLife.Power.SPARK.key), "Then it recharges");
        helper.assertTrue(WaterPowers.rechargeLeft(p, TidePoolLife.Power.SPARK) > 0, "Recharge running");
        helper.assertFalse(WaterPowers.use(p, TidePoolLife.Power.INK.key), "No ink sac, no cloud");
        done(helper, p);
    }

    @GameTest(template = "floor", batch = "tide_pool_life")
    public static void powersLeaveOtherSpawnlingsAloneWithoutPvp(GameTestHelper helper) {
        helper.assertFalse(dev.primordia.neoforge.PrimordiaConfig.creaturePvp(), "Creature fighting is off by default");
        pool(helper, 5);
        ServerPlayer a = spawnling(helper, 1, new Vec3(3.5, 1.2, 3.5));
        ServerPlayer b = spawnling(helper, 4, new Vec3(4.1, 1.2, 3.5));
        wear(a, "primordia:spark_gland", "primordia:ink_sac", "primordia:mouth_sucker");
        float hp = b.getHealth();
        WaterPowers.recharge(a);
        helper.assertTrue(WaterPowers.use(a, TidePoolLife.Power.SPARK.key), "The zap fires");
        helper.assertTrue(WaterPowers.use(a, TidePoolLife.Power.INK.key), "The ink fires");
        helper.assertFalse(WaterPowers.suckable(a, b), "A sucker won't take hold of another Spawnling");
        helper.runAfterDelay(45, () -> {
            helper.assertTrue(b.getHealth() == hp, "The other Spawnling is unhurt by zap and ink");
            helper.assertFalse(b.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN), "And not stunned");
            helper.assertFalse(b.isPassenger() || a.isPassenger(), "Nobody rides anybody");
            helper.getLevel().getServer().getPlayerList().remove(b);
            done(helper, a);
        });
    }

    @GameTest(template = "floor", batch = "tide_pool_life")
    public static void aSpinePassesThroughALandPlayer(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer keep = spawnling(helper, 2, new Vec3(5.5, 1.2, 5.5));
        ServerPlayer land = TestPlayers.mock(helper);
        land.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        land.moveTo(helper.absoluteVec(new Vec3(3.5, 1.0, 1.5)));
        helper.assertFalse(TidePool.isSpawnling(land), "A land-stage player");
        MicroSwimmer spit = micro(helper, Kind.SPITFRY, new Vec3(5.5, 1.5, 3.5));
        float hp = land.getHealth();
        SwimSpine spine = SwimSpine.fireAlong(spit, helper.absoluteVec(new Vec3(4.8, 1.5, 1.5)), new Vec3(-TidePoolLife.SPINE_SPEED, 0, 0));
        helper.runAfterDelay(12, () -> {
            helper.assertTrue(land.getHealth() == hp, "The land player feels nothing");
            helper.assertTrue(spine.getX() < land.getX(), "The spine flew on past them");
            helper.getLevel().getServer().getPlayerList().remove(land);
            done(helper, keep);
        });
    }

    // ---- part 2: Spore's full roster ---------------------------------------------------------------------------

    @GameTest(template = "floor", batch = "tide_pool_life")
    public static void aPopbladderBurstsIntoPlantBits(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper, 1, new Vec3(1.5, 1.2, 1.5));
        MicroSwimmer pop = micro(helper, Kind.POPBLADDER, new Vec3(4.5, 1.5, 4.5));
        var box = new net.minecraft.world.phys.AABB(helper.absolutePos(new BlockPos(3, 0, 3))).inflate(3);
        int before = helper.getLevel().getEntitiesOfClass(dev.primordia.neoforge.tidepool.DriftMorsel.class, box, m -> !m.isMeat()).size();
        pop.hurt(p.damageSources().playerAttack(p), 5);
        helper.assertTrue(pop.isDeadOrDying(), "One bite bursts it");
        int after = helper.getLevel().getEntitiesOfClass(dev.primordia.neoforge.tidepool.DriftMorsel.class, box, m -> !m.isMeat()).size();
        helper.assertTrue(after - before >= TidePoolLife.POP_MORSELS, "It bursts into plant bits (" + (after - before) + ")");
        done(helper, p);
    }

    @GameTest(template = "floor", batch = "tide_pool_life")
    public static void aPebbleshellCantBeHurtButFlies(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper, 0, new Vec3(1.5, 1.2, 3.5));
        MicroSwimmer pebble = micro(helper, Kind.PEBBLESHELL, new Vec3(2.2, 1.2, 3.5));
        float hp = pebble.getHealth();
        helper.assertFalse(pebble.hurt(p.damageSources().playerAttack(p), 10), "It can't be hurt");
        helper.assertTrue(pebble.getHealth() == hp && pebble.isFlying(), "A bite knocks it flying instead");
        helper.assertTrue(pebble.getDeltaMovement().x > 0, "Away from the Spawnling");
        done(helper, p);
    }

    @GameTest(template = "floor", batch = "tide_pool_life")
    public static void onlyALinkwormsLastSegmentCanBeBitten(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper, 3, new Vec3(1.5, 1.2, 1.5));
        var chain = MicroSwimmer.spawnLinkworm(helper.getLevel(), helper.absoluteVec(new Vec3(3.5, 1.5, 4.5)), 4);
        helper.runAfterDelay(2, () -> {
            MicroSwimmer head = chain.get(0), mid = chain.get(2), tail = chain.get(4);
            helper.assertFalse(head.hurt(p.damageSources().playerAttack(p), 2), "The head is guarded by its chain");
            helper.assertFalse(mid.hurt(p.damageSources().playerAttack(p), 2), "A middle segment can't be bitten");
            helper.assertTrue(tail.hurt(p.damageSources().playerAttack(p), 2), "The last segment can");
            done(helper, p);
        });
    }

    @GameTest(template = "floor", batch = "tide_pool_life")
    public static void aZapWakesASleepingLurkjaw(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper, 3, new Vec3(2.5, 1.2, 2.5));
        wear(p, "primordia:spark_gland");
        MicroSwimmer lurk = micro(helper, Kind.LURKJAW, new Vec3(5.5, 1.2, 5.5));
        lurk.sleepNow();
        helper.assertTrue(lurk.isAsleep(), "It dozes on its cycle");
        WaterPowers.recharge(p);
        WaterPowers.use(p, TidePoolLife.Power.SPARK.key);
        helper.assertFalse(lurk.isAsleep(), "The zap woke it");
        done(helper, p);
    }

    @GameTest(template = "floor", batch = "tide_pool_life")
    public static void aSeeplingSurvivesABiteAndLeaks(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper, 1, new Vec3(1.5, 1.2, 1.5));
        MicroSwimmer seep = micro(helper, Kind.SEEPLING, new Vec3(4.5, 1.5, 4.5));
        seep.hurt(p.damageSources().playerAttack(p), 50);
        helper.assertTrue(seep.isAlive() && seep.getHealth() >= 1, "It lives through any bite");
        helper.runAfterDelay(25, () -> {
            var box = seep.getBoundingBox().inflate(4);
            helper.assertTrue(!helper.getLevel().getEntitiesOfClass(dev.primordia.neoforge.tidepool.DriftMorsel.class, box, dev.primordia.neoforge.tidepool.DriftMorsel::isMeat).isEmpty(),
                    "It leaks meat as it goes");
            done(helper, p);
        });
    }
    /** Back spikes prick a Spawnling that bites a Shellmite from above (design review of PR 519). */
    @GameTest(template = "floor", batch = "tide_pool_life")
    public static void aShellmitesSpikesPrickABiteFromAbove(GameTestHelper helper) {
        pool(helper, 5);
        MicroSwimmer mite = micro(helper, Kind.SHELLMITE, new Vec3(3.5, 1.0, 3.5));
        mite.setNoAi(true);
        ServerPlayer p = spawnling(helper, 2, new Vec3(3.5, 2.6, 3.5));
        // (A fresh mock player is spawn-protected, so what follows a bite is tested, not the damage itself.)
        helper.assertTrue(mite.prick(p), "A bite from above is pricked");
        done(helper, p);
    }

    /** A bite from below a Shellmite is clean: it keeps its old price for anyone who learns it. */
    @GameTest(template = "floor", batch = "tide_pool_life")
    public static void aBiteFromBelowAShellmiteIsClean(GameTestHelper helper) {
        pool(helper, 5);
        MicroSwimmer mite = micro(helper, Kind.SHELLMITE, new Vec3(3.5, 2.2, 3.5));
        mite.setNoAi(true);
        ServerPlayer p = spawnling(helper, 2, new Vec3(3.5, 1.0, 3.5));
        helper.assertTrue(!mite.prick(p), "A bite from below is clean");
        done(helper, p);
    }

    // ---- brief O part 3: the Old One ---------------------------------------------------------------------------

    /** Water deep enough for the Old One's body. */
    private static void deepPool(GameTestHelper helper) {
        pool(helper, 5);
        for (int x = 1; x <= 5; x++) for (int z = 1; z <= 5; z++) helper.setBlock(new BlockPos(x, 3, z), Blocks.WATER);
    }

    private static void bite(ServerPlayer p, MicroSwimmer m, net.minecraft.world.phys.Vec3 at) {
        p.moveTo(at.x, at.y - p.getBbHeight() / 2, at.z);
        m.invulnerableTime = 0;
        m.hurt(p.damageSources().playerAttack(p), 3);
    }

    /** It ignores a step 3 Spawnling's bite and a land player's blow: only step 4 can pick the fight. */
    @GameTest(template = "floor", batch = "tide_pool_life")
    public static void theOldOneIgnoresAStep3SpawnlingAndALandPlayer(GameTestHelper helper) {
        deepPool(helper);
        ServerPlayer small = spawnling(helper, 3, new Vec3(1.5, 1.2, 1.5));
        ServerPlayer land = TestPlayers.mock(helper);
        land.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        land.moveTo(helper.absoluteVec(new Vec3(5.5, 1.2, 5.5)));
        MicroSwimmer old = dev.primordia.neoforge.tidepool.OldOne.spawn(helper.getLevel(), helper.absoluteVec(new Vec3(3.5, 1.2, 3.5)), null);
        float full = old.getHealth();
        old.boss().openForTest(0);
        bite(small, old, old.boss().spotAt(0));
        old.invulnerableTime = 0;
        old.hurt(land.damageSources().playerAttack(land), 6);
        helper.assertTrue(old.getHealth() == full, "Neither hurt it: " + old.getHealth());
        helper.assertTrue(old.boss().hurtBy().isEmpty(), "Neither counts as a fighter");
        helper.getLevel().getServer().getPlayerList().remove(land);
        done(helper, small);
    }

    /** Two step 4 Spawnlings who both bite its open spot are both paid when it dies. */
    @GameTest(template = "floor", batch = "tide_pool_life")
    public static void twoSpawnlingsWhoBeatTheOldOneAreBothPaid(GameTestHelper helper) {
        deepPool(helper);
        ServerPlayer a = spawnling(helper, 4, new Vec3(1.5, 1.2, 1.5));
        ServerPlayer b = spawnling(helper, 4, new Vec3(5.5, 1.2, 5.5));
        MicroSwimmer old = dev.primordia.neoforge.tidepool.OldOne.spawn(helper.getLevel(), helper.absoluteVec(new Vec3(3.5, 1.2, 3.5)), null);
        var boss = old.boss();
        // A bite on closed hide starts the fight but does no harm.
        float full = old.getHealth();
        bite(a, old, boss.spotAt(1).add(0, 3, 0));
        helper.assertTrue(boss.fighting() && old.getHealth() == full, "The first bite wakes it without harm");
        boss.openForTest(0);
        bite(a, old, boss.spotAt(0));
        bite(b, old, boss.spotAt(0));
        helper.assertTrue(boss.hurtBy().size() == 2, "Both bites on the open spot count: " + boss.hurtBy().size());
        helper.assertTrue(old.getMaxHealth() > dev.primordia.core.tidepool.OldOneRules.BASE_HEALTH, "Two fighters make it tougher");
        int dnaA = dev.primordia.neoforge.data.Evolution.get(a).dna(), dnaB = dev.primordia.neoforge.data.Evolution.get(b).dna();
        old.setHealth(0.5f);
        bite(b, old, boss.spotAt(0));
        helper.assertTrue(!old.isAlive(), "It dies");
        helper.assertTrue(dev.primordia.neoforge.data.Evolution.get(a).dna() >= dnaA + dev.primordia.core.tidepool.OldOneRules.DNA
                && dev.primordia.neoforge.data.Evolution.get(b).dna() >= dnaB + dev.primordia.core.tidepool.OldOneRules.DNA, "Both are paid alike");
        helper.getLevel().getServer().getPlayerList().remove(b);
        done(helper, a);
    }

    /** Its moves touch only fighters: a Spawnling beside the fight who never chose it is not swept (design review). */
    @GameTest(template = "floor", batch = "tide_pool_life")
    public static void theOldOnesSweepSparesANonFighter(GameTestHelper helper) {
        deepPool(helper);
        ServerPlayer fighter = spawnling(helper, 4, new Vec3(2.2, 1.2, 3.5));
        ServerPlayer bystander = spawnling(helper, 1, new Vec3(4.8, 1.2, 3.5));
        MicroSwimmer old = dev.primordia.neoforge.tidepool.OldOne.spawn(helper.getLevel(), helper.absoluteVec(new Vec3(3.5, 1.2, 3.5)), null);
        // Both at its own depth, inside the sweep's reach.
        double mid = old.getY() + old.getBbHeight() / 2;
        fighter.moveTo(old.getX() - 1.3, mid - fighter.getBbHeight() / 2, old.getZ());
        bystander.moveTo(old.getX() + 1.3, mid - bystander.getBbHeight() / 2, old.getZ());
        old.boss().joinForTest(fighter);
        old.boss().actForTest(dev.primordia.core.tidepool.OldOneRules.Move.SWEEP);
        var struck = old.boss().struckForTest();
        helper.assertTrue(struck.contains(fighter.getUUID()), "The fighter in the sweep is struck");
        helper.assertTrue(!struck.contains(bystander.getUUID()), "The bystander in the sweep is not");
        helper.getLevel().getServer().getPlayerList().remove(bystander);
        done(helper, fighter);
    }

    /** Beaten, it rests the pool of everyone paid, so friends with different pools can't farm it in turn (design review). */
    @GameTest(template = "floor", batch = "tide_pool_life")
    public static void beatingTheOldOneRestsEveryPaidPlayersPool(GameTestHelper helper) {
        deepPool(helper);
        ServerPlayer a = spawnling(helper, 4, new Vec3(1.5, 1.2, 1.5));
        ServerPlayer b = spawnling(helper, 4, new Vec3(5.5, 1.2, 5.5));
        var otherPool = net.minecraft.core.GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(new BlockPos(40, 1, 40)));
        TidePool.set(b, TidePool.data(b).withPool(java.util.Optional.of(otherPool)));
        String keyA = dev.primordia.neoforge.tidepool.OldOne.poolKey(TidePool.data(a).pool().orElseThrow());
        String keyB = dev.primordia.neoforge.tidepool.OldOne.poolKey(otherPool);
        helper.assertTrue(!keyA.equals(keyB), "Two different pools");
        MicroSwimmer old = dev.primordia.neoforge.tidepool.OldOne.spawn(helper.getLevel(), helper.absoluteVec(new Vec3(3.5, 1.2, 3.5)), keyA);
        var boss = old.boss();
        boss.openForTest(0);
        bite(a, old, boss.spotAt(0));
        bite(b, old, boss.spotAt(0));
        old.setHealth(0.5f);
        bite(b, old, boss.spotAt(0));
        helper.assertTrue(!old.isAlive(), "It dies");
        var data = dev.primordia.neoforge.tidepool.OldOne.Data.get(helper.getLevel().getServer());
        long today = dev.primordia.neoforge.clock.WorldClock.day(helper.getLevel().getServer());
        helper.assertTrue(!data.back(keyA, today) && !data.back(keyB, today), "Both pools rest");
        helper.getLevel().getServer().getPlayerList().remove(b);
        done(helper, a);
    }
}
