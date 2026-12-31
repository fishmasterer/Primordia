package dev.primordia.neoforge.civ.rival;

import dev.primordia.api.event.CityEvent;
import dev.primordia.api.event.RivalEvent;
import dev.primordia.neoforge.civ.rival.RivalMoves.Done;
import dev.primordia.core.civ.CivDifficulty;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownEffects;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.rival.AimTuning;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityRace;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.MoveRules;
import dev.primordia.core.civ.rival.RivalAims;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalMove;
import dev.primordia.core.civ.rival.RivalMove.Stage;
import dev.primordia.core.civ.rival.WayIn;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.Moods;
import dev.primordia.neoforge.civ.SellBack;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.act.GrandActs;
import dev.primordia.neoforge.civ.war.Defences;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.TownRaids;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.common.NeoForge;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What rival nations mean to do to a player's side ({@link MoveRules}): each move is chosen days before it lands, told a day before, and
 * followed until it is over. {@link RivalActs.Data} saves them. Nothing here changes a city: a move is carried out by {@link Carry}.
 */
public final class RivalPlans {
    private RivalPlans() {}

    /** How many days a ruler waits at the Hall to be spoken to. */
    public static final int STAYS = 3;

    /** Days after which a party on the road that nothing was heard of is given up. */
    private static final int LOST = 3;

    /** Carries out a move ({@link RivalMoves#act}). */
    public interface Carry {
        Done out(MinecraftServer server, RivalMove move, int size, boolean storm);
    }

    private static final Carry ACT = (server, m, size, storm) -> RivalMoves.act(server, m.from(), m.target(), new RivalMoves.Move(m.way(), size, storm));

    static void register() {
        NeoForge.EVENT_BUS.addListener((CityEvent.RivalMove e) -> Book.bar(e.bar).ifPresent(b -> arrived(e.getServer(), e.from, e.getTown(), e.getCity(), b, e.landed)));
    }

    /** A dawn: every town's. */
    static void newDay(MinecraftServer server) {
        for (Town t : List.copyOf(TownSavedData.get(server).all())) newDay(server, t, new Ready(true, true), ACT);
    }

    /** What a town has been told so far of its introductions. They open one at a time, so the ones here wait for the others. */
    public record Ready(boolean governed, boolean met) {
        /** Neither yet. */
        public static final Ready NO = new Ready(false, false);
    }

    enum State { WAITING, ROAD, DONE }

    /** One move and how far it is. {@code settled} is the most points it has had there, {@code stage} the last one told. */
    static final class Plan {
        RivalMove move;
        final boolean storm;
        State state = State.WAITING;
        int settled;
        @Nullable
        Stage stage;

        Plan(RivalMove move, boolean storm) {
            this.move = move;
            this.storm = storm;
        }
    }

    /** A nation at a city. */
    private record At(UUID nation, UUID city) {}

    /** The ruler who comes to a town after its first city is won: which city that was, and which way they speak of. {@code day} is when they came, or when they were spoken to. */
    private record Came(UUID ruler, UUID city, Bar way, long day, boolean over) {}

    /** The first move a town ever sees against a city it holds. */
    private record First(@Nullable UUID move, UUID city, UUID from, Bar way, boolean over) {}

    /** All about one town. Days are its own online days. */
    static final class Side {
        /** The day the next move lands, or -1. */
        long next = -1;
        final List<Plan> plans = new ArrayList<>();
        /** Where a nation was turned back, and for how many rounds of moves it leaves that place alone. */
        final Map<At, Integer> skips = new HashMap<>();
        /** Where a nation has won a raid, so that it storms next. */
        final Set<At> raided = new HashSet<>();
        /** Which ways the first town has seen while it was alone: each comes once. */
        final Set<Bar> alone = EnumSet.noneOf(Bar.class);
        @Nullable
        Came came;
        @Nullable
        First first;
        /** It held cities before there were these introductions. */
        boolean knows;
    }

    // ---- saving ---------------------------------------------------------------------------------------------------

    /** Every town's side, in {@link RivalActs.Data}. */
    static final class Book {
        final Map<UUID, Side> sides = new HashMap<>();
        /** The world is from before moves were chosen ahead: a town that holds a city by now needs no introduction to them. */
        boolean old;

        Side of(UUID town) {
            return sides.computeIfAbsent(town, k -> new Side());
        }

