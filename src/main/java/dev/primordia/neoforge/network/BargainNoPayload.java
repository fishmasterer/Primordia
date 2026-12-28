package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: why a deal offered at the bargaining table ({@link BargainOfferPayload}) didn't go through. The table shows it, as it covers the action bar. */
public record BargainNoPayload(Component why) implements CustomPacketPayload {
    public static final Type<BargainNoPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "bargain_no"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BargainNoPayload> STREAM_CODEC = StreamCodec.composite(ComponentSerialization.STREAM_CODEC, BargainNoPayload::why, BargainNoPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
