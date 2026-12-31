package dev.primordia.core.voyage;

import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.CoreSpace;
import dev.primordia.core.galaxy.DriveRange;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Routes;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.fight.FightModel;
import dev.primordia.core.voyage.fight.FleetRules;
import dev.primordia.core.voyage.fight.NpcShip;
import dev.primordia.core.voyage.fight.NpcShips;
import dev.primordia.core.voyage.fight.ShipKind;
import dev.primordia.core.voyage.ship.Combat;
import dev.primordia.core.voyage.ship.ShipClass;
import dev.primordia.core.voyage.ship.StarTravel;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntPredicate;

/**
 * The Crossing: the trip through the Gloam's space to the Kiln. The board shows a pilot's drive, the only lock there is,
 * and four lines that each say what would happen on the trip if they left now: {@link Id#STATIONS}, {@link Id#FLEET},
 * {@link Id#SHIP} and {@link Id#GLOAM}. It is worked out from what the game does today (docs/crossing.md), it bars
 * nobody, and nothing of it is saved. Pure.
 */
public final class CrossingRules {
    private CrossingRules() {}

    /** Allied ships from which the fleet is a strong line: with the pilot, as many as the interceptors at a stop. */
    public static final int STRONG_FLEET = FleetRules.INTERCEPTORS - 1;
    /** How much longer than straight there a way past a colony may be, and the most colonies a way is bent to pass. */
    static final double DETOUR = 1.35;
    static final int MOST_STATIONS = 3;

    // ---- the way there ----------------------------------------------------------------------------------------

    /**
     * The way to the Kiln, starting with a full tank.
     *
     * @param stars    where it stops, in order, the Kiln's star last
     * @param energy   what the warps cost in all, in units
     * @param stations how many of the stops are stars where the town has a colony, which fills the tank for free
     * @param waits    how often the pilot stops for the reactor to fill the tank, because the next warp costs more than is in it
     * @param seconds  how long those waits are in all
     * @param dry      how many warps the tank lasts for before the first of them, or -1 without one
     * @param stuck    whether the tank runs dry at a star where nothing fills it
     * @param depot    the stop, one of the stations, where a Depot fills and mends the ship from orbit, or -1. There is one at most: Depots serve a ship once a dawn
     */
    public record Trip(List<Integer> stars, int energy, int stations, int waits, int seconds, int dry, boolean stuck, int depot) {
        public Trip {
            stars = List.copyOf(stars);
        }

        public int warps() {
            return stars.size();
        }

        /** The last stop before the first wait that can have a colony, which would fill the tank there. */
        public Optional<Integer> station(IntPredicate free) {
            for (int i = Math.min(dry, stars.size()) - 1; i >= 0; i--) if (free.test(stars.get(i))) return Optional.of(stars.get(i));
            return Optional.empty();
        }
    }

    /**
     * The stars with a Depot that would serve the ship on this trip; none if one has served it since dawn.
     *
     * @param own  the town's own, where the ship may also land
     * @param lent an ally's, town or empire, where the ship can count on nothing else
     */
    public record Depots(Collection<Integer> own, Collection<Integer> lent) {
        public static final Depots NONE = new Depots(List.of(), List.of());
    }

