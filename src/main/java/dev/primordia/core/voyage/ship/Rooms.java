package dev.primordia.core.voyage.ship;

import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Where the insides of ships are and what they look like. Every ship that has been entered has a plot of its own in one
 * world, numbered from 1 and never used again, on a grid wide enough that nobody inside one keeps another loaded.
 *
 * <p>The rooms follow the ship: each module with a room is a cell of 5 by 4 by 5 blocks that shares its walls with its
 * neighbours, so 4 by 3 by 4 are free. Neighbours of one kind are one open room, others have a doorway as high as
 * the room, for the tallest creature is 2.5 blocks, and a ladder leads to the room above. Only rooms that can be walked to from a bay door are there; every other module is solid.
 */
public final class Rooms {
    private Rooms() {}

    /** Blocks between two plots: more than the farthest view reaches. */
    public static final int APART = 1024;
    private static final int ROW = 1000;
    /** The height of the lowest floor, and how far from the plot's corner the ship's first cell is. */
    public static final int FLOOR = 64;
    private static final int IN = 4;
    /** A cell's size with one of each two walls: the next cell begins where this one ends. */
    public static final int ACROSS = 5, UP = 4;
    /** How many blocks high the bay door is in its wall: a doorway of {@link dev.primordia.core.voyage.ShipDoor#HIGH} with a lintel over it. */
    public static final int DOOR_HIGH = 3;
    /**
     * The cell a plot's corner is at. Never change these: what players put in their rooms stands where it was put, so a build space
     * that grows goes out before the corner, to {@link #LOW_X} and {@link #LOW_Z}.
     */
    public static final int CELL_X = -1, CELL_Z = -1;
    /** Where the first blocks of the biggest class's inside are, counted from the plot's corner: 0 or less. */
    public static final int LOW_X = (ShipClass.C.x0 - CELL_X) * ACROSS, LOW_Z = (ShipClass.C.z0 - CELL_Z) * ACROSS;
    /** The most blocks any ship's inside takes, over the biggest class: a bound to look through from {@link #LOW_X} on, not a wall. */
    public static final int WIDE = ShipClass.C.wide * ACROSS + 1, HIGH = ShipClass.C.high * UP + 1, LONG = ShipClass.C.length * ACROSS + 1;

    private static final Set<ModuleKind> ROOMS = EnumSet.of(ModuleKind.COCKPIT, ModuleKind.CABIN, ModuleKind.BAY_DOOR, ModuleKind.HOLD, ModuleKind.PEN,
            ModuleKind.REACTOR, ModuleKind.STATION, ModuleKind.COLLAR);
    private static final Side[] FLAT = {Side.FRONT, Side.RIGHT, Side.BACK, Side.LEFT};
    /** What has glass in its walls. */
    private static final Set<ModuleKind> GLASS = EnumSet.of(ModuleKind.COCKPIT, ModuleKind.CABIN, ModuleKind.PEN);

    /** One block of an inside. All but {@link #FREE} is the shell, which nobody breaks. */
    public enum Piece {
        /** A wall, by how high up it is. */
        WALL, WALL_LOW, WALL_HIGH,
        /** What is walked on, by the room above it; from below it is a ceiling. */
        DECK, DECK_COCKPIT, DECK_CABIN, DECK_HOLD, DECK_ENGINE,
        LIGHT, WINDOW, LADDER,
        /** The way out. */
        DOOR,
        /** Beside the door: says where the ship is. */
        DISPLAY,
        /** In the cockpit: takes you to the helm. */
        HELM,
        /** Beside the helm: a map of what is round the ship. Takes you to a seat beside the pilot. */
        DASH,
        /** Behind a dashboard. It does what that does. */
        SEAT,
        /** In the engine station: takes you to the engineer's seat. */
        CONSOLE,
        /** In each hold: opens the ship's own hold. */
        BAY,
        /** In the docking collar: leads to the ship you are docked to. */
        HATCH,
        /** In the reactor's room. For looks. */
        CORE,
        /** In the Quarters: the Ship's Nest. Says the ship's name and where it is. */
        NEST,
        /** A bunk for crew, in the Quarters and the Bunk room: two, one over the other. */
        BUNK,
        /** In the Galley: where the crew's food is kept, and the stove beside it. */
        LARDER, STOVE,
        /** In the Workshop: the Fitter's bench, a crafting grid; near it the hull is mended from iron. */
        BENCH,
        /** In the Gunnery: the gunner's desk, which seats whoever uses it at the guns. */
        GUN_DESK,
        /** In the Sick bay: the medic's station, whose screen shows how you mend aboard. */
        MEDIC,
        /** In the Engine room: the engine board, whose screen reads the drive's spool, the energy and the hull. */
        ENGINE_BOARD,
        /** In the Lab: the study bench, which tells how the survey of each creature aboard's world stands. */
        STUDY_BENCH,
        /** In the Chart room: the chart table, which opens the galaxy map for anyone aboard to read. */
        CHART_TABLE,
        /** In the Greenhouse: a bed that a plant from the hold grows in ({@link GrowBeds}). */
        PLANTER,
        /** One step of a stair between the decks of one module. */
        STEP,
        /** For looks, in parts fitted out one by one ({@link Fit}): a bank of gauges on a wall, and one that hangs from the ceiling. */
        SCREENS, OVERHEAD,
        /**
         * A post or strut from floor to ceiling, a railing, a low cabinet, a tall one, a lit table and a bench along a wall. The
         * counter and the table hold one thing put down on them, the cabinet opens the hold, and the bench can be sat on.
         */
        PILLAR, RAIL, COUNTER, CABINET, TABLE, COUCH,
        /** Where players put blocks of their own. */
        FREE;

