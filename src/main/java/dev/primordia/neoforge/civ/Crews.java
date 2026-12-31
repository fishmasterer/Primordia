package dev.primordia.neoforge.civ;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.BuildingLevels;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownEffects;
import dev.primordia.core.civ.crew.CrewGoals;
import dev.primordia.core.civ.crew.CrewSeats;
import dev.primordia.core.civ.crew.CrewShares;
import dev.primordia.core.civ.crew.HouseNames;
import dev.primordia.core.civ.crew.Specialty;
import dev.primordia.core.civ.folk.Comfort;
import dev.primordia.core.civ.folk.Newcomers;
import dev.primordia.core.job.AutoCounts;
import dev.primordia.core.job.DayRoutine;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.RoleAssignment;
import dev.primordia.core.tribe.RoleSkills;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeWork;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.job.JobToday;
import dev.primordia.neoforge.network.TownCrewsPayload;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * A town's crews (town people design, Dec 2026): the share of its hands each job gets ({@link CrewShares}) and the
 * befriended creature that leads each group. A leader works in its crew and everyone in it works a little better.
 * One crew a day can have a goal ({@link CrewGoals}), and one that met enough of them has a {@link Specialty}.
 * Leaders are kept by group id, so a group that isn't a job (a Barracks' squad) can have one too.
 */
public final class Crews {
    private Crews() {}

