package dev.primordia.neoforge.network;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Server → client: a pop-up for something earned, some news or danger ({@code util.Notify.Toast}). Those with the same
 * {@code group} that arrive while one is still showing merge into it (see {@code client.ui.Toasts}): the newest detail
 * shows, with a count of how many came. An {@code alert} is danger (a raid, a siege): it stays longer, at the top.
 * {@code scene} is who or what its picture shows. Every one is also kept on the Journal's News page.
 */
public record NotifyToastPayload(String group, Component title, Component detail, ItemStack icon, boolean alert, Scene scene) implements CustomPacketPayload {
    /**
     * Who and what it is about, beside the icon: whole bodies, a part of a body (its id, or ""), and for a danger on its way
     * the seconds until it is here (0 for none).
     */
    public record Scene(List<Genome> bodies, String part, int seconds) {
        public static final Scene NONE = new Scene(List.of(), "", 0);
        /** The most bodies one is sent with. */
        public static final int MOST = 3;

        public static final StreamCodec<ByteBuf, Scene> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.fromCodec(GenomeCodecs.GENOME).apply(ByteBufCodecs.list(MOST)), Scene::bodies,
                ByteBufCodecs.STRING_UTF8, Scene::part,
                ByteBufCodecs.VAR_INT, Scene::seconds,
                Scene::new);
    }

    public static final Type<NotifyToastPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "notify_toast"));
    public static final StreamCodec<RegistryFriendlyByteBuf, NotifyToastPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, NotifyToastPayload::group,
            ComponentSerialization.STREAM_CODEC, NotifyToastPayload::title,
            ComponentSerialization.STREAM_CODEC, NotifyToastPayload::detail,
            ItemStack.OPTIONAL_STREAM_CODEC, NotifyToastPayload::icon,
            ByteBufCodecs.BOOL, NotifyToastPayload::alert,
            Scene.STREAM_CODEC, NotifyToastPayload::scene,
            NotifyToastPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
