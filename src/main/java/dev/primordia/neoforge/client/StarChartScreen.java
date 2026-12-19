package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.Hazard;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.PlanetRules;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The star chart (space-stage-plan.md section 4): opens when a pilot climbs above the clouds. Flat rings around the
 * Kiln, drawn on the blueprint skin; click a planet to read it, then Jump. Home sits on the first ring. What the server
 * sent ({@link dev.primordia.neoforge.voyage.Jumps#chart}) decides the fuel, drive and cover shown; the server checks
 * the jump again.
 */
public class StarChartScreen extends Screen {
    private static final Theme T = Theme.DRAFT;
    private static final int W = 330, H = 214;
    /** Where home sits on ring 1, out of the way of the planets there. */
    private static final int HOME_ANGLE = 215;
    private static final int[] RING_R = {0, 36, 62, 86};

    private final int fuel, tank, drive;
    private final String here;
    private final CompoundTag cover;
    /** The team's Waymark marks, how many the Kiln asks for, and whether anyone has rekindled it. */
    private final int waymarks, waymarksNeeded;
    private final boolean kilnLit;
    /** What the server sent of the empires ({@link dev.primordia.neoforge.voyage.Empires#chart}): stances, posts and news. */
    private final CompoundTag empires;
    /** Whether the side panel lists the empires instead of the picked planet. */
    private boolean showEmpires;
    private String picked;
    private TidepoolButton jump;

    public StarChartScreen(CompoundTag chart) {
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
        picked = PlanetRules.HOME.equals(here) ? firstOpen() : PlanetRules.HOME;
    }

    private String firstOpen() {
        for (var e : Planets.all().entrySet()) if (e.getValue().reachable() && e.getValue().ring() == 1) return e.getKey();
        return PlanetRules.HOME;
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private int cx() { return frame().x() + 12 + 95; }

    private int cy() { return frame().y() + 24 + 92; }

    private int[] spot(int ring, int angle) {
        double a = Math.toRadians(angle - 90);
        int r = RING_R[Math.max(0, Math.min(3, ring))];
        return new int[]{cx() + (int) Math.round(Math.cos(a) * r), cy() + (int) Math.round(Math.sin(a) * r)};
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        jump = TidepoolButton.tide(Component.literal(Tidepool.tr("voyage.chart.jump")), b -> {
            PacketDistributor.sendToServer(new VoyagePayloads.Jump(picked));
            onClose();
        }).bounds(f.right() - 12 - 64, f.bottom() - 28, 64, Tidepool.BUTTON_H).theme(T).primary().build();
        addRenderableWidget(jump);
        addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("voyage.chart.stay")), b -> onClose())
                .bounds(f.right() - 12 - 110 - 6 - 60, f.bottom() - 28, 60, Tidepool.BUTTON_H).theme(T).build());
        if (!dev.primordia.neoforge.voyage.Empires.all().isEmpty())
            addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr(showEmpires ? "voyage.chart.planets" : "voyage.chart.empires")), b -> {
                showEmpires = !showEmpires;
                rebuildWidgets();
            }).bounds(f.x() + 206, f.bottom() - 28, 44, Tidepool.BUTTON_H).theme(T).build());
        refresh();
    }

    /** Why the picked jump can't happen, as far as the client can tell; null if it can. */
    private String refusal() {
        if (PlanetRules.HOME.equals(picked)) return PlanetRules.HOME.equals(here) ? "already_there" : null;
        Planet p = Planets.get(picked).orElse(null);
        if (p == null) return "unknown";
        if (!p.reachable()) return "closed";
        if (p.ring() == 0 && waymarks < waymarksNeeded) return "kiln_shut";
        if (p.ring() > drive) return "ring_locked";
        if (picked.equals(here)) return "already_there";
        if (fuel < PlanetRules.fuel(picked, p)) return "no_fuel";
        return null;
    }

    private void refresh() {
        if (jump != null) jump.active = refusal() == null;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        String best = null;
        double bestD = 8 * 8;
        for (var e : entries()) {
            double dx = mx - e.x, dy = my - e.y, d = dx * dx + dy * dy;
            if (d < bestD) { bestD = d; best = e.id; }
        }
        if (best != null) {
            showEmpires = false;
            picked = best;
            Tidepool.click();
            refresh();
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    private record Dot(String id, int x, int y, Planet planet) {}

    private List<Dot> entries() {
        List<Dot> out = new ArrayList<>();
        int[] h = spot(1, HOME_ANGLE);
        out.add(new Dot(PlanetRules.HOME, h[0], h[1], null));
        for (Map.Entry<String, Planet> e : Planets.all().entrySet()) {
            int[] s = spot(e.getValue().ring(), e.getValue().angle());
            out.add(new Dot(e.getKey(), s[0], s[1], e.getValue()));
        }
        return out;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    /** A planet's colour on the chart, from its worst hazard. */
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

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, getTitle().getString(), f.cx(), f.y() + 4);
        int cx = cx(), cy = cy();
        T.card(g, f.x() + 12, f.y() + 24, 190, 184);
        // The rings: dotted, the ones past the drive dimmer.
        for (int ring = 1; ring <= 3; ring++) {
            int col = ring <= drive ? 0xFF9CC0E4 : 0xFF4A6684;
            for (int a = 0; a < 360; a += ring == 1 ? 9 : 6) {
                double r = Math.toRadians(a);
                int x = cx + (int) Math.round(Math.cos(r) * RING_R[ring]), y = cy + (int) Math.round(Math.sin(r) * RING_R[ring]);
                g.fill(x, y, x + 1, y + 1, col);
            }
        }
        // The Kiln, a dim ember until it is rekindled.
        long t = System.currentTimeMillis() / 120;
        int glow = (int) (t % 4);
        boolean kilnPicked = Planets.get(picked).map(x -> x.ring() == 0).orElse(false);
        if (kilnPicked) g.fill(cx - 6, cy - 6, cx + 7, cy + 7, 0xFFF2C14E);
        if (kilnLit) g.fill(cx - 7 - glow, cy - 7 - glow, cx + 8 + glow, cy + 8 + glow, 0x50FFD27A);
        g.fill(cx - 4 - glow / 2, cy - 4 - glow / 2, cx + 5 + glow / 2, cy + 5 + glow / 2, kilnLit ? 0x90FFC24A : 0x40FF8A3A);
        g.fill(cx - 3, cy - 3, cx + 4, cy + 4, kilnLit ? 0xFFFFE9A8 : 0xFFC8501E);
        // The power at the centre: a swarm of dim stars crowding the Kiln, gone once it is rekindled.
        var all = dev.primordia.neoforge.voyage.Empires.all();
        for (var e : all.entrySet()) {
            if (e.getValue().core() && !kilnLit) {
                java.util.SplittableRandom r = new java.util.SplittableRandom(e.getKey().hashCode());
                for (int i = 0; i < 26; i++) {
                    double a = r.nextDouble() * Math.PI * 2, dist = 10 + r.nextDouble() * 14;
                    int x = cx + (int) Math.round(Math.cos(a) * dist), y = cy + (int) Math.round(Math.sin(a) * dist);
                    boolean on = (t / 3 + i) % 7 != 0;
                    g.fill(x, y, x + 1, y + 1, on ? 0xFF000000 | e.getValue().colour() : 0x60000000 | e.getValue().colour());
                }
            } else if (!e.getValue().core()) {
                // An empire's home star, beyond the last ring.
                double a = Math.toRadians(e.getValue().angle() - 90);
                int x = cx + (int) Math.round(Math.cos(a) * 91), y = cy + (int) Math.round(Math.sin(a) * 89);
                g.fill(x - 1, y, x + 2, y + 1, 0xFF000000 | e.getValue().colour());
                g.fill(x, y - 1, x + 1, y + 2, 0xFF000000 | e.getValue().colour());
            }
        }
        CompoundTag posts = empires.getCompound("Posts");
        for (Dot d : entries()) {
            // A pip in the colour of the empire whose Trade Post is there.
            if (d.planet != null && posts.contains(d.id) && all.containsKey(posts.getString(d.id))) {
                int c = 0xFF000000 | all.get(posts.getString(d.id)).colour();
                g.fill(d.x + 4, d.y - 5, d.x + 7, d.y - 2, 0xFF12263E);
                g.fill(d.x + 5, d.y - 4, d.x + 6, d.y - 3, c);
            }
        }
        for (Dot d : entries()) {
            if (d.planet != null && d.planet.ring() == 0) continue;
            boolean sel = d.id.equals(picked), at = d.id.equals(here);
            int c = colour(d.planet);
            if (d.planet != null && !d.planet.reachable()) c = (c & 0x00FFFFFF) | 0x70000000;
            int s = d.planet == null ? 3 : 2;
            if (sel) g.fill(d.x - s - 2, d.y - s - 2, d.x + s + 3, d.y + s + 3, 0xFFF2C14E);
            g.fill(d.x - s - 1, d.y - s - 1, d.x + s + 2, d.y + s + 2, 0xFF12263E);
            g.fill(d.x - s, d.y - s, d.x + s + 1, d.y + s + 1, c);
            if (at) g.fill(d.x - 1, d.y - s - 5, d.x + 2, d.y - s - 3, 0xFFF2C14E);
            String name = d.planet == null ? Tidepool.tr("voyage.chart.home") : d.planet.name();
            if (sel || at || (d.planet != null && d.planet.reachable()) || d.planet == null)
                Tidepool.centred(g, font, name, d.x, d.y + s + 3, sel ? 0xFFF2C14E : T.muted(), false);
        }
        if (showEmpires) empires(g, f);
        else info(g, f);
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
    }

    /** The side panel as a list of the empires: how each stands with your town, its posts, and the latest news. */
    private void empires(GuiGraphics g, Tidepool.Rect f) {
        int x = f.x() + 210, y = f.y() + 26, w = f.right() - 12 - x;
        CompoundTag list = empires.getCompound("Empires"), posts = empires.getCompound("Posts");
        for (var e : new java.util.TreeMap<>(dev.primordia.neoforge.voyage.Empires.all()).entrySet()) {
            CompoundTag st = list.getCompound(e.getKey());
            g.fill(x, y + 1, x + 6, y + 7, 0xFF000000 | e.getValue().colour());
            g.drawString(font, Tidepool.fit(font, e.getValue().name(), w - 9), x + 9, y, T.head(), false);
            y += 10;
            String stance = st.getString("Stance").isEmpty() ? "NEUTRAL" : st.getString("Stance");
            String stands = st.getBoolean("Met") ? Tidepool.tr("voyage.stance." + stance.toLowerCase(java.util.Locale.ROOT)) + " " + st.getInt("Meter") : Tidepool.tr("voyage.chart.not_met");
            List<String> at = new ArrayList<>();
            for (String planet : posts.getAllKeys()) if (posts.getString(planet).equals(e.getKey())) at.add(Planets.get(planet).map(Planet::name).orElse(planet));
            at.sort(null);
            String where = e.getValue().core() ? Tidepool.tr("voyage.chart.holds_kiln") : String.join(", ", at);
            g.drawString(font, Tidepool.fit(font, stands + (where.isEmpty() ? "" : " · " + where), w - 9), x + 9, y, st.getBoolean("Met") ? EnvoyScreen.stanceColour(stance) : T.muted(), false);
            y += 13;
        }
        var news = empires.getList("News", net.minecraft.nbt.Tag.TAG_COMPOUND);
        int room = (f.bottom() - 32 - y) / 10;
        for (int i = news.size() - 1; i >= 0 && room > 0; i--) {
            for (var line : font.split(Component.literal("· " + EnvoyScreen.newsLine(news.getCompound(i))), w)) {
                if (room-- <= 0) break;
                g.drawString(font, line, x, y, T.muted(), false);
                y += 10;
            }
        }
    }

    private void info(GuiGraphics g, Tidepool.Rect f) {
        int x = f.x() + 210, y = f.y() + 26, w = f.right() - 12 - x;
        // Fuel, as pips: a full tank is three or four jumps out.
        g.drawString(font, Tidepool.tr("voyage.chart.fuel"), x, y, T.muted(), false);
        for (int i = 0; i < tank; i++) {
            int px = x + font.width(Tidepool.tr("voyage.chart.fuel")) + 4 + i * 9;
            g.fill(px, y, px + 7, y + 7, 0xFF12263E);
            if (i < fuel) g.fill(px + 1, y + 1, px + 6, y + 6, 0xFFF2C14E);
        }
        y += 12;
        g.drawString(font, Tidepool.tr("voyage.chart.drive", drive), x, y, T.muted(), false);
        y += 16;
        Planet p = PlanetRules.HOME.equals(picked) ? null : Planets.get(picked).orElse(null);
        String name = p == null ? Tidepool.tr("voyage.chart.home") : p.name();
        g.drawString(font, Tidepool.title(Tidepool.fit(font, name, w)), x, y, T.head(), false);
        y += 13;
        String blurb = p == null ? Tidepool.tr("voyage.chart.home_blurb") : p.blurb();
        for (var line : font.split(Component.literal(blurb), w)) {
            g.drawString(font, line, x, y, T.text(), false);
            y += 10;
        }
        y += 4;
        if (p != null && p.ring() == 0) {
            g.drawString(font, Tidepool.tr("voyage.chart.waymarks", Math.min(waymarks, waymarksNeeded), waymarksNeeded), x, y,
                    waymarks >= waymarksNeeded ? 0xFF8FE08A : 0xFFF2C14E, false);
            y += 10;
        }
        if (p != null && (p.ring() > 0 || p.reachable())) {
            g.drawString(font, Tidepool.tr("voyage.chart.gravity", Math.round(p.gravity() * 100)), x, y, T.muted(), false);
            y += 10;
            for (Hazard h : p.hazardList()) {
                g.drawString(font, "· " + Tidepool.tr("voyage.hazard." + h.id), x, y, T.text(), false);
                y += 10;
            }
            if (!p.hazardList().isEmpty() && cover.contains(picked)) {
                int pct = (int) Math.round(cover.getDouble(picked) * 100);
                g.drawString(font, Tidepool.tr("voyage.chart.cover", pct), x, y, pct >= 100 ? 0xFF8FE08A : pct > 0 ? 0xFFF2C14E : 0xFFFF8A6A, false);
                y += 10;
            }
            g.drawString(font, Tidepool.tr("voyage.chart.cost", PlanetRules.fuel(picked, p)), x, y, T.muted(), false);
            y += 10;
        }
        String why = refusal();
        if (why != null) {
            y += 4;
            for (var line : font.split(Component.literal(Tidepool.tr("voyage.chart.why." + why)), w)) {
                g.drawString(font, line, x, y, 0xFFFF9A7A, false);
                y += 10;
            }
        }
    }
}
