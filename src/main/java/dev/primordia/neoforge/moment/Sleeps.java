package dev.primordia.neoforge.moment;

import dev.primordia.core.progress.Diet;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.moment.Cut;
import dev.primordia.core.moment.Opening;
import dev.primordia.core.moment.Sleep;
import dev.primordia.core.start.StartValley;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.SleepPayload;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.start.StartWorld;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.wild.spawn.SpawnProbe;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The server's side of the long sleep ({@link Sleep}, {@code docs/land-opening.md}), the opening of a player who begins on
 * land. Clients draw it from one message; the server keeps the time and counts the pushes. At {@link Sleep#SWAP}, when the
 * player's screen shows only the inside of the shell, they get their body, exactly as the land start always gave it, and they
 * keep all they carry. {@link Openings} keeps them and their Nest safe until it ends, as it does for the ship. Leaving in the
 * middle finishes it at once. If the server crashes before the swap, nothing has happened and the Nest offers the choice again.
 */
public final class Sleeps {
    private Sleeps() {}

    /** How far off the shell is sent to others, in blocks, and how far off a herd's young may come from. */
    static final double SEEN_FROM = 96, HERD_FROM = 64;
    /** Where the young one stands when the shell cracks, in blocks before the Nest; and how grown it is. */
    private static final double[] FACES = {1.75, 2.2, 2.7};
    private static final double YOUNG = 0.6;
    /** What an ordinary animal jumps with: a block and a little. */
    private static final double STEP_UP = 0.42;
    private static final ResourceLocation LOW = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "startled");

    /** One player's scene. */
    static final class Take {
        final ServerLevel level;
        final BlockPos nest;
        final float yaw;
        final Cut cut;
        final boolean shortened, open;
        final Vec3 stood;
        final Optional<Genome> giant;
        int start, pushes, pushed = Integer.MIN_VALUE / 2;
        boolean swapped, called;
        /** The herd's young one that comes to look, and the grown one it runs back to. */
        CreatureEntity young, parent;

        Take(ServerLevel level, BlockPos nest, float yaw, boolean shortened, boolean open, Vec3 stood, Optional<Genome> giant, int start) {
            this.level = level;
            this.nest = nest;
            this.yaw = yaw;
            this.shortened = shortened;
            this.open = open;
            this.cut = Sleep.cut(shortened, open);
            this.stood = stood;
            this.giant = giant;
            this.start = start;
        }

        double seconds(int now) { return (now - start) / 20.0; }

        double film(int now) { return cut.film(seconds(now)); }

        /** A point before the Nest, the way the player will look. */
        Vec3 ahead(double far) {
            double a = Math.toRadians(yaw);
            return Vec3.atBottomCenterOf(nest).add(-Math.sin(a) * far, 0, Math.cos(a) * far);
        }
    }

    private static final ServerScoped<Map<UUID, Take>> TAKES = ServerScoped.of(HashMap::new); // memory-only: see the class comment

    /** Whether this player sleeps, from their choice until they are out of the shell. */
    public static boolean asleep(ServerPlayer p) { return TAKES.get().containsKey(p.getUUID()); }

    static boolean inUse(ServerLevel level, BlockPos pos) {
        for (Take t : TAKES.get().values()) if (t.level == level && t.nest.equals(pos)) return true;
        return false;
    }

    /**
     * Lays a player who chose the land to sleep in this Nest. If a friend lies there already, the same shell closes over both.
     *
     * @return false if they get no scene: they asked for none, or their client can't show it
     */
    public static boolean begin(ServerPlayer p, BlockPos nest, Opening.Length length) {
        if (length == Opening.Length.OFF || Openings.taken(p) || !p.connection.hasChannel(SleepPayload.TYPE)) return false;
        return lay(p, nest, length);
    }

    /** {@link #begin} for any player, whatever their client can show. Public for game tests. */
    public static boolean lay(ServerPlayer p, BlockPos nest, Opening.Length length) {
        if (Forms.isEvolved(p)) return false;
        ServerLevel level = p.serverLevel();
        boolean shortened = length == Opening.Length.SHORT;
        int now = p.server.getTickCount();
        Take t = null;
        for (Take o : TAKES.get().values())
            if (o.level == level && o.nest.equals(nest) && o.shortened == shortened && !o.swapped && o.film(now) < Sleep.WINTER - 1)
                t = new Take(level, o.nest, o.yaw, shortened, o.open, p.position(), o.giant, o.start);
        if (t == null) t = new Take(level, nest.immutable(), facing(level, nest), shortened, Openings.openSky(level, nest), p.position(), giant(level, nest), now);
        p.stopRiding();
        p.closeContainer();
        TAKES.get().put(p.getUUID(), t);
        tell(p, t);
        return true;
    }

    /** What to wake to: the start valley's great bones if they are near, or else the most open side. */
    static float facing(ServerLevel level, BlockPos nest) {
        Optional<StartValley.Found> valley = StartWorld.valley(level);
        if (valley.isPresent()) {
            var site = valley.get().site();
            double dx = site.x() + 0.5 - nest.getX() - 0.5, dz = site.z() + 0.5 - nest.getZ() - 0.5;
            if (Math.hypot(dx, dz) < 160 && Math.hypot(dx, dz) > 6) return (float) Math.toDegrees(Math.atan2(-dx, dz));
        }
        float best = 180;
        double most = -Double.MAX_VALUE;
        for (int i = 0; i < 16; i++) {
            double a = Math.PI * 2 * i / 16, worst = 0;
            for (int d = 3; d <= 40; d += d < 12 ? 3 : 7) {
                int x = nest.getX() + (int) Math.round(-Math.sin(a) * d), z = nest.getZ() + (int) Math.round(Math.cos(a) * d);
                if (!level.hasChunk(x >> 4, z >> 4)) continue;
                worst = Math.max(worst, (level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - nest.getY()) / (double) d);
            }
            if (-worst > most + 0.02) {
                most = -worst;
                best = (float) Math.toDegrees(a);
            }
        }
        return best;
    }

    /** One of the land's own kinds, but far larger than any of them grow now. The one that eats plants is the young one's; this is another. */
    private static Optional<Genome> giant(ServerLevel level, BlockPos nest) {
        var biome = level.getBiome(nest);
        String id = SpawnProbe.biomeId(biome);
        Genome best = null;
        for (int i = 0; i < WildSpawns.SPECIES_PER_BIOME; i++) {
            Genome g = WildSpawns.designFor(level, id, biome, i);
            if (best == null || g.parts().size() > best.parts().size()) best = g;
        }
        return Optional.ofNullable(best);
    }

    private static void tell(ServerPlayer p, Take t) {
        SleepPayload msg = new SleepPayload(p.getId(), t.nest, t.yaw, t.shortened, t.open, p.server.getTickCount() - t.start, t.pushes, t.giant);
        for (ServerPlayer o : t.level.players()) if (o == p || o.distanceToSqr(Vec3.atCenterOf(t.nest)) < SEEN_FROM * SEEN_FROM) Net.send(o, msg);
    }

    /** The player pushed. The last push that is needed breaks the shell. */
    public static void push(ServerPlayer p) {
        Take t = TAKES.get().get(p.getUUID());
        if (t == null) return;
        int now = p.server.getTickCount();
        double film = t.film(now);
        if (!Sleep.canPush(film) || now - t.pushed < Sleep.PUSH_GAP * 20 - 4) return; // a little early is only the network
        t.pushed = now;
        t.pushes = Sleep.broken(film, t.pushes) + 1;
        if (t.pushes >= Sleep.PUSHES) breakOpen(p, t, now);
        else tell(p, t);
    }

    /** The player held the skip key: straight to the shell breaking open. */
    public static void skip(ServerPlayer p) {
        Take t = TAKES.get().get(p.getUUID());
        if (t == null) return;
        int now = p.server.getTickCount();
        if (t.seconds(now) < t.cut.clock(Sleep.BREAKS)) breakOpen(p, t, now);
    }

    private static void breakOpen(ServerPlayer p, Take t, int now) {
        swap(p, t);
        if (!asleep(p)) return;
        t.start = now - (int) Math.round(t.cut.clock(Sleep.BREAKS) * 20);
        tell(p, t);
    }

    static void tick(MinecraftServer server) {
        Map<UUID, Take> all = TAKES.get();
        if (all.isEmpty()) return;
        int now = server.getTickCount();
        for (UUID id : new ArrayList<>(all.keySet())) {
            Take t = all.get(id);
            if (t == null) continue;
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null || !p.isAlive()) {
                all.remove(id);
                letGo(t);
                continue;
            }
            // The client holds them still. One that doesn't gets no scene, or it would be a way to walk about unhurt.
            if (!t.swapped && (p.position().distanceToSqr(t.stood) > Openings.STAYS * Openings.STAYS || Forms.isEvolved(p))) {
                cancel(p);
                continue;
            }
            double s = t.seconds(now), film = t.cut.film(s);
            if ((now - t.start) % 5 == 0) for (Mob m : t.level.getEntitiesOfClass(Mob.class, new AABB(t.nest).inflate(24, 12, 24))) if (m.getTarget() == p) m.setTarget(null);
            if (!t.swapped && s >= t.cut.clock(Sleep.SWAP)) swap(p, t);
            if (t.swapped && asleep(p)) young(p, t, film);
            if (s < t.cut.clock(Sleep.FREE)) continue;
            all.remove(id);
            letGo(t);
            if (t.swapped && Forms.isEvolved(p)) NestBlock.hatchedOnLand(p);
        }
    }

    /** Inside the shell and unseen, they get their body and lie in the middle of the Nest. */
    private static void swap(ServerPlayer p, Take t) {
        if (t.swapped) return;
        if (Forms.isEvolved(p)) { // a command gave them a body meanwhile
            cancel(p);
            return;
        }
        t.swapped = true;
        NestBlock.landBody(p, t.nest);
        Vec3 at = Vec3.atBottomCenterOf(t.nest).add(0, 0.4, 0);
        boolean fits = t.level.noCollision(p, p.getDimensions(p.getPose()).makeBoundingBox(at).deflate(0.02));
        Vec3 to = fits ? at : p.position();
        p.teleportTo(t.level, to.x, to.y, to.z, t.yaw, 0);
    }

    // ---- the young one ------------------------------------------------------------------------------------------------------

    /** One of the herd's young comes over while they are inside, looks in when the shell has a hole, and runs back when it falls. */
    private static void young(ServerPlayer p, Take t, double film) {
        if (!t.called && film >= Sleep.INSIDE) {
            t.called = true;
            call(t);
        }
        if (t.young == null) return;
        if (!t.young.isAlive() || t.young.isTame()) {
            t.young = null;
            return;
        }
        if (film >= Sleep.BREAKS) {
            letGo(t);
        } else if (Sleep.broken(film, t.pushes) >= 1 && !t.young.isNoAi()) {
            Vec3 at = face(t);
            if (at == null) {
                letGo(t);
                return;
            }
            float yaw = Mth.wrapDegrees(t.yaw + 180);
            t.young.getNavigation().stop();
            t.young.setNoAi(true);
            t.young.setDeltaMovement(Vec3.ZERO);
            t.young.moveTo(at.x, at.y, at.z, yaw, 8);
            t.young.setYHeadRot(yaw);
            t.young.setYBodyRot(yaw);
        } else if (!t.young.isNoAi() && t.young.tickCount % 20 == 0) {
            Vec3 at = t.ahead(4);
            t.young.getNavigation().moveTo(at.x, at.y, at.z, 1);
        }
    }

    /** Brings out a young one of the nearest herd that eats plants, a little way off. With no herd near, nobody comes. */
    private static void call(Take t) {
        for (Take o : TAKES.get().values()) if (o != t && o.level == t.level && o.nest.equals(t.nest) && o.young != null) return; // a friend's in the same shell: one is enough
        Vec3 nest = Vec3.atCenterOf(t.nest);
        CreatureEntity near = t.level.getEntitiesOfClass(CreatureEntity.class, new AABB(t.nest).inflate(HERD_FROM, 24, HERD_FROM),
                        c -> c.isAlive() && !c.isTame() && !c.isBaby() && c.getType() == Primordia.CREATURE.get() && c.genome().isPresent() && c.getTarget() == null && c.diet() == Diet.HERBIVORE)
                .stream().min(Comparator.comparingDouble(c -> c.distanceToSqr(nest))).orElse(null);
        if (near == null || face(t) == null) return;
        Vec3 toward = near.position().subtract(nest).multiply(1, 0, 1), way = toward.length() < 0.1 ? t.ahead(1).subtract(nest).multiply(1, 0, 1) : toward.normalize();
        Vec3 from = nest.add(way.scale(Math.min(10, Math.max(3, toward.length()))));
        BlockPos at = t.level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(from));
        if (!t.level.getFluidState(at.below()).isEmpty()) at = BlockPos.containing(face(t));
        CreatureEntity c = Primordia.CREATURE.get().create(t.level);
        if (c == null) return;
        c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, near.getYRot(), 0);
        c.setGenome(near.genome().orElseThrow());
        c.finalizeSpawn(t.level, t.level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null);
        c.setAge((int) (-dev.primordia.core.breeding.BreedingRules.GROWTH_TICKS * (1 - YOUNG)));
        c.setHealth(c.getMaxHealth());
        if (near.isPersistenceRequired()) c.setPersistenceRequired();
        if (!t.level.addFreshEntity(c)) return;
        t.young = c;
        t.parent = near;
    }

    /** Dry, level ground before the Nest for the young one to stand on, or null. */
    private static Vec3 face(Take t) {
        for (double far : FACES) {
            Vec3 at = stand(t.level, t.ahead(far));
            if (at != null) return at;
        }
        return null;
    }

    /** Dry ground with room over it here, a block higher or lower at most; or null. */
    private static Vec3 stand(ServerLevel level, Vec3 at) {
        BlockPos b = BlockPos.containing(at);
        for (int y = b.getY() + 1; y >= b.getY() - 1; y--) {
            BlockPos on = new BlockPos(b.getX(), y, b.getZ());
            if (!level.getBlockState(on.below()).isFaceSturdy(level, on.below(), net.minecraft.core.Direction.UP) || !level.getFluidState(on).isEmpty()) continue;
            if (level.getBlockState(on).getCollisionShape(level, on).isEmpty() && level.getBlockState(on.above()).getCollisionShape(level, on.above()).isEmpty()) return new Vec3(at.x, y, at.z);
        }
        return null;
    }

    /**
     * The way the young one jumps from {@code from}: straight back, or as near to that as has dry ground to land on and run over.
     * Out of water it would leap high before the player's eyes. Null if there is none. Public for game tests.
     */
    public static Vec3 wayOff(ServerLevel level, Vec3 from, Vec3 back) {
        for (int turn : new int[]{0, 40, -40, 80, -80, 115, -115}) {
            Vec3 way = back.yRot((float) Math.toRadians(turn));
            if (stand(level, from.add(way.scale(1.5))) != null && stand(level, from.add(way.scale(3))) != null && stand(level, from.add(way.scale(4.5))) != null) return way;
        }
        return null;
    }

    /** Until the logo is gone it steps up a block and no higher: a body made for jumping would sail across the view at every bank. */
    private static void keepLow(CreatureEntity c) {
        var jump = c.getAttribute(Attributes.JUMP_STRENGTH);
        if (jump == null || jump.getValue() <= STEP_UP) return;
        jump.addOrUpdateTransientModifier(new AttributeModifier(LOW, STEP_UP - jump.getValue(), AttributeModifier.Operation.ADD_VALUE));
        dev.primordia.neoforge.clock.WorldClock.later(c.getServer(), 140, () -> jump.removeModifier(LOW));
    }

    /** The young one jumps back, and runs to its own. */
    private static void letGo(Take t) {
        CreatureEntity c = t.young;
        t.young = null;
        if (c == null || !c.isAlive()) return;
        c.setNoAi(false);
        keepLow(c);
        Vec3 way = wayOff(t.level, c.position(), t.ahead(1).subtract(t.ahead(0)));
        if (way != null) {
            c.setDeltaMovement(way.x * 0.35, 0.34, way.z * 0.35);
            c.hurtMarked = true;
        }
        Vec3 dry = way == null ? null : c.position().add(way.scale(4.5));
        CreatureEntity parent = t.parent;
        // Along the dry ground first, and home from there.
        if (dry != null) dev.primordia.neoforge.clock.WorldClock.later(t.level.getServer(), 12, () -> {
            if (c.isAlive()) c.getNavigation().moveTo(dry.x, dry.y, dry.z, 1.35);
        });
        dev.primordia.neoforge.clock.WorldClock.later(t.level.getServer(), dry == null ? 22 : 60, () -> {
            if (c.isAlive() && parent != null && parent.isAlive() && parent.level() == c.level()) c.getNavigation().moveTo(parent, 1.35);
        });
    }

    // ---- ending early -------------------------------------------------------------------------------------------------------

    /** Ends a player's scene now. If they hadn't changed yet, nothing has happened and they may choose again. */
    static void cancel(ServerPlayer p) {
        Take t = TAKES.get().remove(p.getUUID());
        if (t == null) return;
        letGo(t);
        SleepPayload msg = SleepPayload.over(p.getId());
        if (p.serverLevel() != t.level) Net.send(p, msg);
        for (ServerPlayer o : t.level.players()) Net.send(o, msg);
    }

    /** Ends a player's scene now, with its result. */
    static void finish(ServerPlayer p) {
        Take t = TAKES.get().get(p.getUUID());
        if (t == null) return;
        if (p.isAlive() && p.serverLevel() == t.level) swap(p, t);
        if (TAKES.get().remove(p.getUUID()) == null) return;
        letGo(t);
        if (t.swapped && Forms.isEvolved(p)) NestBlock.hatchedOnLand(p);
        SleepPayload msg = SleepPayload.over(p.getId());
        for (ServerPlayer o : t.level.players()) if (o != p) Net.send(o, msg);
    }
}
