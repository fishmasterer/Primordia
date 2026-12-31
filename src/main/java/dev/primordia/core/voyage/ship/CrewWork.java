package dev.primordia.core.voyage.ship;

import dev.primordia.core.nest.NestRoles;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.sim.Roles;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The creatures that crew a ship ({@code docs/ship-interiors.md}, "The creature crew"): how many it takes, the six jobs, who
 * is good at each and what each does. A job is rated by the skill the creature already has at the Nest ({@link NestRoles}), so
 * there is nothing new to learn or to raise. They help whoever is aboard: they never fly, trade or explore, and a player at a
 * station always takes the place of the creature there.
 */
public final class CrewWork {
    private CrewWork() {}

    /** What a creature aboard can do. One creature has each. */
    public enum Job {
        ENGINEER(List.of(Roles.BUILDER), null, List.of(Rooms.Piece.ENGINE_BOARD, Rooms.Piece.CONSOLE, Rooms.Piece.CORE)),
        GUNNER(List.of(Roles.GUARD, Roles.HUNTER), null, List.of(Rooms.Piece.GUN_DESK, Rooms.Piece.DASH, Rooms.Piece.HELM)),
        LOADER(List.of(JobCatalogue.HAULER), null, List.of(Rooms.Piece.BAY, Rooms.Piece.CABINET, Rooms.Piece.DOOR)),
        COOK(List.of(Roles.GATHERER), RoomKind.GALLEY, List.of(Rooms.Piece.STOVE)),
        LOOKOUT(List.of(JobCatalogue.SCOUT), null, List.of(Rooms.Piece.CHART_TABLE, Rooms.Piece.DASH, Rooms.Piece.HELM)),
        MEDIC(List.of(JobCatalogue.HEALER), RoomKind.SICK_BAY, List.of(Rooms.Piece.MEDIC));

        /** The Nest roles whose skill it takes: the better of them counts. */
        public final List<String> roles;
        /** The room it can't be done without, or null. */
        public final RoomKind room;
        /** Where it is done: the first of these the ship has. */
        public final List<Rooms.Piece> stations;

        Job(List<String> roles, RoomKind room, List<Rooms.Piece> stations) {
            this.roles = roles;
            this.room = room;
            this.stations = stations;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<Job> byId(String id) {
            for (Job j : values()) if (j.id().equals(id)) return Optional.of(j);
            return Optional.empty();
        }
    }

    // ---- who comes aboard ---------------------------------------------------------------------------------------

    /** The most creatures that crew a ship of a class, however many bunks it has. */
    public static int most(ShipClass size) {
        return switch (size) {
            case A -> 2;
            case B -> 4;
            case C -> 6;
        };
    }

    /** How many creatures crew a ship: one to a bunk, up to what its class takes. */
    public static int places(ShipClass size, int bunks) {
        return Math.max(0, Math.min(bunks, most(size)));
    }

    /** The jobs there are to do aboard a ship with these working rooms and this many turrets. */
    public static List<Job> open(Collection<RoomKind> rooms, int turrets) {
        List<Job> out = new ArrayList<>();
        for (Job j : Job.values()) if ((j.room == null || rooms.contains(j.room)) && (j != Job.GUNNER || turrets > 0)) out.add(j);
        return out;
    }

    /** How good a creature is at a job, in pips: none if its body can't do it. */
    public static int pips(Job job, Map<String, NestRoles.Rating> ratings) {
        int best = 0;
        for (String role : job.roles) {
            NestRoles.Rating r = ratings.get(role);
            if (r != null) best = Math.max(best, Math.min(NestRoles.MAX_PIPS, r.pips()));
        }
        return best;
    }

    /** The job of these a creature is best at, the first of equals. */
    public static Optional<Job> best(Collection<Job> jobs, Map<String, NestRoles.Rating> ratings) {
        Job best = null;
        for (Job j : jobs) if (pips(j, ratings) > (best == null ? 0 : pips(best, ratings))) best = j;
        return Optional.ofNullable(best);
    }

    /** One that crews the ship, as far as handing out jobs goes. */
    public record Hand(String id, Optional<Job> job, Map<String, NestRoles.Rating> ratings) {}

    /** What becomes of the others when a creature is given a job. */
    public enum Change {
        /** It is aboard without a job, or leaves its own, and nobody has this one. */
        TAKES, MOVES,
        /** It is aboard, and whoever has the job takes its job, or can't do that and rests. */
        SWAPS, RESTS,
        /** It comes from ashore: nobody has the job, whoever has it rests, or whoever has it goes home so that there is a bunk. */
        COMES, COMES_RESTS, REPLACES,
        /** It comes from ashore for a job nobody has, and there is no bunk. */
        FULL
    }

