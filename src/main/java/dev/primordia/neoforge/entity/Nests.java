package dev.primordia.neoforge.entity;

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

    /** True if the player's home Nest has room for one more waiting creature. */
    public static boolean hasRoom(ServerPlayer p) {
        NestBlockEntity nest = home(p);
        return nest != null && nest.herdSize() < NestBlockEntity.HERD_CAPACITY;
    }

    /** Sends a creature you've befriended to wait at your home Nest. False if there is no Nest or it's full. */
    public static boolean sendHome(ServerPlayer p, CreatureEntity c) {
        NestBlockEntity nest = home(p);
        if (nest == null || !nest.store(c)) return false;
        p.sendSystemMessage(Component.literal(c.getName().getString() + " doesn't fit in your pack, so it heads to your Nest ("
                + nest.herdSize() + "/" + NestBlockEntity.HERD_CAPACITY + " waiting). Sneak and right-click the Nest to call it out.")
                .withStyle(ChatFormatting.GREEN));
        return true;
    }
}
