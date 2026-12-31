package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CivGuide;
import dev.primordia.core.civ.CivLesson;
import dev.primordia.core.civ.CivLesson.Haul;
import dev.primordia.core.civ.CivLesson.Site;
import dev.primordia.core.civ.CivLesson.Spring;
import dev.primordia.core.civ.CivTopics;
import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.vehicle.FleetTuning;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.civ.Wellsprings;
import dev.primordia.core.civ.act.GrandAct;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.rival.AtlasView;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalMove;
import dev.primordia.core.journal.InstinctPrompts;
import dev.primordia.core.journal.InstinctPrompts.Prompt;
import dev.primordia.core.progress.CreatureGoals.Goal;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.act.ActCalls;
import dev.primordia.neoforge.civ.act.GrandActs;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.civ.rival.Atlas;
import dev.primordia.neoforge.civ.rival.CityPlanning;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalPlans;
import dev.primordia.neoforge.civ.rival.TradeRoutes;
import dev.primordia.neoforge.civ.rival.WellspringWorld;
import dev.primordia.neoforge.civ.vehicle.Owners;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.VehicleSavedData;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.civ.vehicle.WellspringHaul;
import dev.primordia.neoforge.civ.war.TownRaids;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.LessonPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.progress.Prompts;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tribe.Pledges;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The introductions at a player's first city ({@link CivLesson} has the rules): which one is open, what the tracker says for it, the
 * light over the place, and what the screens ask to know whether to walk a player through them. What a player has done is kept as
 * marks and counts in their Journal, so there is no save of its own.
 */
public final class CivLessons {
    private CivLessons() {}

    /** The Journal's counts: the town's online day its Works first stood beside a House, blocks driven, and the way picked at a city. */
    private static final String WORKS_DAY = "lesson:works_day", DRIVEN = "lesson:driven", PICK = "lesson:pick:";

    /** Where each player's light stands, so that it is sent only when it moves. */
    private static final ServerScoped<Map<UUID, LessonPayload>> lights = ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: sent again after joining
    /** Where a player at the helm was a second ago, and how many seconds they have stood by a vehicle. */
    private static final ServerScoped<Map<UUID, Vec3>> helm = ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: a second old
    private static final ServerScoped<Map<UUID, Integer>> beside = ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: seconds toward a prompt

    public static void register() {
        WorldClock.everyPlayer(20, WellspringHaul::onFoot);
        WorldClock.everyPlayer(20, CivLessons::second);
    }

    // ---- what the screens and other systems ask ---------------------------------------------------------------------

    /** Whether it is this player's turn for a lesson now. */
    public static boolean open(ServerPlayer p, CivLesson lesson) {
        return open(p).filter(l -> l == lesson).isPresent();
    }

    /** The lesson this player is at, if one is open. */
    public static Optional<CivLesson> open(ServerPlayer p) {
        return over(p) ? Optional.empty() : town(p).flatMap(t -> CivLesson.open(facts(p, t), l -> done(p, l)));
    }

    /** Whether there is nothing to work out: the player has done them all, or those of the first city while the town holds none. */
    private static boolean over(ServerPlayer p) {
        for (CivLesson l : CivLesson.values()) {
            if (done(p, l)) continue;
            if (l == CivLesson.ENDINGS) return town(p).filter(t -> EndingChoice.open(p.server, t)).isEmpty();
            return l == CivLesson.GOVERN && town(p).filter(t -> RivalCityData.get(p.server).held(t.id()) > 0).isEmpty();
        }
        return true;
    }

    /** Whether anybody of a town who is here now has done a lesson: what a rival waits for before it brings in the next. */
    public static boolean townDone(MinecraftServer server, UUID town, CivLesson lesson) {
        return here(server, town).stream().anyMatch(p -> done(p, lesson));
    }

    /** Whether anybody of a town who is here now is at a lesson. */
    public static boolean busy(MinecraftServer server, UUID town) {
        return here(server, town).stream().anyMatch(p -> open(p).isPresent());
    }

