package dev.primordia.core.voyage.fight;

import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.Rooms.Piece;
import dev.primordia.core.voyage.ship.Rooms.Spot;
import dev.primordia.core.voyage.ship.ShipClass;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The crew of an adrift ship that is boarded (boarding design 5.4 and 5.5): who they are by the ship's class, how strong
 * by its owners' strength, and where in its rooms each stands, found by walking the rooms from the way in to the helm.
 * Nothing here counts the boarders: a bigger party never meets a bigger crew. Pure.
 */
public final class CrewPlan {
    private CrewPlan() {}

    /** What one of the crew does in the fight. */
    public enum Job {
        /** Comes at whoever boards, and falls back a room once at half health. */
        DECKHAND(130, 4, 7),
        /** Stands in a doorway and lets nobody by. It leaves it only for whoever hurts it from out of its reach. */
        BULWARK(220, 12, 8),
        /** Shoots down the length of a room, and gives way when someone closes with it. */
        MARKSMAN(100, 2, 6),
        /** Starts the engines again, and shuts doors behind it when it is driven off. It strikes nobody. */
        ENGINEER(55, 2, 0),
        /** Stands by the captain, on the biggest ships. */
        HONOUR(240, 12, 9),
        /** At the helm. The ship is won when it yields. */
        CAPTAIN(760, 8, 9);

        /** Its health, armour and attack aboard a ship of the weakest owners. */
        public final double health, armour, attack;

        Job(double health, double armour, double attack) {
            this.health = health;
            this.armour = armour;
            this.attack = attack;
        }

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        /** Whether it fights: the engineer never does. */
        public boolean fights() {
            return this != ENGINEER;
        }
    }

    /** A class C captain is a match for a city's chief: two phases, and it hits as hard. */
    public static final double BIG_CAPTAIN_HEALTH = 950, BIG_CAPTAIN_ARMOUR = 14, BIG_CAPTAIN_ATTACK = 14;
    /** Any of the crew yields rather than fall; the captain at this share of its health. */
    public static final double CAPTAIN_YIELDS = 0.25;
    /** A deckhand falls back a room once, at this share. */
    public static final double FALLS_BACK = 0.5;
    /** What the strongest owners' crew have over the weakest's: a ship grows eightfold, those in it by this much. */
    public static final double STRONGEST = 1.6;

    /** Who sails a ship of a class, the captain last. */
    public static List<Job> crew(ShipClass c) {
        return switch (c) {
            case A -> List.of(Job.DECKHAND, Job.DECKHAND, Job.ENGINEER, Job.CAPTAIN);
            case B -> List.of(Job.DECKHAND, Job.DECKHAND, Job.BULWARK, Job.MARKSMAN, Job.ENGINEER, Job.CAPTAIN);
            case C -> List.of(Job.DECKHAND, Job.DECKHAND, Job.DECKHAND, Job.BULWARK, Job.BULWARK, Job.MARKSMAN, Job.MARKSMAN, Job.ENGINEER, Job.HONOUR, Job.HONOUR, Job.CAPTAIN);
        };
    }

    /** What a crew's health and attack are times, for a ship as strong as {@code strength} ({@link NpcShip#strength}, 1 to 8). */
    public static double grown(double strength) {
        return 1 + (STRONGEST - 1) * Math.max(0, Math.min(1, (strength - 1) / 7));
    }

    public static double health(Job j, ShipClass c) {
        return j == Job.CAPTAIN && c == ShipClass.C ? BIG_CAPTAIN_HEALTH : j.health;
    }

    public static double armour(Job j, ShipClass c) {
        return j == Job.CAPTAIN && c == ShipClass.C ? BIG_CAPTAIN_ARMOUR : j.armour;
    }

    public static double attack(Job j, ShipClass c) {
        return j == Job.CAPTAIN && c == ShipClass.C ? BIG_CAPTAIN_ATTACK : j.attack;
    }

    // ---- the pieces that matter ----------------------------------------------------------------------------------

    /** Seconds the engineer needs at the engines, unhindered, to get the ship away: longer aboard a bigger ship, whose engines are further in. */
    public static int engineSeconds(ShipClass c) {
        return switch (c) {
            case A -> 60;
            case B -> 90;
            case C -> 120;
        };
    }

