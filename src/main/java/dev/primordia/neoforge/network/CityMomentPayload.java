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
import java.util.UUID;

/**
 * Server → client: a city has changed hands ({@link dev.primordia.neoforge.civ.rival.CityMoments}). Everything is settled and saved already.
 *
 * @param what   {@link #WON}, {@link #LOST}, or {@link #ALL} where a last act took many and none of them is near
 * @param light  which of {@link dev.primordia.core.moment.LightRing.Light}: the way it was won
 * @param x      its bell stone, at the bottom of the pavement
 * @param many   a last act took it with every city left
 * @param was    the dye it flew, and {@code now} the one it will; the same where nothing changes
 * @param rgb    the new holder's colour
 * @param tune   the town's anthem, or ""
 * @param heroes what those of the town who are there look like, whoever won it first
 * @param people the city's people, or none, and {@code dress} what its ruler wears
 */
public record CityMomentPayload(int what, int light, int x, int y, int z, float far, boolean many, String city, String town, String was, String now, int rgb,
                                UUID townId, String tune, List<Genome> heroes, List<Genome> people, int dress) implements CustomPacketPayload {
    public static final int WON = 0, LOST = 1, ALL = 2, MOST = 4;
    public static final Type<CityMomentPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "city_moment"));
    private static final StreamCodec<io.netty.buffer.ByteBuf, List<Genome>> BODIES = ByteBufCodecs.fromCodec(GenomeCodecs.GENOME).apply(ByteBufCodecs.list(MOST));

    public static final StreamCodec<FriendlyByteBuf, CityMomentPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeVarInt(m.what);
        b.writeVarInt(m.light);
        b.writeInt(m.x);
        b.writeInt(m.y);
        b.writeInt(m.z);
        b.writeFloat(m.far);
        b.writeBoolean(m.many);
        b.writeUtf(m.city);
        b.writeUtf(m.town);
        b.writeUtf(m.was);
        b.writeUtf(m.now);
        b.writeInt(m.rgb);
        b.writeUUID(m.townId);
        b.writeUtf(m.tune);
        BODIES.encode(b, new ArrayList<>(m.heroes));
        BODIES.encode(b, new ArrayList<>(m.people));
        b.writeInt(m.dress);
    }, b -> new CityMomentPayload(b.readVarInt(), b.readVarInt(), b.readInt(), b.readInt(), b.readInt(), b.readFloat(), b.readBoolean(), b.readUtf(), b.readUtf(), b.readUtf(), b.readUtf(),
            b.readInt(), b.readUUID(), b.readUtf(), BODIES.decode(b), BODIES.decode(b), b.readInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    /** Client → server: this player's scene of a city begins, or is over. Nothing hurts them in between, and only after the server offered one. */
    public record Watch(boolean on) implements CustomPacketPayload {
        public static final Type<Watch> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "city_moment_watch"));
        public static final StreamCodec<io.netty.buffer.ByteBuf, Watch> STREAM_CODEC = ByteBufCodecs.BOOL.map(Watch::new, Watch::on);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
