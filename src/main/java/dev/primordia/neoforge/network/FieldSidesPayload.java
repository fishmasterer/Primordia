package dev.primordia.neoforge.network;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: who fights on each side of the battle a player leads, once, for the faces at the ends of its bar. */
public record FieldSidesPayload(Side ours, Side theirs) implements CustomPacketPayload {
    /**
     * @param troop  the troop whose looks stand for the side
     * @param colour what the side flies
     */
    public record Side(Genome body, String troop, int colour) {}

    public static final Type<FieldSidesPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "field_sides"));
    private static final StreamCodec<ByteBuf, Genome> BODY = ByteBufCodecs.fromCodec(GenomeCodecs.GENOME);
    public static final StreamCodec<FriendlyByteBuf, FieldSidesPayload> STREAM_CODEC = StreamCodec.of((b, p) -> {
        write(b, p.ours);
        write(b, p.theirs);
    }, b -> new FieldSidesPayload(read(b), read(b)));

    private static void write(FriendlyByteBuf b, Side s) {
        BODY.encode(b, s.body);
        b.writeUtf(s.troop);
        b.writeInt(s.colour);
    }

    private static Side read(FriendlyByteBuf b) {
        return new Side(BODY.decode(b), b.readUtf(), b.readInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
