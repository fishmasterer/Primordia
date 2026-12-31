package dev.primordia.neoforge.civ.rival;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.Civilization;
import dev.primordia.core.civ.rival.CivilizationRules;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The rival civilizations of a world ({@code docs/civilizations.md}, rules in {@link CivilizationRules}): which cities stand under
 * which ruler. A city is put in one once, the first time it is seen here, and from then on only changes hands: a city a town
 * holds is in none, one that another city took in is in that city's, and one that is free again goes back where it was.
 *
 * <p>War, peace, pacts and tribute are the ruler's: what a town has agreed with a civilization is kept in its standing with
 * the capital, and moves with the seat. Ask {@link #seat} for the city that speaks for another, never assume a city stands alone.
 */
public final class Civilizations {
    private Civilizations() {}

    /** @param apart cities that are in none for good, as a town held them when they came to be grouped */
    public record Kept(List<Civilization> all, List<UUID> apart) {
        static final Kept NONE = new Kept(List.of(), List.of());

        public Kept {
            all = List.copyOf(all);
            apart = List.copyOf(apart);
        }
    }

    public static final class Data extends WorldStore<Kept> {
        public static final String NAME = "primordia_civilizations";
        private static final Codec<Civilization.Member> MEMBER = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("City").forGetter(Civilization.Member::city),
                WorldCodecs.field(Codec.INT, "OfRuler", 0).forGetter(Civilization.Member::ofRuler)
        ).apply(i, Civilization.Member::new));
        private static final Codec<Civilization> CIVILIZATION = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Id").forGetter(Civilization::id),
                Codec.STRING.fieldOf("Dim").forGetter(Civilization::dim),
                Codec.STRING.fieldOf("Name").forGetter(Civilization::name),
                WorldCodecs.field(Codec.INT, "Colour", 0).forGetter(Civilization::colour),
                WorldCodecs.field(WorldCodecs.byName(RivalTrait.class), "Look", RivalTrait.BUILDER).forGetter(Civilization::look),
                WorldCodecs.UUID.fieldOf("Capital").forGetter(Civilization::capital),
                WorldCodecs.field(Codec.INT, "Reign", 0).forGetter(Civilization::reign),
                WorldCodecs.field(WorldCodecs.list(MEMBER), "Cities", List.<Civilization.Member>of()).forGetter(Civilization::members),
                WorldCodecs.field(WorldCodecs.list(WorldCodecs.UUID), "Lost", List.<UUID>of()).forGetter(Civilization::lost)
        ).apply(i, Civilization::new));
        static final Codec<Kept> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(CIVILIZATION), "Civilizations", List.<Civilization>of()).forGetter(Kept::all),
                WorldCodecs.field(WorldCodecs.list(WorldCodecs.UUID), "Apart", List.<UUID>of()).forGetter(Kept::apart)
        ).apply(i, Kept::new));
        public static final Kind<Kept, Data> KIND = WorldStore.kind(NAME, SaveFormats.CIVILIZATIONS, CODEC, () -> Kept.NONE, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Kept k) {
            super(KIND, k);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }

        /** Which civilization each city is in, worked out anew whenever what is kept has changed: this is asked thousands of times a second. */
        private Kept indexed;
        private java.util.Map<UUID, Civilization> index = java.util.Map.of();

        Optional<Civilization> of(UUID city) {
            Kept now = get();
            if (indexed != now) {
                java.util.Map<UUID, Civilization> next = new java.util.HashMap<>();
                for (Civilization c : now.all()) for (Civilization.Member m : c.members()) next.putIfAbsent(m.city(), c);
                index = next;
                indexed = now;
            }
            return Optional.ofNullable(index.get(city));
        }
    }

    // ---- asking -----------------------------------------------------------------------------------------------------

    /** Every civilization there is or was, on every world. */
    public static List<Civilization> all(MinecraftServer server) {
        return Data.get(server).get().all();
    }

    /** The civilization a city is in. */
    public static Optional<Civilization> of(MinecraftServer server, UUID place) {
        return Data.get(server).of(lordly(server, place));
    }

    /** For a castle the city of the lord who holds it, whose side it is on; for a lord without a city the capital they live at; itself for a city, and for a castle that is nobody's. */
    public static UUID lordly(MinecraftServer server, UUID place) {
        RivalCityData data = RivalCityData.get(server);
        if (data.get(place).isEmpty()) return dev.primordia.neoforge.civ.war.Clans.livesAt(server, place).orElse(place);
        return data.lord(place).orElse(place);
    }

    /** The city whose chief settles war, peace, pacts and tribute for this one: its capital, or itself. */
    public static UUID seat(MinecraftServer server, UUID city) {
        return of(server, city).map(Civilization::capital).orElseGet(() -> lordly(server, city));
    }

    public static boolean isSeat(MinecraftServer server, UUID city) {
        return seat(server, city).equals(city);
    }

    /** Whether two cities stand under one ruler. */
    public static boolean together(MinecraftServer server, UUID a, UUID b) {
        return of(server, a).filter(c -> c.has(lordly(server, b))).isPresent();
    }

    /**
     * The city that speaks today for the side that {@code city} spoke for when it was written down: the capital of its civilization,
     * also when a town has taken {@code city} from it since; itself if it stands alone; empty if a town has it and nothing is left.
     */
    static Optional<UUID> standIn(MinecraftServer server, UUID city) {
        for (Civilization c : all(server)) if (!c.fallen() && (c.has(city) || c.lost().contains(city))) return Optional.of(c.capital());
        return RivalActs.holder(server, city).isPresent() ? Optional.empty() : Optional.of(city);
    }

    /** What to call the side a city is on: its civilization, or the city itself where it stands alone. */
    public static String label(MinecraftServer server, RivalCity c) {
        return of(server, c.id()).flatMap(Civilization::title).orElse(c.name());
    }

    /** How who stands by a city's bell is addressed: the ruler in a capital, or its governor while the ruler is on the road; elsewhere a governor. */
    public static String chief(MinecraftServer server, RivalCity c) {
        return ruled(server, c).map(n -> "Ruler of " + n).orElse("Governor of " + c.name());
    }

    /** How whoever leads a city looks ({@link dev.primordia.core.look.Dress#leader}): the same by the bell and on the roads. */
    public static int look(MinecraftServer server, java.util.UUID city) {
        return dev.primordia.neoforge.civ.war.Leaders.of(server, city).map(l -> dev.primordia.core.look.Dress.leader(l.lookSeed(), l.parentSeed()))
                .orElseGet(() -> dev.primordia.core.look.Dress.leader(city.getMostSignificantBits() ^ city.getLeastSignificantBits()));
    }

    /** Whether the ruler of a civilization is at home in this city and stands by its bell. One with a great hall receives there, and a governor is by the bell. */
    static boolean rulerIn(MinecraftServer server, RivalCity c) { return ruled(server, c).isPresent(); }

    /** The name of the civilization whose ruler stands by this city's bell. */
    private static Optional<String> ruled(MinecraftServer server, RivalCity c) {
        return of(server, c.id()).filter(v -> v.capital().equals(c.id())).flatMap(Civilization::title).filter(n -> !dev.primordia.neoforge.civ.war.Roamers.away(server, c.id()) && HallCourt.place(server, c).isEmpty());
    }

    /** The colour a city flies while no town holds it, 0xRRGGBB. */
    public static int colour(MinecraftServer server, RivalCity c) {
        return of(server, c.id()).map(Civilization::colour).orElse(c.colour());
    }

    /** The trait whose streets a city nobody holds builds. */
    static RivalTrait look(MinecraftServer server, RivalCity c) {
        return of(server, c.id()).map(Civilization::look).orElse(c.founded());
    }

    /** What a met city's card says of its civilization; empty for a city that stands alone. */
    static Optional<String> line(MinecraftServer server, RivalCity c, Town t) {
        Optional<Civilization> of = of(server, c.id()).filter(v -> !v.alone());
        if (of.isEmpty()) return Optional.empty();
        RivalCityData data = RivalCityData.get(server);
        List<String> met = new ArrayList<>();
        String capital = "";
        int unmet = 0;
        for (UUID id : of.get().cities()) {
            if (id.equals(c.id())) continue;
            Optional<RivalCity> o = data.get(id).filter(x -> knows(data, id, t));
            if (o.isEmpty()) unmet++;
            else {
                met.add(o.get().name());
                if (id.equals(of.get().capital())) capital = o.get().name();
            }
        }
        return Optional.of(CivilizationRules.line(of.get().name(), capital, of.get().capital().equals(c.id()), met, unmet));
    }

    static boolean knows(RivalCityData data, UUID city, Town t) {
        return data.existing(city, t.id()).map(CityStanding::met).orElse(false);
    }

    // ---- keeping ----------------------------------------------------------------------------------------------------

    /**
     * Puts every city that isn't in a civilization yet into one, once for each city, and brings the rest up to date. A city with no
     * neighbour stands alone until one comes.
     */
    public static void ensure(MinecraftServer server) {
        ensure(server, RivalCityData.get(server).all());
    }

    /** The same for these cities only (tests). */
    public static void ensure(MinecraftServer server, List<RivalCity> cities) {
        Kept k = Data.get(server).get();
        Set<UUID> known = new HashSet<>(k.apart());
        for (Civilization c : k.all()) {
            known.addAll(c.cities());
            known.addAll(c.lost());
        }
        RivalActs.Data acts = RivalActs.Data.get(server);
        Map<String, List<RivalCity>> fresh = new LinkedHashMap<>();
        List<UUID> apart = new ArrayList<>(k.apart());
        for (RivalCity c : cities) {
            if (known.contains(c.id()) || !counts(server, c.id()) || RivalCityData.get(server).outer(c.id())) continue; // the far ones join together, once all are found
            if (RivalActs.holder(server, c.id()).isPresent()) apart.add(c.id());
            else if (acts.absorbedBy(c.id()).isEmpty()) fresh.computeIfAbsent(c.dim(), d -> new ArrayList<>()).add(c);
        }
        List<Civilization> all = new ArrayList<>(k.all()), made = new ArrayList<>();
        fresh.forEach((dim, list) -> {
            List<List<RivalCity>> groups = CivilizationRules.group(list, RivalCityData.get(server).rings());
            for (List<RivalCity> g : groups) {
                Civilization c = CivilizationRules.found(g, all);
                all.add(c);
                made.add(c);
            }
        });
        keep(server, new Kept(all, apart));
        for (Civilization c : made) {
            // What towns had agreed with any of them now holds for all.
            Dealings.inherit(server, c.cities(), c.capital());
            told(server, c, "civ.civilizations.stand", c.name(), String.join(", ", names(server, c.cities())));
            c.cities().forEach(id -> RivalCityWorld.titleChief(server, id));
        }
        update(server);
    }

    /** The far cities of a town's world join the civilizations round it, and the most remote found one of their own ({@link FarCities}). Those that are in one stay. */
    static void join(MinecraftServer server, List<RivalCity> far) {
        RivalCityData data = RivalCityData.get(server);
        Kept k = Data.get(server).get();
        List<Civilization> all = new ArrayList<>(k.all());
        List<RivalCity> fresh = far.stream().filter(c -> in(all, c.id()) < 0 && counts(server, c.id()) && RivalActs.free(server, c.id())).toList();
        if (fresh.isEmpty()) return;
        List<Integer> at = new ArrayList<>();
        List<List<RivalCity>> there = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            List<RivalCity> its = all.get(i).cities().stream().filter(id -> !data.conquest(id)).map(data::get).flatMap(Optional::stream).filter(c -> c.dim().equals(fresh.get(0).dim())
                    && c.distanceTo(fresh.get(0).x(), fresh.get(0).z()) <= 2 * data.rings().far().to()).toList(); // another town's ring may lie far away
            if (its.isEmpty()) continue;
            at.add(i);
            there.add(its);
        }
        if (there.isEmpty()) {
            for (List<RivalCity> g : CivilizationRules.group(fresh, data.rings())) all.add(CivilizationRules.found(g, all));
        } else {
            CivilizationRules.Joined j = CivilizationRules.join(fresh, there);
            j.to().forEach((c, side) -> all.set(at.get(side), all.get(at.get(side)).with(c.id())));
            if (!j.fresh().isEmpty()) all.add(CivilizationRules.found(j.fresh(), all));
        }
        keep(server, new Kept(all, k.apart()));
        update(server);
        fresh.forEach(c -> RivalCityWorld.titleChief(server, c.id()));
    }

    /** Whether a city can be in a civilization at all: never a free city between two towns, nor one that a town founded. */
    private static boolean counts(MinecraftServer server, UUID city) {
        return !FreeCities.is(server, city) && !RivalCityData.get(server).isCharter(city);
    }

    /** Cities have changed hands: takes out the ones towns hold, moves those another city took in, brings back the freed, and seats new rulers. */
    static void update(MinecraftServer server) {
        Kept k = Data.get(server).get();
        RivalCityData data = RivalCityData.get(server);
        RivalActs.Data acts = RivalActs.Data.get(server);
        List<Civilization> all = new ArrayList<>(k.all());
        Set<UUID> absorbed = new LinkedHashSet<>(), moved = new LinkedHashSet<>(), fell = new LinkedHashSet<>();
        for (RivalCity c : data.all()) {
            UUID id = c.id();
            if (!counts(server, id)) continue;
            Optional<UUID> by = acts.absorbedBy(id).filter(x -> data.get(x).isPresent());
            if (by.isPresent()) absorbed.add(id);
            int at = in(all, id);
            if (RivalActs.holder(server, id).isPresent()) {
                if (at >= 0) {
                    all.set(at, all.get(at).without(id, true));
                    if (all.get(at).fallen()) fell.add(all.get(at).capital());
                }
            } else if (by.isPresent()) {
                if (RivalActs.holder(server, by.get()).isPresent()) continue; // it comes to the town with the city that took it in
                int to = in(all, by.get());
                if (to < 0) {
                    all.add(CivilizationRules.found(List.of(data.get(by.get()).orElseThrow()), all));
                    to = all.size() - 1;
                }
                if (to == at) continue;
                for (int i = 0; i < all.size(); i++) all.set(i, all.get(i).without(id, false));
                all.set(to, all.get(to).with(id));
                moved.add(id);
            } else if (at < 0) {
                for (int i = 0; i < all.size(); i++) if (!all.get(i).fallen() && all.get(i).lost().contains(id)) { all.set(i, all.get(i).with(id)); break; }
            }
        }
        List<Civilization> seated = new ArrayList<>();
        Map<Civilization, UUID> before = new LinkedHashMap<>();
        for (Civilization c : all) {
            for (UUID id : c.cities()) if (data.get(id).isEmpty()) c = c.without(id, false);
            Civilization now = CivilizationRules.ruled(c, c.cities().stream().map(data::get).flatMap(Optional::stream).toList(), absorbed);
            seated.add(now);
            if (!now.capital().equals(c.capital())) before.put(now, c.capital());
        }
        keep(server, new Kept(seated, k.apart()));
        before.forEach((c, was) -> {
            moves(server, c, was);
            if (!c.alone()) told(server, c, "civ.civilizations.new_ruler", c.name(), String.join("", names(server, List.of(c.capital()))));
        });
        moved.stream().filter(id -> !isSeat(server, id)).forEach(id -> Dealings.lapse(server, id)); // its new ruler never agreed to what it had
        fell.forEach(id -> Dealings.lapse(server, id)); // nobody is left to keep it
    }

    /** A civilization is ruled from another city now: what the ruler of the one before had agreed goes along. */
    private static void moves(MinecraftServer server, Civilization c, UUID was) {
        Dealings.inherit(server, List.of(was), c.capital());
        RivalActs.Data.get(server).inherit(was, c.capital());
        RivalCityWorld.titleChief(server, was);
        RivalCityWorld.titleChief(server, c.capital());
    }

    /** The lords of a civilization have chosen whoever leads this city of theirs to rule them (docs/clans.md). */
    public static void crown(MinecraftServer server, UUID civilization, UUID city) {
        Kept k = Data.get(server).get();
        List<Civilization> all = new ArrayList<>(k.all());
        for (int i = 0; i < all.size(); i++) {
            Civilization c = all.get(i);
            if (!c.id().equals(civilization) || !c.has(city) || c.capital().equals(city)) continue;
            all.set(i, c.withCapital(city, c.reign() + 1));
            keep(server, new Kept(all, k.apart()));
            moves(server, all.get(i), c.capital());
            return;
        }
    }

    /** Lords took a city: it is one of their civilization's from now on, and the one that lost it has no claim to it. A city that stood alone founds a civilization with it. */
    static void takenBy(MinecraftServer server, UUID city, UUID by) {
        Kept k = Data.get(server).get();
        List<Civilization> all = new ArrayList<>(k.all());
        int to = in(all, by);
        if (to < 0) {
            all.add(CivilizationRules.found(List.of(RivalCityData.get(server).get(by).orElseThrow()), all));
            to = all.size() - 1;
        }
        all.replaceAll(c -> c.without(city, false));
        all.set(to, all.get(to).with(city));
        keep(server, new Kept(all, k.apart()));
        update(server);
        if (!isSeat(server, city)) Dealings.lapse(server, city); // its new ruler never agreed to what it had
        RivalCityWorld.titleChief(server, city);
    }

    /** The civilization a city is in, or that a town took it from. */
    static Optional<UUID> from(MinecraftServer server, UUID city) {
        return all(server).stream().filter(c -> c.has(city) || c.lost().contains(city)).map(Civilization::id).findFirst();
    }

    /** A city threw its ruler out ({@link Unrest}): it is in this civilization from now on, or in one of its own, and the one it left has no claim to it. */
    static void broke(MinecraftServer server, UUID city, Optional<UUID> home) {
        Kept k = Data.get(server).get();
        List<Civilization> all = new ArrayList<>(k.all());
        all.replaceAll(c -> c.without(city, false));
        if (home.isPresent()) all.replaceAll(c -> c.id().equals(home.get()) ? c.with(city) : c);
        else all.add(CivilizationRules.found(List.of(RivalCityData.get(server).get(city).orElseThrow()), all));
        keep(server, new Kept(all, k.apart()));
        update(server);
        RivalCityWorld.titleChief(server, city);
    }

    /** With the empires of the conquest ({@link Conquest}): their capitals are given their rulers. */
    static void founded(MinecraftServer server, List<Civilization> all) {
        keep(server, new Kept(all, Data.get(server).get().apart()));
        update(server);
    }

    /** These civilizations and no other (RealmBench). */
    static void forTestsKeep(MinecraftServer server, List<Civilization> all) { keep(server, new Kept(all, List.of())); }

    private static int in(List<Civilization> all, UUID city) {
        for (int i = 0; i < all.size(); i++) if (all.get(i).has(city)) return i;
        return -1;
    }

    private static void keep(MinecraftServer server, Kept now) {
        Kept was = Data.get(server).get();
        if (was.equals(now)) return;
        Opinions.gather(server); // by who was in what until now
        Data.get(server).update(k -> now);
        Opinions.moved(server, was.all(), now.all());
    }

    private static List<String> names(MinecraftServer server, List<UUID> cities) {
        return cities.stream().map(RivalCityData.get(server)::get).flatMap(Optional::stream).map(RivalCity::name).toList();
    }

    /** News for the towns that have met every city it names: nothing here gives a rumour away. */
    private static void told(MinecraftServer server, Civilization c, String key, Object... args) {
        RivalCityData data = RivalCityData.get(server);
        for (Town t : TownSavedData.get(server).all())
            if (key.endsWith("new_ruler") ? knows(data, c.capital(), t) : c.cities().stream().allMatch(id -> knows(data, id, t)))
                Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, key, args);
    }

    /** A city's record is gone (tests). */
    static void forget(MinecraftServer server, UUID city) {
        Data.get(server).update(k -> {
            List<Civilization> all = k.all().stream().map(c -> c.without(city, false)).filter(c -> !c.fallen() || !c.lost().isEmpty()).toList();
            Kept now = new Kept(all, k.apart().stream().filter(c -> !c.equals(city)).toList());
            return now.equals(k) ? k : now;
        });
    }
}
