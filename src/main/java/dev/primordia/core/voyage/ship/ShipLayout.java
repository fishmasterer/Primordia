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
public record ShipLayout(String name, List<Placed> modules, List<ShipPart> belt, int hullPaint, int trimPaint, int glowPaint, List<Coat> coats) {
    /** The column down the middle of every ship, which the mirror turns about. */
    public static final int MIDDLE = 2;
    /**
     * A cell in pixels, 16 to a block: four blocks across and along, and two high, wide and flat as the cells are of the games whose
     * ships people build again here. Everything that measures a ship asks these. Module files count in sixteenths of a cell either way.
     */
    public static final int WIDE = 64, HIGH = 32;
    /** The same in blocks. */
    public static final double ACROSS = WIDE / 16.0, UP = HIGH / 16.0;
    /** How much taller a vehicle is drawn than a ship of the same cells: a vehicle's are as high as they are wide. */
    public static final float VEHICLE_TALL = WIDE / (float) HIGH;
    /** Pixels to one that a belt tool's or a vehicle part's shape is drawn in. */
    public static final int SCALE = 2;

    /** A cell's size in pixels one way: 1 is up. */
    public static int side(int axis) {
        return axis == 1 ? HIGH : WIDE;
    }
    /** The most characters a share code may have: a ship of some hundreds of modules fits. A design that needs more is refused wherever one is taken. */
    public static final int MAX_CODE = 8000;

    /** A paint left alone: white plates, and trim in the owner's species colour. */
    public static final int STOCK = ShipDesign.STOCK;
    /** The module that is also a tool: fitting it puts the Ward shield on the belt, and taking it off removes it. */
    public static final String WARD = ShipPart.WARD_SHIELD.id;

    /** The most cells that may have a paint of their own. */
    public static final int MAX_COATS = 64;

    /**
     * A section painted its own way: the module in this cell takes these plates, trim and glow in place of the ship's.
     * {@link #STOCK} in any of them leaves that one as the ship has it.
     */
    public record Coat(int x, int y, int z, int plates, int trim, int glow) {
        public Coat {
            plates = plates < 0 ? STOCK : plates & 0xFFFFFF;
            trim = trim < 0 ? STOCK : trim & 0xFFFFFF;
            glow = glow < 0 ? STOCK : glow & 0xFFFFFF;
        }

        public boolean at(int cx, int cy, int cz) {
            return x == cx && y == cy && z == cz;
        }

        /** Whether it changes nothing. */
        public boolean plain() {
            return plates == STOCK && trim == STOCK && glow == STOCK;
        }

        public Coat to(int nx, int ny, int nz) {
            return new Coat(nx, ny, nz, plates, trim, glow);
        }
    }

    /** What a module is painted, all three settled: the section's own where it has one, else the ship's, else what comes with it. */
    public record Colours(int plates, int trim, int glow) {}

    /** One cell of the build space. */
    public record Cell(int x, int y, int z) {
        public Cell to(Side s) {
            return new Cell(x + s.x, y + s.y, z + s.z);
        }
    }

    /** A build space: its first cell across and along, and how many cells it has. Its floor is at 0. */
    public record Space(int x0, int z0, int wide, int high, int length) {
        /** One for every vehicle. Its cells are a block a side, where a ship's are two. */
        public static final Space VEHICLE = new Space(0, 0, 5, 4, 7);

        public static Space of(ShipClass c) {
            return new Space(c.x0, c.z0, c.wide, c.high, c.length);
        }

        public boolean holds(int x, int y, int z) {
            return x >= x0 && x < x0 + wide && y >= 0 && y < high && z >= z0 && z < z0 + length;
        }

        /** Whether all of a module is inside. */
        public boolean holds(Placed p) {
            return p.cells().stream().allMatch(c -> holds(c.x, c.y, c.z));
        }
    }

    /** One face of a module's cell with another module against it. */
    public record Touch(Cell cell, Side side, Placed other) {
        /** Whether both let the other's side snap. */
        public boolean joined(Placed of) {
            return of.joins(side) && other.joins(side.opposite());
        }
    }

