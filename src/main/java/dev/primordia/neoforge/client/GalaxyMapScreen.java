package dev.primordia.neoforge.client;

import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.Clues;
import dev.primordia.core.galaxy.DriveRange;
import dev.primordia.core.galaxy.MapCamera;
import dev.primordia.core.galaxy.CoreSpace;
import dev.primordia.core.galaxy.Routes;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.EmpireSpace;
import dev.primordia.core.galaxy.GlobePin;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.galaxy.StarSystem;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.galaxy.deep.BallLook;
import dev.primordia.core.galaxy.deep.BallMap;
import dev.primordia.core.galaxy.deep.BallMesh;
import dev.primordia.core.galaxy.deep.MapBodies;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.Hazard;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.PlanetRules;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.client.ui.Glass;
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
public class GalaxyMapScreen extends Screen implements Slides {
    private static final Theme T = Theme.VOYAGE;
    /** The side panel: its size, and the room inside its edge. */
    private static final int SIDE_W = 150, SIDE_H = 248, EDGE = 11, LISTED = 4;
    private static final int GOLD = 0xFFF2C14E, INK = 0xFF12263E, DIM = 0xFF5F7FA2, GOOD = 0xFF8FE08A, WARN = 0xFFFF9A7A, TEAL = 0xFF7FE3D4, SICK = 0x7FE05A, ALARM = 0xFF5A46;
    /** Where your own world sits on its orbit, out of the way of its neighbours. */
    private static final int HOME_ANGLE = 215;
    /** How far off the camera stands beside a star, the nearest the wheel takes it, and where a star's system ends. */
    private static final double BESIDE = 8.5, NEAREST = 5, SYSTEM = 15, AMONG = 75;
    /** The innermost and outermost orbits; two stars are never nearer than 7. */
    private static final double ORBIT_IN = 1.6, ORBIT_OUT = 3.4;
    /** How far from a star its holder's space goes. */
    private static final double SPACE = EmpireSpace.REACH;
    private static final long DIVE_MS = 900, ANSWER_MS = 2500;

    /** A star the team knows. {@code name} is empty until it is charted. */
    record Dot(int address, double x, double y, Star.Kind kind, String role, String name, String empire, int link, int[] worlds, int[] giants, String by, long day, boolean people, String sick, int[] gone) {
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
    record World(String id, Planet planet, int stub, int orbit, int angle, int giant, boolean moon, String label) {
        World(String id, Planet planet, int orbit, int angle) {
            this(id, planet, -1, orbit, angle, -1, false, "");
        }

        /** Whether it is a generated planet that has been read from orbit. */
        boolean read() {
            return stub >= 0 && !id.isEmpty();
        }
    }

    /** Whoever holds a star: an empire, or a town ({@code EmpireLand.TOWN} and its id). */
    record Holder(String id, String name, int colour, boolean core) {}

    /** The ship crossing the map: from one place to another, and what happens when it arrives. */
    private record Flight(double[] from, double[] to, long start, long ms, Runnable then) {}

    /**
     * Something round a star as the map draws it: one of its worlds, or a gas giant by its number.
     *
     * @param of   the middle of its orbit, and {@code ring} how wide that is
     * @param r    how big it is
     * @param dim  whether it can't be gone to at all
     */
    private record Body(World world, int giant, double[] of, double ring, double[] at, double r, MapBodies.Looks looks, String key, boolean dim) {}

    /** All there is round a star, and its belt: how far out, or 0 for none. */
    private record Around(List<Body> bodies, double belt) {}

    /** Something solid beside a star, drawn furthest first. */
    private record Thing(double depth, Runnable draw) {}

    /** The town's own part of the map ({@code voyage.NationMap}). */
    private CompoundTag nation = new CompoundTag();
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
    /** Whether your town has lit the Kiln, and whether anyone has. */
    boolean kilnLit;
    private boolean kilnBurns;
    /** Who first lit the Kiln and the day, as "name|day"; empty until someone has. */
    private String kilnLitBy = "";
    /** What the trip to the Kiln would be like if the ship left now ({@link CrossingPage}). */
    CompoundTag crossing = new CompoundTag();
    /** What the server sent of the empires ({@link Empires#chart}): stances, posts and news. */
    CompoundTag empires;
    private final Map<String, Holder> holders = new TreeMap<>();
    /** Each star's worlds and what is drawn round it, worked out when first asked for. */
    private final Map<Integer, List<World>> worlds = new java.util.HashMap<>();
    private final Map<Integer, Around> around = new java.util.HashMap<>();
    /** Where each empire's name goes: over the middle of its stars. */
    List<Holder> named = List.of();
    Map<String, List<Dot>> theirs = Map.of();
    /** How far down the list of empires is scrolled, in rows, and how many rows it has beyond what fits. */
    private int listed, more;
    private ShipLayout design;
    /** How far out the core goes, the whole galaxy, and the furthest star this map shows. */
    private double radius, extent, furthest;
    final Map<Integer, Dot> stars = new TreeMap<>();
    int at;
    private boolean orbit;
    /** Opened at a Chart room's table: to read, not to fly by. */
    private boolean readOnly;

    final MapCamera camera;
    /** What lies over the map while it is out among the stars, and how far the side panel has the right of the window, 0 to 1. */
    private final GalaxyPage page = new GalaxyPage(this);
    private double side = 1;
    /** The Crossing board, and whether it lies over the map in the page's place. */
    private final CrossingPage board = new CrossingPage(this);
    private boolean crossed;
    /** How far a star's card or the Crossing board has the foot of the window, 0 to 1: the view moves up out of its way. */
    private double raised;
    /** The real ground of the planets round the star you are at, by planet. */
    private CompoundTag grounds = new CompoundTag();
    /** Your own places on the planets, by planet, and those in sight now. */
    private Map<String, List<GlobePin>> pins = Map.of();
    private final List<PinMarks.Mark> pinned = new ArrayList<>();
    private final SpaceDraw space;
    private final MapSky sky;
    private final MapBodies bodies = new MapBodies(Util.backgroundExecutor());
    /** The belt last drawn, in pieces, and whose it is. */
    private BallMesh[] belt;
    private int beltOf = -1;
    /** How far down the panel's facts are scrolled, and how far they can be. */
    private int scrolled, below;
    /** What the panel was last about, so that a new pick is read from its top, and whether it has a button to hail someone. */
    private Object about;
    private boolean hailing, winning;
    /** Whether the camera is beside the picked star, where its planets are picked, rather than out among the stars. */
    private boolean system = true;
    /** Whether the side panel lists the empires instead of what is picked. */
    private boolean showEmpires;
    int star;
    private World world;
    private long clickedAt;
    private int clickedStar = -1;
    private boolean held;
    private TidepoolButton go;

    /** The card for the picked star, over the map in place of the panel, or null; and the world it shows it by. */
    private StarCard card;
    private World shown;

    private Flight flight;
    /** When the ship began its dive at the picked planet; 0 if it isn't. */
    private long dive;
    /** When a hop was asked for that the server hasn't answered; 0 if none. */
    private long asked;
    private long drawnAt;
    /** The town's hunts, whether the map may dim stars for them, the one picked (-1 for none) and the stars it dims. */
    final List<CompoundTag> hunts = new ArrayList<>();
    private boolean clueHelp;
    int hunt = -1;
    private java.util.Set<Integer> dimmed = java.util.Set.of();
    /** A teammate: the star they are at and the planet they are on, or "" in space. */
    record Mate(String name, int star, String planet) {}

    /** A colony under threat: when the time to get there runs out, or 0 once the fight is on. */
    record Alarm(int star, String planet, String name, long until) {}

    final List<Mate> mates = new ArrayList<>();
    final List<Alarm> alarms = new ArrayList<>();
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
        sky = new MapSky(camera);
        borders();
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
        grounds = chart.getCompound("Grounds");
        pins = PinMarks.read(chart.getCompound("Pins"));
        kilnLit = chart.getBoolean("KilnLit");
        kilnBurns = chart.getBoolean("KilnBurns");
        kilnLitBy = chart.getString("KilnLitBy");
        crossing = chart.getCompound("Crossing");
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
        worlds.clear();
        around.clear();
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
        nation = chart.getCompound("Nation");
        // The ship may orbit a star the team's map lost (a changed town): show it as a bare star rather than nothing.
        stars.computeIfAbsent(at, a -> new Dot(a, 0, 0, Star.Kind.YELLOW, "", "", "", -1, new int[0], new int[0], "", 0, false, "", new int[0]));
        page.read(nation);
        board.read();
        if (sky != null) borders();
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
        worlds.clear();
        around.clear();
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