        /** Whether someone may stand in it. */
        public boolean open() {
            return this == FREE || this == LADDER || this == SEAT;
        }
    }

    /** The lowest, north-western corner of a plot. */
    public record Corner(int x, int y, int z) {}

    /** The first block of the most any ship's inside takes: {@link #WIDE}, {@link #HIGH} and {@link #LONG} go on from here. */
    public static Corner low(int plot) {
        Corner c = corner(plot);
        return new Corner(c.x + LOW_X, c.y, c.z + LOW_Z);
    }

    /** What places in a ship's inside are counted from. */
    public static Corner corner(int plot) {
        if (plot < 1) throw new IllegalArgumentException("Plots start at 1: " + plot);
        return new Corner((plot - 1) % ROW * APART + IN, FLOOR, (plot - 1) / ROW * APART + IN);
    }

    /** The plot a place belongs to, or 0 for none. */
    public static int plotAt(int x, int z) {
        int half = APART / 2, col = Math.floorDiv(x + half, APART), row = Math.floorDiv(z + half, APART);
        return col < 0 || col >= ROW || row < 0 || row >= Integer.MAX_VALUE / ROW ? 0 : row * ROW + col + 1;
    }

    /** Where someone who comes in stands, counted from the corner, and which way they face: into the ship. */
    public record Entry(double x, double y, double z, float yaw) {}

    /** A place counted from a plot's corner. */
    public record Spot(int x, int y, int z) {}

    /**
     * A ship's inside: every block of it that is there, counted from its plot's corner. Empty for a ship with no bay door.
     *
     * @param hatch where someone who comes over from another ship stands, or null with no docking collar to walk to
     * @param facing which way the dashboards and seats look
     * @param posts where the ship's crew is seen at work
     * @param looks how the shell's blocks look, by the maker of the room they are of
     * @param kinds what each cell that is a {@link RoomKind} is, by the first corner of the cell
     */
    public record Shell(Map<Spot, Piece> pieces, Map<Spot, Side> facing, Entry entry, Entry hatch, int rooms, Posts posts, Map<Spot, Inside.Look> looks, Map<Spot, RoomKind> kinds) {
        /** The kind of room a place inside is in, if it is one of those to live aboard. */
        public java.util.Optional<RoomKind> kind(int dx, int dy, int dz) {
            return java.util.Optional.ofNullable(kinds.get(new Spot(Math.floorDiv(dx, ACROSS) * ACROSS, Math.floorDiv(dy, UP) * UP, Math.floorDiv(dz, ACROSS) * ACROSS)));
        }

        /** What is at a place, or null outside every room. */
        public Piece at(int dx, int dy, int dz) {
            return pieces.get(new Spot(dx, dy, dz));
        }

        public boolean none() {
            return pieces.isEmpty();
        }

        /** Every place a piece of this kind is, in no set order. */
        public List<Spot> all(Piece piece) {
            return pieces.entrySet().stream().filter(e -> e.getValue() == piece).map(Map.Entry::getKey).toList();
        }
    }

    /** Where whoever sits at the helm, beside it and at the engine station is seen, looking ahead. Any of them may be missing. */
    public record Posts(Entry helm, List<Entry> beside, Entry console) {}

    /** How high the pad of a seat is. */
    private static final double PAD = 5 / 16.0;

    /** One cell of a module: {@code heart} for the one with what the room is for in it. */
    private record Cell(Placed module, ModuleKind kind, RoomKind room, int x, int y, int z, boolean heart) {
        /** Whether it is one room with another beside it: the same kind, and the same room for a cabin. */
        boolean same(Cell o) {
            return o.kind == kind && o.room == room;
        }

