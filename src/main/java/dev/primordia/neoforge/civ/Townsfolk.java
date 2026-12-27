package dev.primordia.neoforge.civ;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.crew.HouseNames;
import dev.primordia.core.civ.folk.Skill;
import dev.primordia.core.civ.folk.Trade;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.species.SpeciesRegistry;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * What a town keeps of its people beside the members themselves (docs/townsfolk.md): what their work taught them and which
 * city they came from, the names of its Houses, and those on their way to it.
 */
public final class Townsfolk {
    private Townsfolk() {}

    /** One citizen: what they learnt, and the city whose kind they are; empty for the town's own. */
    public record Person(Skill skill, Optional<UUID> city) {
        static final Person NONE = new Person(Skill.NONE, Optional.empty());
    }

    /** Some who are on their way to the town, all of one city's kind, or of its own. */
    public record Group(Optional<UUID> city, int count) {}

    /** What the family that lived in a House before towns filled by themselves leaves its people: the trade they learnt, or "", and their city. */
    record Lived(String job, Optional<UUID> city) {}

    /**
     * One town's.
     *
     * @param names   what Houses go by, by their plot, where it isn't the name of the plot itself
     * @param lived   what the families of an older world leave their people, until each of them has it
     * @param kept    what Rooted families of an older world gave the town, which it has for good
     * @param ordered whether an older world's standing order for families ended, and nobody has been told yet
     * @param size    how big the town has become, once that is known
     */
    public record Of(Map<UUID, Person> people, Map<String, HouseNames.Name> names, Map<String, Lived> lived, List<Trade> kept, List<Group> waiting, boolean ordered, Optional<CitySize> size) {
        static final Of NONE = new Of(Map.of(), Map.of(), Map.of(), List.of(), List.of(), false, Optional.empty());

        public Of {
            people = Map.copyOf(people);
            names = Map.copyOf(names);
            lived = Map.copyOf(lived);
            kept = List.copyOf(kept);
            waiting = waiting.stream().filter(g -> g.count() > 0).toList();
        }

        public Person person(UUID who) {
            return people.getOrDefault(who, Person.NONE);
        }

        Of withPeople(Map<UUID, Person> p) {
            return new Of(p, names, lived, kept, waiting, ordered, size);
        }

        Of with(UUID who, Person p) {
            return withPeople(WorldCodecs.with(people, who, p));
        }

        Of withNames(Map<String, HouseNames.Name> n) {
            return new Of(people, n, lived, kept, waiting, ordered, size);
        }

        Of withoutLived() {
            return new Of(people, names, Map.of(), kept, waiting, ordered, size);
        }

        Of with(Group g) {
            List<Group> all = new ArrayList<>(waiting);
            all.add(g);
            return withWaiting(all);
        }

        Of withWaiting(List<Group> w) {
            return new Of(people, names, lived, kept, w, ordered, size);
        }

        Of told() {
            return new Of(people, names, lived, kept, waiting, false, size);
        }

        Of withSize(CitySize s) {
            return new Of(people, names, lived, kept, waiting, ordered, Optional.of(s));
        }

        /** How many are on their way. */
        public int coming() {
            return waiting.stream().mapToInt(Group::count).sum();
        }
    }

