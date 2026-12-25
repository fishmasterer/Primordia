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
 * Client → server: how the player's bar of a rhythm call went: notes hit in time (the band's carried ones included)
 * and stray presses. The server checks it is the call under way and that its answer bar has begun.
 */
public record RhythmResultPayload(long start, int hits, int strays) implements CustomPacketPayload {
    public static final Type<RhythmResultPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "rhythm_result"));
    public static final StreamCodec<ByteBuf, RhythmResultPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, RhythmResultPayload::start,
            ByteBufCodecs.VAR_INT, RhythmResultPayload::hits,
            ByteBufCodecs.VAR_INT, RhythmResultPayload::strays,
            RhythmResultPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(RhythmResultPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) dev.primordia.neoforge.tribe.RivalMusic.answered(p, msg.start(), msg.hits(), msg.strays());
        });
    }
}
