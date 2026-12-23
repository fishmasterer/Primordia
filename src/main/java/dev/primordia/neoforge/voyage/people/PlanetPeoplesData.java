package dev.primordia.neoforge.voyage.people;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.galaxy.people.Camp;
import dev.primordia.core.galaxy.people.Memory;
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

    private static final Codec<Memory> MEMORY = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("kind").forGetter(Memory::kind),
            Codec.INT.fieldOf("weight").forGetter(Memory::weight),
            Codec.LONG.fieldOf("day").forGetter(Memory::day)).apply(i, Memory::new));

    /** What a camp knows of teams, kept apart from its own state so a camp has fewer than sixteen fields to a codec. */
    private record Teams(List<UUID> lifted, Map<String, Camp.Meeting> met, List<String> seen, Map<String, List<Memory>> memories) {
        static Teams of(Camp c) {
            return new Teams(c.lifted(), c.met(), c.seen(), c.memories());
        }
    }

    private static final Codec<Teams> TEAMS = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(WorldCodecs.list(WorldCodecs.UUID_TEXT), "lifted", List.of()).forGetter(Teams::lifted),
            WorldCodecs.field(WorldCodecs.map(Codec.STRING, WorldCodecs.byName(Camp.Meeting.class)), "met", Map.of()).forGetter(Teams::met),
            WorldCodecs.field(WorldCodecs.list(Codec.STRING), "seen", List.of()).forGetter(Teams::seen),
            WorldCodecs.field(WorldCodecs.map(Codec.STRING, WorldCodecs.list(MEMORY)), "memories", Map.of()).forGetter(Teams::memories)).apply(i, Teams::new));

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
            WorldCodecs.field(TEAMS, "teams", new Teams(List.of(), Map.of(), List.of(), Map.of())).forGetter(Teams::of)
    ).apply(i, (index, x, z, turn, name, trait, room, pop, food, huts, tools, down, built, hungry, t) ->
            new Camp(index, x, z, turn, name, trait, room, pop, food, huts, tools, down, built, hungry, t.lifted(), t.met(), t.seen(), t.memories())));

    private static final Codec<PlanetPeople.Bond> BOND = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("a").forGetter(PlanetPeople.Bond::a),
            Codec.INT.fieldOf("b").forGetter(PlanetPeople.Bond::b),
            WorldCodecs.byName(PlanetPeople.Tie.class).fieldOf("tie").forGetter(PlanetPeople.Bond::tie)).apply(i, PlanetPeople.Bond::new));

    static final Codec<PlanetPeople> PEOPLE = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("planet").forGetter(PlanetPeople::planet),
            Codec.LONG.fieldOf("seed").forGetter(PlanetPeople::seed),
            WorldCodecs.field(Codec.LONG, "day", -1L).forGetter(PlanetPeople::day),
            WorldCodecs.field(WorldCodecs.list(CAMP), "camps", List.of()).forGetter(PlanetPeople::camps),
            WorldCodecs.field(WorldCodecs.list(BOND), "bonds", List.of()).forGetter(PlanetPeople::bonds)).apply(i, PlanetPeople::new));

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