    record Kept(Map<UUID, Of> towns) {
        private static final Codec<HouseNames.Name> NAME = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("Word").forGetter(HouseNames.Name::word),
                WorldCodecs.field(Codec.INT, "Nth", 1).forGetter(HouseNames.Name::nth)
        ).apply(i, HouseNames.Name::new));
        private static final Codec<Person> PERSON = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.STRING, "Job", "").forGetter(p -> p.skill().job()),
                WorldCodecs.field(Codec.INT, "Days", 0).forGetter(p -> p.skill().days()),
                WorldCodecs.field(Codec.STRING, "Good", "").forGetter(p -> p.skill().good()),
                WorldCodecs.optional(WorldCodecs.UUID_TEXT, "City").forGetter(Person::city)
        ).apply(i, (job, days, good, city) -> new Person(new Skill(job, days, good), city)));
        private static final Codec<Lived> LIVED = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.STRING, "Job", "").forGetter(Lived::job),
                WorldCodecs.optional(WorldCodecs.UUID_TEXT, "City").forGetter(Lived::city)
        ).apply(i, Lived::new));
        private static final Codec<Group> GROUP = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.optional(WorldCodecs.UUID_TEXT, "City").forGetter(Group::city),
                WorldCodecs.field(Codec.INT, "Count", 0).forGetter(Group::count)
        ).apply(i, Group::new));
        private static final Codec<Of> TOWN = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, PERSON), "People", Map.<UUID, Person>of()).forGetter(Of::people),
                WorldCodecs.field(WorldCodecs.map(Codec.STRING, NAME), "Names", Map.<String, HouseNames.Name>of()).forGetter(Of::names),
                WorldCodecs.field(WorldCodecs.map(Codec.STRING, LIVED), "Lived", Map.<String, Lived>of()).forGetter(Of::lived),
                WorldCodecs.field(WorldCodecs.list(WorldCodecs.byId(Trade::byId, Trade::id, "trade")), "Kept", List.<Trade>of()).forGetter(Of::kept),
                WorldCodecs.field(WorldCodecs.list(GROUP), "Waiting", List.<Group>of()).forGetter(Of::waiting),
                WorldCodecs.flag("Ordered").forGetter(Of::ordered),
                WorldCodecs.optional(WorldCodecs.byName(CitySize.class), "Size").forGetter(Of::size)
        ).apply(i, Of::new));
        static final Codec<Kept> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, TOWN), "Towns", Map.<UUID, Of>of()).forGetter(Kept::towns)
        ).apply(i, Kept::new));
    }

    public static final class Data extends WorldStore<Kept> {
        /** The name from when a town's people were families, so that an older world's are found. */
        public static final String NAME = "primordia_town_families";
        public static final Kind<Kept, Data> KIND = WorldStore.kind(NAME, SaveFormats.TOWN_FAMILIES, Kept.CODEC, () -> new Kept(Map.of()), Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Kept k) {
            super(KIND, k);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    // ---- reading ----------------------------------------------------------------------------------------------------

    public static Of of(MinecraftServer server, UUID town) {
        return Data.get(server).get().towns().getOrDefault(town, Of.NONE);
    }

    public static void update(MinecraftServer server, UUID town, UnaryOperator<Of> change) {
        Of was = of(server, town), now = change.apply(was);
        if (!now.equals(was)) Data.get(server).update(k -> new Kept(WorldCodecs.with(k.towns(), town, now)));
    }

    public static void forget(MinecraftServer server, UUID town) {
        if (Data.get(server).get().towns().containsKey(town)) Data.get(server).update(k -> new Kept(WorldCodecs.without(k.towns(), town)));
    }

    /** The body of a city's people. */
    public static Optional<Genome> body(MinecraftServer server, UUID city) {
        return RivalCityData.get(server).get(city).flatMap(c -> SpeciesRegistry.get(server).find(c.species())).map(s -> s.body());
    }

    /** The body a member has when it isn't there to see: its city's people's, or the tribe's own. */
    public static Optional<Genome> body(MinecraftServer server, Tribe t, TribeMember m) {
        Of o = of(server, t.id());
        Optional<UUID> city = o.person(m.id()).city().or(() -> m.kin() ? Optional.ofNullable(o.lived().get(m.home())).flatMap(Lived::city) : Optional.empty());
        return city.isPresent() ? body(server, city.get()) : Optional.ofNullable(t.copy().body());
    }

    /** The job a member is gifted at because of the work it did here, or "". */
    public static String gift(MinecraftServer server, UUID town, UUID member) {
        return of(server, town).person(member).skill().good();
    }

    // ---- what its best buildings give -------------------------------------------------------------------------------------

    /** How many times the town has what a trade gives. */
    static int times(MinecraftServer server, UUID town, Trade trade) {
        return trade.times(TownSavedData.get(server).buildings(town), java.util.Set.copyOf(of(server, town).kept()));
    }

    /** Whether this member's work gets what its trade gives. */
    public static boolean helps(MinecraftServer server, Tribe t, UUID member, Trade trade) {
        return t.find(member).filter(m -> trade.jobs.contains(m.role())).isPresent() && times(server, t.id(), trade) > 0;
    }

    /** How many members feed themselves and take nothing from the store. */
    public static int fed(MinecraftServer server, Tribe t) {
        return Trade.fed((int) t.members().stream().filter(m -> Trade.FEED.jobs.contains(m.role())).count(), times(server, t.id(), Trade.FEED));
    }

    /** What the town's Playhouses add to what entertains it. */
    static double leisure(MinecraftServer server, UUID town) {
        return Trade.CHEER_LEISURE * times(server, town, Trade.CHEER);
    }

    /** How much a wounded member mends each time. */
    public static int mending(MinecraftServer server, UUID town) {
        return 1 + times(server, town, Trade.HEAL);
    }

    /** Reads one town's from a saved tag, as when a world is opened. */
    public static void forTestsLoad(MinecraftServer server, UUID town, net.minecraft.nbt.CompoundTag saved) {
        Of o = Data.FACTORY.deserializer().apply(saved, server.registryAccess()).get().towns().get(town);
        update(server, town, x -> o);
    }

    // ---- the Houses' names ------------------------------------------------------------------------------------------------

    /** What each of these Houses goes by. */
    static List<HouseNames.Name> names(MinecraftServer server, UUID town, List<Homes.House> houses) {
        return HouseNames.of(houses.stream().map(Homes.House::plot).toList(), of(server, town).names());
    }

    /** What the House on a plot goes by, if one stands there. */
    static Optional<HouseNames.Name> name(MinecraftServer server, UUID town, String plot) {
        List<Homes.House> houses = Homes.of(server, town);
        for (int i = 0; i < houses.size(); i++) if (houses.get(i).plot().equals(plot)) return Optional.of(names(server, town, houses).get(i));
        return Optional.empty();
    }

    /** A House was put up on another plot: its people and its name go along. */
    static void moved(MinecraftServer server, UUID town, String from, String to) {
        if (from.equals(to)) return;
        Optional<HouseNames.Name> name = name(server, town, from).or(() -> Optional.ofNullable(of(server, town).names().get(from)));
        Homes.trade(server, town, from, to);
        name.ifPresent(n -> update(server, town, o -> {
            Map<String, HouseNames.Name> all = new HashMap<>(o.names());
            all.remove(from);
            all.put(to, n);
            return o.withNames(all);
        }));
    }

    /** Drops what is kept of Houses and members who are gone. */
    static void tidy(MinecraftServer server, Tribe t) {
        Of o = of(server, t.id());
        if (!o.people().keySet().stream().allMatch(t::has)) {
            Map<UUID, Person> left = new HashMap<>(o.people());
            left.keySet().removeIf(id -> !t.has(id));
            update(server, t.id(), x -> x.withPeople(left));
        }
        List<String> stand = TownSavedData.get(server).buildings(t.id()).stream().filter(b -> b.kind() == TownBuilding.HOUSE).map(b -> b.plot().key()).toList();
        if (!stand.containsAll(o.names().keySet())) {
            Map<String, HouseNames.Name> left = new HashMap<>(o.names());
            left.keySet().retainAll(stand);
            update(server, t.id(), x -> x.withNames(left));
        }
    }
}
