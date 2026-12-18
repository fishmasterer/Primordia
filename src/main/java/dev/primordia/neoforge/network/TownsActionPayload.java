package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client → server from the "Other towns" menu: one button pressed. {@code target} is the city's or town's id (or the
 * mode, for the header's button) and {@code action} the button's id. The server checks everything again and sends the
 * menu back.
 */
public record TownsActionPayload(String target, String action) implements CustomPacketPayload {
    public static final Type<TownsActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "towns_action"));
    public static final StreamCodec<ByteBuf, TownsActionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(64), TownsActionPayload::target,
            ByteBufCodecs.stringUtf8(32), TownsActionPayload::action,
            TownsActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(TownsActionPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) dev.primordia.neoforge.civ.TownsMenu.act(p, msg.target(), msg.action());
        });
    }
}
