package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: a troop's blow is about to land on this player, for the curve on the side it comes from.
 *
 * @param from the troop's entity id
 * @param in   ticks until it lands
 * @param step whether to step away from it, and not guard
 */
public record FieldBlowPayload(int from, int in, boolean step) implements CustomPacketPayload {
    public static final Type<FieldBlowPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "field_blow"));
    public static final StreamCodec<FriendlyByteBuf, FieldBlowPayload> STREAM_CODEC = StreamCodec.of((b, p) -> b.writeVarInt(p.from).writeVarInt(p.in).writeBoolean(p.step),
            b -> new FieldBlowPayload(b.readVarInt(), b.readVarInt(), b.readBoolean()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
