package dev.primordia.neoforge.civ.rival;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityUnrest;
import dev.primordia.core.civ.rival.Civilization;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.neoforge.civ.war.LordSieges;
import dev.primordia.neoforge.civ.war.RealmWars;
import dev.primordia.neoforge.civ.war.Roamers;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What a rival city's people think of the ruler over them, and what they do about it (docs/unrest.md): each dawn it follows how they live,
 * a city that was conquered resents it for a month, and one that has had enough throws its ruler out. Rules: {@link CityUnrest}.
 */
public final class Unrest {
    private Unrest() {}

    /** World data {@code primordia_city_unrest}. */
    public static final class Data extends WorldStore<CityUnrest.State> {
        public static final String NAME = "primordia_city_unrest";
        private static final Codec<CityUnrest.City> CITY = RecordCodecBuilder.create(i -> i.group(
                Codec.DOUBLE.fieldOf("Loyalty").forGetter(CityUnrest.City::loyalty),
                WorldCodecs.UUID_TEXT.fieldOf("Ruler").forGetter(CityUnrest.City::ruler),
                WorldCodecs.UUID_TEXT.optionalFieldOf("Home").forGetter(CityUnrest.City::home),
                WorldCodecs.field(Codec.LONG, "Since", -1L).forGetter(CityUnrest.City::since)
        ).apply(i, CityUnrest.City::new));
        static final Codec<CityUnrest.State> CODEC = WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, CITY, () -> SaveBackups.unreadable(NAME)), "Cities", Map.<UUID, CityUnrest.City>of())
                .codec().xmap(CityUnrest.State::new, CityUnrest.State::cities);
        public static final Kind<CityUnrest.State, Data> KIND = WorldStore.kind(NAME, SaveFormats.CITY_UNREST, CODEC, () -> CityUnrest.State.NONE, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(CityUnrest.State s) {
            super(KIND, s);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    // ---- asking -----------------------------------------------------------------------------------------------------

    /** The civilization that rules a city from another one. */
    private static Optional<Civilization> ruler(MinecraftServer server, RivalCity c) {
        if (c.castle() || RivalActs.holder(server, c.id()).isPresent() || !RivalCityData.get(server).onMap(c)) return Optional.empty();
        return Civilizations.of(server, c.id()).filter(v -> !v.alone() && !v.capital().equals(c.id()));
    }

    /** How a city stands by its ruler now; empty for one that has none over it. */
    public static Optional<CityUnrest.City> of(MinecraftServer server, RivalCity c) {
        return ruler(server, c).map(v -> kept(server, c, v));
    }

    private static CityUnrest.City kept(MinecraftServer server, RivalCity c, Civilization by) {
        return Optional.ofNullable(Data.get(server).get().cities().get(c.id())).filter(u -> u.ruler().equals(by.id())).orElseGet(() -> CityUnrest.own(by.id()));
    }

    /** For a city whose people are restless: the name of the city they are ruled from. */
    public static Optional<String> restless(MinecraftServer server, RivalCity c) {
        return of(server, c).filter(CityUnrest.City::restless).flatMap(u -> RivalCityData.get(server).get(Civilizations.seat(server, c.id()))).map(RivalCity::name);
    }

    // ---- what happens ------------------------------------------------------------------------------------------------

    /** Lords have taken a city for the side of {@code by}; called when it is theirs, with the civilization it was in or had been taken from. */
    static void taken(MinecraftServer server, UUID city, UUID by, Optional<UUID> from) {
        Civilizations.of(server, by).ifPresent(v -> Data.get(server).update(s ->
                s.with(city, CityUnrest.taken(Optional.ofNullable(s.cities().get(city)), from, v.id(), WorldClock.day(server)))));
    }

    /** One city's dawn. */
    static void dawn(MinecraftServer server, UUID id) {
        RivalCity c = RivalCityData.get(server).get(id).orElse(null);
        Civilization by = c == null ? null : ruler(server, c).orElse(null);
        if (by == null) {
            forget(server, id);
            return;
        }
        if (EarlyCities.asleep(server, id)) return;
        long day = WorldClock.day(server);
        CityUnrest.City was = kept(server, c, by), now = CityUnrest.dawn(was, dev.primordia.core.civ.vehicle.PreachRules.mood(c, day, Safety.of(server, c)), day);
        Data.get(server).update(s -> s.with(id, now));
        RealmBench.note(now.since() >= 0 ? "loyalty of a conquered city" : "loyalty of a ruled city", now.loyalty());
        if (now.restless()) RealmBench.note("restless city", now.loyalty());
        if (CityUnrest.rises(now, quiet(server, c, by), server.overworld().getRandom().nextDouble())) rise(server, c, by, now);
        else if (now.restless() && !was.restless())
            tell(server, List.of(id), "civ.unrest.restless", ChatFormatting.GRAY, c.name(), RivalCityData.get(server).get(by.capital()).map(RivalCity::name).orElse(by.name()));
    }

    /** Whether something keeps a city from rising today: a siege, or a lord of its ruler's who is near. Its own lord is one of its people. */
    private static boolean quiet(MinecraftServer server, RivalCity c, Civilization by) {
        if (Sieges.on(server, c.id()).isPresent() || LordSieges.on(server, c.id()).isPresent()) return true;
        return Roamers.all(server).stream().anyMatch(r -> r.lord() && !r.city().equals(c.id()) && by.has(r.city()) && r.dim().equals(c.dim()) && r.from(c.x(), c.z()) <= c.reach() + CityUnrest.KEPT);
    }

    /** It throws its ruler out: it goes home to the civilization it was conquered from, or stands alone, and is at war with the one it left. */
    private static void rise(MinecraftServer server, RivalCity c, Civilization by, CityUnrest.City u) {
        long day = WorldClock.day(server);
        Optional<Civilization> home = u.home().flatMap(h -> Civilizations.all(server).stream().filter(v -> v.id().equals(h) && !v.fallen() && !v.id().equals(by.id())).findFirst());
        List<Town> friends = RivalActs.townsKnowing(server, c.id()).stream().filter(t -> RealmWars.atWar(server, t.id(), by.capital())).toList();
        Roamers.rose(server, c.id(), CityUnrest.FALLS);
        RivalActs.Data.get(server).free(c.id());
        Civilizations.broke(server, c.id(), home.map(Civilization::id));
        forget(server, c.id());
        // Whoever knows the city or its old capital hears of it, before they hear of the war.
        String ruled = RivalCityData.get(server).get(by.capital()).map(RivalCity::name).orElse(by.name());
        if (home.isPresent()) tell(server, List.of(c.id(), by.capital()), "civ.unrest.home", ChatFormatting.GOLD, c.name(), ruled, home.get().name());
        else tell(server, List.of(c.id(), by.capital()), "civ.unrest.free", ChatFormatting.GOLD, c.name(), ruled);
        RealmWars.revolt(server, c.id(), by.capital(), day);
        for (Town t : friends) RivalCities.addRelation(server, c.id(), t.id(), CityUnrest.FRIENDS, "You fought the ruler it threw out");
        RealmBench.note(home.isPresent() ? "city rises and goes home" : "city rises and stands alone", u.loyalty());
    }

    private static void tell(MinecraftServer server, List<UUID> cities, String key, ChatFormatting colour, Object... args) {
        Set<UUID> heard = new HashSet<>();
        for (UUID city : cities)
            for (Town t : RivalActs.townsKnowing(server, city)) if (heard.add(t.id())) RivalActs.tell(server, t, Notify.text(key, args).withStyle(colour));
    }

    /** A city is gone, or nobody rules it from elsewhere any more. */
    public static void forget(MinecraftServer server, UUID city) {
        Data.get(server).update(s -> s.without(city));
    }

    // ---- for tests and the Test menu --------------------------------------------------------------------------------

    /** A city's loyalty to its ruler is this now, as if it had never been conquered. False if none rules it. */
    public static boolean forTestsPut(MinecraftServer server, UUID city, double loyalty) {
        RivalCity c = RivalCityData.get(server).get(city).orElse(null);
        Civilization by = c == null ? null : ruler(server, c).orElse(null);
        if (by == null) return false;
        CityUnrest.City u = kept(server, c, by);
        Data.get(server).update(s -> s.with(city, new CityUnrest.City(loyalty, u.ruler(), u.home(), u.since())));
        return true;
    }

    public static void forTestsDawn(MinecraftServer server, UUID city) {
        dawn(server, city);
    }

    /** It rises now, whatever keeps it quiet. False if none rules it. */
    public static boolean forTestsRise(MinecraftServer server, UUID city) {
        RivalCity c = RivalCityData.get(server).get(city).orElse(null);
        Civilization by = c == null ? null : ruler(server, c).orElse(null);
        if (by == null) return false;
        rise(server, c, by, kept(server, c, by));
        return true;
    }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        CityUnrest.State s = Data.get(server).get();
        return Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, s).result().flatMap(t -> Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, t).result()).filter(s::equals).isPresent();
    }
}
