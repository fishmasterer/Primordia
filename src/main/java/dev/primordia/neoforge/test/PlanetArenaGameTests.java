package dev.primordia.neoforge.test;

import dev.primordia.core.companion.ArenaRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.companion.WaterAndAir;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.progress.StageGoals.Rank;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.progress.PlanetArenas;
import dev.primordia.neoforge.test.BossStuckGameTests.Arena;
import dev.primordia.neoforge.voyage.PlanetLife;
import dev.primordia.neoforge.voyage.Planets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Selke's tide pool and Loft's shelf in the sky ({@code PlanetArenas}), and Undertow and Highwing fighting in them. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class PlanetArenaGameTests {
    private PlanetArenaGameTests() {}

    private static final int R = ArenaRules.RADIUS;

    private static Arena arena(GameTestHelper helper, PlanetArenas.Kind kind) {
        Arena a = Arena.make(helper);
        PlanetLife.forTestsBuild(a.level(), a.mid(), kind);
        return a;
    }

    /** The planet's own apex at this spot, with health to spare, bound to the ring. It doesn't walk. */
    private static CreatureEntity apex(Arena a, ResourceLocation design, double x, double y, double z) {
        CreatureEntity c = BossBrainGameTests.boss(a, Rank.APEX);
        c.setGenome(ApexDesigns.load(a.level(), design));
        c.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        c.setHealth(1000);
        c.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        c.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        c.bossUnstick().ring().set(a.mid(), R);
        c.moveTo(Vec3.atBottomCenterOf(a.mid()).add(x, y, z));
        return c;
    }

    private static double x(Arena a, LivingEntity e) { return e.getX() - a.mid().getX() - 0.5; }

    private static double y(Arena a, LivingEntity e) { return e.getY() - a.mid().getY(); }

    private static double flat(Arena a, LivingEntity e) { return Math.hypot(x(a, e), e.getZ() - a.mid().getZ() - 0.5); }

    private static boolean water(Arena a, int x, int y, int z) { return a.level().getBlockState(a.at(x, y, z)).is(Blocks.WATER); }

    private static boolean solid(Arena a, int x, int y, int z) { return a.level().getBlockState(a.at(x, y, z)).isCollisionShapeFullBlock(a.level(), a.at(x, y, z)); }

    // ---- the home world's reef ------------------------------------------------------------------------------

    /** A patch of open sea, 10 deep, with the reef built in it. */
    private static Arena reef(GameTestHelper helper, Runnable before) {
        Arena a = Arena.make(helper);
        a.fill(-23, -10, -23, 23, -1, 23, Blocks.WATER);
        before.run();
        BlockPos middle = dev.primordia.neoforge.progress.Arenas.forTestsReef(a.level(), a.mid(), a.mid().getY() - 1);
        helper.assertTrue(middle.equals(a.mid()), "Its middle is the first free block over the water: " + middle.subtract(a.mid()));
        return a;
    }

    /** Four deep inside, a ring of coral and bone up to the surface with four gaps, and four sandbars; what somebody built there stays. */
    @GameTest(template = "floor", batch = "reefBuilt", timeoutTicks = 200)
    public static void theEldersReefStandsInTheSea(GameTestHelper helper) {
        BlockPos chest = helper.absolutePos(BlockPos.ZERO).above(80).offset(1, -10, -6);
        Arena a = reef(helper, () -> helper.getLevel().setBlock(chest, Blocks.CHEST.defaultBlockState(), 2));
        int bars = 0, ring = 0;
        for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
            double d = Math.hypot(x, z);
            if (d > R + 0.5 || x == 1 && z == -6) continue;
            String at = " at " + x + " " + z;
            boolean bar = ArenaRules.reefBar(x, z), wall = d > R - 1 && Math.abs(x) > 2 && Math.abs(z) > 2;
            helper.assertTrue(solid(a, x, -1 - ArenaRules.REEF_DEEP, z), "A floor" + at);
            for (int down = 1; down <= ArenaRules.REEF_DEEP; down++) {
                BlockPos p = a.at(x, -down, z);
                helper.assertTrue(bar || wall ? solid(a, x, -down, z) : a.level().getFluidState(p).isSource() && a.level().getBlockState(p).getCollisionShape(a.level(), p).max(net.minecraft.core.Direction.Axis.Y) < 1, "Reef or water" + at + ", " + down + " down");
            }
            helper.assertTrue(a.level().getBlockState(a.at(x, 0, z)).isAir(), "Nothing stands over the water" + at);
            if (bar) bars++;
            if (wall) ring++;
        }
        helper.assertTrue(bars == 4 * 9 && ring > 40, "Four sandbars and a ring: " + bars + ", " + ring);
        helper.assertTrue(solid(a, R + 1, -1 - ArenaRules.REEF_DEEP - ArenaRules.REEF_FALL, 0) && water(a, R + 1, -ArenaRules.REEF_DEEP - 1, 0), "Its side falls away outside");
        helper.assertTrue(a.level().getBlockState(chest).is(Blocks.CHEST) && water(a, 1, -5, -6), "A sunken chest and its column are as they were");
        var found = dev.primordia.neoforge.progress.Goals.lair(a.level(), a.mid().getX() + 8, a.mid().getZ() - 4);
        helper.assertTrue(Math.hypot(found.centre().getX() - a.mid().getX(), found.centre().getZ() - a.mid().getZ()) <= 4 && found.ring() == R, "It is found again, not built twice: " + found);
        a.level().removeBlock(chest, false);
        a.done();
    }

    /** It keeps to the water, and uses each of its own moves and its surge on a swimmer. */
    @GameTest(template = "floor", batch = "reefFight", timeoutTicks = 1500)
    public static void theElderFightsInTheWater(GameTestHelper helper) {
        Arena a = reef(helper, () -> {});
        CreatureEntity boss = apex(a, ApexDesigns.REEF, 0, -3, 0);
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 20), 0, -8);
        foe.setNoGravity(true);
        java.util.Set<Kind> made = java.util.EnumSet.noneOf(Kind.class);
        int[] dry = {0};
        helper.onEachTick(() -> {
            foe.moveTo(boss.getX(), a.mid().getY() - 2, boss.getZ() + (boss.getZ() > a.mid().getZ() ? -8 : 8)); // out of its bite
            foe.setHealth(foe.getMaxHealth());
            if (helper.getTick() % 20 == 5) BossBrainGameTests.hit(boss, foe, 5);
            if (boss.combatPhase() == Phase.RECOVERY) made.add(boss.combatKind()); // the bubbles are out at once
            if (helper.getTick() > 20 && !boss.isInWater()) dry[0]++;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(made.containsAll(java.util.List.of(Kind.RIPTIDE, Kind.CROWN_DIVE, Kind.TIDE_RING, Kind.CHARGE)), "So far " + made + ", " + a.where(boss));
            if (dry[0] > 40) helper.fail("Out of the water for " + dry[0] + " ticks");
            a.done(boss, foe);
        });
    }

    /** It goes down after whoever is deep, as no land animal does, and a companion that can swim goes down after it. */
    @GameTest(template = "floor", batch = "reefDive", timeoutTicks = 900)
    public static void theElderAndASwimmerGoUnder(GameTestHelper helper) {
        Arena a = Arena.make(helper);
        a.fill(-23, -10, -23, 23, -1, 23, Blocks.WATER);
        CreatureEntity boss = apex(a, ApexDesigns.REEF, 0, -1, 0);
        boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.3);
        var p = a.player(0, 0, 20);
        CreatureEntity foe = BossBrainGameTests.ally(a, p, 0, 10), swimmer = BossBrainGameTests.ally(a, p, 6, 0);
        foe.setNoGravity(true);
        swimmer.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("crawler").apply(java.util.UUID.randomUUID()));
        helper.assertTrue(swimmer.has(dev.primordia.core.companion.Abilities.SWIM), "The swimmer has no swim part");
        swimmer.setNoAi(false);
        swimmer.setInvulnerable(true); // its new body has little health, and one ring of the Elder's knocks it out for good
        swimmer.moveTo(swimmer.getX(), swimmer.getY() - 1, swimmer.getZ());
        double top = a.mid().getY();
        helper.onEachTick(() -> {
            foe.moveTo(a.mid().getX() + 0.5, top - 9, a.mid().getZ() + 10.5);
            foe.setHealth(foe.getMaxHealth());
            swimmer.setTarget(boss);
            if (helper.getTick() % 20 == 5) BossBrainGameTests.hit(boss, foe, 5);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(boss.dives() && boss.getY() < top - 5, "The Elder is still up: " + (boss.getY() - top) + ", " + a.where(boss));
            helper.assertTrue(swimmer.dives() && swimmer.getY() < top - 3.5, "The swimmer is still up: " + swimmer.dives() + ", " + (swimmer.getY() - top));
            a.done(boss, foe, swimmer);
        });
    }

    /** A sandbar in the way of its surge leaves it aground and spent. */
    @GameTest(template = "floor", batch = "reefBar", timeoutTicks = 300)
    public static void aSandbarBeachesTheElder(GameTestHelper helper) {
        surge(helper, reef(helper, () -> {}), ApexDesigns.REEF, -1, 4, 13, 4, 10.6);
    }

    /** Beached once, it neither surges nor dives at whoever stands on a sandbar, and draws them off it with its riptide, until it has struck someone. */
    @GameTest(template = "floor", batch = "reefWary", timeoutTicks = 900)
    public static void theElderIsNotBeachedTwiceRunning(GameTestHelper helper) {
        Arena a = reef(helper, () -> {});
        CreatureEntity boss = apex(a, ApexDesigns.REEF, -1, -2, 4);
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 20), 8, 4);
        foe.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        boolean[] beached = {false};
        int[] again = {0}, bubbles = {0};
        Kind[] was = {null};
        helper.onEachTick(() -> {
            foe.setHealth(foe.getMaxHealth());
            foe.moveTo(a.mid().getX() + 8.5, a.mid().getY(), a.mid().getZ() + 4.5);
            if (helper.getTick() == 20) boss.chargeForTest(foe);
            if (!beached[0]) {
                if (helper.getTick() == 10) BossBrainGameTests.hit(boss, foe, 5);
                if (helper.getTick() > 20 && boss.combatKind() == Kind.CHARGE && boss.combatPhase() == Phase.RECOVERY) beached[0] = true;
                return;
            }
            boss.spendMoves(Kind.TIDE_RING); // its rings reach a sandbar, and a blow that lands would end its caution
            if (boss.combatPhase() == Phase.NONE) boss.moveTo(a.mid().getX() - 0.5, a.mid().getY() - 1.5, a.mid().getZ() + 4.5); // off the bar, out of its bite
            if (helper.getTick() % 30 == 0) BossBrainGameTests.hit(boss, foe, 5);
            Kind now = boss.combatPhase() == Phase.TELL ? boss.combatKind() : null;
            if (now != was[0]) {
                if (now == Kind.CHARGE) again[0]++;
                if (now == Kind.RIPTIDE) bubbles[0]++;
                if (now == Kind.CROWN_DIVE) again[0]++;
            }
            was[0] = now;
        });
        helper.succeedWhen(() -> {
            if (again[0] > 0) helper.fail("It surged or dived at them again");
            helper.assertTrue(beached[0] && bubbles[0] > 0 && helper.getTick() > 500, "Beached " + beached[0] + ", riptides " + bubbles[0] + ", " + a.where(boss));
            a.done(boss, foe);
        });
    }

    /** Only somebody who can stay under water is sent to the sea, and only somebody who can leave it ashore. */
    @GameTest(template = "floor", batch = "reefMap", timeoutTicks = 100)
    public static void lairMapsSuitTheBody(GameTestHelper helper) {
        var lung = new dev.primordia.core.dwell.Elements.Body(dev.primordia.core.dwell.Dwelling.LAND, java.util.Set.of());
        var gill = new dev.primordia.core.dwell.Elements.Body(dev.primordia.core.dwell.Dwelling.WATER, java.util.Set.of());
        var deep = new dev.primordia.core.dwell.Elements.Body(dev.primordia.core.dwell.Dwelling.UNDERGROUND, java.util.Set.of());
        for (var l : ApexDesigns.Lair.values()) {
            boolean sea = l == ApexDesigns.Lair.REEF, dark = l == ApexDesigns.Lair.CAVES;
            helper.assertTrue(l.open(lung) == !sea && l.open(gill) == sea && l.open(deep) == !sea, "Who can go to " + l.where);
            helper.assertTrue(l.suits(deep) == dark, "Somebody born underground is sent to the caves first: " + l.where);
        }
        var biomes = helper.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
        helper.assertTrue(ApexDesigns.Lair.of(biomes.getHolderOrThrow(net.minecraft.world.level.biome.Biomes.WARM_OCEAN)) == ApexDesigns.Lair.REEF
                && ApexDesigns.Lair.of(biomes.getHolderOrThrow(net.minecraft.world.level.biome.Biomes.FROZEN_OCEAN)) == null, "In the open sea, away from the ice");
        helper.assertTrue(ApexDesigns.Lair.of(biomes.getHolderOrThrow(net.minecraft.world.level.biome.Biomes.LUSH_CAVES)) == ApexDesigns.Lair.CAVES, "And in the caves");
        for (var taiga : java.util.List.of(net.minecraft.world.level.biome.Biomes.TAIGA, net.minecraft.world.level.biome.Biomes.SNOWY_TAIGA, net.minecraft.world.level.biome.Biomes.OLD_GROWTH_PINE_TAIGA, net.minecraft.world.level.biome.Biomes.OLD_GROWTH_SPRUCE_TAIGA))
            helper.assertTrue(ApexDesigns.Lair.of(biomes.getHolderOrThrow(taiga)) == ApexDesigns.Lair.FOREST, "Taigas share the forest's: " + taiga.location());
        for (var ice : java.util.List.of(net.minecraft.world.level.biome.Biomes.ICE_SPIKES, net.minecraft.world.level.biome.Biomes.SNOWY_PLAINS, net.minecraft.world.level.biome.Biomes.GROVE))
            helper.assertTrue(ApexDesigns.Lair.of(biomes.getHolderOrThrow(ice)) == ApexDesigns.Lair.SNOWY, "And open snow the mountains': " + ice.location());
        helper.assertTrue(ApexDesigns.Lair.of(biomes.getHolderOrThrow(net.minecraft.world.level.biome.Biomes.BEACH)) == ApexDesigns.Lair.COAST
                && ApexDesigns.Lair.of(biomes.getHolderOrThrow(net.minecraft.world.level.biome.Biomes.WINDSWEPT_HILLS)) == ApexDesigns.Lair.HILLS, "The coast and the hills have their own");
        helper.succeed();
    }

    // ---- Selke ----------------------------------------------------------------------------------------------

    @GameTest(template = "floor", batch = "poolBuilt", timeoutTicks = 200)
    public static void selkesWaymarkStandsInATidePool(GameTestHelper helper) {
        Arena a = Arena.make(helper);
        a.fill(0, 0, 11, 0, 2, 11, Blocks.OAK_PLANKS);
        a.level().setBlock(a.at(3, -3, 12), Blocks.CHEST.defaultBlockState(), 2); // buried in the shore
        PlanetLife.forTestsBuild(a.level(), a.mid(), PlanetArenas.Kind.POOL);
        int bars = 0;
        for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
            double d = Math.hypot(x, z);
            if (d > R || x == 3 && z == 12) continue;
            int depth = ArenaRules.depth(x, z);
            String at = " at " + x + " " + z;
            for (int down = 1; down <= 4; down++)
                helper.assertTrue(down <= depth ? water(a, x, -down, z) : solid(a, x, -down, z), depth + " deep over solid ground" + at + ", not at " + down);
            if (d > 0 && d < 9 && depth == 0) bars++;
            helper.assertTrue(d <= 9 || depth == 0, "Dry shore" + at);
            helper.assertTrue(d > 5 || depth == 3 || d == 0 || ArenaRules.sandbar(x, z), "Deep in the middle" + at);
        }
        helper.assertTrue(bars == 4 * 9, "Four sandbars three blocks square: " + bars);
        helper.assertTrue(a.level().getBlockState(a.at(0, 2, 11)).is(Blocks.OAK_PLANKS) && a.level().getBlockState(a.at(0, 0, 11)).is(Blocks.OAK_PLANKS)
                && a.level().getBlockState(a.at(3, -3, 12)).is(Blocks.CHEST), "What somebody built on the shore still stands, and what they buried");
        helper.assertTrue(PlanetArenas.stands(a.level(), a.mid(), PlanetArenas.Kind.POOL), "And it is known for a pool");
        a.level().setBlock(a.at(3, -3, 12), Blocks.AIR.defaultBlockState(), 2);
        a.done();
    }

    @GameTest(template = "floor", batch = "poolLeaks", timeoutTicks = 200)
    public static void aPoolThatWouldLeakIsLeftDry(GameTestHelper helper) {
        Arena a = Arena.make(helper);
        a.fill(7, -1, 0, 7, -1, 0, Blocks.OAK_FENCE);
        PlanetLife.forTestsBuild(a.level(), a.mid(), PlanetArenas.Kind.POOL);
        for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) helper.assertFalse(water(a, x, -1, z), "No water at " + x + " " + z);
        helper.assertTrue(solid(a, 4, -1, 4) && a.level().getBlockState(a.at(7, -1, 0)).is(Blocks.OAK_FENCE), "The dry floor, round what somebody built");
        a.done();
    }

    /** A Waymark found before these arenas has a plain floor, which is what a repair looks at. */
    @GameTest(template = "floor", batch = "planetOld", timeoutTicks = 200)
    public static void waymarksAlreadyFoundKeepTheirFloor(GameTestHelper helper) {
        Arena a = arena(helper, PlanetArenas.Kind.PLAIN);
        helper.assertFalse(PlanetArenas.stands(a.level(), a.mid(), PlanetArenas.Kind.POOL) || PlanetArenas.stands(a.level(), a.mid(), PlanetArenas.Kind.SHELF), "A plain floor is neither");
        var p = a.player(3, 0, 0);
        for (String planet : new String[]{"selke", "loft"}) {
            String id = Planets.all().keySet().stream().filter(k -> k.endsWith(planet)).findFirst().orElseThrow();
            a.level().setBlock(a.mid(), Blocks.AIR.defaultBlockState(), 2);
            PlanetLife.forTestsRepair(p, a.level(), id, a.mid());
            helper.assertFalse(water(a, 3, -1, 0) || !a.level().getBlockState(a.at(5, 3, 6)).isAir(), "Put back on its plain floor on " + planet);
            PlanetLife.forTestsForget(p.server, p.getUUID(), id);
        }
        a.done();
    }

    private static void surge(GameTestHelper helper, double fromX, double z, double foeX, double least, double most) {
        surge(helper, arena(helper, PlanetArenas.Kind.POOL), ApexDesigns.SELKE, fromX, z, foeX, least, most);
    }

    private static void surge(GameTestHelper helper, Arena a, ResourceLocation design, double fromX, double z, double foeX, double least, double most) {
        CreatureEntity boss = apex(a, design, fromX, -2, z);
        boss.goalSelector.removeAllGoals(g -> g instanceof dev.primordia.neoforge.wild.spawn.WaterLifeGoal); // or now and then it swims off to the bottom before it is sent
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 20), foeX, z);
        int[] rest = {0};
        boolean[] off = {false};
        helper.runAfterDelay(20, () -> { // afloat by now, or where it was put: the Elder swims at any depth, doesn't bob up and may sink a little
            helper.assertTrue(y(a, boss) >= -2.5 && y(a, boss) < 0.5, "Setup: afloat, " + a.where(boss));
            boss.moveTo(a.mid().getX() + 0.5 + fromX, a.mid().getY() - 0.6, a.mid().getZ() + 0.5 + z);
            boss.chargeForTest(foe);
        });
        helper.onEachTick(() -> {
            if (boss.combatKind() != Kind.CHARGE) return;
            off[0] |= boss.combatPhase() == Phase.STRIKE;
            if (boss.combatPhase() == Phase.RECOVERY) rest[0]++;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(off[0] && rest[0] > 0 && boss.combatPhase() == Phase.NONE, "Not over yet: " + a.where(boss));
            if (rest[0] < WaterAndAir.LANDED_REST_TICKS - 1 || x(a, boss) < least || x(a, boss) > most)
                helper.fail("It rested " + rest[0] + " at " + a.where(boss) + ", x " + x(a, boss));
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "poolBar", timeoutTicks = 300)
    public static void aSandbarBeachesUndertow(GameTestHelper helper) { surge(helper, -2, 3, 12, 2.5, 7.6); }

    /** Out of the deep, over the step into the shallows, and on as far as the shore. */
    @GameTest(template = "floor", batch = "poolShore", timeoutTicks = 300)
    public static void aSurgeRunsOnToTheShore(GameTestHelper helper) { surge(helper, 3, -1, 13, 7, 11.5); }

    @GameTest(template = "floor", batch = "poolWader", timeoutTicks = 300)
    public static void aWaderIsInUndertowsReach(GameTestHelper helper) {
        Arena a = arena(helper, PlanetArenas.Kind.POOL);
        CreatureEntity boss = apex(a, ApexDesigns.SELKE, 0, -2, 3);
        CreatureEntity wader = BossBrainGameTests.ally(a, a.player(0, 0, 20), 0, -8);
        wader.moveTo(wader.position().add(0, -1, 0));
        BossBrainGameTests.hit(boss, wader, 5);
        helper.onEachTick(() -> {
            if (helper.getTick() > 5) helper.assertTrue(wader.isInWater() && !boss.closedHide().closedTo(wader), "Shut out at " + helper.getTick() + ", " + a.where(boss));
        });
        helper.runAfterDelay(150, () -> a.done(boss, wader));
    }

    @GameTest(template = "floor", batch = "poolPack", timeoutTicks = 500)
    public static void onlySwimmersGoIntoThePool(GameTestHelper helper) {
        Arena a = arena(helper, PlanetArenas.Kind.POOL);
        CreatureEntity boss = apex(a, ApexDesigns.SELKE, 0, -1, 0); // too far out to bite from the shore or a sandbar
        boss.setNoAi(true);
        var owner = a.player(0, 0, 12);
        CreatureEntity walker = BossBrainGameTests.ally(a, owner, 1, 11), swimmer = BossBrainGameTests.ally(a, owner, -1, 11);
        var body = GenomeEdits.addPart(swimmer.genome().orElseThrow(), PartDataLoader.INSTANCE.get("primordia:fin_tail").orElseThrow());
        swimmer.setGenome(body);
        for (var c : new CreatureEntity[]{walker, swimmer}) {
            c.setNoAi(false);
            c.packFight().placeForTest(dev.primordia.core.companion.PackPlaces.Place.FLANK);
        }
        int[] wet = {0}, swam = {0};
        helper.onEachTick(() -> {
            for (var c : new CreatureEntity[]{walker, swimmer}) c.setTarget(boss);
            if (swimmer.isInWater()) swam[0]++;
            if (helper.getTick() >= 200 && walker.isInWater()) wet[0]++; // by now it is where it means to be
        });
        helper.runAfterDelay(400, () -> {
            helper.assertTrue(boss.isInWater(), "Setup: the boss is in the pool");
            helper.assertTrue(wet[0] < 20, "It kept its feet dry, but for " + wet[0] + " ticks: " + a.where(walker) + ", swimmer " + a.where(swimmer) + ", boss " + a.where(boss));
            helper.assertTrue(flat(a, walker) < 11, "And came as near as it could: " + a.where(walker));
            helper.assertTrue(swam[0] > 20 && swimmer.isWithinMeleeAttackRange(boss), "The one with a tail fin went in for " + swam[0] + " ticks, right up to it: " + a.where(swimmer));
            a.done(boss, walker, swimmer);
        });
    }

    // ---- Loft -----------------------------------------------------------------------------------------------

    /** The island ends just past the ring to the east; everywhere else it goes on. */
    private static Arena island(GameTestHelper helper) {
        Arena a = Arena.make(helper);
        // Down to the test world's grass, 80 below: the ledge leaves out a column whose top block somebody made, and other tests build down there.
        a.fill(15, -80, -30, 30, -1, 30, Blocks.AIR);
        a.fill(15, -81, -30, 30, -81, 30, Blocks.GRASS_BLOCK);
        a.fill(-34, -8, -12, -25, -1, 12, Blocks.AIR); // the far side too, where the shelf must build nothing
        PlanetLife.forTestsBuild(a.level(), a.mid(), PlanetArenas.Kind.SHELF);
        return a;
    }

    @GameTest(template = "floor", batch = "shelfBuilt", timeoutTicks = 200)
    public static void loftsShelfHasArchesAndACatchLedge(GameTestHelper helper) {
        Arena a = island(helper);
        int legs = 0, open = 0;
        for (int x = -12; x <= 12; x++) for (int z = -12; z <= 12; z++) {
            var arch = ArenaRules.arch(x, z);
            if (arch == ArenaRules.Arch.NONE) continue;
            boolean leg = arch == ArenaRules.Arch.LEG;
            for (int y = 0; y <= 3; y++) helper.assertTrue(solid(a, x, y, z) == (leg || y == 3), "An arch at " + x + " " + y + " " + z);
            if (leg) legs++;
            else open++;
        }
        helper.assertTrue(legs == 4 * 8 && open == 4 * 8, "Four arches: " + legs + ", " + open);
        helper.assertTrue(solid(a, 15, -2, 1) && solid(a, 16, -3, 1) && solid(a, 17, -4, 1) && solid(a, 18, -4, 1) && solid(a, 24, -4, 1) && !solid(a, 24, -3, 1)
                && solid(a, 25, -2, 1) && !solid(a, 27, -4, 1), "A stair down to a wide ledge with a rim");
        int elsewhere = 0;
        for (int x = -24; x <= 14; x++) for (int z = -24; z <= 24; z++) if (Math.hypot(x, z) > R + 1 && !solid(a, x, -1, z)) elsewhere++;
        for (BlockPos p : BlockPos.betweenClosed(a.at(-34, -8, -12), a.at(-25, -1, 12))) if (!a.level().getBlockState(p).isAir()) elsewhere++;
        helper.assertTrue(elsewhere == 0, "Nothing where the island goes on: " + elsewhere);
        CreatureEntity apex = apex(a, ApexDesigns.LOFT, 0, 0, 3), hidden = BossBrainGameTests.ally(a, a.player(0, 0, 12), 2.5, 9);
        apex.moveTo(Vec3.atBottomCenterOf(a.at(2, 0, 2)));
        helper.assertFalse(apex.hasLineOfSight(hidden), "An arch's leg hides whoever is behind it");
        a.done(apex, hidden);
    }

    @GameTest(template = "floor", batch = "shelfThrown", timeoutTicks = 300)
    public static void aThrownFighterLandsOnTheLedge(GameTestHelper helper) {
        Arena a = island(helper);
        CreatureEntity thrown = BossBrainGameTests.ally(a, a.player(18, -3, -3), 13, 3);
        thrown.setNoAi(false);
        thrown.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        thrown.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0);
        thrown.getAttribute(Attributes.GRAVITY).setBaseValue(0.08 * 0.6); // Loft's
        helper.runAfterDelay(5, () -> thrown.knockback(StageGoals.CHARGE_KNOCKBACK, -1, 0));
        double[] out = {0};
        helper.onEachTick(() -> {
            out[0] = Math.max(out[0], x(a, thrown));
            helper.assertTrue(y(a, thrown) > -3.5, "Past the ledge and gone: " + a.where(thrown));
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(helper.getTick() > 8 && thrown.onGround() && x(a, thrown) > 14.5 && y(a, thrown) < -0.5, "Not on the ledge: " + a.where(thrown) + ", it got as far as " + out[0]);
            a.done(thrown);
        });
    }

    @GameTest(template = "floor", batch = "shelfBack", timeoutTicks = 500)
    public static void highwingWalksBackUpFromTheLedge(GameTestHelper helper) {
        Arena a = island(helper);
        CreatureEntity boss = apex(a, ApexDesigns.LOFT, 17, -3, 5);
        boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.25);
        helper.succeedWhen(() -> {
            helper.assertTrue(flat(a, boss) <= R && y(a, boss) > -0.1, "Back on its floor: " + a.where(boss));
            a.done(boss);
        });
    }

    @GameTest(template = "floor", batch = "shelfDive", timeoutTicks = 400)
    public static void aDiveOnSomeoneUnderAnArchHitsTheArch(GameTestHelper helper) {
        Arena a = island(helper);
        CreatureEntity boss = apex(a, ApexDesigns.LOFT, 0, 0, -3), foe = BossBrainGameTests.ally(a, a.player(0, 0, 20), 5, 6.5);
        helper.assertTrue(ArenaRules.arch(5, 6) == ArenaRules.Arch.OPENING, "Setup: under an arch");
        float full = foe.getHealth();
        boss.chargeForTest(foe);
        int[] rest = {0};
        double[] lay = {-9};
        helper.onEachTick(() -> {
            if (boss.combatKind() != Kind.CHARGE || boss.combatPhase() != Phase.RECOVERY) return;
            rest[0]++;
            lay[0] = y(a, boss);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(rest[0] > 0 && boss.combatPhase() == Phase.NONE && boss.onGround() && y(a, boss) < 0.5, "Down again: " + rest[0] + ", " + a.where(boss));
            if (Math.abs(lay[0] - 4) > 0.2 || Math.abs(rest[0] - WaterAndAir.LANDED_REST_TICKS) > 1 || foe.getHealth() < full)
                helper.fail("It lay at " + lay[0] + " for " + rest[0] + ", and its prey has " + foe.getHealth() + " of " + full);
            a.done(boss, foe);
        });
    }

    /** A roof works once: it won't dive at someone still under one until they come out, or it has struck somebody. */
    @GameTest(template = "floor", batch = "shelfWary", timeoutTicks = 900)
    public static void highwingWontDiveAtTheSameRoofTwice(GameTestHelper helper) {
        Arena a = island(helper);
        CreatureEntity boss = apex(a, ApexDesigns.LOFT, 0, 0, -3), foe = BossBrainGameTests.ally(a, a.player(0, 0, 20), 5, 6.5);
        boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.2);
        BossBrainGameTests.hit(boss, foe, 5);
        int[] dives = {0}, from = {0};
        boolean[] was = {false};
        double[] lay = {-9};
        boolean[] out = {false};
        helper.onEachTick(() -> {
            boss.spendMoves(Kind.GALE, Kind.FEATHERS); // only its dive
            if (helper.getTick() % 40 == 0) BossBrainGameTests.hit(boss, foe, 5); // the fight goes on
            // It comes on foot, and is put back each time before it can strike: a blow would let it dive again.
            if (boss.combatPhase() == Phase.NONE && boss.onGround() && y(a, boss) < 0.5 && boss.distanceTo(foe) < 9) boss.moveTo(Vec3.atBottomCenterOf(a.at(0, 0, -5)));
            boolean dive = boss.combatKind() == Kind.CHARGE && boss.combatPhase() == Phase.TELL;
            if (dive && !was[0]) dives[0]++;
            was[0] = dive;
            if (dives[0] == 1 && boss.combatKind() == Kind.CHARGE && boss.combatPhase() == Phase.RECOVERY) {
                lay[0] = y(a, boss);
                from[0] = (int) helper.getTick();
            }
            // Its prey stays there for as long as two more dives would take.
            if (!out[0] && from[0] > 0 && helper.getTick() > from[0] + 2 * StageGoals.CHARGE_COOLDOWN_TICKS) {
                helper.assertTrue(dives[0] == 1 && Math.abs(lay[0] - 4) < 0.2, "One dive, onto the arch: " + dives[0] + ", it lay at " + lay[0]);
                foe.moveTo(Vec3.atBottomCenterOf(a.at(0, 0, 9)));
                out[0] = true;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(out[0] && dives[0] >= 2, "It dives again once its prey is in the open: " + dives[0] + ", " + a.where(boss) + ", " + boss.combatKind() + " " + boss.combatPhase() + ", after " + boss.getTarget() + ", out " + out[0]);
            a.done(boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "shelfCircle", timeoutTicks = 300)
    public static void highwingCirclesInsideItsRing(GameTestHelper helper) {
        Arena a = arena(helper, PlanetArenas.Kind.SHELF);
        CreatureEntity boss = apex(a, ApexDesigns.LOFT, -R - 2, 0, 5), foe = BossBrainGameTests.ally(a, a.player(0, 0, 20), -5, 0);
        boss.chargeForTest(foe);
        double[] last = {99};
        boolean[] over = {false};
        helper.onEachTick(() -> {
            if (boss.combatKind() == Kind.CHARGE && boss.combatPhase() == Phase.TELL) last[0] = flat(a, boss);
            over[0] |= boss.combatPhase() == Phase.RECOVERY;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(last[0] < 99 && over[0], "Not down yet");
            helper.assertTrue(last[0] <= R, "It circled over its ring's inside: " + last[0]);
            a.done(boss, foe);
        });
    }
}
