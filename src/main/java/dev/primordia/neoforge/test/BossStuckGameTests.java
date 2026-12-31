package dev.primordia.neoforge.test;

import dev.primordia.core.progress.StageGoals.Rank;
import dev.primordia.core.wild.NetherRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.nether.NetherApex;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.progress.Arenas;
import dev.primordia.neoforge.progress.LairSites;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Bosses and holes ({@code BossUnstick}). Bosses need more room than a test has, so each test runs in a batch of its own
 * on a slab of stone high above the others, and clears it away after.
 */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class BossStuckGameTests {
    private BossStuckGameTests() {}

    /** Half the slab's width, how thick it is, and the air kept over it. */
    private static final int R = 24, THICK = 14, AIR = 12;

    /** A stone slab; positions are from the middle of its top (y 0 is the first air). */
    record Arena(GameTestHelper helper, ServerLevel level, BlockPos mid) {
        static Arena make(GameTestHelper helper) {
            Arena a = new Arena(helper, helper.getLevel(), helper.absolutePos(BlockPos.ZERO).above(80));
            a.chunks(true);
            a.fill(-R, 0, -R, R, AIR, R, Blocks.AIR); // whatever a failed test left
            a.level.getEntitiesOfClass(CreatureEntity.class, new AABB(a.mid.offset(-R - 16, -THICK - 2, -R - 16).getCenter(), a.mid.offset(R + 16, AIR + 8, R + 16).getCenter())).forEach(net.minecraft.world.entity.Entity::discard); // and whoever, up here in the arena's air only
            a.fill(-R, -THICK, -R, R, -1, R, Blocks.STONE);
            return a;
        }

        void chunks(boolean on) {
            for (int x = (mid.getX() - R - 16) >> 4; x <= (mid.getX() + R + 16) >> 4; x++)
                for (int z = (mid.getZ() - R - 16) >> 4; z <= (mid.getZ() + R + 16) >> 4; z++) {
                    level.setChunkForced(x, z, on);
                    Claims.map(level.getServer()).forceUnclaim(Claims.chunk(level.dimension(), new BlockPos(x << 4, 0, z << 4))); // another test's
                }
        }

        /** Whether creatures move everywhere on it yet. */
        boolean awake() {
            for (int x = -R; x <= R; x += 8) for (int z = -R; z <= R; z += 8) if (!level.isPositionEntityTicking(at(x, 0, z))) return false;
            return true;
        }

        BlockPos at(int x, int y, int z) { return mid.offset(x, y, z); }

        void fill(int x0, int y0, int z0, int x1, int y1, int z1, Block b) {
            for (BlockPos p : BlockPos.betweenClosed(at(x0, y0, z0), at(x1, y1, z1))) level.setBlock(p, b.defaultBlockState(), 2);
        }

        CreatureEntity boss(Rank rank, int x, int y, int z) {
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            c.setGenome(ApexDesigns.load(level, ApexDesigns.SOUL_SAND));
            c.setRank(rank);
            c.moveTo(Vec3.atBottomCenterOf(at(x, y, z)));
            level.addFreshEntity(c);
            return c;
        }

        ServerPlayer player(int x, int y, int z) {
            ServerPlayer p = TestPlayers.mock(helper);
            p.setGameMode(GameType.SURVIVAL);
            p.moveTo(Vec3.atBottomCenterOf(at(x, y, z)));
            return p;
        }

        /** A player's companion for it to go after: the mock player always counts as creative, which ends a chase at once. */
        CreatureEntity prey(ServerPlayer owner) {
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            c.setGenome(Presets.ALL.get("starter").apply(owner.getUUID()));
            c.tame(owner);
            c.setNoAi(true);
            c.setInvulnerable(true);
            c.moveTo(owner.position());
            level.addFreshEntity(c);
            return c;
        }

        void done(CreatureEntity... bosses) {
            for (var c : bosses) c.discard();
            fill(-R - 3, -THICK, -R - 3, R + 3, AIR, R + 3, Blocks.AIR); // Loft's ledge runs past the slab, and a camp below would put its people on what is left of it
            level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(mid).inflate(R + 8, 100, R + 8)).forEach(net.minecraft.world.entity.Entity::discard);
            chunks(false);
            helper.succeed();
        }

        String where(CreatureEntity c) {
            Vec3 v = c.position().subtract(Vec3.atLowerCornerOf(mid));
            return c.getName().getString() + " at " + String.format("%.1f %.1f %.1f", v.x, v.y, v.z) + ", " + c.getBbWidth() + " wide, " + c.getBbHeight() + " tall";
        }
    }

    @GameTest(template = "floor", batch = "bossRibcage", timeoutTicks = 4000)
    public static void theRibwalkerWalksOutOfItsRibcage(GameTestHelper helper) {
        Arena a = Arena.make(helper);
        // Test ticks run as fast as they can, and ground loads in its own time: 400 of them once went by before the arena stirred.
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(a.awake(), "Waiting for the arena to load")).thenExecute(() -> walkOut(helper, a));
    }

    private static void walkOut(GameTestHelper helper, Arena a) {
        // One from an older save, whole on both sides: shut in, until it is opened.
        int r = NetherRules.LAIR_RADIUS;
        CreatureEntity apex = a.boss(Rank.APEX, 0, 0, 0);
        for (int along = -r + 1; along <= r - 1; along += 2) for (int across = -r; across <= r; across++) {
            int h = NetherRules.ribHeight(along, across, r);
            for (int up = Math.max(0, h - 1); h >= 0 && up <= h; up++) a.level.setBlock(a.at(along, up, across), Blocks.BONE_BLOCK.defaultBlockState(), 3);
        }
        for (int along = -r + 1; along <= r - 1; along++) a.level.setBlock(a.at(along, NetherRules.ribHeight(along, 0, r), 0), Blocks.BONE_BLOCK.defaultBlockState(), 3);
        helper.assertFalse(apex.bossUnstick().canWalkAwayFrom(a.mid), "Setup: a whole ribcage shuts it in, " + a.where(apex));
        helper.assertTrue(a.mid.equals(NetherApex.ribcageNear(a.level, a.mid.getX(), a.mid.getZ())), "A standing ribcage is found again");
        NetherApex.openRibcage(a.level, a.mid);
        helper.assertTrue(apex.bossUnstick().canWalkAwayFrom(a.mid), "An old ribcage is opened");
        a.fill(-r, 0, -r, r, AIR, r, Blocks.AIR);

        NetherApex.buildRibcage(a.level, a.mid);
        LairSites.settle(a.level, apex, a.mid, a.mid);
        helper.assertTrue(a.mid.equals(apex.bossUnstick().lair()), "It knows its lair");
        helper.assertTrue(apex.bossUnstick().canWalkAwayFrom(apex.blockPosition()), "A new ribcage has a way out");
        int bones = bones(a);
        ServerPlayer p = a.player(0, 0, -16); // whichever side is open, one of the two is behind the ribs
        CreatureEntity prey = a.prey(p);
        helper.onEachTick(() -> apex.setTarget(prey));
        helper.succeedWhen(() -> {
            helper.assertTrue(apex.distanceTo(prey) < 5, "It comes out to fight: " + a.where(apex));
            helper.assertTrue(bones(a) == bones, "Without breaking its ribcage");
            a.done(apex, prey);
        });
    }

    private static int bones(Arena a) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(a.at(-8, 0, -8), a.at(8, 8, 8))) if (a.level.getBlockState(p).is(Blocks.BONE_BLOCK)) n++;
        return n;
    }

    @GameTest(template = "floor", batch = "bossRing")
    public static void theOverworldLairHasAWayOut(GameTestHelper helper) {
        Arena a = Arena.make(helper);
        a.fill(6, -9, -R, R, -1, R, Blocks.AIR); // a ravine's edge through one side of the marked spot
        BlockPos site = LairSites.near(a.level, a.mid.getX(), a.mid.getZ(), 24, 7);
        helper.assertTrue(site.getX() < a.mid.getX() && LairSites.score(a.level, site, 7) > LairSites.score(a.level, a.mid, 7),
                "The lair moves off the ravine's edge: " + site.subtract(a.mid));
        site = Arenas.build(a.level, site.atY(a.mid.getY()));
        CreatureEntity apex = a.boss(Rank.APEX, 0, 0, 0);
        LairSites.settle(a.level, apex, site, site);
        helper.assertTrue(apex.bossUnstick().canWalkAwayFrom(apex.blockPosition()), "It can walk out of its ring");

        // A Waymark's flat floor half dug into a hill and half standing over a hollow: its edges step up and down.
        a.fill(-R, 0, -R, R, AIR, R, Blocks.AIR);
        a.fill(-R, -THICK, -R, R, -1, R, Blocks.STONE);
        a.fill(-R, 0, -R, -1, 4, R, Blocks.STONE);
        a.fill(0, -5, -R, R, -1, R, Blocks.AIR);
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) {
            if (x * x + z * z > 7.5 * 7.5) continue;
            a.fill(x, -5, z, x, 0, z, Blocks.SMOOTH_BASALT);
            a.fill(x, 1, z, x, AIR, z, Blocks.AIR);
        }
        apex.moveTo(Vec3.atBottomCenterOf(a.at(0, 1, 3)));
        helper.assertFalse(apex.bossUnstick().canWalkAwayFrom(a.at(0, 1, 3)), "Setup: a wall on one side and a drop on the other");
        LairSites.skirt(a.level, a.mid, 7, Blocks.SMOOTH_BASALT.defaultBlockState());
        helper.assertTrue(apex.bossUnstick().canWalkAwayFrom(a.at(0, 1, 3)), "The floor's edges can be walked over");
        a.done(apex);
    }

    /** Its blows fall just short of somebody on the edge of a ledge two blocks up: it leaps up to them, and doesn't stand there for good. */
    @GameTest(template = "floor", batch = "bossLedge", timeoutTicks = 600)
    public static void aBossGetsAtSomebodyOnALowLedge(GameTestHelper helper) {
        Arena a = Arena.make(helper);
        a.fill(-8, 0, 3, 8, 1, 14, Blocks.STONE);
        CreatureEntity prey = a.prey(a.player(0, 2, 5));
        Vec3 edge = Vec3.atLowerCornerOf(a.at(0, 0, 3));
        CreatureEntity[] apex = new CreatureEntity[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(a.awake(), "Waiting for the arena to load")).thenExecute(() -> {
            apex[0] = a.boss(Rank.APEX, 0, 0, 0);
            apex[0].setGenome(ApexDesigns.load(a.level, ApexDesigns.JUNGLE)); // the one that was seen to stand there
            apex[0].moveTo(edge.x + 0.5, edge.y, edge.z - apex[0].getBbWidth() / 2 - 0.01);
            prey.moveTo(edge.x + 0.5, edge.y + 2, edge.z + 0.87 + prey.getHitbox().getZsize() / 2);
            helper.assertFalse(apex[0].inStrikeReach(prey, 0), "Setup: just out of its reach, " + a.where(apex[0]) + " and " + a.where(prey));
        }).thenWaitUntil(() -> {
            apex[0].setTarget(prey);
            helper.assertTrue(apex[0].getY() > edge.y + 1.5, "It comes up to them: " + a.where(apex[0]) + ", moves " + apex[0].brain().made());
        }).thenExecute(() -> a.done(apex[0], prey));
    }

    /** Across a ravine it can't cross: it never goes over the edge, and in the end goes home whole. */
    @GameTest(template = "floor", batch = "bossRavine", timeoutTicks = 700)
    public static void bossesStopAtRavinesAndGoHome(GameTestHelper helper) {
        Arena a = Arena.make(helper);
        a.fill(-R, -13, 3, R, -1, 16, Blocks.AIR);
        CreatureEntity apex = a.boss(Rank.APEX, 0, 0, -4);
        BlockPos lair = a.at(-12, 0, -14);
        apex.bossUnstick().setLair(lair);
        ServerPlayer p = a.player(0, 0, 19);
        CreatureEntity prey = a.prey(p);
        apex.hurt(a.level.damageSources().playerAttack(p), 40);
        float hurt = apex.getHealth();
        helper.assertTrue(hurt < apex.getMaxHealth(), "Setup: it is hurt");
        boolean[] home = {false};
        helper.onEachTick(() -> {
            if (home[0]) return;
            helper.assertTrue(apex.getY() > a.mid.getY() - 1, "Over the edge: " + a.where(apex));
            if (apex.blockPosition().closerThan(lair, 6)) {
                home[0] = true;
                return;
            }
            apex.setTarget(prey);
            if (helper.getTick() % 40 == 20) apex.setDeltaMovement(0, 0.4, 0.9); // knocked at the edge
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(home[0], "With no way over it goes home: " + a.where(apex) + ", stuck in the open");
            helper.assertTrue(apex.getHealth() == apex.getMaxHealth(), "At full health: " + apex.getHealth());
            a.done(apex, prey);
        });
    }

    @GameTest(template = "floor", batch = "bossPit", timeoutTicks = 500)
    public static void bossesLeapOutOfHoles(GameTestHelper helper) {
        Arena a = Arena.make(helper);
        Rank[] ranks = {Rank.APEX, Rank.GIANT, Rank.ALPHA};
        CreatureEntity[] bosses = new CreatureEntity[3];
        for (int i = 0; i < 3; i++) {
            int x = (i - 1) * 14;
            a.fill(x - 2, -8, -2, x + 2, -1, 2, Blocks.AIR);
            bosses[i] = a.boss(ranks[i], x, -8, 0);
            helper.assertFalse(bosses[i].bossUnstick().canWalkAwayFrom(a.at(x, -8, 0)), "Setup: it can't walk out");
        }
        ServerPlayer p = a.player(0, 0, 12);
        CreatureEntity prey = a.prey(p);
        boolean[] out = new boolean[3];
        helper.onEachTick(() -> {
            for (int i = 0; i < 3; i++) {
                bosses[i].setTarget(prey);
                out[i] |= bosses[i].onGround() && bosses[i].getY() > a.mid.getY() - 0.5;
            }
        });
        helper.succeedWhen(() -> {
            for (int i = 0; i < 3; i++) helper.assertTrue(out[i], "Still in its hole: " + a.where(bosses[i]));
            prey.discard();
            a.done(bosses);
        });
    }

    /** Walled in under a roof: cobblestone gives way and drops, obsidian doesn't, so that one goes home. */
    @GameTest(template = "floor", batch = "bossTrap", timeoutTicks = 700)
    public static void bossesBreakOutOfTraps(GameTestHelper helper) {
        Arena a = Arena.make(helper);
        for (int side : new int[]{-1, 1}) {
            Block wall = side < 0 ? Blocks.COBBLESTONE : Blocks.OBSIDIAN;
            a.fill(side * 12 - 4, 0, -4, side * 12 + 4, 6, 4, wall);
            a.fill(side * 12 - 2, 0, -2, side * 12 + 2, 4, 2, Blocks.AIR);
        }
        CreatureEntity breaks = a.boss(Rank.APEX, -12, 0, 0), held = a.boss(Rank.APEX, 12, 0, 0);
        BlockPos lair = a.at(10, 0, -18);
        held.bossUnstick().setLair(lair);
        ServerPlayer p = a.player(0, 0, 12);
        CreatureEntity prey = a.prey(p);
        held.hurt(a.level.damageSources().playerAttack(p), 40);
        boolean[] home = {false};
        helper.onEachTick(() -> {
            breaks.setTarget(prey);
            home[0] |= held.blockPosition().closerThan(lair, 6);
            if (!home[0]) held.setTarget(prey);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(breaks.distanceTo(prey) < 6, "It breaks out: " + a.where(breaks));
            helper.assertTrue(home[0], "Obsidian holds, so it goes home: " + a.where(held));
            helper.assertTrue(held.getHealth() == held.getMaxHealth(), "At full health");
            helper.assertTrue(a.level.getBlockState(a.at(12, 0, 4)).is(Blocks.OBSIDIAN), "The obsidian still stands");
            a.done(breaks, held, prey);
        });
    }
}
