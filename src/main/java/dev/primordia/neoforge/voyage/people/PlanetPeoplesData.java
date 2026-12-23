package dev.primordia.neoforge.voyage.people;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.galaxy.people.Camp;
import dev.primordia.core.faction.Memory;
import dev.primordia.core.galaxy.people.Need;
import dev.primordia.core.galaxy.people.PlanetPeople;
import dev.primordia.core.tribe.RivalPersonality;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * World data {@code primordia_planet_peoples}: every planet's people by the planet's dimension id (docs/planet-peoples.md).
 * The record is the truth; camps in the world and members on it are views of it.
 */
public final class PlanetPeoplesData extends WorldStore<Map<String, PlanetPeople>> {
    public static final String NAME = "primordia_planet_peoples";

    /** One memory of a team: a kind and how far it moves the mood now (brief G's {@link Memory}). */
    private static final Codec<Memory> MEMORY = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("kind").forGetter(Memory::kind),
            Codec.DOUBLE.fieldOf("value").forGetter(Memory::value),
            Codec.LONG.fieldOf("day").forGetter(Memory::day),
            WorldCodecs.field(Codec.INT, "times", 1).forGetter(Memory::times),
            WorldCodecs.field(Codec.STRING, "by", "").forGetter(Memory::by)).apply(i, Memory::new));

    /** A team's memories, saved as a list, one entry a kind. */
    private static final Codec<Map<String, Memory>> MEMORIES = WorldCodecs.list(MEMORY).xmap(l -> {
        Map<String, Memory> m = new java.util.LinkedHashMap<>();
        for (Memory x : l) m.put(x.kind(), x);
        return m;
    }, m -> List.copyOf(m.values()));

    private static final Codec<Need> NEED = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(WorldCodecs.byName(Need.Kind.class), "kind", Need.Kind.NONE).forGetter(Need::kind),
            WorldCodecs.field(Codec.LONG, "since", 0L).forGetter(Need::since),
            WorldCodecs.field(Codec.INT, "other", -1).forGetter(Need::other),
            WorldCodecs.field(Codec.STRING, "item", "").forGetter(Need::item),
            WorldCodecs.field(Codec.INT, "progress", 0).forGetter(Need::progress),
            WorldCodecs.field(Codec.LONG, "met_day", -1L).forGetter(Need::metDay),
            WorldCodecs.field(WorldCodecs.list(Codec.STRING), "paid", List.of()).forGetter(Need::paid)).apply(i, Need::new));

    /** What a camp knows of teams, kept apart from its own state so a camp has no more than sixteen fields to a codec. */
    private record Teams(List<UUID> lifted, Map<String, Camp.Meeting> met, List<String> seen, Map<String, Map<String, Memory>> memories,
                         List<String> feared, List<String> crew, Map<String, Integer> rewarded) {
        static Teams of(Camp c) {
            return new Teams(c.lifted(), c.met(), c.seen(), c.memories(), c.feared(), c.crew(), c.rewarded());
        }
    }

    private static final Teams NO_TEAMS = new Teams(List.of(), Map.of(), List.of(), Map.of(), List.of(), List.of(), Map.of());

    private static final Codec<Teams> TEAMS = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(WorldCodecs.list(WorldCodecs.UUID_TEXT), "lifted", List.of()).forGetter(Teams::lifted),
            WorldCodecs.field(WorldCodecs.map(Codec.STRING, WorldCodecs.byName(Camp.Meeting.class)), "met", Map.of()).forGetter(Teams::met),
            WorldCodecs.field(WorldCodecs.list(Codec.STRING), "seen", List.of()).forGetter(Teams::seen),
            WorldCodecs.field(WorldCodecs.map(Codec.STRING, MEMORIES), "memories", Map.of()).forGetter(Teams::memories),
            WorldCodecs.field(WorldCodecs.list(Codec.STRING), "feared", List.of()).forGetter(Teams::feared),
            WorldCodecs.field(WorldCodecs.list(Codec.STRING), "crew", List.of()).forGetter(Teams::crew),
            WorldCodecs.field(WorldCodecs.map(Codec.STRING, Codec.INT), "rewarded", Map.of()).forGetter(Teams::rewarded)).apply(i, Teams::new));

    /** A camp's young, harm and need, kept apart for the same reason. */
    private record Life(int young, int harm, Need need) {
        static Life of(Camp c) {
            return new Life(c.young(), c.harm(), c.need());
        }
    }

    private static final Codec<Life> LIFE = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(Codec.INT, "young", 0).forGetter(Life::young),
            WorldCodecs.field(Codec.INT, "harm", 0).forGetter(Life::harm),
            WorldCodecs.field(NEED, "need", Need.NONE).forGetter(Life::need)).apply(i, Life::new));

    static final Codec<Camp> CAMP = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("index").forGetter(Camp::index),
            Codec.INT.fieldOf("x").forGetter(Camp::x),
            Codec.INT.fieldOf("z").forGetter(Camp::z),
            WorldCodecs.field(Codec.INT, "turn", 0).forGetter(Camp::turn),
            WorldCodecs.field(Codec.STRING, "name", "").forGetter(Camp::name),
            WorldCodecs.field(WorldCodecs.byName(RivalPersonality.Trait.class), "trait", RivalPersonality.Trait.AUSTERE).forGetter(Camp::trait),
            Codec.INT.fieldOf("room").forGetter(Camp::room),
            Codec.INT.fieldOf("population").forGetter(Camp::population),
            WorldCodecs.field(Codec.INT, "food", 0).forGetter(Camp::food),
            WorldCodecs.field(Codec.INT, "huts", 0).forGetter(Camp::huts),
            WorldCodecs.field(Codec.INT, "tools", 0).forGetter(Camp::tools),
            WorldCodecs.field(Codec.LONG, "chief_down_until", 0L).forGetter(Camp::chiefDownUntil),
            WorldCodecs.field(Codec.BOOL, "built", false).forGetter(Camp::built),
            WorldCodecs.field(Codec.INT, "hungry", 0).forGetter(Camp::hungry),
            WorldCodecs.field(LIFE, "life", new Life(0, 0, Need.NONE)).forGetter(Life::of),
            WorldCodecs.field(TEAMS, "teams", NO_TEAMS).forGetter(Teams::of)
    ).apply(i, (index, x, z, turn, name, trait, room, pop, food, huts, tools, down, built, hungry, l, t) ->
            new Camp(index, x, z, turn, name, trait, room, pop, food, huts, tools, down, built, hungry, l.young(), l.harm(), l.need(),
                    t.lifted(), t.met(), t.seen(), t.memories(), t.feared(), t.crew(), t.rewarded())));

    private static final Codec<PlanetPeople.Bond> BOND = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("a").forGetter(PlanetPeople.Bond::a),
            Codec.INT.fieldOf("b").forGetter(PlanetPeople.Bond::b),
            WorldCodecs.byName(PlanetPeople.Tie.class).fieldOf("tie").forGetter(PlanetPeople.Bond::tie)).apply(i, PlanetPeople.Bond::new));

    private static final Codec<PlanetPeople.Uplift> UPLIFT = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(Codec.STRING, "team", "").forGetter(PlanetPeople.Uplift::team),
            WorldCodecs.field(Codec.LONG, "day", -1L).forGetter(PlanetPeople.Uplift::day)).apply(i, PlanetPeople.Uplift::new));

    static final Codec<PlanetPeople> PEOPLE = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("planet").forGetter(PlanetPeople::planet),
            Codec.LONG.fieldOf("seed").forGetter(PlanetPeople::seed),
            WorldCodecs.field(Codec.LONG, "day", -1L).forGetter(PlanetPeople::day),
            WorldCodecs.field(WorldCodecs.list(CAMP), "camps", List.of()).forGetter(PlanetPeople::camps),
            WorldCodecs.field(WorldCodecs.list(BOND), "bonds", List.of()).forGetter(PlanetPeople::bonds),
            WorldCodecs.field(WorldCodecs.list(Codec.STRING), "allies", List.of()).forGetter(PlanetPeople::allies),
            WorldCodecs.field(UPLIFT, "uplift", PlanetPeople.Uplift.NONE).forGetter(PlanetPeople::uplift)).apply(i, PlanetPeople::new));

    static final Codec<Map<String, PlanetPeople>> CODEC = WorldCodecs.field(WorldCodecs.map(Codec.STRING, PEOPLE), "peoples", Map.of()).codec();
    public static final Kind<Map<String, PlanetPeople>, PlanetPeoplesData> KIND = WorldStore.kind(NAME, SaveFormats.PLANET_PEOPLES, CODEC, Map::of, PlanetPeoplesData::new);
    public static final Factory<PlanetPeoplesData> FACTORY = KIND.factory();

    private PlanetPeoplesData(Map<String, PlanetPeople> peoples) {
        super(KIND, peoples);
    }

    public static PlanetPeoplesData get(MinecraftServer server) {
        return KIND.get(server);
    }

    public Optional<PlanetPeople> of(String planet) {
        return Optional.ofNullable(get().get(planet));
    }

    void put(PlanetPeople p) {
        update(m -> WorldCodecs.with(m, p.planet(), p));
    }

    void remove(String planet) {
        update(m -> WorldCodecs.without(m, planet));
    }
}