    /**
     * The best way to the Kiln for this ship: the one that waits least, bent to pass the town's colonies where that helps.
     * A drive too weak for the heart is taken for the weakest that isn't, so the board says what the trip will be like
     * once it is fitted. Every star counts as known. Empty if the ship is too heavy for its drive to get there at all.
     *
     * @param from     where the ship is; a star past the galaxy's core counts as home
     * @param reach    how far the ship hops
     * @param level    its drive's
     * @param tank     the units its tank holds
     * @param made     what its reactor makes
     * @param colonies the stars where the town has a colony
     * @param depots   those with a Depot
     * @param barren   the stars where nothing but a colony fills a tank: the Gloam's, for a town at war with them. The pilot fills it before going in
     */
    public static Optional<Trip> trip(Galaxy galaxy, Star from, int reach, int level, int tank, int made, Collection<Integer> colonies, Depots depots, IntPredicate barren) {
        Galaxy g = galaxy.core();
        Star start = g.star(from.address()).orElse(g.home()), kiln = g.centre();
        if (start.address() == kiln.address()) return Optional.of(new Trip(List.of(), 0, 0, 0, 0, -1, false, -1));
        boolean fitted = level >= CoreSpace.HEART_DRIVE;
        int drive = fitted ? level : CoreSpace.HEART_DRIVE, holds = Math.max(tank, drive); // a tank holds its drive's level at least
        double hops = fitted ? reach : DriveRange.of(drive);
        Map<Integer, Charting.State> known = new HashMap<>();
        for (Star s : g.stars()) known.put(s.address(), Charting.State.CHARTED);
        double straight = start.distance(kiln);
        List<Star> near = java.util.stream.Stream.concat(colonies.stream(), depots.lent().stream()).distinct().sorted().flatMap(a -> g.star(a).stream())
                .filter(s -> s.address() != start.address() && s.address() != kiln.address() && start.distance(s) + s.distance(kiln) <= straight * DETOUR).toList();

        List<Star> by = new ArrayList<>();
        Trip best = way(g, start, by, kiln, known, hops, drive, holds, made, colonies, depots, barren).orElse(null);
        if (best == null) return Optional.empty();
        for (int round = 0; round < MOST_STATIONS && (best.waits() > 0 || best.stuck()); round++) {
            List<Star> better = null;
            for (Star s : near) {
                if (by.contains(s) || best.stars().contains(s.address())) continue;
                for (int i = 0; i <= by.size(); i++) {
                    List<Star> next = new ArrayList<>(by);
                    next.add(i, s);
                    Trip t = way(g, start, next, kiln, known, hops, drive, holds, made, colonies, depots, barren).orElse(null);
                    if (t == null || t.stuck() != best.stuck() ? t == null || t.stuck() : t.seconds() >= best.seconds()) continue;
                    best = t;
                    better = next;
                }
            }
            if (better == null) break;
            by = better;
        }
        return Optional.of(best);
    }

    /** The cheapest way past these stars in order, and how it goes. */
    private static Optional<Trip> way(Galaxy g, Star from, List<Star> by, Star kiln, Map<Integer, Charting.State> known, double reach, int level, int tank, int made,
                                      Collection<Integer> colonies, Depots depots, IntPredicate barren) {
        List<Integer> stars = new ArrayList<>(), costs = new ArrayList<>();
        Star at = from;
        for (int i = 0; i <= by.size(); i++) {
            Star to = i < by.size() ? by.get(i) : kiln;
            Optional<Routes.Route> leg = Routes.plot(g, at, to, known, reach, level);
            if (leg.isEmpty()) return Optional.empty();
            stars.addAll(leg.get().stars());
            costs.addAll(leg.get().costs());
            at = to;
        }
        return Optional.of(fly(from.address(), stars, costs, tank, made, colonies, depots, barren));
    }

    /** Flies a way with a full tank: a colony fills it at once, so does the first ally's Depot, and where what comes next costs too much the reactor fills it slowly, but never at a barren star. */
    public static Trip fly(int from, List<Integer> stars, List<Integer> costs, int tank, int made, Collection<Integer> colonies, Depots depots, IntPredicate barren) {
        int depot = -1; // an ally's if there is one, since at the town's own a ship can land instead
        for (Collection<Integer> some : List.of(depots.lent(), depots.own()))
            for (int i = 0; depot < 0 && i < stars.size() - 1; i++) if (some.contains(stars.get(i)) && !barren.test(stars.get(i))) depot = stars.get(i); // none serves with enemies near
        int units = tank, waits = 0, seconds = 0, stations = 0, all = 0, dry = -1;
        boolean stuck = false;
        int second = Math.max(1, StarTravel.recharge(made, false));
        for (int i = 0; i < stars.size(); i++) {
            int cost = costs.get(i);
            boolean fills = !barren.test(i == 0 ? from : stars.get(i - 1));
            int needs = cost; // and what comes after it, as far as nothing fills the tank
            for (int j = i; fills && j < stars.size() - 1 && barren.test(stars.get(j)) && !colonies.contains(stars.get(j)); j++) needs += costs.get(j + 1);
            if (!fills) stuck |= units < cost;
            else if (units < Math.min(needs, tank)) {
                if (waits++ == 0) dry = i;
                seconds += StarTravel.QUIET_SECONDS + (int) Math.ceil((tank - units) * (double) BeltRules.UNIT / second);
                units = tank;
            }
            units = Math.max(0, units - cost);
            all += cost;
            if (i < stars.size() - 1 && (colonies.contains(stars.get(i)) || stars.get(i) == depot)) {
                stations++;
                units = tank;
            }
        }
        return new Trip(stars, all, stations, waits, seconds, dry, stuck, depot);
    }

    // ---- the ship ---------------------------------------------------------------------------------------------

