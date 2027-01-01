package dev.primordia.neoforge.civ.war;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.TownWarRules;
import dev.primordia.core.civ.rival.WarRules;
import dev.primordia.core.civ.rival.Wars;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.Diplomacy;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.ConquestTowns;
import dev.primordia.neoforge.civ.rival.Dealings;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalMinds;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Players as a side in the wars of {@link RealmWars} ({@code docs/town-wars.md}): a town with the towns allied to it, and the cities
 * they hold. Rivals weigh war on it as on each other, but only while one of its players is there, and such a war stands still once
 * all of them have been away for 10 minutes. Its leader declares war and answers for peace at a chief's.
 */
public final class TownSides {
    private TownSides() {}

    /** A side of players: its towns, the first of which names it, and the cities they hold. */
    public record Side(UUID id, List<Town> towns, List<RivalCity> held) {
        public String name() {
            return towns.get(0).name() + (towns.size() > 1 ? " and its allies" : "");
        }
    }

    /**
     * What is remembered of a war between a side of players and another.
     *
     * @param declared the tick the players declared it themselves, or -1
     * @param offered  the day the other offered peace, or -1
     * @param refused  the day the players asked for peace and were refused, or -1
     */
    public record Note(UUID town, UUID other, long declared, long offered, long refused) {
        boolean of(UUID a, UUID b) {
            return town.equals(a) && other.equals(b) || town.equals(b) && other.equals(a);
        }
    }

