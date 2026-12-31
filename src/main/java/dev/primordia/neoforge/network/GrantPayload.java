package dev.primordia.neoforge.network;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Server → client: an apex's move becomes somebody's, and everyone in the arena sees it ({@link dev.primordia.core.moment.GrantBeats}).
 *
 * @param x    where the apex stands, and which way it faces
 * @param move which of {@link dev.primordia.core.tribe.ApexMove}'s
 * @param apex what it looks like
 * @param cast the entity ids of those it is given to, in the order of their marks
 * @param foes the bodies a fighting move throws about, or none
 */
public record GrantPayload(double x, double y, double z, float yaw, int move, Genome apex, List<Integer> cast, List<Genome> foes) implements CustomPacketPayload {
    public static final Type<GrantPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "grant"));
    private static final StreamCodec<io.netty.buffer.ByteBuf, Genome> BODY = ByteBufCodecs.fromCodec(GenomeCodecs.GENOME);
    private static final StreamCodec<io.netty.buffer.ByteBuf, List<Integer>> IDS = ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(4));
    private static final StreamCodec<io.netty.buffer.ByteBuf, List<Genome>> BODIES = BODY.apply(ByteBufCodecs.list(4));

    public static final StreamCodec<FriendlyByteBuf, GrantPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeDouble(m.x);
        b.writeDouble(m.y);
        b.writeDouble(m.z);
        b.writeFloat(m.yaw);
        b.writeVarInt(m.move);
        BODY.encode(b, m.apex);
        IDS.encode(b, new ArrayList<>(m.cast));
        BODIES.encode(b, new ArrayList<>(m.foes));
    }, b -> new GrantPayload(b.readDouble(), b.readDouble(), b.readDouble(), b.readFloat(), b.readVarInt(), BODY.decode(b), IDS.decode(b), BODIES.decode(b)));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
