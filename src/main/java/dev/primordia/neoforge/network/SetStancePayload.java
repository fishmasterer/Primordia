package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.social.Social;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: enter or leave social stance. */
public record SetStancePayload(boolean on) implements CustomPacketPayload {
    public static final Type<SetStancePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "set_stance"));
    public static final StreamCodec<ByteBuf, SetStancePayload> STREAM_CODEC = ByteBufCodecs.BOOL.map(SetStancePayload::new, SetStancePayload::on);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(SetStancePayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) Social.setStance(p, msg.on()); });
    }
}