    public static Change change(List<Hand> crew, int places, Job job, String id) {
        Hand in = crew.stream().filter(h -> h.id.equals(id)).findFirst().orElse(null), had = crew.stream().filter(h -> h.job.equals(Optional.of(job))).findFirst().orElse(null);
        if (in == null) return crew.size() < places ? had == null ? Change.COMES : Change.COMES_RESTS : had == null ? Change.FULL : Change.REPLACES;
        if (had == null) return in.job.isEmpty() ? Change.TAKES : Change.MOVES;
        return in.job.isPresent() && pips(in.job.get(), had.ratings) > 0 ? Change.SWAPS : Change.RESTS;
    }

    /** What a creature works at: its pips, or one when it had nothing to eat today. It never does worse than that. */
    public static int works(int pips, boolean fed) {
        return pips == 0 ? 0 : fed ? pips : 1;
    }

    /** Leading from which a hungry one loses a pip and not all but one, and from which everyone who has eaten works a pip better. */
    public static final double STEADY = 100, DRILLED = 200;
    /** What each shipmate who eats teaches whoever is aboard of Leading, and the most of it in a day. */
    public static final int LESSON = 100, LESSONS_A_DAY = 600;

    /** The same under somebody's Leading. Nobody is better than the best there is. */
    public static int works(int pips, boolean fed, double leading) {
        if (pips == 0) return 0;
        return fed ? Math.min(NestRoles.MAX_PIPS, pips + (leading >= DRILLED ? 1 : 0)) : leading >= STEADY ? Math.max(1, pips - 1) : works(pips, false);
    }

    // ---- what each does -----------------------------------------------------------------------------------------

    private static double by(int pips, double one, double two, double three, double none) {
        return pips <= 0 ? none : pips == 1 ? one : pips == 2 ? two : three;
    }

    /** Engineer: ticks more that a knocked-out system mends each second. A player at the engine station gives 60. */
    public static int mends(int pips) {
        return (int) by(pips, 10, 20, 30, 0);
    }

    /** From this many pips an engineer has the shield refill after half the wait ({@link Combat#calmSeconds}), as a player at the engine station does. */
    public static final int STEADIES = 2;

    /** Gunner: how many times as long the turrets take between volleys that a creature fires. One of three pips fires as fast as a player. */
    public static double volley(int pips) {
        return by(pips, 2, 1.5, 1, 1);
    }

    /** Loader: stacks carried into the hold each second. */
    public static int carries(int pips) {
        return (int) by(pips, 1, 2, 4, 0);
    }

    /** How near a landed ship things must lie for the loader to fetch them, in blocks from its hull. */
    public static final double LOADER_REACH = 6;

    /** Cook: how much more food eaten aboard fills, on top of the Galley's own share. */
    public static double fills(int pips) {
        return by(pips, 0.05, 0.10, 0.15, 0);
    }

    /** Lookout: how many times as far the ship's scanner reads. */
    public static double sees(int pips) {
        return by(pips, 1.15, 1.3, 1.5, 1);
    }

    /** How far off a Watch Bell hears a hostile ship: as far as a lookout of one pip sees one. */
    public static final double BELL = 96;

    /** How far off one is called out by whichever of the two finds it first. */
    public static double calls(int pips, boolean bell) {
        return Math.max(calls(pips), bell ? BELL : 0);
    }

    /** Lookout: how far off a hostile ship is called out, in blocks. */
    public static double calls(int pips) {
        return by(pips, 96, 128, 160, 0);
    }

    /** Medic: how much health the Sick bay mends each time, for one without a medic. */
    public static float heals(int pips) {
        return (float) by(pips, 1.25, 1.5, 1.75, 1);
    }

    // ---- the day aboard -----------------------------------------------------------------------------------------

    /** What the creatures aboard do at an hour. */
    public enum Hour { EAT, WORK, REST, SLEEP }

    /** The Nest's day, for a ship: they eat first thing, work till dusk, sit about in the evening and sleep the night through. */
    public static Hour hour(long dayTime) {
        long t = Math.floorMod(dayTime, 24000L);
        return t < 1000 ? Hour.EAT : t < 12000 ? Hour.WORK : t < 13500 ? Hour.REST : t < 23500 ? Hour.SLEEP : Hour.EAT;
    }

    /** When the next breakfast is, in ticks of the world's day: what a meal left standing is cleared away by then. */
    public static long morning(long dayTime) {
        return dayTime + Math.floorMod(BREAKFAST - dayTime - 1, DAY) + 1;
    }

    /** Whether what is to be cleared away at {@code until} still stands. A clock that was turned back clears it too. */
    public static boolean laid(long until, long dayTime) {
        return dayTime < until && until - dayTime <= DAY;
    }

    private static final long DAY = 24000, BREAKFAST = 23500;

    /** They run to their stations for this long after the ship is hit, whatever the hour. */
    public static final int ALARM_SECONDS = 20;

    /** Blocks a tick they walk, and run when the ship is hit. */
    public static final double WALK = 0.09, RUN = 0.2;
}
