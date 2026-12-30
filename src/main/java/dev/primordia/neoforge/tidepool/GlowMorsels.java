package dev.primordia.neoforge.tidepool;

import dev.primordia.core.tidepool.PoolJoy;
import dev.primordia.core.tidepool.TidePoolRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The glowing morsels: two in every growth step, at set points of it ({@link PoolJoy#glowsBy}), each put where a hunter is about and
 * seen from afar. It waits until it is eaten; one that is left far behind is put nearer again. Any mouth can eat one, and it is
 * worth three bites.
 */
public final class GlowMorsels {
    private GlowMorsels() {}

    /** The step a Spawnling's count is for, how many of its glowing morsels are eaten, and the one in the water now. */
    private record Given(int step, int eaten, DriftMorsel now) {}

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Given>> GIVEN = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: a relog can bring one of this step again
    /** Ticks between looks, and how far behind one is left before it is put nearer. */
    static final int TICKS = 40;
    static final double LEFT = 40;

    public static void tick(ServerPlayer p) {
        int growth = TidePool.data(p).growth(), step = TidePoolRules.step(growth);
        Given g = GIVEN.get().get(p.getUUID());
        if (g == null || g.step != step) {
            if (g != null && g.now != null && TidePoolRules.fullSize(growth)) g.now.discard();
            // One still in the water when a step is reached stays, and counts for the new one.
            g = new Given(step, 0, g != null && !TidePoolRules.fullSize(growth) ? g.now : null);
        }
        if (g.now != null && (!g.now.isAlive() || g.now.level() != p.level() || g.now.distanceTo(p) > LEFT)) {
            boolean eaten = g.now.wasEaten();
            if (!eaten) g.now.discard();
            g = new Given(step, g.eaten + (eaten ? 1 : 0), null);
        }
        if (g.now == null && g.eaten < PoolJoy.glowsBy(growth) && TidePool.inWater(p)) g = new Given(step, g.eaten, place(p, step));
        GIVEN.get().put(p.getUUID(), g);
    }

    /** This Spawnling's glowing morsel, or null (tests). */
    public static DriftMorsel now(ServerPlayer p) {
        Given g = GIVEN.get().get(p.getUUID());
        return g == null ? null : g.now;
    }

    /** One put here, for pictures. */
    public static void show(ServerLevel level, Vec3 at) {
        level.addFreshEntity(DriftMorsel.glowing(level, at));
    }

    static void forget(UUID id) {
        Given g = GIVEN.get().remove(id);
        if (g != null && g.now != null) g.now.discard();
    }

    /** Puts one in open water a short swim off, by the nearest hunter there is; if none is about, one comes with it. Null if there is no room. */
    private static DriftMorsel place(ServerPlayer p, int step) {
        ServerLevel level = p.serverLevel();
        List<MicroSwimmer> hunters = level.getEntitiesOfClass(MicroSwimmer.class, p.getBoundingBox().inflate(PoolJoy.GLOW_FAR + 6), m -> !m.isMate() && m.kind().chases(step));
        Vec3 best = null;
        double least = Double.MAX_VALUE;
        double start = p.getRandom().nextDouble() * Math.PI * 2, off = step == 0 ? PoolJoy.GLOW_NEAR : PoolJoy.GLOW_FAR;
        for (int i = 0; i < 24; i++) {
            double a = start + Math.PI * 2 * i / 12, d = i < 12 ? off : off * 0.7;
            BlockPos b = BlockPos.containing(p.getX() + Math.cos(a) * d, p.getY() + i % 3 - 1, p.getZ() + Math.sin(a) * d);
            if (!open(level, b)) continue;
            Vec3 at = Vec3.atCenterOf(b);
            double risk = 1000 + i;
            for (MicroSwimmer m : hunters) risk = Math.min(risk, Math.max(2, m.position().distanceTo(at)));
            if (risk < least) {
                least = risk;
                best = at;
            }
        }
        if (best == null) return null;
        DriftMorsel m = DriftMorsel.glowing(level, best);
        level.addFreshEntity(m);
        if (least > 6) FeedingSpot.guard(level, best, step);
        return m;
    }

    private static boolean open(ServerLevel level, BlockPos b) {
        for (BlockPos o : new BlockPos[]{b, b.above(), b.north(), b.south(), b.east(), b.west()}) if (!level.getFluidState(o).is(FluidTags.WATER)) return false;
        return level.getEntitiesOfClass(DriftMorsel.class, new AABB(b).inflate(4), DriftMorsel::isGlow).isEmpty();
    }
}
