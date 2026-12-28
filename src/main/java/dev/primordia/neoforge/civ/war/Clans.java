package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.clan.Clan;
import dev.primordia.core.civ.clan.ClanRules;
import dev.primordia.core.civ.clan.Standing;
import dev.primordia.core.civ.rival.Civilization;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.roam.Leader;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.util.Ids;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.SharedTestWorld;
import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The families of lords (docs/clans.md, rules in {@link ClanRules}), kept with their heads in {@link Leaders}. A lord is known by the id of their
 * city, and by their family's own while it has none: that id stands wherever a lord's city does, on their party, their army and their captivity.
 * Ask {@link #home} for the place such an id belongs to, and {@code Civilizations.of} for its side, never the cities alone.
 */
public final class Clans {
    private Clans() {}

    // ---- asking -----------------------------------------------------------------------------------------------------

    /** The families that have no city. */
    public static List<Clan> landless(MinecraftServer server) {
        return Leaders.Data.get(server).get().clans();
    }

    /** The family without a city that goes by this id. */
    public static Optional<Clan> of(MinecraftServer server, UUID id) {
        for (Clan c : landless(server)) if (c.id().equals(id)) return Optional.of(c);
        return Optional.empty();
    }

    /** The capital a family without a city lives at. */
    public static Optional<UUID> livesAt(MinecraftServer server, UUID id) {
        List<Clan> all = landless(server);
        if (all.isEmpty()) return Optional.empty();
        return of(server, id).flatMap(c -> Civilizations.all(server).stream().filter(v -> v.id().equals(c.side()) && !v.fallen()).findFirst()).map(Civilization::capital);
    }

    /**
     * The city a lord rides from. For one without a city it is their ruler's, under the family's own id: whoever asks whose it is or who leads it
     * is told of the lord and their side, and never of the ruler. Such a one is never saved: {@link #real} has the city itself.
     */
    public static Optional<RivalCity> home(MinecraftServer server, UUID id) {
        RivalCityData data = RivalCityData.get(server);
        Optional<RivalCity> c = data.get(id);
        return c.isPresent() ? c : livesAt(server, id).flatMap(data::get).map(x -> x.as(id, Leaders.of(server, id).map(Leader::trait).orElse(x.trait())));
    }

    /** The city itself, for what is paid into it or taken from it. */
    public static RivalCity real(MinecraftServer server, RivalCity home) {
        return RivalCityData.get(server).get(place(server, home.id())).orElse(home);
    }

    /** The place an id is of: itself, or for a lord without a city the capital they live at. */
    public static UUID place(MinecraftServer server, UUID id) {
        return RivalCityData.get(server).get(id).isPresent() ? id : livesAt(server, id).orElse(id);
    }

    /** What a lord's party is of: their city, or their side. */
    static String of(MinecraftServer server, RivalCity home) {
        return of(server, home.id()).isPresent() ? Civilizations.label(server, home) : home.name();
    }

    /** What a lord's family has made of itself: as any of a lord of such a city, until it has won or spent something. */
    public static Standing standing(MinecraftServer server, UUID id) {
        Standing s = Leaders.Data.get(server).get().standings().get(id);
        if (s != null) return s;
        int level = of(server, id).map(Clan::level).orElseGet(() -> RivalCityData.get(server).get(id).map(RivalCity::level).orElse(1));
        return new Standing(ClanRules.begins(level), ClanRules.begins(luck(id)));
    }

    /** A number from 0 to 1 that is always the same for a family. */
    static double luck(UUID id) {
        return new java.util.Random(id.getMostSignificantBits() ^ id.getLeastSignificantBits()).nextDouble();
    }

    /** The level a lord leads troops as: their city's, or their family's tier if that is higher. */
    static int leads(MinecraftServer server, RivalCity home) {
        return Math.max(of(server, home.id()).map(Clan::level).orElse(home.level()), Math.min(5, ClanRules.tier(standing(server, home.id()).renown())));
    }

    // ---- renown and sway --------------------------------------------------------------------------------------------

    /** Sway given or taken, and renown given, by what each lord goes by. */
    static void gains(MinecraftServer server, Map<UUID, Standing> more) {
        Map<UUID, Standing> next = new HashMap<>();
        more.forEach((id, s) -> next.put(id, standing(server, id).plus(s.renown(), s.sway())));
        if (!next.isEmpty()) Leaders.Data.get(server).update(k -> k.with(next));
    }

    /** A battle is won: renown and sway for the lords who won it, by the strength each brought. */
    static void won(MinecraftServer server, List<Roamer> lords, ClanRules.Fight kind, double foes, double own, double andSway) {
        List<Roamer> who = lords.stream().filter(Roamer::lord).toList();
        double all = who.stream().mapToDouble(o -> Roamers.strength(server, o)).sum();
        if (all <= 0) return;
        double renown = ClanRules.renown(kind, foes, own), sway = ClanRules.sway(foes, own) + andSway;
        Map<UUID, Standing> more = new HashMap<>();
        for (Roamer o : who) more.put(o.city(), new Standing(renown * Roamers.strength(server, o) / all, sway * Roamers.strength(server, o) / all));
        gains(server, more);
        dev.primordia.neoforge.civ.rival.RealmBench.note("renown for a battle", renown);
        dev.primordia.neoforge.civ.rival.RealmBench.note("sway for a battle", sway);
    }

    /** A day of ruling, and of marching with another's army, is worth some sway. */
    private static void days(MinecraftServer server) {
        Map<UUID, Standing> more = new HashMap<>();
        for (Civilization v : Civilizations.all(server)) if (!v.fallen() && !v.alone()) more.put(v.capital(), new Standing(0, ClanRules.RULES));
        for (var a : LordArmies.all(server)) for (UUID id : a.joined()) more.merge(id, new Standing(0, ClanRules.marches(Roamers.leads(server, id))), (x, y) -> x.plus(0, y.sway()));
        gains(server, more);
    }

    // ---- a city changes hands ---------------------------------------------------------------------------------------

    /**
     * Lords have taken a city for their side. The lord it had goes on without it for the side that lost it, if that still stands and can feed one
     * more, and somebody of the victors' leads it from now.
     *
     * @param from the side it was taken from, before it changed hands
     */
    static void taken(Roamers.Work w, UUID city, Optional<UUID> from) {
        MinecraftServer server = w.server;
        Civilization to = Civilizations.of(server, city).orElse(null), was = side(server, from.orElse(null)).orElse(null);
        if (to == null || was == null || was.id().equals(to.id()) || !leaves(w, city, was)) return;
        seat(w, city, ClanRules.gets(landless(server).stream().filter(c -> c.side().equals(to.id()) && Leaders.free(server, c.id())).toList(), city));
        // What is left of a side that is gone looks for another.
        joins(server);
    }

    /** A town took a city by force: the same, but whoever leads it from now answers to the town. */
    public static void takenByTown(MinecraftServer server, UUID city) {
        Civilization was = Civilizations.all(server).stream().filter(v -> v.has(city) || v.lost().contains(city)).findFirst().orElse(null);
        if (was == null || was.fallen()) return;
        Roamers.Work w = new Roamers.Work(server);
        if (leaves(w, city, was)) {
            seat(w, city, Optional.empty());
            w.keep();
        }
    }

    /** The lord of a city leaves it with their family, if they go on for their side. */
    private static boolean leaves(Roamers.Work w, UUID city, Civilization was) {
        MinecraftServer server = w.server;
        RivalCity c = w.city(city).orElse(null);
        Leader l = c == null ? null : Leaders.of(server, city).orElse(null);
        int without = (int) landless(server).stream().filter(x -> x.side().equals(was.id())).count(), left = (int) was.cities().stream().filter(x -> !x.equals(city)).count();
        if (l == null || !ClanRules.goesOn(left, without, Roamers.limits(server) == dev.primordia.core.civ.roam.RoamRules.CONQUEST)) return false;
        Clan clan = new Clan(Ids.next(), was.id(), Optional.of(city), c.level(), w.day);
        Leaders.Data.get(server).update(k -> k.with(clan).renamed(city, clan.id()));
        Roamers.renamed(w, city, clan.id());
        tell(server, city, "civ.clan.goes_on", l.name(), c.name(), was.name());
        dev.primordia.neoforge.civ.rival.RealmBench.note("a lord goes on without a city", c.level());
        return true;
    }

    /** Somebody leads a city whose lord has left it: a family that waits for one, or else a stranger. */
    private static void seat(Roamers.Work w, UUID city, Optional<Clan> waiting) {
        MinecraftServer server = w.server;
        RivalCityData data = RivalCityData.get(server);
        RivalCity c = data.get(city).orElseThrow();
        if (waiting.isPresent()) {
            UUID id = waiting.get().id();
            Leaders.Data.get(server).update(k -> k.without(id).renamed(id, city));
            Roamers.renamed(w, id, city);
            tell(server, city, "civ.clan.seated", Leaders.name(server, city), c.name());
            dev.primordia.neoforge.civ.rival.RealmBench.note("a lord without a city gets one", waiting.get().lost().filter(city::equals).isPresent() ? 1 : 0);
        } else Leaders.stranger(server, c);
        w.rested.put(city, w.day);
        RivalTrait trait = Leaders.of(server, city).map(Leader::trait).orElse(c.trait());
        if (trait != c.trait()) data.put(c.withTrait(trait));
        dev.primordia.neoforge.civ.rival.RivalCityWorld.titleChief(server, city);
    }

    private static Optional<Civilization> side(MinecraftServer server, @javax.annotation.Nullable UUID id) {
        return Civilizations.all(server).stream().filter(v -> v.id().equals(id) && !v.fallen()).findFirst();
    }

    // ---- each dawn --------------------------------------------------------------------------------------------------

    /** A city that is back with the side it was taken from has its old lord again, and a family whose side is gone serves another. */
    public static void newDay(MinecraftServer server) {
        if (SharedTestWorld.is(server)) return;
        joins(server);
        returns(server);
        days(server);
        found(server, ClanRules.FOUND);
        if (dev.primordia.neoforge.civ.rival.RealmBench.asked()) for (Leader l : Leaders.Data.get(server).get().all()) dev.primordia.neoforge.civ.rival.RealmBench.note("sway a lord has", standing(server, l.city()).sway());
    }

    /** A side with too few families without a city finds one, by this chance. */
    public static void found(MinecraftServer server, double chance) {
        boolean conquest = Roamers.limits(server) == dev.primordia.core.civ.roam.RoamRules.CONQUEST;
        List<Civilization> sides = Civilizations.all(server).stream().filter(v -> !v.fallen() && !v.alone()).toList();
        int all = sides.stream().mapToInt(v -> v.cities().size()).sum();
        for (Civilization v : sides) {
            int have = (int) landless(server).stream().filter(c -> c.side().equals(v.id())).count(), due = ClanRules.due(v.cities().size(), all, conquest);
            RivalCity capital = RivalCityData.get(server).get(v.capital()).filter(c -> Roamers.stands(server, c)).orElse(null);
            if (capital == null) continue;
            for (int i = have; i < due; i++) {
                if (server.overworld().getRandom().nextDouble() >= chance) continue;
                Clan clan = new Clan(Ids.next(), v.id(), Optional.empty(), ClanRules.NEW_LEVEL, WorldClock.day(server));
                Leaders.Data.get(server).update(k -> k.with(clan));
                Leaders.stranger(server, capital.as(clan.id(), capital.trait()));
                dev.primordia.neoforge.civ.rival.RealmBench.note("a family without a city begins", v.cities().size());
            }
        }
    }

    private static void returns(MinecraftServer server) {
        for (Clan c : landless(server)) {
            UUID city = c.lost().orElse(null);
            if (city == null || !RivalActs.free(server, city) || RivalActs.holder(server, city).isPresent() || Civilizations.of(server, city).filter(v -> v.id().equals(c.side())).isEmpty()
                    || !Leaders.free(server, c.id()) || !Leaders.free(server, city) || Roamers.away(server, city)) continue;
            Roamers.Work w = new Roamers.Work(server);
            w.home.remove(city); // whoever led it for the others is gone
            seat(w, city, Optional.of(c));
            w.keep();
        }
    }

    /** Families whose side is gone are taken in by the smallest that is left on their world. */
    private static void joins(MinecraftServer server) {
        for (Clan c : landless(server)) {
            if (side(server, c.side()).isPresent()) continue;
            RivalCityData data = RivalCityData.get(server);
            String dim = c.lost().flatMap(data::get).map(RivalCity::dim).orElse("minecraft:overworld");
            Map<UUID, Integer> cities = new HashMap<>();
            for (Civilization v : Civilizations.all(server)) if (!v.fallen() && !v.alone() && v.dim().equals(dim)) cities.put(v.id(), v.cities().size());
            Optional<UUID> to = ClanRules.takesIn(cities);
            if (to.isPresent()) Leaders.Data.get(server).update(k -> k.with(c.serving(to.get())));
            else ends(server, c.id());
        }
    }

    /** A family is no more: its head died with no city to follow them in, or nobody is left to serve. */
    static void ends(MinecraftServer server, UUID id) {
        Roamers.gone(server, id);
        LordCaptives.forget(server, id);
        Leaders.Data.get(server).update(k -> k.without(id).unled(id));
    }

    private static void tell(MinecraftServer server, UUID city, String key, Object... args) {
        for (var t : RivalActs.townsKnowing(server, city)) RivalActs.tell(server, t, Notify.text(key, args).withStyle(ChatFormatting.GRAY));
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    public static void forTestsStanding(MinecraftServer server, UUID id, Standing s) {
        Leaders.Data.get(server).update(k -> k.with(Map.of(id, s)));
    }

    public static void forTestsDawn(MinecraftServer server) {
        joins(server);
        returns(server);
    }

    public static void forTestsForget(MinecraftServer server, java.util.Set<UUID> cities) {
        for (Clan c : new ArrayList<>(landless(server))) if (c.lost().filter(cities::contains).isPresent()) ends(server, c.id());
    }
}
