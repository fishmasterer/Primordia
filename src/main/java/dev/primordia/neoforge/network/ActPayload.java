package dev.primordia.neoforge.network;

import dev.primordia.core.civ.act.GrandAct;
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
 * Server → client: a grand act is seen here ({@link dev.primordia.core.moment.ActBeats}). Everything it does is settled already.
 *
 * @param what  {@link #CALL}: someone calls it, at their feet; {@link #STRIKE}: it falls on a city; {@link #SIGN}: it is still at work there, told again every second;
 *              {@link #HULL}: the hull of vehicle {@code who} is hard for {@code far} more seconds; {@link #TURNED}: a blow at it did nothing, from the way {@code x} and {@code z}
 * @param act   which of {@link GrandAct}
 * @param far   how far the city's land goes from its bell
 * @param delay seconds until it sets out; for a hull that was hard already, under 0
 * @param plain a scene of its own follows this strike
 * @param who   the entity it is about, or -1
 * @param rgb   the calling town's colour, or -1
 * @param spots what it is about, x and z from the bell: the buildings that fell, or the gates with the way out of each
 * @param people the city's people, where some of them are shown
 */
public record ActPayload(int what, int act, double x, double y, double z, float far, float delay, int who, int rgb, boolean plain, List<int[]> spots, List<Genome> people) implements CustomPacketPayload {
    public static final int CALL = 0, STRIKE = 1, SIGN = 2, HULL = 3, TURNED = 4, MOST = 64;
    public static final Type<ActPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "grand_act"));
    private static final StreamCodec<io.netty.buffer.ByteBuf, List<Genome>> BODIES = ByteBufCodecs.fromCodec(GenomeCodecs.GENOME).apply(ByteBufCodecs.list(1));
    public static final StreamCodec<FriendlyByteBuf, ActPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeVarInt(m.what);
        b.writeVarInt(m.act);
        b.writeDouble(m.x);
        b.writeDouble(m.y);
        b.writeDouble(m.z);
        b.writeFloat(m.far);
        b.writeFloat(m.delay);
        b.writeInt(m.who);
        b.writeInt(m.rgb);
        b.writeBoolean(m.plain);
        b.writeVarInt(Math.min(MOST, m.spots.size()));
        for (int[] s : m.spots.subList(0, Math.min(MOST, m.spots.size()))) b.writeVarIntArray(s);
        BODIES.encode(b, new ArrayList<>(m.people));
    }, b -> new ActPayload(b.readVarInt(), b.readVarInt(), b.readDouble(), b.readDouble(), b.readDouble(), b.readFloat(), b.readFloat(), b.readInt(), b.readInt(), b.readBoolean(), spots(b), BODIES.decode(b)));

    private static List<int[]> spots(FriendlyByteBuf b) {
        int n = Math.min(MOST, b.readVarInt());
        List<int[]> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(b.readVarIntArray(4));
        return out;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
