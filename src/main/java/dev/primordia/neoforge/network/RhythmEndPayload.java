package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: the rhythm performance is over. {@code outcome}: 0 stopped, 1 passed, 2 failed, 3 practice done. */
public record RhythmEndPayload(int outcome) implements CustomPacketPayload {
    public static final Type<RhythmEndPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "rhythm_end"));
    public static final StreamCodec<ByteBuf, RhythmEndPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RhythmEndPayload::outcome, RhythmEndPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