        Spot spot() {
            return new Spot(x, y, z);
        }

        /** Whether it is no room, only a way between two. */
        boolean passage() {
            return !ROOMS.contains(kind);
        }

        /** A passage is two wide, but for one that is climbed through. */
        boolean narrow(Map<Spot, Cell> all) {
            return passage() && joined(all, this, Side.UP) == null && joined(all, this, Side.DOWN) == null;
        }

        Spot at(int dx, int dy, int dz) {
            return new Spot((x - CELL_X) * ACROSS + dx, y * UP + dy, (z - CELL_Z) * ACROSS + dz);
        }

        /** Someone at a wall of it, a step back and looking at it, {@code up} from the floor. */
        Entry facing(Side wall, int along, double up) {
            Spot s = by(wall, 2, along, 1);
            return new Entry(s.x + 0.5, s.y + up, s.z + 0.5, yaw(wall));
        }

        /** A place by one of its walls: how far in from it (0 is the wall), how far along it and how high. */
        Spot by(Side wall, int in, int along, int up) {
            return switch (wall) {
                case FRONT -> at(along, up, ACROSS - in);
                case BACK -> at(along, up, in);
                case RIGHT -> at(ACROSS - in, up, along);
                case LEFT -> at(in, up, along);
                default -> throw new IllegalArgumentException("Not a wall: " + wall);
            };
        }
    }

