package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: a line for the Journal's News page ({@code util.Notify.news}), shown on the action bar too when
 * {@code bar} is set. This is how a message that is worth scrolling back to stays out of chat.
 */
public record NotifyNewsPayload(Component text, boolean bar) implements CustomPacketPayload {
    public static final Type<NotifyNewsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "notify_news"));
    public static final StreamCodec<RegistryFriendlyByteBuf, NotifyNewsPayload> STREAM_CODEC = StreamCodec.composite(
            ComponentSerialization.STREAM_CODEC, NotifyNewsPayload::text,
            ByteBufCodecs.BOOL, NotifyNewsPayload::bar,
            NotifyNewsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
