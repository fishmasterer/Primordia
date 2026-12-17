package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.OpenAtlasPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The Atlas: a map of the town's world, north up, the Town Hall in the middle, scaled to the farthest rival. It shows
 * everything and orders nothing. Rumoured cities are rings with a name; met ones a size mark and two bars; click one
 * for its card, where every number has its reason beside it.
 */
public class AtlasScreen extends Screen {
    private static final Theme T = Theme.ATLAS;
    private static final int W = 400, H = 226;
    private static final int ROAD = 0xFF8A6A44;
    private static final int GOLD = 0xFFC9A227, WAR = 0xFFB03A3A, ALLIED = 0xFF3E8E4E, NEUTRAL = 0xFF6B6B6B, POST = 0xFF7A4A1E,
            NODE = 0xFF2F7F9F, YOU = 0xFFFFFFFF, INK = 0xFF2E1C10;

    private OpenAtlasPayload atlas;
    private int selected = -1;

    public AtlasScreen(OpenAtlasPayload atlas) {
        super(Component.literal("Atlas"));
        this.atlas = atlas;
    }

    static void open(OpenAtlasPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof AtlasScreen s) s.atlas = msg;
        else mc.setScreen(new AtlasScreen(msg));
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    /** The square map area inside the frame. */
    private Tidepool.Rect map() {
        Tidepool.Rect f = frame();
        int side = f.h() - 32;
        return new Tidepool.Rect(f.x() + 8, f.y() + 24, side, side);
    }

    private Tidepool.Rect side() {
        Tidepool.Rect f = frame(), m = map();
        return new Tidepool.Rect(m.right() + 6, m.y(), f.right() - m.right() - 14, m.h());
    }

    private int sx(Tidepool.Rect m, int x) {
        return m.cx() + (int) Math.round((x - atlas.hallX()) * (m.w() / 2.0 - 6) / atlas.radius());
    }