    /** The inside of a ship. The same modules in the same cells always give the same one. */
    public static Shell of(ShipLayout ship) {
        Map<Spot, Cell> every = new LinkedHashMap<>();
        Map<Spot, Cell> all = walked(ship), cells = all;
        List<Cell> doors = all.values().stream().filter(c -> c.kind == ModuleKind.BAY_DOOR && c.heart).toList();
        Map<Spot, Piece> out = new HashMap<>();
        for (Cell c : cells.values())
            for (int x = 0; x <= ACROSS; x++) for (int y = 0; y <= UP; y++) for (int z = 0; z <= ACROSS; z++) {
                boolean edge = x == 0 || y == 0 || z == 0 || x == ACROSS || y == UP || z == ACROSS;
                if (y == 0) out.put(c.at(x, y, z), deck(c.kind)); // over the ceiling of a room below
                else if (edge) out.putIfAbsent(c.at(x, y, z), y == UP ? Piece.DECK : y == 1 ? Piece.WALL_LOW : y == UP - 1 ? Piece.WALL_HIGH : Piece.WALL);
                else out.put(c.at(x, y, z), !c.narrow(all) ? Piece.FREE : y == 1 ? Piece.WALL_LOW : y == UP - 1 ? Piece.WALL_HIGH : Piece.WALL);
            }
        Map<Spot, Side> facing = new HashMap<>();
        Entry helm = null, console = null;
        List<Entry> beside = new ArrayList<>();
        for (Cell c : cells.values()) {
            Side ahead = c.kind == ModuleKind.COCKPIT ? c.module.open().filter(s -> s.y == 0).orElseGet(() -> bare(all, c)) : null;
            out.put(c.at(Lamps.X, UP, Lamps.Z), Piece.LIGHT);
            for (Side s : FLAT) {
                Cell n = joined(all, c, s);
                if (n != null) {
                    boolean one = n.same(c) && !c.passage();
                    if (c.narrow(all)) for (int in = 1; in <= 3; in++) for (int along = 2; along <= 3; along++) for (int up = 1; up < UP; up++) out.put(c.by(s, in, along, up), Piece.FREE);
                    for (int along = one ? 1 : 2; along <= (one ? 4 : 3); along++) for (int up = 1; up < UP; up++) out.put(c.by(s, 0, along, up), Piece.FREE);
                } else if (GLASS.contains(c.kind) && ship.at(c.x + s.x, c.y, c.z + s.z).isEmpty())
                    // From the floor up, so that the smallest body sees out; the whole wall ahead of the helm.
                    for (int along = s == ahead ? 1 : 2; along <= (s == ahead ? 4 : 3); along++) for (int up = 1; up < UP; up++) out.put(c.by(s, 0, along, up), Piece.WINDOW);
            }
            // Where four cells of one room meet no post is left standing.
            Cell right = joined(all, c, Side.RIGHT), front = joined(all, c, Side.FRONT);
            if (!c.passage() && right != null && front != null && right.same(c) && front.same(c)
                    && joined(all, right, Side.FRONT) instanceof Cell far && far.same(c) && joined(all, front, Side.RIGHT) == far)
                for (int up = 1; up < UP; up++) out.put(c.at(ACROSS, up, ACROSS), Piece.FREE);
            if (joined(all, c, Side.UP) instanceof Cell over && !(over.module == c.module && fitted(c))) for (int up = 1; up <= UP; up++) out.put(c.at(4, up, 4), Piece.LADDER);
            if (c.heart && !fitted(c)) switch (c.kind) {
                case COCKPIT -> {
                    panel(out, facing, c, ahead == null ? Side.LEFT : ahead, ahead == null ? 1 : 2, Piece.HELM);
                    // To each side of the two there is room to walk up to the glass: the smallest body can't see over them.
                    if (ahead != null) panel(out, facing, c, ahead, 3, Piece.DASH);
                    if (helm == null) {
                        Side to = ahead == null ? Side.LEFT : ahead;
                        helm = c.facing(to, ahead == null ? 1 : 2, PAD);
                        beside.addAll(ahead == null ? List.of(c.facing(to, 2, 0), c.facing(to, 3, 0)) : List.of(c.facing(to, 3, PAD), c.facing(to, 1, 0)));
                    }
                }
                case STATION -> {
                    Side wall = bare(all, c);
                    panel(out, facing, c, wall == null ? Side.LEFT : wall, wall == null ? 1 : 2, Piece.CONSOLE);
                    if (console == null) console = wall == null ? c.facing(Side.LEFT, 1, PAD) : c.facing(wall, 2, PAD);
                }
                case HOLD -> out.put(c.at(1, 1, 1), Piece.BAY);
                case REACTOR -> out.put(c.at(1, 1, 1), Piece.CORE);
                case CABIN -> {
                    if (c.room != null) furnish(out, facing, all, c);
                }
                default -> {}
            }
        }
        for (Cell c : cells.values()) if (c.heart && fitted(c)) {
            List<Entry> seats = fit(out, facing, all, c);
            if (c.kind != ModuleKind.COCKPIT || helm != null) continue;
            helm = seats.removeFirst();
            beside.addAll(seats);
        }
        Entry entry = null;
        for (Cell c : doors) {
            Side s = c.module.open().filter(o -> o.y == 0).orElse(Side.RIGHT);
            Entry in = way(out, c, s, Piece.DOOR, DOOR_HIGH);
            out.put(c.by(s, 0, 4, 2), Piece.DISPLAY);
            facing.put(c.by(s, 0, 4, 2), s.opposite()); // its screen looks into the room, as a wall's does
            if (entry == null) entry = in;
        }
        wallFor(out, cells);
        Map<Spot, RoomKind> kinds = new HashMap<>();
        for (Cell c : cells.values()) if (c.room != null) kinds.put(c.at(0, 0, 0), c.room);
        Entry hatch = null;
        for (Cell c : cells.values()) if (c.kind == ModuleKind.COLLAR && c.heart && hatch == null) hatch = way(out, c, c.module.open().filter(o -> o.y == 0).orElse(Side.RIGHT), Piece.HATCH, 2);
        return new Shell(Map.copyOf(out), Map.copyOf(facing), entry, hatch, cells.size(), new Posts(helm, List.copyOf(beside), console), Map.copyOf(looks(cells, out, facing)), Map.copyOf(kinds));
    }