    /** Seconds a boarder stands by the engines or the Core, with none of the crew in the room, to hold it; and to force a shut door. */
    public static final int HOLD_SECONDS = 5;
    /** Someone this near a piece holds it, and one of the crew this near stops them. */
    public static final double HOLD_REACH = 3, CREW_STOPS = 7;
    /** The engineer runs from a boarder this near who can see it, and goes back when none has been this near its engines. */
    public static final double ENGINEER_RUNS = 5, ENGINEER_RETURNS = 10;
    /** Doors an engineer shuts in one boarding. */
    public static final int DOORS = 2;
    /** How far a marksman shoots, and how much less once the Core is held; it gives way to anyone this near. */
    public static final double SHOT_RANGE = 16, CORE_TAKES = 4, GIVES_WAY = 4;
    public static final int SHOT_EVERY_TICKS = 50, SHOT_AIM_TICKS = 15, GIVES_WAY_EVERY_TICKS = 160;
    /** The burst pipe: how long its line on the floor glows first, and what it takes. */
    public static final int STEAM_WARNS_TICKS = 40;
    public static final float STEAM_HURTS = 5;
    /** The captain fights within this many blocks of the helm, and only someone this near can start on it. Once it fights, its ring is a champion's ({@link dev.primordia.core.companion.ArenaRules#PAST_RING} more). */
    public static final int BRIDGE = 7;
    /** One of the crew hurt from out of its reach goes for whoever did it this long after each blow. */
    public static final int ANSWERS_TICKS = 80;
    /** Fire, poison and the like hurt one of the crew this long after a boarder's blow: longer than any lasts here. */
    public static final int EFFECTS_COUNT_TICKS = 200;
    /** Called to the helm, they run there for up to this long before they fight again. */
    public static final int RALLY_RUN_TICKS = 100;
    /** With nobody aboard for this long, the captain is whole again: as long as any champion's fight lasts by itself. */
    public static final int CAPTAIN_WHOLE_TICKS = dev.primordia.core.companion.RecoveryRules.FIGHT_OVER_TICKS;
    /** The crew hear a fight this near. */
    public static final double HEARS = 14;

    public static double shotRange(boolean coreHeld) {
        return coreHeld ? SHOT_RANGE - CORE_TAKES : SHOT_RANGE;
    }

    // ---- where they stand ----------------------------------------------------------------------------------------

    /** One of the crew at its place. */
    public record Post(Job job, Spot at) {}

    /** A doorway inside: the places of its opening, two wide and three high. */
    public record Doorway(List<Spot> spots) {
        /** Its floor. */
        public List<Spot> floor() {
            return spots.stream().filter(s -> Math.floorMod(s.y(), Rooms.UP) == 1).toList();
        }
    }

    /**
     * The crew's places aboard one ship.
     *
     * @param posts    everyone, the captain last
     * @param doorways the doorways a door may be shut in
     * @param engines  where the engineer works, or null if the ship has nothing to work at
     * @param core     where the Core is held from, or null with none
     * @param helm     where the captain stands
     * @param steam    the line on the engine room's floor the burst pipe catches; empty with no engines
     * @param steps    how far each place on the floor is from the way in
     * @param decks    which deck each place is on: places joined without a ladder share a number, and the crew climbs none
     */
    public record Plan(List<Post> posts, List<Doorway> doorways, Spot engines, Spot core, Spot helm, List<Spot> steam, Map<Spot, Integer> steps, Map<Spot, Integer> decks) {
        /** Whether one of the crew can walk from one place to the other. */
        public boolean walks(Spot a, Spot b) {
            Integer x = decks.get(a), y = decks.get(b);
            return x != null && x.equals(y);
        }

        /**
         * Where one of the crew falls back to: a place it can walk to, further in than it stands, about a room off, and
         * no nearer the boarders. The place it stands at if it has its back to the wall.
         */
        public Spot back(Spot from, Collection<Spot> boarders) {
            Integer in = steps.get(from);
            if (in == null) return from;
            Spot best = from;
            double most = worth(from, from, in, boarders);
            for (Map.Entry<Spot, Integer> e : steps.entrySet()) {
                if (!walks(from, e.getKey()) || !roomy(e.getKey()) || far(from, e.getKey()) > 2.5 * Rooms.ACROSS) continue;
                double w = worth(from, e.getKey(), e.getValue(), boarders);
                if (w > most || w == most && ORDER.compare(e.getKey(), best) < 0) {
                    most = w;
                    best = e.getKey();
                }
            }
            return best;
        }

