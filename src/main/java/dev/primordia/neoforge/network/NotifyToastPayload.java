package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Server → client: a toast for something earned or unlocked ({@code util.Notify.toast}). Toasts with the same
 * {@code group} that arrive while one is still showing merge into it (see {@code client.ui.Toasts}): the newest detail
 * shows, with a count of how many came. An {@code alert} toast is danger (a raid, a siege): red, and it stays longer.
 * Every toast is also kept on the Journal's News page.
 */
public record NotifyToastPayload(String group, Component title, Component detail, ItemStack icon, boolean alert) implements CustomPacketPayload {
    public static final Type<NotifyToastPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "notify_toast"));
    public static final StreamCodec<RegistryFriendlyByteBuf, NotifyToastPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, NotifyToastPayload::group,
            ComponentSerialization.STREAM_CODEC, NotifyToastPayload::title,
            ComponentSerialization.STREAM_CODEC, NotifyToastPayload::detail,
            ItemStack.OPTIONAL_STREAM_CODEC, NotifyToastPayload::icon,
            ByteBufCodecs.BOOL, NotifyToastPayload::alert,
            NotifyToastPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