    /** How each block of the shell looks: as the maker of its room fits rooms out. */
    private static Map<Spot, Inside.Look> looks(Map<Spot, Cell> cells, Map<Spot, Piece> out, Map<Spot, Side> facing) {
        Inside cockpit = cells.values().stream().filter(c -> c.kind == ModuleKind.COCKPIT).map(c -> own(c.module)).filter(java.util.Objects::nonNull).findFirst().orElse(Inside.PLAIN);
        Map<Spot, Inside.Look> looks = new HashMap<>();
        for (Cell c : cells.values()) {
            Inside style = own(c.module) == null ? cockpit : own(c.module);
            // Inside it, with the thick walls of a passage, and its furniture.
            for (int x = 1; x < ACROSS; x++) for (int y = 1; y < UP; y++) for (int z = 1; z < ACROSS; z++)
                if (out.get(c.at(x, y, z)) != Piece.FREE) looks.put(c.at(x, y, z), new Inside.Look(style, style, Inside.Detail.NONE, facing.getOrDefault(c.at(x, y, z), Side.BACK), 0));
            for (int x = 0; x <= ACROSS; x++) for (int z = 0; z <= ACROSS; z++) {
                Spot floor = c.at(x, 0, z), top = c.at(x, UP, z);
                Zone zone = Zone.of(c.kind, c.room);
                looks.merge(floor, new Inside.Look(style, style, Inside.Detail.NONE, Side.BACK, 0, zone), (was, now) -> new Inside.Look(style, was.other(), was.detail(), was.facing(), 0, zone));
                // Pipes run the length of the ceiling, to either side of the lamps.
                boolean pipes = (x == 1 || x == 4) && z > 0 && z < ACROSS && !c.passage() && out.get(top) != Piece.LIGHT && out.get(top) != Piece.LADDER;
                Inside.Look under = new Inside.Look(style, style, pipes ? c.kind == ModuleKind.COCKPIT || x == 1 ? Inside.Detail.PIPES : Inside.Detail.LOCKER : Inside.Detail.NONE, Side.BACK, 0);
                looks.merge(top, under, (was, now) -> new Inside.Look(was.style(), style, now.detail(), now.facing(), 0, was.zone()));
            }
            for (Side s : FLAT) for (int along = 0; along <= ACROSS; along++) for (int up = 1; up < UP; up++) {
                Spot at = c.by(s, 0, along, up);
                Inside.Look was = looks.get(at);
                if (was != null) {
                    if (was.facing() == s) looks.put(at, was.with(style)); // drawn for the room behind it
                    continue;
                }
                // As one looks at the wall from the room, along runs to the left at a front or a left wall and to the right at the others.
                boolean flips = s == Side.BACK || s == Side.RIGHT;
                Inside.Detail detail = Inside.Detail.NONE;
                int pane = 0;
                Piece piece = out.get(at);
                if (piece == Piece.WINDOW) {
                    boolean first = out.get(c.by(s, 0, along - 1, up)) != Piece.WINDOW, last = out.get(c.by(s, 0, along + 1, up)) != Piece.WINDOW;
                    pane = (first ? flips ? 2 : 0 : last ? flips ? 0 : 2 : 1) + 3 * (up - 1);
                } else if (along > 0 && along < ACROSS && (piece == Piece.WALL || piece == Piece.WALL_LOW || piece == Piece.WALL_HIGH)) {
                    if (along < 4 && out.get(c.by(s, 0, along + 1, up)) == Piece.FREE) detail = flips ? Inside.Detail.RIM_RIGHT : Inside.Detail.RIM_LEFT;
                    else if (along > 1 && out.get(c.by(s, 0, along - 1, up)) == Piece.FREE) detail = flips ? Inside.Detail.RIM_LEFT : Inside.Detail.RIM_RIGHT;
                    else if (!c.passage()) detail = fixed(c, s, along, up);
                }
                looks.put(at, new Inside.Look(style, style, detail, s.opposite(), pane));
            }
        }
        looks.keySet().removeIf(s -> !out.containsKey(s) || out.get(s) == Piece.FREE);
        screen(looks, cells, out, Inside.Detail.OUTSIDE, c -> c.kind == ModuleKind.BAY_DOOR);
        screen(looks, cells, out, Inside.Detail.CARGO, c -> c.kind == ModuleKind.HOLD);
        screen(looks, cells, out, Inside.Detail.JOURNEY, c -> c.room == RoomKind.QUARTERS);
        return looks;
    }

    /**
     * The Quarters have glass in every wall that nothing is beside, which leaves nowhere for their screen. With two such windows or
     * more, one that nothing stands before is a wall instead.
     */
    private static void wallFor(Map<Spot, Piece> out, Map<Spot, Cell> cells) {
        List<List<Spot>> glass = new ArrayList<>(), clear = new ArrayList<>();
        for (Cell c : cells.values()) if (c.room == RoomKind.QUARTERS) for (Side s : FLAT) {
            Piece at = out.get(c.by(s, 0, 2, 2));
            boolean free = out.get(c.by(s, 1, 2, 2)) == Piece.FREE && out.get(c.by(s, 1, 3, 2)) == Piece.FREE;
            if (at == Piece.WALL && out.get(c.by(s, 0, 3, 2)) == Piece.WALL && free) return; // there is one already
            if (at != Piece.WINDOW) continue;
            List<Spot> pane = new ArrayList<>();
            for (int along = 2; along <= 3; along++) for (int up = 1; up < UP; up++) pane.add(c.by(s, 0, along, up));
            glass.add(pane);
            if (free) clear.add(pane);
        }
        if (glass.size() < 2 || clear.isEmpty()) return;
        for (Spot s : clear.getFirst()) out.put(s, Math.floorMod(s.y, UP) == 1 ? Piece.WALL_LOW : Math.floorMod(s.y, UP) == UP - 1 ? Piece.WALL_HIGH : Piece.WALL);
    }

