package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownDiplomacy;
import dev.primordia.core.civ.influence.InfluenceRules;
import dev.primordia.core.civ.rival.AimTuning;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityRace;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.CoastRules;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.RivalActRules;
import dev.primordia.core.civ.rival.RivalAims;
import dev.primordia.core.civ.rival.RivalAims.Leaning;
import dev.primordia.core.civ.rival.RivalAims.Side;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.RoadParties;
import dev.primordia.core.civ.vehicle.ErrandRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.Diplomacy;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.influence.Influence;
import dev.primordia.neoforge.civ.war.RealmWars;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.TownRaids;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Rival cities choosing whom to go for ({@link RivalAims}): the sides in reach, what the city thinks of each, its nemesis, and
 * what a raid or a visit from its preachers then does. {@link RivalActs} says when a city acts.
 */
public final class RivalMinds {
    private RivalMinds() {}

    /** One place of a side: its city, or a town itself where there is none. */
    private record Place(RivalCity city, Town town, double distance, boolean land, boolean open) {}

    /** A side's id is its first city's, or the town's. */
    private record Found(UUID id, Town town, int cities, int strength, int springs, double opinion, List<Place> places) {}

    public static boolean enabled() {
        return PrimordiaConfig.get(PrimordiaConfig.RIVAL_AIMS);
    }

    /** Nothing is done to a town while nobody from it is on. */
    public static boolean on(MinecraftServer server, Town t) {
        return RivalCities.members(server, t).stream().anyMatch(m -> server.getPlayerList().getPlayer(m) != null);
    }

    /** A town set Peaceful is only gone for by a city that dislikes it for something it did: neither for being neutral nor for its size. */
    public static boolean spared(MinecraftServer server, RivalCity c, Town t) {
        return Diplomacy.mode(server, t.id()) == TownDiplomacy.Mode.PEACEFUL && grievance(server, c, t) >= 0;
    }

    /** What a city thinks of a town when a raid is planned: a Peaceful town's size doesn't count against it. */
    public static int grievance(MinecraftServer server, RivalCity c, Town t) {
        int relation = RivalCities.relation(server, c, t);
        boolean holds = RivalCityData.get(server).existing(c.id(), t.id()).map(CityStanding::holds).orElse(false);
        return holds || !enabled() || Diplomacy.mode(server, t.id()) != TownDiplomacy.Mode.PEACEFUL ? relation : relation - resentment(server, t);
    }

    /** What a city leans to now, or empty for a Hermit. */
    public static Optional<Leaning> leaning(MinecraftServer server, RivalCity c) {
        return RivalAims.leaning(c.trait(), c.id(), 1 + RivalActs.Data.get(server).absorbedInto(c.id()).size());
    }

    /** What a town's size takes off its relation with cities it doesn't hold. */
    static int resentment(MinecraftServer server, Town t) {
        return enabled() ? RivalAims.resentment(1 + held(server, t), springs(server, t), dev.primordia.neoforge.civ.SellBack.difficulty(server)) : 0;
    }

    /** How many wellsprings a town holds, those of its cities included. */
    static int springs(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        return springs(server, t.id(), data.atlas(t.id()).stream().filter(id -> data.existing(id, t.id()).map(CityStanding::holds).orElse(false)).toList());
    }

    private static int springs(MinecraftServer server, UUID side, List<UUID> cities) {
        return (int) WellspringWorld.Data.get(server).all().stream().filter(s -> switch (s.state()) {
            case TOWN -> side.equals(s.who());
            case CITY -> cities.contains(s.who());
            default -> false;
        }).count();
    }

    /** Whether a city dislikes another's side: for its size, and more if that is its nemesis. Cities of one civilization never do. */
    static boolean dislikes(MinecraftServer server, RivalCity c, RivalCity o) {
        return dev.primordia.core.civ.rival.CityOffers.dislikes(opinion(server, c, o));
    }

