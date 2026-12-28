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
 * Client → server: a button pressed while talking to a rival city's market keeper or chief ({@link CityTalkPayload}).
 * The server checks the speaker is still near and everything else again, then sends the talk back refreshed.
 */
public record CityTalkActionPayload(int entity, String action) implements CustomPacketPayload {
    public static final Type<CityTalkActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "city_talk_action"));
    public static final StreamCodec<ByteBuf, CityTalkActionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, CityTalkActionPayload::entity,
            ByteBufCodecs.stringUtf8(CityTalkPayload.MAX_ID), CityTalkActionPayload::action,
            CityTalkActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(CityTalkActionPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) dev.primordia.neoforge.civ.rival.CityTalk.act(p, msg.entity(), msg.action());
        });
    }
}