    /**
     * Puts a wall screen in the first room of its kind that has a bare stretch of wall for it, two blocks wide at eye height with
     * nothing before it. A ship has each once, so that no two tell the same; one with no such wall goes without.
     */
    private static void screen(Map<Spot, Inside.Look> looks, Map<Spot, Cell> cells, Map<Spot, Piece> out, Inside.Detail what, java.util.function.Predicate<Cell> in) {
        for (Cell c : cells.values()) {
            if (!in.test(c)) continue;
            for (Side s : FLAT) for (int from : new int[]{2, 1, 3}) {
                boolean bare = true;
                for (int along = from; along < from + 2; along++) {
                    Spot at = c.by(s, 0, along, 2);
                    Inside.Look look = looks.get(at);
                    bare &= out.get(at) == Piece.WALL && out.get(c.by(s, 1, along, 2)) == Piece.FREE && look != null && look.facing() == s.opposite()
                            && look.detail() != Inside.Detail.RIM_LEFT && look.detail() != Inside.Detail.RIM_RIGHT;
                }
                if (!bare) continue;
                for (int along = from; along < from + 2; along++) looks.computeIfPresent(c.by(s, 0, along, 2), (k, was) -> new Inside.Look(was.style(), was.other(), what, was.facing(), was.pane()));
                return;
            }
        }
    }

    /** Whether its file says what stands in it. */
    private static boolean fitted(Cell c) {
        return c.module.variant().filter(v -> !v.fit().isEmpty()).isPresent();
    }

    /**
     * Puts what a module's file has where it says, but for what would stand in a way through to another module or before a
     * ladder. A ladder of its own stands in nobody's way: it may go on from one that comes up from below. Returns where those who sit there are seen, whoever is at the helm first.
     */
    private static List<Entry> fit(Map<Spot, Piece> out, Map<Spot, Side> facing, Map<Spot, Cell> all, Cell heart) {
        Set<Spot> ways = new java.util.HashSet<>();
        for (Cell c : all.values()) if (c.module == heart.module) {
            for (Side s : FLAT) if (joined(all, c, s) instanceof Cell n && n.module != c.module) for (int along = 2; along <= 3; along++) for (int up = 1; up < UP; up++) ways.add(c.by(s, 1, along, up));
            for (Side s : new Side[]{Side.UP, Side.DOWN}) if (joined(all, c, s) instanceof Cell n && n.module != c.module) for (int up = 1; up < UP; up++) ways.addAll(List.of(c.at(4, up, 4), c.at(4, up, 3), c.at(3, up, 4)));
        }
        Map<Spot, Side> seats = new LinkedHashMap<>();
        Spot pilot = null;
        List<Fit> things = heart.module.variant().orElseThrow().fit();
        // What the room is for is always there: with a way through where its file has it, it stands in a corner that is clear.
        Map<Spot, Spot> moved = new HashMap<>();
        Set<Spot> given = new java.util.HashSet<>();
        if (heart.room != null) {
            Set<Spot> kept = new java.util.HashSet<>();
            for (Fit f : things) if (heart.room.pieces.contains(f.piece()) && !ways.contains(f.in(heart.module))) kept.add(foot(f.in(heart.module)));
            for (Fit f : things) if (heart.room.pieces.contains(f.piece()) && ways.contains(f.in(heart.module))) moved.computeIfAbsent(foot(f.in(heart.module)), k -> {
                for (Cell c : all.values()) if (c.module == heart.module) for (Spot s : new Spot[]{c.at(1, 1, 1), c.at(4, 1, 1), c.at(1, 1, 4), c.at(4, 1, 4)})
                    if (!ways.contains(s) && kept.add(s)) return s;
                return k;
            });
            kept.addAll(moved.values());
            for (Fit f : things) if (!heart.room.pieces.contains(f.piece()) && kept.contains(foot(f.in(heart.module)))) given.add(f.in(heart.module));
        }
        for (Fit f : things) {
            Spot at = f.in(heart.module);
            if (heart.room != null && heart.room.pieces.contains(f.piece()) && moved.get(foot(at)) instanceof Spot to) at = new Spot(to.x, at.y, to.z);
            if (given.contains(at) && !heart.room.pieces.contains(f.piece())) continue;
            boolean deck = f.y() % UP == 0;
            if (!out.containsKey(at) || !deck && (out.get(at) != Piece.FREE && f.piece() != Piece.HELM || ways.contains(at) && f.piece() != Piece.HELM && f.piece() != Piece.LADDER)) continue;
            Side to = f.to(heart.module);
            out.put(at, f.piece());
            if (f.piece() == Piece.FREE || f.piece() == Piece.LADDER) continue;
            facing.put(at, to);
            if (f.piece() == Piece.HELM) pilot = new Spot(at.x - to.x, at.y, at.z - to.z);
            if (f.piece() == Piece.SEAT) seats.put(at, to);
        }
        List<Entry> crew = new ArrayList<>();
        for (Map.Entry<Spot, Side> e : seats.entrySet()) {
            Spot s = e.getKey();
            Entry sits = new Entry(s.x + 0.5, s.y + PAD, s.z + 0.5, yaw(e.getValue()));
            if (s.equals(pilot)) crew.addFirst(sits);
            else crew.add(sits);
        }
        return crew;
    }