    /** What a city thinks of another's side, 0 or under: its size counts against it, and more if that is its nemesis. Cities of one civilization think nothing ill of each other. */
    public static int opinion(MinecraftServer server, RivalCity c, RivalCity o) {
        if (Civilizations.together(server, c.id(), o.id())) return 0;
        UUID seat = Civilizations.seat(server, o.id());
        List<UUID> side = new ArrayList<>(RivalActs.Data.get(server).absorbedInto(o.id()));
        side.add(o.id());
        double steps = RivalAims.ofRival(side.size(), springs(server, o.id(), side));
        if (enabled() && nemesis(server, c.id()).filter(seat::equals).isPresent()) steps += leaning(server, c).map(RivalAims::nemesis).orElse(0.0);
        return (int) Math.round(steps * dev.primordia.core.civ.CivTuning.now().bars().opinionStep());
    }

    /** How many cities a town holds. */
    static int held(MinecraftServer server, Town t) {
        return RivalCities.held(server, t);
    }

    // ---- choosing -----------------------------------------------------------------------------------------------

    /** The side a city goes for now, leaving some out, with the places there it can do this to, nearest first. */
    private static Optional<Found> choose(MinecraftServer server, RivalCity c, Leaning how, Set<UUID> but) {
        UUID last = RivalActs.Data.get(server).lastTarget(c.id()).orElse(null);
        List<Side<Found>> sides = new ArrayList<>();
        for (Found f : sides(server, c, how)) {
            if (f.town() != null && !(how == Leaning.HAWK && RealmWars.atWar(server, c.id(), f.town().id()))) continue; // outside a war, moves on players are chosen days ahead ({@link RivalPlans})
            int land = (int) f.places().stream().filter(Place::land).count();
            if (!but.contains(f.id()) && f.places().stream().anyMatch(Place::open))
                sides.add(new Side<>(f, f.opinion(), f.strength(), f.springs(), f.cities(), land, f.places().size() - land, f.id().equals(last)));
        }
        long stock = 0;
        for (Resource r : Resource.values()) stock += c.amount(r);
        return RivalAims.choose(stock, sides).map(Side::who);
    }

    private static List<Found> sides(MinecraftServer server, RivalCity c, Leaning how) {
        RivalCityData data = RivalCityData.get(server);
        RivalActs.Data acts = RivalActs.Data.get(server);
        Optional<ServerLevel> level = RivalCities.level(server, c.dim());
        if (level.isEmpty()) return List.of();
        CoastRules.Land land = RivalCities.land(level.get().getChunkSource().getGenerator(), level.get().getChunkSource().randomState(), level.get());
        boolean raids = TownRaids.forTestsSummon || PrimordiaConfig.get(PrimordiaConfig.RAIDS) && PrimordiaConfig.hostileAllowed(server);
        Map<UUID, List<RivalCity>> owned = new LinkedHashMap<>();
        Map<UUID, Town> towns = new LinkedHashMap<>();
        for (Town t : TownSavedData.get(server).all())
            if (t.hall().dim().equals(c.dim()) && data.atlas(t.id()).contains(c.id()) && on(server, t)) {
                towns.put(t.id(), t);
                owned.put(t.id(), new ArrayList<>());
            }
        for (RivalCity o : data.all()) {
            if (!o.placed() || data.conquest(o.id()) || data.outer(o.id()) || !o.dim().equals(c.dim()) || o.id().equals(c.id()) || Civilizations.together(server, c.id(), o.id()) || EarlyCities.asleep(server, o.id()) || data.isCharter(o.id()) || FreeCities.is(server, o.id())) continue;
            Optional<Town> holder = RivalActs.holder(server, o.id());
            UUID side = holder.map(Town::id).orElseGet(() -> acts.absorbedBy(o.id()).orElse(o.id()));
            if (side.equals(c.id()) || holder.isPresent() && !towns.containsKey(side)) continue;
            owned.computeIfAbsent(side, k -> new ArrayList<>()).add(o);
        }
        UUID nemesis = nemesis(server, c.id()).orElse(null);
        Leaning leaning = leaning(server, c).orElse(how);
        List<Found> out = new ArrayList<>();
        owned.forEach((id, cities) -> {
            Town t = towns.get(id);
            int size = cities.size() + (t == null ? 0 : 1);
            List<Place> places = new ArrayList<>();
            if (t != null) {
                double d = RivalActs.distance(c, t);
                // Nobody preaches at a player town.
                if (d <= RivalCityData.get(server).rings().wide(AimTuning.now().reach())) places.add(new Place(null, t, d, !ErrandRules.seaBetween(land, c.x(), c.z(), t.hall().x(), t.hall().z()), how == Leaning.HAWK));
            }
            for (RivalCity o : cities) {
                double d = RivalActs.distance(c, o);
                if (d > RivalCityData.get(server).rings().wide(AimTuning.now().reach())) continue;
                // The only city a town holds is left alone.
                boolean open = Sieges.on(server, o.id()).isEmpty() && (t == null || cities.size() > 1 && (how != Leaning.HAWK || raids));
                places.add(new Place(o, t, d, !ErrandRules.seaBetween(land, c.x(), c.z(), o.x(), o.z()), open));
            }
            if (places.isEmpty() || t != null && (Dealings.truce(server, c.id(), t.id()) || spared(server, c, t))) return;
            places.sort(Comparator.comparingDouble(Place::distance));
            int springs = springs(server, id, cities.stream().map(RivalCity::id).toList());
            int strength = t != null ? RivalActs.townStrength(server, t) : data.get(id).map(RivalCity::strength).orElse(cities.get(0).strength());
            double opinion = (t != null ? RivalAims.steps(RivalCities.relation(server, c, t)) : RivalAims.ofRival(size, springs)) + ((t == null ? Civilizations.seat(server, id) : id).equals(nemesis) ? RivalAims.nemesis(leaning) : 0);
            out.add(new Found(id, t, size, strength, springs, opinion, places));
        });
        return out;
    }