    /** Tells the map whose space is where: round every star of theirs, up to where another's begins. */
    private void borders() {
        List<EmpireSpace.Held> held = new ArrayList<>();
        List<Integer> colours = new ArrayList<>();
        Map<String, Integer> numbers = new java.util.HashMap<>();
        Map<String, List<Dot>> all = new java.util.HashMap<>();
        for (Dot d : stars.values()) {
            Holder h = owner(d).orElse(null);
            if (h == null || h.core()) continue;
            all.computeIfAbsent(h.id(), k -> new ArrayList<>()).add(d);
            held.add(new EmpireSpace.Held(d.x, d.y, numbers.computeIfAbsent(h.id(), k -> {
                colours.add(h.id().equals(page.mine()) ? GalaxyPage.YOURS : h.colour() & 0xFFFFFF);
                return colours.size() - 1;
            })));
        }
        theirs = all;
        named = all.keySet().stream().map(holders::get).sorted(Comparator.comparingInt((Holder h) -> -all.get(h.id()).size())).toList();
        sky.empires(new EmpireSpace(held), colours.stream().mapToInt(Integer::intValue).toArray());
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
        if (card != null) { // what it says may have changed, and whose star it is
            StarCard old = card;
            card = null;
            if (at == was && winnable(stars.get(star))) openCard(old);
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

    /** The middle of the view: what is left of the side panel, or all of it out among the stars and round a star's card. */
    double midX() {
        return width / 2.0 + (panel().x() - width) / 2.0 * side;
    }

    /** Whether the map is out among the stars, with {@link GalaxyPage} over it and no side panel. */
    private boolean out() {
        return !system && !showEmpires;
    }

    double midY() {
        return height / 2.0 + 4 - (height * 0.06 + 4) * raised;
    }

    /** Whether a screen place is on the map rather than the side panel. */
    private boolean onMap(double mx, double my) {
        return card != null || out() || mx < panel().x();
    }

    /** Fits the view to the window: all the way out, the whole spiral is in it. */
    private void lens() {
        double focal = height * 1.2;
        camera.lens(focal);
        double fits = 2.15 * focal / Math.min(width, height * 1.35);
        ours = Math.max(Math.max(radius, furthest) * fits, AMONG);
        whole = Math.max(extent * fits, ours);
        camera.furthest(whole);
    }

    /** What circles a star, nearest first. A star only seen shows the story planets, which everyone knew of before. */
    List<World> worlds(Dot d) {
        return worlds.computeIfAbsent(d.address, k -> findWorlds(d));
    }

    private List<World> findWorlds(Dot d) {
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
    private static final double GIANT = 0.44, MOON = 0.66;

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
        return body(d, w).map(Body::at).orElseGet(d::at);
    }

    private Optional<Body> body(Dot d, World w) {
        return around(d).bodies.stream().filter(b -> b.world != null && b.world.equals(w)).findFirst();
    }

    /** How big a world is drawn where there is room for it. */
    private static double size(World w) {
        if (w.moon) return 0.17;
        return w.stub >= 0 ? 0.36 : w.planet == null ? 0.5 : 0.34 + 0.06 * Math.min(2, w.planet.gravity());
    }

    /** What is round a star, each thing where it goes and no larger than its neighbours leave room for. */
    private Around around(Dot d) {
        return around.computeIfAbsent(d.address, k -> {
            List<World> all = worlds(d);
            long seed = SystemLayout.seed(plain(d));
            List<Body> out = new ArrayList<>();
            for (World w : all) {
                double[] of = w.moon && w.giant < d.giants.length ? place(d, all, w.giant) : d.at();
                boolean closed = !w.id.isEmpty() && w.planet != null && !w.planet.reachable();
                out.add(new Body(w, -1, of, w.moon ? MOON : ring(d, all, w), place(d, all, w), size(w), looks(d, w, seed), d.address + "/" + w.stub + w.id, closed));
            }
            for (int i = 0; i < d.giants.length; i++)
                out.add(new Body(null, i, d.at(), ring(d, all, i), place(d, all, i), GIANT, MapBodies.Looks.giant(StarSystem.packedLook(d.giants[i]), StarSystem.packedRing(d.giants[i]), SystemLayout.mix(seed + 100 + i)),
                        d.address + "/giant" + i, false));
            List<Body> fitted = new ArrayList<>();
            for (Body b : out) {
                double room = 1;
                for (Body o : out) if (o != b) room = Math.min(room, (Math.hypot(b.at[0] - o.at[0], b.at[1] - o.at[1]) - 0.04) / (b.r + o.r));
                fitted.add(new Body(b.world, b.giant, b.of, b.ring, b.at, b.r * Math.max(0.4, room), b.looks, b.key, b.dim));
            }
            return new Around(fitted, d.charted() ? belt(d, all) : 0);
        });
    }

    /** How far out a star's belt is on the map: between the same two orbits as in the Deep. */
    private static double belt(Dot d, List<World> all) {
        Optional<SystemLayout.Belt> belt = SystemLayout.of(plain(d), List.of()).belt();
        if (belt.isEmpty()) return 0;
        double inside = 0, outside = 0;
        for (World w : all) if (!w.moon) {
            if (SystemLayout.orbit(w.orbit) < belt.get().radius()) inside = Math.max(inside, ring(d, all, w));
            else outside = outside == 0 ? ring(d, all, w) : Math.min(outside, ring(d, all, w));
        }
        for (int i = 0; i < d.giants.length; i++) {
            double ring = ring(d, all, i);
            if (SystemLayout.orbit(StarSystem.orbit(d.giants[i])) < belt.get().radius()) inside = Math.max(inside, ring);
            else outside = outside == 0 ? ring : Math.min(outside, ring);
        }
        if (inside == 0 && outside == 0) return (ORBIT_IN + ORBIT_OUT) / 2;
        return inside == 0 ? outside - 0.5 : outside == 0 ? inside + 0.45 : (inside + outside) / 2;
    }

    /** What a world looks like: as from a ship, once it is known. */
    private MapBodies.Looks looks(Dot d, World w, long seed) {
        if (w.id.isEmpty()) return MapBodies.Looks.planet(MapBodies.UNREAD, SystemLayout.mix(seed + 7 + w.stub));
        CompoundTag read = scan.getCompound(w.id);
        BallLook look;
        long own;
        if (w.stub >= 0) {
            int land = read.getInt("Land");
            look = BallLook.unpack(read.getIntArray("Look")).orElseGet(() -> BallLook.plain(land, read.getInt("Low"), land));
            own = read.getLong("Seed");
        } else if (w.planet == null) {
            look = BallLook.HOME;
            own = SystemLayout.mix(seed + 1);
        } else {
            int c = colour(w.planet) & 0xFFFFFF;
            look = BallLook.story(w.id).orElseGet(() -> BallLook.plain(c, SpaceDraw.shade(c, 0.62) & 0xFFFFFF, c));
            own = SystemLayout.mix(seed + w.id.hashCode());
        }
        BallMap ground = BallMap.unpack(grounds.getByteArray(w.id)).orElse(null);
        look = w.stub >= 0 ? look.on(ground) : look.surveyed(ground);
        int[] water = waters.getIntArray(w.id);
        return MapBodies.Looks.planet(water.length == 2 ? look.watered(water[0], water[1]) : look, own);
    }

    /** Where the ship waits: over the world it is on, or off its star. */
    private double[] rest() {
        Dot d = stars.get(at);
        if (!orbit) for (World w : worlds(d)) if (w.id.equals(here)) {
            double[] p = place(d, w);
            return new double[]{p[0] - 0.3, p[1], p[2] + body(d, w).map(Body::r).orElse(0.4) + 0.36};
        }
        double[] s = d.at();
        return new double[]{s[0] + 0.95, s[1] + 0.95, s[2] + 0.35};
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
        return near() * (1 - smooth(3.6, 5, camera.from(d.x, d.y)));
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
        if (p.ring() == 0 && at != star && drive < CoreSpace.HEART_DRIVE) return "kiln_shut";
        if (p.ring() > drive) return "ring_locked";
        if (p.ring() == 0 && at != star && !inReach(stars.get(at), stars.get(star))) return !flies() ? "kiln_far" : route().isPresent() ? null : "kiln_route";
        if (w.read() && at != star && !inReach(stars.get(at), stars.get(star))) return "star_far";
        if (PlanetRules.tooHeavy(p, reach, cost(w))) return "too_heavy";
        if (fuel < cost(w)) return "no_fuel";
        return null;
    }

    /** Why a hop to the picked star can't happen, by the same rules the server uses; null if it can. */
    String hopRefusal() {
        Dot from = stars.get(at), to = stars.get(star);
        Star a = plain(from), b = plain(to);
        if (at != star && core.bars(a, b, drive)) return "heart";
        Optional<Charting.Refusal> no = Charting.refusal(true, true, a, b, to.charted() ? Charting.State.CHARTED : Charting.State.SEEN, core.reach(a, b, reach, drive), fuel);
        // In space a star past reach is a route of hops, and a hop the tank can't pay the hull may: the server says which.
        if (flies() && no.filter(Charting.Refusal.OUT_OF_RANGE::equals).isPresent()) return route().isPresent() ? null : "no_route";
        if (flies() && no.filter(Charting.Refusal.NO_FUEL::equals).isPresent()) return null;
        return no.map(r -> r.name().toLowerCase(Locale.ROOT)).orElse(null);
    }

    private static Star plain(Dot d) {
        return new Star(d.address, d.x, d.y, "", d.kind, Star.Role.NONE, -1, List.of());
    }

    /** Whether the ship hops from one star to another at once. */
    boolean inReach(Dot from, Dot to) {
        return from.distance(to) <= core.reach(plain(from), plain(to), reach, drive);
    }

    private long routeFor = Long.MIN_VALUE;
    private Optional<Routes.Route> route = Optional.empty();

    /** The route the server would plot to the picked star past reach, through the stars this map knows; worked out once a pick. */
    Optional<Routes.Route> route() {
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
                new Star(to.address, to.x, to.y, "", to.kind, Star.Role.NONE, -1, List.of()), known, reach, drive, core);
        return route;
    }

    /** Whether the main button lands on the picked planet; otherwise it hops to the star. */
    private boolean landing() {
        return card == null && system && world != null && (!world.id.isEmpty() || star == at || flies());
    }

    /** Whether the ship is on its way, or about to be: nothing else can be asked of it. */
    boolean busy() {
        return flight != null || dive != 0 || asked != 0;
    }

    // ---- moving about -----------------------------------------------------------------------------------------

    /** Goes in beside a star. */
    private void enter(Dot d) {
        towards = "";
        crossed = false;
        card = null;
        if (star != d.address || !system || world == null) {
            star = d.address;
            world = firstPick();
        }
        system = true;
        showEmpires = false;
        double[] p = d.at();
        camera.fly(p[0], p[1], p[2], beside(d));
        rebuildWidgets();
    }

    /** Goes to a star of the map, and picks a planet of it if it is one there. For whoever opens the map to be shown a place. */
    void showPlace(int address, String planet) {
        Dot d = stars.get(address);
        if (d == null) return;
        enter(d);
        worlds(d).stream().filter(w -> w.id.equals(planet)).findFirst().ifPresent(w -> world = w);
        rebuildWidgets();
    }

    // ---- the card for a star ----------------------------------------------------------------------------------

    /** Whether the star can be won, so that it has a card. */
    private boolean winnable(Dot d) {
        if (!d.charted() || worlds(d).isEmpty()) return false;
        Holder h = owner(d).orElse(null);
        return h == null ? d.people : !h.id().startsWith(EmpireLand.TOWN) && StarCard.winnable(empires, h.id());
    }

    /** The star the light is on, for a town that has yet to set out to win one ({@code StarFollow}), or -1. */
    int light() { return empires.contains("Light") ? empires.getInt("Light") : -1; }

    /** Opens the card of the star the map is beside: the view goes to its largest world, with the sun behind it. */
    private void openCard(StarCard was) {
        Dot d = stars.get(star);
        shown = around(d).bodies.stream().filter(b -> b.world != null).max(Comparator.comparingDouble(Body::r)).map(Body::world).orElse(null);
        card = new StarCard(new CardScene(), empires, star, title(d), owner(d).map(Holder::id).orElse(null)).like(was);
        if (was == null) cardView(CARD_AT);
        rebuildWidgets();
    }

    /** How far off the card's world is seen from, and the furthest before the wheel is back among the stars. */
    private static final double CARD_AT = 3.1, CARD_NEAR = 2.2, CARD_FAR = 7;

    private void cardZoom(double far) {
        double[] p = place(stars.get(star), shown);
        camera.fly(p[0], p[1], p[2], far);
    }

    private void cardView(double far) {
        Dot d = stars.get(star);
        double[] p = place(d, shown);
        double a = Math.atan2(d.y - p[1], d.x - p[0]) + 0.42; // the sun a little to the left
        camera.fly(p[0], p[1], p[2], far);
        camera.face(Math.cos(a), Math.sin(a));
    }

    private final class CardScene implements StarCard.Scene {
        @Override
        public List<StarCard.Place> places() {
            Dot d = stars.get(star);
            List<StarCard.Place> out = new ArrayList<>();
            for (Body b : around(d).bodies) {
                MapCamera.Spot s = camera.spot(b.at[0], b.at[1], b.at[2]);
                double x = midX() + s.x(), y = midY() + s.y();
                boolean first = b.world != null && b.world.equals(shown);
                if (!first && (!s.shown() || x < 0 || x > width || y < height * 0.1 || y > height * 0.7)) continue;
                out.add(first ? 0 : out.size(), new StarCard.Place(x, y, b.r * camera.scale(s.depth())));
            }
            return out;
        }

        @Override
        public boolean here() { return star == at; }

        @Override
        public String refusal() {
            if (readOnly) return Tidepool.tr("voyage.chart.read_only");
            String why = hopRefusal();
            return why == null ? null : Tidepool.tr("voyage.chart.why_hop." + why);
        }

        @Override
        public ShipLayout ship() { return design; }

        @Override
        public void follow(String way) {
            if (!readOnly) PacketDistributor.sendToServer(new VoyagePayloads.EnvoyAct(EmpireLand.STAR + star, "follow", way));
            empires.putInt("Light", -1);
        }

        @Override
        public void fly() { go(); }

        @Override
        public void hail() {
            if (!readOnly) PacketDistributor.sendToServer(new VoyagePayloads.EnvoyAct(EmpireLand.STAR + at, "open", ""));
        }

        @Override
        public void out() { if (!busy()) leave(AMONG); }

        @Override
        public void worlds() { if (!busy()) enter(stars.get(star)); }
    }

    /** How far off a star's whole system is in the view, moons and all. */
    private double beside(Dot d) {
        double far = ORBIT_OUT + 0.45;
        for (Body b : around(d).bodies) far = Math.max(far, Math.hypot(b.at[0] - d.x, b.at[1] - d.y) + b.r);
        return Math.min(SYSTEM * 0.8, BESIDE * far / (ORBIT_OUT + 0.45));
    }

    /**
     * Shows a teammate or a colony, ready to go to: the planet if this map has read it, else its star. Going there is
     * the same flight as to anywhere else, at the same cost.
     */
    void show(int address, String planet, String who) {
        Dot d = stars.get(address);
        if (d == null || busy()) return;
        World w = worlds(d).stream().filter(o -> !planet.isEmpty() && o.id.equals(planet)).findFirst().orElse(null);
        star = address;
        world = w == null ? firstPick() : w;
        system = true;
        enter(d); // its button to go there is beside the star
        towards = who;
        rebuildWidgets();
    }

    /** Who is at a star, or on one of its planets. */
    List<String> who(int address, String planet) {
        return mates.stream().filter(m -> m.star == address && (planet == null || planet.equals(m.planet))).map(Mate::name).toList();
    }

    boolean alarmed(int address, String planet) {
        return alarms.stream().anyMatch(a -> a.star == address && (planet == null || planet.equals(a.planet)));
    }

    /** Goes up to a star of the map. Whatever shows a star from near opens here. */
    void closer(Dot d) {
        if (busy()) return;
        enter(d);
        if (winnable(d)) openCard(null);
    }

    /** The way to the Kiln, and what the trip would be like. */
    void crossing() {
        Dot kiln = stars.values().stream().filter(d -> d.role.equals(Star.Role.CENTRE.id)).findFirst().orElse(null);
        if (kiln == null || busy()) return;
        towards = "";
        star = kiln.address;
        world = firstPick();
        system = showEmpires = false;
        crossed = true;
        card = null;
        board.open();
        // The whole way in view, from the ship to the Kiln.
        Dot from = stars.get(at);
        double span = Math.max(40, Math.hypot(from.x - kiln.x, from.y - kiln.y)), far = span * camera.scale(1) / Math.max(40, Math.min(width * 0.6, height * 0.75));
        camera.fly((from.x + kiln.x) / 2, (from.y + kiln.y) / 2, 0, Math.max(SYSTEM * 1.2, Math.min(whole, far)));
        rebuildWidgets();
    }

    /** From the Crossing board back to the galaxy, as it stands. */
    void galaxy() {
        crossed = false;
        rebuildWidgets();
    }

    boolean yours(Dot d) {
        return d.empire.equals(page.mine());
    }

    double gloamRadius() {
        return core.radius();
    }

    int drive() {
        return drive;
    }

    boolean readOnly() {
        return readOnly;
    }

    /** Picks a star and brings it to the middle of the view. */
    void look(Dot d) {
        if (busy()) return;
        towards = "";
        star = d.address;
        camera.look(d.x, d.y, 0);
        rebuildWidgets();
    }

    /** Nearer to the middle of the view, or further off. */
    void wheel(int up) {
        mouseScrolled(midX(), midY(), 0, up);
    }

    void openEmpires() {
        crossed = false;
        showEmpires = true;
        rebuildWidgets();
    }

    void nextHunt() {
        hunt = hunt + 1 >= hunts.size() ? -1 : hunt + 1;
        dim();
        rebuildWidgets();
    }

    /** Where a teammate is, in words. */
    String mate(Mate m) {
        Dot d = stars.get(m.star);
        String place = m.star == at && m.planet.equals(here) ? Tidepool.tr("voyage.chart.with_you") : worlds(d).stream().filter(o -> !m.planet.isEmpty() && o.id.equals(m.planet)).findFirst().map(this::worldName).orElse(title(d));
        return Tidepool.tr("voyage.chart.mate", m.name, place);
    }

    net.minecraft.client.gui.Font font() {
        return font;
    }

    /** Puts a button of the page's on the screen. */
    dev.primordia.neoforge.client.ui.FinePress place(dev.primordia.neoforge.client.ui.FinePress b) {
        return addRenderableWidget(b);
    }

    /** Goes out among the stars, about the picked one. */
    private void leave(double distance) {
        towards = "";
        card = null;
        system = false;
        showEmpires = false;
        crossed = false;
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

    void go() {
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
        side += ((out() || card != null ? 0 : 1) - side) * (1 - Math.exp(-seconds * 9));
        raised += ((crossed || card != null ? 1 : 0) - raised) * (1 - Math.exp(-seconds * 9));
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
        if (card != null) {
            card.buttons(width, height).forEach(this::addRenderableWidget);
            return;
        }
        if (out()) {
            if (crossed) board.init();
            else page.init();
            return;
        }
        Tidepool.Rect f = panel();
        int x = f.x() + EDGE, w = f.w() - 2 * EDGE, y = f.bottom() - 10;
        go = Glass.button(Component.literal(Tidepool.tr(flies() ? landing() && star == at ? "voyage.chart.course" : "voyage.chart.warp" : landing() ? "voyage.chart.jump" : "voyage.chart.hop")), b -> go(),
                x, y - 38, w, 19).primary();
        if (!towards.isEmpty()) go.setMessage(Component.literal(Tidepool.fit(font, Tidepool.tr("voyage.chart.fly_to", towards), w - 8)));
        if (readOnly) { // at a chart table: the helm sets the course
            go.setMessage(Component.literal(Tidepool.tr("voyage.chart.read_only")));
            go.active = false;
        }
        addRenderableWidget(go);
        boolean met = !Empires.all().isEmpty();
        int each = met ? (w - 6) / 3 : (w - 3) / 2;
        addRenderableWidget(Glass.button(Component.literal(Tidepool.tr(system ? "voyage.chart.galaxy" : "voyage.chart.system")), b -> {
            if (busy()) return;
            if (system) leave(ours);
            else enter(stars.get(star));
        }, x, y - 16, each, 16));
        if (met) addRenderableWidget(Glass.button(Component.literal(Tidepool.tr(showEmpires ? "voyage.chart.back" : "voyage.chart.empires")), b -> {
            showEmpires = !showEmpires;
            rebuildWidgets();
        }, x + each + 3, y - 16, each, 16));
        int last = x + (each + 3) * (met ? 2 : 1);
        addRenderableWidget(Glass.button(Component.literal(Tidepool.tr("voyage.chart.stay")), b -> onClose(), last, y - 16, x + w - last, 16));
        // Hail whoever holds the star the ship is at, or at home see what your own town wants done.
        Dot here = stars.get(at);
        boolean home = here.role.equals(Star.Role.HOME.id) && !orbit;
        Holder held = owner(here).filter(h -> !h.id().startsWith(EmpireLand.TOWN)).orElse(null);
        hailing = !showEmpires && star == at && (home || held != null);
        // An empire's station here is a course too. It shares the row with hailing them.
        boolean port = !showEmpires && star == at && !readOnly && DeepClient.station() != null, both = hailing && port;
        int part = both ? (w - 3) / 2 : w;
        if (port) addRenderableWidget(Glass.button(Component.literal(Tidepool.fit(font, Tidepool.tr("voyage.chart.station"), part - 8)), b -> {
            PacketDistributor.sendToServer(new VoyagePayloads.Jump(dev.primordia.core.galaxy.AutoRoute.STATION));
            onClose();
        }, x + w - part, y - 57, part, 16));
        if (hailing) {
            String label = held == null ? Tidepool.tr("voyage.chart.town_jobs") : Tidepool.fit(font, Tidepool.tr("voyage.chart.hail", held.name()), part - 12);
            addRenderableWidget(Glass.button(Component.literal(label), b ->
                    PacketDistributor.sendToServer(new VoyagePayloads.EnvoyAct(held == null ? Jobs.TOWN : EmpireLand.STAR + at, "open", "")), x, y - 57, part, 16));
        }
        hailing |= port;
        winning = !showEmpires && system && winnable(stars.get(star));
        if (winning) addRenderableWidget(Glass.button(Component.literal(Tidepool.tr("voyage.win.open")), b -> openCard(null), x, y - (hailing ? 75 : 57), w, 16).primary());
        // The town's hunts: pick one to read its clues and see which stars they leave.
        if (!showEmpires && !hunts.isEmpty())
            addRenderableWidget(Glass.button(Component.literal(hunt < 0 ? Tidepool.tr("voyage.chart.hunts", hunts.size()) : Tidepool.tr("voyage.chart.hunt", hunt + 1, hunts.size())), b -> {
                nextHunt();
            }, 6, 6, 120, Tidepool.BUTTON_H));
        // Colonies under threat, then teammates, up from the corner: each is a place to go.
        if (!showEmpires) {
            int up = height - 33, shown = 0;
            for (Alarm a : alarms) {
                if (!stars.containsKey(a.star) || shown >= PLACES) continue;
                long left = Math.max(0, a.until - Util.getMillis()) / 60_000;
                String label = a.until == 0 ? Tidepool.tr("voyage.chart.alarm_now", a.name) : Tidepool.tr("voyage.chart.alarm", a.name, left + 1);
                addRenderableWidget(Glass.button(Component.literal(Tidepool.fit(font, label, 118)), b -> show(a.star, a.planet, ""), 6, up - 16 * shown++, 124, 14).primary());
            }
            for (Mate m : mates) {
                Dot d = stars.get(m.star);
                if (d == null || shown >= PLACES) continue;
                addRenderableWidget(Glass.button(Component.literal(Tidepool.fit(font, mate(m), 118)), b -> show(m.star, m.planet, m.name), 6, up - 16 * shown++, 124, 14));
            }
        }
        // An empire that is calling is answered from here.
        if (!showEmpires && !ShipClient.callers().isEmpty()) {
            var c = ShipClient.callers().get(0);
            addRenderableWidget(Glass.button(Component.literal(Tidepool.fit(font, Tidepool.tr("voyage.talk.answer", c.name()), 208)), b -> ShipClient.answerCall(), width / 2 - 110, 6, 220, Tidepool.BUTTON_H).primary());
        }
        go.active = !readOnly && !busy() && (landing() ? refusal(world) : hopRefusal()) == null;
    }

    /** The star under a screen place, if one is. */
    private Dot starAt(double mx, double my) {
        if (!onMap(mx, my)) return null;
        Dot best = !out() ? null : crossed ? board.named(mx, my) : page.named(mx, my);
        if (best != null) return best;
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
        World best = null;
        double nearest = 1e9;
        for (Body b : around(d).bodies) {
            if (b.world == null) continue;
            MapCamera.Spot s = camera.spot(b.at[0], b.at[1], b.at[2]);
            double r = Math.max(9, b.r * camera.scale(s.depth()) + 3);
            if (s.shown() && s.depth() < nearest && Math.hypot(mx - midX() - s.x(), my - midY() - s.y()) <= r) {
                nearest = s.depth();
                best = b.world;
            }
        }
        return best;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        held = false;
        if (super.mouseClicked(mx, my, button)) return true;
        if (!onMap(mx, my)) return false;
        if (crossed && board.press(mx, my)) {
            rebuildWidgets();
            return true;
        }
        if (out() && !crossed && page.press()) return true;
        held = true;
        if (button != 0 || busy() || Touch.sliding()) return true; // a finger that moves the map picks nothing
        if (card != null && card.clicked(mx, my)) {
            if (card != null) rebuildWidgets();
            return true;
        }
        World w = system ? worldAt(mx, my) : null;
        if (w != null && card != null) {
            if (w.equals(shown)) return true;
            enter(stars.get(star));
        }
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
        } else if (crossed) { // the board stays on the Kiln: a star of it is opened, not picked
            if (twice) closer(d);
        } else {
            pickStar(d);
            if (twice) closer(d);
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (crossed && key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
            galaxy();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        held = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public dev.primordia.core.phone.Finger.Slide slide(double x, double y, double dx, double dy) {
        return Slides.covered(this, x, y) ? dev.primordia.core.phone.Finger.Slide.NONE : onMap(x, y) ? dev.primordia.core.phone.Finger.Slide.DRAG : dev.primordia.core.phone.Finger.Slide.WHEEL;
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
        if (!showEmpires && below > 0 && panel().contains(mx, my)) {
            scrolled = Math.max(0, Math.min(below, scrolled - (int) Math.signum(up) * 11));
            return true;
        }
        if (!onMap(mx, my) || up == 0) return super.mouseScrolled(mx, my, sideways, up);
        if (busy()) return true;
        double factor = Math.pow(0.78, up), next = camera.goal() * factor;
        if (card != null) {
            if (next > CARD_FAR) leave(AMONG);
            else cardZoom(Math.max(CARD_NEAR, next));
            return true;
        }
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
    public void removed() {
        sky.close();
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fillGradient(0, 0, width, height, 0xFF03050C, 0xFF060A16);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        move();
        if (minecraft == null || minecraft.screen != this) return; // it arrived, and the map closed
        renderBackground(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = panel();
        g.flush();
        double beside = near(), out = 1 - beside;
        Dot in = stars.values().stream().filter(d -> near(d) > 0.02).min(Comparator.comparingDouble(d -> camera.from(d.x, d.y))).orElse(null);
        sky.enter(midX(), midY());
        if (in != null) sky.backdrop(SystemLayout.seed(plain(in)), near(in));
        sky.leave();
        space.begin(g, midX(), midY());
        space.night(height);
        space.grains(radius, extent, 1.2 * out, width * 1.6, height * 1.3);
        space.flush();
        sky.enter(midX(), midY());
        sky.galaxy(radius, extent, out);
        sky.land(extent, 0.95 * out);
        if (in != null) sky.sunlight(in.x, in.y, in.at()[2], MapBodies.shine(sunKind(in)), near(in));
        sky.leave();
        space.begin(g, midX(), midY());
        drawStars();
        drawSystems(g);
        space.end();
        // The ship is a real model with depth: what follows goes over it.
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);

        Dot over = busy() || held ? null : starAt(mouseX, mouseY);
        if (card != null) {
            card.ships(g, width, height);
            card.draw(g, width, height);
            for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
            return;
        }
        drawPins(g);
        List<String> said = List.of();
        if (crossed) board.draw(g, mouseX, mouseY, over);
        else if (out()) said = page.draw(g, mouseX, mouseY, over);
        else {
            drawNames(g, over);
            heading(g);
        }
        if (dive != 0) { // into the planet's sky
            double k = smooth(0.45, 1, (Util.getMillis() - dive) / (double) DIVE_MS);
            g.fill(0, 0, width, height, alpha(Tidepool.lighten(colour(world.planet)), (int) (k * 235)));
        }
        if (!out()) {
            Glass.panel(g, f);
            if (showEmpires) empires(g, f);
            else side(g, f);
        }
        if (!showEmpires && !crossed && hunt >= 0) clues(g);
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
        List<String> tip = over == null || system ? pinned.stream().filter(m -> onMap(mouseX, mouseY) && m.under(mouseX, mouseY)).findFirst().map(m -> List.of(PinMarks.name(m.kind(), 1))).orElse(List.of()) : tip(over);
        if (over == null && !said.isEmpty()) tip = said;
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

    Optional<Holder> owner(Dot d) {
        Holder e = holders.get(d.empire);
        // The Gloam's stars are free to a town that has lit the Kiln.
        return e == null || e.core() && kilnLit ? Optional.empty() : Optional.of(e);
    }

    private String title(Dot d) {
        return d.charted() ? d.name : Tidepool.tr("voyage.chart.uncharted");
    }

    static String kindName(Dot d) {
        if (d.kind == Star.Kind.BINARY && !d.role.equals(Star.Role.HOME.id)) {
            var pair = dev.primordia.core.galaxy.StarPairs.of(d.address, d.x, d.y);
            return Tidepool.tr("voyage.star.pair", Tidepool.tr("voyage.star.sun." + pair.primary().id), Tidepool.tr("voyage.star.sun." + pair.companion().id));
        }
        return Tidepool.tr("voyage.star." + (d.role.equals(Star.Role.HOME.id) ? d.role : d.kind.id));
    }

    /** How strongly a star shows, 0 to 1: one between the eye and what it looks at fades out of the way. */
    double fade(Dot d, MapCamera.Spot s) {
        if (!s.shown()) return 0;
        return Math.max(near(d), smooth(0.35, 0.75, s.depth() / camera.distance()));
    }

    /** The kind of a star's light: a double star's comes from the brighter of the two. */
    private static Star.Kind sunKind(Dot d) {
        return d.kind == Star.Kind.BINARY ? dev.primordia.core.galaxy.StarPairs.of(d.address, d.x, d.y).primary() : d.kind;
    }

    private void drawStars() {
        double out = 1 - near(), blink = Util.getMillis() / 1000.0;
        boolean many = stars.size() > 2000;
        // The Gloam's space is a tint in the dust round its stars.
        for (Dot d : stars.values()) owner(d).filter(Holder::core).ifPresent(e -> {
            double[] p = d.at();
            MapCamera.Spot s = camera.spot(p[0], p[1], p[2]);
            if (Math.abs(s.x()) > width || Math.abs(s.y()) > height) return;
            space.glow(space.x(s), space.y(s), Math.min(height, SPACE * 1.2 * camera.scale(s.depth())), e.colour(), 0.4 * fade(d, s) * out);
        });
        // Too small to make out from very far off, where the tint does for it.
        if (out > 0.05 && SPACE * camera.scale(camera.distance()) > 2) {
            EmpireSpace.Lines b = sky.borders();
            for (int i = 0; i < b.size(); i++) {
                MapCamera.Spot s = camera.spot(b.at()[i * 4], b.at()[i * 4 + 1], 0);
                if (!s.shown() || Math.abs(s.x()) > width || Math.abs(s.y()) > height) continue;
                MapCamera.Spot e = camera.spot(b.at()[i * 4 + 2], b.at()[i * 4 + 3], 0);
                int rgb = sky.borderColour(b.who()[i]), c = alpha(Tidepool.lighten(rgb), (int) ((out() && !page.lit(rgb) ? 60 : 235) * out));
                if (e.shown()) space.soft(space.x(s), space.y(s), space.x(e), space.y(e), Math.min(0.5, 0.12 * camera.scale(s.depth())), c, c);
            }
        }
        // Where the Gloam's space begins, for a town they haven't let pass.
        if (out > 0.02 && !kilnLit && core.radius() > 0) space.ring(new double[]{0, 0, 0}, core.radius(), 300, true, 1.1, alpha(0xE05A78, (int) (220 * out)));
        // How far the drive reaches, from where the ship is.
        Dot from = stars.get(at);
        if (out > 0.02 && flight == null) space.ring(new double[]{from.x, from.y, 0}, reach, 240, true, 0.9, alpha(TEAL, (int) (190 * out)));
        // The route to a star past reach: a line through each stop.
        if (flight == null && !out()) route().ifPresent(r -> {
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
            double r = Math.max(d.charted() ? 0.7 : 0.55, Math.min(real * 1.3, 2.2) * (1 - 0.55 * near())) * (d.kind == Star.Kind.BLUE ? 1.2 : 1);
            boolean inReach = inReach(from, d);
            // Beside it, its true face takes over from its light.
            k *= 1 - close;
            if (k < 0.02) continue;
            double bright = k * (d.charted() ? 1 : 0.8) * (inReach ? 1 : 0.6) * (dimmed.contains(d.address) || out() && !page.lit(d) ? 0.2 : 1);
            var pair = d.kind == Star.Kind.BINARY ? dev.primordia.core.galaxy.StarPairs.of(d.address, d.x, d.y) : null;
            int c = colour(pair == null ? d.kind : pair.primary()) & 0xFFFFFF;
            if (d.kind == Star.Kind.CENTRE) {
                double beat = 1 + 0.08 * Math.sin(blink * 1.7) + 0.05 * Math.sin(blink * 4.1);
                space.glow(x, y, r * 9 * beat, kilnBurns ? 0xFFC24A : 0xE0501A, 0.55 * k);
                space.glow(x, y, r * 4, kilnBurns ? 0xFFE8B0 : 0xFF7A2A, bright);
                continue;
            }
            if (d.kind == Star.Kind.BLACK_HOLE) {
                space.glow(x, y, r * 6.5, c, 0.7 * bright);
                if (r > 1.2) space.glow(x, y, r * 2.4, 0xF0E0FF, bright);
                if (r > 1.2) space.disc(x, y, r * 0.8, alpha(0, (int) (255 * k)));
                continue;
            }
            if (many && real < 0.85 && !d.charted()) { // thousands of far lights: one glow does for each
                space.glow(x, y, r * 3.4, c, bright);
                continue;
            }
            space.glow(x, y, r * 6.5, c, 0.6 * bright);
            space.glow(x, y, r * 3.8, c, bright);
            space.glow(x, y, r * 2.2, Tidepool.lighten(c), bright);
            space.glow(x, y, r * 1.5, 0xFFFFFF, 0.9 * bright);
            // A people seen there: a small warm spark below the star, like a fire seen from far off.
            if (d.people) space.glow(x + r * 2.2, y + r * 2.2, Math.max(1.1, r * 0.7), PEOPLE_SPARK, bright);
            if (!d.sick.isEmpty()) space.glow(x + r * 2.6, y - r * 2.6, 2.2, SICK, 0.6 + 0.4 * Math.sin(blink * 3)); // a planet there is sick
            if (d.address == light()) space.halo(x, y, 7 + 3 * Math.sin(blink * 2), 1.2, alpha(GOLD, (int) (220 * Math.max(0.4, out)))); // the first one to win
            if (alarmed(d.address, null)) space.halo(x, y, 6 + 5 * (blink % 1), 1.2, alpha(ALARM, (int) (230 * (1 - blink % 1) * Math.max(0.4, out)))); // a colony there is under threat
            if (pair != null && r > 1.3) { // its second sun, in its own colour
                int second = colour(pair.companion()) & 0xFFFFFF;
                double big = pair.companion() == Star.Kind.RED ? 0.7 : pair.companion() == Star.Kind.BLUE ? 0.5 : 0.6;
                space.glow(x + r * 2.2, y - r * 1.4, r * big * 4, second, bright);
                space.glow(x + r * 2.2, y - r * 1.4, r * big * 1.7, 0xFFFFFF, bright);
            }
        }
        space.flush();
    }

    /** How big a star is when the camera is beside it. */
    private static double sun(Dot d) {
        return switch (sunKind(d)) {
            case RED -> d.kind == Star.Kind.BINARY ? 0.48 : 0.64;
            case BLUE -> d.kind == Star.Kind.BINARY ? 0.55 : 0.76;
            case BLACK_HOLE -> 0.4;
            case YOUNG -> 0.6;
            default -> d.kind == Star.Kind.BINARY ? 0.52 : 0.7;
        };
    }

    /** What is beside the star the camera is at, and the ship wherever it is. */
    private void drawSystems(GuiGraphics g) {
        List<Thing> things = new ArrayList<>();
        Dot d = stars.values().stream().filter(o -> near(o) > 0.02).min(Comparator.comparingDouble(o -> camera.from(o.x, o.y))).orElse(null);
        double[] ship = ship();
        // Diving, it is always between the viewer and the planet.
        double shipAt = dive != 0 ? 0 : camera.spot(ship[0], ship[1], ship[2]).depth();
        if (d != null) {
            double k = near(d);
            double[] sun = d.at();
            Star.Kind kind = sunKind(d);
            int shine = MapBodies.shine(kind);
            Around all = around(d);
            if (d.kind == Star.Kind.YOUNG) for (int i = 0; i < 90; i++) { // still in its dust, no planets yet
                double a = i * 2.39996, r = 0.9 + 2.2 * (i % 30) / 30;
                MapCamera.Spot q = camera.spot(sun[0] + Math.cos(a) * r, sun[1] + Math.sin(a) * r, sun[2]);
                if (q.shown()) space.glow(space.x(q), space.y(q), 0.5 * camera.scale(q.depth()), 0xC890B8, 0.22 * k);
            }
            for (Body b : all.bodies) {
                if (b.giant >= 0 && !alone(worlds(d), b.giant)) continue;
                boolean picked = card == null && d.address == star && b.world != null && b.world.equals(world);
                space.orbit(b.of, b.ring, Math.atan2(b.at[1] - b.of[1], b.at[0] - b.of[0]), picked ? GOLD & 0xFFFFFF : 0x5C86C4, picked ? 0xFFE9A8 : b.looks.tint(), k, picked);
            }
            space.flush();
            // All of it keeps its true place, in a measure where the sun is as far off as a sun is drawn.
            double[] to = placed(d.x, d.y, sun[2]);
            double unit = MapBodies.SUN_AT / Math.max(0.1, Math.sqrt(to[0] * to[0] + to[1] * to[1] + to[2] * to[2]));
            long seed = SystemLayout.seed(plain(d));
            double big = sun(d) * k;
            things.add(new Thing(edge(sun, big), () -> bodies.star(kind, to[0] * unit, to[1] * unit, to[2] * unit, big * unit, seed)));
            if (d.kind == Star.Kind.BINARY) {
                var pair = dev.primordia.core.galaxy.StarPairs.of(d.address, d.x, d.y);
                double second = sun(d) * Math.max(0.45, Math.min(0.75, dev.primordia.core.galaxy.PlanetHeavens.sun(pair).secondSize())) * k;
                double[] at = {sun[0] + 0.86 * k, sun[1] - 0.3 * k, sun[2] + 0.22 * k}, q = placed(at[0], at[1], at[2]);
                things.add(new Thing(edge(at, second), () -> bodies.star(pair.companion(), q[0] * unit, q[1] * unit, q[2] * unit, second * unit, seed + 1)));
            }
            // Lit from the sun, but also a little from over the viewer's shoulder, so that no planet is only a dark round.
            double turned = Math.round(camera.turned() / (Math.PI / 4)) * (Math.PI / 4);
            for (Body b : all.bodies) {
                double[] p = placed(b.at[0], b.at[1], b.at[2]);
                double sx = sun[0] - b.at[0], sy = sun[1] - b.at[1], len = Math.max(1e-6, Math.hypot(sx, sy));
                double[] light = {sx / len * 0.8 - Math.sin(turned) * 0.72, 0.7, sy / len * 0.8 + Math.cos(turned) * 0.72};
                things.add(new Thing(edge(b.at, b.r), () -> bodies.planet(b.key, b.looks, p[0] * unit, p[1] * unit, p[2] * unit, b.r * k * unit, light, b.dim ? SpaceDraw.shade(shine, 0.55) & 0xFFFFFF : shine, b.r < 0.25)));
            }
            if (all.belt > 0) {
                if (beltOf != d.address || belt == null) {
                    belt = MapBodies.belt(all.belt, 0.13, seed, shine);
                    beltOf = d.address;
                }
                for (int i = 0; i < belt.length; i++) {
                    BallMesh piece = belt[i];
                    double a = 2 * Math.PI * (i + 0.5) / belt.length;
                    things.add(new Thing(edge(new double[]{sun[0] + Math.cos(a) * all.belt, sun[1] + Math.sin(a) * all.belt, sun[2]}, 0), () -> bodies.rocks(piece, to[0] * unit, to[1] * unit, to[2] * unit, k * unit)));
                }
            }
        }
        things.sort(Comparator.comparingDouble(Thing::depth).reversed());
        space.flush();
        solids(things.stream().filter(t -> t.depth >= shipAt).toList());
        drawShip(g);
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        solids(things.stream().filter(t -> t.depth < shipAt).toList());
        space.resume();
        if (d != null) marks(d);
    }

    /** A place from the eye, as x, height and y. */
    private double[] placed(double x, double y, double h) {
        double[] eye = camera.eye();
        return new double[]{x - eye[0], h - eye[1], y - eye[2]};
    }

    /** How far off the edge of a ball is seen: of two apart, the one whose edge is nearer is never behind the other. */
    private double edge(double[] at, double r) {
        double[] p = placed(at[0], at[1], at[2]);
        return Math.sqrt(Math.max(0, p[0] * p[0] + p[1] * p[1] + p[2] * p[2] - r * r));
    }

    private void solids(List<Thing> things) {
        if (things.isEmpty()) return;
        sky.enter(midX(), midY());
        bodies.begin(sky.pen(), camera.axes()[2], Util.getMillis() / 1000.0 % 100000);
        for (Thing t : things) t.draw.run();
        sky.done();
        sky.leave();
    }

    /** What is marked on a star's worlds: the one picked, and whose Trade Posts are where. */
    private void marks(Dot d) {
        double k = near(d);
        for (Body b : around(d).bodies) {
            if (b.world == null) continue;
            MapCamera.Spot s = camera.spot(b.at[0], b.at[1], b.at[2]);
            if (!s.shown()) continue;
            double x = space.x(s), y = space.y(s), r = b.r * camera.scale(s.depth()) * k;
            if (card == null && d.address == star && b.world.equals(world) && dive == 0) space.bracket(x, y, r + 5, alpha(GOLD, (int) (255 * k)));
            Empire post = b.world.id.isEmpty() ? null : Empires.all().get(empires.getCompound("Posts").getString(b.world.id));
            if (post == null) continue;
            double px = x + r * 0.8 + 1, py = y - r * 0.8 - 4; // a pip in the colour of the empire whose Trade Post is there
            space.line(px - 1, py + 1.5, px + 4, py + 1.5, 5, alpha(INK, (int) (255 * k)));
            space.line(px, py + 1.5, px + 3, py + 1.5, 3, alpha(post.colour(), (int) (255 * k)));
        }
    }

    /** Your own places, on the near side of the globes they are on. */
    private void drawPins(GuiGraphics g) {
        pinned.clear();
        Dot d = stars.get(star);
        double k = near(d);
        if (!system || dive != 0 || k < 0.5) return;
        for (Body b : around(d).bodies) {
            if (b.world == null || !pins.containsKey(b.world.id)) continue;
            double[] p = placed(b.at[0], b.at[1], b.at[2]);
            for (GlobePin pin : pins.get(b.world.id)) {
                if (!pin.faces(-p[0] / b.r, -p[1] / b.r, -p[2] / b.r)) continue;
                double[] u = pin.up();
                MapCamera.Spot s = camera.spot(b.at[0] + u[0] * b.r, b.at[1] + u[2] * b.r, b.at[2] + u[1] * b.r);
                if (s.shown() && !hidden(d, b, s)) PinMarks.place(pinned, pin.kind(), midX() + s.x(), midY() + s.y());
            }
        }
        PinMarks.draw(g, pinned, k * 2 - 1);
    }

    /** Whether another globe, or the sun, is in front of a spot on one. */
    private boolean hidden(Dot d, Body on, MapCamera.Spot s) {
        double[] sun = d.at();
        if (covers(sun, sun(d), s)) return true;
        for (Body b : around(d).bodies) if (b != on && covers(b.at, b.r, s)) return true;
        return false;
    }

    private boolean covers(double[] at, double r, MapCamera.Spot s) {
        MapCamera.Spot o = camera.spot(at[0], at[1], at[2]);
        return o.shown() && o.depth() < s.depth() && Math.hypot(o.x() - s.x(), o.y() - s.y()) < r * camera.scale(o.depth());
    }

    private void drawShip(GuiGraphics g) {
        if (card != null && flight == null) return; // the card draws it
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
        if (crossed && flight == null) for (int i = 0; i < board.beside().size(); i++) { // allies, one at each side
            int way = i == 0 ? -1 : 1;
            ShipPreview.fly(g, board.beside().get(i), x + way * length * 1.25, y + way * length * 0.5, (float) length * 0.75f, (float) camera.bearing(dx, dy), (float) camera.tipDegrees(), 0, 0xFFFFFF);
        }
        space.resume();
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
            if (near(d) < 0.5) return;
            List<int[]> taken = taken();
            double[] sun = d.at();
            MapCamera.Spot sunAt = camera.spot(sun[0], sun[1], sun[2]);
            int sx = (int) (midX() + sunAt.x()), sy = (int) (midY() + sunAt.y()), sr = (int) (sun(d) * camera.scale(sunAt.depth()) * 0.85);
            taken.add(new int[]{sx - sr, sy - sr, sx + sr, sy + sr});
            for (Body b : around(d).bodies) {
                World w = b.world;
                MapCamera.Spot s = camera.spot(b.at[0], b.at[1], b.at[2]);
                if (w == null || !s.shown()) continue;
                List<String> who = w.id.isEmpty() ? List.of() : who(d.address, w.id);
                String name = worldName(w), with = String.join(", ", who);
                int wide = Math.max(font.width(name), font.width(with)), tall = who.isEmpty() ? 9 : 19, x = (int) (midX() + s.x()), r = (int) (b.r * camera.scale(s.depth())), y = (int) (midY() + s.y()) + r + 5;
                // Under it, or over it where something else is there already.
                int above = (int) (midY() + s.y()) - r - 5 - tall;
                if (!free(taken, x - wide / 2, y, wide, tall) && free(taken, x - wide / 2, above, wide, tall)) y = above;
                taken.add(new int[]{x - wide / 2, y, x + wide / 2, y + tall});
                Tidepool.centred(g, font, name, x, y, alarmed(d.address, w.id) ? alpha(ALARM, 255) : w.equals(world) ? GOLD : T.text(), true);
                if (!who.isEmpty()) Tidepool.centred(g, font, with, x, y + 10, TEAL, true);
            }
            return;
        }
        Dot picked = stars.get(star);
        if (flight == null) { // the picked star, in a gold bracket
            double[] p = picked.at();
            MapCamera.Spot s = camera.spot(p[0], p[1], p[2]);
            if (s.shown()) bracket(g, (int) Math.round(midX() + s.x()), (int) Math.round(midY() + s.y()), 8);
        }
        // Names, the ones that matter most first, and none over another.
        List<Dot> named = new ArrayList<>(stars.values());
        named.removeIf(d -> !d.charted() && d.address != star || camera.distance() > 190 && d.address != star && d.address != at && d != over && !d.role.equals(Star.Role.CENTRE.id));
        named.sort(Comparator.comparingInt(d -> d.address == star ? 0 : d.address == at ? 1 : !d.role.isEmpty() ? 2 : 3));
        List<int[]> taken = taken();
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
            if (!s.shown() || x + w > panel().x() || !free(taken, x, y, w, 9)) continue;
            taken.add(new int[]{x, y, x + w, y + 9});
            g.drawString(font, name, x, y, TEAL, true);
        }
        empireNames(g, taken);
        for (Dot d : named) {
            double[] p = d.at();
            MapCamera.Spot s = camera.spot(p[0], p[1], p[2]);
            if (fade(d, s) < 0.5 || Math.abs(s.x()) > width || Math.abs(s.y()) > height) continue;
            String name = title(d);
            int w = font.width(name), x = (int) (midX() + s.x()) - w / 2, y = (int) (midY() + s.y()) + 8;
            if (x + w > panel().x() || !free(taken, x, y, w, 9)) continue;
            taken.add(new int[]{x, y, x + w, y + 9});
            g.drawString(font, name, x, y, d.address == star ? GOLD : T.muted(), true);
        }
    }

    /** The places on the map where words and buttons stand already, as left, top, right and bottom. */
    private List<int[]> taken() {
        int top = font.width(Tidepool.title(system ? title(stars.get(star)) : getTitle().getString())), credits = font.width(Tidepool.money(MoneyClient.balance()));
        List<int[]> out = new ArrayList<>(List.of(new int[]{0, 0, 14 + top, system ? 34 : 22}, new int[]{0, 35, 14 + credits, 47}, new int[]{0, height - 17, panel().x(), height}));
        for (var c : children()) if (c instanceof net.minecraft.client.gui.components.AbstractWidget w && w.visible) out.add(new int[]{w.getX() - 1, w.getY() - 1, w.getRight() + 1, w.getBottom() + 1});
        return out;
    }

    private static boolean free(List<int[]> taken, int x, int y, int w, int h) {
        return taken.stream().noneMatch(r -> x < r[2] + 2 && r[0] < x + w + 2 && y < r[3] && r[1] < y + h);
    }

    /** The largest empires' names over the middle of what is seen of their space, while that is large enough to tell apart. */
    private void empireNames(GuiGraphics g, List<int[]> taken) {
        if (SPACE * camera.scale(camera.distance()) < 9) return;
        int shown = 0;
        for (Holder h : named) {
            if (shown >= 14) return;
            double sum = 0, top = 1e9;
            int n = 0;
            for (Dot d : theirs.get(h.id())) {
                MapCamera.Spot s = camera.spot(d.x, d.y, 0);
                double x = midX() + s.x(), y = midY() + s.y();
                if (!s.shown() || x < 0 || x > panel().x() || y < 0 || y > height) continue;
                sum += x;
                top = Math.min(top, y - SPACE * 0.8 * camera.scale(s.depth()));
                n++;
            }
            if (n == 0) continue;
            String name = h.name().startsWith("the ") ? h.name().substring(4) : h.name();
            int w = font.width(name), x = (int) Math.max(3, Math.min(panel().x() - w - 3, sum / n - w / 2.0)), y = (int) Math.max(26, top - 11);
            if (y > height - 30 || !free(taken, x, y, w, 9)) continue;
            taken.add(new int[]{x, y, x + w, y + 9});
            g.drawString(font, name, x, y, 0xFF000000 | Tidepool.lighten(h.colour()), true);
            shown++;
        }
    }

    private static void bracket(GuiGraphics g, int x, int y, int b) {
        for (int[] k : new int[][]{{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) {
            int kx = x + k[0] * b, ky = y + k[1] * b;
            g.fill(Math.min(kx, kx - k[0] * 2), ky, Math.max(kx, kx - k[0] * 2) + 1, ky + 1, GOLD);
            g.fill(kx, Math.min(ky, ky - k[1] * 2), kx + 1, Math.max(ky, ky - k[1] * 2) + 1, GOLD);
        }
    }

    String worldName(World w) {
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
        int room = (f.bottom() - 54 - y) / 9;
        for (int i = news.size() - 1; i >= 0 && room > 0; i--) {
            for (var line : font.split(Component.literal("· " + HailScreen.newsLine(news.getCompound(i))), w)) {
                if (room-- <= 0) break;
                g.drawString(font, line, x, y, T.muted(), false);
                y += 9;
            }
        }
    }

    /** What is picked: its picture and name, its facts, what stands in the way, then the ship's energy over the buttons. */
    private void side(GuiGraphics g, Tidepool.Rect f) {
        int x = f.x() + EDGE, w = f.w() - 2 * EDGE;
        boolean planet = system && world != null;
        Object now = planet ? world : star;
        if (!now.equals(about)) scrolled = 0;
        about = now;
        portrait(g, f, planet);
        Dot d = stars.get(star);
        String name = planet ? worldName(world) : d.charted() ? d.name : Tidepool.tr("voyage.chart.uncharted_short");
        // Clear of the picture: a long name goes on two lines, and what it is under that.
        int room = w - 38, ty = f.y() + 12;
        List<String> names = twoLines(name, room);
        if (names.size() > 1) ty -= 5;
        for (String n : names) {
            g.drawString(font, Tidepool.title(n), x, ty, Glass.GOLD, true);
            ty += 12;
        }
        String kind = planet ? world.read() ? scan.getCompound(world.id).getString("Kind") : inShort(world) : kindName(d);
        var kinds = font.split(Component.literal(kind), names.size() > 1 ? room : room + 4);
        for (int i = 0; i < Math.min(names.size() > 1 ? 1 : 2, kinds.size()); i++) g.drawString(font, kinds.get(i), x, (names.size() > 1 ? f.y() + 34 : f.y() + 26) + i * 10, Glass.KIND, false);
        Glass.rule(g, x, f.y() + 47, w);

        // The ship's energy and range, over the buttons.
        int strip = f.bottom() - 10 - (53 + (hailing ? 19 : 0) + (winning ? 18 : 0));
        String fuelName = Tidepool.tr("voyage.chart.fuel"), range = Tidepool.tr("voyage.chart.range", reach);
        Glass.hairline(g, x, strip - 5, w);
        g.drawString(font, fuelName, x, strip, Glass.LABEL, false);
        g.drawString(font, range, x + w - font.width(range), strip, Glass.LABEL, false);
        int pips = x + font.width(fuelName) + 4;
        Glass.pips(g, pips, strip, fuel, tank, x + w - font.width(range) - 4 - pips);

        // What stands in the way is always in sight, under whatever room the facts have.
        String why = planet && !world.id.isEmpty() ? refusal(world) : hopRefusal();
        String note = why == null ? "" : planet && !world.id.isEmpty() ? Tidepool.tr("voyage.chart.why." + why, world.planet == null ? 0 : world.planet.ring())
                : planet && star == at ? "" : Tidepool.tr("voyage.chart.why_hop." + why);
        int bottom = strip - 9;
        if (!note.isEmpty()) {
            var lines = font.split(Component.literal(note), w);
            bottom -= lines.size() * 10;
            for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), x, bottom + 1 + i * 10, "already_there".equals(why) ? TEAL : WARN, false);
            bottom -= 3;
        }
        int top = f.y() + 53;
        Glass.Column c = new Glass.Column(g, font, x, top - scrolled, w, top, bottom);
        if (planet) world(c);
        else star(c);
        below = Math.max(0, c.y() - 3 + scrolled - bottom);
        scrolled = Math.min(scrolled, below);
        if (below > 0) { // there is more: the wheel moves it
            int tall = bottom - top, thumb = Math.max(8, tall * tall / (tall + below)), at = top + (tall - thumb) * scrolled / below;
            g.fill(f.right() - 5, top, f.right() - 4, bottom, 0x299DBEFF);
            g.fill(f.right() - 5, at, f.right() - 4, at + thumb, Glass.GOLD);
        }
    }

    /** What a planet of the story is in a few words, the first of what is said of it; nothing where those are too many for under its name. */
    private String inShort(World w) {
        int end = w.planet == null ? -1 : w.planet.blurb().indexOf(". "), room = SIDE_W - 2 * EDGE - 38;
        if (end < 0) return "";
        String first = w.planet.blurb().substring(0, end);
        return font.split(Component.literal(first), room).size() > (twoLines(worldName(w), room).size() > 1 ? 1 : 2) ? "" : first;
    }

    /** A name on one line, or on two where it is too long for one and has a space to break at. */
    private List<String> twoLines(String name, int room) {
        if (font.width(Tidepool.title(name)) <= room) return List.of(name);
        for (int i = name.lastIndexOf(' '); i > 0; i = name.lastIndexOf(' ', i - 1))
            if (font.width(Tidepool.title(name.substring(0, i))) <= room) return List.of(name.substring(0, i), Tidepool.fitTitle(font, name.substring(i + 1), room));
        return List.of(Tidepool.fitTitle(font, name, room));
    }

    /** A picture of what is picked in the panel's top corner: the planet, or else the star. */
    private void portrait(GuiGraphics g, Tidepool.Rect f, boolean planet) {
        g.flush();
        double x = f.right() - 24, y = f.y() + 24, r = (planet ? 20 : 15) * MapBodies.SUN_AT / MapSky.PORTRAIT;
        double[] on = MapSky.FRONT[2];
        double px = on[0] * MapBodies.SUN_AT, py = on[1] * MapBodies.SUN_AT, pz = on[2] * MapBodies.SUN_AT;
        Dot d = stars.get(star);
        long seed = SystemLayout.seed(plain(d));
        g.enableScissor(f.x() + 1, f.y() + 1, f.right() - 1, f.y() + 47);
        sky.enterPortrait(x, y);
        bodies.begin(sky.pen(), on, Util.getMillis() / 1000.0 % 100000, r * 1.6);
        if (planet) bodies.planet("portrait", body(d, world).map(Body::looks).orElseGet(() -> looks(d, world, seed)), px, py, pz, r, new double[]{-0.8, 0.75, 0.45}, 0xFFFFFF, true);
        else if (d.kind == Star.Kind.BLACK_HOLE && d.charted()) bodies.star(d.kind, px, py, pz, r * 0.42, seed);
        else bodies.star(sunKind(d), px, py, pz, r, seed);
        sky.done();
        sky.leave();
        g.disableScissor();
        RenderSystem.enableBlend();
        RenderSystem.disableDepthTest();
    }

    /** The picked hunt's clues, under its button: who asked, then each clue. */
    private void clues(GuiGraphics g) {
        CompoundTag row = hunts.get(hunt);
        int x = 6, y = out() ? 26 : 10 + Tidepool.BUTTON_H, w = Math.min(200, width / 2 - 8);
        List<String> lines = new ArrayList<>();
        lines.add(Tidepool.tr("voyage.chart.hunt_for", Tidepool.tr("voyage.chart.hunt_kind." + row.getString("Kind")), row.getString("Giver")));
        for (String c : ClueLines.of(row)) lines.add("· " + c);
        if (!clueHelp) lines.add(Tidepool.tr("voyage.chart.hunt_no_help"));
        int h = 6;
        for (String l : lines) h += font.split(Component.literal(l), w - 8).size() * 10;
        Glass.panel(g, new Tidepool.Rect(x, y, w, h));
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

    private void star(Glass.Column c) {
        Dot d = stars.get(star);
        int n = worlds(d).size();
        if (d.charted() || n > 0) c.row(Tidepool.tr("voyage.chart.row.planets"), n == 0 ? Tidepool.tr("voyage.chart.row.none") : "" + n, Glass.BRIGHT);
        if (d.giants.length > 0) c.row(Tidepool.tr("voyage.chart.row.giants"), "" + d.giants.length, Glass.BRIGHT);
        owner(d).ifPresent(o -> c.row(Tidepool.tr("voyage.chart.row.held"), o.name().startsWith("the ") && !o.core() ? o.name().substring(4) : o.name(), 0xFF000000 | Tidepool.lighten(o.colour())));
        if (d.role.equals(Star.Role.CENTRE.id)) kiln(c);
        if (star != at) distance(c, d);
        Holder won = owner(d).orElse(null);
        if (won != null && !won.id().startsWith(EmpireLand.TOWN)) StarCard.empire(c, empires, won.id(), star);
        else if (won == null && d.people) StarCard.people(c, empires, star);
        if (!d.by.isEmpty()) {
            c.row(Tidepool.tr("voyage.chart.row.charted"), d.by, Glass.BRIGHT);
            c.row(Tidepool.tr("voyage.chart.row.charted_on"), Tidepool.tr("voyage.chart.row.day", d.day), Glass.BRIGHT);
        }
        List<String> who = who(d.address, null);
        if (!who.isEmpty()) c.words(Tidepool.tr("voyage.chart.here", String.join(", ", who)), TEAL);
        if (!d.sick.isEmpty()) c.words(Tidepool.tr("voyage.chart.sick", d.sick), SICK | 0xFF000000);
        for (Alarm a : alarms) if (a.star == d.address) c.words(Tidepool.tr("voyage.chart.under_threat", a.name), WARN);
        // Who is flying: their philosophy and rank.
        var deeds = ShipClient.deeds();
        if (!deeds.philosophy().isEmpty()) c.row(Tidepool.tr("voyage.chart.row.pilot"), Tidepool.tr("voyage.chart.pilot", Tidepool.tr("philosophy." + deeds.philosophy()), dev.primordia.core.voyage.Ranks.rank(deeds.points())), Glass.BRIGHT);
        c.row(Tidepool.tr("voyage.chart.row.drive"), Tidepool.tr("voyage.chart.row.level", drive), Glass.BRIGHT);
    }

    /** How far off a star is, and what going there takes. */
    private void distance(Glass.Column c, Dot d) {
        double far = stars.get(at).distance(d);
        c.row(Tidepool.tr("voyage.chart.row.distance"), "" + Math.round(far), Glass.BRIGHT);
        if (inReach(stars.get(at), d)) c.row(Tidepool.tr(flies() ? "voyage.chart.row.warp_costs" : "voyage.chart.row.hop_costs"), Tidepool.tr("voyage.chart.row.energy", DriveRange.cost(far)), Glass.BRIGHT);
        else route().ifPresent(o -> c.words(Tidepool.tr("voyage.chart.route", o.hops(), o.total(), o.paidFor(fuel)), T.muted()));
    }

    private void kiln(Glass.Column c) {
        c.row(Tidepool.tr("voyage.chart.row.needs"), Tidepool.tr("voyage.chart.row.level", CoreSpace.HEART_DRIVE), drive >= CoreSpace.HEART_DRIVE ? GOOD : GOLD);
        int bar = kilnLitBy.lastIndexOf('|');
        if (bar > 0) c.words(Tidepool.tr("voyage.chart.kiln_lit_by", kilnLitBy.substring(0, bar), kilnLitBy.substring(bar + 1)), GOLD);
        if (!crossing.isEmpty()) {
            c.gap(3);
            c.words(Tidepool.tr("voyage.crossing.title"), Glass.GOLD);
            c.words(Tidepool.tr("voyage.crossing.odds." + crossing.getString("Odds")), T.text());
        }
    }

    private void world(Glass.Column c) {
        Planet p = world.planet;
        if (world.id.isEmpty()) {
            c.words(Tidepool.tr(star == at ? "voyage.chart.why.no_world" : "voyage.chart.unread"), Glass.TEXT);
            return;
        }
        String why = refusal(world);
        boolean locked = "ring_locked".equals(why) || "kiln_shut".equals(why);
        String about = p == null ? Tidepool.tr("voyage.chart.home_blurb") : world.read()
                ? Tidepool.tr("voyage.chart.scan." + scan.getCompound(world.id).getString("Life")) + (scan.getCompound(world.id).getBoolean("Sea") ? " " + Tidepool.tr("voyage.chart.scan.sea") : "")
                + signals(scan.getCompound(world.id).getInt("Signals")) : p.blurb().substring(inShort(world).isEmpty() ? 0 : inShort(world).length() + 2);
        c.words(about, Glass.TEXT);
        c.gap(4);
        for (GlobePin.Kind kind : GlobePin.Kind.values()) { // yours here, those round the far side too
            int n = (int) pins.getOrDefault(world.id, List.of()).stream().filter(pin -> pin.kind() == kind).count();
            if (n > 0) c.marked((x, y) -> PinMarks.shape(c.on(), kind, x, y, 255), PinMarks.name(kind, n), Glass.BRIGHT);
        }
        if (p != null && p.ring() == 0) kiln(c);
        if (p != null && (p.ring() > 0 || p.reachable())) {
            c.row(Tidepool.tr("voyage.chart.row.gravity"), Math.round(p.gravity() * 100) + "%", Glass.BRIGHT);
            // The hazards share a line or two, each by what it takes from a body, as the HUD shows it there.
            if (!p.hazardList().isEmpty()) {
                c.icons(Tidepool.tr(p.hazardList().size() == 1 ? "voyage.chart.row.hazard" : "voyage.chart.row.hazards"),
                        p.hazardList().stream().map(h -> new String[]{"hazard_" + h.id, Tidepool.tr("voyage.hazard." + h.id)}).toList());
                if (cover.contains(world.id)) {
                    int pct = (int) Math.round(cover.getDouble(world.id) * 100);
                    c.row(Tidepool.tr("voyage.chart.row.cover"), pct + "%", pct >= 100 ? GOOD : pct > 0 ? GOLD : 0xFFFF8A6A);
                    String lack = lacks.getString(world.id);
                    if (!lack.isEmpty()) c.words(Tidepool.tr("voyage.hazard.how." + lack), T.muted());
                }
            }
            if (p.ring() == 0 && !locked && at != star && route().isPresent())
                c.words(Tidepool.tr("voyage.chart.route", route().get().hops(), route().get().total(), route().get().paidFor(fuel)), T.muted());
            else if (!world.id.equals(here) && !locked && !(flies() && star == at))
                c.row(Tidepool.tr(flies() ? "voyage.chart.row.warp_costs" : "voyage.chart.row.jump_costs"), Tidepool.tr("voyage.chart.row.energy", cost(world)), Glass.BRIGHT);
        }
        if (world.read()) {
            c.gap(2);
            for (Tag line : scan.getCompound(world.id).getList("Traits", Tag.TAG_STRING)) c.words(traitLine(line.getAsString()), T.muted());
        } else if (p != null) {
            c.gap(2);
            for (String line : dev.primordia.core.galaxy.WorldGifts.ofStory(p.dimension()).map(dev.primordia.core.galaxy.WorldGifts::lines).orElse(List.of())) c.words(traitLine(line), T.muted());
        }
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

    /** Whether everything on it has been painted. */
    boolean devReady() {
        return drawnAt != 0 && sky.ready() && bodies.ready();
    }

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

    void devCrossing() {
        drive = CoreSpace.HEART_DRIVE; // the made-up board is for a ship that can make the trip
        reach = (int) DriveRange.of(drive);
        crossing();
        camera.settle();
    }

    /** Opens the card of the star on show, with one of its ways picked, and stands still. */
    void devCard() {
        openCard(null);
        camera.settle();
        side = 0;
        raised = 1;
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
