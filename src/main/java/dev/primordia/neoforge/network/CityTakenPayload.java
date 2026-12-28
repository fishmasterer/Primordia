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

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Server to client: a player's town has just taken a city, and they say what becomes of it.
 *
 * @param purse what its market keeper has, and {@code stock} what is in its stores, in the order of the resources
 * @param chief who governs it, and {@code people} the body of its species
 * @param party who of the player's party stands in the world, and {@code colour} the colour of their town
 * @param hall  the city's Hall, and the ground before its front; a castle has none
 * @param minds which heroes of the town can't bear each of the choices, in their order
 */
public record CityTakenPayload(UUID city, String name, int level, int purse, List<Integer> stock, String chief, Optional<Genome> people, List<UUID> party, int colour,
                               Optional<PartyPayload.Yard> hall, List<Minds> minds) implements CustomPacketPayload {
    /** The names of those who can't bear a choice, and of those who will have had enough after it. */
    public record Minds(List<String> bear, List<String> enough) {}

    public static final Type<CityTakenPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "city_taken"));
    private static final StreamCodec<ByteBuf, Optional<Genome>> BODY = ByteBufCodecs.optional(ByteBufCodecs.fromCodec(GenomeCodecs.GENOME));
    public static final StreamCodec<FriendlyByteBuf, CityTakenPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeUUID(m.city);
        b.writeUtf(m.name);
        b.writeVarInt(m.level);
        b.writeVarInt(m.purse);
        b.writeCollection(m.stock, FriendlyByteBuf::writeVarInt);
        b.writeUtf(m.chief);
        BODY.encode(b, m.people);
        b.writeCollection(m.party, (o, id) -> o.writeUUID(id));
        b.writeInt(m.colour);
        b.writeOptional(m.hall, (o, y) -> o.writeBlockPos(y.middle()).writeBlockPos(y.door()));
        b.writeCollection(m.minds, (o, x) -> {
            o.writeCollection(x.bear, FriendlyByteBuf::writeUtf);
            o.writeCollection(x.enough, FriendlyByteBuf::writeUtf);
        });
    }, b -> new CityTakenPayload(b.readUUID(), b.readUtf(), b.readVarInt(), b.readVarInt(), b.readList(FriendlyByteBuf::readVarInt),
            b.readUtf(), BODY.decode(b), b.readList(o -> o.readUUID()), b.readInt(),
            b.readOptional(o -> new PartyPayload.Yard(o.readBlockPos(), o.readBlockPos())),
            b.readList(o -> new Minds(o.readList(FriendlyByteBuf::readUtf), o.readList(FriendlyByteBuf::readUtf)))));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
