package dev.primordia.neoforge.network;

import dev.primordia.core.civ.war.WhistleRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.war.WhistleOrders;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: an order picked on the Bone Whistle's radial. The server checks the whistle, the town and range. */
public record WhistleOrderPayload(int order) implements CustomPacketPayload {
    public static final Type<WhistleOrderPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "whistle_order"));
    public static final StreamCodec<ByteBuf, WhistleOrderPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, WhistleOrderPayload::order, WhistleOrderPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(WhistleOrderPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) WhistleOrders.give(p, WhistleRules.Order.byIndex(msg.order()));
        });
    }
}
