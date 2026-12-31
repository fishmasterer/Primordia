package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.rival.CityMissions;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.TavernRules;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.war.Offers;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.civ.war.TroopTypes;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.faction.Side;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.core.species.GivenNames;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.field.Fields;
import dev.primordia.neoforge.civ.field.Meetings;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.Opinions;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.RecruitsActionPayload;
import dev.primordia.neoforge.network.RecruitsPayload;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.skill.Learning;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.Villages;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Hiring troops in cities, villages and tribes ({@link Offers}, docs/squads.md): those who speak for a place each offer some of
 * its own people, trained as its land trains them. Whoever is hired walks with the player from that moment. The town's fund pays.
 */
public final class Recruits {
    private Recruits() {}

    /** Further than this from whoever they spoke to, and a player hires nobody. */
    private static final double REACH = 16;

    // ---- the places ---------------------------------------------------------------------------------------------------

    /** Somebody of a place who offers troops: the id that their offers are kept by, and what they are, a key under {@code recruits.role}. */
    private record Speaker(String id, String role) {}

    private static final List<Speaker> CITY = List.of(new Speaker("chief", "elder"), new Speaker("captain", "captain"), new Speaker("keeper", "merchant"), new Speaker("speaker", "priest")),
            VILLAGE = CITY.subList(0, 2), TRIBE = List.of(new Speaker("chief", "chief"));

    /**
     * A place that offers troops, as it is to one town.
     *
     * @param tribe    whether it is a tribe, and no city or village
     * @param people   the body of its species
     * @param standing what it thinks of the town
     * @param friend   whether it asks half: it came over to the town in peace
     * @param beaten   whether the town beat it in the last days, and it is too small to refuse to give its troops
     * @param top      the best tier that waits there
     * @param leans    how much more or less each of those who speak for it thinks of the town, where it is any
     */
    private record Place(UUID id, boolean tribe, String name, Genome people, String land, int standing, boolean hostile, boolean friend, boolean beaten, int top, List<Speaker> speakers, Map<String, Integer> leans) {
        Place(UUID id, boolean tribe, String name, Genome people, String land, int standing, boolean hostile, boolean friend, boolean beaten, int top, List<Speaker> speakers) {
            this(id, tribe, name, people, land, standing, hostile, friend, beaten, top, speakers, Map.of());
        }

        /** What one of those who speak for it thinks of the town: as the place does, and what the town did for them. */
        int standing(String who) {
            return Math.max(-100, Math.min(100, standing + leans.getOrDefault(who, 0)));
        }

        Claimant home() {
            return new Claimant(tribe ? Claimant.SETTLEMENT : Claimant.CITY, id);
        }
    }

    /** Whether a tribe is a castle's: its recruits are of the rare lines, as a castle's villages give Bannerlord's noble ones. */
    private static boolean castles(MinecraftServer server, UUID tribe) {
        return dev.primordia.neoforge.tribe.Villages.city(server, tribe).filter(dev.primordia.core.civ.rival.RivalCity::castle).isPresent();
    }

    private static Optional<Genome> people(MinecraftServer server, UUID species) {
        return SpeciesRegistry.get(server).find(species).map(s -> s.body());
    }

