package dev.primordia.neoforge.civ.rival;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityUnrest;
import dev.primordia.core.civ.rival.Civilization;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.LordSieges;
import dev.primordia.neoforge.civ.war.RealmWars;
import dev.primordia.neoforge.civ.war.Roamers;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.TownSides;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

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
                WorldCodecs.field(Codec.BOOL, "Town", false).forGetter(CityUnrest.City::town),
                WorldCodecs.field(Codec.LONG, "Since", -1L).forGetter(CityUnrest.City::since)
        ).apply(i, CityUnrest.City::new));
        private static final Codec<CityUnrest.Rose> ROSE = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("Day").forGetter(CityUnrest.Rose::day),
                WorldCodecs.UUID_TEXT.fieldOf("Ruler").forGetter(CityUnrest.Rose::ruler),
                WorldCodecs.UUID_TEXT.optionalFieldOf("Home").forGetter(CityUnrest.Rose::home),
                WorldCodecs.field(Codec.BOOL, "Town", false).forGetter(CityUnrest.Rose::town)
        ).apply(i, CityUnrest.Rose::new));
        static final Codec<CityUnrest.State> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, CITY, () -> SaveBackups.unreadable(NAME)), "Cities", Map.<UUID, CityUnrest.City>of()).forGetter(CityUnrest.State::cities),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, ROSE, () -> SaveBackups.unreadable(NAME)), "Rose", Map.<UUID, CityUnrest.Rose>of()).forGetter(CityUnrest.State::rose)
        ).apply(i, CityUnrest.State::new));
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

    /** Lords have taken a city for the side of {@code by}; called when it is theirs, with the {@code town} that held it, or else the civilization it was in. */
    static void taken(MinecraftServer server, UUID city, UUID by, Optional<UUID> from, Optional<UUID> town, dev.primordia.core.civ.war.HeldRules.Spoils how) {
        Civilizations.of(server, by).ifPresent(v -> Data.get(server).update(s ->
                s.with(city, CityUnrest.taken(Optional.ofNullable(s.cities().get(city)), town.or(() -> from), town.isPresent(), v.id(), how, WorldClock.day(server)))));
        if (Optional.ofNullable(Data.get(server).get().cities().get(city)).filter(u -> u.since() >= 0).isPresent()) RealmBench.took(city, Optional.of(how));
    }

    /** One city's dawn. */
    static void dawn(MinecraftServer server, UUID id) {
        RivalCity c = RivalCityData.get(server).get(id).orElse(null);
        CityUnrest.Rose rose = Data.get(server).get().rose().get(id);
        if (c != null && rose != null) waits(server, c, rose);
        Civilization by = c == null ? null : ruler(server, c).orElse(null);
        if (by == null) {
            Data.get(server).update(s -> s.without(id));
            return;
        }
        if (EarlyCities.asleep(server, id)) return;
        long day = WorldClock.day(server);
        CityUnrest.City was = kept(server, c, by), now = CityUnrest.dawn(was, dev.primordia.core.civ.vehicle.PreachRules.ruled(c, day, Safety.of(server, c)), day);
        Data.get(server).update(s -> s.with(id, now));
        RealmBench.note(now.since() >= 0 ? "loyalty of a conquered city" : "loyalty of a ruled city", now.loyalty());
        if (now.restless()) RealmBench.note("restless city", now.loyalty());
        if (CityUnrest.rises(now, quiet(server, c, by), server.overworld().getRandom().nextDouble())) rise(server, c, by, now);
        else if (now.restless() && !was.restless())
            tell(server, List.of(id), "civ.unrest.restless", ChatFormatting.GRAY, c.name(), RivalCityData.get(server).get(by.capital()).map(RivalCity::name).orElse(by.name()));
    }

    /** Whether something keeps a city from rising today: it rose lately, a siege, or a lord of its ruler's who is near. Its own lord is one of its people. */
    private static boolean quiet(MinecraftServer server, RivalCity c, Civilization by) {
        if (Data.get(server).get().rose().containsKey(c.id()) || Sieges.on(server, c.id()).isPresent() || LordSieges.on(server, c.id()).isPresent()) return true;
        return Roamers.all(server).stream().anyMatch(r -> r.lord() && !r.city().equals(c.id()) && by.has(r.city()) && r.dim().equals(c.dim()) && r.from(c.x(), c.z()) <= c.reach() + CityUnrest.KEPT);
    }

    /**
     * It throws its ruler out and is at war with them. It goes home to the civilization it was conquered from, or stands alone: also while that has a truce
     * with the ruler, until it is over, and where it was a town's, until the town asks for it.
     */
    private static void rise(MinecraftServer server, RivalCity c, Civilization by, CityUnrest.City u) {
        long day = WorldClock.day(server);
        Optional<Civilization> home = u.town() ? Optional.empty() : standing(server, u.home(), by.id());
        boolean waits = home.filter(h -> RealmWars.state(server).truce(h.id(), by.id(), day)).isPresent();
        Optional<Town> town = u.town() ? u.home().flatMap(TownSavedData.get(server)::get) : Optional.empty();
        Roamers.rose(server, c.id(), CityUnrest.FALLS);
        RivalActs.Data.get(server).free(c.id());
        Civilizations.broke(server, c.id(), waits ? Optional.empty() : home.map(Civilization::id));
        CityUnrest.Rose rose = new CityUnrest.Rose(day, by.id(), town.map(Town::id).or(() -> waits ? home.map(Civilization::id) : Optional.empty()), town.isPresent());
        Data.get(server).update(s -> s.without(c.id()).rose(c.id(), rose));
        // Whoever knows the city or its old capital hears of it, before they hear of the war.
        String ruled = name(server, by);
        if (home.isPresent() && !waits) tell(server, List.of(c.id(), by.capital()), "civ.unrest.home", ChatFormatting.GOLD, c.name(), ruled, home.get().name());
        else tell(server, List.of(c.id(), by.capital()), "civ.unrest.free", ChatFormatting.GOLD, c.name(), ruled);
        town.ifPresent(t -> RivalActs.tell(server, t, Notify.text("civ.unrest.yours", c.name(), ruled).withStyle(ChatFormatting.GOLD)));
        RealmWars.revolt(server, c.id(), by.capital(), day);
        RealmBench.took(c.id(), Optional.empty());
        RealmBench.note(home.isPresent() && !waits ? "city rises and goes home" : "city rises and stands alone", u.loyalty());
    }

    private static String name(MinecraftServer server, Civilization v) {
        return RivalCityData.get(server).get(v.capital()).map(RivalCity::name).orElse(v.name());
    }

    /** A civilization that still stands and is another than this. */
    private static Optional<Civilization> standing(MinecraftServer server, Optional<UUID> id, UUID other) {
        return Civilizations.all(server).stream().filter(v -> id.filter(v.id()::equals).isPresent() && !v.fallen() && !v.id().equals(other)).findFirst();
    }

    /** Whether a city stands by itself, so that it can still go where it belongs. */
    private static boolean alone(MinecraftServer server, RivalCity c) {
        return RivalActs.holder(server, c.id()).isEmpty() && RivalActs.Data.get(server).absorbedBy(c.id()).isEmpty() && Civilizations.of(server, c.id()).map(Civilization::alone).orElse(true);
    }

    /** A city that rose while its own side had a truce with the ruler: it goes home once that is over. */
    private static void waits(MinecraftServer server, RivalCity c, CityUnrest.Rose r) {
        long day = WorldClock.day(server);
        if (r.over(day)) {
            Data.get(server).update(s -> s.rose(c.id(), null));
            return;
        }
        Civilization home = r.town() ? null : standing(server, r.home(), r.ruler()).orElse(null);
        if (home == null || !alone(server, c) || RealmWars.state(server).truce(home.id(), r.ruler(), day)) return;
        Data.get(server).update(s -> s.rose(c.id(), new CityUnrest.Rose(r.day(), r.ruler(), Optional.empty(), false)));
        Civilizations.broke(server, c.id(), Optional.of(home.id()));
        tell(server, List.of(c.id()), "civ.unrest.home_late", ChatFormatting.GOLD, c.name(), home.name());
        standing(server, Optional.of(r.ruler()), home.id()).ifPresent(v -> RealmWars.revolt(server, c.id(), v.capital(), day));
    }

    // ---- a city that was a town's -----------------------------------------------------------------------------------

    /** The ruler a city threw out that was this town's before, while the town can still take it in again. */
    static Optional<CityUnrest.Rose> asks(MinecraftServer server, RivalCity c, Town t) {
        return Optional.ofNullable(Data.get(server).get().rose().get(c.id())).filter(r -> r.town() && r.home().filter(t.id()::equals).isPresent() && !r.over(WorldClock.day(server)))
                .filter(r -> alone(server, c) && !RivalCities.closed(server, c.id(), t.id()));
    }

    /** The name of the city whose war the town would have if it took this one in; empty if nobody is left to fight. */
    static Optional<String> against(MinecraftServer server, CityUnrest.Rose r) {
        return standing(server, Optional.of(r.ruler()), r.home().orElse(r.ruler())).map(v -> name(server, v));
    }

    /** Why this player can't take it in now. */
    static Optional<Component> refusal(ServerPlayer p, Town t, CityUnrest.Rose r) {
        if (!t.leader().equals(p.getUUID())) return Optional.of(Notify.text("civ.town_war.leader", t.name()));
        if (TownSides.enabled() && RealmWars.state(p.server).truce(TownSides.id(p.server, t.id()), r.ruler(), WorldClock.day(p.server))) return Optional.of(Notify.text("civ.town_war.truce", RealmWars.name(p.server, r.ruler())));
        return Optional.empty();
    }

    /** The town takes it in again, and has declared war on the ruler it threw out. */
    static boolean takeIn(ServerPlayer p, RivalCity c, Town t) {
        MinecraftServer server = p.server;
        CityUnrest.Rose r = asks(server, c, t).orElse(null);
        if (r == null || refusal(p, t, r).isPresent() || !RivalCities.join(server, c.id(), t.id(), HeldKind.JOINED, (int) CityUnrest.OWN)) return false;
        Data.get(server).update(s -> s.rose(c.id(), new CityUnrest.Rose(r.day(), r.ruler(), Optional.empty(), false)));
        standing(server, Optional.of(r.ruler()), t.id()).flatMap(v -> RivalCityData.get(server).get(v.capital())).ifPresent(x -> TownSides.takesOn(server, x, t));
        return true;
    }

    private static void tell(MinecraftServer server, List<UUID> cities, String key, ChatFormatting colour, Object... args) {
        Set<UUID> heard = new HashSet<>();
        for (UUID city : cities)
            for (Town t : RivalActs.townsKnowing(server, city)) if (heard.add(t.id())) RivalActs.tell(server, t, Notify.text(key, args).withStyle(colour));
    }

    /** A city is gone. */
    public static void forget(MinecraftServer server, UUID city) {
        Data.get(server).update(s -> s.without(city).rose(city, null));
    }

    // ---- for tests and the Test menu --------------------------------------------------------------------------------

    /** A city's loyalty to its ruler is this now, as if it had never been conquered. False if none rules it. */
    public static boolean forTestsPut(MinecraftServer server, UUID city, double loyalty) {
        RivalCity c = RivalCityData.get(server).get(city).orElse(null);
        Civilization by = c == null ? null : ruler(server, c).orElse(null);
        if (by == null) return false;
        CityUnrest.City u = kept(server, c, by);
        Data.get(server).update(s -> s.with(city, new CityUnrest.City(loyalty, u.ruler(), u.home(), u.town(), u.since())));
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