    /**
     * What the Gloam send at a town they fight.
     *
     * @param raiders how many meet the pilot at a star by their border, 0 if the way stops at none
     * @param stops   how many of the stops are the Gloam's own stars, the Kiln's among them
     * @param each    how many interceptors rise at each of those
     * @param guards  how many stand round the hearth, on foot
     * @param step    how tough their ships are ({@link dev.primordia.core.voyage.fight.PlaceStrength#GLOAM})
     */
    public record Foes(int raiders, int stops, int each, int guards, int step) {}

    /** A weapon that reaches less far than this is for the ground, not for ships: the Ground bomb. */
    static final double SHORT = 10;

    /** One of the ship's guns, with its numbers on this ship: a pair counts as one that does twice the damage. */
    public record Gun(BeltRules.Tool tool, Combat.Kind kind) {
        /** Seconds an average pilot takes to bring this ship down with it. */
        double seconds(NpcShip s, int step) {
            if (tool.range() < SHORT || tool.damage() <= 0 || kind.vsShield <= 0 || kind.vsHull <= 0) return Double.POSITIVE_INFINITY;
            double raw = s.shieldAt(step) / kind.vsShield + s.hullAt(step) / kind.vsHull;
            return raw / tool.damage() * tool.cooldown() / 20.0 / FightModel.onTarget(s.kind());
        }
    }

    /**
     * What a ship brings to a fight.
     *
     * @param hull     its whole hull
     * @param shield   what its shield's pool holds, 0 with none
     * @param guns     its weapons; the best is used
     * @param size     its class
     * @param paired   two of its guns fire together
     * @param pack     a Repair pack is aboard
     * @param crew     an engineer and a gunner of {@link #CREW_PIPS} work pips or more are aboard
     * @param crippled its hull is shot away, and only a dock mends it
     */
    public record Fighter(double hull, double shield, List<Gun> guns, ShipClass size, boolean paired, boolean pack, boolean crew, boolean crippled) {
        /** Whether it is a strong line: a big ship or a pair of guns, with a Repair pack, or a middling one with a fighting crew. */
        public boolean strong() {
            return !crippled && armed() && ((size == ShipClass.C || paired) && pack || size == ShipClass.B && crew);
        }

        public boolean armed() {
            return seconds(0) < Double.POSITIVE_INFINITY;
        }

        private double seconds(int step) {
            return guns.stream().mapToDouble(g -> g.seconds(NpcShips.of(ShipKind.INTERCEPTOR), step)).min().orElse(Double.POSITIVE_INFINITY);
        }
    }

    /** How good an engineer and a gunner must be to count as a fighting crew. */
    public static final int CREW_PIPS = 2;

    /** How many interceptors of this toughness an average pilot beats at once in this ship, alone, from 0 to {@link #MOST_HELD}. */
    public static int holds(Fighter f, int step) {
        if (f.crippled() || !f.armed()) return 0;
        for (int n = 1; n <= MOST_HELD; n++) {
            double[] down = new double[n], fire = new double[n];
            java.util.Arrays.fill(down, f.seconds(step));
            java.util.Arrays.fill(fire, FightModel.perSecond(NpcShips.of(ShipKind.INTERCEPTOR)));
            if (FightModel.fight(down, fire, f.hull(), f.shield()).hull() <= 0) return n - 1;
        }
        return MOST_HELD;
    }

    /** More than ever come at once. */
    static final int MOST_HELD = 5;

    // ---- the board --------------------------------------------------------------------------------------------

    /** The board's four lines, in the order they are shown. */
    public enum Id {
        STATIONS("stations"), FLEET("fleet"), SHIP("ship"), GLOAM("gloam");

        public final String id;

        Id(String id) {
            this.id = id;
        }
    }

    /**
     * One line.
     *
     * @param strong whether it makes the trip easier than it has to be
     * @param says   what will happen: the end of a lang key under {@code primordia.ui.voyage.crossing.}
     * @param args   what goes in it
     */
    public record Line(Id id, boolean strong, String says, List<String> args) {
        public Line {
            args = List.copyOf(args);
        }

        static Line of(Id id, boolean strong, String says, Object... args) {
            return new Line(id, strong, id.id + "." + says, java.util.Arrays.stream(args).map(String::valueOf).toList());
        }
    }

    /** What the Gloam are to a town now. */
    public enum Gloam { WAR, PEACE, GONE }

