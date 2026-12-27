package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → its own player only: how dried out their body is (0 to 1), and what the light does to their sight
 * ({@code Elements.Sense}). Sent when either changes.
 */
public record ElementsPayload(float dry, String sense) implements CustomPacketPayload {
    public static final Type<ElementsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "elements"));

    public static final StreamCodec<ByteBuf, ElementsPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT, ElementsPayload::dry,
            ByteBufCodecs.stringUtf8(16), ElementsPayload::sense,
            ElementsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