        /** Up to this many places round one, which can be walked to from it and where a body fits, the nearest first and none on it. */
        public List<Spot> around(Spot middle, int most) {
            return steps.keySet().stream().filter(s -> !s.equals(middle) && walks(middle, s) && roomy(s) && far(middle, s) <= BRIDGE)
                    .sorted(Comparator.<Spot>comparingDouble(s -> far(middle, s)).thenComparing(ORDER)).limit(most).toList();
        }

        private double worth(Spot from, Spot to, int in, Collection<Spot> boarders) {
            double near = boarders.stream().mapToDouble(b -> far(b, to)).min().orElse(99);
            return Math.min(near, 2 * Rooms.ACROSS) + 0.25 * Math.min(in, steps.get(from) + 2 * Rooms.ACROSS);
        }

    }

    /** Whether it is away from the walls of its cell, where a body fits. */
    private static boolean roomy(Spot s) {
        int x = Math.floorMod(s.x(), Rooms.ACROSS), z = Math.floorMod(s.z(), Rooms.ACROSS);
        return x >= 2 && x <= 3 && z >= 2 && z <= 3;
    }

    private static final Comparator<Spot> ORDER = Comparator.comparingInt(Spot::y).thenComparingInt(Spot::x).thenComparingInt(Spot::z);

