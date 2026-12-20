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
        if (!dev.primordia.neoforge.nest.CreatureStorage.store(p, c, false)) return false;
        Notify.event(p, "pack", "entity.nests.doesn_t_fit_in", c.getName().getString(), storage.size(p.getUUID()), dev.primordia.neoforge.nest.CreatureStorage.CAPACITY);
        return true;
    }
}
