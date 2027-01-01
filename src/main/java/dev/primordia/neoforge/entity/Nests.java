package dev.primordia.neoforge.entity;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.Primordia;
import net.minecraft.ChatFormatting;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Each player's home Nest: their first, or the one they chose with "Make this my home" (or reached on a migration).
 * Their other Nests are outposts, capped one level below the home. Creatures that don't fit the pack go to storage.
 */
public final class Nests {
    private Nests() {}

    public static void setHome(ServerPlayer p, NestBlockEntity nest) {
        if (nest.getLevel() == null) return;
        p.setData(Primordia.HOME, List.of(GlobalPos.of(nest.getLevel().dimension(), nest.getBlockPos())));
    }

    /** True if {@code nest} is the player's home Nest. */
    public static boolean isHome(ServerPlayer p, NestBlockEntity nest) {
        List<GlobalPos> home = p.getData(Primordia.HOME);
        return nest.getLevel() != null && !home.isEmpty() && home.get(0).equals(GlobalPos.of(nest.getLevel().dimension(), nest.getBlockPos()));
    }

    /** True if the player has a home Nest that is still standing. */
    public static boolean hasHome(ServerPlayer p) {
        List<GlobalPos> home = p.getData(Primordia.HOME);
        if (home.isEmpty()) return false;
        return dev.primordia.neoforge.nest.NestLedger.has(p.server, home.get(0)) || home(p) != null;
    }

    /** The home Nest's level as the Nest list last saw it, or 0 if it isn't known. */
    public static int homeLevel(ServerPlayer p) {
        List<GlobalPos> home = p.getData(Primordia.HOME);
        return home.isEmpty() ? 0 : dev.primordia.neoforge.nest.NestLedger.level(p.server, home.get(0));
    }

    /** The player's home Nest, loading its chunk if needed; null if they have none or it was broken. */
    @Nullable
    public static NestBlockEntity home(ServerPlayer p) {
        List<GlobalPos> home = p.getData(Primordia.HOME);
        if (home.isEmpty()) return null;
        GlobalPos pos = home.get(0);
        var level = p.server.getLevel(pos.dimension());
        if (level == null) return null;
        level.getChunk(pos.pos()); // a rare event, so loading the chunk is fine
        return level.getBlockEntity(pos.pos()) instanceof NestBlockEntity nest && nest.isOwner(p) ? nest : null;
    }

    /** Makes the Nest at {@code pos} (in the player's level) where they respawn. */
    public static void respawnAt(ServerPlayer p, net.minecraft.core.BlockPos pos) {
        p.setRespawnPosition(p.serverLevel().dimension(), respawnSpot(p.serverLevel(), pos), p.getYRot(), true, false);
    }

    /**
     * Where a player comes back at the Nest at {@code pos}: on top of it, or beside the pole once a Totem stands on it
     * (inside the pole there is no room, and the game would send them to world spawn).
     */
    public static net.minecraft.core.BlockPos respawnSpot(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos) {
        return NestBlock.totemAbove(level, pos) ? dev.primordia.neoforge.tribe.CampSleep.respawnSpot(level, pos) : pos.above();
    }

    public static void register() {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(Nests::respawning);
    }

    /**
     * The game couldn't use the saved respawn spot (a sleeping nest was woven on it at night, the Totem stands in it, or
     * something was built there) and would send the player to world spawn. If one of their own Nests is right there,
     * they come back at it instead, and it stays their respawn (Sky, tribe playtest, Dec 2026).
     */
    private static void respawning(net.neoforged.neoforge.event.entity.player.PlayerRespawnPositionEvent e) {
        if (e.isFromEndFight() || !e.getOriginalDimensionTransition().missingRespawnBlock()) return;
        if (!(e.getEntity() instanceof ServerPlayer p) || p.getRespawnPosition() == null) return;
        var level = p.server.getLevel(p.getRespawnDimension());
        if (level == null) return;
        var nest = nestNear(level, p, p.getRespawnPosition());
        if (nest == null) return;
        var spot = freeSpot(level, nest);
        if (spot == null) return;
        var old = e.getOriginalDimensionTransition();
        e.setDimensionTransition(new net.minecraft.world.level.portal.DimensionTransition(level,
                new net.minecraft.world.phys.Vec3(spot.getX() + 0.5, spot.getY() + 0.1, spot.getZ() + 0.5),
                net.minecraft.world.phys.Vec3.ZERO, p.getRespawnAngle(), 0, old.postDimensionTransition()));
        p.setRespawnPosition(level.dimension(), spot, p.getRespawnAngle(), true, false);
        e.setCopyOriginalSpawnPosition(true);
    }

    /** Whether one of the player's own Nests is at or just round a place. */
    public static boolean ownNear(net.minecraft.server.level.ServerLevel level, ServerPlayer p, net.minecraft.core.BlockPos at) { return nestNear(level, p, at) != null; }

