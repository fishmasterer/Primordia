package dev.primordia.neoforge.network;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Server → client, just before {@link TotemTabsPayload}: a town's Army page.
 *
 * @param able     the species of those who could be called up, the most of them first
 * @param empty    Barracks whose squad stood down, by plot
 * @param barracks how many Barracks stand
 * @param most     the most citizens who may serve
 * @param wages    what the squads are paid a day, and {@code food} what they eat
 * @param colour   the colour the town flies
 * @param bodies   the bodies of the squads and the species here
 * @param guards   who would meet a raid now, with {@code militia} citizens beside them
 */
public record TownArmyPayload(List<Squad> squads, List<Species> able, List<String> empty, int barracks, int serving, int citizens, int most, int wages, int food,
                              int guards, int militia, int colour, List<Genome> bodies) implements CustomPacketPayload {
    public static final TownArmyPayload NONE = new TownArmyPayload(List.of(), List.of(), List.of(), 0, 0, 0, 0, 0, 0, 0, 0, 0, List.of());
    /** The most species that are listed. */
    public static final int MOST_SPECIES = 60;

    /**
     * One squad.
     *
     * @param body   the species of one of them, among the bodies, or its own id while it is empty
     * @param rank   0 for Levies, 1 Guards, 2 Veterans, 3 Elites
     * @param troop  what its members are, "" while nobody has joined
     * @param back   days until the first of its {@code hurt} is back
     * @param xp     what it has learnt, of the {@code need} the next rank takes, 0 for the last
     * @param auto   whether it fills by itself at dawn
     * @param next   what it can become
     * @param out    0 at home, 1 on the march, 2 in a camp, 3 on its way home
     */
    public record Squad(UUID id, UUID body, int rank, String troop, int size, int hurt, int back, int xp, int need, int unpaid, int wage, boolean auto, List<Next> next, Optional<UUID> leader, int out) {}

    /**
     * One troop a squad can become, what that costs the town, and all that is missing but money: {@code learn}, {@code body},
     * {@code part} and {@code barracks}.
     */
    public record Next(String troop, int price, List<String> stops) {}

    /**
     * A species some of whose members could be called up.
     *
     * @param one     one of them, whose face is shown
     * @param lines   the first troops its body can be, the one it is best as before the rest, and {@code quality} how good at that, 1 to 3
     */
    public record Species(UUID id, UUID one, String name, List<String> lines, int quality, int count) {
        public Species more() {
            return new Species(id, one, name, lines, quality, count + 1);
        }
    }

    public static final Type<TownArmyPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "town_army"));
    public static final StreamCodec<FriendlyByteBuf, TownArmyPayload> STREAM_CODEC = StreamCodec.of(TownArmyPayload::write, TownArmyPayload::read);

    private static final StreamCodec<io.netty.buffer.ByteBuf, List<Genome>> BODIES = ByteBufCodecs.fromCodec(GenomeCodecs.GENOME).apply(ByteBufCodecs.list());

    private static void write(FriendlyByteBuf b, TownArmyPayload m) {
        b.writeCollection(m.squads, (o, s) -> {
            o.writeUUID(s.id);
            o.writeUUID(s.body);
            for (int n : new int[] {s.rank, s.size, s.hurt, s.back, s.xp, s.need, s.unpaid, s.wage}) o.writeVarInt(n);
            o.writeUtf(s.troop);
            o.writeBoolean(s.auto);
            o.writeCollection(s.next, (x, n) -> {
                x.writeUtf(n.troop);
                x.writeVarInt(n.price);
                x.writeCollection(n.stops, FriendlyByteBuf::writeUtf);
            });
            o.writeOptional(s.leader, (x, id) -> x.writeUUID(id));
            o.writeByte(s.out);
        });
        b.writeCollection(m.able, (o, s) -> {
            o.writeUUID(s.id);
            o.writeUUID(s.one);
            o.writeUtf(s.name);
            o.writeCollection(s.lines, FriendlyByteBuf::writeUtf);
            o.writeVarInt(s.quality);
            o.writeVarInt(s.count);
        });
        b.writeCollection(m.empty, FriendlyByteBuf::writeUtf);
        for (int n : new int[] {m.barracks, m.serving, m.citizens, m.most, m.wages, m.food, m.guards, m.militia, m.colour}) b.writeVarInt(n);
        BODIES.encode(b, m.bodies);
    }

    private static TownArmyPayload read(FriendlyByteBuf b) {
        List<Squad> squads = b.readList(i -> {
            UUID id = i.readUUID(), body = i.readUUID();
            int[] n = new int[8];
            for (int k = 0; k < n.length; k++) n[k] = i.readVarInt();
            return new Squad(id, body, n[0], i.readUtf(), n[1], n[2], n[3], n[4], n[5], n[6], n[7], i.readBoolean(),
                    i.readList(x -> new Next(x.readUtf(), x.readVarInt(), x.readList(FriendlyByteBuf::readUtf))), i.readOptional(x -> x.readUUID()), i.readByte());
        });
        List<Species> able = b.readList(i -> new Species(i.readUUID(), i.readUUID(), i.readUtf(), i.readList(FriendlyByteBuf::readUtf), i.readVarInt(), i.readVarInt()));
        List<String> empty = b.readList(FriendlyByteBuf::readUtf);
        return new TownArmyPayload(squads, able, empty, b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), BODIES.decode(b));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
