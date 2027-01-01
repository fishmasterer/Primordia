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
    /** What a track is drawn as: prints for who found it by eye, or a scent for who smelt it, of eaters of meat, of plants or of both. */
    public static final int PRINTS = 0, MEAT = 1, PLANTS = 2, BOTH = 3;

    /** Where one is, which way it goes, how many made it, the colour of its prints, which of those it is drawn as, and what the player read from it. */
    public record Print(double x, double z, float yaw, int size, int colour, int scent, String line) {
        static final StreamCodec<ByteBuf, Print> STREAM_CODEC = StreamCodec.of((b, p) -> {
            b.writeDouble(p.x).writeDouble(p.z).writeFloat(p.yaw).writeInt(p.size).writeInt(p.colour).writeByte(p.scent);
            ByteBufCodecs.STRING_UTF8.encode(b, p.line);
        }, b -> new Print(b.readDouble(), b.readDouble(), b.readFloat(), b.readInt(), b.readInt(), b.readByte(), ByteBufCodecs.STRING_UTF8.decode(b)));
    }

    public static final Type<TracksPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "tracks"));
    public static final StreamCodec<ByteBuf, TracksPayload> STREAM_CODEC = Print.STREAM_CODEC.apply(ByteBufCodecs.list()).map(TracksPayload::new, TracksPayload::prints);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
