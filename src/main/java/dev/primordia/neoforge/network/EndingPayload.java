package dev.primordia.neoforge.network;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Server → client: a town's Civilization stage has ended ({@link dev.primordia.neoforge.civ.Endings}). Everything is settled and saved already.
 *
 * @param how    {@link #SCENE} for one who is there, {@link #CITY} in a city that a last act takes, {@link #FAR} elsewhere on that world, or {@link #CARD}
 * @param ending the id of the {@link dev.primordia.core.civ.Ending}
 * @param act    the id of the last act, or ""
 * @param light  which of {@link dev.primordia.core.moment.LightRing.Light} it has, or -1 for the town's own colour
 * @param x      the Spire Stone, or the Hall's block where no Spire stands
 * @param dye    the town's
 * @param tune   its anthem, or ""
 * @param heroes what its members who are there look like, the one who ended the stage first
 * @param cities where the others lie, each in the colour it flies now
 * @param rulers who stand with it in a union
 */
public record EndingPayload(int how, String ending, String act, int light, int x, int y, int z, boolean spire, String town, String dye, int rgb, UUID townId, String tune,
                            List<Genome> heroes, List<City> cities, List<Ruler> rulers, Optional<Here> here) implements CustomPacketPayload {
    public static final int SCENE = 0, CITY = 1, FAR = 2, CARD = 3;
    public static final int HEROES = 8, CITIES = 64, RULERS = 8;

    /** @param dye what its banners are in */
    public record City(int x, int z, String dye, int rgb) {}

    /** @param cities how many the ruler answers for; @param dress what it wears */
    public record Ruler(Genome genome, String dye, int rgb, int dress, int cities) {
        static void write(FriendlyByteBuf b, Ruler r) {
            BODY.encode(b, r.genome);
            b.writeUtf(r.dye);
            b.writeInt(r.rgb);
            b.writeInt(r.dress);
            b.writeVarInt(r.cities);
        }

        static Ruler read(FriendlyByteBuf b) { return new Ruler(BODY.decode(b), b.readUtf(), b.readInt(), b.readInt(), b.readVarInt()); }
    }

    /** The city this player stands in, and the dye it flew before. */
    public record Here(int x, int y, int z, float far, String was) {}

    public static final Type<EndingPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ending"));
    private static final StreamCodec<io.netty.buffer.ByteBuf, Genome> BODY = ByteBufCodecs.fromCodec(GenomeCodecs.GENOME);

    public static final StreamCodec<FriendlyByteBuf, EndingPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeVarInt(m.how);
        b.writeUtf(m.ending);
        b.writeUtf(m.act);
        b.writeVarInt(m.light);
        b.writeInt(m.x);
        b.writeInt(m.y);
        b.writeInt(m.z);
        b.writeBoolean(m.spire);
        b.writeUtf(m.town);
        b.writeUtf(m.dye);
        b.writeInt(m.rgb);
        b.writeUUID(m.townId);
        b.writeUtf(m.tune);
        b.writeCollection(m.heroes, (o, g) -> BODY.encode(o, g));
        b.writeCollection(m.cities, (o, c) -> {
            o.writeInt(c.x);
            o.writeInt(c.z);
            o.writeUtf(c.dye);
            o.writeInt(c.rgb);
        });
        b.writeCollection(m.rulers, Ruler::write);
        b.writeOptional(m.here, (o, h) -> {
            o.writeInt(h.x);
            o.writeInt(h.y);
            o.writeInt(h.z);
            o.writeFloat(h.far);
            o.writeUtf(h.was);
        });
    }, b -> new EndingPayload(b.readVarInt(), b.readUtf(), b.readUtf(), b.readVarInt(), b.readInt(), b.readInt(), b.readInt(), b.readBoolean(), b.readUtf(), b.readUtf(), b.readInt(), b.readUUID(), b.readUtf(),
            b.readList(o -> BODY.decode(o)), b.readList(o -> new City(o.readInt(), o.readInt(), o.readUtf(), o.readInt())),
            b.readList(Ruler::read),
            b.readOptional(o -> new Here(o.readInt(), o.readInt(), o.readInt(), o.readFloat(), o.readUtf()))));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
