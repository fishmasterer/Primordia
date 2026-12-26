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
 * @param empty    Barracks whose squad stood down, by plot
 * @param barracks how many Barracks stand
 * @param most     the most citizens who may serve
 * @param wages    what the squads are paid a day, and {@code food} what they eat
 * @param guards   who would meet a raid now, with {@code militia} citizens beside them
 */
public record TownArmyPayload(List<Squad> squads, List<String> empty, int barracks, int serving, int citizens, int most, int wages, int food,
                              int guards, int militia) implements CustomPacketPayload {
    public static final TownArmyPayload NONE = new TownArmyPayload(List.of(), List.of(), 0, 0, 0, 0, 0, 0, 0, 0);

    /**
     * One squad.
     *
     * @param rank  0 for Levies, 1 Guards, 2 Veterans
     * @param kind  its kind's name, "" while it has none
     * @param back  days until the first of its {@code hurt} is back
     * @param need  the wins or days of drill its next rank takes ({@code have} of them done), 0 at the top
     */
    public record Squad(UUID id, int rank, String kind, int size, int hurt, int back, int wins, int have, int need, int unpaid, int wage, Optional<UUID> leader) {}

    public static final Type<TownArmyPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "town_army"));
    public static final StreamCodec<FriendlyByteBuf, TownArmyPayload> STREAM_CODEC = StreamCodec.of(TownArmyPayload::write, TownArmyPayload::read);

    private static void write(FriendlyByteBuf b, TownArmyPayload m) {
        b.writeCollection(m.squads, (o, s) -> {
            o.writeUUID(s.id);
            for (int n : new int[] {s.rank, s.size, s.hurt, s.back, s.wins, s.have, s.need, s.unpaid, s.wage}) o.writeVarInt(n);
            o.writeUtf(s.kind);
            o.writeOptional(s.leader, (x, id) -> x.writeUUID(id));
        });
        b.writeCollection(m.empty, FriendlyByteBuf::writeUtf);
        for (int n : new int[] {m.barracks, m.serving, m.citizens, m.most, m.wages, m.food, m.guards, m.militia}) b.writeVarInt(n);
    }

    private static TownArmyPayload read(FriendlyByteBuf b) {
        List<Squad> squads = b.readList(i -> {
            UUID id = i.readUUID();
            int[] n = new int[9];
            for (int k = 0; k < n.length; k++) n[k] = i.readVarInt();
            return new Squad(id, n[0], i.readUtf(), n[1], n[2], n[3], n[4], n[5], n[6], n[7], n[8], i.readOptional(x -> x.readUUID()));
        });
        List<String> empty = b.readList(FriendlyByteBuf::readUtf);
        return new TownArmyPayload(squads, empty, b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
