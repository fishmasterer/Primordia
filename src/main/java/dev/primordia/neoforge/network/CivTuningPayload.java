package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: the server's {@code civ_tuning.json}, so what a client shows before a building is placed is what the town will get. */
public record CivTuningPayload(String json) implements CustomPacketPayload {
    public static final Type<CivTuningPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "civ_tuning"));
    public static final StreamCodec<ByteBuf, CivTuningPayload> STREAM_CODEC =
            ByteBufCodecs.stringUtf8(1 << 18).map(CivTuningPayload::new, CivTuningPayload::json);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