    private int sy(Tidepool.Rect m, int z) {
        return m.y() + m.h() / 2 + (int) Math.round((z - atlas.hallZ()) * (m.h() / 2.0 - 6) / atlas.radius());
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = frame(), m = map(), s = side();
        T.panel(g, f);
        T.titlePlate(g, font, atlas.town() + " Atlas", f.cx(), f.y() + 4);
        T.card(g, m.x(), m.y(), m.w(), m.h());
        g.enableScissor(m.x() + 2, m.y() + 2, m.right() - 2, m.bottom() - 2);
        // Distance rings every quarter of the radius.
        for (int q = 1; q <= 4; q++) ring(g, m.cx(), m.y() + m.h() / 2, (int) Math.round((m.w() / 2.0 - 6) * q / 4), 0x40000000);
        g.drawString(font, "N", m.cx() - 2, m.y() + 4, T.cardMuted(), false);
        for (var n : atlas.nodes()) dot(g, sx(m, n.x()), sy(m, n.z()), 1, NODE);
        // Roads: paved stretches solid, surveyed ones dashed, red roads in red, a cross where the crew waits.
        for (var r : atlas.roads()) {
            int colour = r.red() ? WAR : ROAD;
            for (int i = 1; i < r.xs().size(); i++)
                line(g, sx(m, r.xs().get(i - 1)), sy(m, r.zs().get(i - 1)), sx(m, r.xs().get(i)), sy(m, r.zs().get(i)), colour, i >= r.paved());
            if (r.stopped()) {
                int x = sx(m, r.stopX()), y = sy(m, r.stopZ());
                for (int k = -2; k <= 2; k++) { dot(g, x + k, y + k, 0, WAR); dot(g, x + k, y - k, 0, WAR); }
            }
        }
        for (var p : atlas.posts()) {
            int x = sx(m, p.x()), y = sy(m, p.z());
            g.fill(x, y - 4, x + 1, y + 2, POST);
            g.fill(x + 1, y - 4, x + 4, y - 2, p.daysLeft() > 0 ? GOLD : NEUTRAL);
        }
        for (var t : atlas.towns()) {
            int c = switch (t.stance()) { case "war" -> WAR; case "allied" -> ALLIED; default -> NEUTRAL; };
            int x = sx(m, t.x()), y = sy(m, t.z());
            g.fill(x - 3, y - 3, x + 4, y + 4, c);
        }
        // Your Hall.
        int hx = m.cx(), hy = m.y() + m.h() / 2;
        g.fill(hx - 3, hy - 3, hx + 4, hy + 4, INK);
        g.fill(hx - 2, hy - 2, hx + 3, hy + 3, GOLD);
        int hover = -1;
        for (int i = 0; i < atlas.cities().size(); i++) {
            var c = atlas.cities().get(i);
            int x = sx(m, c.x()), y = sy(m, c.z());
            int colour = 0xFF000000 | c.colour();
            if (!c.met()) {
                int r = Math.max(4, (int) Math.round(c.ring() / 2.0 * (m.w() / 2.0 - 6) / atlas.radius()));
                ring(g, x, y, r, 0xA0000000 | (c.colour() & 0xFFFFFF));
                if (Math.hypot(mouseX - x, mouseY - y) <= r) hover = i;
            } else {
                if (!c.held().isEmpty()) {
                    // Held cities wear their path's colour (docs/glossary.md); joined and chartered ones stay gold.
                    var path = dev.primordia.core.civ.rival.HeldKind.byId(c.held()).map(dev.primordia.core.lineage.Path::of)
                            .orElse(dev.primordia.core.lineage.Path.NONE);
                    g.fill(x - 5, y - 5, x + 6, y + 6, path.hasIcon() ? path.colour : GOLD);
                }
                sizeMark(g, x, y, c.size(), colour);
                if (Math.abs(mouseX - x) <= 5 && Math.abs(mouseY - y) <= 5) hover = i;
            }
            if (i == selected) ring(g, x, y, 8, YOU);
            g.drawString(font, c.name(), x - font.width(c.name()) / 2, y + 7, c.met() ? INK : T.cardMuted(), false);
        }
        // You.
        int yx = sx(m, atlas.youX()), yy = sy(m, atlas.youZ());
        double a = Math.toRadians(atlas.youYaw() + 90);
        dot(g, yx, yy, 2, YOU);
        for (int k = 2; k <= 6; k++) dot(g, yx + (int) Math.round(Math.cos(a) * k), yy + (int) Math.round(Math.sin(a) * k), 0, YOU);
        g.disableScissor();

        renderSide(g, s);
        if (hover >= 0 && hover != selected) {
            var c = atlas.cities().get(hover);
            List<String> tip = new ArrayList<>();
            tip.add(c.name() + (c.met() ? ", " + c.size() : " (rumoured)"));
            if (c.met()) tip.add("Relation " + c.relation() + ", loyalty " + c.loyalty() + "/" + c.loyaltyCap() + (c.held().isEmpty() ? "" : ", " + dev.primordia.core.civ.rival.HeldKind.byId(c.held()).map(k -> k.displayName).orElse(c.held())));
            tip.add("Click for its card");
            T.tooltip(g, font, tip, mouseX, mouseY, width, height);
        }
    }

    private void renderSide(GuiGraphics g, Tidepool.Rect s) {
        T.card(g, s.x(), s.y(), s.w(), s.h());
        int x = s.x() + 6, y = s.y() + 5, w = s.w() - 12;
        if (selected < 0 || selected >= atlas.cities().size()) {
            T.heading(g, font, "Your world", x, y, w);
            y += 14;
            long met = atlas.cities().stream().filter(OpenAtlasPayload.City::met).count();
            long held = atlas.cities().stream().filter(c -> !c.held().isEmpty()).count();
            y = wrap(g, atlas.cities().size() + " rival cities, " + met + " met, " + held + " answer to you.", x, y, w, T.cardText());
            y = wrap(g, atlas.posts().size() + " Claim Posts, " + atlas.nodes().size() + " nodes found.", x, y, w, T.cardText());
            y += 6;
            y = wrap(g, "Rings are rumours: the city is somewhere inside. Come within 96 blocks to meet it.", x, y, w, T.cardMuted());
            y = wrap(g, "Sneak-use the Atlas to survey for nodes.", x, y + 4, w, T.cardMuted());
            y = legend(g, x, y + 8, GOLD, "Your Hall; gold behind a city: it answers to you");
            y = legend(g, x, y, POST, "Claim Post");
            y = legend(g, x, y, NODE, "Node found");
            legend(g, x, y, WAR, "Another town: red at war, green allied");
            return;
        }
        var c = atlas.cities().get(selected);
        T.heading(g, font, c.name(), x, y, w);
        y += 14;
        if (c.met()) {
            g.drawString(font, Tidepool.tr("relation.line", Tidepool.bandName(c.relation()), (c.relation() > 0 ? "+" : "") + c.relation()), x, y,
                    dev.primordia.core.social.Reputation.band(c.relation()).colour, false);
            y += 10;
            Tidepool.relationBar(g, x, y, w, c.relation());
            y += 8;
            g.drawString(font, "Loyalty " + c.loyalty() + "/" + c.loyaltyCap(), x, y, T.cardText(), false);
            y += 10;
            T.bar(g, x, y, w, c.loyalty() / 100.0, GOLD);
            y += 10;
        }
        for (String line : c.card()) {
            if (y > s.bottom() - 10) break;
            y = wrap(g, line, x, y, w, line.startsWith("  ") ? T.cardMuted() : T.cardText());
        }
    }

