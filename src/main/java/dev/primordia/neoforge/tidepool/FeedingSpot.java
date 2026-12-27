package dev.primordia.neoforge.tidepool;

import dev.primordia.core.progress.Diet;
import dev.primordia.core.tidepool.FeedingSpots;
import dev.primordia.core.tidepool.FeedingSpots.Kind;
import dev.primordia.neoforge.form.Forms;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.joml.Vector3f;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Each Spawnling's feeding spot ({@link FeedingSpots}): a plankton bloom or a sinking carcass a short swim away that
 * keeps food around itself and glows, for that Spawnling only, as far as its eyes can see. When it is eaten out, too
 * old, or left behind, a new one appears elsewhere. Not saved: a new spot is placed after a relog.
 */
public final class FeedingSpot {
    private FeedingSpot() {}

    /** A live spot: kind, centre, the tick it appeared and bits given so far. */
    record Spot(Kind kind, Vec3 pos, int born, int given) {
        Spot withPos(Vec3 p) {
            return new Spot(kind, p, born, given);
        }

        Spot gave() {
            return new Spot(kind, pos, born, given + 1);
        }
    }

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Spot>> SPOTS = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new ConcurrentHashMap<>()); // memory-only: the feeding spot shown now, placed again
    /** Ticks between spot updates (food top-up, sinking, glow). */
    static final int TICKS = 10;

    static final DustParticleOptions BLOOM_GLOW = new DustParticleOptions(new Vector3f(0.78f, 1.0f, 0.55f), 1.2f);
    static final DustParticleOptions CARCASS_GLOW = new DustParticleOptions(new Vector3f(0.95f, 0.5f, 0.45f), 1.1f);

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> SPOTS.get().remove(e.getEntity().getUUID()));
    }

    /** The centre of this Spawnling's feeding spot, or null if it has none. */
    public static Vec3 centre(ServerPlayer p) {
        Spot s = SPOTS.get().get(p.getUUID());
        return s == null ? null : s.pos;
    }

    /** The kind of this Spawnling's spot, or null. */
    public static Kind kind(ServerPlayer p) {
        Spot s = SPOTS.get().get(p.getUUID());
        return s == null ? null : s.kind;
    }

    /** Drops this Spawnling's spot, so the next update places a new one (tests and stage changes). */
    public static void clear(ServerPlayer p) {
        SPOTS.get().remove(p.getUUID());
    }

    /** Places, moves, refills and shows this Spawnling's spot. Called every {@link #TICKS} ticks for each Spawnling. */
    public static void tick(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        Spot s = SPOTS.get().get(p.getUUID());
        if (s != null && FeedingSpots.spent(s.kind, p.tickCount - s.born, s.given, s.pos.distanceTo(p.position()))) s = null;
        if (s == null) {
            s = place(p);
            if (s == null) {
                SPOTS.get().remove(p.getUUID());
                return;
            }
        }
        if (s.kind == Kind.CARCASS && water(level, BlockPos.containing(s.pos.x, s.pos.y - 0.6, s.pos.z)))
            s = s.withPos(s.pos.add(0, -0.04, 0)); // A carcass sinks to the bottom and lies there.
        int held = level.getEntitiesOfClass(DriftMorsel.class, AABB.ofSize(s.pos, 2 * FeedingSpots.FOOD_RADIUS + 2, 2 * FeedingSpots.FOOD_RADIUS + 2,
                2 * FeedingSpots.FOOD_RADIUS + 2)).size();
        if (held < FeedingSpots.FOOD_HELD) {
            var rng = p.getRandom();
            Vec3 at = s.pos.add((rng.nextDouble() - 0.5) * 2 * FeedingSpots.FOOD_RADIUS, (rng.nextDouble() - 0.5) * FeedingSpots.FOOD_RADIUS,
                    (rng.nextDouble() - 0.5) * 2 * FeedingSpots.FOOD_RADIUS);
            if (water(level, BlockPos.containing(at))) {
                DriftFood.spawn(level, at, s.kind.meat);
                s = s.gave();
            }
        }
        SPOTS.get().put(p.getUUID(), s);
        double sense = Forms.get(p).genome().map(FeedingSpots::senseRange).orElse(FeedingSpots.SENSE_BASE);
        if (s.pos.distanceTo(p.position()) <= sense) glow(level, p, s);
        // Teammates see your spot too, so you can feed together instead of swimming off toward nothing.
        for (ServerPlayer o : level.players())
            if (o != p && TidePool.isSpawnling(o) && dev.primordia.neoforge.team.Teams.allied(p, o) && s.pos.distanceTo(o.position()) <= sense)
                glow(level, o, s);
    }

    /** The spot's glow, sent to its own Spawnling with the long-distance flag so it shows from afar. */
    static void glow(ServerLevel level, ServerPlayer p, Spot s) {
        double r = FeedingSpots.FOOD_RADIUS;
        if (s.kind == Kind.BLOOM) {
            level.sendParticles(p, BLOOM_GLOW, true, s.pos.x, s.pos.y, s.pos.z, 5, r * 0.6, r * 0.4, r * 0.6, 0);
            level.sendParticles(p, ParticleTypes.GLOW, true, s.pos.x, s.pos.y, s.pos.z, 2, r * 0.5, r * 0.3, r * 0.5, 0.01);
        } else {
            level.sendParticles(p, CARCASS_GLOW, true, s.pos.x, s.pos.y + 0.2, s.pos.z, 4, r * 0.4, r * 0.3, r * 0.4, 0);
            level.sendParticles(p, ParticleTypes.BUBBLE, true, s.pos.x, s.pos.y + 0.2, s.pos.z, 2, r * 0.3, 0.1, r * 0.3, 0.02);
        }
    }

    /** A new spot for this Spawnling's mouth, a short swim away in open water. Null if there is no room or no mouth. */
    static Spot place(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        Diet diet = Forms.diet(p);
        var rng = p.getRandom();
        Kind kind = FeedingSpots.next(diet.eatsPlants(), diet.eatsMeat(), new java.util.Random(rng.nextLong()));
        if (kind == null) return null;
        for (int i = 0; i < 12; i++) {
            double a = rng.nextDouble() * Math.PI * 2;
            int step = TidePool.data(p).step();
            double d = FeedingSpots.minDistance(step) + rng.nextDouble() * (FeedingSpots.maxDistance(step) - FeedingSpots.minDistance(step));
            BlockPos b = BlockPos.containing(p.getX() + Math.cos(a) * d, p.getY() + rng.nextInt(5) - 2, p.getZ() + Math.sin(a) * d);
            if (!water(level, b) || !water(level, b.above()) || !water(level, b.north()) || !water(level, b.south())
                    || !water(level, b.east()) || !water(level, b.west())) continue;
            Spot spot = new Spot(kind, Vec3.atCenterOf(b), p.tickCount, 0);
            if (kind == Kind.BLOOM) guard(level, spot.pos, step);
            return spot;
        }
        return null;
    }

    /**
     * A bloom is guarded: a hunter keeps close to it, so the richest plant food is a choice of when and how to go in
     * (wait for it to swim off, lure it, or bring spikes), not a free meal. No guard for hatchlings or at full size.
     */
    static void guard(ServerLevel level, Vec3 at, int step) {
        var kind = dev.primordia.core.tidepool.SwimDefence.bloomGuard(step);
        if (kind == null) return;
        // In a hatchling's calm water the hunter already there is the only one: no second comes with the bloom.
        long same = level.getEntitiesOfClass(MicroSwimmer.class, net.minecraft.world.phys.AABB.ofSize(at, 48, 48, 48), m -> !m.isMate() && m.kind() == kind).size();
        if (dev.primordia.core.tidepool.MicroSwimmers.calmed(kind, step, same) != kind) return;
        BlockPos home = BlockPos.containing(at);
        Vec3 pos = at.add(1.5, 0, 0);
        if (kind == dev.primordia.core.tidepool.MicroSwimmers.Kind.LURKJAW) {
            BlockPos b = home;
            for (int i = 0; i < 8 && water(level, b.below()); i++) b = b.below();
            pos = Vec3.atBottomCenterOf(b);
        }
        if (!water(level, BlockPos.containing(pos))) pos = at;
        MicroSwimmer m = MicroSwimmer.create(level, pos, kind);
        m.restrictTo(home, GUARD_RANGE);
        level.addFreshEntity(m);
    }

    /** How far a bloom's guard strays from it, in blocks. */
    static final int GUARD_RANGE = 4;

    private static boolean water(ServerLevel level, BlockPos b) {
        return level.getFluidState(b).is(FluidTags.WATER);
    }
}
