package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.moves.PlayerMoves;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: this move goes on that key of that set; "" frees the key. The server checks it all. */
public record PutMovePayload(int set, int key, String move) implements CustomPacketPayload {
    public static final Type<PutMovePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "put_move"));
    public static final StreamCodec<ByteBuf, PutMovePayload> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, PutMovePayload::set, ByteBufCodecs.VAR_INT, PutMovePayload::key,
            ByteBufCodecs.stringUtf8(48), PutMovePayload::move, PutMovePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(PutMovePayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) PlayerMoves.answer(p, msg.set, msg.key, msg.move); });
    }
}