        void forget(UUID city) {
            for (Side s : sides.values()) {
                s.plans.removeIf(p -> p.move.from().equals(city) || p.move.target().equals(city));
                s.skips.keySet().removeIf(a -> a.city().equals(city) || a.nation().equals(city));
                s.raided.removeIf(a -> a.city().equals(city) || a.nation().equals(city));
            }
        }

        CompoundTag save() {
            CompoundTag towns = new CompoundTag();
            sides.forEach((id, s) -> {
                CompoundTag t = new CompoundTag();
                t.putLong("Next", s.next);
                t.putBoolean("Knows", s.knows);
                ListTag moves = new ListTag(), skips = new ListTag(), raided = new ListTag();
                for (Plan p : s.plans) {
                    CompoundTag m = new CompoundTag();
                    m.putUUID("Id", p.move.id());
                    m.putUUID("From", p.move.from());
                    m.putUUID("Target", p.move.target());
                    m.putString("Way", p.move.way().name());
                    m.putLong("Chosen", p.move.chosen());
                    m.putLong("Lands", p.move.lands());
                    m.putBoolean("Storm", p.storm);
                    m.putBoolean("Done", p.state == State.DONE); // a party on the road is lost with the world it walked in: it sets out again
                    m.putInt("Settled", p.settled);
                    if (p.stage != null) m.putString("Stage", p.stage.name());
                    moves.add(m);
                }
                s.skips.forEach((a, n) -> {
                    CompoundTag k = at(a);
                    k.putInt("Left", n);
                    skips.add(k);
                });
                s.raided.forEach(a -> raided.add(at(a)));
                t.put("Moves", moves);
                t.put("Skips", skips);
                t.put("Raided", raided);
                CompoundTag alone = new CompoundTag();
                s.alone.forEach(b -> alone.putBoolean(b.name(), true));
                t.put("Alone", alone);
                if (s.came != null) {
                    CompoundTag c = new CompoundTag();
                    c.putUUID("Ruler", s.came.ruler());
                    c.putUUID("City", s.came.city());
                    c.putString("Way", s.came.way().name());
                    c.putLong("Day", s.came.day());
                    c.putBoolean("Over", s.came.over());
                    t.put("Came", c);
                }
                if (s.first != null) {
                    CompoundTag f = new CompoundTag();
                    if (s.first.move() != null) f.putUUID("Move", s.first.move());
                    f.putUUID("City", s.first.city());
                    f.putUUID("From", s.first.from());
                    f.putString("Way", s.first.way().name());
                    f.putBoolean("Over", s.first.over());
                    t.put("First", f);
                }
                towns.put(id.toString(), t);
            });
            CompoundTag out = new CompoundTag();
            out.putBoolean("Old", old);
            out.put("Towns", towns);
            return out;
        }

        static Book load(CompoundTag in) {
            Book b = new Book();
            b.old = in.getBoolean("Old");
            CompoundTag towns = in.getCompound("Towns");
            for (String id : towns.getAllKeys()) {
                CompoundTag t = towns.getCompound(id);
                UUID town = UUID.fromString(id);
                Side s = b.of(town);
                s.next = t.getLong("Next");
                s.knows = t.getBoolean("Knows");
                for (Tag x : t.getList("Moves", Tag.TAG_COMPOUND)) {
                    CompoundTag m = (CompoundTag) x;
                    Optional<Bar> way = bar(m.getString("Way"));
                    if (way.isEmpty()) continue;
                    Plan p = new Plan(new RivalMove(m.getUUID("Id"), m.getUUID("From"), town, m.getUUID("Target"), way.get(), m.getLong("Chosen"), m.getLong("Lands")), m.getBoolean("Storm"));
                    p.state = m.getBoolean("Done") ? State.DONE : State.WAITING;
                    p.settled = m.getInt("Settled");
                    for (Stage g : Stage.values()) if (g.name().equals(m.getString("Stage"))) p.stage = g;
                    if (p.state == State.WAITING && p.stage == Stage.ROAD) p.stage = Stage.CHOSEN; // it sets out again
                    s.plans.add(p);
                }
                for (Tag x : t.getList("Skips", Tag.TAG_COMPOUND)) s.skips.put(at((CompoundTag) x), ((CompoundTag) x).getInt("Left"));
                for (Tag x : t.getList("Raided", Tag.TAG_COMPOUND)) s.raided.add(at((CompoundTag) x));
                for (String w : t.getCompound("Alone").getAllKeys()) bar(w).ifPresent(s.alone::add);
                CompoundTag c = t.getCompound("Came"), f = t.getCompound("First");
                if (!c.isEmpty()) bar(c.getString("Way")).ifPresent(w -> s.came = new Came(c.getUUID("Ruler"), c.getUUID("City"), w, c.getLong("Day"), c.getBoolean("Over")));
                if (!f.isEmpty()) bar(f.getString("Way")).ifPresent(w -> s.first = new First(f.hasUUID("Move") ? f.getUUID("Move") : null, f.getUUID("City"), f.getUUID("From"), w, f.getBoolean("Over")));
            }
            return b;
        }

