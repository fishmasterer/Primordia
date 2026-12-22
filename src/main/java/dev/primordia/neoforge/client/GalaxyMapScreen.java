package dev.primordia.neoforge.client;

import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.DriveRange;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.Hazard;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.PlanetRules;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * The galaxy map: opens when a pilot climbs above the clouds. Two levels on the blueprint skin. The galaxy shows the
 * stars the pilot's team knows, dragged about and zoomed with the wheel, with a circle round the ship for its drive's
 * range. A star's system shows its planets on their orbits, and is where a planet is read and jumped to. It opens on
 * the system the ship is in, so a planet next door is as close as it was on the old ringed chart.
 *
 * <p>What the server sent ({@link dev.primordia.neoforge.voyage.Jumps#chart}) decides everything shown; the server
 * checks each hop and jump again.
 */
public class GalaxyMapScreen extends Screen {
    private static final Theme T = Theme.DRAFT;
    private static final int W = 384, H = 220;
    /** The map card, and the side panel's left edge, from the frame's corner. */
    private static final int MAP_X = 10, MAP_Y = 16, MAP_W = 226, SIDE_X = 246;
    private static final double MIN_ZOOM = 0.4, MAX_ZOOM = 5;
    private static final int GOLD = 0xFFF2C14E, INK = 0xFF12263E, DIM = 0xFF5F7FA2, GOOD = 0xFF8FE08A, WARN = 0xFFFF9A7A;
    /** Where your own world sits on its orbit, out of the way of its neighbours. */
    private static final int HOME_ANGLE = 215;

    /** A star the team knows. {@code name} is empty until it is charted. */
    private record Dot(int address, double x, double y, Star.Kind kind, String role, String name, String empire, int link, int[] orbits, String by, long day) {
        boolean charted() {
            return !name.isEmpty();
        }

        double distance(Dot o) {
            return Math.sqrt((x - o.x) * (x - o.x) + (y - o.y) * (y - o.y));
        }
    }

    /** Something circling the star on show: home, a planet by id, or a stub ({@code id} empty) with no world yet. */
    private record World(String id, Planet planet, int stub, int orbit, int angle) {}

    private final int fuel, tank, drive;
    private final String here;
    private final CompoundTag cover;
    /** The team's Waymark marks, how many the Kiln asks for, and whether anyone has rekindled it. */
    private final int waymarks, waymarksNeeded;
    private final boolean kilnLit;
    /** What the server sent of the empires ({@link Empires#chart}): stances, posts and news. */
    private final CompoundTag empires;
    private final double radius;
    private final Map<Integer, Dot> stars = new TreeMap<>();
    private final int at;
    private final boolean orbit;

    /** Whether one star's system fills the map, rather than the galaxy. */
    private boolean system = true;
    /** Whether the side panel lists the empires instead of what is picked. */
    private boolean showEmpires;
    private int star;
    private World world;
    private double viewX, viewY, zoom = 1.9;
    private boolean dragging;
    private long clickedAt;
    private int clickedStar = -1;
    private TidepoolButton go;

    public GalaxyMapScreen(CompoundTag chart) {
        super(Component.literal(Tidepool.tr("voyage.chart.title")));
        fuel = chart.getInt("Fuel");
        tank = chart.getInt("Tank");
        drive = chart.getInt("Drive");
        here = chart.getString("Here");
        cover = chart.getCompound("Cover");
        waymarks = chart.getInt("Waymarks");
        waymarksNeeded = chart.getInt("WaymarksNeeded");
        kilnLit = chart.getBoolean("KilnLit");
        empires = chart.getCompound("Empires");
        CompoundTag galaxy = chart.getCompound("Galaxy");
        radius = galaxy.getDouble("Radius");
        at = galaxy.getInt("At");
        orbit = galaxy.getBoolean("Orbit");
        for (Tag t : galaxy.getList("Stars", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            stars.put(e.getInt("Address"), new Dot(e.getInt("Address"), e.getDouble("X"), e.getDouble("Y"), Star.Kind.byId(e.getString("Kind")), e.getString("Role"),
                    e.getString("Name"), e.getString("Empire"), e.contains("Link") ? e.getInt("Link") : -1, e.getIntArray("Orbits"), e.getString("By"), e.getLong("Day")));
        }
        // The ship may orbit a star the team's map lost (a changed town): show it as a bare star rather than nothing.
        stars.computeIfAbsent(at, a -> new Dot(a, 0, 0, Star.Kind.YELLOW, "", "", "", -1, new int[0], "", 0));
        star = at;
        centreOn(stars.get(at));
        world = firstPick();
    }

    /** What to pick when a system opens: somewhere to go, if there is one. */
    private World firstPick() {
        List<World> all = worlds(stars.get(star));
        for (World w : all) if (!w.id.isEmpty() && refusal(w) == null) return w;
        for (World w : all) if (w.id.equals(here)) return w;
        return all.isEmpty() ? null : all.get(0);
    }

    private void centreOn(Dot d) {
        viewX = d.x;
        viewY = d.y;
    }

    // ---- where things are -------------------------------------------------------------------------------------

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private Tidepool.Rect map() {
        Tidepool.Rect f = frame();
        return new Tidepool.Rect(f.x() + MAP_X, f.y() + MAP_Y, MAP_W, f.h() - MAP_Y - 10);
    }

    private int sx(double x) { return (int) Math.round(map().cx() + (x - viewX) * zoom); }

    private int sy(double y) { return (int) Math.round(map().y() + map().h() / 2.0 + (y - viewY) * zoom); }

    /** What circles a star, nearest first. A star only seen shows the story planets, which everyone knew of before. */
    private List<World> worlds(Dot d) {
        List<World> out = new ArrayList<>();
        if (d.role.equals(Star.Role.HOME.id)) out.add(new World(PlanetRules.HOME, null, -1, 1, HOME_ANGLE));
        if (!d.role.isEmpty()) for (var e : new TreeMap<>(Planets.all()).entrySet())
            if (e.getValue().starRole().id.equals(d.role)) out.add(new World(e.getKey(), e.getValue(), -1, e.getValue().orbit() > 0 ? e.getValue().orbit() : 9, e.getValue().angle()));
        for (int i = 0; i < d.orbits.length; i++) out.add(new World("", null, i, d.orbits[i], (d.address * 67 + i * 137) % 360));
        out.sort(Comparator.comparingInt(World::orbit));
        return out;
    }

    /** The nth orbit's radius on the map, of {@code n} there are. */
    private int orbitR(int i, int n) {
        int most = map().h() / 2 - 16;
        return n <= 1 ? most / 2 : 26 + (most - 26) * i / (n - 1);
    }

    private int[] spot(int i, int n, int angle) {
        double a = Math.toRadians(angle - 90);
        return new int[]{map().cx() + (int) Math.round(Math.cos(a) * orbitR(i, n)), map().y() + map().h() / 2 + (int) Math.round(Math.sin(a) * orbitR(i, n))};
    }

    // ---- what can be done -------------------------------------------------------------------------------------

    private int cost(World w) {
        if (w.planet == null) return 0;
        return DriveRange.planetCost(PlanetRules.fuel(w.id, w.planet), stars.get(at).distance(stars.get(star)), orbit && at == star);
    }

    /** Why the picked jump can't happen, as far as the client can tell; null if it can. */
    private String refusal(World w) {
        if (w.id.isEmpty()) return "no_world";
        if (w.id.equals(here)) return orbit ? null : "already_there"; // from an orbit, back down is always open
        if (PlanetRules.HOME.equals(w.id)) return null;
        Planet p = w.planet;
        if (!p.reachable()) return "closed";
        if (p.ring() == 0 && waymarks < waymarksNeeded) return "kiln_shut";
        if (p.ring() > drive) return "ring_locked";
        if (fuel < cost(w)) return "no_fuel";
        return null;
    }

    /** Why a hop to the picked star can't happen, by the same rules the server uses; null if it can. */
    private String hopRefusal() {
        Dot from = stars.get(at), to = stars.get(star);
        Star a = new Star(from.address, from.x, from.y, "", from.kind, Star.Role.NONE, -1, List.of());
        Star b = new Star(to.address, to.x, to.y, "", to.kind, Star.Role.NONE, -1, List.of());
        Optional<Charting.Refusal> no = Charting.refusal(true, true, a, b, to.charted() ? Charting.State.CHARTED : Charting.State.SEEN, drive, fuel);
        return no.map(r -> r.name().toLowerCase(Locale.ROOT)).orElse(null);
    }

    /** Whether the main button lands on the picked planet; otherwise it hops to the star. */
    private boolean landing() {
        return system && world != null && (!world.id.isEmpty() || star == at);
    }

    // ---- widgets and input ------------------------------------------------------------------------------------

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        int x = f.x() + SIDE_X, w = f.right() - 12 - x, half = (w - 4) / 2, y = f.bottom() - 28;
        go = TidepoolButton.tide(Component.literal(Tidepool.tr(landing() ? "voyage.chart.jump" : "voyage.chart.hop")), b -> go())
                .bounds(x + half + 4, y, half, Tidepool.BUTTON_H).theme(T).primary().build();
        addRenderableWidget(go);
        addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("voyage.chart.stay")), b -> onClose())
                .bounds(x, y, half, Tidepool.BUTTON_H).theme(T).build());
        addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr(system ? "voyage.chart.galaxy" : "voyage.chart.system")), b -> show(!system))
                .bounds(x, y - 24, half, Tidepool.BUTTON_H).theme(T).build());
        if (!Empires.all().isEmpty())
            addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr(showEmpires ? "voyage.chart.back" : "voyage.chart.empires")), b -> {
                showEmpires = !showEmpires;
                rebuildWidgets();
            }).bounds(x + half + 4, y - 24, half, Tidepool.BUTTON_H).theme(T).build());
        go.active = (landing() ? refusal(world) : hopRefusal()) == null;
    }

    private void go() {
        boolean land = landing();
        PacketDistributor.sendToServer(new VoyagePayloads.Jump(land ? world.id : Galaxies.STAR + star));
        // After a hop the server opens the map again on the new star; back down from an orbit just closes it.
        if (land) onClose();
    }

    /** Changes level, on the picked star. */
    private void show(boolean asSystem) {
        system = asSystem;
        showEmpires = false;
        if (system) world = firstPick();
        else centreOn(stars.get(star));
        rebuildWidgets();
    }

    private void pickStar(Dot d) {
        star = d.address;
        showEmpires = false;
        Tidepool.click();
        rebuildWidgets();
    }

    private Dot starAt(double mx, double my) {
        if (!map().contains(mx, my)) return null;
        Dot best = null;
        double bestD = 8 * 8;
        for (Dot d : stars.values()) {
            double dx = mx - sx(d.x), dy = my - sy(d.y), dd = dx * dx + dy * dy;
            if (dd < bestD) { bestD = dd; best = d; }
        }
        return best;
    }

    private World worldAt(double mx, double my) {
        List<World> all = worlds(stars.get(star));
        for (int i = 0; i < all.size(); i++) {
            int[] s = spot(i, all.size(), all.get(i).angle);
            if (Math.abs(mx - s[0]) <= 9 && Math.abs(my - s[1]) <= 9) return all.get(i);
        }
        return null;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        dragging = false;
        if (super.mouseClicked(mx, my, button)) return true;
        if (!map().contains(mx, my)) return false;
        if (system) {
            World w = worldAt(mx, my);
            if (w != null) {
                world = w;
                showEmpires = false;
                Tidepool.click();
                rebuildWidgets();
            }
            return true;
        }
        dragging = true;
        Dot d = starAt(mx, my);
        if (d != null) {
            long now = net.minecraft.Util.getMillis();
            boolean twice = clickedStar == d.address && now - clickedAt < 350;
            clickedStar = d.address;
            clickedAt = now;
            pickStar(d);
            if (twice) show(true);
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (!dragging || system) return super.mouseDragged(mx, my, button, dx, dy);
        viewX = clamp(viewX - dx / zoom);
        viewY = clamp(viewY - dy / zoom);
        return true;
    }

    private double clamp(double v) {
        return Math.max(-radius, Math.min(radius, v));
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sideways, double up) {
        if (!map().contains(mx, my) || up == 0) return super.mouseScrolled(mx, my, sideways, up);
        if (system) {
            if (up < 0) show(false);
            return true;
        }
        if (up > 0 && zoom >= MAX_ZOOM) { // all the way in: on into the star under the pointer
            Dot d = starAt(mx, my);
            if (d != null) {
                star = d.address;
                show(true);
            }
            return true;
        }
        // The spot under the pointer stays under it.
        double wx = viewX + (mx - map().cx()) / zoom, wy = viewY + (my - map().y() - map().h() / 2.0) / zoom;
        zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom * Math.pow(1.25, up)));
        viewX = clamp(wx - (mx - map().cx()) / zoom);
        viewY = clamp(wy - (my - map().y() - map().h() / 2.0) / zoom);
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = frame(), m = map();
        T.panel(g, f);
        T.titlePlate(g, font, getTitle().getString(), f.cx(), f.y() + 4);
        T.card(g, m.x(), m.y(), m.w(), m.h());
        g.fill(m.x() + 3, m.y() + 3, m.right() - 3, m.bottom() - 3, 0xFF0C1C30);
        g.enableScissor(m.x() + 3, m.y() + 3, m.right() - 3, m.bottom() - 3);
        List<String> tip = system ? drawSystem(g, mouseX, mouseY) : drawGalaxy(g, mouseX, mouseY);
        g.disableScissor();
        if (showEmpires) empires(g, f);
        else side(g, f);
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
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

    private static int alpha(int colour, int a) {
        return colour & 0x00FFFFFF | a << 24;
    }

    /** A dotted circle, its dots about {@code gap} apart. */
    private static void ring(GuiGraphics g, int cx, int cy, double r, int gap, int colour) {
        int n = Math.max(8, (int) (2 * Math.PI * r / gap));
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n;
            int x = cx + (int) Math.round(Math.cos(a) * r), y = cy + (int) Math.round(Math.sin(a) * r);
            g.fill(x, y, x + 1, y + 1, colour);
        }
    }

    private static void disc(GuiGraphics g, int cx, int cy, int r, int colour) {
        for (int y = -r; y <= r; y++) {
            int w = (int) Math.round(Math.sqrt((r + 0.3) * (r + 0.3) - y * y));
            g.fill(cx - w, cy + y, cx + w + 1, cy + y + 1, colour);
        }
    }

    private static void line(GuiGraphics g, int x0, int y0, int x1, int y1, int colour) {
        int n = Math.max(1, Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)) / 4);
        for (int i = 0; i <= n; i++) {
            int x = x0 + (x1 - x0) * i / n, y = y0 + (y1 - y0) * i / n;
            g.fill(x, y, x + 1, y + 1, colour);
        }
    }

    private Optional<Empire> owner(Dot d) {
        Empire e = Empires.all().get(d.empire);
        // The Gloam's stars are free once someone has rekindled the Kiln.
        return e == null || e.core() && kilnLit ? Optional.empty() : Optional.of(e);
    }

    private String title(Dot d) {
        return d.charted() ? d.name : Tidepool.tr("voyage.chart.uncharted");
    }

    private static String kindName(Dot d) {
        return Tidepool.tr("voyage.star." + (d.role.equals(Star.Role.HOME.id) ? d.role : d.kind.id));
    }

    private List<String> drawGalaxy(GuiGraphics g, int mx, int my) {
        Tidepool.Rect m = map();
        ring(g, sx(0), sy(0), radius * zoom, 9, 0xFF24405F);
        Dot ship = stars.get(at);
        // The drive's range.
        double reach = DriveRange.of(drive) * zoom;
        ring(g, sx(ship.x), sy(ship.y), reach, 4, 0xFF7FE3D4);
        for (Dot d : stars.values()) {
            Dot other = stars.get(d.link);
            if (other != null && other.charted() && d.address < other.address) line(g, sx(d.x), sy(d.y), sx(other.x), sy(other.y), 0xFF6A4E9A);
        }
        long t = net.minecraft.Util.getMillis() / 120;
        Dot over = starAt(mx, my);
        for (Dot d : stars.values()) {
            int x = sx(d.x), y = sy(d.y);
            if (x < m.x() - 20 || x > m.right() + 20 || y < m.y() - 20 || y > m.bottom() + 20) continue;
            int c = colour(d.kind), s = zoom < 0.8 ? (d.charted() ? 1 : 0) : d.role.isEmpty() ? 1 : 2;
            owner(d).ifPresent(e -> disc(g, x, y, s + 4, alpha(e.colour(), 0x70)));
            if (d.address == star) {
                int b = s + 4;
                for (int[] k : new int[][]{{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) {
                    int kx = x + k[0] * b, ky = y + k[1] * b;
                    g.fill(Math.min(kx, kx - k[0] * 2), ky, Math.max(kx, kx - k[0] * 2) + 1, ky + 1, GOLD);
                    g.fill(kx, Math.min(ky, ky - k[1] * 2), kx + 1, Math.max(ky, ky - k[1] * 2) + 1, GOLD);
                }
            }
            if (d.kind == Star.Kind.CENTRE) {
                int glow = (int) (t % 4) / 2;
                disc(g, x, y, s + 2 + glow, kilnLit ? 0x90FFC24A : 0x50FF8A3A);
            }
            if (!d.charted()) {
                g.fill(x, y, x + 1, y + 1, alpha(c, 0xC0));
                if (s > 0) {
                    g.fill(x - 1, y, x + 2, y + 1, alpha(c, 0x60));
                    g.fill(x, y - 1, x + 1, y + 2, alpha(c, 0x60));
                }
            } else {
                if (s > 0) disc(g, x, y, s + 1, alpha(c, 0x50));
                disc(g, x, y, s, c);
                if (d.kind == Star.Kind.BLACK_HOLE) g.fill(x, y, x + 1, y + 1, 0xFF000000);
                if (d.kind == Star.Kind.BINARY && s > 0) g.fill(x + s + 1, y - s - 1, x + s + 2, y - s, c);
            }
            if (d.address == at) { // the ship
                int bob = (int) (t / 4 % 2);
                g.fill(x - 2, y - s - 8 - bob, x + 3, y - s - 7 - bob, GOLD);
                g.fill(x - 1, y - s - 7 - bob, x + 2, y - s - 6 - bob, GOLD);
                g.fill(x, y - s - 6 - bob, x + 1, y - s - 5 - bob, GOLD);
            }
        }
        // Names, the ones that matter most first, and none over another.
        List<Dot> named = new ArrayList<>(stars.values());
        named.removeIf(d -> !d.charted() && d.address != star);
        named.sort(Comparator.comparingInt(d -> d.address == star ? 0 : d.address == at ? 1 : !d.role.isEmpty() ? 2 : 3));
        List<int[]> taken = new ArrayList<>();
        for (Dot d : named) {
            if (zoom < 1.4 && d.address != star && d.address != at) continue;
            String name = title(d);
            int w = font.width(name), x = sx(d.x) - w / 2, y = sy(d.y) + 6;
            if (taken.stream().anyMatch(r -> x < r[2] + 2 && r[0] < x + w + 2 && y < r[3] && r[1] < y + 9)) continue;
            taken.add(new int[]{x, y, x + w, y + 9});
            g.drawString(font, name, x, y, d.address == star ? GOLD : T.muted(), false);
        }
        if (over == null || dragging) return List.of();
        List<String> tip = new ArrayList<>(List.of(title(over), kindName(over)));
        owner(over).ifPresent(e -> tip.add(Tidepool.tr("voyage.chart.held_by", e.name())));
        if (!over.by.isEmpty()) tip.add(Tidepool.tr("voyage.chart.charted_by", over.by, over.day));
        return tip;
    }

    private List<String> drawSystem(GuiGraphics g, int mx, int my) {
        Tidepool.Rect m = map();
        Dot d = stars.get(star);
        int cx = m.cx(), cy = m.y() + m.h() / 2;
        // A few far stars behind, the same for the same star.
        java.util.SplittableRandom r = new java.util.SplittableRandom(star);
        for (int i = 0; i < 40; i++) {
            int x = m.x() + r.nextInt(m.w()), y = m.y() + r.nextInt(m.h());
            g.fill(x, y, x + 1, y + 1, 0xFF2C4766);
        }
        owner(d).ifPresent(e -> disc(g, cx, cy, 19, alpha(e.colour(), 0x40)));
        int c = colour(d.kind), glow = (int) (net.minecraft.Util.getMillis() / 480 % 2);
        if (d.kind == Star.Kind.BLACK_HOLE) {
            disc(g, cx, cy, 12 + glow, alpha(c, 0x60));
            disc(g, cx, cy, 9, c);
            disc(g, cx, cy, 7, 0xFF000000);
        } else if (d.kind == Star.Kind.BINARY) {
            disc(g, cx - 5, cy + 2, 9 + glow, alpha(c, 0x50));
            disc(g, cx - 5, cy + 2, 7, c);
            disc(g, cx + 8, cy - 5, 4, 0xFFF08A6A);
        } else {
            boolean ember = d.kind == Star.Kind.CENTRE && !kilnLit;
            disc(g, cx, cy, 14 + glow, alpha(c, 0x30));
            disc(g, cx, cy, 11, alpha(c, 0x60));
            disc(g, cx, cy, 9, ember ? 0xFFC8501E : c);
        }
        if (d.kind == Star.Kind.YOUNG) for (int i = 0; i < 5; i++) ring(g, cx, cy, 24 + i * 5, 3 + i, 0xFF8A6A84); // dust, no planets yet
        List<World> all = worlds(d);
        CompoundTag posts = empires.getCompound("Posts");
        World over = null;
        for (int i = 0; i < all.size(); i++) {
            World w = all.get(i);
            ring(g, cx, cy, orbitR(i, all.size()), 5, 0xFF4A6684);
            int[] s = spot(i, all.size(), w.angle);
            boolean sel = w.equals(world), open = !w.id.isEmpty() && (w.planet == null || w.planet.reachable());
            int pc = w.id.isEmpty() ? DIM : colour(w.planet), size = w.id.isEmpty() ? 3 : 4;
            if (sel) disc(g, s[0], s[1], size + 2, GOLD);
            disc(g, s[0], s[1], size + 1, INK);
            disc(g, s[0], s[1], size, open || w.id.isEmpty() ? pc : alpha(pc, 0x70));
            g.fill(s[0] - 1, s[1] - size + 1, s[0] + 1, s[1] - size + 2, 0x60FFFFFF);
            if (w.id.equals(here) && !orbit) {
                g.fill(s[0] - 2, s[1] - size - 6, s[0] + 3, s[1] - size - 5, GOLD);
                g.fill(s[0] - 1, s[1] - size - 5, s[0] + 2, s[1] - size - 4, GOLD);
                g.fill(s[0], s[1] - size - 4, s[0] + 1, s[1] - size - 3, GOLD);
            }
            Empire post = Empires.all().get(posts.getString(w.id));
            if (post != null && !w.id.isEmpty()) { // a pip in the colour of the empire whose Trade Post is there
                g.fill(s[0] + size + 1, s[1] - size - 2, s[0] + size + 4, s[1] - size + 1, INK);
                g.fill(s[0] + size + 1, s[1] - size - 2, s[0] + size + 3, s[1] - size, 0xFF000000 | post.colour());
            }
            Tidepool.centred(g, font, worldName(w), s[0], s[1] + size + 3, sel ? GOLD : T.muted(), false);
        }
        g.drawString(font, title(d), m.x() + 8, m.y() + 7, T.head(), false);
        if (orbit && star == at) g.drawString(font, Tidepool.tr("voyage.chart.in_orbit"), m.x() + 8, m.y() + 17, 0xFF7FE3D4, false);
        if (all.isEmpty()) Tidepool.centred(g, font, Tidepool.tr(d.charted() ? "voyage.chart.no_planets" : "voyage.chart.hop_to_chart"), cx, m.bottom() - 18, T.muted(), false);
        return List.of();
    }

    private String worldName(World w) {
        if (PlanetRules.HOME.equals(w.id)) return Tidepool.tr("voyage.chart.home");
        return w.planet != null ? w.planet.name() : Tidepool.tr("voyage.chart.planet", w.stub + 1);
    }

    /** The side panel as a list of the empires: how each stands with your town, its posts, and the latest news. */
    private void empires(GuiGraphics g, Tidepool.Rect f) {
        int x = f.x() + SIDE_X, y = f.y() + 20, w = f.right() - 12 - x;
        CompoundTag list = empires.getCompound("Empires"), posts = empires.getCompound("Posts");
        for (var e : new TreeMap<>(Empires.all()).entrySet()) {
            CompoundTag st = list.getCompound(e.getKey());
            g.fill(x, y + 1, x + 6, y + 7, 0xFF000000 | e.getValue().colour());
            g.drawString(font, Tidepool.fit(font, e.getValue().name(), w - 9), x + 9, y, T.head(), false);
            y += 10;
            String stance = st.getString("Stance").isEmpty() ? "NEUTRAL" : st.getString("Stance");
            String stands = st.getBoolean("Met") ? Tidepool.tr("voyage.stance." + stance.toLowerCase(Locale.ROOT)) + " " + st.getInt("Meter") : Tidepool.tr("voyage.chart.not_met");
            List<String> where = new ArrayList<>();
            for (String planet : posts.getAllKeys()) if (posts.getString(planet).equals(e.getKey())) where.add(Planets.get(planet).map(Planet::name).orElse(planet));
            where.sort(null);
            String places = e.getValue().core() ? Tidepool.tr("voyage.chart.holds_kiln") : String.join(", ", where);
            g.drawString(font, Tidepool.fit(font, stands + (places.isEmpty() ? "" : " · " + places), w - 9), x + 9, y, st.getBoolean("Met") ? EnvoyScreen.stanceColour(stance) : T.muted(), false);
            y += 12;
        }
        var news = empires.getList("News", Tag.TAG_COMPOUND);
        int room = (f.bottom() - 56 - y) / 10;
        for (int i = news.size() - 1; i >= 0 && room > 0; i--) {
            for (var line : font.split(Component.literal("· " + EnvoyScreen.newsLine(news.getCompound(i))), w)) {
                if (room-- <= 0) break;
                g.drawString(font, line, x, y, T.muted(), false);
                y += 10;
            }
        }
    }

    private void side(GuiGraphics g, Tidepool.Rect f) {
        int x = f.x() + SIDE_X, y = f.y() + 20, w = f.right() - 12 - x;
        // Fuel, as pips: a full tank makes any hop the drive can.
        g.drawString(font, Tidepool.tr("voyage.chart.fuel"), x, y, T.muted(), false);
        int px = x + font.width(Tidepool.tr("voyage.chart.fuel")) + 4;
        for (int i = 0; i < tank; i++, px += 9) {
            g.fill(px, y, px + 7, y + 7, INK);
            if (i < fuel) g.fill(px + 1, y + 1, px + 6, y + 6, GOLD);
        }
        y += 11;
        g.drawString(font, Tidepool.tr("voyage.chart.drive", drive, Math.round(DriveRange.of(drive))), x, y, T.muted(), false);
        y += 14;
        if (system && world != null) world(g, x, y, w);
        else star(g, x, y, w);
    }

    /** Text wrapped to the panel; returns the next line's y. */
    private int wrap(GuiGraphics g, String s, int x, int y, int w, int colour) {
        for (var line : font.split(Component.literal(s), w)) {
            g.drawString(font, line, x, y, colour, false);
            y += 10;
        }
        return y;
    }

    private void star(GuiGraphics g, int x, int y, int w) {
        Dot d = stars.get(star);
        g.drawString(font, Tidepool.title(Tidepool.fitTitle(font, title(d), w)), x, y, T.head(), false);
        y = wrap(g, kindName(d), x, y + 13, w, T.text());
        int n = worlds(d).size();
        if (d.charted() || n > 0) y = wrap(g, n == 0 ? Tidepool.tr("voyage.chart.no_planets") : Tidepool.tr("voyage.chart.planet_count", n), x, y, w, T.muted());
        if (owner(d).isPresent()) y = wrap(g, Tidepool.tr("voyage.chart.held_by", owner(d).get().name()), x, y, w, T.text());
        if (d.role.equals(Star.Role.CENTRE.id)) y = marks(g, x, y);
        if (!d.by.isEmpty()) y = wrap(g, Tidepool.tr("voyage.chart.charted_by", d.by, d.day), x, y, w, T.muted());
        if (star != at) {
            double far = stars.get(at).distance(d);
            y = wrap(g, Tidepool.tr("voyage.chart.away", Math.round(far)), x, y, w, T.muted());
            if (DriveRange.reaches(drive, far)) y = wrap(g, Tidepool.tr("voyage.chart.hop_cost", DriveRange.cost(far)), x, y, w, T.muted());
        }
        String why = hopRefusal();
        if (why != null) wrap(g, Tidepool.tr("voyage.chart.why_hop." + why), x, y + 3, w, why.equals("already_there") ? 0xFF7FE3D4 : WARN);
    }

    private int marks(GuiGraphics g, int x, int y) {
        g.drawString(font, Tidepool.tr("voyage.chart.waymarks", Math.min(waymarks, waymarksNeeded), waymarksNeeded), x, y, waymarks >= waymarksNeeded ? GOOD : GOLD, false);
        return y + 10;
    }

    private void world(GuiGraphics g, int x, int y, int w) {
        Planet p = world.planet;
        g.drawString(font, Tidepool.title(Tidepool.fitTitle(font, worldName(world), w)), x, y, T.head(), false);
        y += 13;
        if (world.id.isEmpty()) {
            y = wrap(g, Tidepool.tr("voyage.chart.why.no_world"), x, y, w, T.text());
            String no = hopRefusal();
            if (no != null && star != at) wrap(g, Tidepool.tr("voyage.chart.why_hop." + no), x, y + 3, w, WARN);
            return;
        }
        String why = refusal(world);
        boolean locked = "ring_locked".equals(why) || "kiln_shut".equals(why);
        y = wrap(g, p == null ? Tidepool.tr("voyage.chart.home_blurb") : p.blurb(), x, y, w, T.text()) + 2;
        if (p != null && p.ring() == 0) y = marks(g, x, y);
        if (p != null && (p.ring() > 0 || p.reachable())) {
            y = wrap(g, Tidepool.tr("voyage.chart.gravity", Math.round(p.gravity() * 100)), x, y, w, T.muted());
            // The hazards share a line or two, so all four of the Kiln's fit.
            if (!p.hazardList().isEmpty()) {
                y = wrap(g, String.join(" · ", p.hazardList().stream().map(h -> Tidepool.tr("voyage.hazard." + h.id)).toList()), x, y, w, T.text());
                if (cover.contains(world.id)) {
                    int pct = (int) Math.round(cover.getDouble(world.id) * 100);
                    y = wrap(g, Tidepool.tr("voyage.chart.cover", pct), x, y, w, pct >= 100 ? GOOD : pct > 0 ? GOLD : 0xFFFF8A6A);
                }
            }
            if (!world.id.equals(here) && !locked) y = wrap(g, Tidepool.tr("voyage.chart.cost", cost(world)), x, y, w, T.muted());
        }
        if (why != null) wrap(g, Tidepool.tr("voyage.chart.why." + why, p == null ? 0 : p.ring()), x, y + 3, w, WARN);
    }

    /** Development screenshots ({@code DevShots}): the galaxy at a zoom, or a star's system. */
    void devShow(boolean asSystem, int address, double atZoom) {
        star = address;
        zoom = atZoom;
        show(asSystem);
    }
}
