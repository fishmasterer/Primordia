package dev.primordia.neoforge.network;

import dev.primordia.core.social.Display;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.social.Social;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: perform display N (call, dance, flare, glow) in social stance. */
public record UseDisplayPayload(int slot) implements CustomPacketPayload {
    public static final Type<UseDisplayPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "use_display"));
    public static final StreamCodec<ByteBuf, UseDisplayPayload> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(UseDisplayPayload::new, UseDisplayPayload::slot);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(UseDisplayPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) Display.slot(msg.slot()).ifPresent(d -> Social.useDisplay(p, d));
        });
    }
}