    /** The place on the floor below one. */
    private static Spot foot(Spot s) {
        return new Spot(s.x, Math.floorDiv(s.y, UP) * UP + 1, s.z);
    }

    private static float yaw(Side to) {
        return switch (to) {
            case BACK -> 180;
            case RIGHT -> -90;
            case LEFT -> 90;
            default -> 0;
        };
    }

    /** Whose inside a module has, or null for nobody's. */
    private static Inside own(Placed p) {
        return p.variant().map(ModuleVariant::inside).orElse(null);
    }

    /** What is fixed at a place on a room's wall, by what the room is for. The same place always has the same. */
    private static Inside.Detail fixed(Cell c, Side wall, int along, int up) {
        if (up == 3) return Inside.Detail.PIPES; // along the top of every wall
        int pick = Math.floorMod(c.x * 7 + c.y * 5 + c.z * 11 + wall.ordinal() * 3 + along * 13, 6);
        boolean ends = along == 1 || along == 4;
        Inside.Detail kept = wall == Side.LEFT || wall == Side.RIGHT ? Inside.Detail.SHELF : Inside.Detail.PICTURE; // never two alike in a corner
        return switch (c.kind) {
            case COCKPIT -> up == 2 ? ends && pick < 2 ? Inside.Detail.LOCKER : pick < 4 ? kept : Inside.Detail.NONE : pick < 4 ? Inside.Detail.LOCKER : Inside.Detail.NONE;
            case REACTOR, STATION -> up == 2 && !ends ? Inside.Detail.PIPES : pick < 4 ? Inside.Detail.PIPES : Inside.Detail.LOCKER;
            case HOLD, BAY_DOOR, COLLAR -> pick == 0 ? Inside.Detail.PIPES : up == 1 && pick < 3 ? Inside.Detail.LOCKER : Inside.Detail.NONE;
            default -> up == 2 ? pick < 2 ? kept : pick < 4 ? Inside.Detail.LOCKER : Inside.Detail.NONE : pick < 3 ? Inside.Detail.LOCKER : Inside.Detail.NONE;
        };
    }

    /**
     * A room's pieces, at the middle of its back wall (a wall with no way through), facing in: the first where the Helm would
     * be, the rest beside it. Bunks go two high. With every wall open they go in the corners, clear of the doorways. Nothing
     * goes on top of a ladder that comes up from the room below.
     */
    private static void furnish(Map<Spot, Piece> out, Map<Spot, Side> facing, Map<Spot, Cell> all, Cell c) {
        Side wall = bare(all, c);
        List<int[]> spots = new ArrayList<>(); // along, up
        int[] order = wall == null ? new int[]{1, 4} : new int[]{2, 3, 1, 4};
        for (int along : order) {
            spots.add(new int[]{along, 1});
            spots.add(new int[]{along, 2});
        }
        Side to = wall == null ? Side.LEFT : wall;
        Spot ladder = joined(all, c, Side.DOWN) == null ? null : c.at(4, 1, 4);
        int next = 0;
        if (wall == null && c.room == RoomKind.GREENHOUSE) {
            // Its third bed goes across from the first two, where no four blocks in a row are free.
            Spot s = c.by(Side.RIGHT, 1, 1, 1);
            if (out.get(s) == Piece.FREE) {
                out.put(s, Piece.PLANTER);
                facing.put(s, Side.RIGHT);
            }
        }
        for (int i = 0; i < c.room.pieces.size(); i++) {
            Piece piece = c.room.pieces.get(i);
            while (next < spots.size()) {
                int[] at = spots.get(next++);
                Spot s = c.by(to, 1, at[0], at[1]);
                // Only a bunk goes over another bunk; nothing else is put up high.
                boolean high = at[1] == 2;
                if (high && (piece != Piece.BUNK || out.get(c.by(to, 1, at[0], 1)) != Piece.BUNK)) continue;
                if (!high && out.get(c.by(to, 1, at[0], 2)) != Piece.FREE) continue;
                if (out.get(s) != Piece.FREE || foot(s).equals(ladder)) continue;
                out.put(s, piece);
                facing.put(s, to);
                break;
            }
        }
    }

