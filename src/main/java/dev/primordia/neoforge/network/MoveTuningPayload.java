package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: the server's {@code movement_tuning.json}, for each game moves its own player. */
public record MoveTuningPayload(String json) implements CustomPacketPayload {
    public static final Type<MoveTuningPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "movement_tuning"));
    public static final StreamCodec<ByteBuf, MoveTuningPayload> STREAM_CODEC =
            ByteBufCodecs.stringUtf8(1 << 14).map(MoveTuningPayload::new, MoveTuningPayload::json);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
