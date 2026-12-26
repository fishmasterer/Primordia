package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.FamilyRules;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownEffects;
import dev.primordia.core.civ.crew.HouseNames;
import dev.primordia.core.civ.family.Family;
import dev.primordia.core.civ.family.Step;
import dev.primordia.core.civ.family.Street;
import dev.primordia.core.civ.family.Trade;
import dev.primordia.core.civ.mood.MoodState;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.work.Blueprint;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Families moving into a town's finished Houses ({@link FamilyRules}), and what they do there ({@link Family},
 * docs/town-families.md): the two that wait at the gate, their days, their young ones, and what a Rooted one gives.
 */
public final class Families {
    private Families() {}

    static final int TICK = 100;
    /** Blocks a family that looks after its street puts back at each look. */
    private static final int MENDS = 2;
    private static final ServerScoped<Map<UUID, FamilyRules.Places>> PLACES = ServerScoped.of(HashMap::new); // memory-only: a restart starts the wait again

    static void register() {
        WorldClock.every(TICK, server -> {
            for (Town t : TownSavedData.get(server).all()) tick(server, t, server.overworld().getGameTime());
        });
        GateFamilies.register();
    }

    /** Looks at a town's free places, and lets a family in when one has waited long enough. Returns how many came. Public for tests. */
    public static int tick(MinecraftServer server, Town t, long now) {
        if (TribeSavedData.get(server).get(t.id()).isEmpty()) return 0;
        Households.settle(server, t);
        hatch(server, t);
        mend(server, t);
        if (!PrimordiaConfig.get(PrimordiaConfig.TOWN_FAMILIES)) {
            Households.update(server, t.id(), o -> o.withGate(null));
            return 0;
        }
        FamilyRules.Places was = PLACES.get().get(t.id());
        int room = room(server, t);
        FamilyRules.Places is = (was == null ? FamilyRules.Places.NONE : was).seen(room, now, wait(server, t));
        PLACES.get().put(t.id(), is);
        boolean asked = gate(server, t, room);
        if (!asked && was != null && room - was.ready().size() >= TownEffects.CITIZENS_PER_HOUSE)
            Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NOTE, "civ.families.room", t.name(), room, minutes(wait(server, t)));
        int due = is.due(now);
        Optional<Households.Gate> gate = Households.of(server, t.id()).gate();
        boolean welcomed = gate.filter(g -> g.picked() >= 0).isPresent();
        if (welcomed) due = Math.min(FamilyRules.FAMILY, room);
        if (due == 0 || held(server, t).isPresent()) return 0;
        int came = moveIn(server, t, due);
        if (came > 0) PLACES.get().put(t.id(), is.arrived(came, now));
        return came;
    }

    /** Places families may take now: a family keeps one free for its young one until that has hatched. */
    private static int room(MinecraftServer server, Town t) {
        Tribe tribe = TribeSavedData.get(server).get(t.id()).orElseThrow();
        int room = FamilyRules.room(tribe.population(), tribe.cap(Tribes.maxMembers(server, t.id())),
                RivalRules.ROOM_PER_WIN * Rivals.wonCount(server, t.id()), TownEffects.extraCitizens(TownSavedData.get(server).buildings(t.id())), PrimordiaConfig.get(PrimordiaConfig.TOWN_FAMILIES_MOST));
        int cradles = (int) Homes.of(server, t.id()).stream().filter(h -> h.free() > 0 && keepsPlace(server, t, h)).count();
        return Math.max(0, room - cradles);
    }

    private static boolean keepsPlace(MinecraftServer server, Town t, Homes.House h) {
        Family f = Households.of(server, t.id()).homes().get(h.plot());
        return f != null && !f.young();
    }

    /** Ticks a free place waits in this town. */
    static int wait(MinecraftServer server, Town t) {
        int posts = TownEffects.guardPosts(TownSavedData.get(server).buildings(t.id()));
        long guards = TribeSavedData.get(server).get(t.id()).stream().flatMap(x -> x.members().stream()).filter(m -> m.role().equals(Roles.GUARD)).count();
        return FamilyRules.wait(Moods.of(server, t.id()).walls(), posts > 0 && guards >= posts);
    }

    /** "3", or "2.5" for half a minute. */
    private static String minutes(int ticks) {
        return ticks % 1200 == 0 ? String.valueOf(ticks / 1200) : String.valueOf(ticks / 1200.0);
    }

    /** Why no family moves in now, as the end of a message key; empty when they do. */
    static Optional<String> held(MinecraftServer server, Town t) {
        int food = TribeSavedData.get(server).get(t.id()).map(Tribe::food).orElse(0);
        MoodState m = Moods.of(server, t.id());
        if (FamilyRules.held(food, false)) return Optional.of("food");
        if (FamilyRules.held(food, Moods.enabled() && !m.band().atLeast(TownMood.Band.RESTLESS))) return Optional.of("mood");
        return FamilyRules.scared(m.timed().raidDay(), m.timed().raidBeaten(), TownSavedData.get(server).onlineDays(t.id())) ? Optional.of("raid") : Optional.empty();
    }

    /** Ticks until a waiting family moves in by itself. */
    static int left(MinecraftServer server, UUID town, long now) {
        return PLACES.get().getOrDefault(town, FamilyRules.Places.NONE).ready().stream().mapToInt(at -> (int) Math.max(0, at - now)).min().orElse(0);
    }

    // ---- at the gate --------------------------------------------------------------------------------------------------

    /** The empty House the next family gets: the one with the most places. */
    private static Optional<Homes.House> empty(MinecraftServer server, Town t) {
        ServerLevel level = Towns.levelOf(server, t);
        Set<String> theirs = Households.of(server, t.id()).homes().keySet();
        return Homes.of(server, t.id()).stream().filter(h -> h.free() > 0 && !theirs.contains(h.plot()) && level != null && level.isLoaded(door(server, t, h.building())))
                .max(Comparator.comparingInt(Homes.House::free));
    }

    /** Sends the ones at the gate away when their House is gone or taken, and brings two there for the day's first empty House. Returns whether it did. */
    private static boolean gate(MinecraftServer server, Town t, int room) {
        Households.Of all = Households.of(server, t.id());
        if (all.gate().isPresent()) {
            String plot = all.gate().get().plot();
            boolean stays = room > 0 && all.gate().get().families().size() == 2 && !all.homes().containsKey(plot)
                    && Homes.of(server, t.id()).stream().anyMatch(h -> h.plot().equals(plot) && h.free() > 0);
            if (stays) return false;
            Households.update(server, t.id(), o -> o.withGate(null));
        }
        long day = TownSavedData.get(server).onlineDays(t.id());
        Optional<Homes.House> house = room > 0 && all.asked() != day ? empty(server, t) : Optional.empty();
        if (house.isEmpty()) return false;
        List<Family> two = two(server, t);
        Households.update(server, t.id(), o -> new Households.Of(o.homes(), Optional.of(new Households.Gate(house.get().plot(), two, -1)), day));
        Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.families.gate", t.name(), name(two.get(0)), trade(two.get(0)), name(two.get(1)), trade(two.get(1)));
        return true;
    }

    /** Two families with different trades; the second may come from a Kindred city, in its own kind. */
    private static List<Family> two(MinecraftServer server, Town t) {
        Random r = new Random(server.overworld().getRandom().nextLong());
        Set<HouseNames.Name> used = new HashSet<>(Households.names(server, t.id(), Homes.of(server, t.id())));
        used.addAll(Households.of(server, t.id()).names());
        Diet own = TribeSavedData.get(server).get(t.id()).orElseThrow().copy().diet();
        Family a = Family.roll(r, own, HouseNames.free(r.nextInt(1 << 16), used), Optional.empty());
        used.add(a.name());
        List<UUID> kindred = heldCities(server, t).filter(s -> s.held().orElseThrow().kind() == HeldKind.KINDRED).map(CityStanding::city).filter(c -> body(server, c).isPresent()).toList();
        Optional<UUID> city = kindred.isEmpty() || r.nextBoolean() ? Optional.empty() : Optional.of(kindred.get(r.nextInt(kindred.size())));
        Diet diet = city.flatMap(c -> body(server, c)).map(b -> Diet.of(b, PartDataLoader.INSTANCE)).orElse(own);
        Family b;
        do b = Family.roll(r, diet, HouseNames.free(r.nextInt(1 << 16), used), city);
        while (b.trade() == a.trade());
        return List.of(a, b);
    }

    private static java.util.stream.Stream<CityStanding> heldCities(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        return data.atlas(t.id()).stream().map(c -> data.existing(c, t.id())).flatMap(Optional::stream).filter(CityStanding::holds);
    }

    /** The body of a city's people. */
    static Optional<Genome> body(MinecraftServer server, UUID city) {
        return RivalCityData.get(server).get(city).flatMap(c -> SpeciesRegistry.get(server).find(c.species())).map(s -> s.body());
    }

    /** The players welcome the family of this name at the gate; it moves in as soon as it can. Empty when it has, else why it can't yet. */
    public static Optional<Component> welcome(MinecraftServer server, Town t, HouseNames.Name name) {
        Optional<Households.Gate> gate = Households.of(server, t.id()).gate();
        int i = gate.map(g -> g.families().stream().map(Family::name).toList().indexOf(name)).orElse(-1);
        if (i < 0) return Optional.of(Notify.text("civ.families.gone"));
        Households.update(server, t.id(), o -> o.withGate(new Households.Gate(gate.get().plot(), gate.get().families(), i)));
        tick(server, t, server.overworld().getGameTime());
        if (Households.of(server, t.id()).gate().filter(g -> g.picked() == i && g.plot().equals(gate.get().plot())).isEmpty()) return Optional.empty();
        return Optional.of(Notify.text("civ.families.held." + held(server, t).orElse("far"), name(gate.get().families().get(i))));
    }

    static int met(MinecraftServer server, Town t, Family f, CityPlan.Plot plot) {
        return f.met(Households.street(server, t, plot, f.trade()));
    }

    static Component name(Family f) {
        Component word = Component.translatable("primordia.ui.people.house." + f.name().word());
        return Component.translatable("primordia.ui.people.family", f.name().nth() > 1 ? word.copy().append(" " + f.name().nth()) : word);
    }

    static Component trade(Family f) {
        return Component.translatable("primordia.ui.jobs.plural." + f.trade().job);
    }

    // ---- moving in ----------------------------------------------------------------------------------------------------

    /** Up to {@code n} citizens at the door of one House: a family in an empty one, or else more of a family that has places left. */
    private static int moveIn(MinecraftServer server, Town t, int n) {
        ServerLevel level = Towns.levelOf(server, t);
        if (level == null) return 0;
        Households.Of all = Households.of(server, t.id());
        List<Homes.House> houses = Homes.of(server, t.id());
        Optional<Homes.House> home = all.gate().flatMap(g -> houses.stream().filter(h -> h.plot().equals(g.plot())).findFirst()).or(() -> empty(server, t));
        if (home.isPresent()) {
            Homes.House h = home.get();
            List<Family> two = all.gate().map(Households.Gate::families).orElseGet(() -> two(server, t));
            int picked = all.gate().map(Households.Gate::picked).orElse(-1);
            CityPlan.Plot plot = h.building().plot();
            Family f = two.get(picked >= 0 ? picked : Family.better(met(server, t, two.get(0), plot), met(server, t, two.get(1), plot)));
            int came = arrive(server, t, h, f, n);
            if (came == 0) return 0;
            Households.update(server, t.id(), o -> (o.gate().isPresent() ? o.withGate(null) : o).with(h.plot(), f));
            Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.families.moved_in", t.name(), name(f), trade(f), came);
            return came;
        }
        for (Homes.House h : houses) {
            Family f = all.homes().get(h.plot());
            int came = f == null ? 0 : arrive(server, t, h, f, Math.min(n, h.free() - (f.young() ? 0 : 1)));
            if (came == 0) continue;
            Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NOTE, came == 1 ? "civ.families.one" : "civ.families.more", t.name(), name(f), came);
            return came;
        }
        return 0;
    }

    private static int arrive(MinecraftServer server, Town t, Homes.House h, Family f, int n) {
        BlockPos door = door(server, t, h.building());
        int came = 0;
        while (came < Math.min(n, h.free()) && Tribes.moveIn(server, t.id(), h.plot(), door, f.city().flatMap(c -> body(server, c)), false)) came++;
        return came;
    }

    /** The young one of each settled family that has a place for it. */
    private static void hatch(MinecraftServer server, Town t) {
        for (Homes.House h : Homes.of(server, t.id())) {
            Family f = Households.of(server, t.id()).homes().get(h.plot());
            if (f == null || !f.expecting() || h.free() == 0) continue;
            if (!Tribes.moveIn(server, t.id(), h.plot(), door(server, t, h.building()), f.city().flatMap(c -> body(server, c)), true)) continue;
            Households.update(server, t.id(), o -> o.with(h.plot(), f.withYoung()));
            Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.families.young", name(f));
        }
    }

    /** The ground before a House's front. */
    private static BlockPos door(MinecraftServer server, Town t, TownBuilding.Placed b) {
        int half = CityPlan.PLOT / 2, out = half + 2;
        int[] front = b.plot().front();
        int y = WorkData.get(server).board().get(b.order()).map(o -> o.y()).orElse(t.hall().y());
        return new BlockPos(t.hall().x() + b.plot().minX() + half + front[0] * out, y, t.hall().z() + b.plot().minZ() + half + front[1] * out);
    }

    // ---- their days ---------------------------------------------------------------------------------------------------

    /** The dawn of a town's new online day: each family looks at what it has round it, stalls pay, and cities hear from their own. Public for tests. */
    public static void dawn(MinecraftServer server, Town t) {
        Households.settle(server, t);
        List<Component> settled = new ArrayList<>();
        for (Homes.House h : Homes.of(server, t.id())) {
            Family f = Households.of(server, t.id()).homes().get(h.plot());
            if (f == null) continue;
            Family now = f.dawn(met(server, t, f, h.building().plot()));
            if (now == f) continue;
            Households.update(server, t.id(), o -> o.with(h.plot(), now));
            if (now.step() == Step.SETTLED && f.step() != Step.SETTLED) settled.add(name(f));
            if (now.step() == Step.ROOTED) Notify.eventAll(server, online(server, t), "town", "civ.families.rooted", name(f), Component.translatable("primordia.ui.family.help." + f.trade().help.id()));
        }
        // An old town's families all settle on the same day: one line for them, not twenty.
        if (settled.size() == 1) Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.families.settled", settled.get(0));
        else if (!settled.isEmpty()) Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.families.settled_many", settled.size(), t.name());
        Money.earnFund(server, t.id(), Trade.STALL_MONEY * Households.helping(server, t.id(), Trade.Help.STALL).size(), MoneyRules.TRADE);
        Set<UUID> from = new HashSet<>();
        Households.of(server, t.id()).homes().values().forEach(f -> f.city().ifPresent(from::add));
        if (!from.isEmpty()) for (CityStanding s : heldCities(server, t).toList())
            if (from.contains(s.city())) RivalCities.addLoyalty(server, s.city(), t.id(), 1, LoyaltySource.KIN, false);
    }

    private static List<UUID> online(MinecraftServer server, Town t) {
        return RivalCities.members(server, t).stream().filter(m -> server.getPlayerList().getPlayer(m) != null).toList();
    }

    // ---- what a Rooted family gives ---------------------------------------------------------------------------------------

    /** What the town's Rooted Criers add to what entertains it. */
    static double leisure(MinecraftServer server, UUID town) {
        return Trade.CHEER_LEISURE * Households.helping(server, town, Trade.Help.CHEER).size();
    }

    /** How much a wounded member mends each time, by the town's Rooted Healers. */
    public static int mending(MinecraftServer server, UUID town) {
        return 1 + Households.helping(server, town, Trade.Help.HEAL).size();
    }

    /** Rooted Builders put damaged buildings in their street back by themselves. */
    private static void mend(MinecraftServer server, Town t) {
        List<String> homes = Households.helping(server, t.id(), Trade.Help.MEND);
        ServerLevel level = homes.isEmpty() ? null : Towns.levelOf(server, t);
        if (level == null) return;
        List<TownBuilding.Placed> placed = TownSavedData.get(server).buildings(t.id());
        List<CityPlan.Plot> plots = placed.stream().map(TownBuilding.Placed::plot).filter(p -> homes.contains(p.key())).toList();
        for (TownBuilding.Placed b : placed) {
            if (!b.done() && !b.repairing() || b.refitting() || plots.stream().noneMatch(p -> Street.near(b, p))) continue;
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
