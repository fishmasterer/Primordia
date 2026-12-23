package dev.primordia.neoforge.client;

import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.Clues;
import dev.primordia.core.galaxy.DriveRange;
import dev.primordia.core.galaxy.MapCamera;
import dev.primordia.core.galaxy.CoreSpace;
import dev.primordia.core.galaxy.Routes;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.galaxy.StarSystem;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.Hazard;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.PlanetRules;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Jobs;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * The galaxy map: opens when a pilot climbs above the clouds. It is one place seen from near or far. It opens beside the
 * star the ship is at, with its planets on their orbits, and the wheel goes out from there past the neighbouring stars
 * to the whole spiral, and in again to any star. The pilot's own ship flies across it when they hop, and dives when
 * they jump down to a planet.
 *
 * <p>What the server sent ({@link dev.primordia.neoforge.voyage.Jumps#chart}) decides everything shown; the server
 * checks each hop and jump again.
 */
public class GalaxyMapScreen extends Screen {
    private static final Theme T = Theme.VOYAGE;
    /** The side panel: its size, and the room inside its edge. */
    private static final int SIDE_W = 150, SIDE_H = 212, EDGE = 11, LISTED = 4;
    private static final int GOLD = 0xFFF2C14E, INK = 0xFF12263E, DIM = 0xFF5F7FA2, GOOD = 0xFF8FE08A, WARN = 0xFFFF9A7A, TEAL = 0xFF7FE3D4, SICK = 0x7FE05A, ALARM = 0xFF5A46;
    /** Where your own world sits on its orbit, out of the way of its neighbours. */
    private static final int HOME_ANGLE = 215;
    /** How far off the camera stands beside a star, the nearest the wheel takes it, and where a star's system ends. */
    private static final double BESIDE = 8.5, NEAREST = 5, SYSTEM = 15, AMONG = 75;
    /** The innermost and outermost orbits; two stars are never nearer than 7. */
    private static final double ORBIT_IN = 1.35, ORBIT_OUT = 3.2;
    /** How far from a star its holder's space goes: stars a short hop apart run together. */
    private static final double SPACE = 7.5;
    private static final long DIVE_MS = 900, ANSWER_MS = 2500;

    /** A star the team knows. {@code name} is empty until it is charted. */
    private record Dot(int address, double x, double y, Star.Kind kind, String role, String name, String empire, int link, int[] worlds, int[] giants, String by, long day, boolean people, String sick, int[] gone) {
        boolean charted() {
            return !name.isEmpty();
        }

        double distance(Dot o) {
            return Math.sqrt((x - o.x) * (x - o.x) + (y - o.y) * (y - o.y));
        }

        /** Where it is drawn: a little above or below the disc, only for show. Distances are measured flat. */
        double[] at() {
            return new double[]{x, y, role.isEmpty() ? ((SpaceDraw.mix(address * 7919L + 13) >>> 20 & 1023) / 1023.0 - 0.5) * 4 : 0};
        }
    }

    /** Something circling the star on show: home, a planet by id, or one of the star's
     * own generated planets by its number ({@code stub}), whose {@code id} is empty until it has been read from orbit.
     * {@code giant} is the gas giant it goes round, or -1; a moon's {@code angle} is from its giant; {@code label} is its number. */
    private record World(String id, Planet planet, int stub, int orbit, int angle, int giant, boolean moon, String label) {
        World(String id, Planet planet, int orbit, int angle) {
            this(id, planet, -1, orbit, angle, -1, false, "");
        }

        /** Whether it is a generated planet that has been read from orbit. */
        boolean read() {
            return stub >= 0 && !id.isEmpty();
        }
    }

    /** Whoever holds a star: an empire, or a town ({@code EmpireLand.TOWN} and its id). */
    private record Holder(String id, String name, int colour, boolean core) {}

    /** An edge of someone's space, in the galaxy. */
    private record Edge(double[] from, double[] to, int colour) {}

    /** The ship crossing the map: from one place to another, and what happens when it arrives. */
    private record Flight(double[] from, double[] to, long start, long ms, Runnable then) {}

    /** Something solid beside a star, drawn furthest first. */
    private record Thing(double depth, Runnable draw) {}

    private int fuel, tank, drive, reach;
    /** The Gloam's space, where the drive reaches less far. */
    private CoreSpace core = new CoreSpace(0, 0);
    private String here;
    private CompoundTag cover;
    /** The hazard of each planet the pilot is worst covered for, by its id. */
    private CompoundTag lacks;
    /** What the generated planets show from orbit, by id ({@link dev.primordia.neoforge.voyage.Landings#scan}). */
    private CompoundTag scan = new CompoundTag();
    /** Planets whose water has moved, as {now, then}. */
    private CompoundTag waters = new CompoundTag();
    /** The team's Waymark marks, how many the Kiln asks for, and whether anyone has rekindled it. */
    private int waymarks, waymarksNeeded;
    private boolean kilnLit;
    /** Who first lit the Kiln and the day, as "name|day"; empty until someone has. */
    private String kilnLitBy = "";
    /** What the server sent of the empires ({@link Empires#chart}): stances, posts and news. */
    private CompoundTag empires;
    private final Map<String, Holder> holders = new TreeMap<>();
    private final List<Edge> borders = new ArrayList<>();
    /** How far down the list of empires is scrolled, in rows, and how many rows it has beyond what fits. */
    private int listed, more;
    private ShipLayout design;
    /** How far out the core goes, the whole galaxy, and the furthest star this map shows. */
    private double radius, extent, furthest;
    private final Map<Integer, Dot> stars = new TreeMap<>();
    private int at;
    private boolean orbit;
    /** Opened at a Chart room's table: to read, not to fly by. */
    private boolean readOnly;

    private final MapCamera camera;
    private final SpaceDraw space;
    /** Whether the camera is beside the picked star, where its planets are picked, rather than out among the stars. */
    private boolean system = true;
    /** Whether the side panel lists the empires instead of what is picked. */
    private boolean showEmpires;
    private int star;
    private World world;
    private long clickedAt;
    private int clickedStar = -1;
    private boolean held;
    private TidepoolButton go;

    private Flight flight;
    /** When the ship began its dive at the picked planet; 0 if it isn't. */
    private long dive;
    /** When a hop was asked for that the server hasn't answered; 0 if none. */
    private long asked;
    private long drawnAt;
    /** The town's hunts, whether the map may dim stars for them, the one picked (-1 for none) and the stars it dims. */
    private final List<CompoundTag> hunts = new ArrayList<>();
    private boolean clueHelp;
    private int hunt = -1;
    private java.util.Set<Integer> dimmed = java.util.Set.of();
    /** A teammate: the star they are at and the planet they are on, or "" in space. */
    private record Mate(String name, int star, String planet) {}

    /** A colony under threat: when the time to get there runs out, or 0 once the fight is on. */
    private record Alarm(int star, String planet, String name, long until) {}

    private final List<Mate> mates = new ArrayList<>();
    private final List<Alarm> alarms = new ArrayList<>();
    /** The teammate whose place was picked by their button, or "": the button that goes says so. */
    private String towards = "";
    /** How many of the buttons to teammates and colonies there is room for. */
    private static final int PLACES = 5;
    /** How far off the core and every star known are in view, and how far off the whole galaxy is. */
    private double ours = 400, whole = 400;

    public GalaxyMapScreen(CompoundTag chart) {
        super(Component.literal(Tidepool.tr("voyage.chart.title")));
        read(chart);
        camera = new MapCamera(1.6, extent * 2.6, extent);
        space = new SpaceDraw(camera);
        star = at;
        world = firstPick();
        double[] p = stars.get(at).at();
        camera.fly(p[0], p[1], p[2], 26); // comes in from a little way out
        camera.settle();
        camera.fly(p[0], p[1], p[2], BESIDE);
    }

    private void read(CompoundTag chart) {
        readOnly = chart.getBoolean("ReadOnly");
        fuel = chart.getInt("Fuel");
        tank = chart.getInt("Tank");
        drive = chart.getInt("Drive");
        reach = chart.getInt("Reach");
        here = chart.getString("Here");
        cover = chart.getCompound("Cover");
        lacks = chart.getCompound("Lacks");
        readScan(chart.getCompound("Scan"));
        waters = chart.getCompound("Waters");
        waymarks = chart.getInt("Waymarks");
        waymarksNeeded = chart.getInt("WaymarksNeeded");
        kilnLit = chart.getBoolean("KilnLit");
        kilnLitBy = chart.getString("KilnLitBy");
        empires = chart.getCompound("Empires");
        design = ShipLayout.decode(chart.getString("Design")).orElseGet(() -> ShipLayout.starter(Hull.DART));
        CompoundTag galaxy = chart.getCompound("Galaxy");
        radius = galaxy.getDouble("Radius");
        core = new CoreSpace(radius * dev.primordia.core.galaxy.Galaxy.GLOAM, galaxy.getDouble("CoreReach"));
        extent = Math.max(radius, galaxy.getDouble("Extent"));
        at = galaxy.getInt("At");
        orbit = galaxy.getBoolean("Orbit");
        stars.clear();
        for (var r : dev.primordia.core.galaxy.StarChart.read(galaxy.getByteArray("Stars")))
            stars.put(r.address(), new Dot(r.address(), r.x(), r.y(), r.kind(), r.role(), r.name(), r.holder(), r.link(), r.worlds(), r.giants(), r.by(), r.day(), r.people(), r.sick(), r.gone()));
        furthest = stars.values().stream().mapToDouble(d -> Math.hypot(d.x, d.y)).max().orElse(0);
        holders.clear();
        for (String list : new String[]{"Empires", "Teams"}) {
            CompoundTag all = empires.getCompound(list);
            for (String id : all.getAllKeys()) holders.put(id, new Holder(id, all.getCompound(id).getString("Name"), all.getCompound(id).getInt("Colour"), all.getCompound(id).getBoolean("Core")));
        }
        borders();
        hunts.clear();
        CompoundTag h = chart.getCompound("Hunts");
        clueHelp = h.getBoolean("Help");
        for (Tag t : h.getList("List", Tag.TAG_COMPOUND)) hunts.add((CompoundTag) t);
        mates.clear();
        for (Tag t : chart.getList("Crew", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            mates.add(new Mate(e.getString("Name"), e.getInt("Star"), e.getString("Planet")));
        }
        alarms.clear();
        for (Tag t : chart.getList("Alarms", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            alarms.add(new Alarm(e.getInt("Star"), e.getString("Planet"), e.getString("Name"), e.contains("Left") ? Util.getMillis() + e.getInt("Left") * 1000L : 0));
        }
        if (hunt >= hunts.size()) hunt = -1;
        dim();
        // The ship may orbit a star the team's map lost (a changed town): show it as a bare star rather than nothing.
        stars.computeIfAbsent(at, a -> new Dot(a, 0, 0, Star.Kind.YELLOW, "", "", "", -1, new int[0], new int[0], "", 0, false, "", new int[0]));
    }

    /**
     * Works out which stars the picked hunt's clues rule out, from what this map shows: a star's place is known once it
     * is seen, its kind only once it is charted. Nothing else about the galaxy is on the client.
     */
    private void dim() {
        if (hunt < 0 || !clueHelp) {
            dimmed = java.util.Set.of();
            return;
        }
        Map<Integer, Clues.Light> lights = new TreeMap<>();
        for (Dot d : stars.values()) lights.put(d.address, new Clues.Light(d.address, d.x, d.y, d.charted() ? d.kind : null));
        dimmed = Clues.dimmed(Jobs.read(hunts.get(hunt)).map(j -> j.clues()).orElse(List.of()), lights);
    }

    private void readScan(CompoundTag planets) {
        scan = planets;
        for (String id : planets.getAllKeys()) {
            cover.putDouble(id, planets.getCompound(id).getDouble("Cover"));
            lacks.putString(id, planets.getCompound(id).getString("Lacks"));
        }
    }

    /** The planets here have been read from orbit. The one picked stays picked. */
    void scanned(CompoundTag planets) {
        World was = world;
        readScan(planets);
        world = worlds(stars.get(star)).stream().filter(w -> was != null && w.orbit == was.orbit && w.stub == was.stub && (w.stub >= 0 || w.id.equals(was.id)))
                .findFirst().orElseGet(this::firstPick);
        if (!busy()) rebuildWidgets();
    }

    /** A generated planet as the map shows it: what was read of it, or a bare stub. */
    private World stub(Dot d, int i) {
        int w = d.worlds[i], angle = StarSystem.bearing(w), orbit = StarSystem.orbit(w), giant = StarSystem.giant(w);
        boolean moon = StarSystem.moon(w);
        String label = StarSystem.packedLabel(d.worlds, i);
        String id = StarPlanets.id(d.address, i).dimension();
        if (!scan.contains(id)) return new World("", null, i, orbit, angle, giant, moon, label);
        CompoundTag t = scan.getCompound(id);
        List<String> hazards = t.getList("Hazards", Tag.TAG_STRING).stream().map(Tag::getAsString).toList();
        return new World(id, new Planet(t.getString("Name"), 1, angle, id, true, t.getDouble("Gravity"), hazards, List.of(), 0, "", Planet.Life.NONE), i, orbit, angle, giant, moon, label);
    }

    /** Works out the outline of each holder's space: a circle round every star of theirs, less what falls in another. */
    private void borders() {
        borders.clear();
        int parts = 40;
        Map<String, List<Dot>> theirs = new java.util.HashMap<>();
        for (Dot d : stars.values()) theirs.computeIfAbsent(d.empire, k -> new ArrayList<>()).add(d);
        for (Dot d : stars.values()) {
            Holder h = owner(d).orElse(null);
            if (h == null || h.core()) continue;
            List<Dot> near = theirs.get(d.empire).stream().filter(o -> o != d && d.distance(o) < 2 * SPACE).toList();
            double[] last = null;
            for (int i = 0; i <= parts; i++) {
                double a = i * 2 * Math.PI / parts;
                double[] p = {d.x + Math.cos(a) * SPACE, d.y + Math.sin(a) * SPACE, 0};
                boolean inside = near.stream().anyMatch(o -> Math.hypot(p[0] - o.x, p[1] - o.y) < SPACE);
                if (last != null && !inside) borders.add(new Edge(last, p, h.colour()));
                last = inside ? null : p;
            }
        }
    }

    /** The server sent the map again, most often after a hop: the ship flies to where it is now, and the view with it. */
    void refresh(CompoundTag chart) {
        int was = at;
        double[] from = ship();
        read(chart);
        asked = 0;
        if (at != was) {
            star = at;
            showEmpires = false;
            fly(from, rest(), () -> enter(stars.get(at)));
        } else {
            if (!stars.containsKey(star)) star = at;
            World same = world;
            world = worlds(stars.get(star)).stream().filter(w -> w.equals(same)).findFirst().orElseGet(this::firstPick);
        }
        rebuildWidgets();
    }

    /** What to pick when a system opens: somewhere to go, if there is one. */
    private World firstPick() {
        List<World> all = worlds(stars.get(star));
        for (World w : all) if (!w.id.isEmpty() && refusal(w) == null) return w;
        for (World w : all) if (w.id.equals(here)) return w;
        return all.isEmpty() ? null : all.get(0);
    }

    // ---- where things are -------------------------------------------------------------------------------------

    private Tidepool.Rect panel() {
        int h = Math.min(SIDE_H, height - 12);
        return new Tidepool.Rect(width - SIDE_W - 6, (height - h) / 2, SIDE_W, h);
    }

    /** The middle of the view: what is left of the side panel. */
    private double midX() {
        return panel().x() / 2.0;
    }

    private double midY() {
        return height / 2.0 + 4;
    }

    /** Whether a screen place is on the map rather than the side panel. */
    private boolean onMap(double mx, double my) {
        return mx < panel().x();
    }

    /** Fits the view to the window: all the way out, the whole spiral is in it. */
    private void lens() {
        double focal = height * 1.2;
        camera.lens(focal);
        double fits = 2.15 * focal / Math.min(midX() * 2, height * 1.35);
        ours = Math.max(Math.max(radius, furthest) * fits, AMONG);
        whole = Math.max(extent * fits, ours);
        camera.furthest(whole);
    }

    /** What circles a star, nearest first. A star only seen shows the story planets, which everyone knew of before. */
    private List<World> worlds(Dot d) {
        List<World> out = new ArrayList<>();
        if (d.role.equals(Star.Role.HOME.id)) out.add(new World(PlanetRules.HOME, null, 1, HOME_ANGLE));
        if (!d.role.isEmpty()) for (var e : new TreeMap<>(Planets.all()).entrySet())
            if (e.getValue().starRole().id.equals(d.role)) out.add(new World(e.getKey(), e.getValue(), e.getValue().orbit() > 0 ? e.getValue().orbit() : 9, e.getValue().angle()));
        for (int i = 0; i < d.worlds.length; i++) if (!org.apache.commons.lang3.ArrayUtils.contains(d.gone, i)) out.add(stub(d, i));
        out.sort(Comparator.comparingInt(World::orbit));
        return out;
    }

    /** The nth orbit's size, of {@code n} there are. */
    private static double orbitR(int i, int n) {
        return n <= 1 ? (ORBIT_IN + ORBIT_OUT) / 2 : ORBIT_IN + (ORBIT_OUT - ORBIT_IN) * i / (n - 1);
    }

    /** How big a gas giant is, and how far from its middle its moons go round. */
    private static final double GIANT = 0.3, MOON = 0.5;

    /** Whether a giant has an orbit to itself: one beside a planet that was there first shares the planet's. */
    private static boolean alone(List<World> all, int giant) {
        return all.stream().noneMatch(w -> w.giant == giant && !w.moon);
    }

    /** How many orbits are drawn round a star. */
    private static int orbits(Dot d, List<World> all) {
        int n = (int) all.stream().filter(w -> !w.moon).count();
        for (int g = 0; g < d.giants.length; g++) if (alone(all, g)) n++;
        return n;
    }

    /** The size of the orbit a world is on; not for a moon. */
    private static double ring(Dot d, List<World> all, World w) {
        int i = 0;
        for (World o : all) {
            if (o.equals(w)) break;
            if (!o.moon) i++;
        }
        for (int g = 0; g < d.giants.length; g++) if (alone(all, g) && StarSystem.orbit(d.giants[g]) < w.orbit) i++;
        return orbitR(i, orbits(d, all));
    }

    private static double ring(Dot d, List<World> all, int giant) {
        for (World w : all) if (w.giant == giant && !w.moon) return ring(d, all, w);
        int i = 0, orbit = StarSystem.orbit(d.giants[giant]);
        for (World w : all) if (!w.moon && w.orbit <= orbit) i++;
        for (int g = 0; g < d.giants.length; g++) if (g != giant && alone(all, g) && StarSystem.orbit(d.giants[g]) < orbit) i++;
        return orbitR(i, orbits(d, all));
    }

    private static double[] round(double[] of, double angle, double far) {
        double a = Math.toRadians(angle - 90);
        return new double[]{of[0] + Math.cos(a) * far, of[1] + Math.sin(a) * far, of[2]};
    }

    private static double[] place(Dot d, List<World> all, int giant) {
        double angle = StarSystem.bearing(d.giants[giant]);
        for (World w : all) if (w.giant == giant && !w.moon) { // clear of the planet beside it
            double off = Math.floorMod((int) angle - w.angle + 180, 360) - 180;
            if (Math.abs(off) < 24) angle = w.angle + (off < 0 ? -24 : 24);
        }
        return round(d.at(), angle, ring(d, all, giant));
    }

    /** Where one of a star's worlds is. */
    private static double[] place(Dot d, List<World> all, World w) {
        if (w.moon && w.giant < d.giants.length) return round(place(d, all, w.giant), w.angle, MOON);
        return round(d.at(), w.angle, ring(d, all, w));
    }

    private double[] place(Dot d, World w) {
        List<World> all = worlds(d);
        return all.contains(w) ? place(d, all, w) : d.at();
    }

    private static double size(World w) {
        if (w.moon) return 0.13;
        return w.id.isEmpty() ? 0.2 : w.planet == null ? 0.33 : 0.24 + 0.05 * Math.min(2, w.planet.gravity());
    }

    /** Where the ship waits: over the world it is on, or off its star. */
    private double[] rest() {
        Dot d = stars.get(at);
        if (!orbit) for (World w : worlds(d)) if (w.id.equals(here)) {
            double[] p = place(d, w);
            return new double[]{p[0] - 0.3, p[1], p[2] + size(w) + 0.36};
        }
        double[] s = d.at();
        return new double[]{s[0] + 0.75, s[1] + 0.85, s[2] + 0.35};
    }

    /** Where the ship is now. */
    private double[] ship() {
        return flight == null ? rest() : along(progress(flight));
    }

    private static double progress(Flight f) {
        return Math.max(0, Math.min(1, (Util.getMillis() - f.start) / (double) f.ms));
    }

    /** Partway along the flight, slow at both ends and rising a little over the disc. */
    private double[] along(double t) {
        t = Math.max(0, Math.min(1, t));
        double k = t * t * (3 - 2 * t), far = Math.hypot(flight.to[0] - flight.from[0], flight.to[1] - flight.from[1]);
        double[] p = new double[3];
        for (int i = 0; i < 3; i++) p[i] = flight.from[i] + (flight.to[i] - flight.from[i]) * k;
        p[2] += Math.sin(Math.PI * k) * far * 0.05;
        return p;
    }

    /** How near the camera is to being beside a star, 0 to 1: what brings out planets and orbits. */
    private double near() {
        return 1 - smooth(13, 34, camera.distance());
    }

    private double near(Dot d) {
        return near() * (1 - smooth(1.5, 5, camera.from(d.x, d.y)));
    }

    private static double smooth(double from, double to, double v) {
        double t = Math.max(0, Math.min(1, (v - from) / (to - from)));
        return t * t * (3 - 2 * t);
    }

    // ---- what can be done -------------------------------------------------------------------------------------

    /** Ships fly in space: picking a planet of this star sets a course to it, and any other star is a warp. */
    private static boolean flies() {
        return dev.primordia.neoforge.voyage.space.Deep.on();
    }

    private int cost(World w) {
        if (w.planet == null || flies() && star == at) return 0;
        if (w.read()) return orbit && at == star ? 0 : DriveRange.cost(stars.get(at).distance(stars.get(star)));
        if (w.planet.ring() == 0) return orbit && at == star ? 0 : DriveRange.cost(stars.get(at).distance(stars.get(star)));
        return DriveRange.planetCost(PlanetRules.fuel(w.id, w.planet), stars.get(at).distance(stars.get(star)), orbit && at == star);
    }

    /** Why the picked jump can't happen, as far as the client can tell; null if it can. */
    /** What a scan says of a planet's finds: how many signals, never what they are. */
    private static String signals(int n) {
        return n <= 0 ? "" : " " + Tidepool.tr(n == 1 ? "voyage.chart.scan.signal" : "voyage.chart.scan.signals", n);
    }

    private String refusal(World w) {
        if (w.id.isEmpty()) return !flies() ? "no_world" : star == at ? null : hopRefusal();
        if (w.id.equals(here)) return orbit ? null : "already_there"; // from an orbit, back down is always open
        if (PlanetRules.HOME.equals(w.id)) return null;
        Planet p = w.planet;
        if (!p.reachable()) return "closed";
        if (p.ring() == 0 && waymarks < waymarksNeeded) return "kiln_shut";
        if (p.ring() > drive) return "ring_locked";
        if (p.ring() == 0 && at != star && !inReach(stars.get(at), stars.get(star))) return !flies() ? "kiln_far" : route().isPresent() ? null : "kiln_route";
        if (w.read() && at != star && !inReach(stars.get(at), stars.get(star))) return "star_far";
        if (PlanetRules.tooHeavy(p, reach, cost(w))) return "too_heavy";
        if (fuel < cost(w)) return "no_fuel";
        return null;
    }

    /** Why a hop to the picked star can't happen, by the same rules the server uses; null if it can. */
    private String hopRefusal() {
        Dot from = stars.get(at), to = stars.get(star);
        Star a = plain(from), b = plain(to);
        Optional<Charting.Refusal> no = Charting.refusal(true, true, a, b, to.charted() ? Charting.State.CHARTED : Charting.State.SEEN, core.reach(a, b, reach), fuel);
        // In space a star past reach is a route of hops, and a hop the tank can't pay the hull may: the server says which.
        if (flies() && no.filter(Charting.Refusal.OUT_OF_RANGE::equals).isPresent()) return route().isPresent() ? null : "no_route";
        if (flies() && no.filter(Charting.Refusal.NO_FUEL::equals).isPresent()) return null;
        return no.map(r -> r.name().toLowerCase(Locale.ROOT)).orElse(null);
    }

    private static Star plain(Dot d) {
        return new Star(d.address, d.x, d.y, "", d.kind, Star.Role.NONE, -1, List.of());
    }

    /** Whether the ship hops from one star to another at once. */
    private boolean inReach(Dot from, Dot to) {
        return from.distance(to) <= core.reach(plain(from), plain(to), reach);
    }

    private long routeFor = Long.MIN_VALUE;
    private Optional<Routes.Route> route = Optional.empty();

    /** The route the server would plot to the picked star past reach, through the stars this map knows; worked out once a pick. */
    private Optional<Routes.Route> route() {
        long key = ((long) at << 40) ^ ((long) star << 16) ^ reach;
        if (key == routeFor) return route;
        routeFor = key;
        route = Optional.empty();
        Dot from = stars.get(at), to = stars.get(star);
        if (!flies() || from == null || to == null || at == star || inReach(from, to)) return route;
        List<Star> all = new ArrayList<>();
        java.util.Map<Integer, Charting.State> known = new java.util.HashMap<>();
        for (Dot d : stars.values()) {
            all.add(new Star(d.address, d.x, d.y, "", d.kind, Star.Role.NONE, -1, List.of()));
            known.put(d.address, d.charted() ? Charting.State.CHARTED : Charting.State.SEEN);
        }
        route = Routes.plot(all, new Star(from.address, from.x, from.y, "", from.kind, Star.Role.NONE, -1, List.of()),
                new Star(to.address, to.x, to.y, "", to.kind, Star.Role.NONE, -1, List.of()), known, reach, core);
        return route;
    }

    /** Whether the main button lands on the picked planet; otherwise it hops to the star. */
    private boolean landing() {
        return system && world != null && (!world.id.isEmpty() || star == at || flies());
    }

    /** Whether the ship is on its way, or about to be: nothing else can be asked of it. */
    private boolean busy() {
        return flight != null || dive != 0 || asked != 0;
    }

    // ---- moving about -----------------------------------------------------------------------------------------

    /** Goes in beside a star. */
    private void enter(Dot d) {
        towards = "";
        if (star != d.address || !system || world == null) {
            star = d.address;
            world = firstPick();
        }
        system = true;
        showEmpires = false;
        double[] p = d.at();
        camera.fly(p[0], p[1], p[2], BESIDE);
        rebuildWidgets();
    }

    /**
     * Shows a teammate or a colony, ready to go to: the planet if this map has read it, else its star. Going there is
     * the same flight as to anywhere else, at the same cost.
     */
    private void show(int address, String planet, String who) {
        Dot d = stars.get(address);
        if (d == null || busy()) return;
        World w = worlds(d).stream().filter(o -> !planet.isEmpty() && o.id.equals(planet)).findFirst().orElse(null);
        star = address;
        world = w == null ? firstPick() : w;
        if (w != null || address == at) enter(d);
        else leave(AMONG);
        towards = who;
        rebuildWidgets();
    }

    /** Who is at a star, or on one of its planets. */
    private List<String> who(int address, String planet) {
        return mates.stream().filter(m -> m.star == address && (planet == null || planet.equals(m.planet))).map(Mate::name).toList();
    }

    private boolean alarmed(int address, String planet) {
        return alarms.stream().anyMatch(a -> a.star == address && (planet == null || planet.equals(a.planet)));
    }

    /** Goes out among the stars, about the picked one. */
    private void leave(double distance) {
        towards = "";
        system = false;
        showEmpires = false;
        camera.fly(stars.get(star).x, stars.get(star).y, 0, distance);
        middle();
        rebuildWidgets();
    }

    /** The further out, the more the galaxy's own middle sits in the middle of the view. */
    private void middle() {
        double k = 1 - smooth(0.45, 1, camera.goal() / ours);
        camera.look(camera.goalX() * k, camera.goalY() * k, 0);
    }

    private void pickStar(Dot d) {
        towards = "";
        star = d.address;
        showEmpires = false;
        Tidepool.click();
        rebuildWidgets();
    }

    private void fly(double[] from, double[] to, Runnable then) {
        double far = Math.hypot(to[0] - from[0], to[1] - from[1]);
        flight = new Flight(from, to, Util.getMillis(), (long) Math.min(3600, 1700 + far * 22), then);
    }

    private void go() {
        if (busy() || readOnly) return;
        if (flies()) { // the ship itself goes: the map is out of its way
            PacketDistributor.sendToServer(new VoyagePayloads.Jump(!landing() ? Galaxies.STAR + star
                    : world.id.isEmpty() ? new dev.primordia.core.galaxy.PlanetId(Integer.toString(star), world.stub).dimension() : world.id));
            onClose();
            return;
        }
        if (!landing()) { // the server answers with the map again, at the new star
            asked = Util.getMillis();
            PacketDistributor.sendToServer(new VoyagePayloads.Jump(Galaxies.STAR + star));
            rebuildWidgets();
        } else if (star == at) dive();
        else fly(rest(), place(stars.get(star), world), this::dive);
        rebuildWidgets();
    }

    /** The ship goes down at the picked planet; the jump is asked for when it gets there ({@link #move}). */
    private void dive() {
        dive = Util.getMillis();
        double[] p = place(stars.get(star), world);
        camera.fly(p[0], p[1], p[2], 1.7);
    }

    /** What has happened since the last frame. */
    private void move() {
        long now = Util.getMillis();
        double seconds = drawnAt == 0 ? 0 : Math.min(0.1, (now - drawnAt) / 1000.0);
        drawnAt = now;
        if (asked != 0 && now - asked > ANSWER_MS) { // refused: the server said why over the hotbar
            asked = 0;
            rebuildWidgets();
        }
        if (flight != null) {
            double t = progress(flight), far = Math.hypot(flight.to[0] - flight.from[0], flight.to[1] - flight.from[1]);
            double[] p = along(t);
            // Out far enough to see the stars go by, then in again on the way down.
            camera.fly(p[0], p[1], p[2], t < 0.72 ? Math.max(22, Math.min(110, far * 1.3)) : BESIDE + 3);
            if (t >= 1) {
                Runnable then = flight.then;
                flight = null;
                then.run();
            }
        }
        camera.step(seconds);
        if (dive != 0 && now - dive >= DIVE_MS) {
            dive = 0;
            PacketDistributor.sendToServer(new VoyagePayloads.Jump(world.id));
            onClose();
        }
    }

    // ---- widgets and input ------------------------------------------------------------------------------------

    @Override
    protected void init() {
        this.font = Tidepool.font();
        lens();
        Tidepool.Rect f = panel();
        int x = f.x() + EDGE, w = f.w() - 2 * EDGE, half = (w - 4) / 2, y = f.bottom() - EDGE - Tidepool.BUTTON_H;
        go = TidepoolButton.tide(Component.literal(Tidepool.tr(flies() ? landing() && star == at ? "voyage.chart.course" : "voyage.chart.warp" : landing() ? "voyage.chart.jump" : "voyage.chart.hop")), b -> go())
                .bounds(x + half + 4, y, half, Tidepool.BUTTON_H).theme(T).primary().build();
        if (!towards.isEmpty()) go.setMessage(Component.literal(Tidepool.fit(font, Tidepool.tr("voyage.chart.fly_to", towards), half - 8)));
        if (readOnly) { // at a chart table: the helm sets the course
            go.setMessage(Component.literal(Tidepool.tr("voyage.chart.read_only")));
            go.active = false;
        }
        addRenderableWidget(go);
        addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("voyage.chart.stay")), b -> onClose())
                .bounds(x, y, half, Tidepool.BUTTON_H).theme(T).build());
        addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr(system ? "voyage.chart.galaxy" : "voyage.chart.system")), b -> {
            if (busy()) return;
            if (system) leave(ours);
            else enter(stars.get(star));
        }).bounds(x, y - 24, half, Tidepool.BUTTON_H).theme(T).build());
        if (!Empires.all().isEmpty())
            addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr(showEmpires ? "voyage.chart.back" : "voyage.chart.empires")), b -> {
                showEmpires = !showEmpires;
                rebuildWidgets();
            }).bounds(x + half + 4, y - 24, half, Tidepool.BUTTON_H).theme(T).build());
        // Hail whoever holds the star the ship is at, or at home see what your own town wants done.
        Dot here = stars.get(at);
        boolean home = here.role.equals(Star.Role.HOME.id) && !orbit;
        Holder held = owner(here).filter(h -> !h.id().startsWith(EmpireLand.TOWN)).orElse(null);
        if (!showEmpires && star == at && (home || held != null)) {
            String label = held == null ? Tidepool.tr("voyage.chart.town_jobs") : Tidepool.fit(font, Tidepool.tr("voyage.chart.hail", held.name()), w - 12);
            addRenderableWidget(TidepoolButton.tide(Component.literal(label), b ->
                    PacketDistributor.sendToServer(new VoyagePayloads.EnvoyAct(held == null ? Jobs.TOWN : EmpireLand.STAR + at, "open", ""))).bounds(x, y - 48, w, Tidepool.BUTTON_H).theme(T).build());
        }
        // The town's hunts: pick one to read its clues and see which stars they leave.
        if (!showEmpires && !hunts.isEmpty())
            addRenderableWidget(TidepoolButton.tide(Component.literal(hunt < 0 ? Tidepool.tr("voyage.chart.hunts", hunts.size()) : Tidepool.tr("voyage.chart.hunt", hunt + 1, hunts.size())), b -> {
                hunt = hunt + 1 >= hunts.size() ? -1 : hunt + 1;
                dim();
                rebuildWidgets();
            }).bounds(6, 6, 120, Tidepool.BUTTON_H).theme(T).build());
        // Colonies under threat, then teammates, up from the corner: each is a place to go.
        if (!showEmpires) {
            int up = height - 33, shown = 0;
            for (Alarm a : alarms) {
                if (!stars.containsKey(a.star) || shown >= PLACES) continue;
                long left = Math.max(0, a.until - Util.getMillis()) / 60_000;
                String label = a.until == 0 ? Tidepool.tr("voyage.chart.alarm_now", a.name) : Tidepool.tr("voyage.chart.alarm", a.name, left + 1);
                addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.fit(font, label, 118)), b -> show(a.star, a.planet, ""))
                        .bounds(6, up - 16 * shown++, 124, 14).theme(T).primary().build());
            }
            for (Mate m : mates) {
                Dot d = stars.get(m.star);
                if (d == null || shown >= PLACES) continue;
                String place = m.star == at && m.planet.equals(here) ? Tidepool.tr("voyage.chart.with_you") : worlds(d).stream().filter(o -> !m.planet.isEmpty() && o.id.equals(m.planet)).findFirst().map(this::worldName).orElse(title(d));
                addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.fit(font, Tidepool.tr("voyage.chart.mate", m.name, place), 118)), b -> show(m.star, m.planet, m.name))
                        .bounds(6, up - 16 * shown++, 124, 14).theme(T).build());
            }
        }
        // An empire that is calling is answered from here.
        if (!showEmpires && !ShipClient.callers().isEmpty()) {
            var c = ShipClient.callers().get(0);
            addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.fit(font, Tidepool.tr("voyage.talk.answer", c.name()), 208)), b -> ShipClient.answerCall())
                    .bounds(width / 2 - 110, 6, 220, Tidepool.BUTTON_H).theme(T).primary().build());
        }
        go.active = !readOnly && !busy() && (landing() ? refusal(world) : hopRefusal()) == null;
    }

    /** The star under a screen place, if one is. */
    private Dot starAt(double mx, double my) {
        if (!onMap(mx, my)) return null;
        Dot best = null;
        double bestD = 9 * 9;
        for (Dot d : stars.values()) {
            double[] p = d.at();
            MapCamera.Spot s = camera.spot(p[0], p[1], p[2]);
            if (fade(d, s) < 0.3) continue;
            double dx = mx - midX() - s.x(), dy = my - midY() - s.y(), dd = dx * dx + dy * dy;
            if (dd < bestD) { bestD = dd; best = d; }
        }
        return best;
    }

    private World worldAt(double mx, double my) {
        Dot d = stars.get(star);
        List<World> all = worlds(d);
        World best = null;
        double nearest = 1e9;
        for (int i = 0; i < all.size(); i++) {
            double[] p = place(d, all, all.get(i));
            MapCamera.Spot s = camera.spot(p[0], p[1], p[2]);
            double r = Math.max(9, size(all.get(i)) * camera.scale(s.depth()) + 3);
            if (s.shown() && s.depth() < nearest && Math.hypot(mx - midX() - s.x(), my - midY() - s.y()) <= r) {
                nearest = s.depth();
                best = all.get(i);
            }
        }
        return best;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        held = false;
        if (super.mouseClicked(mx, my, button)) return true;
        if (!onMap(mx, my)) return false;
        held = true;
        if (button != 0 || busy()) return true;
        World w = system ? worldAt(mx, my) : null;
        if (w != null) {
            world = w;
            towards = "";
            showEmpires = false;
            Tidepool.click();
            rebuildWidgets();
            return true;
        }
        Dot d = starAt(mx, my);
        if (d == null || system && d.address == star) return true;
        long now = Util.getMillis();
        boolean twice = clickedStar == d.address && now - clickedAt < 350;
        clickedStar = d.address;
        clickedAt = now;
        if (system) { // a neighbour in the sky behind: go over to it
            Tidepool.click();
            enter(d);
        } else {
            pickStar(d);
            if (twice) enter(d);
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        held = false;
        return super.mouseReleased(mx, my, button);
    }

    /** Out among the stars a drag moves the galaxy and a right drag turns it; beside a star both turn. */
    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (!held) return super.mouseDragged(mx, my, button, dx, dy);
        if (button == 0 && !system && !busy()) camera.drag(mx - dx - midX(), my - dy - midY(), dx, dy);
        else camera.turn(-dx * 0.011, dy * 0.009);
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sideways, double up) {
        if (showEmpires && panel().contains(mx, my)) {
            listed = Math.max(0, Math.min(more, listed - (int) Math.signum(up)));
            return true;
        }
        if (!onMap(mx, my) || up == 0) return super.mouseScrolled(mx, my, sideways, up);
        if (busy()) return true;
        double factor = Math.pow(0.78, up), next = camera.goal() * factor;
        if (system) {
            if (next > SYSTEM) leave(next);
            else {
                double[] p = stars.get(star).at();
                camera.fly(p[0], p[1], p[2], Math.max(NEAREST, next));
            }
            return true;
        }
        Dot over = starAt(mx, my);
        double[] on = over != null ? over.at() : camera.onDisc(mx - midX(), my - midY());
        if (on == null) on = new double[]{camera.goalX(), camera.goalY()};
        if (next < SYSTEM) { // near enough: on in to the star under the pointer, or the nearest one to it
            double[] p = on;
            enter(over != null ? over : stars.values().stream().min(Comparator.comparingDouble(d -> Math.hypot(d.x - p[0], d.y - p[1]))).orElseThrow());
        } else {
            camera.zoom(factor, on[0], on[1]);
            if (up < 0) middle();
        }
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fillGradient(0, 0, width, height, 0xFF050B16, 0xFF0B1526);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        move();
        if (minecraft == null || minecraft.screen != this) return; // it arrived, and the map closed
        renderBackground(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = panel();
        space.begin(g, midX(), midY());
        space.galaxy(radius, extent, 0.3 + 0.7 * smooth(9, 70, camera.distance()), width * 1.6, height);
        drawStars();
        drawSystems(g);
        space.end();
        // The ship is a real model with depth: what follows goes over it.
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);

        Dot over = busy() || held ? null : starAt(mouseX, mouseY);
        drawNames(g, over);
        heading(g);
        if (dive != 0) { // into the planet's sky
            double k = smooth(0.45, 1, (Util.getMillis() - dive) / (double) DIVE_MS);
            g.fill(0, 0, width, height, alpha(Tidepool.lighten(colour(world.planet)), (int) (k * 235)));
        }
        T.panel(g, f);
        if (showEmpires) empires(g, f);
        else side(g, f);
        if (!showEmpires && hunt >= 0) clues(g);
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
        List<String> tip = over == null || system ? List.of() : tip(over);
        if (!tip.isEmpty()) Tidepool.tooltip(g, font, tip, mouseX, mouseY, width, height);
    }

    static int colour(Star.Kind k) {
        return switch (k) {
            case RED -> 0xFFF08A6A;
            case YELLOW -> 0xFFFFE08A;
            case BLUE -> 0xFF9CD0FF;
            case BINARY -> 0xFFFFC46A;
            case BLACK_HOLE -> 0xFFB48AF0;
            case YOUNG -> 0xFFF4B8DC;
            case CENTRE -> 0xFFFF8A3A;
        };
    }

    /** A planet's colour on the map, from its worst hazard. */
    static int colour(Planet p) {
        if (p == null) return 0xFF7FE3D4;
        if (p.ring() == 0) return 0xFFFF8A3A;
        List<Hazard> hz = p.hazardList();
        if (hz.isEmpty()) return 0xFFB9E08A;
        return switch (hz.get(0)) {
            case NO_AIR -> 0xFFB8BEC8;
            case HEAT -> 0xFFE8643A;
            case COLD -> 0xFFA8DCF0;
            case PRESSURE -> 0xFF4A86D8;
            case DARK -> 0xFF6A9A4A;
        };
    }

    /** The colour of the mark on a star whose people some team has seen. */
    private static final int PEOPLE_SPARK = 0xFFB040;

    private static int alpha(int colour, int a) {
        return colour & 0x00FFFFFF | a << 24;
    }

    private Optional<Holder> owner(Dot d) {
        Holder e = holders.get(d.empire);
        // The Gloam's stars are free once someone has rekindled the Kiln.
        return e == null || e.core() && kilnLit ? Optional.empty() : Optional.of(e);
    }

    private String title(Dot d) {
        return d.charted() ? d.name : Tidepool.tr("voyage.chart.uncharted");
    }

    private static String kindName(Dot d) {
        if (d.kind == Star.Kind.BINARY && !d.role.equals(Star.Role.HOME.id)) {
            var pair = dev.primordia.core.galaxy.StarPairs.of(d.address, d.x, d.y);
            return Tidepool.tr("voyage.star.pair", Tidepool.tr("voyage.star.sun." + pair.primary().id), Tidepool.tr("voyage.star.sun." + pair.companion().id));
        }
        return Tidepool.tr("voyage.star." + (d.role.equals(Star.Role.HOME.id) ? d.role : d.kind.id));
    }

    /** How strongly a star shows, 0 to 1: one between the eye and what it looks at fades out of the way. */
    private double fade(Dot d, MapCamera.Spot s) {
        if (!s.shown()) return 0;
        return Math.max(near(d), smooth(0.35, 0.75, s.depth() / camera.distance()));
    }

    private void drawStars() {
        double out = 1 - near(), blink = Util.getMillis() / 1000.0;
        boolean many = stars.size() > 2000;
        // The empires' space, as a tint in the dust round their stars.
        for (Dot d : stars.values()) owner(d).ifPresent(e -> {
            double[] p = d.at();
            MapCamera.Spot s = camera.spot(p[0], p[1], p[2]);
            if (Math.abs(s.x()) > width || Math.abs(s.y()) > height) return;
            space.glow(space.x(s), space.y(s), Math.min(height, SPACE * 1.2 * camera.scale(s.depth())), e.colour(), 0.5 * fade(d, s) * (0.4 + 0.6 * out));
        });
        // Too small to make out from very far off, where the tint does for it.
        if (out > 0.05 && SPACE * camera.scale(camera.distance()) > 2.5) for (Edge b : borders) {
            MapCamera.Spot s = camera.spot(b.from[0], b.from[1], 0);
            if (s.shown() && Math.abs(s.x()) < width && Math.abs(s.y()) < height) space.line(b.from, b.to, 0.8, alpha(b.colour, (int) (150 * out)));
        }
        // How far the drive reaches, from where the ship is.
        Dot from = stars.get(at);
        if (out > 0.02 && flight == null) space.ring(new double[]{from.x, from.y, 0}, reach, 240, true, 0.9, alpha(TEAL, (int) (190 * out)));
        // The route to a star past reach: a line through each stop.
        if (flight == null) route().ifPresent(r -> {
            Dot prev = from;
            for (int a : r.stars()) {
                Dot next = stars.get(a);
                if (next == null) break;
                space.line(prev.at(), next.at(), 1.1, alpha(0xF0C060, (int) (200 * Math.max(0.3, out))));
                prev = next;
            }
        });
        for (Dot d : stars.values()) { // black holes that lead to one another
            Dot other = stars.get(d.link);
            if (other != null && other.charted() && d.address < other.address) space.line(d.at(), other.at(), 0.8, alpha(0xB48AF0, (int) (130 * out)));
        }
        for (Dot d : stars.values()) {
            double[] p = d.at();
            MapCamera.Spot s = camera.spot(p[0], p[1], p[2]);
            double k = fade(d, s);
            if (k < 0.02 || Math.abs(s.x()) > width || Math.abs(s.y()) > height) continue;
            double close = near(d), x = space.x(s), y = space.y(s), real = sun(d) * camera.scale(s.depth());
            // A dot when far; its true size once the camera is beside it.
            double r = Math.max(d.charted() ? 1.25 : 0.85, Math.min(real, 2.6 + (real - 2.6) * close));
            boolean inReach = inReach(from, d);
            double bright = k * (d.charted() ? 1 : 0.8) * (inReach ? 1 : 0.6) * (dimmed.contains(d.address) ? 0.2 : 1);
            var pair = d.kind == Star.Kind.BINARY ? dev.primordia.core.galaxy.StarPairs.of(d.address, d.x, d.y) : null;
            int c = colour(pair == null ? d.kind : pair.primary()) & 0xFFFFFF;
            if (d.kind == Star.Kind.CENTRE) {
                double beat = 1 + 0.08 * Math.sin(blink * 1.7) + 0.05 * Math.sin(blink * 4.1);
                space.glow(x, y, r * 7 * beat, kilnLit ? 0xFFC24A : 0xE0501A, 0.55 * k);
                space.glow(x, y, r * 2.4, kilnLit ? 0xFFE8B0 : 0xFF7A2A, bright);
                continue;
            }
            double wide = 4.2 - 1.2 * close;
            if (d.kind == Star.Kind.BLACK_HOLE) {
                space.glow(x, y, r * wide * 1.1, c, 0.7 * bright);
                continue;
            }
            if (many && real < 0.85 && !d.charted()) { // thousands of far lights: one glow does for each
                space.glow(x, y, r * 1.9, c, bright);
                continue;
            }
            space.glow(x, y, r * wide, c, 0.75 * bright);
            space.glow(x, y, r * 1.9, c, bright);
            space.glow(x, y, r * 1.4, 0xFFFFFF, bright);
            // A people seen there: a small warm spark below the star, like a fire seen from far off.
            if (d.people) space.glow(x + r * 2.2, y + r * 2.2, Math.max(1.1, r * 0.7), PEOPLE_SPARK, bright);
            if (!d.sick.isEmpty()) space.glow(x + r * 2.6, y - r * 2.6, 2.2, SICK, 0.6 + 0.4 * Math.sin(blink * 3)); // a planet there is sick
            if (alarmed(d.address, null)) space.halo(x, y, 6 + 5 * (blink % 1), 1.2, alpha(ALARM, (int) (230 * (1 - blink % 1) * Math.max(0.4, out)))); // a colony there is under threat
            if (pair != null && r > 1.6) { // its second sun, in its own colour
                int second = colour(pair.companion()) & 0xFFFFFF;
                double big = pair.companion() == Star.Kind.RED ? 1.9 : pair.companion() == Star.Kind.BLUE ? 1.3 : 1.6;
                space.glow(x + r * 1.9, y - r * 0.9, r * big, second, bright);
                space.glow(x + r * 1.9, y - r * 0.9, r * big * 0.47, 0xFFFFFF, bright);
            }
        }
        space.flush();
    }

    private static double sun(Dot d) {
        return switch (d.kind) {
            case RED -> 0.42;
            case BLUE -> 0.5;
            case CENTRE -> 0.62;
            case BLACK_HOLE, YOUNG -> 0.38;
            default -> 0.46;
        };
    }

    /** What is beside the star the camera is at, and the ship wherever it is. */
    private void drawSystems(GuiGraphics g) {
        List<Thing> things = new ArrayList<>();
        for (Dot d : stars.values()) {
            double k = near(d);
            if (k < 0.02) continue;
            double[] sun = d.at();
            MapCamera.Spot s = camera.spot(sun[0], sun[1], sun[2]);
            double u = camera.scale(s.depth());
            if (d.kind == Star.Kind.YOUNG) for (int i = 0; i < 90; i++) { // still in its dust, no planets yet
                double a = i * 2.39996, r = 0.9 + 2.2 * (i % 30) / 30;
                MapCamera.Spot q = camera.spot(sun[0] + Math.cos(a) * r, sun[1] + Math.sin(a) * r, sun[2]);
                if (q.shown()) space.glow(space.x(q), space.y(q), 0.5 * u, 0xC890B8, 0.22 * k);
            }
            if (d.kind == Star.Kind.BLACK_HOLE) {
                for (int i = 0; i < 3; i++) space.ring(sun, 0.62 + i * 0.14, 72, false, 1.6 - i * 0.4, alpha(0xD8B8FF, (int) (k * (200 - i * 60))));
                things.add(new Thing(s.depth(), () -> space.ball(space.x(s), space.y(s), 0.36 * u * k, 0x000000, 0x000000, null, 0, 0)));
            }
            List<World> all = worlds(d);
            for (int i = 0; i < all.size(); i++) {
                World w = all.get(i);
                double[] p = place(d, all, w);
                if (w.moon) space.ring(place(d, all, w.giant), MOON, 48, false, 0.6, alpha(d.address == star && w.equals(world) ? GOLD : 0x6F92BC, (int) (k * 90)));
                else space.ring(sun, ring(d, all, w), 128, false, 0.7, alpha(d.address == star && w.equals(world) ? GOLD : 0x6F92BC, (int) (k * 120)));
                things.add(new Thing(camera.spot(p[0], p[1], p[2]).depth(), () -> drawWorld(d, w, p, k)));
            }
            for (int i = 0; i < d.giants.length; i++) {
                double[] p = place(d, all, i);
                int[] c = StarSystem.colours(StarSystem.packedLook(d.giants[i]));
                long seed = d.address * 31L + i;
                if (alone(all, i)) space.ring(sun, ring(d, all, i), 128, false, 0.7, alpha(0x6F92BC, (int) (k * 120)));
                MapCamera.Spot q = camera.spot(p[0], p[1], p[2]);
                if (q.shown()) things.add(new Thing(q.depth(), () -> {
                    double r = GIANT * camera.scale(q.depth()) * k;
                    space.glow(space.x(q), space.y(q), r * 1.5, c[0], 0.4 * k);
                    space.ball(space.x(q), space.y(q), r, c[0], c[1], camera.facing(sun[0] - p[0], sun[1] - p[1], sun[2] - p[2]), seed, Util.getMillis() / 20000.0, true);
                }));
            }
        }
        double[] ship = ship();
        // Diving, it is always between the viewer and the planet.
        things.add(new Thing(dive != 0 ? 0 : camera.spot(ship[0], ship[1], ship[2]).depth(), () -> drawShip(g)));
        things.sort(Comparator.comparingDouble(Thing::depth).reversed());
        for (Thing t : things) t.draw.run();
    }

    private void drawWorld(Dot d, World w, double[] p, double k) {
        MapCamera.Spot s = camera.spot(p[0], p[1], p[2]);
        if (!s.shown()) return;
        double x = space.x(s), y = space.y(s), r = size(w) * camera.scale(s.depth()) * k;
        boolean open = !w.id.isEmpty() && (w.planet == null || w.planet.reachable());
        int land = w.id.isEmpty() ? 0x6E8198 : w.planet == null ? 0x6FC06A : colour(w.planet) & 0xFFFFFF;
        if (w.read()) land = scan.getCompound(w.id).getInt("Land");
        int sea = w.read() ? scan.getCompound(w.id).getInt("Low") : w.id.isEmpty() ? 0x56677C : w.planet == null ? 0x3E86D0 : Tidepool.darken(colour(w.planet)) & 0xFFFFFF;
        if (waters.getIntArray(w.id).length == 2) {
            int[] now = dev.primordia.core.voyage.WaterRules.fromAfar(land, sea, waters.getIntArray(w.id)[0], waters.getIntArray(w.id)[1]);
            land = now[0];
            sea = now[1];
        }
        if (!open && !w.id.isEmpty()) {
            land = SpaceDraw.shade(land, 0.6) & 0xFFFFFF;
            sea = SpaceDraw.shade(sea, 0.6) & 0xFFFFFF;
        }
        double[] sun = d.at();
        if (!w.id.isEmpty()) space.glow(x, y, r * 1.7, land, 0.5 * k); // its air
        space.ball(x, y, r, land, sea, camera.facing(sun[0] - p[0], sun[1] - p[1], sun[2] - p[2]), w.id.hashCode() * 31L + w.stub + d.address, Util.getMillis() / 14000.0);
        if (d.address == star && w.equals(world) && dive == 0) space.halo(x, y, r + 3, 1, alpha(GOLD, (int) (255 * k)));
        Empire post = w.id.isEmpty() ? null : Empires.all().get(empires.getCompound("Posts").getString(w.id));
        if (post != null) { // a pip in the colour of the empire whose Trade Post is there
            double px = x + r * 0.8 + 1, py = y - r * 0.8 - 4;
            space.line(px - 1, py + 1.5, px + 4, py + 1.5, 5, alpha(INK, (int) (255 * k)));
            space.line(px, py + 1.5, px + 3, py + 1.5, 3, alpha(post.colour(), (int) (255 * k)));
        }
    }

    private void drawShip(GuiGraphics g) {
        long now = Util.getMillis();
        double[] p = ship();
        double dx = Math.cos(now / 5000.0) * 0.3 + 1, dy = -0.55, bank = Math.sin(now / 1700.0) * 4, shrink = 1;
        if (flight != null) {
            double t = progress(flight);
            dx = flight.to[0] - flight.from[0];
            dy = flight.to[1] - flight.from[1];
            // Its engine's light, where it was a moment ago.
            for (int i = 1; i <= 26; i++) {
                double back = t - i * 0.009;
                if (back < 0) break;
                double[] q = along(back);
                MapCamera.Spot s = camera.spot(q[0], q[1], q[2]);
                if (s.shown()) space.glow(space.x(s), space.y(s), 7 - i * 0.2, i < 5 ? 0xFFF0C0 : 0x6FC8F0, 0.75 * (1 - i / 27.0));
            }
        } else if (dive != 0) {
            double t = Math.min(1, (now - dive) / (double) DIVE_MS), k = 1 - (1 - t) * (1 - t);
            double[] to = place(stars.get(star), world), from = star == at ? rest() : to;
            dx = to[0] - from[0] + 0.01;
            dy = to[1] - from[1] - 0.01;
            for (int i = 0; i < 3; i++) p[i] = from[i] + (to[i] - from[i]) * k;
            shrink = 1 - 0.9 * t * t;
        }
        MapCamera.Spot s = camera.spot(p[0], p[1], p[2]);
        if (!s.shown()) return;
        double near = near();
        // Large enough to find when the whole galaxy is on show.
        double length = Math.min(90, Math.max(17, 0.78 * camera.scale(s.depth()))) * shrink;
        double x = space.x(s), y = space.y(s) - (flight == null ? (1 - near) * 11 : 0) + Math.sin(now / 600.0) * 1.2;
        space.glow(x, y, length * 0.9, 0x7FE3D4, 0.3);
        space.flush();
        ShipPreview.fly(g, design, x, y, (float) length, (float) camera.bearing(dx, dy), (float) camera.tipDegrees(), (float) bank,
                ShipClient.speciesPaint(Minecraft.getInstance().player));
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
    }

    /** What the view is of, over its top left corner. */
    private void heading(GuiGraphics g) {
        Dot d = stars.get(star);
        g.drawString(font, Tidepool.title(system ? title(d) : getTitle().getString()), 10, 9, T.head(), true);
        String under = flight != null ? "" : system && orbit && star == at && !flies() ? Tidepool.tr("voyage.chart.in_orbit") : system ? kindName(d) : "";
        if (!under.isEmpty()) g.drawString(font, under, 10, 23, orbit && star == at && !flies() ? TEAL : T.muted(), true);
        g.drawString(font, Tidepool.money(MoneyClient.balance()), 10, 37, T.head(), true);
        String how = Tidepool.tr(system ? "voyage.chart.controls_star" : "voyage.chart.controls");
        g.drawString(font, Tidepool.fit(font, how, panel().x() - 16), 10, height - 15, DIM, true);
        if (system && !busy() && worlds(d).isEmpty())
            Tidepool.centred(g, font, Tidepool.tr(d.charted() ? "voyage.chart.no_planets" : "voyage.chart.hop_to_chart"), (int) midX(), height - 34, T.muted(), true);
    }

    private List<String> tip(Dot d) {
        List<String> tip = new ArrayList<>(List.of(title(d), kindName(d)));
        owner(d).ifPresent(e -> tip.add(Tidepool.tr("voyage.chart.held_by", e.name())));
        if (!d.by.isEmpty()) tip.add(Tidepool.tr("voyage.chart.charted_by", d.by, d.day));
        for (Alarm a : alarms) if (a.star == d.address) tip.add(Tidepool.tr("voyage.chart.under_threat", a.name));
        List<String> who = who(d.address, null);
        if (!who.isEmpty()) tip.add(Tidepool.tr("voyage.chart.here", String.join(", ", who)));
        return tip;
    }

    private void drawNames(GuiGraphics g, Dot over) {
        if (dive != 0) return;
        double near = near();
        if (near > 0.5) {
            if (!system) return;
            Dot d = stars.get(star);
            List<World> all = worlds(d);
            if (near(d) < 0.5) return;
            for (int i = 0; i < all.size(); i++) {
                World w = all.get(i);
                double[] p = place(d, all, w);
                MapCamera.Spot s = camera.spot(p[0], p[1], p[2]);
                if (!s.shown()) continue;
                Tidepool.centred(g, font, worldName(w), (int) (midX() + s.x()), (int) (midY() + s.y() + size(w) * camera.scale(s.depth()) + 5), alarmed(d.address, w.id) ? alpha(ALARM, 255) : w.equals(world) ? GOLD : T.text(), true);
                List<String> who = w.id.isEmpty() ? List.of() : who(d.address, w.id);
                if (!who.isEmpty()) Tidepool.centred(g, font, String.join(", ", who), (int) (midX() + s.x()), (int) (midY() + s.y() + size(w) * camera.scale(s.depth()) + 15), TEAL, true);
            }
            return;
        }
        Dot picked = stars.get(star);
        if (flight == null) { // the picked star, in a gold bracket
            double[] p = picked.at();
            MapCamera.Spot s = camera.spot(p[0], p[1], p[2]);
            if (s.shown()) bracket(g, (int) Math.round(midX() + s.x()), (int) Math.round(midY() + s.y()), 6);
        }
        // Names, the ones that matter most first, and none over another.
        List<Dot> named = new ArrayList<>(stars.values());
        named.removeIf(d -> !d.charted() && d.address != star || camera.distance() > 190 && d.address != star && d.address != at && d != over && !d.role.equals(Star.Role.CENTRE.id));
        named.sort(Comparator.comparingInt(d -> d.address == star ? 0 : d.address == at ? 1 : !d.role.isEmpty() ? 2 : 3));
        List<int[]> taken = new ArrayList<>(List.of(new int[]{0, 0, 14 + font.width(Tidepool.title(getTitle().getString())), 24}, new int[]{0, height - 17, panel().x(), height}));
        double[] ship = ship();
        MapCamera.Spot sh = camera.spot(ship[0], ship[1], ship[2]);
        int hx = (int) (midX() + sh.x()), hy = (int) (midY() + sh.y());
        if (flight != null) taken.add(new int[]{hx - 14, hy - 14, hx + 14, hy + 14});
        for (Dot d : stars.values()) { // teammates over their star, however far out the view is
            String name = String.join(", ", who(d.address, null));
            if (name.isEmpty()) continue;
            double[] p = d.at();
            MapCamera.Spot s = camera.spot(p[0], p[1], p[2]);
            int w = font.width(name), x = (int) (midX() + s.x()) - w / 2, y = (int) (midY() + s.y()) - (d.address == at ? 30 : 17);
            if (!s.shown() || x + w > panel().x()) continue;
            taken.add(new int[]{x, y, x + w, y + 9});
            g.drawString(font, name, x, y, TEAL, true);
        }
        for (Dot d : named) {
            double[] p = d.at();
            MapCamera.Spot s = camera.spot(p[0], p[1], p[2]);
            if (fade(d, s) < 0.5 || Math.abs(s.x()) > width || Math.abs(s.y()) > height) continue;
            String name = title(d);
            int w = font.width(name), x = (int) (midX() + s.x()) - w / 2, y = (int) (midY() + s.y()) + 8;
            if (x + w > panel().x() || taken.stream().anyMatch(r -> x < r[2] + 2 && r[0] < x + w + 2 && y < r[3] && r[1] < y + 9)) continue;
            taken.add(new int[]{x, y, x + w, y + 9});
            g.drawString(font, name, x, y, d.address == star ? GOLD : T.muted(), true);
        }
    }

    private static void bracket(GuiGraphics g, int x, int y, int b) {
        for (int[] k : new int[][]{{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) {
            int kx = x + k[0] * b, ky = y + k[1] * b;
            g.fill(Math.min(kx, kx - k[0] * 2), ky, Math.max(kx, kx - k[0] * 2) + 1, ky + 1, GOLD);
            g.fill(kx, Math.min(ky, ky - k[1] * 2), kx + 1, Math.max(ky, ky - k[1] * 2) + 1, GOLD);
        }
    }

    private String worldName(World w) {
        if (PlanetRules.HOME.equals(w.id)) return Tidepool.tr("voyage.chart.home");
        return w.planet != null ? w.planet.name() : Tidepool.tr(w.moon ? "voyage.chart.moon" : "voyage.chart.planet", w.label);
    }

    static String starCount(int n) {
        return n == 1 ? Tidepool.tr("voyage.chart.one_star") : Tidepool.tr("voyage.chart.stars", n);
    }

    /** The holders the panel lists: empires you have met by how you stand, then towns, then the rest by name. */
    private List<Holder> list() {
        CompoundTag met = empires.getCompound("Empires");
        List<Holder> out = new ArrayList<>(holders.values());
        out.sort(Comparator.comparingInt((Holder h) -> h.id().startsWith(EmpireLand.TOWN) ? 1 : met.getCompound(h.id()).getBoolean("Met") ? 0 : 2)
                .thenComparingInt(h -> -met.getCompound(h.id()).getInt("Meter")).thenComparing(Holder::name));
        return out;
    }

    /** The side panel as a list of who is out there: how each empire stands with your town, the towns with stars, and the latest news. */
    private void empires(GuiGraphics g, Tidepool.Rect f) {
        int x = f.x() + EDGE, y = f.y() + EDGE + 1, w = f.w() - 2 * EDGE;
        CompoundTag known = empires.getCompound("Empires"), teams = empires.getCompound("Teams");
        List<Holder> list = list();
        more = Math.max(0, list.size() - LISTED);
        listed = Math.min(listed, more);
        for (Holder h : list.subList(listed, Math.min(list.size(), listed + LISTED))) {
            g.fill(x, y + 1, x + 6, y + 7, 0xFF000000 | h.colour());
            g.drawString(font, Tidepool.fit(font, h.name(), w - 9), x + 9, y, T.head(), false);
            y += 9;
            CompoundTag st = known.getCompound(h.id());
            boolean met = st.getBoolean("Met");
            String stance = st.getString("Stance").isEmpty() ? "NEUTRAL" : st.getString("Stance");
            String line = teams.contains(h.id()) ? Tidepool.tr("voyage.chart.your_kind") + " · " + starCount(teams.getCompound(h.id()).getInt("Stars"))
                    : (met ? Tidepool.tr("voyage.stance." + stance.toLowerCase(Locale.ROOT)) + " " + st.getInt("Meter") : Tidepool.tr("voyage.chart.not_met"))
                    + " · " + (h.core() ? Tidepool.tr("voyage.chart.holds_kiln") : st.getString("Trait")
                    + (st.getString("Quirk").isEmpty() || st.getString("Quirk").equals("none") ? "" : ", " + Tidepool.tr("voyage.quirk." + st.getString("Quirk"))));
            g.drawString(font, Tidepool.fit(font, line, w - 9), x + 9, y, met ? HailScreen.stanceColour(stance) : T.muted(), false);
            y += 11;
        }
        if (more > listed) g.drawString(font, Tidepool.tr("voyage.chart.more", more - listed), x + 9, y, T.muted(), false);
        y += 11;
        var news = empires.getList("News", Tag.TAG_COMPOUND);
        int room = (f.bottom() - 58 - y) / 9;
        for (int i = news.size() - 1; i >= 0 && room > 0; i--) {
            for (var line : font.split(Component.literal("· " + HailScreen.newsLine(news.getCompound(i))), w)) {
                if (room-- <= 0) break;
                g.drawString(font, line, x, y, T.muted(), false);
                y += 9;
            }
        }
    }

    private void side(GuiGraphics g, Tidepool.Rect f) {
        int x = f.x() + EDGE, y = f.y() + EDGE + 1, w = f.w() - 2 * EDGE;
        // Fuel, as pips: a full tank makes any hop the drive can.
        g.drawString(font, Tidepool.tr("voyage.chart.fuel"), x, y, T.muted(), false);
        int px = x + font.width(Tidepool.tr("voyage.chart.fuel")) + 4;
        for (int i = 0; i < tank; i++, px += 9) {
            g.fill(px, y, px + 7, y + 7, INK);
            if (i < fuel) g.fill(px + 1, y + 1, px + 6, y + 6, GOLD);
        }
        y += 11;
        g.drawString(font, Tidepool.tr("voyage.chart.drive", drive, reach), x, y, T.muted(), false);
        // Who is flying: their philosophy and rank.
        var deeds = ShipClient.deeds();
        if (!deeds.philosophy().isEmpty()) {
            y += 11;
            String who = Tidepool.tr("voyage.chart.pilot", Tidepool.tr("philosophy." + deeds.philosophy()), dev.primordia.core.voyage.Ranks.rank(deeds.points()));
            g.drawString(font, Tidepool.fit(font, who, w), x, y, T.text(), false);
        }
        y += 14;
        if (system && world != null) world(g, x, y, w);
        else star(g, x, y, w);
    }

    /** The picked hunt's clues, under its button: who asked, then each clue. */
    private void clues(GuiGraphics g) {
        CompoundTag row = hunts.get(hunt);
        int x = 6, y = 10 + Tidepool.BUTTON_H, w = 200;
        List<String> lines = new ArrayList<>();
        lines.add(Tidepool.tr("voyage.chart.hunt_for", Tidepool.tr("voyage.chart.hunt_kind." + row.getString("Kind")), row.getString("Giver")));
        for (String c : ClueLines.of(row)) lines.add("· " + c);
        if (!clueHelp) lines.add(Tidepool.tr("voyage.chart.hunt_no_help"));
        int h = 6;
        for (String l : lines) h += font.split(Component.literal(l), w - 8).size() * 10;
        T.panel(g, new Tidepool.Rect(x, y, w, h));
        int ly = y + 4;
        for (int i = 0; i < lines.size(); i++) ly = wrap(g, lines.get(i), x + 4, ly, w - 8, i == 0 ? T.head() : T.text());
    }

    /** Text wrapped to the panel; returns the next line's y. */
    private int wrap(GuiGraphics g, String s, int x, int y, int w, int colour) {
        for (var line : font.split(Component.literal(s), w)) {
            g.drawString(font, line, x, y, colour, false);
            y += 10;
        }
        return y;
    }

    /** Each hazard by what it takes from a body, as the HUD shows it there, and its name. */
    private int hazards(GuiGraphics g, List<Hazard> list, int x, int y, int w) {
        int at = x;
        for (Hazard h : list) {
            String name = Tidepool.tr("voyage.hazard." + h.id);
            int wide = 11 + font.width(name);
            if (at > x && at + wide > x + w) {
                at = x;
                y += 10;
            }
            Tidepool.icon(g, "hazard_" + h.id, at, y - 1);
            g.drawString(font, name, at + 11, y, T.text(), false);
            at += wide + 6;
        }
        return y + 10;
    }

    private void star(GuiGraphics g, int x, int y, int w) {
        Dot d = stars.get(star);
        g.drawString(font, Tidepool.title(Tidepool.fitTitle(font, title(d), w)), x, y, T.head(), false);
        y = wrap(g, kindName(d), x, y + 13, w, T.text());
        int n = worlds(d).size();
        if (d.charted() || n > 0) y = wrap(g, n == 0 ? Tidepool.tr("voyage.chart.no_planets") : Tidepool.tr("voyage.chart.planet_count", n), x, y, w, T.muted());
        if (d.giants.length > 0) y = wrap(g, Tidepool.tr("voyage.chart.giant_count", d.giants.length), x, y, w, T.muted());
        if (owner(d).isPresent()) y = wrap(g, Tidepool.tr("voyage.chart.held_by", owner(d).get().name()), x, y, w, T.text());
        if (d.role.equals(Star.Role.CENTRE.id)) y = marks(g, x, y);
        if (!d.sick.isEmpty()) y = wrap(g, Tidepool.tr("voyage.chart.sick", d.sick), x, y, w, SICK | 0xFF000000);
        if (!d.by.isEmpty()) y = wrap(g, Tidepool.tr("voyage.chart.charted_by", d.by, d.day), x, y, w, T.muted());
        List<String> who = who(d.address, null);
        if (!who.isEmpty()) y = wrap(g, Tidepool.tr("voyage.chart.here", String.join(", ", who)), x, y, w, TEAL);
        for (Alarm a : alarms) if (a.star == d.address) y = wrap(g, Tidepool.tr("voyage.chart.under_threat", a.name), x, y, w, WARN);
        if (star != at) {
            double far = stars.get(at).distance(d);
            y = wrap(g, Tidepool.tr("voyage.chart.away", Math.round(far)), x, y, w, T.muted());
            if (inReach(stars.get(at), d)) y = wrap(g, Tidepool.tr(flies() ? "voyage.chart.warp_cost" : "voyage.chart.hop_cost", DriveRange.cost(far)), x, y, w, T.muted());
            else if (route().isPresent())
                y = wrap(g, Tidepool.tr("voyage.chart.route", route().get().hops(), route().get().total(), route().get().paidFor(fuel)), x, y, w, T.muted());
        }
        String why = hopRefusal();
        if (why != null) wrap(g, Tidepool.tr("voyage.chart.why_hop." + why), x, y + 3, w, why.equals("already_there") ? 0xFF7FE3D4 : WARN);
    }

    private int marks(GuiGraphics g, int x, int y) {
        g.drawString(font, Tidepool.tr("voyage.chart.waymarks", Math.min(waymarks, waymarksNeeded), waymarksNeeded), x, y, waymarks >= waymarksNeeded ? GOOD : GOLD, false);
        y += 10;
        int bar = kilnLitBy.lastIndexOf('|');
        if (bar > 0) {
            g.drawString(font, Tidepool.tr("voyage.chart.kiln_lit_by", kilnLitBy.substring(0, bar), kilnLitBy.substring(bar + 1)), x, y, GOLD, false);
            y += 10;
        }
        return y;
    }

    private void world(GuiGraphics g, int x, int y, int w) {
        Planet p = world.planet;
        g.drawString(font, Tidepool.title(Tidepool.fitTitle(font, worldName(world), w)), x, y, T.head(), false);
        y += 13;
        if (world.id.isEmpty()) {
            y = wrap(g, Tidepool.tr(star == at ? "voyage.chart.why.no_world" : "voyage.chart.unread"), x, y, w, T.text());
            String no = hopRefusal();
            if (no != null && star != at) wrap(g, Tidepool.tr("voyage.chart.why_hop." + no), x, y + 3, w, WARN);
            return;
        }
        String why = refusal(world);
        boolean locked = "ring_locked".equals(why) || "kiln_shut".equals(why);
        String about = p == null ? Tidepool.tr("voyage.chart.home_blurb") : world.read()
                ? Tidepool.tr("voyage.chart.scan." + scan.getCompound(world.id).getString("Life")) + (scan.getCompound(world.id).getBoolean("Sea") ? " " + Tidepool.tr("voyage.chart.scan.sea") : "")
                + signals(scan.getCompound(world.id).getInt("Signals")) : p.blurb();
        String kind = world.read() ? scan.getCompound(world.id).getString("Kind") : "";
        if (!kind.isEmpty()) y = wrap(g, kind, x, y, w, T.muted()) + 2;
        y = wrap(g, about, x, y, w, T.text()) + 2;
        if (world.read()) for (Tag line : scan.getCompound(world.id).getList("Traits", Tag.TAG_STRING))
            y = wrap(g, traitLine(line.getAsString()), x, y, w, T.muted());
        if (p != null && p.ring() == 0) y = marks(g, x, y);
        if (p != null && (p.ring() > 0 || p.reachable())) {
            y = wrap(g, Tidepool.tr("voyage.chart.gravity", Math.round(p.gravity() * 100)), x, y, w, T.muted());
            // The hazards share a line or two, so all four of the Kiln's fit.
            if (!p.hazardList().isEmpty()) {
                y = hazards(g, p.hazardList(), x, y, w);
                if (cover.contains(world.id)) {
                    int pct = (int) Math.round(cover.getDouble(world.id) * 100);
                    y = wrap(g, Tidepool.tr("voyage.chart.cover", pct), x, y, w, pct >= 100 ? GOOD : pct > 0 ? GOLD : 0xFFFF8A6A);
                    String lack = lacks.getString(world.id);
                    if (!lack.isEmpty()) y = wrap(g, Tidepool.tr("voyage.hazard.how." + lack), x, y, w, T.muted());
                }
            }
            if (p.ring() == 0 && !locked && at != star && route().isPresent())
                y = wrap(g, Tidepool.tr("voyage.chart.route", route().get().hops(), route().get().total(), route().get().paidFor(fuel)), x, y, w, T.muted());
            else if (!world.id.equals(here) && !locked && !(flies() && star == at)) y = wrap(g, Tidepool.tr(flies() ? "voyage.chart.warp_cost" : "voyage.chart.cost", cost(world)), x, y, w, T.muted());
        }
        if (why != null) wrap(g, Tidepool.tr("voyage.chart.why." + why, p == null ? 0 : p.ring()), x, y + 3, w, WARN);
    }

    /** A line of what a planet is like ({@link dev.primordia.core.galaxy.PlanetTraits}): its phrases joined, the first one whole. */
    static String traitLine(String keys) {
        StringBuilder out = new StringBuilder();
        for (String k : keys.split(",")) {
            if (out.length() > 0) out.append(", ");
            out.append(Tidepool.tr((out.length() == 0 ? "planet.trait." : "planet.trait.then.") + k));
        }
        return out.toString();
    }

    // ---- for development screenshots (DevShots) ----------------------------------------------------------------

    /** Beside a star, or out among the stars about one from this far off. */
    void devShow(boolean beside, int address, double distance) {
        if (beside) enter(stars.get(address));
        else {
            star = address;
            leave(distance);
        }
        camera.settle();
    }

    /** Starts the dive at the picked planet. Close the map before it lands: there is no server to ask. */
    void devDive() {
        dive();
    }

    void devEmpires(int from) {
        showEmpires = true;
        listed = from;
        rebuildWidgets();
    }

    /** Turns the view and picks a planet by its place in the list. */
    void devTurn(double by, int pick) {
        camera.turn(by, 0);
        camera.settle();
        List<World> all = worlds(stars.get(star));
        if (pick < all.size()) world = all.get(pick);
        rebuildWidgets();
    }
}