    private static List<ServerPlayer> here(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).get(town).map(t -> RivalCities.members(server, t).stream().map(server.getPlayerList()::getPlayer).filter(java.util.Objects::nonNull).toList()).orElse(List.of());
    }

    /** Whether a player has done a lesson, or their town had what it is about before. */
    public static boolean done(ServerPlayer p, CivLesson lesson) {
        return Journals.get(p).hasLearned(lesson.mark());
    }

    /**
     * Whether the next look at a lesson's screen should walk this player through it: Your town once a Works stands or is going up beside a
     * House, a rival city's card once its lesson is open. A friend whose town was past it when they joined gets the walk the first time too.
     */
    public static boolean walks(ServerPlayer p, CivLesson lesson) {
        if (Journals.get(p).hasLearned(lesson.walk())) return false;
        Optional<Town> t = town(p);
        if (t.isEmpty()) return false;
        if (done(p, lesson)) return late(p, lesson);
        if (!open(p, lesson)) return false;
        return lesson != CivLesson.TOWN || planned(p.server, t.get());
    }

    /** The player has seen a walk to its end, or closed it. */
    public static void walked(ServerPlayer p, CivLesson lesson) {
        Journals.update(p, j -> j.learn(lesson.walk()));
        if (late(p, lesson)) meet(p, lesson);
    }

    /** The way a player means to win a city. It sets the tracker's line and nothing else, and can be changed at any time. */
    public static void pick(ServerPlayer p, UUID city, Bar way) {
        int was = Journals.get(p).extras().tally(PICK + city);
        Journals.update(p, j -> j.withExtras(j.extras().count(PICK + city, way.ordinal() + 1 - was)));
    }

    public static Optional<Bar> picked(ServerPlayer p, UUID city) {
        int n = Journals.get(p).extras().tally(PICK + city);
        return n < 1 || n > Bar.values().length ? Optional.empty() : Optional.of(Bar.values()[n - 1]);
    }

    /** A player brought a load home from a wellspring, worth so much to their town. */
    public static void brought(ServerPlayer p, int money) {
        if (town(p).isEmpty()) return;
        begin(p);
        if (!done(p, CivLesson.WELLSPRING)) finish(p, CivLesson.WELLSPRING, Notify.text("civ.lessons.wellspring", Money.text(money)));
    }

    /** A player speaks with the ruler of a city. The one who came because of the first city won has then been heard, wherever that was. */
    public static void heard(ServerPlayer p, UUID city) {
        town(p).ifPresent(t -> RivalPlans.visit(p.server, t.id()).filter(v -> !v.over() && v.rulerCity().equals(city)).ifPresent(v -> RivalPlans.spoken(p.server, t.id())));
    }

    /** The town was founded: what came along from the tribe, on one card over the Hall. It waits for a scene that is playing. */
    static void founded(ServerPlayer p) {
        Journals.update(p, j -> j.withExtras(j.extras().markUnread(CivTopics.key("town_carried"))));
        Net.send(p, LessonPayload.card());
    }

    // ---- the tracker ------------------------------------------------------------------------------------------------

    /** The player's lines: a fight, the open lesson, what they were told of and haven't read, small firsts, then the town's {@code usual} steps. */
    public static List<Goal> goals(ServerPlayer p, Town t, List<Goal> usual) {
        CivGuide.Now now = now(p, t);
        List<Goal> out = new ArrayList<>();
        CivGuide.urgent(now).ifPresent(out::add);
        Optional<CivLesson> open = Optional.empty();
        if (applies(p) && !over(p)) {
            CivLesson.Facts f = facts(p, t);
            open = CivLesson.open(f, l -> done(p, l));
            open.ifPresent(l -> out.add(l.line(f)));
        }
        if (open.isEmpty()) {
            CivHints.waits(p, t).ifPresent(w -> out.add(new Goal("New in your Journal: " + dev.primordia.core.journal.JournalGuide.page(w.page).title(), 0, 0)));
            out.addAll(CivGuide.small(now));
        }
        for (Goal g : usual) if (out.stream().noneMatch(o -> o.text().equals(g.text()))) out.add(g);
        if (open.isEmpty() && RivalCityData.get(p.server).held(t.id()) == 0 && held(p.server, t).stream().anyMatch(s -> s.ridden() == 0) && !held(p.server, t).isEmpty()
                && done(p, CivLesson.WELLSPRING)) out.add(new Goal("Lay rails from your wellspring so a crew can haul it", 0, 0));
        return out;
    }

    private static CivGuide.Now now(ServerPlayer p, Town t) {
        MinecraftServer server = p.server;
        boolean due = TownRaids.due(server, t).isPresent();
        var plan = TownRaids.Data.get(server).of(t.id());
        boolean today = due && (plan.announced().isEmpty() || plan.next <= TownSavedData.get(server).onlineDays(t.id()));
        int pips = TownMood.lit(Moods.of(server, t.id()).mood());
        var all = TownSavedData.get(server).buildings(t.id());
        boolean first = Moods.enabled() && done(p, CivLesson.TOWN);
        Optional<RivalCity> goal = Towns.workOn(server, t);
        Optional<Bar> way = goal.flatMap(c -> picked(p, c.id()));
        String act = done(p, CivLesson.TOWN) && Roles.may(server, t, p.getUUID(), TownRoles.Act.GRAND_ACT)
                ? ActCalls.now(p, t, goal, way).map(a -> GrandActs.name(a).getString() + " at the Hall (" + Money.number(a.price()) + ")").orElse("") : "";
        String fair = goal.filter(c -> way.filter(b -> b == Bar.TRADE).isPresent() && TradeRoutes.isOpen(server, c.id(), t.id())
                && all.stream().anyMatch(b -> b.done() && b.kind() == TownBuilding.TEMPLE)).map(RivalCity::name).orElse("");
        return new CivGuide.Now(today, due && !today, first && pips < MIDDLE && all.stream().noneMatch(b -> b.kind() == TownBuilding.PLAYHOUSE), act, fair,
                dev.primordia.neoforge.civ.war.Storm.doorsOf(server, t.id()).map(RivalCity::name).orElse(""));
    }

    /** The pips lit at the middle of Mood, where every town starts. */
    private static final int MIDDLE = TownMood.lit(50);

    // ---- what the lessons go by ---------------------------------------------------------------------------------------

    /** The player's town, while they are in the Civilization stage and rival cities are on. */
    private static Optional<Town> town(ServerPlayer p) {
        return applies(p) ? Towns.teamTown(p) : Optional.empty();
    }

    private static boolean applies(ServerPlayer p) {
        return RivalCities.enabled() && Stage.CIVILIZATION.equals(Stages.current(p));
    }

    private static List<Wellsprings.Site> held(MinecraftServer server, Town t) {
        return WellspringWorld.Data.get(server).all().stream().filter(s -> s.state() == Wellsprings.State.TOWN && t.id().equals(s.who())).toList();
    }

    /** The wellspring this player should work on: one the town holds, else the nearest to the Hall it can have. */
    private static Optional<Wellsprings.Site> site(MinecraftServer server, Town t) {
        java.util.Comparator<Wellsprings.Site> near = java.util.Comparator.comparingDouble(s -> s.distanceTo(t.hall().x(), t.hall().z()));
        if (!WellspringWorld.stores()) return Optional.empty();
        Optional<Wellsprings.Site> ours = held(server, t).stream().filter(s -> s.dim().equals(t.hall().dim())).min(near);
        if (ours.isPresent()) return ours;
        return WellspringWorld.Data.get(server).all().stream().filter(s -> (s.state() == Wellsprings.State.FREE || s.state() == Wellsprings.State.EYED) && s.dim().equals(t.hall().dim())
                && s.distanceTo(t.hall().x(), t.hall().z()) <= RivalCityData.get(server).rings().wide(Wellsprings.REACH)).min(near);
    }

    private static Optional<Spring> spring(ServerPlayer p, Town t) {
        Optional<Wellsprings.Site> found = site(p.server, t);
        if (found.isEmpty()) return Optional.empty();
        Wellsprings.Site s = found.get();
        Haul haul = WellspringHaul.carries(p) ? Haul.HOME : s.state() == Wellsprings.State.TOWN ? Haul.LOAD : Haul.CLAIM;
        int dx = (haul == Haul.HOME ? t.hall().x() : s.x()) - p.getBlockX(), dz = (haul == Haul.HOME ? t.hall().z() : s.z()) - p.getBlockZ();
        return Optional.of(new Spring(haul, (int) Math.round(Math.hypot(dx, dz)), AtlasView.direction(dx, dz), s.fromCave() && !s.root().reached(), s.holds() <= 0));
    }

    private static Site stands(List<TownBuilding.Placed> all, TownBuilding kind) {
        return all.stream().anyMatch(b -> b.kind() == kind && b.done()) ? Site.READY : all.stream().anyMatch(b -> b.kind() == kind) ? Site.RAISING : Site.NONE;
    }

    /** The Works that has a House beside it, whether both are finished or only planned. */
    private static boolean beside(List<TownBuilding.Placed> all, int rings, boolean finished) {
        List<CityPlan.Plot> houses = all.stream().filter(b -> b.kind() == TownBuilding.HOUSE && (b.done() || !finished)).flatMap(b -> b.plots().stream()).toList();
        return all.stream().filter(b -> b.kind() == TownBuilding.WORKS && (b.done() || !finished)).flatMap(b -> b.plots().stream())
                .anyMatch(plot -> plot.neighbours(rings).stream().anyMatch(houses::contains));
    }

    private static boolean planned(MinecraftServer server, Town t) {
        return beside(TownSavedData.get(server).buildings(t.id()), Towns.size(server, t).rings, false);
    }

    /** Whether the town leads a bar at some city, or holds one. */
    private static boolean flag(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        return data.held(t.id()) > 0 || data.atlas(t.id()).stream().anyMatch(c -> data.race(c).bars(t.id()).most() > 0);
    }

    /** What there is once a city is won: the newest city the town won itself, until one was seen to. */
    private static CivLesson.Nation nation(ServerPlayer p, Town t) {
        return new CivLesson.Nation(won(p.server, t).map(c -> {
            int dx = c.x() - p.getBlockX(), dz = c.z() - p.getBlockZ();
            return new CivLesson.Won(c.name(), (int) Math.round(Math.hypot(dx, dz)), AtlasView.direction(dx, dz), seenTo(p.server, t, c), CityPlanning.builds(p, t, c));
        }), RivalPlans.visit(p.server, t.id()).map(v -> {
            int dx = v.x() - p.getBlockX(), dz = v.z() - p.getBlockZ();
            return new CivLesson.Visit(v.ruler(), (int) Math.round(Math.hypot(dx, dz)), AtlasView.direction(dx, dz), v.over());
        }), RivalPlans.firstMove(p.server, t.id()).filter(m -> m.stage().filter(s -> s == RivalMove.Stage.EYES).isEmpty()).flatMap(m -> RivalCityData.get(p.server).get(m.city()).map(c -> // nobody is told of one they only have in mind
                new CivLesson.Move(m.nation(), c.name(), m.way(), m.stage().filter(s -> s == RivalMove.Stage.CHOSEN).isPresent(), m.over(), sendable(p, t, c.id())))), RivalPlans.knows(p.server, t.id()), RivalPlans.awaited(p.server, t), reach(p, t));
    }

    /** Whether the player has a hero free to go to a city where none of the town's is at work. Public for tests. */
    public static boolean sendable(ServerPlayer p, Town t, UUID city) {
        return Heroes.canSend(p.server, t, city) && Heroes.errand(p.server, t, city).isEmpty()
                && Heroes.owned(p.server, p.getUUID()).stream().anyMatch(h -> h.duty().equals(dev.primordia.core.civ.hero.Duty.NONE));
    }

    private static CivLesson.Reach reach(ServerPlayer p, Town t) {
        Optional<RivalCity> to = trades(p.server, t);
        return new CivLesson.Reach(to.map(RivalCity::name), to.filter(c -> TradeRoutes.isOpen(p.server, c.id(), t.id())).isPresent(), shore(p.server, t).map(at -> {
            int dx = at.getX() - p.getBlockX(), dz = at.getZ() - p.getBlockZ();
            return new CivLesson.Shore((int) Math.round(Math.hypot(dx, dz)), AtlasView.direction(dx, dz));
        }), VehicleSavedData.get(p.server).count(t.id(), VehiclePart.Domain.SEA), Vehicles.air(p.server, t.id()) == dev.primordia.neoforge.civ.vehicle.WorkshopPayloads.Open.AIR_OPEN, VehicleSavedData.get(p.server).count(t.id(), VehiclePart.Domain.AIR),
                Optional.ofNullable(flights.get().get(p.getUUID())).map(a -> (int) a.blocks).orElse(0));
    }

    /** The city to send goods to: the nearest with an open route, else the one won. Only once a city is won. */
    private static Optional<RivalCity> trades(MinecraftServer server, Town t) {
        Optional<RivalCity> won = won(server, t);
        if (won.isEmpty()) return won;
        RivalCityData data = RivalCityData.get(server);
        return data.atlas(t.id()).stream().filter(id -> TradeRoutes.isOpen(server, id, t.id())).map(data::get).flatMap(Optional::stream)
                .min(java.util.Comparator.comparingDouble(c -> Math.hypot(c.x() - t.hall().x(), c.z() - t.hall().z()))).or(() -> won);
    }

    /** How far from the Hall a shore is looked for, in chunks, and how long what was found is good for. */
    private static final int SHORE_CHUNKS = 12, SHORE_TICKS = 1200;

    private record Seen(long at, Optional<BlockPos> shore) {}

    private static final ServerScoped<Map<UUID, Seen>> shores = ServerScoped.of(HashMap::new); // memory-only: looked for again each minute

    /** The nearest place to the Hall, on the town's land, where a boat would float. Ground that isn't loaded is passed over. Public for tests. */
    public static Optional<BlockPos> shore(MinecraftServer server, Town t) {
        Seen was = shores.get().get(t.id());
        long now = server.overworld().getGameTime();
        if (was != null && now >= was.at && now - was.at < SHORE_TICKS) return was.shore;
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(t.hall().dim())));
        BlockPos best = null;
        int cx = t.hall().x() >> 4, cz = t.hall().z() >> 4;
        if (level != null) for (int x = cx - SHORE_CHUNKS; x <= cx + SHORE_CHUNKS; x++) for (int z = cz - SHORE_CHUNKS; z <= cz + SHORE_CHUNKS; z++) {
            if (!level.hasChunk(x, z) || Claims.ownerAt(server, level.dimension(), new BlockPos(x << 4, 0, z << 4)).filter(land -> Owners.land(server, t.id(), land)).isEmpty()) continue;
            var chunk = level.getChunk(x, z);
            for (int dx = 4; dx < 16; dx += 8) for (int dz = 4; dz < 16; dz += 8) {
                BlockPos top = new BlockPos((x << 4) + dx, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, dx, dz), (z << 4) + dz);
                if (!wet(chunk, top) || !wet(chunk, top.below()) || best != null && far(top, t) >= far(best, t)) continue;
                best = top;
            }
        }
        shores.get().put(t.id(), new Seen(now, Optional.ofNullable(best)));
        return Optional.ofNullable(best);
    }

    private static boolean wet(net.minecraft.world.level.chunk.LevelChunk chunk, BlockPos at) { return chunk.getFluidState(at).is(net.minecraft.tags.FluidTags.WATER); }

    private static double far(BlockPos at, Town t) { return Math.hypot(at.getX() - t.hall().x(), at.getZ() - t.hall().z()); }

    /** A crew of the town's emptied its hold at a loading post, a long way from where it filled it. */
    public static void carried(MinecraftServer server, Town t, BlockPos post) {
        RivalCityData data = RivalCityData.get(server);
        carried(server, t.id(), data.atlas(t.id()).stream().map(data::get).flatMap(Optional::stream).filter(c -> Math.hypot(c.x() - post.getX(), c.z() - post.getZ()) <= NEAR_CITY)
                .findFirst().map(RivalCity::name).orElse(t.name()), 0);
    }

    /** This near its middle a place counts as at a city. */
    private static final int NEAR_CITY = 200;

    /** A crew of the town's brought goods somewhere with no player along: so many crates, or 0 if nobody counted. */
    public static void carried(MinecraftServer server, UUID town, String to, int crates) {
        for (ServerPlayer p : here(server, town)) {
            if (town(p).isEmpty() || done(p, CivLesson.ROUTE)) continue;
            begin(p);
            if (!done(p, CivLesson.ROUTE)) finish(p, CivLesson.ROUTE, crates > 0 ? Notify.text("civ.lessons.route.crates", crates, to) : Notify.text("civ.lessons.route", to));
        }
    }

    /** Where each player went aboard a boat of their town's, until they stand on land again. */
    private static final ServerScoped<Map<UUID, Vec3>> aboard = ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: one crossing

    private static void sail(ServerPlayer p, Town t) {
        if (done(p, CivLesson.SAIL)) return;
        if (p.getVehicle() instanceof VehicleEntity v && t.id().equals(v.town()) && v.design().chassis().domain == VehiclePart.Domain.SEA) aboard.get().putIfAbsent(p.getUUID(), p.position());
        else if (p.getVehicle() == null && p.onGround() && !p.isInWater()) {
            Vec3 from = aboard.get().remove(p.getUUID());
            if (from != null) landed(p, t, (int) Math.hypot(p.getX() - from.x, p.getZ() - from.z));
        }
    }

    /** They stepped ashore from a boat so far from where they went aboard. Public for tests. */
    public static void landed(ServerPlayer p, Town t, int blocks) {
        if (blocks < CivLesson.LANDING || done(p, CivLesson.SAIL)) return;
        begin(p);
        if (done(p, CivLesson.SAIL)) return;
        String dim = p.level().dimension().location().toString();
        Optional<RivalCity> by = RivalCityData.get(p.server).atlas(t.id()).stream().map(RivalCityData.get(p.server)::get).flatMap(Optional::stream)
                .filter(c -> c.dim().equals(dim) && Math.hypot(c.x() - p.getX(), c.z() - p.getZ()) <= NEAR_CITY).findFirst();
        finish(p, CivLesson.SAIL, by.map(c -> {
            var ways = dev.primordia.neoforge.civ.rival.WaysIn.of(p.server, c.id(), t.id());
            Bar open = java.util.Arrays.stream(Bar.values()).min(java.util.Comparator.comparing(ways::get)).orElseThrow();
            return held(p.server, t.id(), c) ? Notify.text("civ.lessons.sail.yours", c.name()) : Notify.text("civ.lessons.sail.city", c.name(), open.displayName);
        }).orElseGet(() -> Notify.text("civ.lessons.sail")));
    }

    /** A player in the air: where they were a second ago, and how far they have flown since they took off. */
    private record Aloft(Vec3 at, double blocks) {}

    private static final ServerScoped<Map<UUID, Aloft>> flights = ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: one flight

    private static void fly(ServerPlayer p, Town t) {
        if (done(p, CivLesson.FLY)) return;
        boolean at = p.getVehicle() instanceof VehicleEntity v && t.id().equals(v.town()) && v.design().chassis().domain == VehiclePart.Domain.AIR;
        Aloft was = flights.get().get(p.getUUID());
        if (!at) flights.get().remove(p.getUUID()); // they got off, or it went down with them
        else if (!p.getVehicle().onGround() && !p.getVehicle().isInWater()) flights.get().put(p.getUUID(), new Aloft(p.position(), was == null ? 0 : was.blocks + was.at.distanceTo(p.position())));
        else if (was != null) {
            flights.get().remove(p.getUUID());
            flew(p, t, (int) was.blocks);
        }
    }

    /** They flew so many blocks and came down whole. Public for tests. */
    public static void flew(ServerPlayer p, Town t, int blocks) {
        if (blocks < CivLesson.FLIGHT || done(p, CivLesson.FLY)) return;
        begin(p);
        if (!done(p, CivLesson.FLY)) finish(p, CivLesson.FLY, Notify.text("civ.lessons.fly"));
    }

    private static boolean held(MinecraftServer server, UUID town, RivalCity c) { return RivalCities.holder(server, c.id()).filter(town::equals).isPresent(); }

    /** Whether a held city was given a building or a governor. Public for tests. */
    public static boolean seenTo(MinecraftServer server, Town t, RivalCity c) {
        return Heroes.governorOf(server, t, c.id()).isPresent() || !CityPlanning.placed(server, c.id()).isEmpty();
    }

    /** The city to see to: one that was seen to already, else the one won last. A city the town founded itself is no part of this. */
    private static Optional<RivalCity> won(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        return data.atlas(t.id()).stream().filter(id -> data.existing(id, t.id()).flatMap(CityStanding::held).filter(h -> h.kind() != HeldKind.CHARTERED).isPresent())
                .map(data::get).flatMap(Optional::stream)
                .max(java.util.Comparator.<RivalCity, Boolean>comparing(c -> seenTo(server, t, c)).thenComparing(c -> data.existing(c.id(), t.id()).flatMap(CityStanding::held).orElseThrow().since()));
    }

    /** The nearest of the tribes round the city to work on that the town can still win over. */
    private static Optional<RivalTribe> doorstep(MinecraftServer server, Town t) {
        return Towns.workOn(server, t).flatMap(c -> Pledges.next(server, c.id(), t));
    }

    static CivLesson.Facts facts(ServerPlayer p, Town t) {
        MinecraftServer server = p.server;
        TownSavedData data = TownSavedData.get(server);
        List<TownBuilding.Placed> all = data.buildings(t.id());
        CivGuide.State guide = Towns.guide(server, t.id()).orElseThrow();
        Site works = stands(all, TownBuilding.WORKS);
        if (works == Site.READY && !beside(all, Towns.size(server, t).rings, true)) works = Site.ALONE;
        var extras = Journals.get(p).extras();
        int since = extras.tally(WORKS_DAY);
        Site yard = stands(all, TownBuilding.WORKSHOP);
        long price = CivTuning.money(FleetTuning.now().price().land()) + (yard == Site.NONE ? CivTuning.money(TownBuilding.WORKSHOP.money()) : 0);
        VehicleSavedData fleet = VehicleSavedData.get(server);
        Optional<CivGuide.City> city = CivGuide.target(guide.cities()).filter(CivGuide.City::met);
        Optional<Bar> way = city.flatMap(c -> Towns.workOn(server, t)).flatMap(c -> picked(p, c.id()));
        return new CivLesson.Facts(guide.town(), spring(p, t), held(server, t).size(), (int) all.stream().filter(b -> b.done() && b.kind() == TownBuilding.HOUSE).count(), works,
                since > 0 && data.onlineDays(t.id()) >= since, yard, Money.fund(server, t.id()) >= price,
                fleet.count(t.id(), false) + fleet.count(t.id(), true), extras.tally(DRIVEN), city, flag(server, t), RivalCityData.get(server).held(t.id()),
                Journals.get(p).hasLearned(CivLesson.CITY.walk()), way,
                way.flatMap(w -> doorstep(server, t)).map(RivalTribe::name), nation(p, t),
                EndingChoice.open(server, t) ? Optional.of(new CivLesson.End(Spire.Data.get(server).stone(t.id()).isPresent(), Journals.get(p).hasLearned(CivLesson.ENDINGS.walk()))) : Optional.empty());
    }

    // ---- each second ----------------------------------------------------------------------------------------------------

    private static void second(ServerPlayer p) {
        if (p.isSpectator() || !p.isAlive()) return;
        Optional<Town> t = town(p);
        if (t.isEmpty()) {
            light(p, LessonPayload.dark());
            return;
        }
        drive(p, t.get());
        sail(p, t.get());
        fly(p, t.get());
        step(p, t.get());
    }

    /** Ticks off what is done, for one player: quietly what their town had before, and with its one toast what they did since. Public for tests. */
    public static void step(ServerPlayer p, Town t) {
        begin(p);
        touch(p);
        if (over(p)) {
            light(p, LessonPayload.dark());
            return;
        }
        CivLesson.Facts f = facts(p, t);
        if (f.works() == Site.READY && Journals.get(p).extras().tally(WORKS_DAY) == 0) {
            int next = (int) TownSavedData.get(p.server).onlineDays(t.id()) + 1;
            Journals.update(p, j -> j.withExtras(j.extras().count(WORKS_DAY, next)));
        }
        // Whoever won a city without one of the first four needs it no more, and it mustn't hold up what comes next.
        for (CivLesson l : CivLesson.values()) if (l.first() && f.held() > 0 && !done(p, l) && !l.finished(f)) Journals.update(p, j -> j.learn(l.mark()).learn("page:" + l.page));
        for (CivLesson l : CivLesson.values()) if (!done(p, l) && l.finished(f)) finish(p, l, Notify.text("civ.lessons." + l.id()));
        Optional<CivLesson> open = CivLesson.open(f, l -> done(p, l));
        if (open.filter(l -> l == CivLesson.CITY).isPresent() && f.city().isPresent() && !Journals.get(p).hasLearned("hint:lesson_city")) {
            Journals.update(p, j -> j.learn("hint:lesson_city"));
            CivHints.queue(p, Notify.text("civ.lessons.city.title", f.city().get().name()), Atlas.stack().getItem(), Notify.text("civ.lessons.city"));
        }
        if (open.filter(l -> l == CivLesson.ENDINGS).isPresent()) once(p, "hint:lesson_endings", Notify.text("civ.lessons.endings.title"), Notify.text("civ.lessons.endings"), Spire.SPIRE_STONE_ITEM.get());
        light(p, open.flatMap(l -> place(p, t, l, f)).orElseGet(LessonPayload::dark));
        prompts(p, t, open, f);
    }

    /** A toast that a player gets once. */
    private static void once(ServerPlayer p, String mark, net.minecraft.network.chat.Component title, net.minecraft.network.chat.Component says, ItemLike icon) {
        if (Journals.get(p).hasLearned(mark)) return;
        Journals.update(p, j -> j.learn(mark));
        CivHints.queue(p, title, icon, says);
    }

    /** The first look at a player's town: whatever it has already is ticked off without a word. */
    private static void begin(ServerPlayer p) {
        if (Journals.get(p).hasLearned(CivLesson.BEGUN_NATION)) return;
        boolean first = !Journals.get(p).hasLearned(CivLesson.BEGUN);
        Town t = town(p).orElseThrow();
        CivLesson.Facts f = facts(p, t);
        // Whoever has met the town's systems before has nothing to be shown. A friend who has just joined meets each page as they come to it.
        boolean old = t.leader().equals(p.getUUID()) || CivTopics.pages().stream().anyMatch(page -> Journals.get(p).hasLearned("page:" + page));
        Journals.update(p, j -> {
            var out = j.learn(CivLesson.BEGUN).learn(CivLesson.BEGUN_NATION);
            for (CivLesson l : CivLesson.values()) if ((first || !l.first()) && l.had(f)) {
                out = out.learn(l.mark());
                if (old || l == CivLesson.RULER || l == CivLesson.HOLD) out = out.learn("page:" + l.page).learn(l.walk());
            }
            return out;
        });
    }

    private static void finish(ServerPlayer p, CivLesson l, net.minecraft.network.chat.Component says) {
        Journals.update(p, j -> j.learn(l.mark()).learn("page:" + l.page).withExtras(j.extras().markUnread(CivTopics.key(l.page))));
        if (l != CivLesson.CITY && l != CivLesson.HOLD && l != CivLesson.ENDINGS) CivHints.queue(p, Notify.text("civ.lessons." + l.id() + ".title"), icon(l), says); // the city's and the endings' came at their start, and a rival's move has messages of its own
    }

    private static ItemLike icon(CivLesson l) {
        return switch (l) {
            case WELLSPRING -> ClaimPosts.CLAIM_POST_ITEM.get();
            case TOWN -> Primordia.TOWN_HALL_ITEM.get();
            case VEHICLE -> net.minecraft.world.item.Items.SADDLE;
            case CITY, RULER, HOLD, ROUTE -> Atlas.stack().getItem();
            case GOVERN -> Primordia.TOWN_HALL_ITEM.get();
            case FLY -> net.minecraft.world.item.Items.FEATHER;
            case SAIL -> net.minecraft.world.item.Items.OAK_BOAT;
            case ENDINGS -> Spire.SPIRE_STONE_ITEM.get();
        };
    }

    // ---- a friend who came later --------------------------------------------------------------------------------------------

    /** Whether the town was past a lesson when this player joined it, and they haven't come to what it is about. */
    private static boolean late(ServerPlayer p, CivLesson l) {
        return done(p, l) && !Journals.get(p).hasLearned("page:" + l.page);
    }

    private static void meet(ServerPlayer p, CivLesson l) {
        Prompts.note(p, l.page);
    }

    /** A page of something they stand at for the first time. The two with a screen come with its walk. */
    private static void touch(ServerPlayer p) {
        if (late(p, CivLesson.WELLSPRING) && WellspringWorld.at(p.server, p.level().dimension().location().toString(), p.getBlockX(), p.getBlockZ()).isPresent()) meet(p, CivLesson.WELLSPRING);
        else if (late(p, CivLesson.GOVERN) && RivalCityData.get(p.server).held(town(p).orElseThrow().id()) > 0 && won(p.server, town(p).orElseThrow())
                .filter(c -> c.dim().equals(p.level().dimension().location().toString()) && Math.hypot(c.x() - p.getX(), c.z() - p.getZ()) <= CivLesson.AT_CITY).isPresent()) meet(p, CivLesson.GOVERN);
        else if (late(p, CivLesson.VEHICLE) && p.getVehicle() instanceof VehicleEntity) meet(p, CivLesson.VEHICLE);
    }

    // ---- driving, the light and the prompts -----------------------------------------------------------------------------------

    /** Counts what a player drives of their first vehicle. */
    private static void drive(ServerPlayer p, Town t) {
        boolean at = !done(p, CivLesson.VEHICLE) && p.getVehicle() instanceof VehicleEntity v && v.getControllingPassenger() == p && t.id().equals(v.town());
        Vec3 was = at ? helm.get().put(p.getUUID(), p.position()) : helm.get().remove(p.getUUID());
        if (!at) return;
        Prompts.done(p, Prompt.SEAT);
        if (was != null) drove(p, (int) Math.round(was.distanceTo(p.position())));
    }

    /** They drove so many blocks in a second. Further than anything goes is no driving. Public for tests. */
    public static void drove(ServerPlayer p, int blocks) {
        int left = CivLesson.DRIVE - Journals.get(p).extras().tally(DRIVEN);
        if (blocks > 0 && blocks < 64 && left > 0) Journals.update(p, j -> j.withExtras(j.extras().count(DRIVEN, Math.min(left, blocks))));
    }

    /** Where a lesson's light stands. */
    private static Optional<LessonPayload> place(ServerPlayer p, Town t, CivLesson l, CivLesson.Facts f) {
        if (l == CivLesson.WELLSPRING && f.spring().isPresent()) {
            if (f.spring().get().haul() == Haul.HOME) return Optional.of(LessonPayload.light(t.name(), t.hall().dim(), t.hall().x(), t.hall().z()));
            return site(p.server, t).map(s -> LessonPayload.light(s.kind().displayName, s.dim(), s.x(), s.z()));
        }
        if (l == CivLesson.ENDINGS) return Spire.Data.get(p.server).stone(t.id()).map(s -> LessonPayload.light(Notify.text("civ.spire.title").getString(), s.dim(), s.pos().getX(), s.pos().getZ()));
        if (l == CivLesson.RULER) return RivalPlans.visit(p.server, t.id()).map(v -> LessonPayload.light(v.ruler(), v.dim(), v.x(), v.z()));
        if (l == CivLesson.HOLD) return RivalPlans.firstMove(p.server, t.id()).flatMap(m -> RivalCityData.get(p.server).get(m.city())).map(c -> LessonPayload.light(c.name(), c.dim(), c.x(), c.z()));
        if (l == CivLesson.ROUTE) return trades(p.server, t).map(c -> LessonPayload.light(c.name(), c.dim(), c.x(), c.z()));
        if (l == CivLesson.SAIL) return f.nation().reach().boats() > 0 ? Optional.empty() : shore(p.server, t).map(at -> LessonPayload.light(Notify.text("civ.lessons.shore").getString(), t.hall().dim(), at.getX(), at.getZ()));
        if (l == CivLesson.GOVERN) return won(p.server, t).map(c -> LessonPayload.light(c.name(), c.dim(), c.x(), c.z()));
        if (l == CivLesson.CITY && f.picked().isPresent()) {
            Optional<RivalTribe> near = f.city().filter(c -> !c.started()).flatMap(c -> doorstep(p.server, t));
            if (near.isPresent()) return near.map(r -> LessonPayload.light(r.name(), r.camp().dim(), r.camp().x(), r.camp().z()));
            return Towns.workOn(p.server, t).map(c -> LessonPayload.light(c.name(), c.dim(), c.x(), c.z()));
        }
        return Optional.empty();
    }

    private static void light(ServerPlayer p, LessonPayload to) {
        LessonPayload was = lights.get().getOrDefault(p.getUUID(), LessonPayload.dark());
        if (to.equals(was)) return;
        lights.get().put(p.getUUID(), to);
        Net.send(p, to);
    }

    private static void prompts(ServerPlayer p, Town t, Optional<CivLesson> open, CivLesson.Facts f) {
        if (open.filter(l -> l == CivLesson.TOWN).isPresent() && f.works() == Site.ALONE) Prompts.show(p, Prompt.WORKS);
        if (f.works() == Site.READY) Prompts.doneIfShown(p, Prompt.WORKS);
        boolean by = open.filter(l -> l == CivLesson.VEHICLE).isPresent() && p.getVehicle() == null
                && !p.serverLevel().getEntitiesOfClass(VehicleEntity.class, p.getBoundingBox().inflate(6), v -> t.id().equals(v.town())).isEmpty();
        int s = by ? beside.get().merge(p.getUUID(), 1, Integer::sum) : 0;
        if (!by) beside.get().remove(p.getUUID());
        if (s >= InstinctPrompts.SEAT_SECONDS) Prompts.show(p, Prompt.SEAT);
    }

    /** Cleared between game tests. */
    static void reset() {
        lights.get().clear();
        helm.get().clear();
        beside.get().clear();
        aboard.get().clear();
        flights.get().clear();
        shores.get().clear();
    }
}