    /** Everything that lies against a module, by the cell and side it lies against. */
    public List<Touch> touching(Placed p) {
        List<Touch> out = new ArrayList<>();
        for (Cell c : p.cells()) for (Side s : Side.values()) {
            Cell n = c.to(s);
            if (p.at(n.x, n.y, n.z)) continue;
            Placed q = at(n.x, n.y, n.z).orElse(null);
            if (q != null) out.add(new Touch(c, s, q));
        }
        return out;
    }

    /** Whether every cell of a module is free here, but for those of {@code but}. */
    public boolean free(Placed p, Placed but) {
        List<Cell> cells = p.cells();
        for (Placed m : modules) for (Cell c : cells) if (m.at(c.x, c.y, c.z) && !m.equals(but)) return false;
        return true;
    }

    /**
     * A module in its cell, or with its first cell there if it fills more ({@link ModuleVariant.Size}). A ship saves only that
     * one, so how many it fills is up to the module's file.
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

        /** Whether it fills this cell. */
        public boolean at(int cx, int cy, int cz) {
            if (x == cx && y == cy && z == cz) return true;
            int far = ModuleVariant.Size.MOST; // most cells are too far off to need the module's file
            if (cy < y || cy >= y + far || Math.abs(cx - x) >= far || Math.abs(cz - z) >= far) return false;
            ModuleVariant.Size s = size();
            if (s.cells() == 1 || cy < y || cy >= y + s.high()) return false;
            int dx = cx - x, dz = cz - z;
            for (int i = 0; i < turn; i++) {
                int was = dx;
                dx = -dz;
                dz = was;
            }
            if (flip) dx = -dx;
            return dx >= 0 && dx < s.wide() && dz >= 0 && dz < s.length();
        }

        public ModuleVariant.Size size() {
            return variant().map(ModuleVariant::size).orElse(ModuleVariant.Size.ONE);
        }

        /** The cell that lies this far from its first one in its file, as it is placed. */
        private Cell cell(int across, int up, int along) {
            int dx = flip ? -across : across, dz = along;
            for (int i = 0; i < turn; i++) {
                int was = dx;
                dx = dz;
                dz = -was;
            }
            return new Cell(x + dx, y + up, z + dz);
        }

        /** Every cell it fills, its first one first. */
        public List<Cell> cells() {
            ModuleVariant.Size s = size();
            if (s.cells() == 1) return List.of(new Cell(x, y, z));
            List<Cell> out = new ArrayList<>(s.cells());
            for (int j = 0; j < s.high(); j++) for (int k = 0; k < s.length(); k++) for (int i = 0; i < s.wide(); i++) out.add(cell(i, j, k));
            return out;
        }

        /** Its middle, in cells. */
        public float[] centre() {
            List<Cell> all = cells();
            Cell a = all.get(0), b = all.get(all.size() - 1);
            return new float[]{(a.x + b.x + 1) / 2f, (a.y + b.y + 1) / 2f, (a.z + b.z + 1) / 2f};
        }

        /** This module moved so that its first cell is where its work is done ({@link ModuleVariant#heart}): only to measure from. */
        public Placed heart() {
            int[] h = variant().map(ModuleVariant::heart).orElse(new int[3]);
            if (h[0] == 0 && h[1] == 0 && h[2] == 0) return this;
            Cell c = cell(h[0], h[1], h[2]);
            return to(c.x, c.y, c.z, turn, flip);
        }

        /** Whether the two fill a cell in common. */
        public boolean over(Placed o) {
            for (Cell c : cells()) if (o.at(c.x, c.y, c.z)) return true;
            return false;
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
        belt = belted(belt, modules);
        hullPaint = hullPaint < 0 ? STOCK : hullPaint & 0xFFFFFF;
        trimPaint = trimPaint < 0 ? STOCK : trimPaint & 0xFFFFFF;
        glowPaint = glowPaint < 0 ? STOCK : glowPaint & 0xFFFFFF;
        coats = tidy(coats, modules);
    }

    /** A ship painted with two colours, as every ship was before glow and sections. */
    public ShipLayout(String name, List<Placed> modules, List<ShipPart> belt, int hullPaint, int trimPaint) {
        this(name, modules, belt, hullPaint, trimPaint, STOCK, List.of());
    }

