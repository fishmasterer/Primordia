package dev.primordia.neoforge.client;

import dev.primordia.core.journal.JournalGuide;
import dev.primordia.core.journal.JournalPages;
import dev.primordia.core.social.Reputation;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * The creature journal: an open book with a list on the left page, the chosen entry on the right, and tabs down
 * the right edge for the guide, species, parts and progress. Opened by the Creature Journal item or the J key;
 * the server sends the pages ({@link JournalPages.Snapshot}) each time.
 */
public class JournalScreen extends Screen {
    private static final Theme T = Theme.JOURNAL;
    private static final int W = 360, H = 210;
    private static final int TAB_W = 24, TAB_H = 18;
    private static final int ROW_H = 22;

    enum Tab {
        GUIDE("guide", "nest_home"), GOALS("goals", "nest_call"), SPECIES("species", "rapport"), PARTS("parts", "nest_evolve"),
        PROGRESS("progress", "pack"), LINEAGE("lineage", "ability_style"), NESTS("nests", "nest_food");

        final String key, glyph;

        Tab(String key, String glyph) { this.key = key; this.glyph = glyph; }
    }

    /** The tab and row the journal was last left on, so it reopens there. */
    private static Tab lastTab = Tab.GUIDE;
    private static final int[] lastRow = new int[Tab.values().length];

    private JournalPages.Snapshot snap;
    private Tab tab = lastTab;
    private int selected;
    private int scroll;
    /** Lines scrolled on the right page (guide pages can be longer than one page). */
    private int pageScroll;
    private int pageLines, pageFit;

    public JournalScreen(JournalPages.Snapshot snap) {
        super(Component.translatable("item.primordia.journal"));
        this.snap = snap;
        this.selected = lastRow[tab.ordinal()];
    }

