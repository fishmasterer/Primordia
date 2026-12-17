package dev.primordia.neoforge.test;

import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.wild.spawn.WildMark;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

@GameTestHolder("primordiaperf")
@PrefixGameTestTemplate(false)
public final class PerfGameTests {
    static final int N = Integer.getInteger("perf.n", 12);
    static final int TICKS = 600;

    private static CreatureEntity spawn(GameTestHelper h, BlockPos at, boolean wings, boolean air) {
        CreatureEntity c = h.spawn(Primordia.CREATURE.get(), at);
        var g = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(java.util.UUID.randomUUID());
        if (wings) g = dev.primordia.core.genome.GenomeEdits.addPart(g, dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get("primordia:wing_membrane").orElseThrow());
        c.setGenome(g);
        if (air) c.setWildMark(new WildMark(9494, "perf", Niche.Context.AIR, h.getLevel().getGameTime(), Niche.Rhythm.DIURNAL));
        c.setPersistenceRequired();
        return c;
    }

    private static void run(GameTestHelper h, String label, boolean wingsA, boolean airA) { run(h, label, wingsA, airA, false); }

    private static void run(GameTestHelper h, String label, boolean wingsA, boolean airA, boolean jungle) {
        // A big open field with a few trees, roof gone.
        for (int x = -12; x <= 18; x++) for (int z = -12; z <= 18; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK);
            for (int y = 1; y <= 12; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        for (int t = 0; t < 4; t++) {
            int tx = -8 + t * 8, tz = (t % 2) * 10;
            for (int y = 1; y <= 5; y++) h.setBlock(new BlockPos(tx, y, tz), Blocks.OAK_LOG);
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int y = 5; y <= 6; y++)
                if (dx != 0 || dz != 0 || y == 6) h.setBlock(new BlockPos(tx + dx, y, tz + dz), Blocks.OAK_LEAVES.defaultBlockState()
                        .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
        }
        if (jungle) {
            for (int x = -12; x <= 18; x++) for (int z = -12; z <= 18; z++) {
                if ((x * 7 + z * 13) % 9 == 0) for (int y = 1; y <= 8; y++) h.setBlock(new BlockPos(x, y, z), Blocks.JUNGLE_LOG);
                for (int y = 8; y <= 10; y++) if ((x + z + y) % 5 != 0) h.setBlock(new BlockPos(x, y, z), Blocks.JUNGLE_LEAVES.defaultBlockState()
                        .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
            }
            var p = h.makeMockServerPlayerInLevel();
            p.moveTo(h.absoluteVec(new net.minecraft.world.phys.Vec3(3, 1, 3)));
        }
        List<CreatureEntity> a = new ArrayList<>(), b = new ArrayList<>();
        for (int i = 0; i < N; i++) {
            a.add(spawn(h, new BlockPos(-6 + (i % 6) * 2, airA ? 7 : 1, -4 + (i / 6) * 2), wingsA, airA));
            b.add(spawn(h, new BlockPos(-6 + (i % 6) * 2, 1, 8 + (i / 6) * 2), false, false));
        }
        var server = h.getLevel().getServer();
        long[] sum = new long[1];
        int[] n = new int[1];
        int[] at = new int[1];
        h.onEachTick(() -> {
            at[0]++;
            for (int i = 0; i < N; i++) {
                if (a.get(i).isAlive() && b.get(i).isAlive()) {
                    if (a.get(i).getTarget() == null) a.get(i).setTarget(b.get(i));
                    if (b.get(i).getTarget() == null) b.get(i).setTarget(a.get(i));
                }
                if (jungle && at[0] % 30 == i) a.get(i).hurt(h.getLevel().damageSources().generic(), 0.5f);
                if (a.get(i).getHealth() < 6) a.get(i).heal(10);
                if (b.get(i).getHealth() < 6) b.get(i).heal(10);
            }
            if (at[0] > 40) {
                int idx = server.getTickCount() % server.getTickTimesNanos().length;
                int prev = (idx - 1 + server.getTickTimesNanos().length) % server.getTickTimesNanos().length;
                sum[0] += server.getTickTimesNanos()[prev];
                n[0]++;
            }
        });
        h.runAfterDelay(TICKS - 5, () -> {
            System.out.println("PERF " + label + " N=" + N + " avg tick ms=" + (sum[0] / Math.max(1, n[0]) / 1e6)
                    + " gliding=" + a.stream().filter(CreatureEntity::isGliding).count() + " noGrav=" + a.stream().filter(CreatureEntity::isNoGravity).count());
            h.succeed();
        });
    }

    /** Wild walkers ganging up on three tame creatures, standing or hovering in the air. */
    private static void gang(GameTestHelper h, String label, boolean hover) {
        for (int x = -12; x <= 18; x++) for (int z = -12; z <= 18; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK);
            for (int y = 1; y <= 12; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
            if ((x * 7 + z * 13) % 9 == 0) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.OAK_LOG);
        }
        List<CreatureEntity> targets = new ArrayList<>(), wild = new ArrayList<>();
        var owner = h.makeMockServerPlayerInLevel();
        for (int i = 0; i < 3; i++) {
            CreatureEntity t = spawn(h, new BlockPos(-2 + i * 4, hover ? 6 : 1, 3), hover, false);
            t.tame(owner);
            t.setInvulnerable(true);
            if (hover) t.setNoGravity(true);
            targets.add(t);
        }
        for (int i = 0; i < 3 * N; i++) wild.add(spawn(h, new BlockPos(-10 + (i % 12) * 2, 1, -10 + (i / 12) * 3), false, false));
        var server = h.getLevel().getServer();
        long[] sum = new long[1];
        int[] n = new int[1], at = new int[1];
        h.onEachTick(() -> {
            at[0]++;
            for (int i = 0; i < wild.size(); i++) {
                CreatureEntity w = wild.get(i), t = targets.get(i % 3);
                if (w.getTarget() == null) w.setTarget(t);
                if (hover) t.setDeltaMovement(Math.sin(at[0] / 10.0 + i) * 0.2, 0, Math.cos(at[0] / 10.0 + i) * 0.2);
            }
            for (CreatureEntity t : targets) { t.setTarget(null); t.heal(100); }
            if (at[0] > 40) {
                int idx = server.getTickCount() % server.getTickTimesNanos().length;
                int prev = (idx - 1 + server.getTickTimesNanos().length) % server.getTickTimesNanos().length;
                sum[0] += server.getTickTimesNanos()[prev];
                n[0]++;
            }
        });
        h.runAfterDelay(TICKS - 5, () -> {
            System.out.println("PERF " + label + " wild=" + wild.size() + " avg tick ms=" + (sum[0] / Math.max(1, n[0]) / 1e6));
            h.succeed();
        });
    }

    @GameTest(template = "floor", timeoutTicks = TICKS + 20, batch = "perf_gang_ground")
    public static void gangGround(GameTestHelper h) { gang(h, "gang on ground targets", false); }

    @GameTest(template = "floor", timeoutTicks = TICKS + 20, batch = "perf_gang_air")
    public static void gangAir(GameTestHelper h) { gang(h, "gang on hovering targets", true); }

    @GameTest(template = "floor", timeoutTicks = TICKS + 20, batch = "perf_jungle")
    public static void fliersJungle(GameTestHelper h) { run(h, "jungle fliers", true, true, true); }

    @GameTest(template = "floor", timeoutTicks = TICKS + 20, batch = "perf_jungle_walk")
    public static void walkersJungle(GameTestHelper h) { run(h, "jungle walkers", false, false, true); }

    @GameTest(template = "floor", timeoutTicks = TICKS + 20, batch = "perf_walkers")
    public static void walkersFight(GameTestHelper h) { run(h, "walkers", false, false); }

    @GameTest(template = "floor", timeoutTicks = TICKS + 20, batch = "perf_fliers")
    public static void fliersFight(GameTestHelper h) { run(h, "fliers", true, true); }
}