    public static final class Data extends WorldStore<List<Note>> {
        public static final String NAME = "primordia_town_sides";
        private static final Codec<Note> NOTE = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Town").forGetter(Note::town),
                WorldCodecs.UUID.fieldOf("Other").forGetter(Note::other),
                WorldCodecs.field(Codec.LONG, "Declared", -1L).forGetter(Note::declared),
                WorldCodecs.field(Codec.LONG, "Offered", -1L).forGetter(Note::offered),
                WorldCodecs.field(Codec.LONG, "Refused", -1L).forGetter(Note::refused)
        ).apply(i, Note::new));
        static final Codec<List<Note>> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(NOTE, () -> SaveBackups.unreadable(NAME)), "Wars", List.<Note>of()).forGetter(l -> l)
        ).apply(i, List::copyOf));
        public static final Kind<List<Note>, Data> KIND = WorldStore.kind(NAME, SaveFormats.TOWN_SIDES, CODEC, List::of, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(List<Note> l) {
            super(KIND, l);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    private static final ServerScoped<Map<UUID, Long>> SEEN = ServerScoped.of(HashMap::new); // memory-only: the tick somebody of a side was last seen; after a restart nobody has been, until someone is
    private static final ServerScoped<Set<UUID>> GONE = ServerScoped.of(java.util.HashSet::new); // memory-only: sides a test says nobody is there of, whoever is

    public static boolean enabled() {
        return RealmWars.enabled() && PrimordiaConfig.get(PrimordiaConfig.TOWN_WARS);
    }

    // ---- who is a side ----------------------------------------------------------------------------------------------

    /** The side a town fights on: of it and its allies, the one with the lowest id names it. */
    public static UUID id(MinecraftServer server, UUID town) {
        UUID least = town;
        // Allies of whom only some are in the conquest are two sides: nobody is drawn into it by a friend. Nor does a town that
        // has a Launch Pad fight in the wars of one that has not.
        boolean pad = Voyage.hasPad(server, town);
        boolean in = ConquestTowns.in(server, town);
        for (Town o : Diplomacy.allies(server, town)) if (o.id().compareTo(least) < 0 && ConquestTowns.in(server, o.id()) == in && (in || Voyage.hasPad(server, o.id()) == pad)) least = o.id();
        return least;
    }

    public static List<Side> all(MinecraftServer server) {
        Map<UUID, List<Town>> towns = new LinkedHashMap<>();
        TownSavedData.get(server).all().stream().sorted(Comparator.comparing(Town::id)).forEach(t -> towns.computeIfAbsent(id(server, t.id()), k -> new ArrayList<>()).add(t));
        Map<UUID, List<RivalCity>> held = new HashMap<>();
        for (RivalCity c : RivalCityData.get(server).places())
            if (RivalCityData.get(server).onMap(c)) RivalActs.holder(server, c.id()).ifPresent(t -> held.computeIfAbsent(id(server, t.id()), k -> new ArrayList<>()).add(c));
        List<Side> out = new ArrayList<>();
        towns.forEach((id, l) -> out.add(new Side(id, List.copyOf(l), List.copyOf(held.getOrDefault(id, List.of())))));
        return out;
    }

    /** One side, by the id that names it. */
    public static Optional<Side> of(MinecraftServer server, UUID side) {
        Town first = TownSavedData.get(server).get(side).orElse(null);
        if (first == null || !id(server, side).equals(side)) return Optional.empty();
        List<Town> towns = new ArrayList<>(List.of(first));
        Diplomacy.allies(server, side).stream().filter(t -> id(server, t.id()).equals(side)).sorted(Comparator.comparing(Town::id)).forEach(towns::add);
        List<RivalCity> held = new ArrayList<>();
        for (RivalCity c : RivalCityData.get(server).places())
            if (RivalCityData.get(server).onMap(c) && RivalActs.holder(server, c.id()).filter(t -> towns.stream().anyMatch(x -> x.id().equals(t.id()))).isPresent()) held.add(c);
        return Optional.of(new Side(side, List.copyOf(towns), List.copyOf(held)));
    }

    public static boolean is(MinecraftServer server, UUID side) {
        return TownSavedData.get(server).get(side).isPresent();
    }

    /** As a dawn sees it: 2 of land for each town and its cities' worth, everyone who would stand guard in them, and their parties in the field. */
    static Wars.Realm realm(MinecraftServer server, Side s) {
        long day = WorldClock.day(server);
        double land = 0, strength = 0;
        int troops = 0;
        for (Town t : s.towns()) {
            land += WarRules.TOWN;
            Garrisons.Garrison g = Garrisons.of(server, t.id());
            int guards = Garrisons.guards(server, t.id()), posted = g.roster().fit(Garrisons.day(server, t.id()));
            strength += g.roster().strength(Garrisons.day(server, t.id())) + Math.max(0, guards - posted) * Squad.Rank.GUARD.strength();
            troops += guards;
        }
        // Their troops in the field, with players and captains, count whole.
        Set<UUID> ours = new java.util.HashSet<>();
        s.towns().forEach(t -> ours.add(t.id()));
        double field = 0;
        for (dev.primordia.core.civ.war.Party p : Armies.all(server)) {
            if (!ours.contains(p.town())) continue;
            field += p.roster().strength(Garrisons.day(server, p.town()));
            troops += p.roster().fit(Garrisons.day(server, p.town()));
        }
        for (RivalCity c : s.held()) {
            land += c.castle() ? WarRules.city(c.level()) / 2 : WarRules.city(c.level()); // a castle is half a city, as for a realm
            var home = HeldCities.roster(server, c, RivalActs.holder(server, c.id()).map(Town::id).orElse(s.id()));
            strength += home.strength(day);
            troops += home.fit(day);
        }
        return new Wars.Realm(s.id(), land, strength + field, strength, troops, s.towns().size() + s.held().size(), 0, 0);
    }

    /** What stands guard in a town itself: its garrison, and the guards it has beyond those posted. */
    public static double guard(MinecraftServer server, Town t) {
        Garrisons.Garrison g = Garrisons.of(server, t.id());
        int guards = Garrisons.guards(server, t.id()), posted = g.roster().fit(Garrisons.day(server, t.id()));
        return g.roster().strength(Garrisons.day(server, t.id())) + Math.max(0, guards - posted) * Squad.Rank.GUARD.strength();
    }

    // ---- who is there -----------------------------------------------------------------------------------------------

    public static boolean on(MinecraftServer server, Side s) {
        boolean on = !GONE.get().contains(s.id()) && s.towns().stream().anyMatch(t -> RivalMinds.on(server, t));
        if (on) SEEN.get().put(s.id(), WorldClock.now(server));
        return on;
    }

    /** Called now and then, so that nobody who was there goes unnoticed. */
    static void seen(MinecraftServer server) {
        if (!enabled() || RealmWars.state(server).wars().isEmpty()) return;
        for (Side s : all(server)) on(server, s);
    }

    /** Ticks since anyone of a side was there: 0 while one is. */
    private static long away(MinecraftServer server, Side s) {
        return on(server, s) ? 0 : Math.max(0, WorldClock.now(server) - SEEN.get().getOrDefault(s.id(), Long.MIN_VALUE / 2));
    }

    /**
     * Whether a war stands still: one side of it is players who have all been away for 10 minutes. Not in the day after they declared
     * it themselves. Nothing of that war moves then on either side.
     */
    public static boolean still(MinecraftServer server, Wars.War w) {
        UUID town = is(server, w.a()) ? w.a() : is(server, w.b()) ? w.b() : null;
        if (town == null) return false;
        Side s = of(server, town).orElse(null);
        if (s == null) return true;
        if (s.towns().stream().allMatch(t -> ConquestTowns.gone(server, t.id()))) return false; // it stopped playing: its conquests are open to everybody
        long declared = note(server, w.a(), w.b()).map(Note::declared).filter(d -> d >= 0).map(d -> WorldClock.now(server) - d).orElse(-1L);
        return TownWarRules.still(away(server, s), declared);
    }

    /** Whether a city leaves a town and the cities it holds alone: rivals raid players only in a war that goes on. */
    public static boolean barred(MinecraftServer server, RivalCity c, Town t) {
        return enabled() && !RealmWars.atWar(server, c.id(), t.id());
    }

    /**
     * Whether a side may declare war on players now: one of them is there, they have met, every town of theirs has stood 3 days,
     * and not all of them are spared by being Peaceful and blameless, under a treaty or having paid.
     */
    static boolean open(MinecraftServer server, RivalCity seat, Side s) {
        if (!enabled() || !TownRaids.forTestsSummon && (!PrimordiaConfig.get(PrimordiaConfig.RAIDS) || !PrimordiaConfig.hostileAllowed(server))) return false;
        long day = WorldClock.day(server);
        boolean met = s.towns().stream().anyMatch(t -> RivalCityData.get(server).atlas(t.id()).contains(seat.id()));
        long stood = s.towns().stream().mapToLong(t -> day - t.foundedDay()).min().orElse(0);
        // Protection is for towns that all keep the peace: one spared ally shields nobody else.
        boolean spared = s.towns().stream().allMatch(t -> RivalMinds.spared(server, seat, t) || Dealings.truce(server, seat.id(), t.id()));
        return met && TownWarRules.open(on(server, s), stood, spared);
    }

    /** Whether a ruler is on good terms with every town of a side: they go to war with none of them for an ally. */
    static boolean friends(MinecraftServer server, RivalCity seat, Side s) {
        return s.towns().stream().allMatch(t -> RivalCities.relation(server, seat, t) >= dev.primordia.core.social.Reputation.Band.FRIENDLY.floor());
    }

    /** How far under 0 a ruler thinks of the players' towns, with what being its nemesis adds. */
    static double dislike(MinecraftServer server, RivalCity seat, Side s) {
        double worst = s.towns().stream().mapToDouble(t -> -RivalCities.relation(server, seat, t)).max().orElse(0);
        boolean nemesis = RivalMinds.nemesis(server, seat.id()).filter(n -> s.towns().stream().anyMatch(t -> t.id().equals(n))).isPresent();
        return Math.min(100, Math.max(0, worst) + (nemesis ? TownWarRules.NEMESIS : 0));
    }

    // ---- what is remembered -----------------------------------------------------------------------------------------

    static Optional<Note> note(MinecraftServer server, UUID a, UUID b) {
        return Data.get(server).get().stream().filter(n -> n.of(a, b)).findFirst();
    }

    private static void note(MinecraftServer server, UUID town, UUID other, java.util.function.UnaryOperator<Note> f) {
        Data.get(server).update(l -> {
            List<Note> next = new ArrayList<>(l);
            Note was = next.stream().filter(n -> n.of(town, other)).findFirst().orElse(new Note(town, other, -1, -1, -1));
            next.removeIf(n -> n.of(town, other));
            next.add(f.apply(was));
            return List.copyOf(next);
        });
    }

    private static void forget(MinecraftServer server, UUID a, UUID b) {
        Data.get(server).update(l -> l.stream().anyMatch(n -> n.of(a, b)) ? l.stream().filter(n -> !n.of(a, b)).toList() : l);
    }

    private static void tell(MinecraftServer server, Side s, Component msg) {
        for (Town t : s.towns()) RivalActs.tell(server, t, msg);
    }

    private static boolean leaderOn(MinecraftServer server, Side s) {
        return s.towns().stream().anyMatch(t -> server.getPlayerList().getPlayer(t.leader()) != null);
    }

    // ---- what a dawn brings -----------------------------------------------------------------------------------------

    /** A rival declared war on players, with why, or offers them peace. */
    static void event(MinecraftServer server, Wars.Event e, TownWarRules.Reason why) {
        Side s = of(server, e.with()).orElse(null);
        if (s == null) return;
        String by = RealmWars.name(server, e.by());
        if (e.kind() == Wars.Event.Kind.WAR) {
            tell(server, s, Notify.text("civ.town_war.declared." + why.name().toLowerCase(java.util.Locale.ROOT), by, s.towns().get(0).name()).withStyle(ChatFormatting.RED));
        } else if (e.kind() == Wars.Event.Kind.OFFER && note(server, e.by(), e.with()).map(Note::offered).orElse(-1L) < 0) {
            note(server, e.with(), e.by(), n -> new Note(n.town(), n.other(), n.declared(), WorldClock.day(server), n.refused()));
            tell(server, s, Notify.text("civ.town_war.offer", by).withStyle(ChatFormatting.GREEN));
        }
    }

    /** A dawn: an offer of peace the leader could have answered since the last one lapses, and wars that are over are forgotten. */
    static void newDay(MinecraftServer server) {
        long day = WorldClock.day(server);
        Wars.State state = RealmWars.state(server);
        for (Note n : Data.get(server).get()) {
            Optional<Wars.War> w = state.war(n.town(), n.other());
            Side s = of(server, n.town()).orElse(null);
            if (w.isEmpty() || s == null) forget(server, n.town(), n.other());
            else if (n.offered() >= 0 && n.offered() < day && leaderOn(server, s) && !still(server, w.get())) {
                note(server, n.town(), n.other(), x -> new Note(x.town(), x.other(), x.declared(), -1, x.refused()));
                tell(server, s, Notify.text("civ.town_war.lapsed", RealmWars.name(server, n.other())));
            }
        }
    }

    // ---- what a leader does at a chief's ----------------------------------------------------------------------------

    /** The war between a town's side and a city's, declared or going. */
    public static Optional<Wars.War> war(MinecraftServer server, RivalCity c, Town t) {
        return RealmWars.state(server).war(RealmWars.side(server, c.id()), id(server, t.id()));
    }

    /** Why this player can't declare war on a city's side now, or empty. */
    public static Optional<Component> declareRefusal(ServerPlayer p, RivalCity c, Town t) {
        MinecraftServer server = p.server;
        UUID us = id(server, t.id()), them = RealmWars.side(server, c.id());
        if (!t.leader().equals(p.getUUID())) return Optional.of(Notify.text("civ.town_war.leader", t.name()));
        return bound(server, c, t);
    }

    /** What the town has agreed that forbids a war with a city's side now: a truce or a treaty. */
    private static Optional<Component> bound(MinecraftServer server, RivalCity c, Town t) {
        UUID us = id(server, t.id()), them = RealmWars.side(server, c.id());
        Optional<Component> no = ConquestTowns.refusal(server, t.id(), c.id());
        if (no.isPresent()) return no;
        Optional<Component> sworn = sworn(server, t);
        if (sworn.isPresent()) return sworn;
        if (RealmWars.state(server).truce(us, them, WorldClock.day(server))) return Optional.of(Notify.text("civ.town_war.truce", RealmWars.name(server, them)));
        RivalCity seat = RivalCityData.get(server).get(Civilizations.seat(server, c.id())).orElse(c);
        if (of(server, us).map(s -> s.towns().stream().anyMatch(x -> Dealings.treaty(server, seat.id(), x.id()) || Dealings.treaty(server, c.id(), x.id()))).orElse(false))
            return Optional.of(Notify.text("civ.town_war.treaty", RealmWars.name(server, them)));
        return Optional.empty();
    }

    /** What a town in a ruler's service is told when it would decide a war or a peace for itself, or empty if it serves nobody. */
    public static Optional<Component> sworn(MinecraftServer server, Town t) {
        return Oaths.ruler(server, t.id()).map(r -> Notify.text("civ.oath.ruler_decides", t.name(), r));
    }

    /** Whether a leader can be offered war with a city's side at all: it acts for itself, and they are not at war. */
    public static boolean mayDeclare(MinecraftServer server, RivalCity c, Town t) {
        return enabled() && RivalActs.free(server, c.id()) && c.placed() && war(server, c, t).isEmpty();
    }

    /** The town's leader declares war on a city's side. It begins at once, and goes on for a day whether they stay or not. */
    public static boolean declare(ServerPlayer p, RivalCity c, Town t) {
        MinecraftServer server = p.server;
        return mayDeclare(server, c, t) && declareRefusal(p, c, t).isEmpty() && begin(server, c, t);
    }

    /**
     * A member is about to besiege or raid a city. Against a side the town is at peace with that is a war ({@code docs/town-wars.md}):
     * only the leader or the Marshal begins one, never under a truce, and they are asked twice. Returns whether they may go ahead;
     * if not, they have been told why.
     */
    public static boolean attack(ServerPlayer p, RivalCity c, Town t) {
        return attack(p, c, t, true);
    }

    /** The same; {@code ask} false for one who was asked already, or a test: then it is war at once. */
    public static boolean attack(ServerPlayer p, RivalCity c, Town t, boolean ask) {
        MinecraftServer server = p.server;
        if (!mayDeclare(server, c, t)) return true; // at war already, or no side of its own
        UUID them = RealmWars.side(server, c.id());
        Optional<Component> sworn = sworn(server, t);
        if (sworn.isPresent()) {
            Notify.bar(p, sworn.get().copy().withStyle(ChatFormatting.RED));
            return false;
        }
        if (RealmWars.state(server).truce(id(server, t.id()), them, WorldClock.day(server))) {
            Notify.bar(p, Notify.text("civ.town_war.truce", RealmWars.name(server, them)).withStyle(ChatFormatting.RED));
            return false;
        }
        if (ask && !dev.primordia.neoforge.civ.Roles.check(p, t, dev.primordia.core.civ.TownRoles.Act.START_WAR)) return false;
        if (ask && !dev.primordia.neoforge.civ.Roles.sure(p, "war:" + them, sure(server, c, them, t))) return false;
        begin(server, c, t);
        return true;
    }

    private static Component sure(MinecraftServer server, RivalCity c, UUID them, Town t) {
        Component first = Notify.text("civ.town_war.sure", RealmWars.name(server, them), t.name());
        return dev.primordia.neoforge.civ.rival.TownNames.said(first, RealmPacts.warns(server, c.id()));
    }

    /** A town took in a city that threw its ruler out: it has declared war on them, unless it is at war with them already. */
    public static void takesOn(MinecraftServer server, RivalCity ruler, Town t) {
        if (mayDeclare(server, ruler, t)) begin(server, ruler, t);
    }

    private static boolean begin(MinecraftServer server, RivalCity c, Town t) {
        UUID us = id(server, t.id()), them = RealmWars.side(server, c.id());
        if (!RealmWars.begin(server, us, them, WorldClock.day(server))) return false;
        note(server, us, them, n -> new Note(us, them, WorldClock.now(server), -1, -1));
        of(server, us).ifPresent(s -> tell(server, s, Notify.text("civ.town_war.you_declared", t.name(), RealmWars.name(server, them)).withStyle(ChatFormatting.RED)));
        RealmWars.attackedBy(server, us, them);
        return true;
    }

    /** Whether a city's side has offered this town's side peace, and waits for its leader. */
    public static boolean offered(MinecraftServer server, RivalCity c, Town t) {
        return war(server, c, t).isPresent() && note(server, RealmWars.side(server, c.id()), id(server, t.id())).map(Note::offered).orElse(-1L) >= 0;
    }

    /** The leader takes the peace offered, or turns it down. */
    public static boolean answer(ServerPlayer p, RivalCity c, Town t, boolean yes) {
        MinecraftServer server = p.server;
        if (!t.leader().equals(p.getUUID()) || !offered(server, c, t) || sworn(server, t).isPresent()) return false;
        UUID us = id(server, t.id()), them = RealmWars.side(server, c.id());
        if (yes) {
            // A side that asks while it is behind pays for its peace, out of its markets.
            WarPayments.begin(server, them, t.id(), WarPayments.owes(server, them, us));
            RealmWars.peace(server, them, us);
        } else {
            note(server, us, them, n -> new Note(n.town(), n.other(), n.declared(), -1, n.refused()));
            of(server, us).ifPresent(s -> tell(server, s, Notify.text("civ.town_war.turned_down", t.name(), RealmWars.name(server, them))));
        }
        return true;
    }

    /** Why the leader can't ask a city's side for peace now, or empty. */
    public static Optional<Component> askRefusal(ServerPlayer p, RivalCity c, Town t) {
        MinecraftServer server = p.server;
        if (!t.leader().equals(p.getUUID())) return Optional.of(Notify.text("civ.town_war.leader", t.name()));
        Optional<Component> sworn = sworn(server, t);
        if (sworn.isPresent()) return sworn;
        long refused = note(server, RealmWars.side(server, c.id()), id(server, t.id())).map(Note::refused).orElse(-1L);
        if (!TownWarRules.mayAsk(WorldClock.day(server), refused))
            return Optional.of(Notify.text("civ.town_war.asked", RealmWars.name(server, RealmWars.side(server, c.id())), refused + TownWarRules.ASK_AGAIN - WorldClock.day(server)));
        long sits = RealmWars.sits(server, c, id(server, t.id()));
        if (sits > 0) return Optional.of(Notify.text(sits == 1 ? "civ.town_war.sits_one" : "civ.town_war.sits", RealmWars.name(server, RealmWars.side(server, c.id())), sits));
        return Optional.empty();
    }

    /** The leader asks for peace. Returns whether it was granted; if not, they may not ask again for 2 dawns. Empty if they couldn't ask. */
    public static Optional<Boolean> ask(ServerPlayer p, RivalCity c, Town t) {
        MinecraftServer server = p.server;
        if (war(server, c, t).isEmpty() || askRefusal(p, c, t).isPresent()) return Optional.empty();
        UUID us = id(server, t.id()), them = RealmWars.side(server, c.id());
        boolean yes = RealmWars.grants(server, us, them);
        if (yes) RealmWars.peace(server, us, them);
        else note(server, us, them, n -> new Note(n.town(), n.other(), n.declared(), n.offered(), WorldClock.day(server)));
        return Optional.of(yes);
    }

    /**
     * What a day of peace would cost this town, when the city's side would not give it for nothing: the town is behind in the war.
     * 0 if no peace is for sale, because the side would grant it anyway or the town is not behind.
     */
    public static int price(MinecraftServer server, RivalCity c, Town t) {
        if (war(server, c, t).isEmpty() || offered(server, c, t) || sworn(server, t).isPresent()) return 0;
        UUID us = id(server, t.id()), them = RealmWars.side(server, c.id());
        return RealmWars.grants(server, us, them) ? 0 : WarPayments.owes(server, t, them);
    }

    /** The leader buys the peace: the town pays the sum named at every dawn played, for {@link dev.primordia.core.civ.rival.WarPayRules#DAYS} of them. */
    public static boolean buy(ServerPlayer p, RivalCity c, Town t, int daily) {
        MinecraftServer server = p.server;
        // Only at the sum the leader was shown: one that has moved since is asked again.
        if (!t.leader().equals(p.getUUID()) || daily <= 0 || price(server, c, t) != daily) return false;
        UUID us = id(server, t.id()), them = RealmWars.side(server, c.id());
        WarPayments.begin(server, t.id(), them, daily);
        RealmWars.peace(server, us, them);
        of(server, us).ifPresent(s -> tell(server, s, Notify.text("civ.war_pay.agreed", t.name(), dev.primordia.neoforge.money.Money.text(daily), RealmWars.name(server, them), dev.primordia.core.civ.rival.WarPayRules.DAYS)));
        return true;
    }

    // ---- for tests and the Test menu --------------------------------------------------------------------------------

    private static Optional<RivalCity> nearest(ServerPlayer p) {
        String dim = p.level().dimension().location().toString();
        return RivalCityData.get(p.server).all().stream().filter(c -> c.placed() && c.dim().equals(dim) && RivalActs.free(p.server, c.id()))
                .min(Comparator.comparingDouble(c -> c.distanceTo((int) p.getX(), (int) p.getZ())));
    }

    /** The Test menu: the nearest city's side declares war on this player's town, as a dawn would, or offers it peace in the war they have. */
    public static Optional<String> forTestsNear(ServerPlayer p, boolean offer) {
        MinecraftServer server = p.server;
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        RivalCity c = nearest(p).orElse(null);
        if (t == null || c == null) return Optional.empty();
        UUID us = id(server, t.id()), them = RealmWars.side(server, c.id());
        if (offer) {
            if (RealmWars.state(server).war(us, them).isEmpty()) return Optional.empty();
            note(server, us, them, n -> new Note(n.town(), n.other(), n.declared(), -1, n.refused()));
            event(server, new Wars.Event(Wars.Event.Kind.OFFER, them, us), TownWarRules.Reason.LAND);
            return Optional.of(RealmWars.name(server, them) + " offers " + t.name() + " peace");
        }
        if (!RealmWars.begin(server, them, us, WorldClock.day(server) + TownWarRules.WARNING)) return Optional.empty();
        event(server, new Wars.Event(Wars.Event.Kind.WAR, them, us), TownWarRules.Reason.LAND);
        return Optional.of(RealmWars.name(server, them) + " has declared war on " + t.name());
    }

    /** As if nobody of this town's side had been there for so many ticks, or somebody is there now (0). */
    public static void forTestsAway(MinecraftServer server, UUID town, long ticks) {
        if (ticks > 0) GONE.get().add(id(server, town));
        else GONE.get().remove(id(server, town));
        SEEN.get().put(id(server, town), WorldClock.now(server) - ticks);
    }

    public static void forTestsNote(MinecraftServer server, UUID town, UUID other, long declared, long offered, long refused) {
        note(server, town, other, n -> new Note(town, other, declared, offered, refused));
    }

    public static Optional<Note> forTestsNoteOf(MinecraftServer server, UUID town, UUID other) {
        return note(server, town, other);
    }

    public static void forTestsForget(MinecraftServer server, Set<UUID> sides) {
        Data.get(server).update(l -> l.stream().filter(n -> !sides.contains(n.town()) && !sides.contains(n.other())).toList());
        sides.forEach(SEEN.get()::remove);
        sides.forEach(GONE.get()::remove);
    }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        List<Note> l = Data.get(server).get();
        return Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, l).result().flatMap(t -> Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, t).result()).filter(l::equals).isPresent();
    }
}