    /** One coat for each cell that has a module, the last given winning, none that change nothing, in cell order. */
    private static List<Coat> tidy(List<Coat> coats, List<Placed> modules) {
        if (coats == null || coats.isEmpty()) return List.of();
        java.util.Map<Integer, Coat> by = new java.util.TreeMap<>();
        for (Coat c : coats) {
            if (c.plain() || modules.stream().noneMatch(m -> m.x() == c.x() && m.y() == c.y() && m.z() == c.z())) continue;
            by.put(((c.y() + 1) * 16 + c.z() + 1) * 16 + c.x() + 1, c);
        }
        List<Coat> out = new ArrayList<>(by.values());
        return List.copyOf(out.size() > MAX_COATS ? out.subList(0, MAX_COATS) : out);
    }

    private static List<ShipPart> belted(List<ShipPart> belt, List<Placed> modules) {
        List<ShipPart> out = new ArrayList<>(belt);
        for (ShipPart t : guns(modules)) if (!out.contains(t)) out.add(t);
        if (modules.stream().noneMatch(ShipLayout::wards)) out.removeIf(p -> p == ShipPart.WARD_SHIELD);
        else if (!out.contains(ShipPart.WARD_SHIELD)) out.add(ShipPart.WARD_SHIELD);
        return List.copyOf(out);
    }

    /** The weapons that come with these modules ({@link ModuleVariant.Gun}). */
    private static java.util.Set<ShipPart> guns(List<Placed> modules) {
        java.util.Set<ShipPart> out = new java.util.LinkedHashSet<>();
        for (Placed p : modules) p.variant().filter(ModuleVariant::fired).ifPresent(v -> out.add(v.gun().tool()));
        return out;
    }

