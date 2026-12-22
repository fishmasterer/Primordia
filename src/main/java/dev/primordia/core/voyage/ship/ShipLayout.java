package dev.primordia.core.voyage.ship;

import dev.primordia.core.voyage.BeltRules;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipDesign;
import dev.primordia.core.voyage.ShipPart;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * A ship as it is built in the Shipyard: modules on a grid, the tools on its belt in order, a name and paint.
 * Immutable. Saved on the owner's {@link dev.primordia.core.voyage.ShipRecord} and on the ship's body as one line
 * ({@link #encode}), which is also the share code players paste to each other.
 *
 * <p>A layout may be unfit to fly ({@link FlightCheck}): the Shipyard edits one step by step. Two layouts with the same
 * modules in the same cells are equal whatever order they were placed in.
 */
public record ShipLayout(String name, List<Placed> modules, List<ShipPart> belt, int hullPaint, int trimPaint) {
    /** The column down the middle of every ship, which the mirror turns about. */
    public static final int MIDDLE = 2;
    /** A cell's side in pixels, 16 to a block: two blocks. Everything that measures a ship asks this. */
    public static final int PIXELS = 32;
    /** Pixels to a sixteenth of a cell, which module files count in. */
    public static final int SCALE = PIXELS / 16;
    /** The most characters a share code may have. */
    public static final int MAX_CODE = 3000;

    /** A paint left alone: white plates, and trim in the owner's species colour. */
    public static final int STOCK = ShipDesign.STOCK;
    /** The module that is also a tool: fitting it puts the Ward shield on the belt, and taking it off removes it. */
    public static final String WARD = ShipPart.WARD_SHIELD.id;

    /**
     * A module in its cell.
     *
     * @param turn quarter turns to the right, 0 to 3
     * @param flip mirrored left to right, before it is turned
     */
    public record Placed(String id, int x, int y, int z, int turn, boolean flip) {
        public Placed {
            id = Modules.shortId(id);
            turn = Math.floorMod(turn, 4);
        }

        public Placed(String id, int x, int y, int z) {
            this(id, x, y, z, 0, false);
        }

        public Optional<ModuleVariant> variant() {
            return Modules.get(id);
        }

        /** Whether another module can snap onto this side of it. */
        public boolean joins(Side world) {
            return variant().map(v -> v.joins().stream().anyMatch(s -> s.placed(turn, flip) == world)).orElse(false);
        }

        /** The side that must stay clear, as it is placed. */
        public Optional<Side> open() {
            return variant().map(ModuleVariant::open).map(s -> s.placed(turn, flip));
        }

        public boolean at(int cx, int cy, int cz) {
            return x == cx && y == cy && z == cz;
        }

        /** The same module on the other side of the ship. */
        public Placed mirrored() {
            return new Placed(id, 2 * MIDDLE - x, y, z, -turn, !flip);
        }

        public Placed to(int nx, int ny, int nz, int nTurn, boolean nFlip) {
            return new Placed(id, nx, ny, nz, nTurn, nFlip);
        }
    }

    public ShipLayout {
        name = ShipDesign.cleanName(name, null);
        modules = modules.stream().sorted(Comparator.comparingInt(Placed::y).thenComparingInt(Placed::z).thenComparingInt(Placed::x)).toList();
        belt = belted(belt, modules.stream().anyMatch(m -> Modules.base(m.id()).equals(WARD)));
        hullPaint = hullPaint < 0 ? STOCK : hullPaint & 0xFFFFFF;
        trimPaint = trimPaint < 0 ? STOCK : trimPaint & 0xFFFFFF;
    }

    private static List<ShipPart> belted(List<ShipPart> belt, boolean ward) {
        List<ShipPart> out = new ArrayList<>(belt);
        if (!ward) out.removeIf(p -> p == ShipPart.WARD_SHIELD);
        else if (!out.contains(ShipPart.WARD_SHIELD)) out.add(ShipPart.WARD_SHIELD);
        return List.copyOf(out);
    }

    /** Nothing built yet. */
    public static ShipLayout empty(String name) {
        return new ShipLayout(name, List.of(), List.of(), STOCK, STOCK);
    }

    /** One of the three ships every pad knows how to start from. */
    public static ShipLayout starter(Hull h) {
        return Starters.of(h);
    }

    /** A design from before modules, as modules: its hull's starter ship with its own parts, belt, name and paint. */
    public static ShipLayout from(ShipDesign d) {
        return Starters.from(d);
    }

    // ---- looking ----------------------------------------------------------------------------------------------

    public Optional<Placed> at(int x, int y, int z) {
        for (Placed p : modules) if (p.at(x, y, z)) return Optional.of(p);
        return Optional.empty();
    }

    /** The class its reactor makes it, or the smallest with none. */
    public ShipClass shipClass() {
        return of(ModuleKind.REACTOR).stream().map(p -> p.variant().orElseThrow().shipClass()).max(Comparator.naturalOrder()).orElse(ShipClass.A);
    }

    /** Every module of a kind, from the bottom, the back and the left. */
    public List<Placed> of(ModuleKind k) {
        return modules.stream().filter(p -> p.variant().map(v -> v.kind() == k).orElse(false)).toList();
    }

    public int count(String id) {
        return (int) modules.stream().filter(p -> p.id().equals(id)).count();
    }

    /** How many there are of a module and of every maker's version of it. */
    public int countAll(String base) {
        return (int) modules.stream().filter(p -> Modules.base(p.id()).equals(base)).count();
    }

    /** Whether a part from before modules is aboard: as a module, or as a tool on the belt. */
    public boolean has(ShipPart p) {
        return belt.contains(p) || modules.stream().anyMatch(m -> Modules.base(m.id()).equals(p.id));
    }

    /** The tool in belt slot {@code i}, or null. */
    public ShipPart onBelt(int i) {
        return i >= 0 && i < belt.size() ? belt.get(i) : null;
    }

    // ---- changing ---------------------------------------------------------------------------------------------

    private ShipLayout with(List<Placed> next) {
        return new ShipLayout(name, next, belt, hullPaint, trimPaint);
    }

    public ShipLayout withName(String n) {
        return new ShipLayout(n, modules, belt, hullPaint, trimPaint);
    }

    public ShipLayout withPaint(int hullRgb, int trimRgb) {
        return new ShipLayout(name, modules, belt, hullRgb, trimRgb);
    }

    /** With {@code p} in its cell; what stood there goes. */
    public ShipLayout place(Placed p) {
        List<Placed> next = new ArrayList<>(modules);
        next.removeIf(m -> m.at(p.x(), p.y(), p.z()));
        next.add(p);
        return with(next);
    }

    public ShipLayout remove(Placed p) {
        return with(modules.stream().filter(m -> !m.equals(p)).toList());
    }

    /** With belt slot {@code i} holding {@code p} (null empties it, and the rest move up). */
    public ShipLayout withBelt(int i, ShipPart p) {
        List<ShipPart> next = new ArrayList<>(belt);
        if (i >= 0 && i < next.size()) {
            if (p == null) next.remove(i);
            else next.set(i, p);
        } else if (p != null) next.add(p);
        return new ShipLayout(name, modules, next, hullPaint, trimPaint);
    }

    /**
     * With a part fitted the way the old Ship Editor did it: a drive, cell or bay takes the place of the one aboard, a
     * tool goes on the end of the belt, and anything else on the first free spot it can join.
     */
    public ShipLayout with(ShipPart p) {
        if (p.slot == ShipPart.Slot.BELT && p != ShipPart.WARD_SHIELD) return withBelt(belt.size(), p);
        for (Placed m : modules)
            if (p.slot != ShipPart.Slot.TOOL && ShipPart.byId(Modules.base(m.id())).filter(old -> old.slot == p.slot && old != ShipPart.WARD_SHIELD).isPresent())
                return place(new Placed(p.id, m.x(), m.y(), m.z(), m.turn(), m.flip()));
        return Snap.best(this, p.id).map(this::place).orElse(this);
    }

    // ---- the share code ---------------------------------------------------------------------------------------

    /**
     * One line: {@code m1|name|hull paint,trim paint|tool,tool|module=cells;module=cells}. A cell is three digits, across,
     * up and along (9 is the cell before 0, which the bigger classes have), with a fourth when the module is turned or flipped (the turns, plus 4 if flipped).
     */
    public String encode() {
        StringBuilder b = new StringBuilder("m1|").append(name).append('|').append(hex(hullPaint)).append(',').append(hex(trimPaint)).append('|')
                .append(String.join(",", belt.stream().map(p -> p.id).toList())).append('|');
        Set<String> done = new java.util.LinkedHashSet<>();
        for (Placed p : modules) done.add(p.id());
        String gap = "";
        for (String id : done) {
            b.append(gap).append(id).append('=');
            String comma = "";
            for (Placed p : modules) {
                if (!p.id().equals(id)) continue;
                b.append(comma).append(digit(p.x())).append(digit(p.y())).append(digit(p.z()));
                int way = p.turn() + (p.flip() ? 4 : 0);
                if (way > 0) b.append(way);
                comma = ",";
            }
            gap = ";";
        }
        return b.toString();
    }

    /**
     * Reads a line from {@link #encode}, or a design from before modules, which becomes its modules. A module nobody knows
     * is kept: the flight check names it, and it comes back if its datapack does.
     */
    public static Optional<ShipLayout> decode(String s) {
        if (s == null) return Optional.empty();
        s = s.strip();
        if (s.length() > MAX_CODE) return Optional.empty();
        if (!s.startsWith("m1|")) return ShipDesign.decode(s).map(ShipLayout::from);
        String[] f = s.split("\\|", -1);
        if (f.length != 5) return Optional.empty();
        String[] c = f[2].split(",", -1);
        if (c.length != 2) return Optional.empty();
        Optional<Integer> hp = ShipDesign.unhex(c[0]), tp = ShipDesign.unhex(c[1]);
        if (hp.isEmpty() || tp.isEmpty()) return Optional.empty();
        List<ShipPart> belt = new ArrayList<>();
        if (!f[3].isEmpty()) for (String id : f[3].split(",", -1)) {
            Optional<ShipPart> p = ShipPart.byId(id).filter(x -> x.slot == ShipPart.Slot.BELT);
            if (p.isEmpty()) return Optional.empty();
            belt.add(p.get());
        }
        if (belt.size() > BeltRules.MAX_SLOTS) return Optional.empty();
        List<Placed> modules = new ArrayList<>();
        Set<String> taken = new HashSet<>();
        if (!f[4].isEmpty()) for (String group : f[4].split(";", -1)) {
            int eq = group.indexOf('=');
            if (eq <= 0 || !group.substring(0, eq).matches("[a-z0-9_.-]+(:[a-z0-9_./-]+)?")) return Optional.empty();
            for (String cell : group.substring(eq + 1).split(",", -1)) {
                if (!cell.matches("[0-9]{3}[1-7]?") || !taken.add(cell.substring(0, 3))) return Optional.empty();
                int way = cell.length() > 3 ? cell.charAt(3) - '0' : 0;
                modules.add(new Placed(group.substring(0, eq), number(cell.charAt(0)), number(cell.charAt(1)), number(cell.charAt(2)), way & 3, way >= 4));
            }
        }
        return Optional.of(new ShipLayout(f[1], modules, belt, hp.get(), tp.get()));
    }

    private static int digit(int at) {
        return Math.floorMod(at, 10);
    }

    private static int number(char c) {
        return c == '9' ? -1 : c - '0';
    }

    private static String hex(int paint) {
        return paint < 0 ? "-" : String.format(Locale.ROOT, "%06x", paint);
    }
}