    // ---- acting -------------------------------------------------------------------------------------------------

    /** Raids the side it goes for: its nearest place, a town by a raid announced for the next dusk. Returns whether it did. */
    static boolean raid(MinecraftServer server, RivalCity c, boolean byRoad) {
        Set<UUID> not = new HashSet<>();
        for (Optional<Found> f = choose(server, c, Leaning.HAWK, not); f.isPresent(); f = choose(server, c, Leaning.HAWK, not)) {
            for (Place p : f.get().places()) {
                if (!p.open() || p.town() != null && dev.primordia.neoforge.civ.war.TownSides.barred(server, c, p.town())) continue; // players are raided only in a war
                if (p.city() == null) {
                    if (!TownRaids.summon(server, p.town(), c)) continue; // one is coming already, or the last was too lately
                } else RivalActs.raidCity(server, c, p.city(), byRoad);
                RivalActs.Data.get(server).went(c.id(), f.get().id());
                return true;
            }
            not.add(f.get().id());
        }
        return false;
    }

    /** Sends preachers to the side it goes for: a city a town holds grows less loyal, a free one leans less to every town. Returns whether it did. */
    static boolean preach(MinecraftServer server, RivalCity c, boolean byRoad) {
        Optional<Found> f = choose(server, c, Leaning.PREACHER, Set.of());
        if (f.isEmpty()) return false;
        Place at = f.get().places().stream().filter(Place::open).findFirst().orElseThrow();
        RivalCity o = at.city();
        Town holder = at.town();
        RivalActs.Data.get(server).went(c.id(), f.get().id());
        if (!byRoad || !RivalRoads.send(server, RoadParties.Kind.PREACH, c, o)) preached(server, c, o, holder);
        return true;
    }

