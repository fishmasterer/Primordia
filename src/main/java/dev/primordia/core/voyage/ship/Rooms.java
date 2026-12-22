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
    /** The most blocks any ship's inside takes, over the biggest class: a bound to look through, not a wall. */
    public static final int WIDE = ShipClass.C.wide * ACROSS + 1, HIGH = ShipClass.C.high * UP + 1, LONG = ShipClass.C.length * ACROSS + 1;

    private static final Set<ModuleKind> ROOMS = EnumSet.of(ModuleKind.COCKPIT, ModuleKind.CABIN, ModuleKind.BAY_DOOR, ModuleKind.HOLD, ModuleKind.PEN,
            ModuleKind.REACTOR, ModuleKind.STATION, ModuleKind.COLLAR);
    private static final Side[] FLAT = {Side.FRONT, Side.RIGHT, Side.BACK, Side.LEFT};
    /** What has glass in its walls. */
    private static final Set<ModuleKind> GLASS = EnumSet.of(ModuleKind.COCKPIT, ModuleKind.CABIN, ModuleKind.PEN);

    /** One block of an inside. All but {@link #FREE} is the shell, which nobody breaks. */
    public enum Piece {
        WALL, LIGHT, WINDOW, LADDER,
        /** The way out. */
        DOOR,
        /** Beside the door: says where the ship is. */
        DISPLAY,
        /** In the cockpit: takes you to the helm. */
        HELM,
        /** In the engine station: takes you to the engineer's seat. */
        CONSOLE,
        /** In each hold: opens the ship's own hold. */
        BAY,
        /** In the docking collar: leads to the ship you are docked to. */
        HATCH,
        /** In the reactor's room. For looks. */
        CORE,
        /** Where players put blocks of their own. */
        FREE
    }

    /** The lowest, north-western corner of a plot. */
    public record Corner(int x, int y, int z) {}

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
     * @param posts where the ship's crew is seen at work
     */
    public record Shell(Map<Spot, Piece> pieces, Entry entry, Entry hatch, int rooms, Posts posts) {
        /** What is at a place, or null outside every room. */
        public Piece at(int dx, int dy, int dz) {
            return pieces.get(new Spot(dx, dy, dz));
        }

        public boolean none() {
            return pieces.isEmpty();
        }
    }

    /** Where whoever sits at the helm, beside it and at the engine station is seen, looking ahead. Any of them may be missing. */
    public record Posts(Entry helm, List<Entry> beside, Entry console) {}

    private record Cell(Placed module, ModuleKind kind) {
        Spot at(int dx, int dy, int dz) {
            return new Spot((module.x() - ShipClass.C.x0) * ACROSS + dx, module.y() * UP + dy, (module.z() - ShipClass.C.z0) * ACROSS + dz);
        }

        /** Someone at a wall of it, a step back and looking at it. */
        Entry facing(Side wall, int along) {
            Spot s = by(wall, 2, along, 1);
            return new Entry(s.x + 0.5, s.y, s.z + 0.5, switch (wall) {
                case BACK -> 180;
                case RIGHT -> -90;
                case LEFT -> 90;
                default -> 0;
            });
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
        Map<Spot, Cell> all = new LinkedHashMap<>();
        for (Placed p : ship.modules()) p.variant().filter(v -> ROOMS.contains(v.kind())).ifPresent(v -> all.put(new Spot(p.x(), p.y(), p.z()), new Cell(p, v.kind())));
        // What can be walked to from a door.
        Map<Spot, Cell> cells = new LinkedHashMap<>();
        Deque<Cell> next = new ArrayDeque<>();
        List<Cell> doors = new ArrayList<>();
        for (Cell c : all.values()) if (c.kind == ModuleKind.BAY_DOOR) doors.add(c);
        next.addAll(doors);
        while (!next.isEmpty()) {
            Cell c = next.poll();
            if (cells.putIfAbsent(new Spot(c.module.x(), c.module.y(), c.module.z()), c) != null) continue;
            for (Side s : Side.values()) if (joined(all, c, s) instanceof Cell n) next.add(n);
        }
        Map<Spot, Piece> out = new HashMap<>();
        for (Cell c : cells.values())
            for (int x = 0; x <= ACROSS; x++) for (int y = 0; y <= UP; y++) for (int z = 0; z <= ACROSS; z++) {
                boolean edge = x == 0 || y == 0 || z == 0 || x == ACROSS || y == UP || z == ACROSS;
                if (edge) out.putIfAbsent(c.at(x, y, z), Piece.WALL);
                else out.put(c.at(x, y, z), Piece.FREE);
            }
        Entry helm = null, console = null;
        List<Entry> beside = new ArrayList<>();
        for (Cell c : cells.values()) {
            Side ahead = c.kind == ModuleKind.COCKPIT ? c.module.open().filter(s -> s.y == 0).orElseGet(() -> bare(all, c)) : null;
            out.put(c.at(3, UP, 2), Piece.LIGHT);
            for (Side s : FLAT) {
                Cell n = joined(all, c, s);
                if (n != null) {
                    boolean one = n.kind == c.kind;
                    for (int along = one ? 1 : 2; along <= (one ? 4 : 3); along++) for (int up = 1; up < UP; up++) out.put(c.by(s, 0, along, up), Piece.FREE);
                } else if (GLASS.contains(c.kind) && ship.at(c.module.x() + s.x, c.module.y(), c.module.z() + s.z).isEmpty())
                    // From the floor up, so that the smallest body sees out; the whole wall ahead of the helm.
                    for (int along = s == ahead ? 1 : 2; along <= (s == ahead ? 4 : 3); along++) for (int up = 1; up < UP; up++) out.put(c.by(s, 0, along, up), Piece.WINDOW);
            }
            // Where four cells of one room meet no post is left standing.
            Cell right = joined(all, c, Side.RIGHT), front = joined(all, c, Side.FRONT);
            if (right != null && front != null && right.kind == c.kind && front.kind == c.kind
                    && joined(all, right, Side.FRONT) instanceof Cell far && far.kind == c.kind && joined(all, front, Side.RIGHT) == far)
                for (int up = 1; up < UP; up++) out.put(c.at(ACROSS, up, ACROSS), Piece.FREE);
            if (joined(all, c, Side.UP) != null) for (int up = 1; up <= UP; up++) out.put(c.at(4, up, 4), Piece.LADDER);
            switch (c.kind) {
                case COCKPIT -> {
                    out.put(ahead == null ? c.at(1, 1, 1) : c.by(ahead, 1, 2, 1), Piece.HELM);
                    if (helm == null) {
                        Side to = ahead == null ? Side.LEFT : ahead;
                        helm = ahead == null ? c.facing(to, 1) : c.facing(to, 2);
                        beside.addAll(ahead == null ? List.of(c.facing(to, 2), c.facing(to, 3)) : List.of(c.facing(to, 3), c.facing(to, 1)));
                    }
                }
                case STATION -> {
                    Side wall = bare(all, c);
                    out.put(wall == null ? c.at(1, 1, 1) : c.by(wall, 1, 2, 1), Piece.CONSOLE);
                    if (console == null) console = wall == null ? c.facing(Side.LEFT, 1) : c.facing(wall, 2);
                }
                case HOLD -> out.put(c.at(1, 1, 1), Piece.BAY);
                case REACTOR -> out.put(c.at(1, 1, 1), Piece.CORE);
                default -> {}
            }
        }
        Entry entry = null;
        for (Cell c : doors) {
            Side s = c.module.open().filter(o -> o.y == 0).orElse(Side.RIGHT);
            Entry in = way(out, c, s, Piece.DOOR);
            out.put(c.by(s, 0, 4, 2), Piece.DISPLAY);
            if (entry == null) entry = in;
        }
        Entry hatch = null;
        for (Cell c : cells.values()) if (c.kind == ModuleKind.COLLAR && hatch == null) hatch = way(out, c, c.module.open().filter(o -> o.y == 0).orElse(Side.RIGHT), Piece.HATCH);
        return new Shell(Map.copyOf(out), entry, hatch, cells.size(), new Posts(helm, List.copyOf(beside), console));
    }

    /** Puts a way out, two wide and two high, in a wall of a room. Returns where someone who comes in by it stands. */
    private static Entry way(Map<Spot, Piece> out, Cell c, Side s, Piece piece) {
        for (int along = 2; along <= 3; along++) for (int up = 1; up <= 2; up++) out.put(c.by(s, 0, along, up), piece);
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
        Cell n = all.get(new Spot(c.module.x() + s.x, c.module.y() + s.y, c.module.z() + s.z));
        return n != null && c.module.joins(s) && n.module.joins(s.opposite()) ? n : null;
    }

    /** A wall of a room with no way through it, or null. */
    private static Side bare(Map<Spot, Cell> all, Cell c) {
        for (Side s : FLAT) if (joined(all, c, s) == null) return s;
        return null;
    }
}
