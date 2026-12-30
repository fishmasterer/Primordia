package dev.primordia.neoforge.test;

import dev.primordia.core.tidepool.FeedingSpots;
import dev.primordia.core.tidepool.MicroSwimmers;
import dev.primordia.core.tidepool.MicroSwimmers.Kind;
import dev.primordia.core.tidepool.TidePoolRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.debug.PoolScenes;
import dev.primordia.neoforge.tidepool.DriftMorsel;
import dev.primordia.neoforge.tidepool.FeedingSpot;
import dev.primordia.neoforge.tidepool.MicroSwimmer;
import dev.primordia.neoforge.tidepool.TidePool;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The life of the sea in a real world: the kinds by growth step, the Stingbell's sting, the Gulper, feeding spots. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class SeaLifeGameTests {
    private SeaLifeGameTests() {}

    private static final BlockPos NEST = new BlockPos(0, 1, 0);

    /** Water from (1,1,1) to (size,2,size) with a Nest at the corner. */
    private static void pool(GameTestHelper helper, int size) {
        for (int x = 0; x <= size + 1; x++) for (int y = 1; y < 4; y++) for (int z = 0; z <= size + 1; z++)
            helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int x = 1; x <= size; x++) for (int y = 1; y <= 2; y++) for (int z = 1; z <= size; z++)
            helper.setBlock(new BlockPos(x, y, z), Blocks.WATER);
        helper.setBlock(NEST, Primordia.NEST.get());
    }

    /** Clears a big pool again: water left past the arena would flood the arenas of later tests. */
    private static void drain(GameTestHelper helper, int size) {
        for (int x = 0; x <= size + 1; x++) for (int y = 1; y < 4; y++) for (int z = 0; z <= size + 1; z++)
            helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
    }

    /** Kelp at 1, 1 on a stone of its own: the pool has no bed, and kelp over water breaks a few ticks on. */
    private static void kelp(GameTestHelper helper) {
        helper.setBlock(new BlockPos(1, 0, 1), Blocks.STONE);
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.KELP_PLANT);
        helper.setBlock(new BlockPos(1, 2, 1), Blocks.KELP);
    }

    private static ServerPlayer spawnling(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.moveTo(helper.absoluteVec(new Vec3(0.5, 2, 0.5)));
        helper.assertTrue(TidePool.startInSea(p, helper.absolutePos(NEST)), "Sea start by a pool");
        return p;
    }

    /** Takes the mock Spawnling out of the world, so it doesn't keep other batches' micro-swimmers alive. */
    private static void done(GameTestHelper helper, ServerPlayer p) {
        helper.getLevel().getServer().getPlayerList().remove(p);
        helper.succeed();
    }

    private static void grow(ServerPlayer p, int step) {
        TidePool.set(p, TidePool.data(p).withGrowth(TidePoolRules.growthFor(step)));
    }

    private static MicroSwimmer micro(GameTestHelper helper, Kind kind, Vec3 at) {
        MicroSwimmer m = MicroSwimmer.create(helper.getLevel(), helper.absoluteVec(at), kind);
        helper.getLevel().addFreshEntity(m);
        return m;
    }

    @GameTest(template = "floor", batch = "sea_life")
    public static void everyKindHasItsSizeAndStats(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper);
        for (Kind k : Kind.values()) {
            MicroSwimmer m = micro(helper, k, new Vec3(3.5, 1.5, 3.5));
            helper.assertTrue(m.kind() == k, "Kind kept: " + m.kind() + " for " + k);
            helper.assertTrue(Math.abs(m.getBbHeight() - k.height) < k.height * 0.5, k + " is about its size: " + m.getBbHeight());
            helper.assertTrue(m.getMaxHealth() == k.health, k + " health " + m.getMaxHealth());
            var tag = new net.minecraft.nbt.CompoundTag();
            m.addAdditionalSaveData(tag);
            helper.assertTrue(MicroSwimmers.kindNamed(tag.getString("kind")) == k, "Saves its kind");
            m.discard();
        }
        done(helper, p);
    }

    @GameTest(template = "floor", batch = "sea_life")
    public static void theGulperHuntsEvenAFullGrownSpawnling(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper);
        grow(p, TidePoolRules.STEPS);
        MicroSwimmer gulper = micro(helper, Kind.GULPER, new Vec3(3.5, 1.5, 3.5));
        helper.assertTrue(gulper.getBbHeight() > p.getBbHeight(), "Bigger than a full-grown Spawnling: " + gulper.getBbHeight() + " vs " + p.getBbHeight());
        gulper.setTarget(p);
        helper.assertTrue(gulper.getTarget() == p, "May target a full-grown Spawnling");
        MicroSwimmer needle = micro(helper, Kind.HUNTER, new Vec3(2.5, 1.5, 2.5));
        float hp = p.getHealth();
        needle.doHurtTarget(p);
        helper.assertTrue(p.getHealth() == hp, "A Needlemaw can't bite a grown Spawnling");
        done(helper, p);
    }

    @GameTest(template = "floor", batch = "sea_life")
    public static void aStingbellStingsWhatTouchesIt(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper);
        MicroSwimmer bell = micro(helper, Kind.STINGBELL, new Vec3(3.5, 1.5, 3.5));
        MicroSwimmer fry = micro(helper, Kind.GRAZER, new Vec3(3.5, 1.5, 3.5));
        fry.setNoAi(true);
        // Keep the fry inside the bell, wherever its pulse takes it.
        helper.onEachTick(() -> fry.moveTo(bell.getX(), bell.getY() + 0.05, bell.getZ()));
        helper.runAfterDelay(25, () -> {
            helper.assertTrue(fry.getHealth() < fry.getMaxHealth(), "Stung: " + fry.getHealth() + " of " + fry.getMaxHealth());
            helper.assertTrue(bell.getTarget() == null, "A bell never chases");
            done(helper, p);
        });
    }

    @GameTest(template = "floor", batch = "sea_life")
    public static void shellmitesLeaveLotsOfMeat(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper);
        wear(p, "primordia:mouth_fangs"); // fangs crack the shell, so the bite lands in full
        MicroSwimmer mite = micro(helper, Kind.SHELLMITE, new Vec3(3.5, 1.5, 3.5));
        mite.setHealth(0.5f);
        mite.hurt(p.damageSources().playerAttack(p), 1);
        helper.assertTrue(!mite.isAlive(), "The Spawnling's bite killed it");
        int meat = helper.getLevel().getEntitiesOfClass(DriftMorsel.class, mite.getBoundingBox().inflate(2), DriftMorsel::isMeat).size();
        helper.assertTrue(meat == TidePoolRules.killBits(Kind.SHELLMITE.meat), "Meat bits: " + meat);
        // A kill no Spawnling made leaves a single scrap.
        MicroSwimmer other = micro(helper, Kind.SHELLMITE, new Vec3(2.5, 1.5, 4.5));
        int before = helper.getLevel().getEntitiesOfClass(DriftMorsel.class, other.getBoundingBox().inflate(6), DriftMorsel::isMeat).size();
        other.kill();
        int after = helper.getLevel().getEntitiesOfClass(DriftMorsel.class, other.getBoundingBox().inflate(6), DriftMorsel::isMeat).size();
        helper.assertTrue(after - before == 1, "Scavenged scrap: " + (after - before));
        done(helper, p);
    }

    @GameTest(template = "floor", batch = "sea_life")
    public static void fiveBitesAreASizeUpThatHeals(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper);
        int dna = dev.primordia.neoforge.data.Evolution.get(p).lifetimeDna();
        p.setHealth(2);
        double small = p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.SCALE);
        for (int i = 0; i < 4; i++) dev.primordia.neoforge.tidepool.DriftFood.eat(p, i % 2 == 0);
        helper.assertTrue(p.getHealth() == 6, "Half a heart a bite: " + p.getHealth());
        helper.assertTrue(p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.SCALE) == small, "Four bites: no bigger yet");
        dev.primordia.neoforge.tidepool.DriftFood.eat(p, true);
        helper.assertTrue(p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.SCALE) > small, "The fifth makes it bigger");
        int paid = dev.primordia.neoforge.data.Evolution.get(p).lifetimeDna() - dna;
        helper.assertTrue(paid == TidePoolRules.SIZE_DNA, "A size-up pays: " + paid);
        done(helper, p);
    }

    @GameTest(template = "floor", batch = "sea_life")
    public static void drivingAHunterOffPaysLikeAKillButOnce(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper);
        wear(p, "primordia:spikes_back", "primordia:mouth_fangs");
        MicroSwimmer needle = micro(helper, Kind.HUNTER, new Vec3(3.5, 1.5, 3.5));
        MicroSwimmer fry = micro(helper, Kind.GRAZER, new Vec3(2.5, 1.5, 3.5));
        int dna = dev.primordia.neoforge.data.Evolution.get(p).lifetimeDna();
        needle.drivenOff(p);
        needle.drivenOff(p);
        int paid = dev.primordia.neoforge.data.Evolution.get(p).lifetimeDna() - dna;
        helper.assertTrue(paid == Kind.HUNTER.dna, "Its DNA, once: " + paid);
        int bits = helper.getLevel().getEntitiesOfClass(DriftMorsel.class, needle.getBoundingBox().inflate(3), DriftMorsel::isMeat).size();
        helper.assertTrue(bits == TidePoolRules.killBits(Kind.HUNTER.meat), "And its food, once: " + bits);
        helper.assertTrue(needle.isAlive() && needle.isScared() && fry.isScared(), "It flees, and the small ones scatter");
        needle.setHealth(0.5f);
        needle.hurt(p.damageSources().playerAttack(p), 5);
        helper.assertTrue(!needle.isAlive() && dev.primordia.neoforge.data.Evolution.get(p).lifetimeDna() - dna == paid, "Killed after, its DNA isn't paid again");
        done(helper, p);
    }

    @GameTest(template = "floor", batch = "sea_life")
    public static void foodNearTheMouthIsPulledIn(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper);
        p.moveTo(helper.absoluteVec(new Vec3(3.5, 1.5, 3.5)));
        wear(p, "primordia:mouth_grazer");
        DriftMorsel plant = dev.primordia.neoforge.tidepool.DriftFood.spawn(helper.getLevel(), p.position().add(0.85, 0.05, 0), false);
        DriftMorsel meat = dev.primordia.neoforge.tidepool.DriftFood.spawn(helper.getLevel(), p.position().add(-0.85, 0.05, 0), true);
        plant.setDeltaMovement(Vec3.ZERO);
        meat.setDeltaMovement(Vec3.ZERO);
        dev.primordia.neoforge.tidepool.DriftFood.eatNearby(p);
        helper.assertTrue(plant.isAlive() && plant.getDeltaMovement().x < -0.02, "A plant bit comes to a grazer: " + plant.getDeltaMovement());
        helper.assertTrue(meat.getDeltaMovement().x < 0.02, "Meat it can't eat stays: " + meat.getDeltaMovement());
        done(helper, p);
    }

    @GameTest(template = "floor", batch = "sea_life_glow")
    public static void aGlowingMorselWaitsAndIsWorthThreeBites(GameTestHelper helper) {
        pool(helper, 9);
        ServerPlayer p = spawnling(helper);
        p.moveTo(helper.absoluteVec(new Vec3(5.5, 1.5, 5.5)));
        dev.primordia.neoforge.tidepool.GlowMorsels.tick(p);
        helper.assertTrue(dev.primordia.neoforge.tidepool.GlowMorsels.now(p) == null, "None for a Spawnling that has eaten nothing");
        wear(p, "primordia:mouth_grazer");
        p.setHealth(1);
        var food = TidePool.data(p).food();
        dev.primordia.neoforge.tidepool.DriftFood.eatGlow(p, p.position());
        helper.assertTrue(TidePool.data(p).growth() == 3 * TidePoolRules.PLANT_GROWTH && p.getHealth() == 4, "Three bites: " + TidePool.data(p).growth() + ", " + p.getHealth());
        helper.assertTrue(TidePool.data(p).food().equals(food), "It says nothing about the diet");
        drain(helper, 9);
        done(helper, p);
    }

    @GameTest(template = "floor", batch = "sea_life_weeds")
    public static void shakenWeedsLetGoOnce(GameTestHelper helper) {
        pool(helper, 9);
        ServerPlayer p = spawnling(helper);
        var at = helper.absolutePos(new net.minecraft.core.BlockPos(5, 1, 5));
        p.moveTo(at.getX() + 0.5, at.getY() + 0.3, at.getZ() + 0.5);
        helper.getLevel().setBlock(at, net.minecraft.world.level.block.Blocks.SEAGRASS.defaultBlockState(), 2);
        p.setKnownMovement(new Vec3(0.12, 0, 0));
        dev.primordia.neoforge.tidepool.DriftFood.brush(p);
        int slow = helper.getLevel().getEntitiesOfClass(DriftMorsel.class, p.getBoundingBox().inflate(2)).size();
        p.setSprinting(true);
        dev.primordia.neoforge.tidepool.DriftFood.brush(p);
        dev.primordia.neoforge.tidepool.DriftFood.brush(p);
        int bits = helper.getLevel().getEntitiesOfClass(DriftMorsel.class, p.getBoundingBox().inflate(2)).size();
        helper.assertTrue(slow == 0 && bits == dev.primordia.core.tidepool.PoolJoy.WEED_BITS, "Only at speed, and once: " + slow + ", " + bits);
        drain(helper, 9);
        done(helper, p);
    }

    @GameTest(template = "floor", batch = "sea_life")
    public static void openWaterWithoutPlantsStillFeeds(GameTestHelper helper) {
        pool(helper, 9);
        ServerPlayer p = spawnling(helper);
        p.moveTo(helper.absoluteVec(new Vec3(5.5, 1.5, 5.5)));
        for (int i = 0; i < 20; i++) dev.primordia.neoforge.tidepool.DriftFood.shed(p);
        int bits = helper.getLevel().getEntitiesOfClass(DriftMorsel.class, p.getBoundingBox().inflate(10), m -> !m.isMeat()).size();
        helper.assertTrue(bits >= FeedingSpots.OPEN_WATER_MIN, "Plankton keeps a few plant bits in reach: " + bits);
        drain(helper, 9);
        done(helper, p);
    }

    /** Swaps the mock Spawnling's body for its own plus these parts. */
    private static void wear(ServerPlayer p, String... ids) {
        var body = dev.primordia.neoforge.form.Forms.get(p).genome().orElseThrow();
        var parts = new java.util.ArrayList<>(body.parts());
        for (String id : ids) {
            if (id.startsWith("primordia:mouth_")) parts.removeIf(x -> x.partId().startsWith("primordia:mouth_"));
            parts.add(new dev.primordia.core.genome.PartPlacement(id, 0.5, 0, dev.primordia.core.anim.Vec3.ZERO, 1.0, false));
        }
        p.setData(Primordia.FORM, dev.primordia.neoforge.form.Forms.get(p).withBody(java.util.Optional.of(body.withParts(parts))));
    }

    @GameTest(template = "floor", batch = "sea_life")
    public static void theGulperChokesOnSpines(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper);
        grow(p, 4);
        wear(p, "primordia:spikes_back");
        MicroSwimmer gulper = micro(helper, Kind.GULPER, new Vec3(3.5, 1.5, 3.5));
        dev.primordia.neoforge.tidepool.SeaDefence.prick(p, gulper);
        helper.assertTrue(gulper.isChoking() && gulper.getTarget() == null, "Choking and let go");
        gulper.invulnerableTime = 0;
        float before = gulper.getHealth();
        gulper.hurt(helper.getLevel().damageSources().magic(), 2);
        helper.assertTrue(Math.abs(before - gulper.getHealth() - 4) < 0.01f, "Double damage while choking: " + (before - gulper.getHealth()));
        helper.assertFalse(gulper.doHurtTarget(p), "Can't bite while choking");
        MicroSwimmer needle = micro(helper, Kind.HUNTER, new Vec3(2.5, 1.5, 2.5));
        dev.primordia.neoforge.tidepool.SeaDefence.prick(p, needle);
        helper.assertFalse(needle.isChoking(), "Only the Gulper chokes");
        done(helper, p);
    }

    @GameTest(template = "floor", batch = "sea_life")
    public static void aDorsalFinLooksAStepBigger(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper);
        grow(p, 1);
        helper.assertTrue(TidePool.seenStep(p) == 1 && Kind.HUNTER.chases(1, TidePool.seenStep(p)), "Plain step 1 is still hunted");
        wear(p, "primordia:fin_dorsal");
        helper.assertTrue(TidePool.seenStep(p) == 2, "Seen as step 2: " + TidePool.seenStep(p));
        MicroSwimmer needle = micro(helper, Kind.HUNTER, new Vec3(2.5, 1.5, 2.5));
        helper.assertFalse(needle.doHurtTarget(p), "A Needlemaw won't bite a finned step 1");
        done(helper, p);
    }

    @GameTest(template = "floor", batch = "sea_life")
    public static void aFilterMouthHeldStillFeeds(GameTestHelper helper) {
        pool(helper, 9);
        ServerPlayer p = spawnling(helper);
        p.moveTo(helper.absoluteVec(new Vec3(5.5, 1.5, 5.5)));
        wear(p, "primordia:mouth_filter");
        int g0 = TidePool.data(p).growth();
        dev.primordia.neoforge.tidepool.DriftFood.filter(p); // first look: where it is
        for (int i = 0; i < dev.primordia.core.tidepool.SwimParts.FILTER_PER_PLANT; i++) dev.primordia.neoforge.tidepool.DriftFood.filter(p);
        var d = TidePool.data(p);
        helper.assertTrue(d.growth() - g0 == dev.primordia.core.tidepool.SwimParts.FILTER_PER_PLANT, "Filtered growth: " + (d.growth() - g0));
        helper.assertTrue(d.food().plant() == 1, "One plant logged: " + d.food());
        // Moving on, it stops.
        p.moveTo(helper.absoluteVec(new Vec3(2.5, 1.5, 2.5)));
        dev.primordia.neoforge.tidepool.DriftFood.filter(p);
        helper.assertTrue(TidePool.data(p).growth() == d.growth(), "No filtering on the move");
        dev.primordia.neoforge.tidepool.DriftFood.forget(p.getUUID());
        drain(helper, 9);
        done(helper, p);
    }

    @GameTest(template = "floor", batch = "sea_life")
    public static void aBittenGlimmerfryDartsAway(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper);
        p.moveTo(helper.absoluteVec(new Vec3(2.5, 1.5, 2.5)));
        MicroSwimmer fry = micro(helper, Kind.GRAZER, new Vec3(3.5, 1.5, 2.5));
        fry.setNoAi(true);
        fry.hurt(helper.getLevel().damageSources().thorns(p), 0.5f);
        // The dart replaces the hit's knockback with its own speed, straight away from the biter.
        helper.assertTrue(fry.isAlive() && fry.getDeltaMovement().x > 0 && Math.abs(fry.getDeltaMovement().length() - dev.primordia.core.tidepool.SwimHunting.DART) < 0.01,
                "Darts away from the biter: " + fry.getDeltaMovement());
        MicroSwimmer shell = micro(helper, Kind.SHELLMITE, new Vec3(1.5, 1.5, 1.5));
        shell.setNoAi(true);
        shell.hurt(helper.getLevel().damageSources().thorns(p), 0.5f);
        helper.assertTrue(Math.abs(shell.getDeltaMovement().length() - dev.primordia.core.tidepool.SwimHunting.DART) > 0.02, "A Shellmite only takes the knockback: " + shell.getDeltaMovement());
        done(helper, p);
    }

    @GameTest(template = "floor", batch = "sea_life")
    public static void theKelpcoilHuntsOnlyInTheWeeds(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper);
        grow(p, 4);
        kelp(helper);
        MicroSwimmer coil = micro(helper, Kind.KELPCOIL, new Vec3(1.5, 1.5, 2.5));
        MicroSwimmer needle = micro(helper, Kind.HUNTER, new Vec3(1.5, 1.5, 3.5));
        p.moveTo(helper.absoluteVec(new Vec3(1.5, 1.2, 1.5)));
        helper.assertTrue(dev.primordia.neoforge.tidepool.SeaDefence.inCover(p), "In the kelp");
        helper.assertTrue(coil.sees(p), "The Kelpcoil sees into the weeds");
        p.moveTo(helper.absoluteVec(new Vec3(4.5, 1.5, 4.5)));
        helper.assertFalse(coil.sees(p), "Out of the weeds, it lets go");
        helper.assertTrue(needle.sees(p), "A Needlemaw still sees you in open water");
        // Others flee it, as they flee the Gulper, and it carries what it is in its design.
        helper.assertTrue(coil.getMaxHealth() == Kind.KELPCOIL.health, "Kelpcoil health: " + coil.getMaxHealth());
        done(helper, p);
    }

    @GameTest(template = "floor", batch = "sea_life")
    public static void backSpikesPrickABiter(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper);
        var body = dev.primordia.neoforge.form.Forms.get(p).genome().orElseThrow();
        var parts = new java.util.ArrayList<>(body.parts());
        // Spikes by the tail guard the Spawnling's back: it faces south (+z), so a biter to the north meets them.
        parts.add(new dev.primordia.core.genome.PartPlacement("primordia:spikes_back", 0.05, 0, dev.primordia.core.anim.Vec3.ZERO, 1.0, false));
        p.setData(Primordia.FORM, dev.primordia.neoforge.form.Forms.get(p).withBody(java.util.Optional.of(body.withParts(parts))));
        p.moveTo(helper.absoluteVec(new Vec3(2.5, 1.5, 3.5)), 0, 0);
        MicroSwimmer ahead = micro(helper, Kind.HUNTER, new Vec3(2.5, 1.5, 4.8));
        dev.primordia.neoforge.tidepool.SeaDefence.prick(p, ahead);
        helper.assertTrue(ahead.getHealth() == ahead.getMaxHealth() && !ahead.isWary(), "Tail spikes don't guard the front");
        MicroSwimmer needle = micro(helper, Kind.HUNTER, new Vec3(2.5, 1.5, 2.2));
        // (A fresh mock player is spawn-protected, so the bite itself is skipped: what follows a bite is tested.)
        dev.primordia.neoforge.tidepool.SeaDefence.prick(p, needle);
        helper.assertTrue(needle.getHealth() < needle.getMaxHealth(), "Pricked: " + needle.getHealth());
        helper.assertTrue(needle.isWary() && needle.getTarget() == null, "Backs off");
        done(helper, p);
    }

    @GameTest(template = "floor", batch = "sea_life")
    public static void kelpHidesASpawnling(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper);
        kelp(helper);
        p.moveTo(helper.absoluteVec(new Vec3(1.5, 1.2, 1.5)));
        helper.assertTrue(dev.primordia.neoforge.tidepool.SeaDefence.inCover(p), "In the kelp");
        MicroSwimmer needle = micro(helper, Kind.HUNTER, new Vec3(4.5, 1.5, 4.5));
        needle.setNoAi(true);
        needle.setTarget(p);
        helper.runAfterDelay(25, () -> {
            helper.assertTrue(needle.getTarget() == null, "Lost sight of the hidden Spawnling");
            done(helper, p);
        });
    }

    // Its own batch: the guard and spot reach past this test's arena.
    @GameTest(template = "floor", batch = "sea_life_guard")
    public static void aBloomIsGuarded(GameTestHelper helper) {
        int size = 44;
        pool(helper, size);
        ServerPlayer p = spawnling(helper);
        grow(p, 1);
        p.moveTo(helper.absoluteVec(new Vec3(size / 2.0, 1.5, size / 2.0)));
        Vec3 c = null;
        for (int i = 0; i < 40 && (c == null || FeedingSpot.kind(p) != dev.primordia.core.tidepool.FeedingSpots.Kind.BLOOM); i++) {
            FeedingSpot.clear(p);
            FeedingSpot.tick(p);
            c = FeedingSpot.centre(p);
        }
        helper.assertTrue(c != null && FeedingSpot.kind(p) == dev.primordia.core.tidepool.FeedingSpots.Kind.BLOOM, "A bloom was placed");
        Vec3 at = c;
        int guards = helper.getLevel().getEntitiesOfClass(MicroSwimmer.class, net.minecraft.world.phys.AABB.ofSize(at, 8, 8, 8), m -> m.kind() == Kind.HUNTER).size();
        helper.assertTrue(guards >= 1, "A Needlemaw guards the bloom");
        helper.getLevel().getEntitiesOfClass(MicroSwimmer.class, new net.minecraft.world.phys.AABB(helper.absolutePos(BlockPos.ZERO)).inflate(size + 8)).forEach(MicroSwimmer::discard);
            drain(helper, size);
            done(helper, p);
    }

    // Its own batch: the spot is placed up to 20 blocks away, past this test's arena.
    @GameTest(template = "floor", batch = "sea_life_spot")
    public static void aFeedingSpotAppearsAndHoldsFood(GameTestHelper helper) {
        int size = 44;
        pool(helper, size);
        ServerPlayer p = spawnling(helper);
        p.moveTo(helper.absoluteVec(new Vec3(size / 2.0, 1.5, size / 2.0)));
        FeedingSpot.clear(p);
        for (int i = 0; i < 20; i++) FeedingSpot.tick(p);
        {
            Vec3 c = FeedingSpot.centre(p);
            helper.assertTrue(c != null, "A spot was placed");
            double d = c.distanceTo(p.position());
            int step = TidePool.data(p).step();
            helper.assertTrue(d >= FeedingSpots.minDistance(step) - 1.5 && d <= FeedingSpots.maxDistance(step) + 1.5, "A short swim away: " + d);
            int food = helper.getLevel().getEntitiesOfClass(DriftMorsel.class, net.minecraft.world.phys.AABB.ofSize(c, 5, 5, 5)).size();
            helper.assertTrue(food >= 3, "Food gathers at the spot: " + food);
            helper.getLevel().getEntitiesOfClass(MicroSwimmer.class, new net.minecraft.world.phys.AABB(helper.absolutePos(BlockPos.ZERO)).inflate(size + 8)).forEach(MicroSwimmer::discard);
            drain(helper, size);
            done(helper, p);
        }
    }

    /** A mock player's own click: an uncharged swing, as a player who clicks fast makes. */
    private static void click(ServerPlayer p, MicroSwimmer m) {
        m.invulnerableTime = 0;
        p.attack(m);
    }

    @GameTest(template = "floor", batch = "sea_life")
    public static void aHatchlingsBiteLandsInFull(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper);
        p.moveTo(helper.absoluteVec(new Vec3(2.5, 1.5, 2.5)));
        MicroSwimmer needle = micro(helper, Kind.HUNTER, new Vec3(3.5, 1.5, 2.5));
        needle.setNoAi(true);
        click(p, needle);
        helper.assertTrue(Math.abs(needle.getMaxHealth() - needle.getHealth() - TidePoolRules.bite(0)) < 0.01f, "A bare bite is its size: " + needle.getHealth());
        grow(p, 4);
        needle.setHealth(needle.getMaxHealth());
        click(p, needle);
        helper.assertTrue(Math.abs(needle.getMaxHealth() - needle.getHealth() - TidePoolRules.bite(4)) < 0.01f, "And grows with it: " + needle.getHealth());
        // A weapon in hand adds nothing to it, and thorns are not a bite.
        grow(p, 0);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD));
        needle.setHealth(needle.getMaxHealth());
        needle.invulnerableTime = 0;
        needle.hurt(p.damageSources().playerAttack(p), 8);
        helper.assertTrue(Math.abs(needle.getMaxHealth() - needle.getHealth() - TidePoolRules.bite(0)) < 0.01f, "Capped with a sword: " + needle.getHealth());
        done(helper, p);
    }

    @GameTest(template = "floor", batch = "sea_life")
    public static void aBittenSwimmerFlinchesButAnApexDoesNot(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper);
        grow(p, 4);
        p.moveTo(helper.absoluteVec(new Vec3(2.5, 1.5, 2.5)));
        MicroSwimmer jaw = micro(helper, Kind.LURKJAW, new Vec3(3.5, 1.5, 2.5)), gulper = micro(helper, Kind.GULPER, new Vec3(2.5, 1.5, 4.0));
        jaw.setNoAi(true);
        gulper.setNoAi(true);
        jaw.hurt(p.damageSources().thorns(p), 1);
        helper.assertFalse(jaw.isFlinching(), "Thorns are not a bite");
        click(p, jaw);
        click(p, gulper);
        helper.assertTrue(jaw.isFlinching() && !jaw.doHurtTarget(p), "Bitten, it can't bite back");
        helper.assertFalse(gulper.isFlinching(), "The Gulper doesn't care");
        helper.runAfterDelay(dev.primordia.core.tidepool.SwimHunting.FLINCH_TICKS + 2, () -> {
            helper.assertFalse(jaw.isFlinching(), "Over after half a second");
            done(helper, p);
        });
    }

    @GameTest(template = "floor", batch = "sea_life")
    public static void swimmersAreEasyToAimAtButNotMatesOrTheOldOne(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper);
        MicroSwimmer fry = micro(helper, Kind.GRAZER, new Vec3(3.5, 1.5, 3.5));
        helper.assertTrue(Math.abs(fry.getPickRadius() - dev.primordia.core.tidepool.SwimHunting.AIM) < 1e-4f, "A wider target: " + fry.getPickRadius());
        MicroSwimmer mate = MicroSwimmer.createMate(helper.getLevel(), helper.absoluteVec(new Vec3(2.5, 1.5, 3.5)),
                dev.primordia.neoforge.form.Forms.get(p).genome().orElseThrow(), p);
        helper.assertTrue(mate.getPickRadius() == 0 && MicroSwimmer.create(helper.getLevel(), p.position(), Kind.OLD_ONE).getPickRadius() == 0, "Not a mate or the Old One");
        helper.assertTrue(Math.abs(p.entityInteractionRange() - 2) < 1e-6, "Bites from 2 blocks: " + p.entityInteractionRange());
        done(helper, p);
    }

    @GameTest(template = "floor", batch = "sea_life", timeoutTicks = 300)
    public static void onlyOneSwimmerChasesAHatchling(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = TestPlayers.survival(helper); // hunters give up on a mock player, who says it is in creative
        p.moveTo(helper.absoluteVec(new Vec3(0.5, 2, 0.5)));
        helper.assertTrue(TidePool.startInSea(p, helper.absolutePos(NEST)), "Sea start by a pool");
        p.moveTo(helper.absoluteVec(new Vec3(3.5, 1.5, 3.5)));
        java.util.List<MicroSwimmer> pack = new java.util.ArrayList<>();
        for (int i = 0; i < 4; i++) pack.add(micro(helper, i % 2 == 0 ? Kind.HUNTER : Kind.DRIFTJAW, new Vec3(1.5 + i, 1.5, 1.5)));
        int[] most = {0};
        long[] letGo = {-1};
        helper.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            most[0] = Math.max(most[0], (int) pack.stream().filter(m -> m.getTarget() == p).count());
            if (letGo[0] >= 0 && helper.getTick() - letGo[0] < dev.primordia.core.tidepool.SwimHunting.REST_TICKS - 2)
                helper.assertTrue(pack.stream().noneMatch(m -> m.getTarget() == p), "Nothing new for 6 seconds");
        });
        helper.runAfterDelay(80, () -> {
            helper.assertTrue(most[0] == 1, "One chaser, no more: " + most[0]);
            MicroSwimmer chaser = pack.stream().filter(m -> m.getTarget() == p).findFirst().orElse(null);
            helper.assertTrue(chaser != null, "Still chased");
            chaser.kill();
            letGo[0] = helper.getTick();
        });
        helper.runAfterDelay(260, () -> {
            helper.assertTrue(most[0] == 1, "Still one at a time: " + most[0]);
            pack.forEach(MicroSwimmer::discard);
            done(helper, p);
        });
    }

    @GameTest(template = "floor", batch = "sea_life")
    public static void swimmingIntoPreyBitesIt(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper);
        p.moveTo(helper.absoluteVec(new Vec3(2.5, 1.5, 2.5)), 0, 0); // it looks along +z
        MicroSwimmer needle = micro(helper, Kind.HUNTER, new Vec3(2.5, 1.4, 2.8));
        needle.setNoAi(true);
        helper.assertTrue(dev.primordia.neoforge.tidepool.MouthFirst.tick(p) == null, "Drifting into it is no bite");
        p.setSprinting(true);
        helper.assertTrue(dev.primordia.neoforge.tidepool.MouthFirst.tick(p) == needle, "Sprinting into it is");
        float strike = TidePoolRules.bite(0) * dev.primordia.core.tidepool.SwimHunting.STRIKE;
        helper.assertTrue(Math.abs(needle.getMaxHealth() - needle.getHealth() - strike) < 0.01f, "And it is a strike: " + needle.getHealth());
        helper.assertTrue(needle.isFlinching() && p.isSprinting(), "It flinches, and the charge goes on");
        needle.invulnerableTime = 0;
        helper.assertTrue(dev.primordia.neoforge.tidepool.MouthFirst.tick(p) == null, "Not twice at once");
        helper.runAfterDelay(dev.primordia.core.tidepool.SwimHunting.MOUTH_TICKS + 1, () -> {
            p.moveTo(helper.absoluteVec(new Vec3(2.5, 1.5, 2.5)), 180, 0);
            p.setSprinting(true);
            needle.moveTo(helper.absoluteVec(new Vec3(2.5, 1.4, 2.8)));
            helper.assertTrue(dev.primordia.neoforge.tidepool.MouthFirst.tick(p) == null, "Not with its tail");
            needle.discard();
            p.setYRot(0);
            MicroSwimmer mate = MicroSwimmer.createMate(helper.getLevel(), helper.absoluteVec(new Vec3(2.5, 1.4, 2.8)),
                    dev.primordia.neoforge.form.Forms.get(p).genome().orElseThrow(), p);
            helper.getLevel().addFreshEntity(mate);
            helper.assertTrue(dev.primordia.neoforge.tidepool.MouthFirst.tick(p) == null, "Never a mate");
            mate.discard();
            done(helper, p);
        });
    }

    @GameTest(template = "floor", batch = "sea_life")
    public static void outgrownHuntersFleeOnAStepUp(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper);
        p.moveTo(helper.absoluteVec(new Vec3(1.5, 1.5, 1.5)));
        grow(p, 1);
        TidePool.set(p, TidePool.data(p).withGrowth(TidePoolRules.growthFor(2) - 1));
        MicroSwimmer needle = micro(helper, Kind.HUNTER, new Vec3(2.5, 1.5, 2.5)), ring = micro(helper, Kind.RINGFIN, new Vec3(3.5, 1.5, 1.5));
        double before = needle.distanceTo(p);
        dev.primordia.neoforge.tidepool.DriftFood.growBy(p, 2, false);
        helper.assertTrue(TidePool.data(p).step() == 2, "Grown to step 2");
        helper.assertTrue(needle.isScared() && needle.isWary() && needle.getTarget() == null, "The Needlemaw is outgrown");
        helper.assertFalse(ring.isScared(), "The Ringfin isn't yet");
        helper.runAfterDelay(15, () -> {
            helper.assertTrue(needle.distanceTo(p) > before + 0.8, "It swims off: " + before + " to " + needle.distanceTo(p));
            done(helper, p);
        });
    }

    @GameTest(template = "floor", batch = "sea_life")
    public static void aGrowthStepOffersOneOfTwoParts(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper);
        java.util.function.Predicate<String> has = id -> dev.primordia.neoforge.data.Evolution.get(p).unlockedParts().contains(id);
        String fangs = "primordia:mouth_fangs", spikes = "primordia:spikes_back", jet = dev.primordia.core.tidepool.SwimParts.JET, quills = "primordia:detail_quills";
        dev.primordia.neoforge.tidepool.DriftFood.growBy(p, TidePoolRules.growthFor(2), false); // two steps at once
        helper.assertTrue(dev.primordia.neoforge.tidepool.PartOffers.open(p) == 1 && !has.test(fangs) && !has.test(spikes), "Step 1's choice is open first");
        // Saved while open.
        var ops = net.minecraft.nbt.NbtOps.INSTANCE;
        var codec = dev.primordia.neoforge.tidepool.SpawnlingData.CODEC;
        helper.assertTrue(codec.parse(ops, codec.encodeStart(ops, TidePool.data(p)).getOrThrow()).getOrThrow().offers() == TidePool.data(p).offers(), "Open choices are saved");
        helper.assertTrue(dev.primordia.neoforge.tidepool.WaterPowers.use(p, dev.primordia.neoforge.tidepool.PartOffers.FIRST_KEY + 1), "The fourth key picks the second part");
        helper.assertTrue(has.test(spikes) && !has.test(fangs) && dev.primordia.neoforge.tidepool.PartOffers.open(p) == 2, "Spikes, and on to step 2's choice");
        // With one of the two already found, the other is simply given.
        dev.primordia.neoforge.data.Evolution.set(p, dev.primordia.neoforge.data.Evolution.get(p).unlock(dev.primordia.core.tidepool.SwimParts.BARB));
        dev.primordia.neoforge.tidepool.DriftFood.growBy(p, TidePoolRules.growthFor(3) - TidePoolRules.growthFor(2), false);
        helper.assertTrue(dev.primordia.neoforge.tidepool.WaterPowers.use(p, dev.primordia.neoforge.tidepool.PartOffers.FIRST_KEY), "The third key picks the first part");
        helper.assertTrue(has.test(jet) && !has.test(quills), "A jet fin");
        helper.assertTrue(has.test(dev.primordia.core.tidepool.SwimParts.SPARK) && dev.primordia.neoforge.tidepool.PartOffers.open(p) == 0, "The spark gland was given, nothing is open");
        helper.assertFalse(dev.primordia.neoforge.tidepool.WaterPowers.use(p, dev.primordia.neoforge.tidepool.PartOffers.FIRST_KEY), "No choice, no part");
        done(helper, p);
    }

    @GameTest(template = "floor", batch = "sea_life")
    public static void aKillByYourSpikesIsYours(GameTestHelper helper) {
        pool(helper, 5);
        ServerPlayer p = spawnling(helper);
        wear(p, "primordia:spikes_back");
        p.moveTo(helper.absoluteVec(new Vec3(2.5, 1.5, 3.5)), 0, 0);
        MicroSwimmer needle = micro(helper, Kind.HUNTER, new Vec3(2.5, 1.8, 3.5));
        needle.setNoAi(true);
        int dna = dev.primordia.neoforge.data.Evolution.get(p).dna(), growth = TidePool.data(p).growth();
        dev.primordia.neoforge.tidepool.SeaDefence.prick(p, needle);
        helper.assertTrue(Math.abs(needle.getMaxHealth() - needle.getHealth() - dev.primordia.core.tidepool.SwimDefence.THORNS_PER_PART) < 0.01f, "Pricked for 3: " + needle.getHealth());
        needle.setHealth(1);
        needle.invulnerableTime = 0;
        dev.primordia.neoforge.tidepool.SeaDefence.prick(p, needle);
        helper.assertTrue(!needle.isAlive(), "The spikes kill it");
        helper.assertTrue(dev.primordia.neoforge.data.Evolution.get(p).dna() == dna + Kind.HUNTER.dna, "Hunt DNA: " + (dev.primordia.neoforge.data.Evolution.get(p).dna() - dna));
        helper.assertTrue(TidePool.data(p).growth() == growth + TidePoolRules.PART_KILL_GROWTH, "And growth: " + (TidePool.data(p).growth() - growth));
        // A bite pays DNA only: its meat is what feeds you.
        MicroSwimmer fry = micro(helper, Kind.GRAZER, new Vec3(3.5, 1.5, 3.5));
        growth = TidePool.data(p).growth();
        fry.setHealth(0.5f);
        click(p, fry);
        helper.assertTrue(!fry.isAlive() && TidePool.data(p).growth() == growth, "No growth for a bite's kill");
        done(helper, p);
    }

    /** The scenes of the Spawnling's film ({@code -Pshots=joy}): room to swim, everything there and in reach, and a creature on land after them. */
    @GameTest(template = "floor", batch = "sea_life_scenes", timeoutTicks = 200)
    public static void theFilmsScenesStand(GameTestHelper helper) {
        var level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        p.teleportTo(level, PoolScenes.AT.getX(), PoolScenes.AT.getY() + 3, PoolScenes.AT.getZ(), 0, 0);
        PoolScenes.dig(level);
        helper.assertTrue(TidePool.startInSea(p, PoolScenes.AT), "A pool to start in");
        var all = new net.minecraft.world.phys.AABB(PoolScenes.AT).inflate(48);
        for (var scene : PoolScenes.Reward.values()) {
            PoolScenes.set(p, scene);
            helper.assertTrue(level.noCollision(p, p.getBoundingBox()) && level.getFluidState(p.blockPosition()).is(net.minecraft.tags.FluidTags.WATER), scene + ": stuck at " + p.position());
            var goals = new java.util.ArrayList<net.minecraft.world.entity.Entity>(level.getEntitiesOfClass(DriftMorsel.class, all));
            goals.addAll(level.getEntitiesOfClass(MicroSwimmer.class, all));
            int want = switch (scene) { case BITES -> 11; case SCHOOL -> 6; case HUNTER -> 5; default -> 1; };
            helper.assertTrue(goals.size() == want, scene + ": " + goals.size() + " things there");
            for (var e : goals) {
                Vec3 way = e.position().subtract(p.position());
                helper.assertTrue(way.z > 0 && p.hasLineOfSight(e), scene + ": nothing seen of " + e);
                for (int i = 0; i <= 10; i++) helper.assertTrue(level.noCollision(p, p.getBoundingBox().move(way.scale(i / 10.0))), scene + ": something stands before " + e);
            }
        }
        PoolScenes.empty(p);
        BlockPos feet = helper.absolutePos(new BlockPos(3, 1, 3));
        helper.assertTrue(PoolScenes.smallCreature(p, feet), "A creature");
        helper.assertTrue(!TidePool.isSpawnling(p) && p.blockPosition().closerThan(feet, 2), "On land where it was put: " + p.position());
        dev.primordia.neoforge.entity.NestBlock.hatch(p); // as the Creatures pictures do
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(!TidePool.isSpawnling(p) && p.blockPosition().closerThan(feet, 2), "Still one, and still there: " + p.position());
            for (BlockPos b : BlockPos.betweenClosed(feet.offset(-9, 0, -14), feet.offset(9, 1, 6))) if (level.getBlockState(b).getBlock() instanceof net.minecraft.world.level.block.BushBlock) level.setBlock(b, Blocks.AIR.defaultBlockState(), 2);
            for (BlockPos b : BlockPos.betweenClosed(PoolScenes.AT.offset(-30, -10, -30), PoolScenes.AT.offset(30, 0, 30))) level.setBlock(b, Blocks.AIR.defaultBlockState(), 2);
            done(helper, p);
        });
    }
}