    /** A city's preachers are at another, which {@code holder} holds, or nobody. */
    static void preached(MinecraftServer server, RivalCity c, RivalCity o, @javax.annotation.Nullable Town holder) {
        if (holder != null) {
            if (covered(server, holder, o)) {
                RivalActs.tell(server, holder, Notify.text("civ.rival_acts.preachers_unheard", c.name(), o.name()).withStyle(ChatFormatting.GREEN));
                return;
            }
            int by = AimTuning.now().preachHeld();
            RivalCities.addLoyalty(server, o.id(), holder.id(), by, LoyaltySource.PUSHBACK);
            RivalActs.tell(server, holder, Notify.text("civ.rival_acts.preachers_held", c.name(), o.name(), -by).withStyle(ChatFormatting.YELLOW));
            return;
        }
        // Its people hear the preachers' nation out: whoever leads there falls back, and once nobody does the nation leads itself.
        Town first = RivalCityData.get(server).race(o.id()).lead(Bar.SWAY).flatMap(l -> TownSavedData.get(server).get(l.who())).orElse(null);
        if (first != null && (!on(server, first) || covered(server, first, o))) return;
        int off = Races.push(server, o.id(), Bar.SWAY, Races.nation(server, c.id()), -AimTuning.now().preachFree() * CityRace.POINT).off() / CityRace.POINT;
        if (first != null && off > 0) RivalActs.tell(server, first, Notify.text("civ.rival_acts.preachers_free", c.name(), o.name(), off).withStyle(ChatFormatting.YELLOW));
    }

    /** Whether a town's landmarks reach a city, so that nobody there listens to others. */
    static boolean covered(MinecraftServer server, Town t, RivalCity o) {
        return !Influence.landmarks(server, t).isEmpty() && InfluenceRules.falloff(RivalCityData.get(server).rings().usual(RivalActs.distance(o, t))) > 0;
    }

    // ---- the nemesis --------------------------------------------------------------------------------------------

    /** The side a city has set itself against, which its ruler chooses for the whole civilization: a town, or the city that speaks for a side. */
    public static Optional<UUID> nemesis(MinecraftServer server, UUID city) {
        return RivalActs.Data.get(server).nemesis(Civilizations.seat(server, city))
                .flatMap(n -> TownSavedData.get(server).get(n).isPresent() ? Optional.of(n) : Civilizations.standIn(server, n));
    }

    /** A dawn: each side that acts for itself keeps the nemesis it has, or chooses one when its time is up. */
    static void newDay(MinecraftServer server) {
        if (!enabled()) return;
        for (RivalCity c : RivalCityData.get(server).all())
            if (RivalCityData.get(server).onMap(c) && Civilizations.isSeat(server, c.id()) && c.trait() != RivalTrait.HERMIT && RivalActs.free(server, c.id()) && !FreeCities.is(server, c.id())) dawn(server, c);
    }

    static void dawn(MinecraftServer server, RivalCity c) {
        RivalActs.Data acts = RivalActs.Data.get(server);
        if (!acts.nemesisDue(c.id())) return;
        // Whoever any city of its civilization can reach, each side once.
        Set<UUID> reach = new java.util.LinkedHashSet<>();
        for (UUID id : Civilizations.of(server, c.id()).map(dev.primordia.core.civ.rival.Civilization::cities).orElse(List.of(c.id())))
            RivalCityData.get(server).get(id).filter(RivalCity::placed).ifPresent(o -> {
                for (Found f : sides(server, o, Leaning.HAWK)) reach.add(f.town() == null ? Civilizations.seat(server, f.id()) : f.id());
            });
        List<RivalAims.Foe> foes = reach.stream().map(id -> new RivalAims.Foe(id, TownSavedData.get(server).get(id).map(t -> Demands.named(server, t, c.id()))
                .orElseGet(() -> nemesis(server, id).filter(c.id()::equals).isPresent()), Demands.grudge(server, id, c.id()))).toList();
        UUID was = nemesis(server, c.id()).orElse(null);
        long round = acts.round(c.id()) + 1;
        UUID now = RivalAims.nemesis(c.id(), foes, round).orElse(null);
        acts.putNemesis(c.id(), now, AimTuning.now().nemesisDays(), round);
        Demands.chose(server, c.id());
        if (!java.util.Objects.equals(was, now)) net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new dev.primordia.api.event.RivalEvent.NemesisChosen(server, Races.nation(server, c.id()), c.id(), was, now));
        if (now == null || now.equals(was)) return;
        TownSavedData.get(server).get(now).ifPresent(t -> RivalActs.tell(server, t, Notify.text("civ.rival_acts.nemesis", Civilizations.label(server, c), t.name()).withStyle(ChatFormatting.RED)));
    }

    public static void forTestsDawn(MinecraftServer server, RivalCity c) {
        dawn(server, c);
    }
}
