package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownEffects;
import dev.primordia.core.civ.folk.Comfort;
import dev.primordia.core.civ.folk.Newcomers;
import dev.primordia.core.civ.folk.Skill;
import dev.primordia.core.civ.folk.Trade;
import dev.primordia.core.civ.mood.MoodState;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.work.Blueprint;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * A town fills with people by itself (docs/townsfolk.md): newcomers at each dawn, the Houses they live in, what their work
 * teaches them, and what the town's best buildings do. Rules: {@link Newcomers}, {@link Comfort}, {@link Trade}.
 */
public final class Arrivals {
    private Arrivals() {}

    static final int TICK = 100;
    /** Blocks a Workshop's builders put back at each look. */
    private static final int MENDS = 2;

    static void register() {
        WorldClock.every(TICK, server -> {
            for (Town t : TownSavedData.get(server).all()) tick(server, t);
        });
    }

    /** Looks after a town's people, and lets in those who are on their way. Returns how many came. Public for tests. */
    public static int tick(MinecraftServer server, Town t) {
        Optional<Tribe> tribe = TribeSavedData.get(server).get(t.id());
        if (tribe.isEmpty()) return 0;
        inherit(server, tribe.get());
        house(server, t);
        Townsfolk.tidy(server, tribe.get());
        mend(server, t);
        Townsfolk.update(server, t.id(), o -> o.withSize(Towns.size(server, t)));
        return moveIn(server, t);
    }

    /** What an older world's families leave each of their people; and that no more are bought, for whoever had it done every day. */
    private static void inherit(MinecraftServer server, Tribe tribe) {
        Townsfolk.Of o = Townsfolk.of(server, tribe.id());
        if (!o.lived().isEmpty()) {
            Map<UUID, Townsfolk.Person> people = new HashMap<>(o.people());
            for (TribeMember m : tribe.members()) {
                Townsfolk.Lived had = m.kin() ? o.lived().get(m.home()) : null;
                if (had != null) people.put(m.id(), new Townsfolk.Person(new Skill("", 0, had.job()), had.city()));
            }
            Townsfolk.update(server, tribe.id(), x -> x.withPeople(people).withoutLived());
        }
        if (!o.ordered()) return;
        Town t = TownSavedData.get(server).get(tribe.id()).orElseThrow();
        List<UUID> on = RivalCities.members(server, t).stream().filter(m -> server.getPlayerList().getPlayer(m) != null).toList();
        if (on.isEmpty()) return;
        Notify.eventAll(server, on, "town", "civ.folk.order_ended", t.name());
        Townsfolk.update(server, t.id(), Townsfolk.Of::told);
    }

    // ---- how many come -----------------------------------------------------------------------------------------------

    /** Places newcomers may take, those on their way counted as there. */
    public static int places(MinecraftServer server, Town t) {
        Tribe tribe = TribeSavedData.get(server).get(t.id()).orElse(null);
        if (tribe == null) return 0;
        int room = Newcomers.places(tribe.population(), tribe.cap(Tribes.maxMembers(server, t.id())), RivalRules.ROOM_PER_WIN * Rivals.wonCount(server, t.id()),
                houses(server, t), PrimordiaConfig.get(PrimordiaConfig.TOWN_NEWCOMERS_MOST));
        int free = Homes.of(server, t.id()).stream().mapToInt(Homes.House::free).sum();
        return Math.max(0, Math.min(room, free) - Townsfolk.of(server, t.id()).coming());
    }

    private static int houses(MinecraftServer server, Town t) {
        return TownEffects.extraCitizens(TownSavedData.get(server).buildings(t.id()));
    }

    /** Whether most of the town's Houses are comfortable. */
    static boolean comfortable(MinecraftServer server, UUID town) {
        return Comfort.most(TownSavedData.get(server).buildings(town), TownWards.of(server, town));
    }

    private static TownMood.Band mood(MinecraftServer server, Town t) {
        return Moods.enabled() ? Moods.of(server, t.id()).band() : TownMood.Band.CONTENT;
    }

    /** Why nobody comes to the town now; empty when they do. */
    public static Optional<Newcomers.Stop> stop(MinecraftServer server, Town t) {
        MoodState m = Moods.of(server, t.id());
        return Newcomers.stop(PrimordiaConfig.get(PrimordiaConfig.TOWN_NEWCOMERS), houses(server, t), places(server, t), TribeSavedData.get(server).get(t.id()).map(Tribe::food).orElse(0),
                mood(server, t), Newcomers.scared(m.timed().raidDay(), m.timed().raidBeaten(), TownSavedData.get(server).onlineDays(t.id())));
    }