    private static String land(MinecraftServer server, String dim, int x, int y, int z) {
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(dim)));
        return level == null ? "" : Garrisons.land(level, x, y, z);
    }

    /** The land a city stands in, whose people's troops it has. */
    static String land(MinecraftServer server, RivalCity c) {
        return land(server, c.dim(), c.x(), c.y() == RivalCity.UNPLACED ? 64 : c.y(), c.z());
    }

    private static Optional<Place> city(MinecraftServer server, UUID id, Town t) {
        RivalCity c = RivalCityData.get(server).get(id).orElse(null);
        Genome people = c == null ? null : people(server, c.species()).orElse(null);
        if (people == null) return Optional.empty();
        Optional<CityStanding> s = RivalCityData.get(server).existing(id, t.id());
        Optional<HeldKind> held = s.flatMap(CityStanding::held).map(CityStanding.Held::kind);
        int standing = RivalCities.relation(server, c, t);
        boolean village = c.size() == CitySize.VILLAGE;
        long taken = s.flatMap(CityStanding::held).filter(h -> h.kind() == HeldKind.OCCUPIED).map(CityStanding.Held::since).orElse(-1L);
        return Optional.of(new Place(id, false, c.name(), people, land(server, c), standing,
                held.isEmpty() && standing <= RivalCityRules.HOSTILE, held.isPresent() && held.get() != HeldKind.OCCUPIED, village && Offers.cowed(taken, Garrisons.day(server, t.id())),
                top(server, id), speakers(c), s.map(x -> x.progress().getOrDefault(dev.primordia.core.civ.rival.Voice.ROUTE, Map.of())).orElse(Map.of())));
    }

    /** What a tribe thinks of this town, whoever else it faces: free tribes are there for every town. */
    private static int standing(MinecraftServer server, UUID tribe, Town t) {
        return Relations.get(server, Side.tribe(t.id()), Side.tribe(tribe)).meter();
    }

    private static String land(MinecraftServer server, RivalTribe r) {
        return land(server, r.camp().dim(), r.camp().x(), r.camp().y() == RivalTribe.UNPLACED ? 64 : r.camp().y(), r.camp().z());
    }

    /** A tribe that belongs to a city stands with a town as the city does. */
    private static Optional<Place> village(MinecraftServer server, RivalTribe r, RivalCity c, Genome people, Town t) {
        Optional<HeldKind> held = RivalCityData.get(server).existing(c.id(), t.id()).flatMap(CityStanding::held).map(CityStanding.Held::kind);
        int standing = Math.max(-100, Math.min(100, RivalCities.relation(server, c, t) + standing(server, r.id(), t)));
        return Optional.of(new Place(r.id(), true, r.name(), people, land(server, r), standing, held.isEmpty() && standing <= RivalCityRules.HOSTILE,
                held.isPresent() && held.get() != HeldKind.OCCUPIED, false, Offers.TOP, TRIBE));
    }

    private static Optional<Place> tribe(MinecraftServer server, UUID id, Town t) {
        RivalTribe r = RivalSavedData.get(server).get(id).orElse(null);
        Genome people = r == null ? null : people(server, r.species()).orElse(null);
        if (people == null) return Optional.empty();
        RivalCity city = Villages.city(server, id).orElse(null);
        if (city != null) return village(server, r, city, people, t);
        int standing = standing(server, id, t);
        boolean won = r.won() && r.tribe().equals(t.id());
        boolean raided = r.wonBy().filter(w -> w == RivalTribe.Route.RAID).isPresent();
        return Optional.of(new Place(id, true, r.name(), people, land(server, r), standing,
                !won && RivalRules.mood(standing) == RivalRules.Mood.HOSTILE, won && !raided, Optional.ofNullable(Data.get(server).beaten.get(id)).filter(b -> b.by().equals(t.id()) && Offers.cowed(b.day(), WorldClock.day(server))).isPresent(), Offers.TOP, TRIBE));
    }

    /** A tribe was beaten in a raid today by the town (or the tribe it was) {@code by}, the only one that may force it. */
    public static void beaten(MinecraftServer server, UUID tribe, UUID by) {
        Data d = Data.get(server);
        d.beaten.put(tribe, new Beaten(by, WorldClock.day(server)));
        d.setDirty();
    }

    private static Optional<Place> place(MinecraftServer server, UUID id, boolean tribe, Town t) {
        return tribe ? tribe(server, id, t) : city(server, id, t);
    }

    /** What the place offers now. */
    private static Offers offers(MinecraftServer server, Place at) {
        return offers(server, at.id(), at.people(), at.land(), at.speakers(), at.top());
    }

    /** What a place offers now. Looking is what brings the days it wasn't looked at. */
    private static Offers offers(MinecraftServer server, UUID id, Genome people, String land, List<Speaker> speakers, int top) {
        TroopTypes.Fit fit = Garrisons.fit(people, land);
        Data d = Data.get(server);
        Offers was = d.of(id), now = was.on(WorldClock.day(server), id.getLeastSignificantBits(), speakers.stream().map(Speaker::id).toList(), castles(server, id) ? Offers.rare(fit.lines()) : fit.lines(), fit::next, top);
        if (now != was) {
            d.put(id, now);
            if (now.day() != was.day()) d.tidy(server);
        }
        return now;
    }

    /**
     * A city's own garrison takes up to {@code want} of those who wait there, up to {@code each} from each of its voices: the least
     * trained, so that the better ones stay for whoever stands well enough with the city to hire them. In a city that a town holds, the first
     * place of each voice is left for its holder.
     */
    static List<Troop> give(MinecraftServer server, RivalCity c, int want, int each) {
        Genome people = people(server, c.species()).orElse(null);
        if (people == null || want <= 0) return List.of();
        List<Speaker> speakers = speakers(c);
        Offers now = offers(server, c.id(), people, land(server, c), speakers, top(server, c.id()));
        int from = RivalCities.holder(server, c.id()).isPresent() ? 1 : 0;
        List<Troop> out = new ArrayList<>();
        for (int i = 0; i < each; i++) for (Speaker s : speakers) {
            List<Offers.Slot> slots = now.of(s.id());
            int least = -1;
            for (int k = from; k < slots.size(); k++) if (slots.get(k).who().isPresent() && (least < 0 || slots.get(k).who().get().tier() < slots.get(least).who().get().tier())) least = k;
            if (least < 0 || out.size() >= want) continue;
            out.add(slots.get(least).who().get());
            now = now.without(s.id(), least);
        }
        if (!out.isEmpty()) Data.get(server).put(c.id(), now);
        for (RivalTribe r : Villages.of(server, c.id())) out.addAll(give(server, r, fitFor(server, c, people), want - out.size()));
        return out;
    }

    private static TroopTypes.Fit fitFor(MinecraftServer server, RivalCity c, Genome people) {
        return Garrisons.fit(people, land(server, c));
    }

    /** One recruit at most from a tribe of the city's: the least trained who can serve among its people. The first place is left for others. */
    private static List<Troop> give(MinecraftServer server, RivalTribe r, TroopTypes.Fit fit, int want) {
        Genome people = people(server, r.species()).orElse(null);
        if (people == null || want <= 0 || !Villages.gives(server, r)) return List.of();
        String who = TRIBE.getFirst().id();
        Offers now = offers(server, r.id(), people, land(server, r), TRIBE, Offers.TOP);
        int least = -1;
        for (int k = 1; k < Offers.SLOTS; k++) {
            Troop t = now.of(who).get(k).who().orElse(null);
            if (t != null && fit.serves(t) && (least < 0 || t.tier() < now.of(who).get(least).who().orElseThrow().tier())) least = k;
        }
        if (least < 0) return List.of();
        Troop t = now.of(who).get(least).who().orElseThrow();
        Data.get(server).put(r.id(), now.without(who, least));
        return List.of(t);
    }

    /** Who waits at one voice of a place, and for how much a lord hires a band of them. */
    record Band(Troop troop, UUID species, Claimant home, int price) {}

    /**
     * A lord's party hires up to {@code most} bands in a city of their own side, one from each voice and then another, the least trained first and none dearer than
     * {@code money} allows. The first place of each voice is left for others.
     */
    static List<Band> lord(MinecraftServer server, RivalCity c, int most, int money) {
        Genome people = people(server, c.species()).orElse(null);
        if (people == null) return List.of();
        List<Speaker> speakers = speakers(c);
        return lord(server, c.id(), offers(server, c.id(), people, land(server, c), speakers, top(server, c.id())), speakers, fitFor(server, c, people), c.species(), new Claimant(Claimant.CITY, c.id()), most, money);
    }

    /** The same from a tribe of such a city. */
    static List<Band> lord(MinecraftServer server, RivalTribe r, int most, int money) {
        Genome people = people(server, r.species()).orElse(null);
        if (people == null || !Villages.gives(server, r)) return List.of();
        return lord(server, r.id(), offers(server, r.id(), people, land(server, r), TRIBE, Offers.TOP), TRIBE, Garrisons.fit(people, land(server, r)), r.species(), new Claimant(Claimant.SETTLEMENT, r.id()), most, money);
    }

    private static List<Band> lord(MinecraftServer server, UUID place, Offers now, List<Speaker> speakers, TroopTypes.Fit fit, UUID species, Claimant home, int most, int money) {
        List<Band> out = new ArrayList<>();
        for (int round = 0; round < 2; round++) for (Speaker s : speakers) {
            if (out.size() >= most) break;
            for (int k = 1; k < Offers.SLOTS; k++) { // they stand by tier
                Troop t = now.of(s.id()).get(k).who().orElse(null);
                if (t == null || !fit.serves(t)) continue;
                int price = (int) Math.ceil(CivTuning.money(Offers.BAND * Offers.price(t, false)));
                if (price > money) break;
                money -= price;
                out.add(new Band(t, species, home, price));
                now = now.without(s.id(), k);
                break;
            }
        }
        if (!out.isEmpty()) Data.get(server).put(place, now);
        return out;
    }

    private static List<Speaker> speakers(RivalCity c) {
        return c.size() == CitySize.VILLAGE ? VILLAGE : CITY;
    }

    private static int top(MinecraftServer server, UUID city) {
        return Civilizations.of(server, city).filter(v -> v.capital().equals(city)).isPresent() ? Offers.TOP_CAPITAL : Offers.TOP;
    }

    private static int price(ServerPlayer p, Troop t, Place at) {
        return (int) Math.ceil(CivTuning.money(Offers.BAND * Offers.price(t, at.friend())) * (1 - PartySkills.gift(p, Boon.HIRE)) - 1e-9);
    }

    // ---- the screen ---------------------------------------------------------------------------------------------------

    /** Where a player is hiring, and whom they spoke to. */
    private record Visit(UUID place, boolean tribe, int speaker) {}

    private static final ServerScoped<Map<UUID, Visit>> VISITS = ServerScoped.perPlayer(HashMap::new); // memory-only: a screen that is open

    /** Shows a player who has a town what a city or village offers. */
    public static void openCity(ServerPlayer p, RivalCity c, Entity speaker) {
        open(p, new Visit(c.id(), false, speaker.getId()));
    }

    /** The same for a tribe. */
    public static void openTribe(ServerPlayer p, RivalTribe r, Entity speaker) {
        open(p, new Visit(r.id(), true, speaker.getId()));
    }

    private static void open(ServerPlayer p, Visit v) {
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        Place at = t == null ? null : place(p.server, v.place(), v.tribe(), t).orElse(null);
        if (at == null) return;
        VISITS.get().put(p.getUUID(), v);
        Net.send(p, view(p, t, at, true));
    }

    /** What keeps a player from hiring anyone there: a key under {@code recruits.stop}, or "". */
    private static String stop(ServerPlayer p, Town t, Place at) {
        if (at.hostile()) return "hostile";
        if (!Roles.may(p.server, t, p.getUUID(), TownRoles.Act.FUND)) return "not_yours";
        return away(p, t);
    }

    /** Why nobody could join the player's party here, or "". */
    private static String away(ServerPlayer p, Town t) {
        if (Fields.phase(p).isPresent() || Meetings.fightsHere(p.getUUID())) return "fighting";
        Optional<Party> army = Armies.of(p);
        return army.isPresent() && (!army.get().town().equals(t.id()) || Armies.with(p).isEmpty()) ? "apart" : "";
    }

    private static boolean mayForce(ServerPlayer p, Town t, Place at, Offers now) {
        return at.beaten() && now.forced() < now.day() && now.by().values().stream().flatMap(List::stream).anyMatch(s -> !s.troop().isEmpty())
                && away(p, t).isEmpty() && Roles.may(p.server, t, p.getUUID(), TownRoles.Act.WAR_BANNER);
    }

    public static RecruitsPayload view(ServerPlayer p, UUID place, boolean tribe) {
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElseThrow();
        return view(p, t, place(p.server, place, tribe, t).orElseThrow(), false);
    }

    private static RecruitsPayload view(ServerPlayer p, Town t, Place at, boolean open) {
        MinecraftServer server = p.server;
        Offers now = offers(server, at);
        Roster party = Armies.of(p).map(Party::roster).orElse(Roster.NONE);
        List<RecruitsPayload.Voice> voices = new ArrayList<>();
        Set<String> taken = new HashSet<>();
        for (Speaker s : at.speakers()) {
            String name = name(at.people(), at.id(), s, taken);
            List<RecruitsPayload.Slot> slots = new ArrayList<>();
            for (int i = 0; i < Offers.SLOTS; i++) {
                Offers.Slot o = now.of(s.id()).get(i);
                slots.add(new RecruitsPayload.Slot(o.troop(), at.people().id(), o.who().map(x -> price(p, x, at)).orElse(0), Offers.needs(i, at.standing(s.id()))));
            }
            voices.add(new RecruitsPayload.Voice(s.id(), name, s.role(), at.people(), at.standing(s.id()), slots));
        }
        Map<UUID, Genome> bodies = new LinkedHashMap<>();
        bodies.put(at.people().id(), at.people());
        for (Squad s : party.stacks()) Garrisons.look(server, s).ifPresent(b -> bodies.putIfAbsent(s.species(), b));
        return new RecruitsPayload(open, at.name(), at.land(), voices, List.copyOf(bodies.values()), party, t.name(),
                new RecruitsPayload.Numbers(Armies.most(p, t.id()), Garrisons.day(server, t.id()), Money.fund(server, t.id()), Garrisons.colour(server, t), Armies.of(p).map(x -> Armies.before(server, x)).orElse(0)),
                stop(p, t, at), mayForce(p, t, at, now));
    }

    private static String name(Genome people, UUID place, Speaker s, Set<String> taken) {
        String name = GivenNames.pick(people.name(), place.getMostSignificantBits() ^ s.id().hashCode(), taken);
        taken.add(name);
        return name;
    }

    /** The name of one of a city's voices, the same wherever they are met. */
    public static String name(MinecraftServer server, RivalCity c, String who) {
        Genome people = people(server, c.species()).orElse(null);
        if (people == null) return "";
        Set<String> taken = new HashSet<>();
        for (Speaker s : CITY) {
            String name = name(people, c.id(), s, taken);
            if (s.id().equals(who)) return name;
        }
        return "";
    }

    // ---- a band for hire (docs/city-folk.md, "The tavern") --------------------------------------------------------------

    /**
     * Soldiers who wait in a city's tavern.
     *
     * @param people the body of their species
     * @param price  what all of them cost this player
     */
    public record Hired(Troop troop, int count, Genome people, int price) {}

    /** The band in a city's tavern now, unless this town has hired it. */
    public static Optional<Hired> band(ServerPlayer p, RivalCity c, Town t) {
        MinecraftServer server = p.server;
        long window = CityMissions.window(WorldClock.day(server)), seed = TavernRules.seed(c.id().getLeastSignificantBits(), window);
        if (RivalCities.progress(server, c.id(), t.id(), TavernRules.ROUTE, TavernRules.HIRED) == window + 1) return Optional.empty();
        List<RivalCity> from = RivalCityData.get(server).all().stream().filter(x -> !x.species().equals(c.species()) && x.dwelling() == c.dwelling() && people(server, x.species()).isPresent())
                .sorted(java.util.Comparator.comparing(RivalCity::id)).toList();
        RivalCity home = from.isEmpty() ? c : from.get((int) Math.floorMod(seed >>> 9, (long) from.size()));
        Genome people = people(server, home.species()).orElse(null);
        if (people == null) return Optional.empty();
        TroopTypes.Fit fit = Garrisons.fit(people, land(server, home));
        return TavernRules.band(seed, fit.lines(), fit::next)
                .map(b -> new Hired(b.troop(), b.count(), people, (int) Math.ceil(CivTuning.money(TavernRules.price(b)) * (1 - PartySkills.gift(p, Boon.HIRE)) - 1e-9)));
    }

    /** Why a player can't hire the band, a key under {@code civ.recruits}, or "". */
    public static String stop(ServerPlayer p, Town t, RivalCity c, Hired b) {
        String no = stop(p, t, c);
        if (!no.isEmpty()) return no;
        return room(p, t) < b.count() ? "full" : Money.fund(p.server, t.id()) < b.price() ? "poor" : "";
    }

    /** Hires the whole band: the town's fund pays, and they join the player's party at once. */
    public static boolean hireBand(ServerPlayer p, RivalCity c, Town t) {
        Hired b = band(p, c, t).orElse(null);
        if (b == null) return no(p, t, "gone");
        String no = stop(p, t, c, b);
        if (!no.isEmpty()) return no(p, t, no);
        if (!Money.charge(p.server, t.id(), b.price(), MoneyRules.RECRUITS)) return no(p, t, "poor");
        RivalCities.putProgress(p.server, c.id(), t.id(), TavernRules.ROUTE, TavernRules.HIRED, (int) CityMissions.window(WorldClock.day(p.server)) + 1);
        join(p, t, b.people(), new Claimant(Claimant.CITY, c.id()), java.util.Collections.nCopies(b.count() / Offers.BAND, b.troop()));
        return true;
    }

    /** A player speaks to somebody who can hire for a city, whatever screen that opens. */
    public static void speak(ServerPlayer p, RivalCity c, Entity speaker) {
        VISITS.get().put(p.getUUID(), new Visit(c.id(), false, speaker.getId()));
    }

    /** The city a player is hiring in, while they stand by whoever they spoke to there. */
    public static Optional<RivalCity> cityOf(ServerPlayer p) {
        Visit v = VISITS.get().get(p.getUUID());
        Entity speaker = v == null || v.tribe() ? null : p.level().getEntity(v.speaker());
        return speaker == null || !speaker.isAlive() || speaker.distanceTo(p) > REACH ? Optional.empty() : RivalCityData.get(p.server).get(v.place());
    }

    /** Why a player can't hire anyone at all in a city, a key under {@code recruits.stop}, or "". */
    public static String stop(ServerPlayer p, Town t, RivalCity c) {
        return place(p.server, c.id(), false, t).map(at -> stop(p, t, at)).orElse("hostile");
    }

    // ---- hiring ---------------------------------------------------------------------------------------------------------

    public static void act(ServerPlayer p, RecruitsActionPayload m) {
        Visit v = VISITS.get().get(p.getUUID());
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        Entity speaker = v == null ? null : p.level().getEntity(v.speaker());
        Place at = speaker == null || t == null || !speaker.isAlive() || speaker.distanceTo(p) > REACH ? null : place(p.server, v.place(), v.tribe(), t).orElse(null);
        if (at == null) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.recruits.left");
            return;
        }
        if (m.force()) force(p, t, at);
        else hire(p, t, at, m.picks());
        Net.send(p, view(p, RivalCities.townOf(p.server, p.getUUID()).orElse(t), at, false));
    }

    /** Hires those a player chose, all of them or nobody. Returns whether they were. */
    private static boolean hire(ServerPlayer p, Town t, Place at, List<RecruitsActionPayload.Pick> picks) {
        String no = stop(p, t, at);
        if (!no.isEmpty()) return no(p, t, no);
        Offers now = offers(p.server, at);
        List<Troop> hired = new ArrayList<>();
        int cost = 0;
        for (RecruitsActionPayload.Pick x : picks) {
            // Somebody else may have hired them since the screen was shown.
            Offers.Slot s = x.slot() < 0 || x.slot() >= Offers.SLOTS ? Offers.Slot.EMPTY : now.of(x.voice()).get(x.slot());
            if (s.troop().isEmpty() || !s.troop().equals(x.troop()) || at.speakers().stream().noneMatch(y -> y.id().equals(x.voice()))) return no(p, t, "gone");
            if (Offers.needs(x.slot(), at.standing(x.voice())) > 0) return no(p, t, "standing");
            hired.add(s.who().orElseThrow());
            cost += price(p, hired.getLast(), at);
            now = now.without(x.voice(), x.slot());
        }
        if (hired.isEmpty()) return false;
        if (room(p, t) < hired.size() * Offers.BAND) return no(p, t, "full");
        if (!Money.charge(p.server, t.id(), cost, MoneyRules.RECRUITS)) return no(p, t, "poor");
        Data.get(p.server).put(at.id(), now);
        join(p, t, at, hired);
        return true;
    }

    /** Takes whoever is there for nothing, as far as the party has room, which a beaten village or tribe puts up with once a day. */
    private static boolean force(ServerPlayer p, Town t, Place at) {
        Offers now = offers(p.server, at);
        if (!mayForce(p, t, at, now)) return no(p, t, "gone");
        int room = room(p, t);
        if (room < Offers.BAND) return no(p, t, "full");
        List<Troop> taken = new ArrayList<>();
        for (Speaker s : at.speakers()) for (int i = 0; i < Offers.SLOTS && (taken.size() + 1) * Offers.BAND <= room; i++) {
            Optional<Troop> who = now.of(s.id()).get(i).who();
            if (who.isEmpty()) continue;
            taken.add(who.get());
            now = now.without(s.id(), i);
        }
        Data.get(p.server).put(at.id(), now.forcedOn(now.day()));
        if (at.tribe()) Relations.change(p.server, Side.tribe(t.id()), Side.tribe(at.id()), -Offers.FORCE);
        else {
            String why = Notify.text("civ.recruits.forced.why").getString();
            RivalCities.addRelation(p.server, at.id(), t.id(), -Offers.FORCE, why);
            UUID seat = Civilizations.seat(p.server, at.id());
            if (!Opinions.same(p.server, seat, at.id())) RivalCities.addRelation(p.server, seat, t.id(), -Offers.FORCE_CITY, why);
        }
        join(p, t, at, taken);
        return true;
    }

    private static int room(ServerPlayer p, Town t) {
        return Armies.most(p, t.id()) - Armies.of(p).map(x -> x.roster().size()).orElse(0);
    }

    private static void join(ServerPlayer p, Town t, Place at, List<Troop> who) {
        join(p, t, at.people(), at.home(), who);
    }

    private static void join(ServerPlayer p, Town t, Genome people, Claimant home, List<Troop> who) {
        Garrisons.look(p.server, people);
        Roster more = Armies.of(p).map(Party::roster).orElse(Roster.NONE);
        for (Troop x : who) more = more.with(new Squad(UUID.randomUUID(), Squad.Rank.at(x.tier()), Optional.of(x), Offers.BAND, List.of(), people.id(), home, 0, 0));
        Armies.join(p, t, more, who.size() * Offers.BAND);
        Learning.teach(p, Skill.LEADING, who.size() * Offers.BAND * (double) SkillRules.RECRUITED, false);
        Notify.bar(p, Notify.Tone.NEWS, "civ.recruits.joined", who.size() * Offers.BAND);
    }

    private static boolean no(ServerPlayer p, Town t, String why) {
        Notify.bar(p, Notify.Tone.NOTE, "civ.recruits." + why, t.name());
        return false;
    }

    // ---- the town's own ------------------------------------------------------------------------------------------------

    /** How many of its citizens a town may still make troops today. */
    static int callsLeft(MinecraftServer server, UUID town, int citizens) {
        Called c = Data.get(server).called.get(town);
        if (HeldTowns.is(server, town)) return 0; // nobody is recruited in a town a ruler holds
        return Math.max(0, RosterRules.calls(citizens) - (c == null || c.day() != Garrisons.day(server, town) ? 0 : c.n()));
    }

    /** One of its citizens became a troop. */
    static void called(MinecraftServer server, UUID town) {
        Data d = Data.get(server);
        long day = Garrisons.day(server, town);
        d.called.merge(town, new Called(day, 1), (was, one) -> was.day() == day ? new Called(day, was.n() + 1) : one);
        d.setDirty();
    }

    /** How many citizens a town made troops on its online day {@code day}. */
    private record Called(long day, int n) {}

    /** Who last beat a tribe in a raid, and on which day. */
    private record Beaten(UUID by, long day) {}

    // ---- saved --------------------------------------------------------------------------------------------------------

    public static final class Data extends SavedData {
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        public static final String NAME = "primordia_recruits";
        private final Map<UUID, Offers> places = new LinkedHashMap<>();
        /** Who last beat each tribe, and how many citizens each town last made troops. */
        private final Map<UUID, Beaten> beaten = new LinkedHashMap<>();
        private final Map<UUID, Called> called = new LinkedHashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
        }

        Offers of(UUID place) {
            return places.getOrDefault(place, Offers.NONE);
        }

        void put(UUID place, Offers o) {
            places.put(place, o);
            setDirty();
        }

        /** Drops what is kept for cities and tribes that are gone, and for raids too long ago to matter. */
        private void tidy(MinecraftServer server) {
            places.keySet().removeIf(id -> RivalCityData.get(server).get(id).isEmpty() && RivalSavedData.get(server).get(id).isEmpty());
            beaten.values().removeIf(b -> !Offers.cowed(b.day(), WorldClock.day(server)));
            setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag all = new ListTag();
            places.forEach((id, o) -> {
                CompoundTag c = new CompoundTag();
                c.putUUID("Place", id);
                c.putLong("Day", o.day());
                c.putLong("Forced", o.forced());
                ListTag voices = new ListTag();
                o.by().forEach((who, slots) -> {
                    CompoundTag v = new CompoundTag();
                    v.putString("Id", who);
                    ListTag l = new ListTag();
                    for (Offers.Slot s : slots) {
                        CompoundTag x = new CompoundTag();
                        x.putString("Troop", s.troop());
                        x.putInt("Age", s.age());
                        l.add(x);
                    }
                    v.put("Slots", l);
                    voices.add(v);
                });
                c.put("Voices", voices);
                all.add(c);
            });
            tag.put("Places", all);
            ListTag fell = new ListTag(), own = new ListTag();
            beaten.forEach((id, b) -> {
                CompoundTag x = day(id, b.day());
                x.putUUID("By", b.by());
                fell.add(x);
            });
            called.forEach((id, c) -> {
                CompoundTag x = day(id, c.day());
                x.putInt("Count", c.n());
                own.add(x);
            });
            tag.put("Beaten", fell);
            tag.put("Called", own);
            return Versioned.stamp(tag, SaveFormats.RECRUITS);
        }

        private static CompoundTag day(UUID id, long day) {
            CompoundTag x = new CompoundTag();
            x.putUUID("Id", id);
            x.putLong("Day", day);
            return x;
        }

        static Data load(CompoundTag saved, HolderLookup.Provider registries) {
            CompoundTag tag = Versioned.upgrade(saved, SaveFormats.RECRUITS);
            Data d = new Data();
            for (Tag x : tag.getList("Beaten", Tag.TAG_COMPOUND)) if (x instanceof CompoundTag c && c.hasUUID("Id") && c.hasUUID("By")) d.beaten.put(c.getUUID("Id"), new Beaten(c.getUUID("By"), c.getLong("Day")));
            for (Tag x : tag.getList("Called", Tag.TAG_COMPOUND)) if (x instanceof CompoundTag c && c.hasUUID("Id")) d.called.put(c.getUUID("Id"), new Called(c.getLong("Day"), c.getInt("Count")));
            for (Tag x : tag.getList("Places", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) x;
                if (!c.hasUUID("Place")) continue;
                Map<String, List<Offers.Slot>> by = new LinkedHashMap<>();
                for (Tag y : c.getList("Voices", Tag.TAG_COMPOUND)) {
                    List<Offers.Slot> slots = new ArrayList<>();
                    for (Tag z : ((CompoundTag) y).getList("Slots", Tag.TAG_COMPOUND)) slots.add(new Offers.Slot(((CompoundTag) z).getString("Troop"), ((CompoundTag) z).getInt("Age")));
                    by.put(((CompoundTag) y).getString("Id"), slots);
                }
                d.places.put(c.getUUID("Place"), new Offers(by, c.getLong("Day"), c.contains("Forced") ? c.getLong("Forced") : -1));
            }
            return d;
        }
    }

    // ---- for tests ----------------------------------------------------------------------------------------------------

    /** The town's citizens can join again, as on a new day. */
    public static void forTestsNewDay(MinecraftServer server, UUID town) {
        Data.get(server).called.remove(town);
    }

    /** Who waits at a place, as it was last looked at. */
    public static Offers forTestsWaiting(MinecraftServer server, UUID place) {
        return Data.get(server).of(place);
    }

    /** Whether anything is kept for this place. */
    public static boolean forTestsKeeps(MinecraftServer server, UUID place) {
        return Data.get(server).places.containsKey(place);
    }

    public static Offers forTestsOffers(ServerPlayer p, UUID place, boolean tribe) {
        return offers(p.server, place(p.server, place, tribe, RivalCities.townOf(p.server, p.getUUID()).orElseThrow()).orElseThrow());
    }

    public static boolean forTestsReads(MinecraftServer server) {
        Data now = Data.get(server), read = Data.load(now.save(new CompoundTag(), server.registryAccess()), server.registryAccess());
        return read.places.equals(now.places) && read.beaten.equals(now.beaten) && read.called.equals(now.called);
    }
}