    private static double far(Spot a, Spot b) {
        int dx = a.x() - b.x(), dy = (a.y() - b.y()) * 2, dz = a.z() - b.z();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** Nobody stands nearer the way in than this, if the ship is long enough. */
    private static final int CLEAR = 6;

    /** Where everyone stands aboard a ship with these rooms. The same rooms always give the same places. */
    public static Plan of(Rooms.Shell shell, ShipClass c) {
        Spot in = floor(shell, shell.entry() == null ? shell.hatch() : shell.entry());
        if (in == null) return new Plan(List.of(), List.of(), null, null, null, List.of(), Map.of(), Map.of());
        Map<Spot, Integer> steps = walk(shell, in, true);
        // A ship is boarded by its hatch as well: nobody waits right behind that either.
        Spot hatch = floor(shell, shell.hatch());
        Map<Spot, Integer> fromHatch = hatch == null ? steps : walk(shell, hatch, true);
        Map<Spot, Integer> decks = decks(shell, steps.keySet());
        List<Spot> places = steps.keySet().stream().sorted(Comparator.<Spot>comparingInt(steps::get).thenComparing(ORDER)).toList();

        List<Spot> open = places.stream().filter(CrewPlan::roomy).toList();
        if (open.isEmpty()) open = places;
        Spot helm = nearest(open, floor(shell, shell.posts().helm()), Set.of());
        if (helm == null) helm = open.getLast();
        Spot console = shell.all(Piece.CONSOLE).stream().min(ORDER).orElse(null), heart = shell.all(Piece.CORE).stream().min(ORDER).orElse(null);
        Spot core = heart == null ? null : nearest(open, heart, Set.of());
        Spot engines = console != null ? nearest(open, console, Set.of()) : core;

        List<Spot> route = route(shell, steps, helm);
        List<Doorway> doorways = doorways(shell, steps.keySet());
        Set<Spot> taken = new HashSet<>();
        Map<Job, Integer> placed = new HashMap<>();
        List<Post> posts = new ArrayList<>();
        taken.add(helm);
        List<Job> crew = crew(c);
        Map<Job, Long> all = new HashMap<>();
        for (Job j : crew) all.merge(j, 1L, Long::sum);
        // Those who need one place take it first; the deckhands stand in what is left.
        List<Job> order = List.of(Job.CAPTAIN, Job.ENGINEER, Job.BULWARK, Job.MARKSMAN, Job.HONOUR, Job.DECKHAND);
        for (Job j : crew.stream().sorted(Comparator.comparingInt(order::indexOf)).toList()) {
            int n = placed.merge(j, 1, Integer::sum);
            Spot want = switch (j) {
                case CAPTAIN -> helm;
                case ENGINEER -> engines == null ? along(route, 0.6) : engines;
                case HONOUR -> helm;
                // One after the other along the way to the helm.
                case DECKHAND -> along(route, 0.3 + 0.45 * n / (all.get(j) + 1));
                case MARKSMAN -> along(route, all.get(j) == 1 ? 0.8 : n == 1 ? 0.55 : 0.85);
                case BULWARK -> gate(route, doorways, all.get(j) == 1 ? 0.7 : n == 1 ? 0.45 : 0.75);
            };
            Spot at = j == Job.CAPTAIN ? helm : place(j == Job.BULWARK ? places : open, want, taken, steps, fromHatch, j == Job.BULWARK || j == Job.ENGINEER);
            taken.add(at);
            posts.add(new Post(j, at));
        }
        posts.sort(Comparator.comparing(Post::job));
        return new Plan(List.copyOf(posts), doorways, engines, core, helm, engines == null ? List.of() : steam(places, engines), Map.copyOf(steps), Map.copyOf(decks));
    }

    /** The nearest place to one wanted that nobody has, clear of the ways in; the furthest in there is, if none is clear. */
    private static Spot place(List<Spot> places, Spot want, Set<Spot> taken, Map<Spot, Integer> steps, Map<Spot, Integer> fromHatch, boolean exact) {
        for (double apart : exact ? new double[]{1} : new double[]{2, 1}) {
            List<Spot> clear = places.stream().filter(s -> steps.get(s) >= CLEAR && fromHatch.getOrDefault(s, CLEAR) >= CLEAR && taken.stream().noneMatch(t -> far(s, t) < apart)).toList();
            if (!clear.isEmpty()) return nearest(clear, want, Set.of());
        }
        return places.stream().filter(s -> !taken.contains(s)).max(Comparator.<Spot>comparingInt(steps::get).thenComparing(ORDER)).orElse(want);
    }

    private static Spot nearest(Collection<Spot> places, Spot to, Set<Spot> but) {
        return to == null ? null : places.stream().filter(s -> !but.contains(s)).min(Comparator.<Spot>comparingDouble(s -> far(s, to)).thenComparing(ORDER)).orElse(null);
    }

    private static Spot along(List<Spot> route, double share) {
        return route.get((int) Math.round((route.size() - 1) * Math.max(0, Math.min(1, share))));
    }

    /** The doorway on the way nearest a share of it, by its floor; the way itself where it goes through none. */
    private static Spot gate(List<Spot> route, List<Doorway> doorways, double share) {
        Spot want = along(route, share);
        return route.stream().filter(s -> doorways.stream().anyMatch(d -> d.spots.contains(s)))
                .min(Comparator.comparingInt(s -> Math.abs(route.indexOf(s) - route.indexOf(want)))).orElse(want);
    }

    /** The floor under a place someone is put at. */
    private static Spot floor(Rooms.Shell shell, Rooms.Entry e) {
        if (e == null) return null;
        int x = (int) Math.floor(e.x()), y = (int) Math.floor(e.y()), z = (int) Math.floor(e.z());
        return new Spot(x, y, z);
    }

    /** Whether someone can stand here, and there is room for a head. */
    private static boolean stands(Rooms.Shell shell, Spot s) {
        Piece here = shell.at(s.x(), s.y(), s.z()), head = shell.at(s.x(), s.y() + 1, s.z()), under = shell.at(s.x(), s.y() - 1, s.z());
        return here == Piece.FREE && head != null && head.open() && under != null && !under.open();
    }

    private static List<Spot> next(Rooms.Shell shell, Spot s, boolean climbs) {
        List<Spot> out = new ArrayList<>();
        int[][] ways = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] w : ways) for (int up = 0; up <= 1; up++) for (int sign = 1; sign >= -1; sign -= 2) {
            Spot n = new Spot(s.x() + w[0], s.y() + sign * up, s.z() + w[1]);
            if (stands(shell, n)) out.add(n);
            if (up == 0) break;
        }
        if (climbs) for (int[] w : ways) {
            // Onto a ladder beside it, and off it on any deck it reaches.
            int x = s.x() + w[0], z = s.z() + w[1];
            if (shell.at(x, s.y(), z) != Piece.LADDER && shell.at(x, s.y() - 1, z) != Piece.LADDER) continue;
            for (int dir = -1; dir <= 1; dir += 2)
                for (int y = s.y() + (dir < 0 ? -1 : 0); shell.at(x, y, z) == Piece.LADDER || shell.at(x, y - 1, z) == Piece.LADDER; y += dir)
                    for (int[] o : ways) {
                        Spot n = new Spot(x + o[0], y, z + o[1]);
                        if (!n.equals(s) && stands(shell, n)) out.add(n);
                    }
        }
        return out;
    }

    /** How many steps every place that can be walked to is from here. */
    private static Map<Spot, Integer> walk(Rooms.Shell shell, Spot from, boolean climbs) {
        Map<Spot, Integer> out = new LinkedHashMap<>();
        Deque<Spot> todo = new ArrayDeque<>(List.of(from));
        out.put(from, 0);
        while (!todo.isEmpty()) {
            Spot s = todo.poll();
            for (Spot n : next(shell, s, climbs)) if (out.putIfAbsent(n, out.get(s) + 1) == null) todo.add(n);
        }
        return out;
    }

    private static Map<Spot, Integer> decks(Rooms.Shell shell, Set<Spot> places) {
        Map<Spot, Integer> out = new HashMap<>();
        int n = 0;
        for (Spot s : places) {
            if (out.containsKey(s)) continue;
            int deck = n++;
            walk(shell, s, false).keySet().forEach(x -> out.putIfAbsent(x, deck));
        }
        return out;
    }

    private static List<Spot> route(Rooms.Shell shell, Map<Spot, Integer> steps, Spot to) {
        List<Spot> out = new ArrayList<>(List.of(to));
        for (Spot s = to; steps.get(s) > 0; ) {
            int now = steps.get(s);
            Spot at = s;
            Spot before = steps.keySet().stream().filter(p -> steps.get(p) == now - 1 && next(shell, p, true).contains(at)).min(ORDER).orElse(null);
            if (before == null) break;
            out.addFirst(s = before);
        }
        return out;
    }

    /** Every doorway between two rooms: two wide, with wall to both sides of it. */
    private static List<Doorway> doorways(Rooms.Shell shell, Set<Spot> places) {
        List<Doorway> out = new ArrayList<>();
        for (Spot s : places.stream().sorted(ORDER).toList()) {
            boolean x = Math.floorMod(s.x(), Rooms.ACROSS) == 0, z = Math.floorMod(s.z(), Rooms.ACROSS) == 0;
            if (x == z || Math.floorMod(s.y(), Rooms.UP) != 1) continue;
            if (Math.floorMod(x ? s.z() : s.x(), Rooms.ACROSS) != 2) continue; // the first of its two
            Spot other = x ? new Spot(s.x(), s.y(), s.z() + 1) : new Spot(s.x() + 1, s.y(), s.z());
            Spot a = x ? new Spot(s.x(), s.y(), s.z() - 1) : new Spot(s.x() - 1, s.y(), s.z()), b = x ? new Spot(s.x(), s.y(), s.z() + 2) : new Spot(s.x() + 2, s.y(), s.z());
            if (!places.contains(other) || !solid(shell, a) || !solid(shell, b)) continue;
            List<Spot> spots = new ArrayList<>();
            for (int up = 0; up < Rooms.UP - 1; up++) for (Spot f : List.of(s, other)) if (shell.at(f.x(), f.y() + up, f.z()) == Piece.FREE) spots.add(new Spot(f.x(), f.y() + up, f.z()));
            if (spots.size() == 2 * (Rooms.UP - 1)) out.add(new Doorway(List.copyOf(spots)));
        }
        return List.copyOf(out);
    }

    private static boolean solid(Rooms.Shell shell, Spot s) {
        Piece p = shell.at(s.x(), s.y(), s.z());
        return p != null && !p.open();
    }

    /** A line of up to four blocks along the side of the engine room that the engines are not worked from. */
    private static List<Spot> steam(List<Spot> places, Spot engines) {
        int cx = Math.floorDiv(engines.x(), Rooms.ACROSS), cz = Math.floorDiv(engines.z(), Rooms.ACROSS);
        Map<Integer, List<Spot>> rows = new HashMap<>();
        for (Spot s : places)
            if (s.y() == engines.y() && Math.floorDiv(s.x(), Rooms.ACROSS) == cx && Math.floorDiv(s.z(), Rooms.ACROSS) == cz && Math.floorMod(s.x(), Rooms.ACROSS) != 0 && Math.floorMod(s.z(), Rooms.ACROSS) != 0)
                rows.computeIfAbsent(s.x(), k -> new ArrayList<>()).add(s);
        Optional<List<Spot>> row = rows.entrySet().stream().filter(e -> e.getValue().size() >= 2)
                .max(Comparator.comparingInt((Map.Entry<Integer, List<Spot>> e) -> Math.abs(e.getKey() - engines.x())).thenComparingInt(Map.Entry::getKey)).map(Map.Entry::getValue);
        return row.map(List::copyOf).orElse(List.of());
    }
}