    /** Whether a module is the Ward shield or another make of it. */
    private static boolean wards(Placed m) {
        return m.variant().map(v -> v.kind() == ModuleKind.SHIELD).orElse(Modules.base(m.id()).equals(WARD));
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

    /** The section's own paint in this cell, if it has one. */
    public Optional<Coat> coat(int x, int y, int z) {
        for (Coat c : coats) if (c.at(x, y, z)) return Optional.of(c);
        return Optional.empty();
    }

    /**
     * What a module is painted, with {@link #STOCK} for what it comes with: white plates, trim in the owner's colour and
     * glow as the module file has it.
     */
    public Colours colours(Placed p) {
        Optional<Coat> c = coat(p.x(), p.y(), p.z());
        int plates = c.map(Coat::plates).filter(v -> v != STOCK).orElse(hullPaint);
        int trim = c.map(Coat::trim).filter(v -> v != STOCK).orElse(trimPaint);
        int glow = c.map(Coat::glow).filter(v -> v != STOCK).orElse(glowPaint);
        return new Colours(plates, trim, glow);
    }

    /** Whether anything is painted beyond the two colours every ship had before: glow, or a section of its own. */
    public boolean paintedMore() {
        return glowPaint != STOCK || !coats.isEmpty();
    }

    public Optional<Placed> at(int x, int y, int z) {
        for (Placed p : modules) if (p.at(x, y, z)) return Optional.of(p);
        return Optional.empty();
    }

    /** The cells it may be built in: a vehicle's, or its class's. */
    public Space space() {
        return vehicle() ? Space.VEHICLE : Space.of(shipClass());
    }

    /** Whether it is a vehicle and not a ship: anything on it is a vehicle's part. */
    public boolean vehicle() {
        for (Placed p : modules) if (dev.primordia.core.civ.vehicle.VehicleParts.named(p.id())) return true;
        return false;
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

    /** The module a belt weapon comes with, or empty for a plain tool of the belt's own. The first aboard counts. */
    public Optional<Placed> gun(ShipPart tool) {
        for (Placed p : modules) if (p.variant().map(v -> v.fired() && v.gun().tool() == tool).orElse(false)) return Optional.of(p);
        return Optional.empty();
    }

    /** Every module a belt weapon comes with: one gun, or a pair that fires together. Empty for a plain tool of the belt's own. */
    public List<Placed> guns(ShipPart tool) {
        return modules.stream().filter(p -> p.variant().map(v -> v.fired() && v.gun().tool() == tool).orElse(false)).toList();
    }

    /** Whether any of its guns is one of a pair. */
    public boolean paired() {
        return belt.stream().anyMatch(t -> guns(t).size() > 1);
    }

    /**
     * A belt tool's numbers on this ship: its gun's own, else the plain tool's. A pair of guns ({@link Combat#MOST_ALIKE})
     * is one shot with the damage and the energy of both.
     */
    public BeltRules.Tool tool(ShipPart tool) {
        List<Placed> guns = guns(tool);
        if (guns.isEmpty()) return BeltRules.tool(tool);
        BeltRules.Tool one = guns.get(0).variant().orElseThrow().gun().numbers();
        int n = Math.min(Combat.MOST_ALIKE, guns.size());
        return n == 1 ? one : new BeltRules.Tool(one.weapon(), one.held(), one.energy() * n, one.cooldown(), one.range(), one.damage() * n);
    }

    /**
     * Whether {@code other} waits out the reload of {@code fired}. A ship's guns share a trigger, so changing from one to
     * another doesn't skip a reload. Plain weapons have their own, as do launchers and lances, which aren't held.
     */
    public boolean waits(ShipPart fired, ShipPart other) {
        return fired != other && tool(fired).weapon() && tool(fired).held() && tool(other).weapon() && tool(other).held() && (gun(fired).isPresent() || gun(other).isPresent());
    }

    /** What a belt tool is called on this ship. */
    public String called(ShipPart tool) {
        return gun(tool).flatMap(Placed::variant).map(ModuleVariant::name).orElse(tool.title);
    }

    /** The belt's own tools, which are bought, weigh and need a mount by themselves: not the Ward shield, nor a weapon that is a module. */
    public List<ShipPart> carried() {
        java.util.Set<ShipPart> with = guns(modules);
        return belt.stream().filter(t -> t != ShipPart.WARD_SHIELD && !with.contains(t)).toList();
    }

    /** The tool in belt slot {@code i}, or null. */
    public ShipPart onBelt(int i) {
        return i >= 0 && i < belt.size() ? belt.get(i) : null;
    }

    // ---- changing ---------------------------------------------------------------------------------------------

    private ShipLayout with(List<Placed> next) {
        return withModules(next);
    }

    /** These modules in place of its own, with its name, belt and paint. A section keeps its paint while a module stands in its cell. */
    public ShipLayout withModules(List<Placed> next) {
        // A weapon that is a module leaves the belt with it.
        java.util.Set<ShipPart> gone = guns(modules);
        gone.removeAll(guns(next));
        return new ShipLayout(name, next, belt.stream().filter(t -> !gone.contains(t)).toList(), hullPaint, trimPaint, glowPaint, coats);
    }

    /**
     * With modules moved: each of {@code from} goes to the same place in {@code to}, and its section's paint goes with it.
     * Both lists are the same length.
     */
    public ShipLayout moved(List<Placed> from, List<Placed> to) {
        List<Placed> next = new ArrayList<>(modules);
        next.removeAll(from);
        next.addAll(to);
        List<Coat> kept = new ArrayList<>();
        for (Coat c : coats) if (from.stream().noneMatch(p -> c.at(p.x(), p.y(), p.z()))) kept.add(c);
        for (int i = 0; i < from.size(); i++) {
            Placed a = from.get(i), b = to.get(i);
            coat(a.x(), a.y(), a.z()).ifPresent(c -> kept.add(c.to(b.x(), b.y(), b.z())));
        }
        return new ShipLayout(name, next, belt, hullPaint, trimPaint, glowPaint, kept);
    }

    public ShipLayout withName(String n) {
        return new ShipLayout(n, modules, belt, hullPaint, trimPaint, glowPaint, coats);
    }

    /** With the ship's plates and trim painted; {@link #STOCK} leaves one as it comes. Glow and sections stay. */
    public ShipLayout withPaint(int hullRgb, int trimRgb) {
        return new ShipLayout(name, modules, belt, hullRgb, trimRgb, glowPaint, coats);
    }

    /** With all three of the ship's colours. */
    public ShipLayout withPaint(int hullRgb, int trimRgb, int glowRgb) {
        return new ShipLayout(name, modules, belt, hullRgb, trimRgb, glowRgb, coats);
    }

    /**
     * With these sections painted their own way (a coat that changes nothing takes a section's paint off). Unchanged when
     * that would make more sections than {@link #MAX_COATS} or a share code longer than {@link #MAX_CODE}.
     */
    public ShipLayout withCoats(List<Coat> more) {
        List<Coat> next = new ArrayList<>(coats);
        for (Coat c : more) {
            next.removeIf(o -> o.at(c.x(), c.y(), c.z()));
            next.add(c);
        }
        ShipLayout out = new ShipLayout(name, modules, belt, hullPaint, trimPaint, glowPaint, next);
        long wanted = next.stream().filter(c -> !c.plain() && modules.stream().anyMatch(m -> m.at(c.x(), c.y(), c.z()))).count();
        return out.coats.size() < wanted || out.encode().length() > MAX_CODE ? this : out;
    }

    /** With every section painted as the ship is. */
    public ShipLayout withoutCoats() {
        return new ShipLayout(name, modules, belt, hullPaint, trimPaint, glowPaint, List.of());
    }

    /** The same ship and paint with nothing that only changes its look: what its model is made from. */
    public ShipLayout unpainted() {
        return new ShipLayout("", modules, belt, STOCK, STOCK, STOCK, List.of());
    }

    /** With {@code p} in its cells; what stood there goes. */
    public ShipLayout place(Placed p) {
        List<Placed> next = new ArrayList<>(modules);
        next.removeIf(m -> m.over(p));
        next.add(p);
        return with(next);
    }

    /** With another module where {@code old} is, the same way round, or empty where it is bigger and something else is in the way. */
    public Optional<ShipLayout> swap(Placed old, String id) {
        Placed p = new Placed(id, old.x(), old.y(), old.z(), old.turn(), old.flip());
        return free(p, old) ? Optional.of(remove(old).place(p)) : Optional.empty();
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
        return new ShipLayout(name, modules, next, hullPaint, trimPaint, glowPaint, coats);
    }

    /**
     * With a part fitted the way the old Ship Editor did it: a drive, cell or bay takes the place of the one aboard, a
     * tool goes on the end of the belt, and anything else on the first free spot it can join.
     */
    public ShipLayout with(ShipPart p) {
        if (p.slot == ShipPart.Slot.BELT && p != ShipPart.WARD_SHIELD) return withBelt(belt.size(), p);
        for (Placed m : modules)
            if (p.slot != ShipPart.Slot.TOOL && ShipPart.byId(Modules.base(m.id())).filter(old -> old.slot == p.slot && old != ShipPart.WARD_SHIELD).isPresent())
                return swap(m, p.id).orElse(this);
        return Snap.best(this, p.id).map(this::place).orElse(this);
    }

    // ---- the share code ---------------------------------------------------------------------------------------

    /**
     * One line: {@code m1|name|hull paint,trim paint|tool,tool|module=cells;module=cells}. A cell is three digits, across,
     * up and along (9 is the cell before 0, which the bigger classes have), with a fourth when the module is turned or flipped (the turns, plus 4 if flipped).
     *
     * <p>A ship with glow paint or a section painted its own way is {@code m2}: the paint has a third colour, and a sixth
     * field lists the sections, {@code plates,trim,glow=cells;...}, with {@code -} for a colour the section leaves alone.
     *
     * <p>One that reaches into the cells class C got as it grew is {@code m3}: written as {@code m2}, with {@code a} and {@code b} for the cells
     * 9 and 10 and {@code z}, {@code y} and {@code x} for the ones 2, 3 and 4 before 0.
     *
     * <p>Every other ship is still written as {@code m1} or {@code m2}, so codes from before read and look the same.
     */
    public String encode() {
        boolean three = modules.stream().anyMatch(p -> lettered(p.x()) || lettered(p.y()) || lettered(p.z())) || coats.stream().anyMatch(c -> lettered(c.x()) || lettered(c.y()) || lettered(c.z())), two = three || paintedMore();
        StringBuilder b = new StringBuilder(three ? "m3|" : two ? "m2|" : "m1|").append(name).append('|').append(hex(hullPaint)).append(',').append(hex(trimPaint));
        if (two) b.append(',').append(hex(glowPaint));
        b.append('|').append(String.join(",", belt.stream().map(p -> p.id).toList())).append('|');
        Set<String> done = new java.util.LinkedHashSet<>();
        for (Placed p : modules) done.add(p.id());
        String gap = "";
        for (String id : done) {
            b.append(gap).append(id).append('=');
            String comma = "";
            for (Placed p : modules) {
                if (!p.id().equals(id)) continue;
                b.append(comma).append(sign(p.x())).append(sign(p.y())).append(sign(p.z()));
                int way = p.turn() + (p.flip() ? 4 : 0);
                if (way > 0) b.append(way);
                comma = ",";
            }
            gap = ";";
        }
        if (two) {
            b.append('|');
            java.util.Map<String, List<Coat>> byPaint = new java.util.LinkedHashMap<>();
            for (Coat c : coats) byPaint.computeIfAbsent(hex(c.plates()) + "," + hex(c.trim()) + "," + hex(c.glow()), k -> new ArrayList<>()).add(c);
            String semi = "";
            for (var e : byPaint.entrySet()) {
                b.append(semi).append(e.getKey()).append('=');
                String comma = "";
                for (Coat c : e.getValue()) {
                    b.append(comma).append(sign(c.x())).append(sign(c.y())).append(sign(c.z()));
                    comma = ",";
                }
                semi = ";";
            }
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
        boolean three = s.startsWith("m3|"), two = three || s.startsWith("m2|");
        String at = three ? "[0-9abxyz]{3}" : "[0-9]{3}";
        if (!two && !s.startsWith("m1|")) return ShipDesign.decode(s).map(ShipLayout::from);
        String[] f = s.split("\\|", -1);
        if (f.length != (two ? 6 : 5)) return Optional.empty();
        String[] c = f[2].split(",", -1);
        if (c.length != (two ? 3 : 2)) return Optional.empty();
        Optional<Integer> hp = ShipDesign.unhex(c[0]), tp = ShipDesign.unhex(c[1]), gp = two ? ShipDesign.unhex(c[2]) : Optional.of(STOCK);
        if (hp.isEmpty() || tp.isEmpty() || gp.isEmpty()) return Optional.empty();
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
                if (!cell.matches(at + "[1-7]?") || !taken.add(cell.substring(0, 3))) return Optional.empty();
                int way = cell.length() > 3 ? cell.charAt(3) - '0' : 0;
                modules.add(new Placed(group.substring(0, eq), number(cell.charAt(0)), number(cell.charAt(1)), number(cell.charAt(2)), way & 3, way >= 4));
            }
        }
        List<Coat> coats = new ArrayList<>();
        if (two && !f[5].isEmpty()) {
            Set<String> painted = new HashSet<>();
            for (String group : f[5].split(";", -1)) {
                int eq = group.indexOf('=');
                if (eq <= 0) return Optional.empty();
                String[] k = group.substring(0, eq).split(",", -1);
                if (k.length != 3) return Optional.empty();
                Optional<Integer> cp = ShipDesign.unhex(k[0]), ct = ShipDesign.unhex(k[1]), cg = ShipDesign.unhex(k[2]);
                if (cp.isEmpty() || ct.isEmpty() || cg.isEmpty()) return Optional.empty();
                for (String cell : group.substring(eq + 1).split(",", -1)) {
                    if (!cell.matches(at) || !painted.add(cell) || coats.size() >= MAX_COATS) return Optional.empty();
                    coats.add(new Coat(number(cell.charAt(0)), number(cell.charAt(1)), number(cell.charAt(2)), cp.get(), ct.get(), cg.get()));
                }
            }
        }
        return Optional.of(new ShipLayout(f[1], modules, belt, hp.get(), tp.get(), gp.get(), coats));
    }

    /** The cells from {@link #FIRST} on, as a share code writes them. Never change what one stands for. */
    private static final String SIGNS = "xyz9012345678ab";
    private static final int FIRST = -4;

    /** Whether a share code from before class C grew has no sign for it. */
    private static boolean lettered(int at) {
        return at < -1 || at > 8;
    }

    private static char sign(int at) {
        return SIGNS.charAt(Math.floorMod(at - FIRST, SIGNS.length()));
    }

    private static int number(char c) {
        return SIGNS.indexOf(c) + FIRST;
    }

    private static String hex(int paint) {
        return paint < 0 ? "-" : String.format(Locale.ROOT, "%06x", paint);
    }
}
