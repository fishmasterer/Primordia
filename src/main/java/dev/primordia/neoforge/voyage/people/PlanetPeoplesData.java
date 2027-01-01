package dev.primordia.neoforge.voyage.people;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.galaxy.people.Camp;
import dev.primordia.core.galaxy.people.Cities;
import dev.primordia.core.galaxy.people.City;
import dev.primordia.core.galaxy.people.CityBook;
import dev.primordia.core.faction.Memory;
import dev.primordia.core.galaxy.people.Need;
import dev.primordia.core.galaxy.people.PlanetPeople;
import dev.primordia.core.galaxy.people.Uplift;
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
                         List<String> feared, List<String> crew, Map<String, Integer> rewarded, List<String> taught) {
        static Teams of(Camp c) {
            return new Teams(c.lifted(), c.met(), c.seen(), c.memories(), c.feared(), c.crew(), c.rewarded(), c.taught());
        }
    }

    private static final Teams NO_TEAMS = new Teams(List.of(), Map.of(), List.of(), Map.of(), List.of(), List.of(), Map.of(), List.of());

    private static final Codec<Teams> TEAMS = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(WorldCodecs.list(WorldCodecs.UUID_TEXT), "lifted", List.of()).forGetter(Teams::lifted),
            WorldCodecs.field(WorldCodecs.map(Codec.STRING, WorldCodecs.byName(Camp.Meeting.class)), "met", Map.of()).forGetter(Teams::met),
            WorldCodecs.field(WorldCodecs.list(Codec.STRING), "seen", List.of()).forGetter(Teams::seen),
            WorldCodecs.field(WorldCodecs.map(Codec.STRING, MEMORIES), "memories", Map.of()).forGetter(Teams::memories),
            WorldCodecs.field(WorldCodecs.list(Codec.STRING), "feared", List.of()).forGetter(Teams::feared),
            WorldCodecs.field(WorldCodecs.list(Codec.STRING), "crew", List.of()).forGetter(Teams::crew),
            WorldCodecs.field(WorldCodecs.map(Codec.STRING, Codec.INT), "rewarded", Map.of()).forGetter(Teams::rewarded),
            WorldCodecs.unless(WorldCodecs.list(Codec.STRING), "taught", List.of()).forGetter(Teams::taught)).apply(i, Teams::new));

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
                    t.lifted(), t.met(), t.seen(), t.memories(), t.feared(), t.crew(), t.rewarded(), t.taught())));

    private static final Codec<PlanetPeople.Bond> BOND = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("a").forGetter(PlanetPeople.Bond::a),
            Codec.INT.fieldOf("b").forGetter(PlanetPeople.Bond::b),
            WorldCodecs.byName(PlanetPeople.Tie.class).fieldOf("tie").forGetter(PlanetPeople.Bond::tie)).apply(i, PlanetPeople.Bond::new));

    // A city's dealings: every field left out at its default, so a city nobody dealt with saves an empty book. Added with no
    // save step while planet_peoples v3 is unreleased (P6-b): if a release ships v3 without it, add a no-op step here so an
    // older jar can't load a newer file and drop the books.
    private static final Codec<CityBook.Deal> DEAL = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.optionalFieldOf("taken", -1L).forGetter(CityBook.Deal::taken),
            Codec.INT.optionalFieldOf("ask", 0).forGetter(CityBook.Deal::ask),
            Codec.LONG.optionalFieldOf("done", -1L).forGetter(CityBook.Deal::done),
            Codec.INT.optionalFieldOf("rewarded", -1).forGetter(CityBook.Deal::rewarded),
            Codec.BOOL.optionalFieldOf("crew", false).forGetter(CityBook.Deal::crew),
            Codec.LONG.optionalFieldOf("sold_day", -1L).forGetter(CityBook.Deal::soldDay),
            Codec.INT.optionalFieldOf("sold", 0).forGetter(CityBook.Deal::sold),
            Codec.LONG.optionalFieldOf("stole_day", -1L).forGetter(CityBook.Deal::stoleDay),
            Codec.LONG.optionalFieldOf("spice_day", -1L).forGetter(CityBook.Deal::spiceDay),
            Codec.INT.optionalFieldOf("terms", -1).forGetter(CityBook.Deal::terms),
            Codec.INT.optionalFieldOf("trips", 0).forGetter(CityBook.Deal::trips)).apply(i, CityBook.Deal::new));
    private static final Codec<CityBook.Tribute> TRIBUTE = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("left", 0).forGetter(CityBook.Tribute::left),
            Codec.LONG.optionalFieldOf("paid", -1L).forGetter(CityBook.Tribute::paid)).apply(i, CityBook.Tribute::new));
    private static final Codec<CityBook> BOOK = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.map(Codec.STRING, DEAL).optionalFieldOf("deals", Map.of()).forGetter(CityBook::deals),
            WorldCodecs.map(Codec.STRING, TRIBUTE).optionalFieldOf("tribute", Map.of()).forGetter(CityBook::tribute),
            Codec.INT.optionalFieldOf("burnt", 0).forGetter(CityBook::burnt),
            Codec.BOOL.optionalFieldOf("ruin", false).forGetter(CityBook::ruin)).apply(i, CityBook::new));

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
            WorldCodecs.field(WorldCodecs.map(Codec.STRING, MEMORIES), "memories", Map.of()).forGetter(City::memories),
            WorldCodecs.field(BOOK, "book", CityBook.EMPTY).forGetter(City::book)).apply(i, City::new));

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

    private static final Codec<Uplift> UPLIFT = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(Codec.STRING, "team", "").forGetter(Uplift::team),
            WorldCodecs.field(Codec.INT, "camp", -1).forGetter(Uplift::camp),
            WorldCodecs.field(Codec.INT, "city", -1).forGetter(Uplift::city),
            WorldCodecs.field(Codec.INT, "x", 0).forGetter(Uplift::x),
            WorldCodecs.field(Codec.INT, "y", 0).forGetter(Uplift::y),
            WorldCodecs.field(Codec.INT, "z", 0).forGetter(Uplift::z),
            WorldCodecs.field(Codec.INT, "dawns", 0).forGetter(Uplift::dawns),
            WorldCodecs.field(Codec.BOOL, "done", false).forGetter(Uplift::done),
            WorldCodecs.field(Codec.INT, "away", 0).forGetter(Uplift::away),
            WorldCodecs.field(Codec.STRING, "lapsed", "").forGetter(Uplift::lapsed)).apply(i, Uplift::new));

    static final Codec<PlanetPeople> PEOPLE = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("planet").forGetter(PlanetPeople::planet),
            Codec.LONG.fieldOf("seed").forGetter(PlanetPeople::seed),
            WorldCodecs.field(Codec.LONG, "day", -1L).forGetter(PlanetPeople::day),
            WorldCodecs.field(WorldCodecs.list(CAMP), "camps", List.of()).forGetter(PlanetPeople::camps),
            WorldCodecs.field(WorldCodecs.list(BOND), "bonds", List.of()).forGetter(PlanetPeople::bonds),
            WorldCodecs.field(WorldCodecs.list(Codec.STRING), "allies", List.of()).forGetter(PlanetPeople::allies),
            WorldCodecs.field(UPLIFT, "uplift", Uplift.NONE).forGetter(PlanetPeople::uplift),
            CITIES.optionalFieldOf("cities").forGetter(PlanetPeople::cities)).apply(i, (planet, seed, day, camps, bonds, allies, uplift, cities) ->
                    new PlanetPeople(planet, seed, day, camps, bonds, allies, uplift, cities.filter(c -> !c.cities().isEmpty()))));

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