        private static CompoundTag at(At a) {
            CompoundTag k = new CompoundTag();
            k.putUUID("Nation", a.nation());
            k.putUUID("City", a.city());
            return k;
        }

        private static At at(CompoundTag k) {
            return new At(k.getUUID("Nation"), k.getUUID("City"));
        }

        static Optional<Bar> bar(String name) {
            for (Bar b : Bar.values()) if (b.name().equals(name)) return Optional.of(b);
            return Optional.empty();
        }
    }

    private static Book book(MinecraftServer server) {
        RivalActs.Data data = RivalActs.Data.get(server);
        Book b = data.plans();
        if (b.old) {
            for (Town t : TownSavedData.get(server).all()) if (RivalCities.held(server, t) > 0) b.of(t.id()).knows = true;
            b.old = false;
            data.setDirty();
        }
        return b;
    }

    // ---- asking ---------------------------------------------------------------------------------------------------

    /**
     * A move under way, as anything that shows it asks for it.
     *
     * @param takeable whether the nation could have the place in the end: never a first town
     * @param days     dawns until it lands, 0 once it has
     * @param left     how much of what it had there at most the nation still has, 0 to 1
     */
    public record Under(UUID id, UUID nation, UUID from, UUID town, UUID target, Bar way, Stage stage, boolean takeable, int days, double left) {}

    /** Every move against a town's side, first the one that lands first. One at {@link Stage#EYES} isn't told to players. */
    public static List<Under> against(MinecraftServer server, UUID town) {
        Side s = book(server).sides.get(town);
        if (s == null) return List.of();
        long today = TownSavedData.get(server).onlineDays(town);
        return s.plans.stream().filter(p -> p.stage != null).sorted(Comparator.comparingLong(p -> p.move.lands())).map(p -> new Under(p.move.id(), Races.nation(server, p.move.from()), p.move.from(), town, p.move.target(), p.move.way(), p.stage,
                !p.move.firstTown(), p.state == State.WAITING ? (int) Math.max(0, p.move.lands() - today) : 0, left(server, p))).toList();
    }

    /** Every move for one city, or for a first town by the town's id. */
    public static List<Under> at(MinecraftServer server, UUID target) {
        List<Under> out = new ArrayList<>();
        for (UUID town : List.copyOf(book(server).sides.keySet())) against(server, town).stream().filter(u -> u.target().equals(target)).forEach(out::add);
        return out;
    }

    /** The cities that have announced a move on a town's side for its next dawn. */
    public static List<UUID> announced(MinecraftServer server, UUID town) {
        return against(server, town).stream().filter(u -> u.stage() == Stage.CHOSEN && u.days() <= 1).map(Under::from).distinct().toList();
    }

    /** The ruler who comes to a town after its first city is won. They come to its Hall, {@code dim} and {@code x} to {@code z}. */
    public record Visit(UUID rulerCity, String ruler, String nation, String dim, int x, int y, int z, UUID city, Bar way, boolean over) {}

    /** Empty until they come, and over for good once they have been spoken to. */
    public static Optional<Visit> visit(MinecraftServer server, UUID town) {
        Side s = book(server).sides.get(town);
        Town t = TownSavedData.get(server).get(town).orElse(null);
        if (s == null || s.came == null || t == null) return Optional.empty();
        RivalCity c = RivalCityData.get(server).get(s.came.ruler()).orElse(null);
        if (c == null) return Optional.empty();
        return Optional.of(new Visit(c.id(), Civilizations.chief(server, c), name(server, c.id()), t.hall().dim(), t.hall().x(), t.hall().y(), t.hall().z(), s.came.city(), s.came.way(), s.came.over()));
    }

