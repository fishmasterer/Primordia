package dev.primordia.neoforge.network;

import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.war.SquadNbt;
import dev.primordia.neoforge.data.GenomeCodecs;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.UUID;

/**
 * Server to client: who offers troops in a city, village or tribe, and what they ask for them (docs/squads.md).
 *
 * @param place   what the place is called, and {@code land} the troops of which land are offered there
 * @param voices  those who offer them
 * @param bodies  the bodies of the species that are here
 * @param party   the player's own troops, which whoever is hired joins at once
 * @param town    the player's town, whose fund pays
 * @param numbers see {@link Numbers}
 * @param stop    why the player can't hire anyone here at all, a key under {@code recruits.stop}, or ""
 * @param force   whether the player may take them all for nothing, having beaten the place
 */
public record RecruitsPayload(boolean open, String place, String land, List<Voice> voices, List<Genome> bodies, Roster party, String town, Numbers numbers, String stop, boolean force) implements CustomPacketPayload {
    public static final RecruitsPayload NONE = new RecruitsPayload(false, "", "", List.of(), List.of(), Roster.NONE, "", new Numbers(16, 0, 0, 0, 0), "", false);

    public static final Type<RecruitsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "recruits"));
    public static final StreamCodec<FriendlyByteBuf, RecruitsPayload> STREAM_CODEC = StreamCodec.of(RecruitsPayload::write, RecruitsPayload::read);
    private static final StreamCodec<ByteBuf, Genome> BODY = ByteBufCodecs.fromCodec(GenomeCodecs.GENOME);

    /** The most troops of the party, the day wounds are told by, what the town's fund holds, and its colour. */
    public record Numbers(int most, long day, int fund, int colour, int before) {}

    /** Somebody with a name who offers troops, and how well they think of the player. */
    public record Voice(String id, String name, String role, Genome body, int standing, List<Slot> slots) {}

    /**
     * One place for a recruit.
     *
     * @param troop who waits there, or "" for nobody until dawn
     * @param needs the standing that opens it, or 0 if it is open
     */
    public record Slot(String troop, UUID species, int price, int needs) {}

    private static void write(FriendlyByteBuf b, RecruitsPayload m) {
        b.writeBoolean(m.open);
        b.writeUtf(m.place);
        b.writeUtf(m.land);
        b.writeCollection(m.voices, (o, v) -> {
            o.writeUtf(v.id);
            o.writeUtf(v.name);
            o.writeUtf(v.role);
            BODY.encode(o, v.body);
            o.writeInt(v.standing);
            o.writeCollection(v.slots, (q, s) -> {
                q.writeUtf(s.troop);
                q.writeUUID(s.species);
                q.writeVarInt(s.price);
                q.writeVarInt(s.needs);
            });
        });
        b.writeCollection(m.bodies, BODY);
        CompoundTag t = new CompoundTag();
        t.put("Party", SquadNbt.writeAll(m.party.stacks()));
        b.writeNbt(t);
        b.writeUtf(m.town);
        b.writeVarInt(m.numbers.most);
        b.writeVarLong(m.numbers.day);
        b.writeInt(m.numbers.fund);
        b.writeInt(m.numbers.colour);
        b.writeVarInt(m.numbers.before);
        b.writeUtf(m.stop);
        b.writeBoolean(m.force);
    }

    private static RecruitsPayload read(FriendlyByteBuf b) {
        boolean open = b.readBoolean();
        String place = b.readUtf(), land = b.readUtf();
        List<Voice> voices = b.readList(o -> new Voice(o.readUtf(), o.readUtf(), o.readUtf(), BODY.decode(o), o.readInt(),
                o.readList(q -> new Slot(q.readUtf(), q.readUUID(), q.readVarInt(), q.readVarInt()))));
        List<Genome> bodies = b.readList(BODY);
        CompoundTag t = b.readNbt();
        return new RecruitsPayload(open, place, land, voices, bodies, new Roster(SquadNbt.readAll(t == null ? new CompoundTag() : t, "Party")), b.readUtf(),
                new Numbers(b.readVarInt(), b.readVarLong(), b.readInt(), b.readInt(), b.readVarInt()), b.readUtf(), b.readBoolean());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
