package dev.primordia.neoforge.moment;

import dev.primordia.core.moment.Cut;
import dev.primordia.core.moment.Opening;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.OpeningPayload;
import dev.primordia.neoforge.tidepool.TidePool;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The server's side of the ship that takes a player who begins in the sea ({@link Opening}, {@code docs/opening.md}). Clients
 * draw it all from one message; the server only keeps the time. At {@link Opening#SWAP}, when the player's screen is dark, it
 * puts their things aside and makes them a Spawnling in the pool, exactly as the sea start always did. Until the scene ends
 * nothing can touch them or their Nest. Leaving in the middle finishes it at once, so they come back in the water. If the
 * server crashes before the swap, nothing has happened yet and the Nest offers the choice again.
 */
public final class Openings {
    private Openings() {}

    /** How far off the ship is sent to others, in blocks, and how far a player may be from where they chose until it has them. */
    static final double SEEN_FROM = 256, STAYS = 6;
    /** How far round the pool's nearest water to look for its deepest, so the stone has room to sink. */
    private static final int DEEPER = 5, DEEPEST = 12;

    /** One player's scene. */
    static final class Take {
        final ServerLevel level;
        final BlockPos nest, bed;
        final double water;
        final Cut cut;
        final boolean shortened, open, there;
        /** Where the player stood when they chose. */
        final Vec3 stood;
        int start;
        boolean swapped;

        Take(ServerLevel level, BlockPos nest, BlockPos bed, double water, boolean shortened, boolean open, boolean there, Vec3 stood, int start) {
            this.level = level;
            this.nest = nest;
            this.bed = bed;
            this.water = water;
            this.shortened = shortened;
            this.open = open;
            this.there = there;
            this.cut = Opening.cut(shortened ? Opening.Length.SHORT : Opening.Length.FULL, open, there);
            this.stood = stood;
            this.start = start;
        }

        double seconds(int now) { return (now - start) / 20.0; }
    }

    private static final ServerScoped<Map<UUID, Take>> TAKES = ServerScoped.of(HashMap::new); // memory-only: see the class comment

    public static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((ServerTickEvent.Post e) -> {
            tick(e.getServer());
            Sleeps.tick(e.getServer());
        });
        bus.addListener(EventPriority.HIGHEST, (LivingIncomingDamageEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && taken(p)) e.setCanceled(true);
        });
        bus.addListener((LivingChangeTargetEvent e) -> {
            if (e.getNewAboutToBeSetTarget() instanceof ServerPlayer p && taken(p)) e.setCanceled(true);
        });
        bus.addListener(EventPriority.HIGHEST, (AttackEntityEvent e) -> still(e.getEntity(), e));
        bus.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.RightClickBlock e) -> still(e.getEntity(), e));
        bus.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.LeftClickBlock e) -> still(e.getEntity(), e));
        bus.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.RightClickItem e) -> still(e.getEntity(), e));
        bus.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.EntityInteract e) -> still(e.getEntity(), e));
        bus.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.EntityInteractSpecific e) -> still(e.getEntity(), e));
        bus.addListener(EventPriority.HIGHEST, (BlockEvent.BreakEvent e) -> {
            if (e.getLevel() instanceof ServerLevel l && inUse(l, e.getPos())) e.setCanceled(true);
        });
        bus.addListener((ExplosionEvent.Detonate e) -> {
            if (e.getLevel() instanceof ServerLevel l) e.getAffectedBlocks().removeIf(b -> inUse(l, b));
        });
        bus.addListener(EventPriority.HIGHEST, (PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                finish(p);
                Sleeps.finish(p);
            }
        });
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                cancel(p);
                Sleeps.cancel(p);
            }
        });
    }

    private static void still(Entity who, ICancellableEvent e) {
        if (who instanceof ServerPlayer p && taken(p)) e.setCanceled(true);
    }

    private static Map<UUID, Take> takes(MinecraftServer server) { return TAKES.get(); }

    /** Whether an opening has this player: the ship, from their choice until the stone breaks open, or the long sleep ({@link Sleeps}). */
    public static boolean taken(ServerPlayer p) { return takes(p.server).containsKey(p.getUUID()) || Sleeps.asleep(p); }

    /** Whether a scene is playing at the Nest at {@code pos}. */
    static boolean inUse(ServerLevel level, BlockPos pos) {
        if (Sleeps.inUse(level, pos)) return true;
        Map<UUID, Take> all = takes(level.getServer());
        if (all.isEmpty()) return false;
        for (Take t : all.values()) if (t.level == level && t.nest.equals(pos)) return true;
        return false;
    }

    /**
     * Brings the ship for a player who chose the sea at this Nest. If it is already coming there for a friend, they go together.
     *
     * @return false if they get no scene: they asked for none, their client can't show it, or there is no pool
     */
    public static boolean begin(ServerPlayer p, BlockPos nest, Opening.Length length) {
        if (length == Opening.Length.OFF || taken(p) || !p.connection.hasChannel(OpeningPayload.TYPE)) return false;
        return bring(p, nest, length);
    }

    /** {@link #begin} for any player, whatever their client can show. Public for game tests. */
    public static boolean bring(ServerPlayer p, BlockPos nest, Opening.Length length) {
        ServerLevel level = p.serverLevel();
        Optional<BlockPos> pool = TidePool.seaSpot(p, nest);
        if (pool.isEmpty() || Forms.isEvolved(p)) return false;
        boolean shortened = length == Opening.Length.SHORT;
        int now = p.server.getTickCount();
        Take first = coming(level, nest, shortened, now);
        if (first != null) {
            put(p, new Take(level, first.nest, first.bed, first.water, shortened, first.open, first.there, p.position(), first.start));
            return true;
        }
        BlockPos bed = deepest(level, pool.get()), top = bed;
        while (level.getFluidState(top.above()).is(net.minecraft.tags.FluidTags.WATER) && top.getY() - bed.getY() < 64) top = top.above();
        put(p, new Take(level, nest.immutable(), bed, top.getY() + level.getFluidState(top).getOwnHeight(), shortened, openSky(level, nest), Watching.over(p, nest), p.position(), now));
        return true;
    }

    private static void put(ServerPlayer p, Take t) {
        p.stopRiding();
        p.closeContainer();
        takes(p.server).put(p.getUUID(), t);
        tell(p, t);
    }

    /** The scene a friend can still join at this Nest: the same length, and nobody has left the ground yet. */
    private static Take coming(ServerLevel level, BlockPos nest, boolean shortened, int now) {
        for (Take t : takes(level.getServer()).values())
            if (t.level == level && t.nest.equals(nest) && t.shortened == shortened && !t.swapped && t.seconds(now) < t.cut.clock(Opening.LIFT)) return t;
        return null;
    }

    /** The sea start with no scene. Their things wait in the Nest all the same. False if the pool is gone, with nothing changed. */
    public static boolean without(ServerPlayer p, BlockPos nest) {
        if (!NestBlock.hatchInSea(p, nest)) return false;
        LeftThings.leave(p);
        return true;
    }

    /** The deepest open water a few steps from the pool's nearest; the lowest block of it. */
    static BlockPos deepest(ServerLevel level, BlockPos pool) {
        BlockPos best = pool;
        int most = 0;
        for (BlockPos at : BlockPos.betweenClosed(pool.offset(-DEEPER, 0, -DEEPER), pool.offset(DEEPER, 0, DEEPER))) {
            if (!level.getFluidState(at).is(net.minecraft.tags.FluidTags.WATER)) continue;
            BlockPos low = at.immutable();
            while (pool.getY() - low.getY() < DEEPEST && level.getFluidState(low.below()).isSource() && level.getFluidState(low.below()).is(net.minecraft.tags.FluidTags.WATER)) low = low.below();
            // Deeper is better, and of two as deep the nearer; a wall or kelp right beside it would be all the player sees.
            int room = 0;
            for (BlockPos by : BlockPos.betweenClosed(low.offset(-1, 1, -1), low.offset(1, 1, 1))) if (level.getBlockState(by).is(Blocks.WATER)) room++;
            int worth = (pool.getY() - low.getY()) * 8 + room * 3 - (int) Math.sqrt(at.distSqr(pool));
            if (worth > most) {
                most = worth;
                best = low;
            }
        }
        return best;
    }

    /** Whether the ship has open sky over the Nest. Under a roof, in a cave or without a sky, the scene stays in the player's own eyes. */
    static boolean openSky(ServerLevel level, BlockPos nest) {
        if (!level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) return false;
        for (int dx = -2; dx <= 2; dx += 2) for (int dz = -2; dz <= 2; dz += 2)
            if (level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, nest.getX() + dx, nest.getZ() + dz) > nest.getY() + 3) return false;
        return true;
    }

    /** Sends the scene to the player and to everyone near enough to see the ship. */
    private static void tell(ServerPlayer p, Take t) {
        OpeningPayload msg = new OpeningPayload(p.getId(), t.nest, new Vec3(t.bed.getX() + 0.5, t.water, t.bed.getZ() + 0.5), t.bed.getY(), t.shortened, t.open, t.there,
                p.server.getTickCount() - t.start);
        for (ServerPlayer o : t.level.players()) if (o == p || o.distanceToSqr(Vec3.atCenterOf(t.nest)) < SEEN_FROM * SEEN_FROM) Net.send(o, msg);
    }

    /** The player held the skip key: straight to the splash. */
    public static void skip(ServerPlayer p) {
        Sleeps.skip(p);
        Take t = takes(p.server).get(p.getUUID());
        if (t == null) return;
        int now = p.server.getTickCount();
        double splash = t.cut.clock(Opening.SPLASH);
        if (t.seconds(now) >= splash) return;
        swap(p, t);
        if (!taken(p)) return;
        t.start = now - (int) Math.round(splash * 20);
        tell(p, t);
    }

    static void tick(MinecraftServer server) {
        Map<UUID, Take> all = takes(server);
        if (all.isEmpty()) return;
        int now = server.getTickCount();
        for (UUID id : new ArrayList<>(all.keySet())) {
            Take t = all.get(id);
            if (t == null) continue; // taken along or finished by another's turn
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null || !p.isAlive()) {
                all.remove(id);
                continue;
            }
            double s = t.seconds(now), film = t.cut.film(s);
            // The client holds them still. One that doesn't gets no scene, or it would be a way to walk about unhurt.
            if (!t.swapped && (p.position().distanceToSqr(t.stood) > STAYS * STAYS || Forms.isEvolved(p))) {
                cancel(p);
                continue;
            }
            if ((now - t.start) % 5 == 0 && film < Opening.LIFT + 10) hush(p, t);
            if (!t.swapped && s >= t.cut.clock(Opening.SWAP)) swap(p, t);
            if (s < t.cut.clock(Opening.FREE)) continue;
            all.remove(id);
            if (t.swapped && Forms.isEvolved(p)) TidePool.firstWords(p);
        }
    }

    /** Creatures round about stand still and look up at it, and nothing hunts the player. */
    private static void hush(ServerPlayer p, Take t) {
        Vec3 up = Vec3.atCenterOf(t.nest).add(0, 34, 0);
        AABB near = new AABB(t.nest).inflate(40, 16, 40);
        for (Mob m : t.level.getEntitiesOfClass(Mob.class, near)) {
            if (m.getTarget() == p) m.setTarget(null);
            if (m instanceof OwnableEntity o && o.getOwnerUUID() != null) continue; // somebody's, and maybe at work
            if (!t.open || !(m instanceof CreatureEntity || m instanceof net.minecraft.world.entity.animal.Animal)) continue;
            m.getNavigation().stop();
            m.getLookControl().setLookAt(up.x, up.y, up.z, 12, 60);
        }
    }

    /** What the scene hides: their things stay behind, and they are a Spawnling on the bed of the pool. */
    private static void swap(ServerPlayer p, Take t) {
        if (t.swapped) return;
        if (Forms.isEvolved(p)) { // a command gave them a body meanwhile
            cancel(p);
            return;
        }
        t.swapped = true;
        LeftThings.leave(p);
        if (!NestBlock.hatchInSea(p, t.nest)) {
            // The water went away while the ship was here. It lets them down at the Nest instead.
            takes(p.server).remove(p.getUUID());
            NestBlock.hatchOnLand(p, t.nest);
            LeftThings.giveBack(p, t.nest);
            over(p, t);
            return;
        }
        if (t.level.getFluidState(t.bed).is(net.minecraft.tags.FluidTags.WATER)) {
            TidePool.set(p, TidePool.data(p).withPool(Optional.of(GlobalPos.of(t.level.dimension(), t.bed))));
            p.teleportTo(t.level, t.bed.getX() + 0.5, t.bed.getY() + 0.3, t.bed.getZ() + 0.5, p.getYRot(), p.getXRot());
        }
    }

    /** Ends a player's scene now. If the ship hadn't taken them yet, nothing has happened and they may choose again. */
    private static void cancel(ServerPlayer p) {
        Take t = takes(p.server).remove(p.getUUID());
        if (t != null) over(p, t);
    }

    /** Tells the player, and everyone who may be watching, that the scene stopped. */
    private static void over(ServerPlayer p, Take t) {
        OpeningPayload msg = OpeningPayload.over(p.getId());
        if (p.serverLevel() != t.level) Net.send(p, msg);
        for (ServerPlayer o : t.level.players()) Net.send(o, msg);
    }

    /** Ends a player's scene now, with its result. */
    private static void finish(ServerPlayer p) {
        Take t = takes(p.server).get(p.getUUID());
        if (t == null) return;
        if (p.isAlive() && p.serverLevel() == t.level) swap(p, t);
        takes(p.server).remove(p.getUUID());
    }
}