    /** They have been spoken to. */
    public static void spoken(MinecraftServer server, UUID town) {
        Side s = book(server).sides.get(town);
        if (s == null || s.came == null || s.came.over()) return;
        s.came = new Came(s.came.ruler(), s.came.city(), s.came.way(), TownSavedData.get(server).onlineDays(town), true);
        RivalActs.Data.get(server).setDirty();
    }

    /** The first move on a city a town holds. {@code stage} is empty once it is over. */
    public record FirstMove(UUID city, String nation, Bar way, Optional<Stage> stage) {
        public boolean over() {
            return stage.isEmpty();
        }
    }

    public static Optional<FirstMove> firstMove(MinecraftServer server, UUID town) {
        Side s = book(server).sides.get(town);
        if (s == null || s.first == null) return Optional.empty();
        Optional<Stage> stage = s.first.over() ? Optional.empty() : s.plans.stream().filter(p -> p.move.id().equals(s.first.move())).findFirst().map(p -> p.stage);
        return Optional.of(new FirstMove(s.first.city(), name(server, s.first.from()), s.first.way(), stage));
    }

    /** Whether a town held cities before these introductions, so that it gets neither. */
    public static boolean knows(MinecraftServer server, UUID town) {
        Side s = book(server).sides.get(town);
        return s != null && s.knows;
    }

    private static String name(MinecraftServer server, UUID city) {
        return Races.name(server, Races.nation(server, city)).orElse("?");
    }

    // ---- a dawn ---------------------------------------------------------------------------------------------------

    /** A dawn of one town: what is due is carried out, the next move is chosen when it is time, and whoever listens hears what changed. */
    public static void newDay(MinecraftServer server, Town t, Ready ready, Carry carry) {
        if (!RivalMinds.enabled() || !RivalMinds.on(server, t)) return;
        Book book = book(server);
        book.sides.keySet().removeIf(id -> TownSavedData.get(server).get(id).isEmpty());
        Side s = book.of(t.id());
        long today = TownSavedData.get(server).onlineDays(t.id());
        int yours = 1 + RivalCities.held(server, t), earlier = TownEffects.raidWarningDusks(TownSavedData.get(server).buildings(t.id()));
        for (Plan p : List.copyOf(s.plans)) {
            if (p.state == State.ROAD && today >= p.move.lands() + LOST) end(server, s, p, Stage.DROPPED);
            boolean carts = p.state == State.DONE && p.move.way() == Bar.TRADE; // they run every day
            if (!s.plans.contains(p) || !stands(server, t, p) || p.state != State.WAITING && !carts || today < p.move.lands()) continue;
            if (GrandActs.calm(server, p.move.from())) { // a Dead Calm holds it up for a day
                if (!carts) p.move = new RivalMove(p.move.id(), p.move.from(), p.move.town(), p.move.target(), p.move.way(), p.move.chosen(), today + 1);
                continue;
            }
            Done r = carry.out(server, p.move, size(server, t, p.move.from(), p.move.way(), yours), p.storm);
            if (!s.plans.contains(p)) continue;
            // Carts that already run go on until they lead nobody or the way is shut; one that is still on the road is no matter.
            if (carts && (r != Done.COULD_NOT_GO || RivalCityData.get(server).get(p.move.from()).filter(c -> RivalCities.relation(server, c, t) < 0).isEmpty())) continue;
            went(server, s, p, r);
        }
        if (yours > 1 && !s.knows && !introduce(server, t, s, ready, today)) {
            restage(server, t, s, today, earlier);
            return;
        }
        if (yours > 1 || TownSavedData.get(server).buildings(t.id()).stream().anyMatch(b -> b.kind() == TownBuilding.WORKS && b.done())) choose(server, t, s, today, yours, earlier);
        restage(server, t, s, today, earlier);
    }

    /** A party that was on the road is there. */
    public static void arrived(MinecraftServer server, UUID from, UUID town, UUID target, Bar way, boolean landed) {
        Side s = book(server).sides.get(town);
        Town t = TownSavedData.get(server).get(town).orElse(null);
        if (s == null || t == null) return;
        for (Plan p : List.copyOf(s.plans))
            if (p.state == State.ROAD && p.move.from().equals(from) && p.move.target().equals(target) && p.move.way() == way) {
                went(server, s, p, landed ? Done.LANDED : Done.BEATEN);
                break;
            }
        look(server, t);
    }

