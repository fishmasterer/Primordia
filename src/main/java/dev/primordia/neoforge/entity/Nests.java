package dev.primordia.neoforge.entity;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.Primordia;
import net.minecraft.ChatFormatting;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.List;

/** Each player's home Nest: the one they placed or claimed last. Creatures that don't fit the pack wait there. */
public final class Nests {
    private Nests() {}

    public static void setHome(ServerPlayer p, NestBlockEntity nest) {
        if (nest.getLevel() == null) return;
        p.setData(Primordia.HOME, List.of(GlobalPos.of(nest.getLevel().dimension(), nest.getBlockPos())));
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
        p.setRespawnPosition(p.serverLevel().dimension(), pos.above(), p.getYRot(), true, false);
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
                && p.getRespawnPosition().equals(pos.above());
        if (respawnedHere && next != null) p.setRespawnPosition(next.dimension(), next.pos().above(), p.getYRot(), true, false);
    }

    /** True if the player's home Nest has room for one more waiting creature. */
    public static boolean hasRoom(ServerPlayer p) {
        NestBlockEntity nest = home(p);
        return nest != null && nest.herdSize() < nest.herdCapacity();
    }

    /** Sends a creature you've befriended to wait at your home Nest. False if there is no Nest or it's full. */
    public static boolean sendHome(ServerPlayer p, CreatureEntity c) {
        NestBlockEntity nest = home(p);
        if (nest == null || !nest.store(c)) return false;
        Notify.chat(p, Notify.Tone.NEWS, "entity.nests.doesn_t_fit_in", c.getName().getString(), nest.herdSize(), nest.herdCapacity());
        return true;
    }
}