    /** How many come at the next dawn if nothing changes. */
    public static int expected(MinecraftServer server, Town t) {
        return stop(server, t).isPresent() ? 0 : Newcomers.coming(places(server, t), mood(server, t), comfortable(server, t.id()));
    }

    /** The cities this town holds whose people have a body. */
    private static Stream<CityStanding> held(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        return data.atlas(t.id()).stream().map(c -> data.existing(c, t.id())).flatMap(Optional::stream).filter(CityStanding::holds);
    }

    /** The dawn of a town's new online day: who sets out for it, what everybody learnt, and what its best buildings earn. Public for tests. */
    public static void dawn(MinecraftServer server, Town t) {
        Tribe tribe = TribeSavedData.get(server).get(t.id()).orElse(null);
        if (tribe == null) return;
        int n = expected(server, t);
        List<UUID> cities = held(server, t).map(CityStanding::city).filter(c -> Townsfolk.body(server, c).isPresent()).sorted().toList();
        Random r = new Random(server.overworld().getRandom().nextLong());
        Map<Optional<UUID>, Integer> from = new HashMap<>();
        for (int i = 0; i < n; i++) {
            int city = Newcomers.from(r, cities.size());
            from.merge(city < 0 ? Optional.empty() : Optional.of(cities.get(city)), 1, Integer::sum);
        }
        from.forEach((city, count) -> expect(server, t, city, count));
        Map<UUID, Townsfolk.Person> people = new HashMap<>(Townsfolk.of(server, t.id()).people());
        for (TribeMember m : tribe.members()) {
            Townsfolk.Person p = people.getOrDefault(m.id(), Townsfolk.Person.NONE);
            Skill now = p.skill().day(m.role());
            if (now != p.skill()) people.put(m.id(), new Townsfolk.Person(now, p.city()));
        }
        Townsfolk.update(server, t.id(), o -> o.withPeople(people));
        Money.earnFund(server, t.id(), Trade.STALL_MONEY * Townsfolk.times(server, t.id(), Trade.STALL), MoneyRules.TRADE);
        WardLife.dawn(server, t);
        held(server, t).toList().forEach(s -> {
            if (kin(server, tribe, s.city()) >= Newcomers.KIN) RivalCities.addLoyalty(server, s.city(), t.id(), 1, LoyaltySource.KIN, false);
        });
    }

    /** Some set out for the town. They walk in once it is loaded. */
    public static void expect(MinecraftServer server, Town t, Optional<UUID> city, int count) {
        Townsfolk.update(server, t.id(), o -> o.with(new Townsfolk.Group(city, count)));
    }

    /** How many of a town's people are of a city's kind. */
    static int kin(MinecraftServer server, Tribe tribe, UUID city) {
        RivalCityData data = RivalCityData.get(server);
        Optional<UUID> kind = data.get(city).map(RivalCity::species);
        Townsfolk.Of o = Townsfolk.of(server, tribe.id());
        return (int) tribe.members().stream().filter(m -> o.person(m.id()).city().flatMap(data::get).map(RivalCity::species).filter(s -> kind.filter(s::equals).isPresent()).isPresent()).count();
    }

    // ---- moving in ----------------------------------------------------------------------------------------------------

