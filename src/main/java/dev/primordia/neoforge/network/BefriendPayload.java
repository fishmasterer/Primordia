package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: how a wild creature took what this player did, or that it trusts them now.
 *
 * @param creature its entity id
 * @param what     one of the numbers here
 * @param species  for {@link #TRUST}, its species' name
 * @param place    for {@link #TRUST}, the translation key of the land it is from
 * @param name     for {@link #TRUST}, a name to offer if this player may name it, or ""
 */
public record BefriendPayload(int creature, int what, String species, String place, String name) implements CustomPacketPayload {
    /** The right answer; the right one at the wrong moment; a wrong one; a shy one has calmed down; it trusts you; a hungry alpha found nothing on you that it eats. */
    public static final int RIGHT = 0, EARLY = 1, WRONG = 2, SETTLED = 3, TRUST = 4, NO_FOOD = 5;

    public BefriendPayload(int creature, int what) { this(creature, what, "", "", ""); }

    public static final Type<BefriendPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "befriend"));
    public static final StreamCodec<ByteBuf, BefriendPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BefriendPayload::creature, ByteBufCodecs.VAR_INT, BefriendPayload::what,
            ByteBufCodecs.STRING_UTF8, BefriendPayload::species, ByteBufCodecs.STRING_UTF8, BefriendPayload::place, ByteBufCodecs.STRING_UTF8, BefriendPayload::name,
            BefriendPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
