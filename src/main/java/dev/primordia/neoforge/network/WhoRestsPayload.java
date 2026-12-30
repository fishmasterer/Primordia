package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.nest.WhoRests;
import dev.primordia.neoforge.network.OpenCreaturesPayload.Row;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Client → server: who of a full party goes into the box so that a new friend can come, or nobody, and the friend goes there. */
public record WhoRestsPayload(UUID friend, Optional<UUID> rests) implements CustomPacketPayload {
    public static final Type<WhoRestsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "who_rests"));
    public static final StreamCodec<ByteBuf, WhoRestsPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, WhoRestsPayload::friend, ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), WhoRestsPayload::rests, WhoRestsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(WhoRestsPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) WhoRests.answer(p, msg.friend, msg.rests.orElse(null));
        });
    }

    /** Server → client: the question. {@code creature} is the friend's entity, which stands beside the player. */
    public record Ask(int creature, Row friend, List<Row> party) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ask_who_rests"));
        public static final StreamCodec<ByteBuf, Ask> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Ask::creature, Row.CODEC, Ask::friend, Row.CODEC.apply(ByteBufCodecs.list(16)), Ask::party, Ask::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