    /** Looks again how far each move against a town is: after a push against one, or a city that changed hands. */
    public static void look(MinecraftServer server, Town t) {
        Side s = book(server).sides.get(t.id());
        if (s != null) restage(server, t, s, TownSavedData.get(server).onlineDays(t.id()), TownEffects.raidWarningDusks(TownSavedData.get(server).buildings(t.id())));
    }

    private static void went(MinecraftServer server, Side s, Plan p, Done r) {
        At at = new At(Races.nation(server, p.move.from()), p.move.target());
        switch (r) {
            case UNDER_WAY -> p.state = State.ROAD;
            case COULD_NOT_GO -> {
                if (p.move.firstTown()) s.alone.remove(p.move.way()); // it hasn't seen that yet
                end(server, s, p, Stage.DROPPED);
            }
            case BEATEN -> {
                s.raided.remove(at);
                end(server, s, p, Stage.BEATEN);
            }
            case LANDED -> {
                p.state = State.DONE;
                if (p.move.way() == Bar.FORCE) {
                    if (p.storm) s.raided.remove(at);
                    else s.raided.add(at);
                }
                // What it did there before goes on in this one.
                for (Plan o : List.copyOf(s.plans))
                    if (o != p && o.state == State.DONE && o.move.way() == p.move.way() && o.move.target().equals(p.move.target()) && Races.nation(server, o.move.from()).equals(at.nation())) end(server, s, o, Stage.DROPPED);
            }
        }
        RivalActs.Data.get(server).setDirty();
    }

    private static void end(MinecraftServer server, Side s, Plan p, Stage how) {
        s.plans.remove(p);
        UUID nation = Races.nation(server, p.move.from());
        if (how == Stage.BEATEN) s.skips.put(new At(nation, p.move.target()), MoveRules.SKIPS);
        if (s.first != null && p.move.id().equals(s.first.move())) s.first = new First(p.move.id(), s.first.city(), s.first.from(), s.first.way(), true);
        RivalActs.Data.get(server).setDirty();
        if (p.stage != null) NeoForge.EVENT_BUS.post(new RivalEvent.Moved(server, nation, p.move, p.stage, how, how == Stage.BEATEN ? 0 : left(server, p)));
    }

    private static void restage(MinecraftServer server, Town t, Side s, long today, int earlier) {
        for (Plan p : List.copyOf(s.plans)) {
            if (!s.plans.contains(p)) continue; // someone who heard of another ended it
            if (!stands(server, t, p)) {
                end(server, s, p, Stage.DROPPED);
                continue;
            }
            int points = points(server, p);
            if (p.state == State.DONE) p.settled = Math.max(p.settled, points);
            if (p.state == State.DONE && points == 0) {
                // Carts go on until they lead. Force fades by itself; a crowd that was won over is lost only to somebody else.
                if (p.settled > 0 && p.move.way() != Bar.FORCE) end(server, s, p, Stage.BEATEN);
                else if (p.move.way() != Bar.TRADE) end(server, s, p, Stage.DROPPED);
                if (!s.plans.contains(p)) continue;
            }
            Stage now = MoveRules.stage(p.move, today, earlier, p.state != State.WAITING, p.state == State.DONE && points > 0, points), was = p.stage;
            if (now == was) continue;
            p.stage = now;
            RivalActs.Data.get(server).setDirty();
            NeoForge.EVENT_BUS.post(new RivalEvent.Moved(server, Races.nation(server, p.move.from()), p.move, was, now, left(server, p)));
        }
        RivalActs.Data.get(server).setDirty();
    }

    /** Whether there is still somebody to make a move, and its target is still the town's. */
    private static boolean stands(MinecraftServer server, Town t, Plan p) {
        RivalCity c = RivalCityData.get(server).get(p.move.from()).orElse(null);
        return c != null && RivalActs.holder(server, c.id()).isEmpty() && !Dealings.truce(server, c.id(), t.id())
                && (p.move.firstTown() || RivalCityData.get(server).existing(p.move.target(), t.id()).filter(CityStanding::holds).isPresent());
    }

    /** How many points of 100 its nation leads by there, 0 if it doesn't lead. */
    private static int points(MinecraftServer server, Plan p) {
        UUID nation = Races.nation(server, p.move.from());
        return RivalCityData.get(server).race(p.move.target()).lead(p.move.way()).filter(l -> l.who().equals(nation)).map(CityRace.Lead::points).orElse(0);
    }

