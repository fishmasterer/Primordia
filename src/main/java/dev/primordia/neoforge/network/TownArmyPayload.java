package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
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
 * @param guards   who would meet a raid now, with {@code militia} citizens beside them
 */
public record TownArmyPayload(List<Squad> squads, List<Species> able, List<String> empty, int barracks, int serving, int citizens, int most, int wages, int food,
                              int guards, int militia) implements CustomPacketPayload {
    public static final TownArmyPayload NONE = new TownArmyPayload(List.of(), List.of(), List.of(), 0, 0, 0, 0, 0, 0, 0, 0);
    /** The most species that are listed. */
    public static final int MOST_SPECIES = 60;

    /**
     * One squad.
     *
     * @param rank   0 for Levies, 1 Guards, 2 Veterans, 3 Elites
     * @param troop  what its members are, "" while nobody has joined
     * @param back   days until the first of its {@code hurt} is back
     * @param auto   whether it fills by itself at dawn
     * @param next   what it can become
     */
    public record Squad(UUID id, int rank, String troop, int size, int hurt, int back, int wins, int drill, int unpaid, int wage, boolean auto, List<Next> next, Optional<UUID> leader) {}

    /**
     * One troop a squad can become, what that costs the town, and what is missing but money: {@code learn}, {@code body}, {@code part}
     * or {@code barracks}, "" for nothing.
     */
    public record Next(String troop, int price, String stops) {}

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

    private static void write(FriendlyByteBuf b, TownArmyPayload m) {
        b.writeCollection(m.squads, (o, s) -> {
            o.writeUUID(s.id);
            for (int n : new int[] {s.rank, s.size, s.hurt, s.back, s.wins, s.drill, s.unpaid, s.wage}) o.writeVarInt(n);
            o.writeUtf(s.troop);
            o.writeBoolean(s.auto);
            o.writeCollection(s.next, (x, n) -> {
                x.writeUtf(n.troop);
                x.writeVarInt(n.price);
                x.writeUtf(n.stops);
            });
            o.writeOptional(s.leader, (x, id) -> x.writeUUID(id));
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
        for (int n : new int[] {m.barracks, m.serving, m.citizens, m.most, m.wages, m.food, m.guards, m.militia}) b.writeVarInt(n);
    }

    private static TownArmyPayload read(FriendlyByteBuf b) {
        List<Squad> squads = b.readList(i -> {
            UUID id = i.readUUID();
            int[] n = new int[8];
            for (int k = 0; k < n.length; k++) n[k] = i.readVarInt();
            return new Squad(id, n[0], i.readUtf(), n[1], n[2], n[3], n[4], n[5], n[6], n[7], i.readBoolean(),
                    i.readList(x -> new Next(x.readUtf(), x.readVarInt(), x.readUtf())), i.readOptional(x -> x.readUUID()));
        });
        List<Species> able = b.readList(i -> new Species(i.readUUID(), i.readUUID(), i.readUtf(), i.readList(FriendlyByteBuf::readUtf), i.readVarInt(), i.readVarInt()));
        List<String> empty = b.readList(FriendlyByteBuf::readUtf);
        return new TownArmyPayload(squads, able, empty, b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
