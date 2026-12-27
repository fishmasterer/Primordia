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
import dev.primordia.core.tribe.TribeMember;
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
import net.minecraft.world.level.levelgen.Heightmap;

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
 * A town's families ({@link Family}, docs/town-families.md): those it paid for coming in ({@link FamilyMarket}), their days,
 * their young ones, and what a Rooted one gives.
 */
public final class Families {
    private Families() {}

    static final int TICK = 100;
    /** Blocks a family that looks after its street puts back at each look. */
    private static final int MENDS = 2;
    private static final ServerScoped<Map<UUID, Integer>> EMPTY = ServerScoped.of(HashMap::new); // memory-only: the empty Houses last seen, to tell of a new one

    static void register() {
        WorldClock.every(TICK, server -> {
            for (Town t : TownSavedData.get(server).all()) tick(server, t, server.overworld().getGameTime());
        });
        Favours.register();
    }

    /** Looks after a town's families, and lets in one that has reached it. Returns how many citizens came. Public for tests. */
    public static int tick(MinecraftServer server, Town t, long now) {
        if (TribeSavedData.get(server).get(t.id()).isEmpty()) return 0;
        Households.settle(server, t);
        hatch(server, t);
        mend(server, t);
        Favours.tick(server, t);
        int empty = (int) empty(server, t).count();
        Integer was = EMPTY.get().put(t.id(), empty);
        if (was != null && empty > was && PrimordiaConfig.get(PrimordiaConfig.TOWN_FAMILIES)) Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NOTE, "civ.families.room", t.name());
        Optional<Households.Coming> next = Households.of(server, t.id()).coming().stream().filter(c -> now >= c.at()).findFirst();
        return next.isEmpty() || held(server, t).isPresent() ? 0 : moveIn(server, t, next.get());
    }

    /** How many more families there is a House and a place in town for, those on their way counted. */
    static int wanted(MinecraftServer server, Town t) {
        if (TribeSavedData.get(server).get(t.id()).isEmpty()) return 0;
        int coming = Households.of(server, t.id()).coming().size();
        return Math.max(0, Math.min((int) empty(server, t).count(), Math.ceilDiv(room(server, t), FamilyRules.FAMILY)) - coming);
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

    /** Why no family moves in now, as the end of a message key; empty when they do. */
    static Optional<String> held(MinecraftServer server, Town t) {
        int food = TribeSavedData.get(server).get(t.id()).map(Tribe::food).orElse(0);
        MoodState m = Moods.of(server, t.id());
        if (FamilyRules.held(food, false)) return Optional.of("food");
        if (FamilyRules.held(food, Moods.enabled() && !m.band().atLeast(TownMood.Band.RESTLESS))) return Optional.of("mood");
        return FamilyRules.scared(m.timed().raidDay(), m.timed().raidBeaten(), TownSavedData.get(server).onlineDays(t.id())) ? Optional.of("raid") : Optional.empty();
    }

    /** Houses with a place and no family. */
    private static java.util.stream.Stream<Homes.House> empty(MinecraftServer server, Town t) {
        Set<String> theirs = Households.of(server, t.id()).homes().keySet();
        return Homes.of(server, t.id()).stream().filter(h -> h.free() > 0 && !theirs.contains(h.plot()));
    }

    private static java.util.stream.Stream<CityStanding> heldCities(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        return data.atlas(t.id()).stream().map(c -> data.existing(c, t.id())).flatMap(Optional::stream).filter(CityStanding::holds);
    }

    /** The body of a city's people. */
    static Optional<Genome> body(MinecraftServer server, UUID city) {
        return RivalCityData.get(server).get(city).flatMap(c -> SpeciesRegistry.get(server).find(c.species())).map(s -> s.body());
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

    /** A family that was paid for comes in by the gate, to the empty House that has most of what it wants. */
    private static int moveIn(MinecraftServer server, Town t, Households.Coming c) {
        ServerLevel level = Towns.levelOf(server, t);
        if (level == null) return 0;
        Family f = c.family();
        Optional<Homes.House> home = empty(server, t).filter(h -> level.isLoaded(door(server, t, h.building())))
                .max(Comparator.comparingInt((Homes.House h) -> Math.min(FamilyRules.FAMILY, h.free())).thenComparingInt(h -> met(server, t, f, h.building().plot())));
        if (home.isEmpty()) return 0;
        Homes.House h = home.get();
        Optional<Genome> body = f.city().flatMap(x -> body(server, x));
        BlockPos door = door(server, t, h.building()), gate = gate(server, t, level).orElse(door);
        int came = 0, room = Math.min(Math.min(FamilyRules.FAMILY, h.free()), room(server, t));
        while (came < room && (Tribes.moveIn(server, t.id(), h.plot(), gate, body, false) || Tribes.moveIn(server, t.id(), h.plot(), door, body, false))) came++;
        if (came == 0) return 0;
        Households.update(server, t.id(), o -> o.without(c).with(h.plot(), f));
        Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, f.unwilling() ? "civ.families.brought_in" : "civ.families.moved_in", t.name(), name(f), trade(f), came);
        return came;
    }

    /** Where the south avenue ends, if it is loaded. */
    private static Optional<BlockPos> gate(MinecraftServer server, Town t, ServerLevel level) {
        BlockPos at = new BlockPos(t.hall().x(), t.hall().y(), t.hall().z() + CityPlan.edge(Towns.size(server, t).rings) - 1);
        return level.isLoaded(at) ? Optional.of(at.atY(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()))) : Optional.empty();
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
    public static BlockPos door(MinecraftServer server, Town t, TownBuilding.Placed b) {
        int half = CityPlan.PLOT / 2, out = half + 2;
        int[] front = b.plot().front();
        int y = WorkData.get(server).board().get(b.order()).map(o -> o.y()).orElse(t.hall().y());
        return new BlockPos(t.hall().x() + b.plot().minX() + half + front[0] * out, y, t.hall().z() + b.plot().minZ() + half + front[1] * out);
    }

    // ---- their days ---------------------------------------------------------------------------------------------------

    /** The dawn of a town's new online day: each family looks at what it has round it, stalls pay, and cities hear from their own. Public for tests. */
    public static void dawn(MinecraftServer server, Town t) {
        Households.settle(server, t);
        dev.primordia.neoforge.civ.rival.FamilyRaids.dawn(server, t);
        runHome(server, t);
        FamilyMarket.dawn(server, t);
        Favours.dawn(server, t);
        List<Component> settled = new ArrayList<>();
        for (Homes.House h : Homes.of(server, t.id())) {
            Family f = Households.of(server, t.id()).homes().get(h.plot());
            if (f == null) continue;
            if (f.young()) grow(server, t, h, f);
            Family now = f.dawn(met(server, t, f, h.building().plot()), WardLife.sooner(server, t, h.building().plot()));
            if (now == f) continue;
            Households.update(server, t.id(), o -> o.with(h.plot(), now));
            if (now.step() == Step.SETTLED && f.step() != Step.SETTLED) settled.add(name(f));
            if (now.step() == Step.ROOTED) Notify.eventAll(server, online(server, t), "town", "civ.families.rooted", name(f), Component.translatable("primordia.ui.family.help." + f.trade().help.id()));
        }
        // An old town's families all settle on the same day: one line for them, not twenty.
        if (settled.size() == 1) Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.families.settled", settled.get(0));
        else if (!settled.isEmpty()) Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.families.settled_many", settled.size(), t.name());
        WardLife.dawn(server, t);
        Money.earnFund(server, t.id(), Trade.STALL_MONEY * Households.helping(server, t.id(), Trade.Help.STALL).size(), MoneyRules.TRADE);
        Set<UUID> from = new HashSet<>();
        Households.of(server, t.id()).homes().values().forEach(f -> f.city().ifPresent(from::add));
        if (!from.isEmpty()) for (CityStanding s : heldCities(server, t).toList())
            if (from.contains(s.city())) RivalCities.addLoyalty(server, s.city(), t.id(), 1, LoyaltySource.KIN, false);
    }

    /** Families taken by force go back where they came from when the town turns Angry. */
    private static void runHome(MinecraftServer server, Town t) {
        if (!Moods.enabled() || Moods.of(server, t.id()).band() != TownMood.Band.ANGRY) return;
        for (Map.Entry<String, Family> e : Households.of(server, t.id()).homes().entrySet()) {
            if (!e.getValue().unwilling()) continue;
            Tribe tribe = TribeSavedData.get(server).get(t.id()).orElseThrow();
            for (TribeMember m : tribe.members()) if (m.kin() && m.home().equals(e.getKey())) {
                Tribes.lost(server, m.id());
                Tribes.level(server, t.id()).map(l -> l.getEntity(m.id())).ifPresent(net.minecraft.world.entity.Entity::discard);
            }
            Households.update(server, t.id(), o -> o.without(e.getKey()));
            e.getValue().city().ifPresent(c -> dev.primordia.neoforge.civ.rival.FamilyRaids.ranHome(server, c));
            Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.families.ran_home", name(e.getValue()), t.name());
        }
    }

    /** A family at home here hatches another a day until its House is full but for a friend's place, so nobody has to buy the same House's people twice. */
    private static void grow(MinecraftServer server, Town t, Homes.House h, Family f) {
        int kin = (int) h.living().stream().filter(TribeMember::kin).count();
        if (h.free() > 0 && kin < FamilyRules.grown(h.places(), kin < h.living().size()))
            Tribes.moveIn(server, t.id(), h.plot(), door(server, t, h.building()), f.city().flatMap(c -> body(server, c)), true);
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
