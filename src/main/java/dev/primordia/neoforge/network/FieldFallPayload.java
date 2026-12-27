package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: this player has fallen in a battle, and watches the rest of it. */
public record FieldFallPayload() implements CustomPacketPayload {
    public static final Type<FieldFallPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "field_fall"));
    public static final StreamCodec<FriendlyByteBuf, FieldFallPayload> STREAM_CODEC = StreamCodec.unit(new FieldFallPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