    /** The modules that can be walked to from a bay door, passages through trusses and the like with them. */
    public static List<Placed> walked(ShipLayout ship, boolean roomsOnly) {
        return walked(ship).values().stream().filter(c -> !roomsOnly || !c.passage()).map(Cell::module).distinct().toList();
    }

    private static Map<Spot, Cell> walked(ShipLayout ship) {
        Map<Spot, Cell> every = new LinkedHashMap<>();
        for (Placed p : ship.modules()) p.variant().ifPresent(v -> {
            Placed h = p.heart();
            for (ShipLayout.Cell c : p.cells()) every.put(new Spot(c.x(), c.y(), c.z()), new Cell(p, v.kind(), v.room(), c.x(), c.y(), c.z(), c.x() == h.x() && c.y() == h.y() && c.z() == h.z()));
        });
        return walked(every, every.values().stream().filter(c -> c.kind == ModuleKind.BAY_DOOR).toList());
    }

    /**
     * What can be walked to from a door. Rooms that join open into each other. One that is joined to the rest only by a truss, a
     * tank or an engine has a passage through that, by the shortest way: nobody is shut out of their own cockpit.
     */
    private static Map<Spot, Cell> walked(Map<Spot, Cell> every, List<Cell> doors) {
        Map<Spot, Cell> in = new LinkedHashMap<>();
        Deque<Cell> next = new ArrayDeque<>(doors);
        while (!next.isEmpty()) {
            while (!next.isEmpty()) {
                Cell c = next.poll();
                if (in.putIfAbsent(c.spot(), c) != null || c.passage()) continue;
                for (Side s : Side.values()) if (joined(every, c, s) instanceof Cell n && !n.passage()) next.add(n);
            }
            Map<Spot, Cell> from = new HashMap<>();
            Deque<Cell> far = new ArrayDeque<>(in.values());
            while (!far.isEmpty() && next.isEmpty()) {
                Cell c = far.poll();
                for (Side s : Side.values()) {
                    if (!(joined(every, c, s) instanceof Cell n) || in.containsKey(n.spot()) || from.putIfAbsent(n.spot(), c) != null) continue;
                    far.add(n);
                    if (n.passage()) continue;
                    for (Cell at = n; at != null; at = from.get(at.spot())) next.add(at);
                    break;
                }
            }
        }
        return in;
    }

    /** Puts a dashboard at a wall of a room, with a seat before it. */
    private static void panel(Map<Spot, Piece> out, Map<Spot, Side> facing, Cell c, Side wall, int along, Piece piece) {
        Spot at = c.by(wall, 1, along, 1), seat = c.by(wall, 2, along, 1);
        out.put(at, piece);
        out.put(seat, Piece.SEAT);
        facing.put(at, wall);
        facing.put(seat, wall);
    }

    private static Piece deck(ModuleKind kind) {
        return switch (kind) {
            case COCKPIT -> Piece.DECK_COCKPIT;
            case CABIN, PEN -> Piece.DECK_CABIN;
            case HOLD, BAY_DOOR -> Piece.DECK_HOLD;
            case REACTOR, STATION -> Piece.DECK_ENGINE;
            default -> Piece.DECK;
        };
    }

    /** Puts a way out, two wide and two high, in a wall of a room. Returns where someone who comes in by it stands. */
    private static Entry way(Map<Spot, Piece> out, Cell c, Side s, Piece piece, int high) {
        for (int along = 2; along <= 3; along++) for (int up = 1; up <= high; up++) out.put(c.by(s, 0, along, up), piece);
        Spot a = c.by(s, 1, 2, 1), b = c.by(s, 1, 3, 1);
        return new Entry((a.x + b.x) / 2.0 + 0.5, a.y, (a.z + b.z) / 2.0 + 0.5, switch (s) {
            case FRONT -> 180;
            case RIGHT -> 90;
            case LEFT -> -90;
            default -> 0;
        });
    }

    /** The room on a side of a room that it has a way into, or null: both modules must join there. */
    private static Cell joined(Map<Spot, Cell> all, Cell c, Side s) {
        Cell n = all.get(new Spot(c.x + s.x, c.y + s.y, c.z + s.z));
        return n != null && n.module == c.module ? n : n != null && c.module.joins(s) && n.module.joins(s.opposite()) ? n : null;
    }

    /** A wall of a room with no way through it, or null. */
    private static Side bare(Map<Spot, Cell> all, Cell c) {
        for (Side s : FLAT) if (joined(all, c, s) == null) return s;
        return null;
    }
}
