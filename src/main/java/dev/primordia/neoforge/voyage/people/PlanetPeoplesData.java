package dev.primordia.neoforge.voyage.people;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.galaxy.people.Camp;
import dev.primordia.core.galaxy.people.Cities;
import dev.primordia.core.galaxy.people.City;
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

    private static final Codec<City> CITY = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("index").forGetter(City::index),
            Codec.INT.fieldOf("x").forGetter(City::x),
            Codec.INT.fieldOf("z").forGetter(City::z),
            Codec.INT.fieldOf("founder").forGetter(City::founder),
            Codec.INT.fieldOf("nation").forGetter(City::nation),
            WorldCodecs.field(Codec.STRING, "name", "").forGetter(City::name),
            WorldCodecs.field(WorldCodecs.byName(CitySize.class), "size", CitySize.TOWN).forGetter(City::size),
            WorldCodecs.field(Codec.INT, "wealth", 0).forGetter(City::wealth),
            WorldCodecs.field(Codec.INT, "garrison", 0).forGetter(City::garrison),
            WorldCodecs.field(Codec.INT, "engines", 0).forGetter(City::engines),
            WorldCodecs.field(Codec.INT, "wall", 0).forGetter(City::wall),
            WorldCodecs.field(Codec.INT, "y", City.UNBUILT).forGetter(City::y),
            WorldCodecs.field(Codec.INT, "rows", 0).forGetter(City::rows),
            WorldCodecs.field(WorldCodecs.list(Codec.STRING), "seen", List.of()).forGetter(City::seen),
            WorldCodecs.field(WorldCodecs.map(Codec.STRING, WorldCodecs.list(MEMORY)), "memories", Map.of()).forGetter(City::memories)).apply(i, City::new));

    private static final Codec<Cities.Nation> NATION = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("index").forGetter(Cities.Nation::index),
            Codec.STRING.fieldOf("colour").forGetter(Cities.Nation::colour),
            WorldCodecs.field(WorldCodecs.byName(RivalTrait.class), "trait", RivalTrait.BUILDER).forGetter(Cities.Nation::trait)).apply(i, Cities.Nation::new));

    private static final Codec<Cities.Pact> PACT = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("a").forGetter(Cities.Pact::a),
            Codec.INT.fieldOf("b").forGetter(Cities.Pact::b),
            WorldCodecs.byName(Cities.State.class).fieldOf("state").forGetter(Cities.Pact::state)).apply(i, Cities.Pact::new));

    private static final Codec<Cities.March> MARCH = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("from").forGetter(Cities.March::from),
            Codec.INT.fieldOf("to").forGetter(Cities.March::to),
            Codec.INT.fieldOf("nation").forGetter(Cities.March::nation),
            Codec.INT.fieldOf("vehicles").forGetter(Cities.March::vehicles),
            Codec.LONG.fieldOf("day").forGetter(Cities.March::day)).apply(i, Cities.March::new));

    private static final Codec<Cities.Program> PROGRAM = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.byName(Cities.Stage.class).fieldOf("stage").forGetter(Cities.Program::stage),
            WorldCodecs.field(Codec.INT, "dawns", 0).forGetter(Cities.Program::dawns)).apply(i, Cities.Program::new));

    static final Codec<Cities> CITIES = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(WorldCodecs.list(CITY), "cities", List.of()).forGetter(Cities::cities),
            WorldCodecs.field(WorldCodecs.list(NATION), "nations", List.of()).forGetter(Cities::nations),
            WorldCodecs.field(WorldCodecs.list(PACT), "pacts", List.of()).forGetter(Cities::pacts),
            WorldCodecs.field(WorldCodecs.list(MARCH), "marches", List.of()).forGetter(Cities::marches),
            WorldCodecs.field(Codec.INT, "calm", 0).forGetter(Cities::calm),
            WorldCodecs.field(Codec.INT, "united", -1).forGetter(Cities::united),
            WorldCodecs.field(PROGRAM, "program", Cities.Program.NONE).forGetter(Cities::program)).apply(i, (c, n, p, m, calm, united, program) -> new Cities(c, n, p, m, calm, united, program).mended()));

    static final Codec<PlanetPeople> PEOPLE = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("planet").forGetter(PlanetPeople::planet),
            Codec.LONG.fieldOf("seed").forGetter(PlanetPeople::seed),
            WorldCodecs.field(Codec.LONG, "day", -1L).forGetter(PlanetPeople::day),
            WorldCodecs.field(WorldCodecs.list(CAMP), "camps", List.of()).forGetter(PlanetPeople::camps),
            WorldCodecs.field(WorldCodecs.list(BOND), "bonds", List.of()).forGetter(PlanetPeople::bonds),
            CITIES.optionalFieldOf("cities").forGetter(PlanetPeople::cities)).apply(i, (planet, seed, day, camps, bonds, cities) ->
                    new PlanetPeople(planet, seed, day, camps, bonds, cities.filter(c -> !c.cities().isEmpty()))));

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