    private static double left(MinecraftServer server, Plan p) {
        return p.settled <= 0 ? 1 : Math.min(1, (double) points(server, p) / p.settled);
    }

    // ---- the introductions ----------------------------------------------------------------------------------------

    /**
     * After the first city: its nearest nation's ruler comes, and two dawns after they were spoken to their nation makes the first move on it.
     * Returns whether that is behind the town, so that moves are chosen as ever.
     */
    private static boolean introduce(MinecraftServer server, Town t, Side s, Ready ready, long today) {
        if (s.first != null) return s.first.over();
        if (s.came == null) {
            if (!ready.governed()) return false;
            RivalCity city = newest(server, t).orElse(null);
            if (city == null) return false;
            nations(server, t).values().stream().flatMap(List::stream).filter(c -> c.dim().equals(city.dim())).min(Comparator.comparingDouble((RivalCity c) -> RivalActs.distance(c, city)).thenComparing(RivalCity::id)).ifPresent(c -> {
                Map<Bar, Double> lean = lean(server, c);
                Bar way = MoveRules.way(lean, doors(server, t, c, city, 2), roll(server)).orElseGet(() -> MoveRules.way(RivalMinds.leaning(server, c).orElseThrow()));
                UUID ruler = Civilizations.seat(server, c.id());
                s.came = new Came(ruler, city.id(), way, today, false);
                RivalActs.Data.get(server).setDirty();
            });
            return false;
        }
        // Nobody has to talk to them: they go home after a while, which is an answer too.
        boolean left = !s.came.over() && today >= s.came.day() + STAYS;
        if (left) spoken(server, t.id());
        if (!s.came.over() || !ready.met() && !left && today < s.came.day() + STAYS) return false;
        Came came = s.came;
        // The nation may be gone, or the city lost, before it comes to that: then there is nothing to introduce.
        RivalCity city = RivalCityData.get(server).existing(came.city(), t.id()).filter(CityStanding::holds).flatMap(x -> RivalCityData.get(server).get(came.city())).orElse(null);
        List<RivalCity> nation = nations(server, t).getOrDefault(Races.nation(server, came.ruler()), List.of());
        if (city == null || nation.isEmpty()) {
            s.first = new First(null, came.city(), came.ruler(), came.way(), true);
            RivalActs.Data.get(server).setDirty();
            return true;
        }
        RivalCity from = nearest(nation, city.x(), city.z());
        Plan p = plan(server, s, from, t, city.id(), came.way(), today, Math.max(came.day() + 2, today + MoveRules.WARNING));
        s.first = new First(p.move.id(), city.id(), from.id(), came.way(), false);
        s.next = p.move.lands() + MoveRules.gap(SellBack.difficulty(server));
        return false;
    }

    // ---- choosing -------------------------------------------------------------------------------------------------

    /** Where a move could go, and how open it is to a nation by each way. */
    private record Goal(UUID id, int x, int z, Map<Bar, WayIn> doors) {}