    /**
     * The town's goal for a day ({@link CrewGoals}).
     *
     * @param target how much, or 0 for a builders' goal
     * @param got    how much since it was set
     * @param plot   the plot of the building to finish, or ""
     */
    public record Goal(String job, long day, int target, int got, String plot, boolean met) {
        static final Codec<Goal> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("Job").forGetter(Goal::job),
                Codec.LONG.fieldOf("Day").forGetter(Goal::day),
                WorldCodecs.field(Codec.INT, "Target", 0).forGetter(Goal::target),
                WorldCodecs.field(Codec.INT, "Got", 0).forGetter(Goal::got),
                WorldCodecs.field(Codec.STRING, "Plot", "").forGetter(Goal::plot),
                WorldCodecs.field(Codec.BOOL, "Met", false).forGetter(Goal::met)
        ).apply(i, Goal::new));

        Goal plus(int n) {
            return new Goal(job, day, target, got + n, plot, met);
        }

        Goal reached() {
            return new Goal(job, day, target, got, plot, true);
        }
    }

    /**
     * How a crew has done.
     *
     * @param goals     goals met under a leader, up to {@link CrewGoals#FULL}
     * @param specialty a {@link Specialty}'s id, or ""
     * @param better    the day it works better for a goal met the day before, or -1
     */
    public record Standing(int goals, String specialty, long better) {
        static final Standing NEW = new Standing(0, "", -1);
        static final Codec<Standing> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.INT, "Goals", 0).forGetter(Standing::goals),
                WorldCodecs.field(Codec.STRING, "Specialty", "").forGetter(Standing::specialty),
                WorldCodecs.field(Codec.LONG, "Better", -1L).forGetter(Standing::better)
        ).apply(i, Standing::new));
    }

    /**
     * @param shares    blocks by job id, only those the player set
     * @param leaders   who leads, by group id
     * @param goal      the last goal set
     * @param standings how each crew has done, by job id
     */
    public record Town(Map<String, Integer> shares, Map<String, UUID> leaders, Optional<Goal> goal, Map<String, Standing> standings) {
        static final Town NEW = new Town(Map.of(), Map.of(), Optional.empty(), Map.of());
        static final Codec<Town> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(Codec.STRING, Codec.INT), "Shares", Map.<String, Integer>of()).forGetter(Town::shares),
                WorldCodecs.field(WorldCodecs.map(Codec.STRING, WorldCodecs.UUID_TEXT), "Leaders", Map.<String, UUID>of()).forGetter(Town::leaders),
                WorldCodecs.optional(Goal.CODEC, "Goal").forGetter(Town::goal),
                WorldCodecs.field(WorldCodecs.map(Codec.STRING, Standing.CODEC), "Standings", Map.<String, Standing>of()).forGetter(Town::standings)
        ).apply(i, Town::new));

        public Town {
            shares = Map.copyOf(shares);
            leaders = Map.copyOf(leaders);
            standings = Map.copyOf(standings);
        }

        Town withShare(String job, int n) {
            Map<String, Integer> s = new HashMap<>(shares);
            s.put(job, CrewShares.clamp(n));
            return new Town(s, leaders, goal, standings);
        }

        Town withoutShares() {
            return new Town(Map.of(), leaders, goal, standings);
        }

        /** One creature leads one group; a null {@code who} leaves the group without a leader. */
        Town withLeader(String group, UUID who) {
            Map<String, UUID> l = new HashMap<>(leaders);
            if (who != null) l.values().removeIf(who::equals);
            if (who == null) l.remove(group);
            else l.put(group, who);
            return new Town(shares, l, goal, standings);
        }

        Town withGoal(Goal g) {
            return new Town(shares, leaders, Optional.of(g), standings);
        }

        public Standing standing(String job) {
            return standings.getOrDefault(job, Standing.NEW);
        }

        Town withStanding(String job, Standing s) {
            Map<String, Standing> m = new HashMap<>(standings);
            m.put(job, s);
            return new Town(shares, leaders, goal, m);
        }
    }

    public record Book(Map<UUID, Town> towns) {
        static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Town.CODEC), "Towns", Map.<UUID, Town>of()).forGetter(Book::towns)
        ).apply(i, Book::new));

        public Book {
            towns = Map.copyOf(towns);
        }

        Book with(UUID town, Town t) {
            Map<UUID, Town> m = new HashMap<>(towns);
            if (t == null) m.remove(town);
            else m.put(town, t);
            return new Book(m);
        }
    }

    public static final class Data extends WorldStore<Book> {
        public static final String NAME = "primordia_town_crews";
        public static final Kind<Book, Data> KIND = WorldStore.kind(NAME, SaveFormats.TOWN_CREWS, Book.CODEC, () -> new Book(Map.of()), Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Book b) {
            super(KIND, b);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    /** What each crew's leader adds to its skill, as of the tribe's last check: read on every piece of work. */
    private static final ServerScoped<Map<UUID, Map<String, Double>>> bonus = ServerScoped.of(HashMap::new); // memory-only: worked out again at each check

    public static Town of(MinecraftServer server, UUID town) {
        return Data.get(server).get().towns().getOrDefault(town, Town.NEW);
    }

    public static void forget(MinecraftServer server, UUID town) {
        bonus.get().remove(town);
        if (Data.get(server).get().towns().containsKey(town)) Data.get(server).update(b -> b.with(town, null));
    }

    private static boolean town(MinecraftServer server, UUID tribe) {
        return TownSavedData.get(server).get(tribe).isPresent();
    }

    // ---- sharing the hands out --------------------------------------------------------------------------------------

    /** What a town's buildings, huts and Job Boards ask for ({@link CrewSeats}). */
    public static List<CrewSeats.Ask> asks(MinecraftServer server, UUID town, TribeWork w, int larders) {
        Map<String, Integer> huts = new HashMap<>();
        for (dev.primordia.core.tribe.HutKind k : dev.primordia.core.tribe.HutKind.values()) huts.put(k.id(), w.built(k));
        huts.put(dev.primordia.core.tribe.HutKind.LARDER.id(), larders); // larders are counted on the tribe
        return CrewSeats.asks(TownSavedData.get(server).buildings(town), huts, JobBoards.tools(server, town));
    }

    /** Whether the player set how many work at {@code job}, as worlds from before citizens chose for themselves could. */
    public static boolean yours(MinecraftServer server, UUID town, TribeWork w, String job) {
        return !w.auto() || w.isLocked(job) || of(server, town).shares().containsKey(job);
    }

    /** Lets go of every number and share the player ever set, so the citizens choose. */
    public static void letChoose(MinecraftServer server, UUID town) {
        if (!of(server, town).shares().isEmpty()) Data.get(server).update(b -> b.with(town, b.towns().get(town).withoutShares()));
    }

    /**
     * Auto's head counts: by what the buildings ask for in a town, by need in a tribe. A town from before with shares
     * of the player's own keeps to them until they let go. {@code builders} is how many could build.
     */
    public static Map<String, Integer> targets(MinecraftServer server, Tribe t, AutoCounts.Needs n, RoleAssignment.Unlocks u, TribeWork w, int builders) {
        if (!town(server, t.id())) return AutoCounts.targets(n, u, w.targets(), w.locked());
        Map<String, Integer> shares = of(server, t.id()).shares(), most = Map.of(Roles.BUILDER, builders);
        return shares.isEmpty() ? CrewSeats.targets(n, u, w.targets(), w.locked(), asks(server, t.id(), w, t.larders()), most)
                : CrewShares.targets(n, u, w.targets(), w.locked(), shares, most);
    }

    /** The pins the jobs are given out by: the player's, and each crew's leader at its crew's work. */
    public static Map<UUID, String> pins(MinecraftServer server, Tribe t, Map<UUID, String> pins) {
        Map<String, UUID> leaders = leaders(server, t);
        if (leaders.isEmpty()) return pins;
        Map<UUID, String> out = new HashMap<>(pins);
        leaders.forEach((group, who) -> {
            String job = CrewShares.jobOf(group);
            if (!job.isEmpty()) out.put(who, job);
        });
        return out;
    }

    /** Who leads what, without those who left the town. */
    public static Map<String, UUID> leaders(MinecraftServer server, Tribe t) {
        if (!town(server, t.id())) return Map.of();
        Map<String, UUID> out = new HashMap<>(of(server, t.id()).leaders());
        out.values().removeIf(id -> t.find(id).filter(m -> !m.kin()).isEmpty());
        return out;
    }

    /** Works out what each leader adds. {@code skills} has the skills of the members who are here and up. */
    public static void lead(MinecraftServer server, Tribe t, Map<UUID, Map<String, Double>> skills) {
        Map<String, Double> out = new HashMap<>();
        leaders(server, t).forEach((group, who) -> {
            String job = CrewShares.jobOf(group);
            if (!job.isEmpty() && !group.startsWith(CrewShares.SQUAD) && skills.containsKey(who)) out.put(job, CrewShares.leaderBonus(skills.get(who).getOrDefault(job, 1.0)));
        });
        if (out.isEmpty()) bonus.get().remove(t.id());
        else bonus.get().put(t.id(), out);
    }

    /** What its crew's leader adds to a member's skill at {@code job}; 0 without one. */
    public static double leads(UUID town, String job) {
        return bonus.get().getOrDefault(town, Map.of()).getOrDefault(job, 0.0);
    }

    /** What its crew adds to a member's skill at {@code job}: its leader's help, and more the day after a met goal. */
    public static double bonus(MinecraftServer server, UUID town, String job) {
        return leads(town, job) + (better(server, town, job) ? CrewGoals.NEXT_DAY : 0);
    }

    /** Whether the crew works better today for the goal it met yesterday. */
    public static boolean better(MinecraftServer server, UUID town, String job) {
        return of(server, town).standing(job).better() == WorldClock.day(server);
    }

    /** Whether the crew at a specialty's work has it. */
    public static boolean has(MinecraftServer server, UUID town, Specialty s) {
        return of(server, town).standing(s.job).specialty().equals(s.id());
    }

    /** Whether this creature is of a crew with the specialty. */
    public static boolean has(CreatureEntity c, Specialty s) {
        return c.getServer() != null && TribeRoles.tribeOf(c).filter(t -> TribeRoles.roleOf(t, c.getUUID()).equals(s.job) && has(c.getServer(), t.id(), s)).isPresent();
    }

    /** How much faster a crew's member does work that no skill speeds up: putting blocks up, and a Hauler's walk. */
    public static double speed(CreatureEntity c, String job) {
        Optional<Tribe> t = c.getServer() == null ? Optional.empty() : TribeRoles.tribeOf(c).filter(x -> TribeRoles.roleOf(x, c.getUUID()).equals(job));
        if (t.isEmpty()) return 1;
        double more = 1 + bonus(c.getServer(), t.get().id(), job);
        if (has(c, Specialty.RAISERS)) more += Specialty.RAISE;
        return has(c, Specialty.RUNNERS) ? more * Specialty.RUN : more;
    }

    // ---- the day's goal -------------------------------------------------------------------------------------------------

    private static void change(MinecraftServer server, UUID town, UnaryOperator<Town> with) {
        Data.get(server).update(b -> b.with(town, with.apply(b.towns().getOrDefault(town, Town.NEW))));
    }

    private static int time(MinecraftServer server) {
        return DayRoutine.time(WorldClock.dayTime(server));
    }

    /** The goal set today, met or not. */
    public static Optional<Goal> today(MinecraftServer server, UUID town) {
        return of(server, town).goal().filter(g -> g.day() == WorldClock.day(server));
    }

    private static int hands(Tribe t, String job) {
        return (int) t.members().stream().filter(m -> m.role().equals(job)).count();
    }

    /** The building the town's builders would finish next: the first one planned that isn't done. */
    private static Optional<TownBuilding.Placed> raising(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).buildings(town).stream().filter(b -> !b.done() && !b.repairing()).findFirst();
    }

    /** What a goal for this crew would ask today; empty where it can't have one. */
    public static Optional<Goal> offer(MinecraftServer server, Tribe t, String job) {
        if (!CrewGoals.JOBS.contains(job) || hands(t, job) == 0) return Optional.empty();
        long day = WorldClock.day(server);
        if (job.equals(Roles.BUILDER)) return raising(server, t.id()).map(b -> new Goal(job, day, 0, 0, b.plot().key(), false));
        return Optional.of(new Goal(job, day, CrewGoals.target(job, hands(t, job), JobToday.yesterday(server, t.id(), job)), 0, "", false));
    }

    /** Sets today's goal. Why not, or empty. */
    public static Optional<Component> setGoal(MinecraftServer server, Tribe t, String job) {
        if (today(server, t.id()).isPresent()) return Optional.of(Notify.text("civ.crew_goals.one"));
        if (!CrewGoals.open(time(server))) return Optional.of(Notify.text("civ.crew_goals.late"));
        Optional<Goal> g = offer(server, t, job);
        if (g.isEmpty()) return Optional.of(Notify.text(job.equals(Roles.BUILDER) ? "civ.crew_goals.nothing_to_build" : "civ.crew_goals.nobody"));
        change(server, t.id(), x -> x.withGoal(g.get()));
        return Optional.empty();
    }

    /** The crew at {@code job} brought {@code n} in ({@link JobToday}). */
    public static void counted(MinecraftServer server, UUID town, String job, int n) {
        Optional<Goal> g = today(server, town).filter(x -> !x.met() && x.target() > 0 && x.job().equals(job));
        if (g.isEmpty() || !CrewGoals.open(time(server))) return;
        Goal now = g.get().plus(n);
        change(server, town, x -> x.withGoal(now));
        if (now.got() >= now.target()) met(server, town, now);
    }

    /** The town's builders finished the building on {@code plot}. */
    static void built(MinecraftServer server, UUID town, String plot) {
        if (CrewGoals.open(time(server))) today(server, town).filter(x -> !x.met() && x.plot().equals(plot)).ifPresent(g -> met(server, town, g));
    }

    private static void met(MinecraftServer server, UUID town, Goal g) {
        Optional<dev.primordia.core.civ.Town> t = TownSavedData.get(server).get(town);
        Optional<Tribe> tribe = TribeSavedData.get(server).get(town);
        if (t.isEmpty() || tribe.isEmpty()) return;
        Standing was = of(server, town).standing(g.job());
        boolean led = leaders(server, tribe.get()).containsKey(CrewShares.group(g.job()));
        int goals = led ? Math.min(CrewGoals.FULL, was.goals() + 1) : was.goals();
        change(server, town, x -> x.withGoal(g.reached()).withStanding(g.job(), new Standing(goals, was.specialty(), g.day() + 1)));
        Component crew = Component.translatable("primordia.ui.jobs.plural." + g.job());
        var members = RivalCities.members(server, t.get());
        Notify.newsAll(server, members, Notify.Tone.NEWS, "civ.crew_goals.met", crew);
        if (goals == CrewGoals.FULL && was.goals() < goals && !Specialty.of(g.job()).isEmpty()) Notify.newsAll(server, members, Notify.Tone.NEWS, "civ.crew_goals.may_specialise", crew);
    }

    /** Gives a crew that met its goals the specialty the player picked, for good. Whether it could. */
    public static boolean specialise(MinecraftServer server, UUID town, Specialty s) {
        Standing was = of(server, town).standing(s.job);
        if (was.goals() < CrewGoals.FULL || !was.specialty().isEmpty()) return false;
        change(server, town, x -> x.withStanding(s.job, new Standing(was.goals(), s.id(), was.better())));
        return true;
    }

    /** As if this crew had met so many goals under a leader. */
    public static void forTestsGoals(MinecraftServer server, UUID town, String job, int goals) {
        Standing was = of(server, town).standing(job);
        change(server, town, x -> x.withStanding(job, new Standing(goals, was.specialty(), was.better())));
    }

    // ---- what the player sets (TribeRoles has checked who asks) --------------------------------------------------------

    public static void share(MinecraftServer server, UUID town, String job, int n) {
        Data.get(server).update(b -> b.with(town, b.towns().getOrDefault(town, Town.NEW).withShare(job, n)));
    }

    /** Whether this member may lead the crew at {@code job}: a befriended creature of the town whose body can do the work. */
    public static boolean mayLead(MinecraftServer server, Tribe t, String job, UUID who) {
        ServerLevel level = Tribes.levelOf(server, t);
        if (!town(server, t.id()) || level == null || t.find(who).filter(m -> !m.kin()).isEmpty()) return false;
        return level.getEntity(who) instanceof CreatureEntity c && c.isAlive() && !c.isBaby() && TribeRoles.canDo(server, t, c, job);
    }

    /** Sets a crew's leader, or none with a null {@code who}. */
    public static void leader(MinecraftServer server, UUID town, String group, UUID who) {
        Data.get(server).update(b -> b.with(town, b.towns().getOrDefault(town, Town.NEW).withLeader(group, who)));
    }

    // ---- the Work page -------------------------------------------------------------------------------------------------

    /** What the Work page says of a crew's goal, how many it met, and its specialty. */
    private static TownCrewsPayload.Aim aim(MinecraftServer server, Tribe t, Town set, String job) {
        Standing s = set.standing(job);
        Optional<Goal> today = today(server, t.id()), mine = today.filter(g -> g.job().equals(job));
        boolean open = CrewGoals.open(time(server));
        String state = !CrewGoals.JOBS.contains(job) ? "" : mine.isPresent() ? mine.get().met() ? "met" : open ? "set" : "missed"
                : today.isPresent() ? "other" : open ? "open" : "late";
        Optional<Goal> g = mine.or(() -> offer(server, t, job));
        String building = g.flatMap(x -> TownSavedData.get(server).buildings(t.id()).stream().filter(b -> b.plot().key().equals(x.plot())).findFirst())
                .map(b -> b.kind().displayName).orElse("");
        if (g.isEmpty() && state.equals("open")) state = "nothing";
        return new TownCrewsPayload.Aim(state, g.map(Goal::target).orElse(0), building,
                mine.map(Goal::got).orElse(0), s.goals(), s.specialty());
    }

    /** Where a House stands, for the view that goes to it. */
    private static TownCrewsPayload.Place place(MinecraftServer server, UUID id, TownBuilding.Placed b) {
        dev.primordia.core.civ.Town town = TownSavedData.get(server).get(id).orElseThrow();
        BlockPos door = Arrivals.door(server, town, b);
        int half = dev.primordia.core.civ.CityPlan.PLOT / 2;
        return new TownCrewsPayload.Place(new BlockPos(town.hall().x() + b.plot().minX() + half, door.getY(), town.hall().z() + b.plot().minZ() + half), door);
    }

    /** What the town's People and Work pages show beside the Totem's own numbers. */
    public static TownCrewsPayload view(MinecraftServer server, Tribe t) {
        Town set = of(server, t.id());
        Map<String, UUID> leaders = leaders(server, t);
        List<TownCrewsPayload.Crew> crews = new ArrayList<>();
        TribeWork work = TribeRoles.work(server, t);
        List<CrewSeats.Ask> asks = asks(server, t.id(), work, t.larders());
        for (String job : RoleSkills.JOBS)
            crews.add(new TownCrewsPayload.Crew(job, yours(server, t.id(), work, job) ? TownCrewsPayload.Crew.YOURS : CrewSeats.asked(asks, job),
                    Optional.ofNullable(leaders.get(CrewShares.group(job))), (int) Math.round(leads(t.id(), job) * 100), better(server, t.id(), job), aim(server, t, set, job)));
        ServerLevel level = Tribes.levelOf(server, t);
        List<TownCrewsPayload.Friend> friends = new ArrayList<>();
        for (TribeMember m : t.members())
            if (!m.kin() && level != null && level.getEntity(m.id()) instanceof CreatureEntity c)
                friends.add(new TownCrewsPayload.Friend(m.id(), c.genome(),
                        RoleSkills.JOBS.stream().filter(j -> TribeRoles.canDo(server, t, c, j)).toList()));
        Townsfolk.Of folk = Townsfolk.of(server, t.id());
        List<TownBuilding.Placed> placed = TownSavedData.get(server).buildings(t.id());
        var wards = TownWards.of(server, t.id());
        List<Homes.House> houses = Homes.of(server, t.id());
        List<HouseNames.Name> names = Townsfolk.names(server, t.id(), houses);
        List<TownCrewsPayload.Home> homes = new ArrayList<>();
        for (int i = 0; i < houses.size(); i++) {
            Homes.House h = houses.get(i);
            int at = h.building().level();
            homes.add(new TownCrewsPayload.Home(h.plot(), names.get(i).word(), names.get(i).nth(), h.places(),
                    h.living().stream().map(m -> new TownCrewsPayload.Lodger(m.id(), folk.person(m.id()).city().map(UUID::toString).orElse(""), folk.person(m.id()).skill().good())).toList(),
                    new TownCrewsPayload.Quality(at, at < BuildingLevels.MAX ? TownEffects.citizens(at + 1) : 0, Comfort.of(placed, h.building().plot(), wards).orElse("")), place(server, t.id(), h.building())));
        }
        List<TownCrewsPayload.Kind> kinds = new ArrayList<>(List.of(new TownCrewsPayload.Kind("", "", Tribes.body(server, t.id()))));
        t.members().stream().map(m -> folk.person(m.id()).city()).flatMap(Optional::stream).distinct()
                .forEach(c -> kinds.add(new TownCrewsPayload.Kind(c.toString(), RivalCityData.get(server).get(c).map(x -> x.name()).orElse(""), Townsfolk.body(server, c))));
        TownCrewsPayload.Next next = TownSavedData.get(server).get(t.id()).map(x -> new TownCrewsPayload.Next(folk.coming(), Arrivals.expected(server, x), Arrivals.stop(server, x).map(Newcomers.Stop::id).orElse(""))).orElse(TownCrewsPayload.Next.NONE);
        return new TownCrewsPayload(true, crews, friends, homes, next, kinds);
    }
}