    /** Opens the journal, or refreshes it in place if it is already open. */
    public static void open(JournalPages.Snapshot snap) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof JournalScreen s) s.snap = snap;
        else mc.setScreen(new JournalScreen(snap));
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        clampSelection();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        Tidepool.scrim(g, width, height);
    }

    // ---- layout ------------------------------------------------------------------------------------------------

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    /** Left page: the list. */
    private int listX() { return frame().x() + 12; }

    private int listY() { return frame().y() + 28; }

    private int listW() { return frame().w() * 2 / 5 - 18; }

    private int listBottom() { return frame().bottom() - 22; }

    private int spineX() { return frame().x() + frame().w() * 2 / 5; }

    /** Right page: the entry. */
    private int pageX() { return spineX() + 10; }

    private int pageW() { return frame().right() - 12 - pageX(); }

    private int visibleRows() { return Math.max(1, (listBottom() - listY()) / ROW_H); }

    private int tabX() { return frame().right() - 3; }

    private int tabY(Tab t) { return frame().y() + 14 + t.ordinal() * (TAB_H + 4); }

    // ---- rows ------------------------------------------------------------------------------------------------

    private record Row(String title, String sub, int subColour, boolean faded) {}

    private List<Row> rows() {
        List<Row> out = new ArrayList<>();
        switch (tab) {
            case GUIDE -> {
                for (JournalGuide.Page p : JournalGuide.PAGES) {
                    out.add(new Row(Tidepool.tr("journal.guide." + p.id() + ".title"), "", T.muted(), false));
                }
            }
            case SPECIES -> {
                for (JournalPages.SpeciesRow s : snap.species()) {
                    out.add(new Row(s.name(), s.bond().isEmpty() ? bandName(s.band()) : bondName(s.bond()), bandColour(s.band()), false));
                }
            }
            case PARTS -> {
                for (JournalPages.PartRow p : snap.parts()) {
                    out.add(new Row(partName(p.id()), p.found() ? Tidepool.tr("journal.parts.found") : Tidepool.tr("journal.parts.locked"),
                            p.found() ? GOOD_INK : T.muted(), !p.found()));
                }
            }
            case GOALS -> {
                // The full quest log behind the HUD tracker (as Skyrim's journal and WoW's quest log do).
                for (var goal : ClientState.hud.goals()) out.add(new Row(goal.text(), goalSub(goal, false), T.dna(), false));
                for (var goal : ClientState.hud.today()) {
                    boolean done = goal.have() >= goal.need();
                    out.add(new Row(goal.text(), goalSub(goal, true), done ? GOOD_INK : T.muted(), done));
                }
            }
            case LINEAGE -> {
                for (JournalPages.LineageRow r : snap.lineage()) out.add(new Row(r.mark(), r.stage(), T.dna(), false));
                if (!snap.lean().isEmpty()) out.add(new Row(Tidepool.tr("journal.lineage.now"), leanMark(), T.muted(), true));
            }
            case NESTS -> {
                for (JournalPages.NestRow n : snap.nests()) {
                    out.add(new Row(Tidepool.tr(n.home() ? "journal.nests.home" : "journal.nests.nest"), whereFromHere(n),
                            n.home() ? T.dna() : T.muted(), false));
                }
            }
            case PROGRESS -> {
                out.add(new Row(Tidepool.tr("journal.progress.stage"), Tidepool.tr("level_short", snap.progress().level()), T.dna(), false));
                out.add(new Row(Tidepool.tr("journal.progress.dna"), Tidepool.number(snap.progress().lifetimeDna()), T.dna(), false));
            }
        }
        return out;
    }

    private void clampSelection() {
        int n = rows().size();
        selected = n == 0 ? 0 : Math.max(0, Math.min(selected, n - 1));
        int vis = visibleRows();
        scroll = Math.max(0, Math.min(scroll, Math.max(0, n - vis)));
        if (selected < scroll) scroll = selected;
        if (selected >= scroll + vis) scroll = selected - vis + 1;
    }

    private void select(Tab t, int row) {
        lastRow[tab.ordinal()] = selected;
        tab = t;
        lastTab = t;
        selected = row;
        scroll = 0;
        pageScroll = 0;
        clampSelection();
        lastRow[tab.ordinal()] = selected;
    }

    // ---- input -----------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            for (Tab t : Tab.values()) {
                if (mx >= tabX() && mx < tabX() + TAB_W && my >= tabY(t) && my < tabY(t) + TAB_H) {
                    if (t != tab) select(t, lastRow[t.ordinal()]);
                    return true;
                }
            }
            if (mx >= listX() && mx < listX() + listW() && my >= listY() && my < listBottom()) {
                int i = scroll + (int) ((my - listY()) / ROW_H);
                if (i < rows().size()) {
                    if (i != selected) pageScroll = 0;
                    selected = i;
                    lastRow[tab.ordinal()] = i;
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (mx < spineX()) {
            scroll = Math.max(0, Math.min(scroll - (int) Math.signum(dy), Math.max(0, rows().size() - visibleRows())));
            return true;
        }
        if (tab == Tab.GUIDE) {
            pageScroll = Math.max(0, Math.min(pageScroll - (int) Math.signum(dy) * 2, Math.max(0, pageLines - pageFit)));
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        int n = rows().size();
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN && n > 0) { pageScroll = 0; selected = Math.min(n - 1, selected + 1); clampSelection(); lastRow[tab.ordinal()] = selected; return true; }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_UP && n > 0) { pageScroll = 0; selected = Math.max(0, selected - 1); clampSelection(); lastRow[tab.ordinal()] = selected; return true; }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_TAB) {
            Tab next = Tab.values()[(tab.ordinal() + ((mods & 1) != 0 ? Tab.values().length - 1 : 1)) % Tab.values().length];
            select(next, lastRow[next.ordinal()]);
            return true;
        }
        // Page Up / Page Down scroll a long entry (controllers: the right stick, see the Controlify bridge).
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_DOWN || key == org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_UP) {
            int step = key == org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_DOWN ? 2 : -2;
            pageScroll = Math.max(0, Math.min(pageScroll + step, Math.max(0, pageLines - pageFit)));
            return true;
        }
        if (PlayerFormClient.JOURNAL.matches(key, scan)) { onClose(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    // ---- drawing ---------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        Tidepool.Rect f = frame();
        // Tabs first, so the book covers their inner ends.
        for (Tab t : Tab.values()) {
            T.tab(g, tabX() - 4, tabY(t), TAB_W + 4, TAB_H, t == tab);
            Tidepool.glyph(g, t.glyph, tabX() + 4, tabY(t) + 1);
        }
        T.panel(g, f);
        g.fill(spineX(), f.y() + 8, spineX() + 1, f.bottom() - 8, T.rule());

        List<Row> rows = rows();
        T.heading(g, font, Tidepool.tr("journal." + tab.key + ".list"), listX(), f.y() + 12, listW());
        drawList(g, rows);
        String footer = switch (tab) {
            case GUIDE -> Tidepool.tr("journal.guide.footer", ClientJournal.keyName("journal"));
            case SPECIES -> Tidepool.tr("journal.species.footer", snap.species().size());
            case PARTS -> Tidepool.tr("journal.parts.footer", snap.progress().partsFound(), snap.progress().partsTotal());
            case PROGRESS -> Tidepool.tr("journal.progress.footer", snap.progress().stage());
            case GOALS -> Tidepool.tr("journal.goals.footer");
            case LINEAGE -> Tidepool.tr("journal.lineage.footer", snap.lineage().size());
            case NESTS -> Tidepool.tr("journal.nests.footer", snap.nests().size());
        };
        g.drawString(font, Tidepool.fit(font, footer, listW()), listX(), f.bottom() - 16, T.muted(), false);

        switch (tab) {
            case GUIDE -> drawGuide(g);
            case SPECIES -> drawSpecies(g);
            case PARTS -> drawPart(g);
            case PROGRESS -> drawProgress(g);
            case GOALS -> drawGoal(g);
            case LINEAGE -> drawLineage(g);
            case NESTS -> drawNest(g);
        }

        // Tab tooltips last.
        for (Tab t : Tab.values()) {
            if (mx >= tabX() && mx < tabX() + TAB_W && my >= tabY(t) && my < tabY(t) + TAB_H) {
                T.tooltip(g, font, List.of(Tidepool.tr("journal." + t.key + ".tab")), mx, my, width, height);
            }
        }
    }

    private void drawList(GuiGraphics g, List<Row> rows) {
        if (rows.isEmpty()) {
            drawWrapped(g, Tidepool.tr("journal." + tab.key + ".empty"), listX(), listY() + 2, listW(), T.muted());
            return;
        }
        int y = listY();
        for (int i = scroll; i < rows.size() && i < scroll + visibleRows(); i++) {
            Row r = rows.get(i);
            if (i == selected) T.cardSelected(g, listX() - 4, y - 1, listW() + 6, ROW_H - 1);
            int x = listX();
            if (r.faded()) {
                Tidepool.icon(g, "lock", x, y + 2);
                x += 11;
            }
            g.drawString(font, Tidepool.fit(font, r.title(), listW() - (x - listX())), x, y + 2, r.faded() ? T.muted() : T.cardText(), false);
            if (!r.sub().isEmpty()) g.drawString(font, Tidepool.fit(font, r.sub(), listW()), listX(), y + 11, r.subColour(), false);
            y += ROW_H;
        }
        if (rows.size() > visibleRows()) {
            // A thin scroll thumb along the spine.
            int track = listBottom() - listY();
            int thumb = Math.max(8, track * visibleRows() / rows.size());
            int top = listY() + (track - thumb) * scroll / Math.max(1, rows.size() - visibleRows());
            g.fill(spineX() - 3, top, spineX() - 1, top + thumb, T.rule());
        }
    }

    /** The right page's title line, with optional right-aligned text. */
    private int pageTitle(GuiGraphics g, String title, String right) {
        int y = frame().y() + 12;
        T.heading(g, font, Tidepool.fit(font, title, pageW() - font.width(right) - 8), pageX(), y, pageW());
        if (!right.isEmpty()) Tidepool.right(g, font, right, pageX() + pageW(), y + 2, T.muted(), false);
        return y + 16;
    }

    private int drawWrapped(GuiGraphics g, String text, int x, int y, int w, int colour) {
        for (FormattedCharSequence line : font.split(FormattedText.of(text), w)) {
            g.drawString(font, line, x, y, colour, false);
            y += 10;
        }
        return y;
    }

    /** A label on the left and a value on the right, like "Hunted ... 3 times". */
    private int fact(GuiGraphics g, String label, String value, int y, int valueColour) {
        g.drawString(font, label, pageX(), y, T.muted(), false);
        Tidepool.right(g, font, value, pageX() + pageW(), y, valueColour, false);
        return y + 11;
    }

    private void drawGuide(GuiGraphics g) {
        if (JournalGuide.PAGES.isEmpty()) return;
        JournalGuide.Page p = JournalGuide.PAGES.get(Math.min(selected, JournalGuide.PAGES.size() - 1));
        int top = pageTitle(g, Tidepool.tr("journal.guide." + p.id() + ".title"), "");
        // Paragraphs as wrapped lines, with a half-blank line (null) between them.
        List<FormattedCharSequence> lines = new ArrayList<>();
        for (int i = 0; i < p.paragraphs().size(); i++) {
            String key = "primordia.ui.journal.guide." + p.id() + "." + i;
            String text = net.minecraft.client.resources.language.I18n.exists(key)
                    ? net.minecraft.client.resources.language.I18n.get(key) : p.paragraphs().get(i);
            if (i > 0) lines.add(null);
            lines.addAll(font.split(FormattedText.of(ClientJournal.guideText(text)), pageW()));
        }
        int bottom = frame().bottom() - 14;
        pageLines = lines.size();
        pageFit = Math.max(1, (bottom - top) / 10);
        pageScroll = Math.max(0, Math.min(pageScroll, Math.max(0, pageLines - pageFit)));
        int y = top;
        for (int i = pageScroll; i < lines.size() && i < pageScroll + pageFit; i++) {
            if (lines.get(i) != null) g.drawString(font, lines.get(i), pageX(), y, T.text(), false);
            y += 10;
        }
        if (pageScroll + pageFit < pageLines) Tidepool.right(g, font, Tidepool.tr("journal.more"), pageX() + pageW(), bottom + 1, T.muted(), false);
    }

    private void drawSpecies(GuiGraphics g) {
        if (snap.species().isEmpty()) {
            pageTitle(g, Tidepool.tr("journal.species.none_title"), "");
            drawWrapped(g, Tidepool.tr("journal.species.none"), pageX(), frame().y() + 30, pageW(), T.text());
            return;
        }
        JournalPages.SpeciesRow s = snap.species().get(selected);
        int y = pageTitle(g, s.name(), s.bond().isEmpty() ? "" : bondName(s.bond()));
        g.drawString(font, Tidepool.tr("journal.species.standing"), pageX(), y, T.muted(), false);
        Tidepool.right(g, font, (s.reputation() > 0 ? "+" : "") + s.reputation(), pageX() + pageW(), y, bandColour(s.band()), false);
        y += 11;
        T.bar(g, pageX(), y, pageW(), (s.reputation() - Reputation.MIN) / (double) (Reputation.MAX - Reputation.MIN), bandColour(s.band()));
        y += 9;
        g.drawString(font, bandName(s.band()), pageX(), y, bandColour(s.band()), false);
        y += 11;
        drawWrapped(g, Tidepool.tr("journal.species.band." + s.band().name().toLowerCase(java.util.Locale.ROOT)), pageX(), y, pageW(), T.muted());
        y += 24;
        g.fill(pageX(), y, pageX() + pageW(), y + 1, T.rule());
        y += 5;
        y = fact(g, Tidepool.tr("journal.species.befriended"), times(s.befriended()), y, T.text());
        y = fact(g, Tidepool.tr("journal.species.hunted"), times(s.hunted()), y, T.text());
        fact(g, Tidepool.tr("journal.species.first_met"),
                s.firstMetDay() < 0 ? Tidepool.tr("journal.species.long_ago") : Tidepool.tr("journal.species.day", s.firstMetDay() + 1), y, T.text());
    }

    private void drawPart(GuiGraphics g) {
        if (snap.parts().isEmpty()) {
            pageTitle(g, Tidepool.tr("journal.parts.list"), "");
            return;
        }
        JournalPages.PartRow p = snap.parts().get(selected);
        int y = pageTitle(g, partName(p.id()), slotName(p.slot()));
        if (p.found()) {
            Tidepool.gem(g, "dna", pageX(), y + 1);
            g.drawString(font, Tidepool.tr("journal.parts.found"), pageX() + 10, y, GOOD_INK, false);
            y += 13;
            y = drawWrapped(g, p.note(), pageX(), y, pageW(), T.text()) + 6;
            drawWrapped(g, Tidepool.tr("journal.parts.use"), pageX(), y, pageW(), T.muted());
        } else {
            Tidepool.icon(g, "lock", pageX(), y);
            g.drawString(font, Tidepool.tr("journal.parts.locked"), pageX() + 11, y, T.muted(), false);
            y += 13;
            g.drawString(font, Tidepool.tr("journal.parts.where"), pageX(), y, T.head(), false);
            y += 11;
            drawWrapped(g, p.note(), pageX(), y, pageW(), T.text());
        }
    }

    private static String goalSub(dev.primordia.neoforge.network.HudStatePayload.Goal goal, boolean instinct) {
        String kind = Tidepool.tr(instinct ? "journal.goals.today" : "journal.goals.goal");
        return goal.need() > 0 ? kind + " · " + Math.min(goal.have(), goal.need()) + "/" + goal.need() : kind;
    }

    /** Right page for a goal or instinct: its full text, wrapped, and its progress. */
    private void drawGoal(GuiGraphics g) {
        var goals = new ArrayList<dev.primordia.neoforge.network.HudStatePayload.Goal>(ClientState.hud.goals());
        int nGoals = goals.size();
        goals.addAll(ClientState.hud.today());
        if (goals.isEmpty()) {
            g.drawString(font, Tidepool.tr("journal.goals.none"), pageX(), frame().y() + 16, T.muted(), false);
            return;
        }
        var goal = goals.get(Math.min(selected, goals.size() - 1));
        boolean instinct = selected >= nGoals;
        int y = pageTitle(g, Tidepool.tr(instinct ? "journal.goals.today" : "journal.goals.goal"), "");
        for (FormattedCharSequence line : font.split(FormattedText.of(goal.text()), pageW())) {
            g.drawString(font, line, pageX(), y, T.text(), false);
            y += 10;
        }
        if (goal.need() > 0) {
            y += 4;
            T.bar(g, pageX(), y, pageW() - 40, Math.min(1, goal.have() / (double) goal.need()), instinct ? GOOD_INK : T.dna());
            Tidepool.right(g, font, Math.min(goal.have(), goal.need()) + " / " + goal.need(), pageX() + pageW(), y - 2, T.text(), false);
            y += 14;
        }
        g.drawString(font, Tidepool.tr(instinct ? "journal.goals.today_hint" : "journal.goals.goal_hint"), pageX(), y + 4, T.muted(), false);
    }

    /** The mark the current stage leans toward ("Grazer" from "Grazer: 40 plants, 3 meat"). */
    private String leanMark() {
        int colon = snap.lean().indexOf(':');
        return colon < 0 ? snap.lean() : snap.lean().substring(0, colon);
    }

    /** One finished stage: its mark, the body at that moment, what earned it and what it did next. */
    private void drawLineage(GuiGraphics g) {
        List<JournalPages.LineageRow> rows = snap.lineage();
        if (selected >= rows.size()) { // the "Now" row, or an empty page
            int y = pageTitle(g, Tidepool.tr("journal.lineage.now_title"), "");
            if (snap.lean().isEmpty()) {
                drawWrapped(g, Tidepool.tr("journal.lineage.none"), pageX(), y, pageW(), T.text());
                return;
            }
            y = drawWrapped(g, Tidepool.tr("journal.lineage.leaning", snap.lean()), pageX(), y, pageW(), T.text()) + 4;
            drawWrapped(g, Tidepool.tr("journal.lineage.how"), pageX(), y, pageW(), T.muted());
            return;
        }
        JournalPages.LineageRow r = rows.get(selected);
        int y = pageTitle(g, r.mark(), r.stage());
        int boxH = 64;
        if (r.body().isPresent()) {
            dev.primordia.neoforge.client.ui.CreaturePortrait.draw(g, r.body().get(), pageX(), y, pageX() + pageW(), y + boxH,
                    dev.primordia.neoforge.client.ui.CreaturePortrait.FRONT, 12, true,
                    new dev.primordia.core.look.FaceInput(0, 0, r.body().get().name().hashCode(), false, false));
            y += boxH + 4;
        }
        y = fact(g, Tidepool.tr("journal.lineage.earned"), Tidepool.fit(font, r.detail(), pageW() - 60), y, T.text());
        y = fact(g, Tidepool.tr("journal.lineage.day"), String.valueOf(r.day() + 1), y, T.text());
        y = fact(g, Tidepool.tr("journal.lineage.generation"), String.valueOf(r.generation()), y, T.text());
        y += 3;
        g.fill(pageX(), y, pageX() + pageW(), y + 1, T.rule());
        y += 5;
        drawWrapped(g, Tidepool.tr("journal.lineage.effect", r.effect()), pageX(), y, pageW(), T.muted());
    }

    /** "120 blocks north-east" on this level, or the dimension's name if it's elsewhere. */
    private String whereFromHere(JournalPages.NestRow n) {
        var p = Minecraft.getInstance().player;
        if (p == null) return "";
        if (!p.level().dimension().location().toString().equals(n.dimension())) return dimensionName(n.dimension());
        int d = n.distanceFrom(p.getX(), p.getZ());
        if (d < 4) return Tidepool.tr("journal.nests.here");
        return Tidepool.tr("journal.nests.away", Tidepool.number(d), Tidepool.tr("journal.nests.dir." + n.directionFrom(p.getX(), p.getZ())));
    }

    private static String dimensionName(String id) {
        return switch (id) {
            case "minecraft:overworld" -> Tidepool.tr("journal.nests.overworld");
            case "minecraft:the_nether" -> Tidepool.tr("journal.nests.nether");
            case "minecraft:the_end" -> Tidepool.tr("journal.nests.end");
            default -> id.substring(id.indexOf(':') + 1).replace('_', ' ');
        };
    }

    /** One of your Nests: where it is, which way and how far, its food store and who waits or lives there. */
    private void drawNest(GuiGraphics g) {
        List<JournalPages.NestRow> rows = snap.nests();
        if (selected >= rows.size()) return;
        JournalPages.NestRow n = rows.get(selected);
        int y = pageTitle(g, Tidepool.tr(n.home() ? "journal.nests.home" : "journal.nests.nest"), dimensionName(n.dimension()));
        y = fact(g, Tidepool.tr("journal.nests.at"), n.x() + ", " + n.y() + ", " + n.z(), y, T.text());
        y = fact(g, Tidepool.tr("journal.nests.from_here"), whereFromHere(n), y, T.text());
        y = fact(g, Tidepool.tr("journal.nests.food"), n.food() + " / " + n.foodCapacity(), y, T.text());
        T.bar(g, pageX(), y, pageW(), n.foodCapacity() <= 0 ? 0 : n.food() / (double) n.foodCapacity(), GOOD_INK);
        y += 8;
        y = fact(g, Tidepool.tr("journal.nests.waiting"), n.waiting() + " / " + n.waitCapacity(), y, T.text());
        y = fact(g, Tidepool.tr("journal.nests.living"), n.residents().size() + " / " + n.residentCapacity(), y, T.text());
        if (!n.residents().isEmpty()) {
            y = drawWrapped(g, String.join(", ", n.residents()), pageX(), y, pageW(), T.dna()) + 2;
        }
        y += 3;
        g.fill(pageX(), y, pageX() + pageW(), y + 1, T.rule());
        y += 5;
        drawWrapped(g, Tidepool.tr(n.home() ? "journal.nests.home_note" : "journal.nests.note"), pageX(), y, pageW(), T.muted());
    }

    private void drawProgress(GuiGraphics g) {
        JournalPages.StageProgress p = snap.progress();
        int y = pageTitle(g, Tidepool.tr("journal.progress.title", p.stage()), Tidepool.tr("journal.progress.level", p.level(), p.maxLevel()));
        Tidepool.levelBadge(g, font, pageX(), y, p.level(), p.progress());
        int tx = pageX() + 30;
        String next = p.atTop() ? Tidepool.tr("journal.progress.top")
                : Tidepool.tr("journal.progress.next", Tidepool.number(p.nextLevelDna() - p.lifetimeDna()), p.level() + 1);
        g.drawString(font, Tidepool.fit(font, next, pageW() - 30), tx, y + 2, T.text(), false);
        T.bar(g, tx, y + 13, pageW() - 30, p.progress(), T.dna());
        y += 30;
        y = fact(g, Tidepool.tr("journal.progress.pack"), String.valueOf(p.packSlots()), y, T.text());
        y = fact(g, Tidepool.tr("journal.progress.species"), String.valueOf(p.speciesMet()), y, T.text());
        y = fact(g, Tidepool.tr("journal.progress.befriended_hunted", p.befriended(), p.hunted()), "", y, T.text());
        y = fact(g, Tidepool.tr("journal.progress.parts"), p.partsFound() + " / " + p.partsTotal(), y, T.text());
        y += 3;
        g.fill(pageX(), y, pageX() + pageW(), y + 1, T.rule());
        y += 5;
        g.drawString(font, Tidepool.tr("journal.progress.sources"), pageX(), y, T.head(), false);
        y += 11;
        if (snap.dna().isEmpty()) {
            g.drawString(font, Tidepool.tr("journal.progress.no_dna"), pageX(), y, T.muted(), false);
            return;
        }
        int labelW = 74, numW = 30;
        for (JournalPages.DnaRow r : snap.dna()) {
            if (y > frame().bottom() - 18) break;
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.dna." + r.source().id()), labelW), pageX(), y, T.text(), false);
            T.bar(g, pageX() + labelW + 4, y + 1, pageW() - labelW - numW - 8, r.share(), T.dna());
            Tidepool.right(g, font, Tidepool.number(r.dna()), pageX() + pageW(), y, T.dna(), false);
            y += 10;
        }
    }

    // ---- text and colours ------------------------------------------------------------------------------------

    /** Darker greens and reds that read on the journal's cream pages. */
    private static final int GOOD_INK = 0xFF3E7D3A, WARY_INK = 0xFFA0701A, BAD_INK = 0xFFA4301E;

    static int bandColour(Reputation.Band b) {
        return switch (b) {
            case ALLIED, FRIENDLY -> GOOD_INK;
            case WARY -> WARY_INK;
            case HOSTILE -> BAD_INK;
            case NEUTRAL -> T.muted();
        };
    }

    static String bandName(Reputation.Band b) {
        return Tidepool.tr("journal.band." + b.name().toLowerCase(java.util.Locale.ROOT));
    }

    static String bondName(String bond) {
        return Tidepool.tr("journal.bond." + bond.toLowerCase(java.util.Locale.ROOT));
    }

    static String times(int n) {
        return n == 0 ? Tidepool.tr("journal.never") : n == 1 ? Tidepool.tr("journal.once") : Tidepool.tr("journal.times", n);
    }

    static String slotName(String slot) {
        String key = "primordia.ui.journal.parts.slot." + slot.replace(':', '.');
        if (net.minecraft.client.resources.language.I18n.exists(key)) return net.minecraft.client.resources.language.I18n.get(key);
        String s = slot.contains(":") ? slot.substring(slot.indexOf(':') + 1) : slot;
        s = s.replace('_', ' ');
        return s.isEmpty() ? slot : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** "part.primordia.mouth_crusher" from the lang file when present, else "Mouth crusher". */
    static String partName(String id) {
        String key = "part." + id.replace(':', '.');
        if (net.minecraft.client.resources.language.I18n.exists(key)) return net.minecraft.client.resources.language.I18n.get(key);
        return dev.primordia.neoforge.progress.Progression.prettyPart(id);
    }
}
