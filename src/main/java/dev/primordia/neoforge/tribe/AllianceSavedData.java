package dev.primordia.neoforge.tribe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import net.minecraft.server.MinecraftServer;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Per-rival alliance state ({@code primordia_alliances}): weapons given, the last war party and call for help, and
 * the open call. Kept apart from {@link RivalSavedData} so the rival record stays unchanged (docs/rival-relations.md).
 */
public final class AllianceSavedData extends WorldStore<Map<UUID, AllianceSavedData.Ally>> {
    public static final String NAME = "primordia_alliances";

    /**
     * One ally's state. {@code callDay} is the day of the open call ({@code -1} for none); {@code attacker} the rival
     * attacking in it, empty for a wild alpha.
     */
    public record Ally(int weapons, long partyDay, long lastCallDay, long callDay, Optional<UUID> attacker) {
        public static final Ally NONE = new Ally(0, -1, -1, -1, Optional.empty());

        public boolean callOpen() { return callDay >= 0; }
        public Ally withWeapons(int w) { return new Ally(w, partyDay, lastCallDay, callDay, attacker); }
        public Ally withParty(long day) { return new Ally(weapons, day, lastCallDay, callDay, attacker); }
        public Ally called(long day, Optional<UUID> by) { return new Ally(weapons, partyDay, day, day, by); }
        public Ally callClosed() { return new Ally(weapons, partyDay, lastCallDay, -1, Optional.empty()); }
    }

    static final Codec<Map<UUID, Ally>> CODEC = WorldCodecs.root("Allies", WorldCodecs.keyed(
            WorldCodecs.UUID.fieldOf("Rival"),
            RecordCodecBuilder.mapCodec(i -> i.group(
                    WorldCodecs.field(Codec.INT, "Weapons", 0).forGetter(Ally::weapons),
                    WorldCodecs.field(Codec.LONG, "PartyDay", 0L).forGetter(Ally::partyDay),
                    WorldCodecs.field(Codec.LONG, "LastCallDay", 0L).forGetter(Ally::lastCallDay),
                    WorldCodecs.field(Codec.LONG, "CallDay", 0L).forGetter(Ally::callDay),
                    WorldCodecs.optional(WorldCodecs.UUID, "Attacker").forGetter(Ally::attacker)
            ).apply(i, Ally::new))), Map.of());

    public static final Kind<Map<UUID, Ally>, AllianceSavedData> KIND =
            WorldStore.kind(NAME, SaveFormats.ALLIANCES, CODEC, Map::of, AllianceSavedData::new);
    public static final Factory<AllianceSavedData> FACTORY = KIND.factory();

    private AllianceSavedData(Map<UUID, Ally> allies) {
        super(KIND, allies);
    }

    public static AllianceSavedData get(MinecraftServer server) {
        return KIND.get(server);
    }

    public Ally get(UUID rival) {
        return get().getOrDefault(rival, Ally.NONE);
    }

    public void put(UUID rival, Ally a) {
        update(m -> a.equals(Ally.NONE) ? WorldCodecs.without(m, rival)
                : a.equals(m.get(rival)) ? m : WorldCodecs.with(m, rival, a));
    }

    public Map<UUID, Ally> all() {
        return get();
    }
}
