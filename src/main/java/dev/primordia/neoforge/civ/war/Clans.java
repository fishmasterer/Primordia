package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.clan.Clan;
import dev.primordia.core.civ.clan.ClanRules;
import dev.primordia.core.civ.clan.Standing;
import dev.primordia.core.civ.clan.VoteRules;
import dev.primordia.core.civ.rival.Civilization;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.roam.Leader;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.util.Ids;
import dev.primordia.neoforge.civ.rival.Castles;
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
     * @param by   what the lord who took it goes by: it is theirs until the vote, if they have none
     */
    static void taken(Roamers.Work w, UUID city, Optional<UUID> from, UUID by) {
        MinecraftServer server = w.server;
        Civilization to = Civilizations.of(server, city).orElse(null), was = side(server, from.orElse(null)).orElse(null);
        if (to == null || was == null || was.id().equals(to.id()) || !leaves(w, city, was)) return;
        List<Clan> wait = waiting(server, to.id());
        Optional<Clan> back = wait.stream().filter(c -> c.lost().filter(city::equals).isPresent()).findFirst(), took = wait.stream().filter(c -> c.id().equals(by)).findFirst();
        // Who had it before has it back. Else those without a city vote on it, if there are any.
        if (back.isEmpty() && !wait.isEmpty()) votes(server, city, by);
        seat(w, city, back.or(() -> took).or(() -> ClanRules.gets(wait, city)));
        // What is left of a side that is gone looks for another.
        joins(server);
    }

    private static List<Clan> waiting(MinecraftServer server, UUID side) {
        return landless(server).stream().filter(c -> c.side().equals(side) && Leaders.free(server, c.id())).toList();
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

    // ---- who gets a place -------------------------------------------------------------------------------------------

    /** The lords of a side are to vote on a place one of them took ({@link VoteRules}). */
    static void votes(MinecraftServer server, UUID place, UUID by) {
        Civilization v = Civilizations.of(server, by).filter(x -> !x.alone()).orElse(null);
        if (v == null) return;
        Leaders.Data.get(server).update(k -> {
            List<VoteRules.Vote> on = new ArrayList<>(k.votes());
            on.removeIf(x -> x.place().equals(place));
            on.add(new VoteRules.Vote(place, v.id(), by, WorldClock.day(server)));
            return k.voting(on);
        });
    }

    /** A side's ruler is dead. Whoever follows them at home rules until the lords have chosen. */
    static void crownless(MinecraftServer server, Civilization v) {
        Leaders.Data.get(server).update(k -> {
            List<VoteRules.Vote> on = new ArrayList<>(k.votes());
            on.removeIf(x -> x.place().equals(v.id()));
            on.add(new VoteRules.Vote(v.id(), v.id(), v.capital(), WorldClock.day(server)));
            return k.voting(on);
        });
    }

    /** They choose one of the strongest three with a city, who then rules from there. */
    private static void crown(MinecraftServer server, VoteRules.Vote x, Civilization v) {
        if (!v.capital().equals(x.took()) || v.alone()) return; // it fell meanwhile, and another rules already
        RivalCityData data = RivalCityData.get(server);
        Map<UUID, Double> power = new HashMap<>();
        List<UUID> lords = new ArrayList<>();
        for (UUID id : v.cities()) {
            RivalCity c = data.get(id).orElse(null);
            if (c == null || !Roamers.stands(server, c) || !RivalActs.free(server, id)) continue;
            lords.add(id);
            if (Leaders.free(server, id)) power.put(id, Roamers.leads(server, id) + standing(server, id).renown() / RENOWNED);
        }
        if (power.isEmpty()) return;
        for (Clan c : landless(server)) if (c.side().equals(v.id())) lords.add(c.id());
        VoteRules.Result r = VoteRules.crown(power, v.capital(), lords.stream().map(id -> new VoteRules.Voter(id, standing(server, id).sway(),
                Map.of(v.capital(), luck(new UUID(id.getMostSignificantBits(), v.capital().getLeastSignificantBits()))))).toList());
        Map<UUID, Standing> costs = new HashMap<>();
        r.paid().forEach((id, n) -> costs.put(id, new Standing(0, -n)));
        gains(server, costs);
        boolean stays = r.winner().equals(v.capital());
        bench(stays ? "a ruler's family goes on ruling" : "another family rules", power.size());
        if (!stays) Civilizations.crown(server, v.id(), r.winner());
        tell(server, v.cities(), stays ? "civ.clan.crown_stays" : "civ.clan.crowned", v.name(), Leaders.name(server, r.winner()), data.get(r.winner()).orElseThrow().name());
    }

    /** So much renown makes a lord as strong as one more trooper would. */
    private static final double RENOWNED = 50;

    /** The votes that are due are held. One on a place that is no longer the side's is dropped. */
    private static void vote(MinecraftServer server, long today) {
        for (VoteRules.Vote x : Leaders.Data.get(server).get().votes()) {
            if (!x.due(today)) continue;
            Leaders.Data.get(server).update(k -> k.voting(k.votes().stream().filter(o -> !o.place().equals(x.place())).toList()));
            RivalCityData data = RivalCityData.get(server);
            Civilization v = side(server, x.side()).orElse(null);
            if (x.crown()) {
                if (v != null) crown(server, x, v);
                continue;
            }
            RivalCity place = data.get(x.place()).orElse(null);
            RivalCity capital = v == null ? null : data.get(v.capital()).orElse(null);
            if (place == null || capital == null || RivalActs.holder(server, place.id()).isPresent()) continue;
            if (place.castle() ? data.lord(place.id()).filter(v::has).isEmpty() : !v.has(place.id()) || v.capital().equals(place.id()) || !RivalActs.free(server, place.id())) continue;
            hold(server, x, place, v, capital);
        }
    }

    private static void hold(MinecraftServer server, VoteRules.Vote x, RivalCity place, Civilization v, RivalCity capital) {
        RivalCityData data = RivalCityData.get(server);
        List<UUID> cities = v.cities().stream().filter(id -> RivalActs.free(server, id) && data.get(id).filter(c -> Roamers.stands(server, c)).isPresent()).toList(), lords = new ArrayList<>(cities);
        for (Clan c : landless(server)) if (c.side().equals(v.id())) lords.add(c.id());
        List<UUID> may;
        UUID has; // whoever has it now
        if (place.castle()) {
            has = data.lord(place.id()).orElseThrow();
            int all = cities.stream().mapToInt(id -> 1 + Castles.of(server, id).size()).sum();
            List<UUID> near = cities.stream().filter(id -> data.get(id).filter(c -> c.dim().equals(place.dim())).isPresent()).toList();
            may = near.stream().filter(id -> VoteRules.may(Castles.holds(server, place, id).size(), all)).toList();
            if (may.isEmpty()) may = near;
        } else {
            has = place.id();
            may = new ArrayList<>(waiting(server, v.id()).stream().map(Clan::id).toList());
            if (Leaders.free(server, has)) may.add(has);
        }
        if (may.isEmpty()) return;
        List<VoteRules.Stand> stand = VoteRules.stand(may.stream().map(id -> new VoteRules.Stand(id, Castles.merit(server, place, id, capital, x.took()))).toList());
        VoteRules.Result r = VoteRules.hold(stand, lords.stream().filter(id -> !id.equals(capital.id())).map(id -> voter(server, id, stand)).toList(), voter(server, capital.id(), stand));
        Map<UUID, Standing> costs = new HashMap<>();
        r.paid().forEach((id, n) -> costs.put(id, new Standing(0, -n)));
        gains(server, costs);
        bench(stand.size() < 2 ? "a place goes to the only one who may" : r.most().equals(r.best()) ? "a vote for the best claim" : "a vote for another", stand.size());
        if (r.overruled()) bench("a ruler goes against a vote", 1);
        String name = Leaders.name(server, r.winner());
        if (!r.winner().equals(has)) {
            if (place.castle()) data.setLord(place.id(), r.winner());
            else gives(server, place, v, r.winner());
        }
        if (stand.size() > 1) tell(server, List.of(place.id(), capital.id()), r.overruled() ? "civ.clan.overruled" : "civ.clan.voted", v.name(), place.name(), name);
    }

    /** A city's lord makes room for another of their side, who had none, and waits for one in their stead. */
    private static void gives(MinecraftServer server, RivalCity c, Civilization v, UUID to) {
        Roamers.Work w = new Roamers.Work(server);
        Clan next = of(server, to).orElseThrow(), out = new Clan(Ids.next(), v.id(), Optional.empty(), c.level(), w.day);
        Leaders.Data.get(server).update(k -> k.with(out).renamed(c.id(), out.id()));
        Roamers.renamed(w, c.id(), out.id());
        seat(w, c.id(), Optional.of(next));
        w.keep();
    }

    private static VoteRules.Voter voter(MinecraftServer server, UUID id, List<VoteRules.Stand> stand) {
        Map<UUID, Double> likes = new HashMap<>();
        Optional<RivalTrait> own = Leaders.of(server, id).map(Leader::trait);
        for (var s : stand) likes.put(s.family(), VoteRules.likes(own.equals(Leaders.of(server, s.family()).map(Leader::trait)), luck(new UUID(id.getMostSignificantBits(), s.family().getLeastSignificantBits()))));
        return new VoteRules.Voter(id, standing(server, id).sway(), likes);
    }

    private static void bench(String what, double n) {
        dev.primordia.neoforge.civ.rival.RealmBench.note(what, n);
    }

    // ---- each dawn --------------------------------------------------------------------------------------------------

    /** A city that is back with the side it was taken from has its old lord again, and a family whose side is gone serves another. */
    public static void newDay(MinecraftServer server) {
        if (SharedTestWorld.is(server)) return;
        joins(server);
        returns(server);
        vote(server, WorldClock.day(server));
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
        tell(server, List.of(city), key, args);
    }

    /** News for the towns that have met any of these cities, once each. */
    private static void tell(MinecraftServer server, List<UUID> cities, String key, Object... args) {
        java.util.Set<UUID> heard = new java.util.HashSet<>();
        for (UUID city : cities) for (var t : RivalActs.townsKnowing(server, city)) if (heard.add(t.id())) RivalActs.tell(server, t, Notify.text(key, args).withStyle(ChatFormatting.GRAY));
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    public static void forTestsStanding(MinecraftServer server, UUID id, Standing s) {
        Leaders.Data.get(server).update(k -> k.with(Map.of(id, s)));
    }

    public static void forTestsDawn(MinecraftServer server) {
        joins(server);
        returns(server);
    }

    /** A family without a city joins a side. */
    public static UUID forTestsJoins(MinecraftServer server, Civilization v, Standing s) {
        Clan clan = new Clan(Ids.next(), v.id(), Optional.empty(), ClanRules.NEW_LEVEL, WorldClock.day(server));
        Leaders.Data.get(server).update(k -> k.with(clan).with(Map.of(clan.id(), s)));
        RivalCity capital = RivalCityData.get(server).get(v.capital()).orElseThrow();
        Leaders.stranger(server, capital.as(clan.id(), capital.trait()));
        return clan.id();
    }

    /** The votes to come. */
    public static List<VoteRules.Vote> forTestsVotes(MinecraftServer server) {
        return Leaders.Data.get(server).get().votes();
    }

    /** The votes that wait are held now. */
    public static void forTestsVote(MinecraftServer server) {
        vote(server, Long.MAX_VALUE);
    }

    public static void forTestsEnd(MinecraftServer server, List<UUID> clans) {
        for (UUID id : clans) if (of(server, id).isPresent()) ends(server, id);
    }

    public static void forTestsForget(MinecraftServer server, java.util.Set<UUID> cities) {
        for (Clan c : new ArrayList<>(landless(server))) if (c.lost().filter(cities::contains).isPresent()) ends(server, c.id());
    }
}
