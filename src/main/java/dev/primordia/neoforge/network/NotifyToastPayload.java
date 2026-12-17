package dev.primordia.neoforge.network;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: a toast for something earned or unlocked ({@code util.Notify.toast}). */
public record NotifyToastPayload(Component title, Component detail) implements CustomPacketPayload {
    public static final Type<NotifyToastPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "notify_toast"));
    public static final StreamCodec<RegistryFriendlyByteBuf, NotifyToastPayload> STREAM_CODEC = StreamCodec.composite(
            ComponentSerialization.STREAM_CODEC, NotifyToastPayload::title,
            ComponentSerialization.STREAM_CODEC, NotifyToastPayload::detail,
            NotifyToastPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