    private static void choose(MinecraftServer server, Town t, Side s, long today, int yours, int earlier) {
        if (s.next < 0) s.next = today + MoveRules.warned(earlier) + 1;
        if (!MoveRules.choose(today, s.next, earlier)) return;
        Map<UUID, List<RivalCity>> nations = nations(server, t);
        List<RivalCity> targets = targets(server, t, yours);
        Set<UUID> movers = new HashSet<>(), goals = new HashSet<>();
        for (Plan p : s.plans) if (p.state != State.DONE || p.move.way() == Bar.TRADE) movers.add(Races.nation(server, p.move.from()));
        Set<Bar> ways = EnumSet.noneOf(Bar.class);
        if (yours == 1) {
            ways.add(Bar.TRADE);
            ways.addAll(s.alone);
        }
        long lands = Math.max(s.next, today + MoveRules.warned(earlier) + 1);
        int made = 0;
        for (UUID n : order(server, t, s, nations, yours)) {
            if (made >= MoveRules.atOnce(yours)) break;
            if (movers.contains(n)) continue;
            List<Goal> open = new ArrayList<>();
            Map<Bar, WayIn> best = new EnumMap<>(Bar.class);
            List<RivalCity> cities = nations.get(n);
            for (Goal g : yours == 1 ? List.of(goal(server, t, cities, null, yours)) : targets.stream().map(c -> goal(server, t, cities, c, yours)).toList()) {
                if (s.skips.containsKey(new At(n, g.id())) || goals.contains(g.id()) && yours < 6 || !inReach(server, nearest(cities, g.x(), g.z()), g)) continue;
                open.add(g);
                g.doors().forEach((b, w) -> { if (!ways.contains(b)) best.merge(b, w, (a, c) -> a.compareTo(c) <= 0 ? a : c); });
            }
            Bar way = MoveRules.way(lean(server, cities.get(0)), best, roll(server)).orElse(null);
            if (way == null) continue;
            Goal g = open.stream().min(Comparator.comparing((Goal o) -> o.doors().getOrDefault(way, WayIn.SHUT))).orElseThrow(); // the first of the most open: they are in the order they are aimed at
            RivalCity from = nearest(cities, g.x(), g.z());
            if (way == Bar.FORCE && stock(from) < RivalAims.needs(RivalActs.townStrength(server, t), yours)) continue; // Spore's money test
            plan(server, s, from, t, g.id(), way, today, lands);
            goals.add(g.id());
            ways.add(way);
            if (yours == 1) s.alone.add(way);
            made++;
        }
        if (made == 0) return; // looked for again the next dawn
        s.next = lands + MoveRules.gap(SellBack.difficulty(server));
        s.skips.replaceAll((a, left) -> left - 1);
        s.skips.values().removeIf(left -> left <= 0);
        RivalActs.Data.get(server).setDirty();
    }

    private static Plan plan(MinecraftServer server, Side s, RivalCity from, Town t, UUID target, Bar way, long today, long lands) {
        boolean storm = way == Bar.FORCE && s.raided.contains(new At(Races.nation(server, from.id()), target));
        Plan p = new Plan(new RivalMove(UUID.randomUUID(), from.id(), t.id(), target, way, today, lands), storm);
        s.plans.add(p);
        RivalActs.Data.get(server).setDirty();
        return p;
    }

    /** The cities that could move against a town now, by nation: the ones it knows that act for their side and aren't at peace with it. */
    private static Map<UUID, List<RivalCity>> nations(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        Map<UUID, List<RivalCity>> out = new LinkedHashMap<>();
        for (UUID id : data.atlas(t.id())) {
            RivalCity c = data.get(id).orElse(null);
            if (c == null || !data.onMap(c) || c.castle() || data.conquest(id) || data.outer(id) || data.isCharter(id) || FreeCities.is(server, id) || LowCities.is(server, id) || EarlyCities.asleep(server, id)
                    || RivalActs.holder(server, id).isPresent() || RivalMinds.leaning(server, seat(server, c)).isEmpty() || Sieges.shut(server, id) || GrandActs.staysIn(server, id)
                    || Dealings.truce(server, id, t.id())) continue;
            out.computeIfAbsent(Races.nation(server, id), k -> new ArrayList<>()).add(c);
        }
        return out;
    }

    private static RivalCity seat(MinecraftServer server, RivalCity c) {
        return RivalCityData.get(server).get(Civilizations.seat(server, c.id())).orElse(c);
    }

    private static Map<Bar, Double> lean(MinecraftServer server, RivalCity c) {
        RivalCity seat = seat(server, c);
        return RivalMinds.leaning(server, seat).map(l -> MoveRules.lean(l, RivalActs.size(server, seat.id()))).orElse(Map.of());
    }

    /** The nations, the one with the highest of Spore's scores first. Whoever is at it already goes on, and a friend comes last: friends buy you, enemies storm you. */
    private static List<UUID> order(MinecraftServer server, Town t, Side s, Map<UUID, List<RivalCity>> nations, int yours) {
        Map<UUID, Double> score = new HashMap<>();
        int springs = RivalMinds.springs(server, t);
        nations.forEach((n, cities) -> {
            RivalCity c = cities.get(0);
            double opinion = RivalAims.steps(RivalCities.relation(server, c, t));
            if (RivalMinds.nemesis(server, c.id()).filter(t.id()::equals).isPresent()) opinion += RivalMinds.leaning(server, seat(server, c)).map(RivalAims::nemesis).orElse(0.0);
            boolean again = s.raided.stream().anyMatch(a -> a.nation().equals(n)) || s.plans.stream().anyMatch(p -> p.state == State.DONE && Races.nation(server, p.move.from()).equals(n));
            score.put(n, RivalAims.score(new RivalAims.Side<>(t, opinion, 0, springs, yours, 0, 0, again)));
        });
        return score.keySet().stream().sorted(Comparator.comparingDouble((UUID n) -> -score.get(n)).thenComparing(n -> n)).toList();
    }