    /** Those on their way come in by the gate, each to the emptiest House there is, a comfortable one first. */
    private static int moveIn(MinecraftServer server, Town t) {
        List<Townsfolk.Group> waiting = Townsfolk.of(server, t.id()).waiting();
        ServerLevel level = waiting.isEmpty() ? null : Towns.levelOf(server, t);
        MoodState m = Moods.of(server, t.id());
        if (level == null || TribeSavedData.get(server).get(t.id()).filter(x -> x.food() > 0).isEmpty()
                || !mood(server, t).atLeast(TownMood.Band.RESTLESS) || Newcomers.scared(m.timed().raidDay(), m.timed().raidBeaten(), TownSavedData.get(server).onlineDays(t.id()))) return 0;
        List<TownBuilding.Placed> placed = TownSavedData.get(server).buildings(t.id());
        var wards = TownWards.of(server, t.id());
        int came = 0;
        List<Townsfolk.Group> still = new ArrayList<>();
        for (Townsfolk.Group g : waiting) {
            Optional<Genome> body = g.city().flatMap(c -> Townsfolk.body(server, c));
            int left = g.count();
            while (left > 0) {
                Optional<Homes.House> home = Homes.of(server, t.id()).stream().filter(h -> h.free() > 0 && level.isLoaded(door(server, t, h.building())))
                        .max(Comparator.comparing((Homes.House h) -> Comfort.of(placed, h.building().plot(), wards).isPresent()).thenComparingInt(Homes.House::free));
                if (home.isEmpty()) break;
                BlockPos door = door(server, t, home.get().building()), gate = gate(server, t, level).orElse(door);
                Optional<UUID> who = Tribes.moveIn(server, t.id(), home.get().plot(), gate, body).or(() -> Tribes.moveIn(server, t.id(), home.get().plot(), door, body));
                if (who.isEmpty()) break;
                g.city().ifPresent(c -> Townsfolk.update(server, t.id(), o -> o.with(who.get(), new Townsfolk.Person(Skill.NONE, Optional.of(c)))));
                came++;
                left--;
            }
            still.add(new Townsfolk.Group(g.city(), left));
        }
        if (came == 0) return 0;
        Townsfolk.update(server, t.id(), o -> o.withWaiting(still));
        Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, came == 1 ? "civ.folk.came_one" : "civ.folk.came", t.name(), came);
        return came;
    }

    /** Whoever lost their House finds another that has room. */
    private static void house(MinecraftServer server, Town t) {
        Tribe tribe = TribeSavedData.get(server).get(t.id()).orElseThrow();
        List<String> stand = TownSavedData.get(server).buildings(t.id()).stream().filter(b -> b.kind() == TownBuilding.HOUSE).map(b -> b.plot().key()).toList(); // being rebuilt or raised, a House is still theirs
        for (TribeMember m : tribe.members()) {
            if (m.home().isEmpty() || stand.contains(m.home())) continue;
            Homes.of(server, t.id()).stream().filter(h -> h.free() > 0).findFirst().ifPresent(h -> Homes.move(server, t.id(), m.id(), h.plot()));
        }
    }

    /** Where the south avenue ends, if it is loaded. */
    private static Optional<BlockPos> gate(MinecraftServer server, Town t, ServerLevel level) {
        BlockPos at = new BlockPos(t.hall().x(), t.hall().y(), t.hall().z() + CityPlan.edge(Towns.size(server, t).rings) - 1);
        return level.isLoaded(at) ? Optional.of(at.atY(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()))) : Optional.empty();
    }

    /** The ground before a building's front. */
    public static BlockPos door(MinecraftServer server, Town t, TownBuilding.Placed b) {
        int half = CityPlan.PLOT / 2, out = half + 2;
        int[] front = b.plot().front();
        int y = WorkData.get(server).board().get(b.order()).map(o -> o.y()).orElse(t.hall().y());
        return new BlockPos(t.hall().x() + b.plot().minX() + half + front[0] * out, y, t.hall().z() + b.plot().minZ() + half + front[1] * out);
    }

    // ---- its Workshops ----------------------------------------------------------------------------------------------------

    /** The best Workshops put damaged buildings near them back by themselves; what a family of builders left the town does it anywhere. */
    private static void mend(MinecraftServer server, Town t) {
        List<TownBuilding.Placed> placed = TownSavedData.get(server).buildings(t.id()), from = Trade.MEND.from(placed);
        boolean all = Townsfolk.of(server, t.id()).kept().contains(Trade.MEND);
        ServerLevel level = from.isEmpty() && !all ? null : Towns.levelOf(server, t);
        if (level == null) return;
        for (TownBuilding.Placed b : placed) {
            if (!b.done() && !b.repairing() || b.refitting() || !all && from.stream().limit(Trade.MOST).noneMatch(w -> w.plots().stream().anyMatch(p -> Comfort.near(b, p)))) continue;
            Optional<WorkOrder> o = WorkData.get(server).board().get(b.order()).filter(x -> x.status().open());
            if (o.isPresent() && mend(level, o.get())) return; // one building at a time
        }
    }

    private static boolean mend(ServerLevel level, WorkOrder o) {
        Optional<Blueprint> bp = Blueprints.get(o.blueprint());
        if (bp.isEmpty()) return false;
        List<Blueprint.Placement> steps = Building.steps(bp.get(), o.turns());
        if (steps.stream().anyMatch(p -> !level.isLoaded(Building.posOf(o, p)))) return false;
        for (int i = 0; i < MENDS; i++) {
            Optional<Integer> next = o.next(steps, p -> Building.settled(level, o, p));
            if (next.isEmpty()) break;
            Building.step(level, o, next.get(), steps.get(next.get()), Building.storeFor(level, o), null);
        }
        WorkData.get(level.getServer()).setDirty();
        return true;
    }
}
