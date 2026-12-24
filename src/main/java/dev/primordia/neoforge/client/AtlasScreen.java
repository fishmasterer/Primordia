package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.core.civ.rival.Bar;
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
 * for its card, where every number has its reason beside it. Tribes are tents in their own colours, edged by whose
 * they are or, for a rival camp, its mood.
 */
public class AtlasScreen extends Screen {
    private static final Theme T = Theme.CIV;
    private static final int W = 400, H = 226;
    private static final int ROAD = 0xFF8A6A44;
    private static final int GOLD = 0xFFC9A227, WAR = 0xFFB03A3A, ALLIED = 0xFF3E8E4E, NEUTRAL = 0xFF6B6B6B, POST = 0xFF7A4A1E,
            NODE = 0xFF2F7F9F, SPRING = 0xFFE8E0C0, YOU = 0xFFFFFFFF, INK = 0xFF2E1C10, PALE = 0xFFB9AC8C;

    private OpenAtlasPayload atlas;
    private int selected = -1;
    /** The Trade page instead of the map (0.24.6 playtest: route details shouldn't live only in chat). */
    private boolean trade;
    private int scroll, contentH;
    /** Writes to the chosen city: gifts, words and tribute, once you have met it. */
    private net.minecraft.client.gui.components.Button write;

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
        Tidepool.Rect s = side();
        write = addRenderableWidget(dev.primordia.neoforge.client.ui.TidepoolButton.of(Tidepool.tr("atlas.write"), b -> {
            var c = atlas.cities().get(selected);
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.network.CityTalkActionPayload(
                    dev.primordia.neoforge.civ.rival.CityTalk.LETTER, dev.primordia.neoforge.civ.rival.CityTalk.to(c.x(), c.z())));
        }, s.x() + 6, s.bottom() - 24, s.w() - 12).theme(T));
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
        write.visible = !trade && selected >= 0 && selected < atlas.cities().size() && atlas.cities().get(selected).met() && atlas.cities().get(selected).held().isEmpty();
        T.panel(g, f);
        T.titlePlate(g, font, atlas.town() + " Atlas", f.cx(), f.y() + 4);
        tabs(g, mouseX, mouseY);
        if (trade) {
            renderTrade(g, mouseX, mouseY);
            return;
        }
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
        int spring = -1;
        for (int i = 0; i < atlas.springs().size(); i++) {
            var w = atlas.springs().get(i);
            int x = sx(m, w.x()), y = sy(m, w.z());
            int c = switch (w.state()) { case "yours" -> ALLIED; case "free" -> SPRING; case "eyed" -> GOLD; default -> WAR; };
            // A diamond, so it reads apart from the square towns and round cities.
            for (int d = 0; d <= 4; d++) g.fill(x - (4 - d), y - d, x + (4 - d) + 1, y - d + 1, INK);
            for (int d = 1; d <= 4; d++) g.fill(x - (4 - d), y + d, x + (4 - d) + 1, y + d + 1, INK);
            for (int d = 0; d <= 3; d++) g.fill(x - (3 - d), y - d, x + (3 - d) + 1, y - d + 1, c);
            for (int d = 1; d <= 3; d++) g.fill(x - (3 - d), y + d, x + (3 - d) + 1, y + d + 1, c);
            if (Math.abs(mouseX - x) <= 4 && Math.abs(mouseY - y) <= 4) spring = i;
        }
        int tribe = -1;
        for (int i = 0; i < atlas.tribes().size(); i++) {
            var t = atlas.tribes().get(i);
            int x = sx(m, t.x()), y = sy(m, t.z());
            tent(g, x, y, 0xFF000000 | t.colour(), tribeEdge(t.kind()));
            if (Math.abs(mouseX - x) <= 4 && mouseY >= y - 5 && mouseY <= y + 2) tribe = i;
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
        var labels = new java.util.ArrayList<int[]>();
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
            int w = font.width(c.name()), lx = Math.max(m.x() + 3, Math.min(x - w / 2, m.right() - 3 - w)), ly = labelY(labels, lx, w, y);
            labels.add(new int[]{lx, ly, lx + w, ly + font.lineHeight});
            g.drawString(font, c.name(), lx, ly, c.met() ? INK : T.cardMuted(), false);
        }
        // You.
        int yx = sx(m, atlas.youX()), yy = sy(m, atlas.youZ());
        double a = Math.toRadians(atlas.youYaw() + 90);
        dot(g, yx, yy, 2, YOU);
        for (int k = 2; k <= 6; k++) dot(g, yx + (int) Math.round(Math.cos(a) * k), yy + (int) Math.round(Math.sin(a) * k), 0, YOU);
        g.disableScissor();

        renderSide(g, s);
        write.render(g, mouseX, mouseY, partialTick);
        if (tribe >= 0 && hover < 0) {
            var t = atlas.tribes().get(tribe);
            List<String> tip = new ArrayList<>();
            tip.add(t.name() + " at " + t.x() + ", " + t.z());
            for (var line : font.getSplitter().splitLines(t.line(), 200, net.minecraft.network.chat.Style.EMPTY)) tip.add(line.getString());
            T.tooltip(g, font, tip, mouseX, mouseY, width, height);
        } else if (spring >= 0 && hover < 0) {
            var w = atlas.springs().get(spring);
            List<String> tip = new ArrayList<>();
            tip.add(w.name() + " at " + w.x() + ", " + w.z());
            for (var line : font.getSplitter().splitLines(w.line(), 200, net.minecraft.network.chat.Style.EMPTY)) tip.add(line.getString());
            T.tooltip(g, font, tip, mouseX, mouseY, width, height);
        }
        if (hover >= 0 && hover != selected) {
            var c = atlas.cities().get(hover);
            List<String> tip = new ArrayList<>();
            tip.add(c.name() + (c.met() ? ", " + c.size() : " (rumoured)"));
            if (c.met() && c.held().isEmpty()) tip.add("Relation " + c.relation() + ". " + dev.primordia.core.civ.rival.AtlasView.bars(c.bars()));
            else if (c.met()) tip.add("Relation " + c.relation() + ", loyalty " + c.loyalty() + (c.held().isEmpty() ? "" : ", " + dev.primordia.core.civ.rival.HeldKind.byId(c.held()).map(k -> k.displayName).orElse(c.held())));
            tip.add("Click for its card");
            T.tooltip(g, font, tip, mouseX, mouseY, width, height);
        }
    }

    /** The Map and Trade tabs at the frame's top right. */
    private Tidepool.Rect tab(int i) {
        Tidepool.Rect f = frame();
        return new Tidepool.Rect(f.right() - 8 - (2 - i) * 42, f.y() + 6, 40, 13);
    }

    private void tabs(GuiGraphics g, int mouseX, int mouseY) {
        String[] names = {"Map", "Trade"};
        for (int i = 0; i < 2; i++) {
            Tidepool.Rect r = tab(i);
            boolean on = (i == 1) == trade;
            g.fill(r.x(), r.y(), r.right(), r.bottom(), on ? GOLD : r.contains(mouseX, mouseY) ? 0xFF8A7A5A : 0xFF5A4A36);
            g.fill(r.x() + 1, r.y() + 1, r.right() - 1, r.bottom() - 1, on ? 0xFFF3E3B8 : 0xFF3A2E20);
            g.drawString(font, names[i], r.cx() - font.width(names[i]) / 2, r.y() + 3, on ? INK : 0xFFE8D8B0, false);
        }
    }

    private Tidepool.Rect page() {
        Tidepool.Rect f = frame();
        return new Tidepool.Rect(f.x() + 8, f.y() + 24, f.w() - 16, f.h() - 32);
    }

    /** Every met city's trade with your town, open routes first: the route, how to raise it, what to deliver. */
    private void renderTrade(GuiGraphics g, int mouseX, int mouseY) {
        Tidepool.Rect r = page();
        T.card(g, r.x(), r.y(), r.w(), r.h());
        int x = r.x() + 8, w = r.w() - 16, y = r.y() + 6 - scroll;
        g.enableScissor(r.x() + 2, r.y() + 2, r.right() - 2, r.bottom() - 2);
        T.heading(g, font, "Trade routes", x, y, w);
        y += 14;
        y = wrap(g, "Open a route at a city's market keeper (use it to talk). Then hand that keeper crates of one item: each crate "
                + "raises your relation and fills its Trade bar. A road or a rail all the way to the city lets you deliver more a day.", x, y, w, T.cardMuted());
        if (atlas.routes().isEmpty()) y = wrap(g, "You haven't met a rival city yet. Rings on the map are rumours of where they are.", x, y + 6, w, T.cardText());
        for (var route : atlas.routes()) {
            y += 8;
            g.drawString(font, route.city(), x, y, INK, false);
            String state = route.open() ? "route open" : "no route";
            g.drawString(font, state, x + w - font.width(state), y, route.open() ? ALLIED : T.cardMuted(), false);
            y += 10;
            g.fill(x, y, x + w, y + 1, 0x40000000);
            y += 3;
            for (String line : route.lines())
                y = line.startsWith("  ") ? wrap(g, line.substring(2), x + 8, y, w - 8, T.cardMuted()) : wrap(g, line, x, y, w, T.cardText());
        }
        g.disableScissor();
        contentH = y + scroll - r.y() + 6;
        if (contentH > r.h()) {
            int bar = Math.max(12, r.h() * r.h() / contentH), top = r.y() + (r.h() - bar) * scroll / Math.max(1, contentH - r.h());
            g.fill(r.right() - 4, top, r.right() - 2, top + bar, 0x80000000);
        }
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (trade) {
            scroll = (int) Math.max(0, Math.min(Math.max(0, contentH - page().h()), scroll - sy * 20));
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    /** Below the marker if that row is clear, else above it, then further out a line at a time, so names never sit on each other. */
    private int labelY(java.util.List<int[]> taken, int lx, int w, int y) {
        int lh = font.lineHeight + 1;
        int[] tries = {y + 7, y - 7 - lh + 1, y + 7 + lh, y - 7 - 2 * lh + 1, y + 7 + 2 * lh};
        for (int ly : tries) {
            boolean clear = true;
            for (int[] r : taken) if (lx < r[2] && lx + w > r[0] && ly < r[3] && ly + font.lineHeight > r[1]) { clear = false; break; }
            if (clear) return ly;
        }
        return tries[0];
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
            if (!atlas.tribes().isEmpty()) {
                long ours = atlas.tribes().stream().filter(t -> t.kind().equals(dev.primordia.core.civ.rival.AtlasView.TRIBE_YOURS)).count();
                long camps = atlas.tribes().stream().filter(t -> !t.kind().equals(dev.primordia.core.civ.rival.AtlasView.TRIBE_YOURS)
                        && !t.kind().equals(dev.primordia.core.civ.rival.AtlasView.TRIBE_OTHER)).count();
                y = wrap(g, ours + " of your tribes, " + camps + " rival camps, " + (atlas.tribes().size() - ours - camps) + " other tribes.", x, y, w, T.cardText());
            }
            y += 6;
            y = wrap(g, "Rings are rumours: the city is somewhere inside. Come within 96 blocks to meet it.", x, y, w, T.cardMuted());
            y = wrap(g, "Sneak-use the Atlas to survey for nodes.", x, y + 4, w, T.cardMuted());
            y = legend(g, x, y + 8, GOLD, "Your Hall; gold behind a city: it answers to you");
            y = legend(g, x, y, POST, "Claim Post");
            y = legend(g, x, y, NODE, "Node found");
            if (!atlas.tribes().isEmpty()) {
                tent(g, x + 2, y + 6, PALE, GOLD);
                y = wrap(g, "Tribe: gold edge yours, grey another's; a rival camp green friendly, pale wary, red hostile", x + 8, y, side().w() - 20, T.cardMuted());
            }
            if (!atlas.springs().isEmpty()) y = legend(g, x, y, SPRING, "Wellspring: pale free, gold a city coming, red held, green yours");
            legend(g, x, y, WAR, "Another town: red at war, green allied");
            return;
        }
        var c = atlas.cities().get(selected);
        boolean letters = c.met() && c.held().isEmpty();
        T.heading(g, font, c.name(), x, y, w);
        y += 14;
        if (c.met()) {
            g.drawString(font, Tidepool.tr("relation.line", Tidepool.bandName(c.relation()), (c.relation() > 0 ? "+" : "") + c.relation()), x, y,
                    dev.primordia.core.social.Reputation.band(c.relation()).colour, false);
            y += 10;
            Tidepool.relationBar(g, x, y, w, c.relation());
            y += 8;
            if (c.held().isEmpty()) y = bars(g, c, x, y, w);
            else {
                g.drawString(font, "Loyalty " + c.loyalty(), x, y, T.cardText(), false);
                y += 10;
                T.bar(g, x, y, w, c.loyalty() / 100.0, GOLD);
                y += 10;
            }
        }
        for (String line : c.card()) {
            if (y > s.bottom() - (letters ? 30 : 10)) break;
            y = wrap(g, line, x, y, w, line.startsWith("  ") ? T.cardMuted() : T.cardText());
        }
    }

    /** A city not yet yours: how full each of its three bars is, the fullest in gold and the others pale. */
    private int bars(GuiGraphics g, OpenAtlasPayload.City c, int x, int y, int w) {
        int label = 0;
        for (Bar b : Bar.values()) label = Math.max(label, font.width(b.displayName));
        for (Bar b : Bar.values()) {
            int v = c.bars().get(b);
            boolean lead = v > 0 && b == c.bars().lead();
            String n = Integer.toString(v);
            g.drawString(font, b.displayName, x, y, lead ? T.cardText() : T.cardMuted(), false);
            T.bar(g, x + label + 4, y + 2, w - label - 26, v / 100.0, lead ? GOLD : PALE);
            g.drawString(font, n, x + w - font.width(n), y, lead ? T.cardText() : T.cardMuted(), false);
            y += 10;
        }
        return y + 2;
    }

    private int legend(GuiGraphics g, int x, int y, int colour, String text) {
        if (colour == SPRING) g.fill(x - 1, y, x + 6, y + 7, INK); // as pale as the card without an edge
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

    /** A rival camp's edge shows its mood; a tribe's whose it is (won camps are gold, like your own). */
    private static int tribeEdge(String kind) {
        return switch (kind) {
            case dev.primordia.core.civ.rival.AtlasView.TRIBE_YOURS, dev.primordia.core.civ.rival.AtlasView.TRIBE_WON -> GOLD;
            case "friendly" -> ALLIED;
            case "wary" -> PALE;
            case "hostile" -> WAR;
            default -> NEUTRAL;
        };
    }

    /** A tent with a pole, standing on (x, y): a triangle in the tribe's colour inside an edge, so it reads apart from towns and springs. */
    private static void tent(GuiGraphics g, int x, int y, int colour, int edge) {
        g.fill(x, y - 6, x + 1, y - 4, INK);
        for (int d = 0; d <= 4; d++) g.fill(x - d - 1, y - 4 + d, x + d + 2, y - 3 + d, edge);
        for (int d = 1; d <= 3; d++) g.fill(x - d + 1, y - 3 + d, x + d, y - 2 + d, colour);
        g.fill(x, y - 1, x + 1, y + 1, INK);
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
        for (int i = 0; i < 2; i++)
            if (tab(i).contains(mx, my)) {
                trade = i == 1;
                scroll = 0;
                return true;
            }
        if (trade) return super.mouseClicked(mx, my, button);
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
