package dev.primordia.neoforge.civ.influence;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Each town's Influence plans ({@code primordia_influence}): its guests of honour for the next festival, when it last
 * held one, and whether its free Hearthbound festival is spent. Per-city progress (honoured, impressed visitors,
 * envoys, migrants) lives on the city's standing under the route key {@code influence}.
 */
public final class InfluenceData extends WorldStore<Map<UUID, InfluenceData.Plan>> {
    public static final String NAME = "primordia_influence";
    /** Never held a festival. */
    public static final long NEVER = Long.MIN_VALUE / 4;

    /** One town's plans. */
    public record Plan(List<UUID> guests, long lastFestival, boolean freeUsed) {
        public static final Plan EMPTY = new Plan(List.of(), NEVER, false);

        public Plan {
            guests = List.copyOf(guests);
        }

        public Plan withGuests(List<UUID> g) {
            return new Plan(g, lastFestival, freeUsed);
        }

        public Plan held(long day, boolean free) {
            return new Plan(List.of(), day, freeUsed || free);
        }
    }

    static final Codec<Map<UUID, Plan>> CODEC = WorldCodecs.root("Towns", WorldCodecs.keyed(
            WorldCodecs.UUID.fieldOf("Town"),
            RecordCodecBuilder.mapCodec(i -> i.group(
                    WorldCodecs.field(WorldCodecs.list(WorldCodecs.UUID), "Guests", List.of()).forGetter(Plan::guests),
                    WorldCodecs.field(Codec.LONG, "LastFestival", NEVER).forGetter(Plan::lastFestival),
                    WorldCodecs.field(Codec.BOOL, "FreeUsed", false).forGetter(Plan::freeUsed)
            ).apply(i, Plan::new))), Map.of());

    public static final Kind<Map<UUID, Plan>, InfluenceData> KIND =
            WorldStore.kind(NAME, SaveFormats.INFLUENCE, CODEC, Map::of, InfluenceData::new);
    public static final Factory<InfluenceData> FACTORY = KIND.factory();

    private InfluenceData(Map<UUID, Plan> plans) {
        super(KIND, plans);
    }

    public static InfluenceData get(MinecraftServer server) {
        return KIND.get(server);
    }

    public Plan plan(UUID town) {
        return get().getOrDefault(town, Plan.EMPTY);
    }

    public void put(UUID town, Plan p) {
        update(m -> p.equals(m.get(town)) ? m : WorldCodecs.with(m, town, p));
    }

    public void forget(UUID town) {
        update(m -> WorldCodecs.without(m, town));
    }
}
