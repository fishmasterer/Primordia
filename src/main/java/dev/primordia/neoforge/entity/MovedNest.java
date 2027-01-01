package dev.primordia.neoforge.entity;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.nest.NestLevels;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.nest.NestUpgrades;
import dev.primordia.neoforge.util.Notify;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * What a picked-up Nest keeps: the level it earned, whose it is, and whether it was their home (docs/nest.md, "Moving a
 * Nest"). Only its owner can place it, so a grown Nest can't be handed on. A level 1 Nest keeps nothing and is a plain one.
 */
public record MovedNest(int level, UUID owner, String name, boolean home) {
    public static final Codec<MovedNest> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("level").forGetter(MovedNest::level),
            UUIDUtil.CODEC.fieldOf("owner").forGetter(MovedNest::owner),
            Codec.STRING.optionalFieldOf("name", "").forGetter(MovedNest::name),
            Codec.BOOL.optionalFieldOf("home", false).forGetter(MovedNest::home)).apply(i, MovedNest::new));
    public static final StreamCodec<ByteBuf, MovedNest> STREAM = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, MovedNest::level, UUIDUtil.STREAM_CODEC, MovedNest::owner,
            ByteBufCodecs.STRING_UTF8, MovedNest::name, ByteBufCodecs.BOOL, MovedNest::home, MovedNest::new);

    /** What a stack carries, or null for a plain Nest. */
    @Nullable
    public static MovedNest of(ItemStack stack) {
        return stack.get(Primordia.MOVED_NEST.get());
    }

    /** Writes on a dropped Nest what {@code nest} earned. */
    static void mark(ItemStack drop, NestBlockEntity nest) {
        if (nest.owner() == null || nest.earnedLevel() <= 1) return;
        drop.set(Primordia.MOVED_NEST.get(), new MovedNest(nest.earnedLevel(), nest.owner(), nest.ownerName(), nest.leftAsHome()));
    }

    /** Its owner has placed it, and owns the Nest it became: it takes its level, and its place as their home, back. */
    void settle(ServerPlayer p, NestBlockEntity nest) {
        if (!owner.equals(p.getUUID())) return;
        if (!Nests.isHome(p, nest) && NestLevels.homeAgain(home, level, Nests.homeLevel(p))) NestUpgrades.makeHome(p, nest);
        nest.earn(level);
        rise(p, nest);
        if (nest.nestLevel() < nest.earnedLevel())
            Notify.event(p, "nest", "nest.moved.held_back", nest.nestLevel(), nest.earnedLevel());
    }

    /** Brings a Nest up to what it earned, as far as its owner may have it now. True if it rose. */
    public static boolean rise(ServerPlayer p, NestBlockEntity nest) {
        if (!nest.isOwner(p) || nest.nestLevel() >= nest.earnedLevel()) return false;
        int level = NestLevels.standing(nest.earnedLevel(), Evolution.get(p).level(), Nests.isHome(p, nest), Nests.homeLevel(p));
        if (level <= nest.nestLevel()) return false;
        nest.setNestLevel(level);
        return true;
    }
}