    /** How the trip looks as a whole: by how many lines are strong where there is a fight, none, one, two, or more. */
    public enum Odds {
        BARE("bare"), GAMBLE("gamble"), FAIR("fair"), PARADE("parade"), CALM("calm");

        public final String id;

        Odds(String id) {
            this.id = id;
        }
    }

    /**
     * The board.
     *
     * @param drive     what the header says: the end of a lang key, as a line's
     * @param driveArgs what goes in it
     * @param open      whether the ship could make the trip now, however it went
     * @param warps     how many warps away the Kiln is, 0 with no way there
     * @param fights    whether the Gloam fight this town
     */
    public record Board(String drive, List<String> driveArgs, boolean open, int warps, boolean fights, List<Line> lines) {
        public Board {
            driveArgs = List.copyOf(driveArgs);
            lines = List.copyOf(lines);
        }

        public Odds odds() {
            if (!fights) return Odds.CALM;
            return Odds.values()[(int) Math.min(Odds.PARADE.ordinal(), lines.stream().filter(Line::strong).count())];
        }
    }

    /**
     * @param rift    how far the pilot is toward the drive the heart opens to
     * @param charted stars this pilot has charted, and {@code need} what puts the drive on sale, or gives it when nobody sells
     * @param trip    the way there, if there is one
     * @param allies  the names of the empires whose ships are in the fleet
     */
    public static Board board(VoyageGuide.Rift rift, int charted, int need, Optional<Trip> trip, List<String> allies, Fighter ship, Gloam gloam, Foes foes) {
        boolean fitted = rift == VoyageGuide.Rift.FITTED, heavy = trip.isEmpty();
        String drive = "drive." + (heavy ? "heavy" : rift.name().toLowerCase(java.util.Locale.ROOT));
        List<String> args = !heavy && (rift == VoyageGuide.Rift.FAR || rift == VoyageGuide.Rift.AT_WAR) ? List.of("" + need, "" + Math.min(charted, need)) : List.of();
        List<Line> lines = new ArrayList<>();
        lines.add(stations(trip));
        lines.add(Line.of(Id.FLEET, allies.size() >= STRONG_FLEET, allies.isEmpty() ? gloam == Gloam.PEACE ? "home" : "none" : allies.size() == 1 ? "one" : "some",
                allies.isEmpty() ? new Object[0] : allies.size() == 1 ? new Object[]{allies.get(0)} : new Object[]{allies.size(), String.join(", ", allies)}));
        lines.add(ship(ship, gloam == Gloam.WAR, foes.step()));
        lines.add(switch (gloam) {
            case GONE -> Line.of(Id.GLOAM, true, "gone");
            case PEACE -> Line.of(Id.GLOAM, true, "peace");
            case WAR -> Line.of(Id.GLOAM, false, foes.raiders() > 0 ? "war_raiders" : "war", foes.each(), foes.stops(), foes.guards(), foes.raiders());
        });
        return new Board(drive, args, fitted && !heavy, trip.map(Trip::warps).orElse(0), gloam == Gloam.WAR, lines);
    }

    private static Line stations(Optional<Trip> trip) {
        if (trip.isEmpty()) return Line.of(Id.STATIONS, false, "no_way");
        Trip t = trip.get();
        if (t.stuck()) return Line.of(Id.STATIONS, false, "dry");
        boolean depot = t.depot() >= 0;
        if (t.waits() == 0 && depot) return Line.of(Id.STATIONS, true, "enough_depot", t.stations() - 1);
        if (t.waits() == 0) return t.stations() == 0 ? Line.of(Id.STATIONS, true, "tank") : Line.of(Id.STATIONS, true, "enough", t.stations());
        int minutes = Math.max(1, (int) Math.round(t.seconds() / 60.0));
        if (depot) return Line.of(Id.STATIONS, false, "some_depot", t.stations() - 1, t.waits(), minutes);
        return t.stations() == 0 ? Line.of(Id.STATIONS, false, "none", t.waits(), minutes) : Line.of(Id.STATIONS, false, "some", t.stations(), t.waits(), minutes);
    }

    private static Line ship(Fighter f, boolean fights, int step) {
        if (f.crippled()) return Line.of(Id.SHIP, false, "crippled");
        if (!fights) return Line.of(Id.SHIP, true, "safe");
        if (!f.armed()) return Line.of(Id.SHIP, false, "unarmed");
        int n = holds(f, step);
        return Line.of(Id.SHIP, f.strong(), n == 0 ? "none" : n == 1 ? "one" : "some", n);
    }
}
