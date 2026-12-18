package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Server → client: a list or status readout ({@code util.Notify.Readout}) shown on its own small screen instead of as
 * a wall of chat: a title and lines, where a line's click events (a "[Make steward]" button) still work. {@code skin}
 * names the UI kit skin ("hall", "totem", "journal").
 */
public record ReadoutPayload(String skin, Component title, List<Component> lines) implements CustomPacketPayload {
    public static final Type<ReadoutPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "readout"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ReadoutPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, ReadoutPayload::skin,
            ComponentSerialization.STREAM_CODEC, ReadoutPayload::title,
            ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list(256)), ReadoutPayload::lines,
            ReadoutPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