    /** What they aim at, first the one they would rather: the newest city, from 4 on any, from 6 the one with the fewest Defenders. */
    private static List<RivalCity> targets(MinecraftServer server, Town t, int yours) {
        List<RivalCity> held = held(server, t);
        if (held.isEmpty() || yours < 4) return held.stream().limit(1).toList();
        return yours < 6 ? held : List.of(held.stream().min(Comparator.comparingInt(c -> Defences.ofCity(server, c.id()))).orElseThrow());
    }

    /** The cities a town holds, the newest first. */
    private static List<RivalCity> held(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        List<CityStanding> all = new ArrayList<>();
        for (UUID id : data.atlas(t.id())) if (!data.isCharter(id)) data.existing(id, t.id()).filter(CityStanding::holds).ifPresent(all::add);
        all.sort(Comparator.comparingLong((CityStanding x) -> -x.held().orElseThrow().since()).thenComparing(CityStanding::city));
        return all.stream().map(x -> data.get(x.city())).flatMap(Optional::stream).toList();
    }

    private static Optional<RivalCity> newest(MinecraftServer server, Town t) {
        return held(server, t).stream().findFirst();
    }

    private static Goal goal(MinecraftServer server, Town t, List<RivalCity> nation, @Nullable RivalCity target, int yours) {
        int x = target == null ? t.hall().x() : target.x(), z = target == null ? t.hall().z() : target.z();
        return new Goal(target == null ? t.id() : target.id(), x, z, doors(server, t, nearest(nation, x, z), target, yours));
    }

    /** How open a town, or a city it holds, is to a nation. A town set Peaceful is attacked only for what it did; preachers and carts come to it as to any. */
    private static Map<Bar, WayIn> doors(MinecraftServer server, Town t, RivalCity from, @Nullable RivalCity target, int yours) {
        boolean raids = TownRaids.forTestsSummon || PrimordiaConfig.get(PrimordiaConfig.RAIDS) && PrimordiaConfig.hostileAllowed(server);
        Map<Bar, WayIn> out = new EnumMap<>(WaysIn.toRival(server, target == null ? t.id() : target.id(), from.id(), size(server, t, from.id(), Bar.FORCE, yours)));
        if (!raids || RivalMinds.spared(server, from, t)) out.put(Bar.FORCE, WayIn.SHUT);
        if (target == null) out.put(Bar.TRADE, WayIn.SHUT);
        return out;
    }

    /** What a nation sends by a way: strength, stage vehicles or the day's deliveries. */
    private static int size(MinecraftServer server, Town t, UUID from, Bar way, int yours) {
        CivDifficulty d = SellBack.difficulty(server);
        return switch (way) {
            case SWAY -> MoveRules.crews(yours);
            case TRADE -> MoveRules.deliveries(yours);
            case FORCE -> MoveRules.sends(yours, nations(server, t).getOrDefault(Races.nation(server, from), List.of()).stream().mapToInt(c -> Defences.ofCity(server, c.id())).sum(), d);
        };
    }

    private static boolean inReach(MinecraftServer server, RivalCity from, Goal g) {
        return Math.hypot(from.x() - g.x(), from.z() - g.z()) <= RivalCityData.get(server).rings().wide(AimTuning.now().reach());
    }

    private static RivalCity nearest(List<RivalCity> cities, int x, int z) {
        return cities.stream().min(Comparator.comparingDouble((RivalCity c) -> Math.hypot(c.x() - x, c.z() - z)).thenComparing(RivalCity::id)).orElseThrow();
    }

    private static long stock(RivalCity c) {
        long sum = 0;
        for (Resource r : Resource.values()) sum += c.amount(r);
        return sum;
    }

    private static double roll(MinecraftServer server) {
        return server.overworld().getRandom().nextDouble();
    }

    /** The town held cities before its introductions, as in an older world (tests). */
    public static void forTestsKnows(MinecraftServer server, UUID town) {
        book(server).of(town).knows = true;
    }
}
