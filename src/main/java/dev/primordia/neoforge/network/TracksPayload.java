package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** All tracks a player has found in the world they are in, for them alone (docs/scouting.md). */
public record TracksPayload(List<Print> prints) implements CustomPacketPayload {
    /** Where one is, which way it goes, how many made it, its colour, and what the player read from it. */
    public record Print(double x, double z, float yaw, int size, int colour, String line) {
        static final StreamCodec<ByteBuf, Print> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.DOUBLE, Print::x, ByteBufCodecs.DOUBLE, Print::z,
                ByteBufCodecs.FLOAT, Print::yaw, ByteBufCodecs.VAR_INT, Print::size, ByteBufCodecs.INT, Print::colour, ByteBufCodecs.STRING_UTF8, Print::line, Print::new);
    }

    public static final Type<TracksPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "tracks"));
    public static final StreamCodec<ByteBuf, TracksPayload> STREAM_CODEC = Print.STREAM_CODEC.apply(ByteBufCodecs.list()).map(TracksPayload::new, TracksPayload::prints);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