    private int legend(GuiGraphics g, int x, int y, int colour, String text) {
        g.fill(x, y + 1, x + 5, y + 6, colour);
        return wrap(g, text, x + 8, y, side().w() - 20, T.cardMuted());
    }

    private int wrap(GuiGraphics g, String text, int x, int y, int w, int colour) {
        for (var line : font.split(Component.literal(text), w)) {
            g.drawString(font, line, x, y, colour, false);
            y += 10;
        }
        return y;
    }

    /** A hut, three roofs, or a walled city with a tower (section 12). */
    private static void sizeMark(GuiGraphics g, int x, int y, String size, int colour) {
        switch (size) {
            case "city" -> {
                g.fill(x - 4, y - 3, x + 5, y + 4, INK);
                g.fill(x - 3, y - 2, x + 4, y + 3, colour);
                g.fill(x - 1, y - 6, x + 2, y - 2, INK);
            }
            case "town" -> {
                for (int k = -1; k <= 1; k++) {
                    g.fill(x + k * 3 - 1, y - 1, x + k * 3 + 2, y + 3, colour);
                    g.fill(x + k * 3, y - 2, x + k * 3 + 1, y - 1, INK);
                }
            }
            default -> {
                g.fill(x - 2, y - 1, x + 3, y + 3, colour);
                g.fill(x - 1, y - 2, x + 2, y - 1, INK);
            }
        }
    }

    /** A line a pixel wide; dashed for a stretch still to be paved. */
    private static void line(GuiGraphics g, int x0, int y0, int x1, int y1, int colour, boolean dashed) {
        int n = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        for (int i = 0; i <= n; i++) {
            if (dashed && (i / 2) % 2 == 1) continue;
            int x = x0 + (n == 0 ? 0 : Math.round((float) (x1 - x0) * i / n)), y = y0 + (n == 0 ? 0 : Math.round((float) (y1 - y0) * i / n));
            g.fill(x, y, x + 1 + (dashed ? 0 : 1), y + 1 + (dashed ? 0 : 1), colour);
        }
    }

    private static void dot(GuiGraphics g, int x, int y, int r, int colour) {
        g.fill(x - r, y - r, x + r + 1, y + r + 1, colour);
    }

    private static void ring(GuiGraphics g, int cx, int cy, int r, int colour) {
        int steps = Math.max(16, r * 6);
        for (int i = 0; i < steps; i++) {
            double a = i * Math.PI * 2 / steps;
            int x = cx + (int) Math.round(Math.cos(a) * r), y = cy + (int) Math.round(Math.sin(a) * r);
            g.fill(x, y, x + 1, y + 1, colour);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        Tidepool.Rect m = map();
        if (m.contains(mx, my)) {
            int best = -1;
            double bestD = 10;
            for (int i = 0; i < atlas.cities().size(); i++) {
                var c = atlas.cities().get(i);
                double d = Math.hypot(mx - sx(m, c.x()), my - sy(m, c.z()));
                double reach = c.met() ? 7 : Math.max(6, c.ring() / 2.0 * (m.w() / 2.0 - 6) / atlas.radius());
                if (d <= reach && d < bestD + reach) { best = i; bestD = d; }
            }
            selected = best;
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }
}