    /** The player's own Nest at or just round {@code at} (the respawn spot sits on top of it, or beside its Totem). */
    @Nullable
    static NestBlockEntity nestNear(net.minecraft.server.level.ServerLevel level, ServerPlayer p, net.minecraft.core.BlockPos at) {
        level.getChunk(at); // a rare event, so loading the chunk is fine
        NestBlockEntity best = null;
        for (var q : net.minecraft.core.BlockPos.betweenClosed(at.offset(-3, -2, -3), at.offset(3, 1, 3))) {
            if (level.getBlockEntity(q) instanceof NestBlockEntity n && n.isOwner(p)
                    && (best == null || q.distSqr(at) < best.getBlockPos().distSqr(at))) best = n;
        }
        return best;
    }

    /** Where the player can stand up at {@code nest} right now: the usual spot if it is free, else another round it. */
    @Nullable
    public static net.minecraft.core.BlockPos freeSpot(net.minecraft.server.level.ServerLevel level, NestBlockEntity nest) {
        var pos = nest.getBlockPos();
        var spot = respawnSpot(level, pos);
        if (standable(level, spot)) return spot;
        for (var q : net.minecraft.core.BlockPos.withinManhattan(pos, 3, 2, 3)) {
            if (!q.equals(pos) && standable(level, q)) return q.immutable();
        }
        // On the seabed there is no dry spot: they come back in the water over it.
        if (nest.place() == dev.primordia.core.dwell.Dwelling.WATER)
            for (var q : net.minecraft.core.BlockPos.withinManhattan(pos, 3, 2, 3)) if (!q.equals(pos) && swimmable(level, q)) return q.immutable();
        return null;
    }

    /** Open water with room for a body. */
    private static boolean swimmable(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos q) {
        for (var p : new net.minecraft.core.BlockPos[]{q, q.above()})
            if (!level.getFluidState(p).is(net.minecraft.tags.FluidTags.WATER) || !level.getBlockState(p).getCollisionShape(level, p).isEmpty()) return false;
        return true;
    }

    /** True if the game would let a player respawn standing at {@code q}: room for the body, and no falling. */
    public static boolean standable(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos q) {
        var at = level.getBlockState(q);
        var above = level.getBlockState(q.above());
        var below = level.getBlockState(q.below());
        return at.getBlock().isPossibleToRespawnInThis(at) && above.getBlock().isPossibleToRespawnInThis(above)
                && !below.getCollisionShape(level, q.below()).isEmpty() && below.getFluidState().isEmpty();
    }

    /**
     * A Nest was broken. If its owner respawned there, they now respawn at their home Nest, or else their nearest other
     * Nest, so breaking one of two Nests never leaves them coming back to an empty spot (or world spawn).
     */
    public static void nestBroken(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos, @Nullable java.util.UUID owner) {
        if (owner == null || !(level.getServer().getPlayerList().getPlayer(owner) instanceof ServerPlayer p)) return;
        GlobalPos broken = GlobalPos.of(level.dimension(), pos);
        List<GlobalPos> home = p.getData(Primordia.HOME);
        boolean homeBroken = home.isEmpty() || home.get(0).equals(broken);
        GlobalPos next = homeBroken ? dev.primordia.neoforge.nest.NestLedger.nearest(p).orElse(null) : home.get(0);
        if (homeBroken) p.setData(Primordia.HOME, next == null ? List.<GlobalPos>of() : List.of(next));
        boolean respawnedHere = p.getRespawnPosition() != null && p.getRespawnDimension().equals(level.dimension())
                && p.getRespawnPosition().closerThan(pos, 4); // on the Nest, or beside its Totem
        if (respawnedHere && next != null) {
            var nextLevel = p.server.getLevel(next.dimension());
            p.setRespawnPosition(next.dimension(), nextLevel != null ? respawnSpot(nextLevel, next.pos()) : next.pos().above(), p.getYRot(), true, false);
        }
    }

    /** True if the player has a Nest (storage opens at a Nest) and their creature storage has room for one more. */
    public static boolean hasRoom(ServerPlayer p) {
        return !p.getData(Primordia.HOME).isEmpty() && dev.primordia.neoforge.nest.CreatureStorage.get(p.server).hasRoom(p.getUUID());
    }

    /** Sends a creature you've befriended into your storage. False if storage is full. */
    public static boolean sendHome(ServerPlayer p, CreatureEntity c) {
        var storage = dev.primordia.neoforge.nest.CreatureStorage.get(p.server);
        dev.primordia.neoforge.nest.BoxMarks.fresh(c);
        if (!dev.primordia.neoforge.nest.CreatureStorage.store(p, c, false)) return false;
        Notify.event(p, "pack", c.genome(), "entity.nests.doesn_t_fit_in", c.getName().getString(), storage.size(p.getUUID()), dev.primordia.neoforge.nest.CreatureStorage.CAPACITY);
        return true;
    }
}
