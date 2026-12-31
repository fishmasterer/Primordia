package dev.primordia.neoforge.network;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;
import java.util.UUID;

/**
 * Server → client: something of a rival's is to be seen at a town or a city ({@link dev.primordia.neoforge.civ.rival.RivalShows}). Said again
 * every few seconds while it stands and a player is near, and forgotten when it no longer is.
 *
 * @param id     the move, or whatever else it belongs to
 * @param what   which of {@link dev.primordia.core.civ.rival.RivalShow.What}
 * @param way    which of {@link dev.primordia.core.civ.rival.Bar}
 * @param kind   which of {@link dev.primordia.core.civ.rival.CityFront.Kind} the rival is
 * @param nth    which of those that stand there at once
 * @param at     the ground in the middle of where it stands, and {@code outX} the way that is out, one of the four
 * @param bell   the place's own middle, and {@code far} how far a ring round it lies
 * @param age    ticks since it began
 * @param dye    the rival's, {@code rgb} its colour, and {@code own} the place's dye
 * @param theirs what the rival's people look like, {@code dress} what they wear and {@code crown} what its ruler does
 */
public record RivalShowPayload(UUID id, int what, int way, int kind, int amount, int nth, BlockPos at, int outX, int outZ, BlockPos bell, float far, int age, String dye, int rgb, String own,
                               Optional<Genome> theirs, int dress, int crown, Optional<Genome> ours) implements CustomPacketPayload {
    public static final Type<RivalShowPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "rival_show"));
    private static final StreamCodec<io.netty.buffer.ByteBuf, Optional<Genome>> BODY = ByteBufCodecs.optional(ByteBufCodecs.fromCodec(GenomeCodecs.GENOME));

    public static final StreamCodec<FriendlyByteBuf, RivalShowPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeUUID(m.id);
        b.writeVarInt(m.what);
        b.writeVarInt(m.way);
        b.writeVarInt(m.kind);
        b.writeVarInt(m.amount);
        b.writeVarInt(m.nth);
        b.writeBlockPos(m.at);
        b.writeByte(m.outX);
        b.writeByte(m.outZ);
        b.writeBlockPos(m.bell);
        b.writeFloat(m.far);
        b.writeVarInt(m.age);
        b.writeUtf(m.dye);
        b.writeInt(m.rgb);
        b.writeUtf(m.own);
        BODY.encode(b, m.theirs);
        b.writeInt(m.dress);
        b.writeInt(m.crown);
        BODY.encode(b, m.ours);
    }, b -> new RivalShowPayload(b.readUUID(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readBlockPos(), b.readByte(), b.readByte(), b.readBlockPos(), b.readFloat(),
            b.readVarInt(), b.readUtf(), b.readInt(), b.readUtf(), BODY.decode(b), b.readInt(), b.readInt(), BODY.decode(b)));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
