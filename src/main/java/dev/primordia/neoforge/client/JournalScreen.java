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
 * The creature journal: an open book with labelled ribbon tabs along its top edge. The You page is a full spread
 * (your creature, the next goal with a compass, and the road out of the current stage, Creature or Tribe); the
 * other tabs keep a list on the left page and the chosen entry on the right. Opened by the Creature Journal item or
 * the J key; the server sends the pages ({@link JournalPages.Snapshot}) each time.
 */
public class JournalScreen extends Screen {
    private static final Theme T = Theme.JOURNAL;
    private static final int W = 400, H = 214;
    /** Room above the book for the ribbon tabs. */
    private static final int TAB_ROOM = 14, TAB_H = 18;
    private static final int ROW_H = 22;

    enum Tab {
        YOU("you", "nest_home"), SPECIES("species", "rapport"), GUIDE("guide", "ability_style"), PARTS("parts", "nest_evolve"),
        LINEAGE("lineage", "pack"), NESTS("nests", "nest_food");

        final String key, glyph;

        Tab(String key, String glyph) { this.key = key; this.glyph = glyph; }
    }

    /** The tab and row the journal was last left on, so it reopens there. */
    private static Tab lastTab = Tab.YOU;
    private static final int[] lastRow = new int[Tab.values().length];

    private JournalPages.Snapshot snap;
    private Tab tab = lastTab;
    private int selected;
    private int scroll;
    /** Lines scrolled on the right page (guide pages can be longer than one page). */
    private int pageScroll;
    private int pageLines, pageFit;
    /** How far the You page's portrait has been turned by dragging; it also turns slowly on its own. */
    private float portraitDrag;
    private boolean draggingPortrait;
    /** Hit boxes drawn this frame: "Show me how" on the goal card, and the Status link. */
    private Tidepool.Rect howButton, statusLink, portraitBox;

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
        Tidepool.Rect r = Tidepool.frame(width, height - TAB_ROOM, W, H);
        return new Tidepool.Rect(r.x(), r.y() + TAB_ROOM, r.w(), r.h());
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

    /** A tab's ribbon above the book's top edge; the chosen one stands 2 pixels taller. */
    private Tidepool.Rect tabRect(Tab t) {
        int x = frame().x() + 14;
        for (Tab o : Tab.values()) {
            int w = font.width(Tidepool.tr("journal." + o.key + ".tab")) + 26;
            if (o == t) return new Tidepool.Rect(x, frame().y() - TAB_ROOM, w, TAB_H);
            x += w + 2;
        }
        throw new IllegalStateException();
    }

    // ---- rows ------------------------------------------------------------------------------------------------

    private record Row(String title, String sub, int subColour, boolean faded) {}

    private List<Row> rows() {
        List<Row> out = new ArrayList<>();
        switch (tab) {
            case YOU -> { } // a full spread, no list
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
                if (tabRect(t).contains(mx, my)) {
                    if (t != tab) select(t, lastRow[t.ordinal()]);
                    return true;
                }
            }
            if (tab == Tab.YOU) {
                if (howButton != null && howButton.contains(mx, my) && !snap.goal().lesson().isEmpty()) {
                    showLesson(snap.goal().lesson());
                    return true;
                }
                if (statusLink != null && statusLink.contains(mx, my) && ClientForms.self().isPresent()) {
                    Minecraft.getInstance().setScreen(new StatusScreen());
                    return true;
                }
                if (portraitBox != null && portraitBox.contains(mx, my)) {
                    draggingPortrait = true;
                    return true;
                }
                return super.mouseClicked(mx, my, button);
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
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (draggingPortrait) {
            portraitDrag += (float) dx * 2.5f;
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        draggingPortrait = false;
        return super.mouseReleased(mx, my, button);
    }

    /** Opens the How-to page with this id ("social"), from the goal card's "Show me how". */
    void showLesson(String id) {
        for (int i = 0; i < JournalGuide.PAGES.size(); i++) {
            if (JournalGuide.PAGES.get(i).id().equals(id)) {
                select(Tab.GUIDE, i);
                return;
            }
        }
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (tab == Tab.YOU) return super.mouseScrolled(mx, my, dx, dy);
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
        // Ribbon tabs first, so the book covers their lower ends; the chosen one stands taller.
        for (Tab t : Tab.values()) {
            Tidepool.Rect r = tabRect(t);
            int drop = t == tab ? 0 : 2;
            T.tab(g, r.x(), r.y() + drop, r.w(), r.h(), t == tab);
            Tidepool.glyph(g, t.glyph, r.x() + 3, r.y() + drop);
            g.drawString(font, Tidepool.tr("journal." + t.key + ".tab"), r.x() + 21, r.y() + drop + 5, t == tab ? T.cardText() : T.muted(), false);
        }
        T.panel(g, f);
        if (tab == Tab.YOU) {
            drawYou(g, mx, my);
            return;
        }
        g.fill(spineX(), f.y() + 8, spineX() + 1, f.bottom() - 8, T.rule());

        List<Row> rows = rows();
        T.heading(g, font, Tidepool.tr("journal." + tab.key + ".list"), listX(), f.y() + 12, listW());
        drawList(g, rows);
        String footer = switch (tab) {
            case GUIDE -> Tidepool.tr("journal.guide.footer", ClientJournal.keyName("journal"));
            case SPECIES -> Tidepool.tr("journal.species.footer", snap.species().size());
            case PARTS -> Tidepool.tr("journal.parts.footer", snap.progress().partsFound(), snap.progress().partsTotal());
            case YOU -> "";
            case LINEAGE -> Tidepool.tr("journal.lineage.footer", snap.lineage().size());
            case NESTS -> Tidepool.tr("journal.nests.footer", snap.nests().size());
        };
        g.drawString(font, Tidepool.fit(font, footer, listW()), listX(), f.bottom() - 16, T.muted(), false);

        switch (tab) {
            case GUIDE -> drawGuide(g);
            case SPECIES -> drawSpecies(g);
            case PARTS -> drawPart(g);
            case LINEAGE -> drawLineage(g);
            case NESTS -> drawNest(g);
            case YOU -> { }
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
        y = fact(g, Tidepool.tr("journal.species.first_met"),
                s.firstMetDay() < 0 ? Tidepool.tr("journal.species.long_ago") : Tidepool.tr("journal.species.day", s.firstMetDay() + 1), y, T.text());
        // The study ladder (0.18): five firsts per species, each paying DNA once. Rows are 10 px so the page fits.
        y += 2;
        g.fill(pageX(), y, pageX() + pageW(), y + 1, T.rule());
        y += 4;
        int studied = dev.primordia.core.progress.StudyLadder.count(s.study());
        g.drawString(font, Tidepool.tr("journal.species.study", studied, dev.primordia.core.progress.StudyLadder.RUNGS), pageX(), y, T.muted(), false);
        if (studied < dev.primordia.core.progress.StudyLadder.RUNGS)
            Tidepool.right(g, font, Tidepool.tr("journal.species.study.complete", dev.primordia.core.progress.StudyLadder.COMPLETE_DNA),
                    pageX() + pageW(), y, T.muted(), false);
        y += 11;
        for (dev.primordia.core.progress.StudyLadder.Rung r : dev.primordia.core.progress.StudyLadder.Rung.values()) {
            boolean done = dev.primordia.core.progress.StudyLadder.has(s.study(), r);
            int dna = r == dev.primordia.core.progress.StudyLadder.Rung.BOND ? dev.primordia.core.progress.CreatureGoals.BOND_DNA : r.dna;
            g.drawString(font, (done ? "\u2714 " : "\u25CB ") + Tidepool.tr("journal.species.study." + r.name().toLowerCase(java.util.Locale.ROOT)),
                    pageX(), y, done ? GOOD_INK : T.text(), false);
            Tidepool.right(g, font, done ? Tidepool.tr("journal.species.study.done") : Tidepool.tr("journal.species.study.dna", dna),
                    pageX() + pageW(), y, done ? GOOD_INK : T.muted(), false);
            y += 10;
        }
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

    /** The mark the current stage leans toward ("Grazer" from "Grazer: 40 plants, 3 meat"). */
    private String leanMark() {
        int colon = snap.lean().indexOf(':');
        return colon < 0 ? snap.lean() : snap.lean().substring(0, colon);
    }

    /** One finished stage: its mark, the body at that moment, what earned it and what it did next. */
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

    // ---- the You page ------------------------------------------------------------------------------------------

    private static final String[] STAT_ICON = {"health", "speed", "attack", "armour", "senses", "jump"};

    /**
     * The You page, a full spread. Left: your creature (drag to turn), name, diet and stage, six stat chips, the parts
     * you wear and a link to the Status card. Right: the next goal with a compass that turns with you, the road out of
     * the current stage (Creature or Tribe) with its steps, and today's instincts.
     */
    private void drawYou(GuiGraphics g, int mx, int my) {
        Tidepool.Rect f = frame();
        int spine = f.x() + f.w() * 2 / 5 + 4;
        g.fill(spine, f.y() + 8, spine + 1, f.bottom() - 8, T.rule());
        howButton = null;
        statusLink = null;
        portraitBox = null;
        List<String> tip = drawSelf(g, f.x() + 12, f.y() + 10, spine - 10 - (f.x() + 12), mx, my);
        List<String> tip2 = drawNext(g, spine + 10, f.y() + 10, f.right() - 12 - (spine + 10), f.bottom() - 10, mx, my);
        if (tip2 != null) tip = tip2;
        if (tip != null) T.tooltip(g, font, tip, mx, my, width, height);
    }

    /** Left page: you. Returns a tooltip for what the mouse is over, or null. */
    private List<String> drawSelf(GuiGraphics g, int x, int y, int w, int mx, int my) {
        var form = ClientForms.self().orElse(null);
        if (form == null) {
            T.heading(g, font, Tidepool.tr("journal.you.list"), x, y + 2, w);
            drawWrapped(g, Tidepool.tr("journal.you.unhatched"), x, y + 18, w, T.text());
            return null;
        }
        var genome = form.genome;
        var profile = dev.primordia.core.part.StatCalculator.profile(genome, dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
        var diet = dev.primordia.core.progress.Diet.of(genome, dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
        List<String> tip = null;

        int ph = 80;
        portraitBox = new Tidepool.Rect(x, y, w, ph);
        T.card(g, x, y, w, ph);
        // A slow turn, like a specimen on a stand, plus however far you dragged it.
        float portraitYaw = dev.primordia.neoforge.client.ui.CreaturePortrait.FRONT + portraitDrag
                + (net.minecraft.Util.getMillis() % 40_000L) * 360f / 40_000f;
        double lookYaw = Math.max(-0.6, Math.min(0.6, (mx - (x + w / 2.0)) / 150.0));
        double lookPitch = Math.max(-0.3, Math.min(0.3, (my - (y + ph / 2.0)) / 200.0));
        dev.primordia.neoforge.client.ui.CreaturePortrait.draw(g, genome, x + 4, y + 4, x + w - 4, y + ph - 4, portraitYaw, 12, true,
                new dev.primordia.core.look.FaceInput(lookYaw, lookPitch, genome.name().hashCode(), false, false));
        g.drawString(font, Tidepool.tr("journal.you.drag"), x + 4, y + ph - 11, T.cardMuted(), false);
        y += ph + 5;

        T.heading(g, font, Tidepool.fit(font, genome.name(), w - 70), x, y, 0);
        Tidepool.right(g, font, Tidepool.tr("journal.you.generation", genome.generation()), x + w, y + 2, T.muted(), false);
        y += 13;
        String dietIcon = StatusScreen.dietIcon(diet);
        int tx = x;
        if (dietIcon != null) { Tidepool.icon(g, dietIcon, x, y - 1); tx += 11; }
        String stage = snap.road().isEmpty() ? snap.progress().stage() : stageTitle(snap.road().stage());
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("diet." + diet.id()) + "  ·  " + Tidepool.tr("journal.you.stage", stage), w - (tx - x)), tx, y, T.muted(), false);
        y += 12;

        var st = profile.stats();
        double speedPct = (st.speed() / 0.22 - 1) * 100;
        String[] shown = {
                String.format(java.util.Locale.ROOT, "%.0f", Math.max(8, Math.min(60, st.health()))),
                String.format(java.util.Locale.ROOT, "%+.0f%%", Math.max(-40, Math.min(60, speedPct))),
                String.format(java.util.Locale.ROOT, "%.1f", Math.max(1, st.attack())),
                String.format(java.util.Locale.ROOT, "%.0f", st.defence()),
                String.format(java.util.Locale.ROOT, "%.0f", st.perception()),
                String.format(java.util.Locale.ROOT, "%.2f", st.jump())};
        int cw = (w - 3) / 2;
        for (int i = 0; i < 6; i++) {
            int cx = x + (i % 2) * (cw + 3), cy = y + (i / 2) * 13;
            T.card(g, cx, cy, cw, 12);
            Tidepool.icon(g, STAT_ICON[i], cx + 2, cy + 1);
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("stat." + STAT_ICON[i]), cw - 36), cx + 13, cy + 2, T.cardMuted(), false);
            Tidepool.right(g, font, shown[i], cx + cw - 3, cy + 2, T.cardText(), false);
        }
        y += 3 * 13 + 2;

        // The parts you wear, as chips (each kind once), on as many as two rows.
        java.util.LinkedHashSet<String> parts = new java.util.LinkedHashSet<>();
        for (var pp : genome.parts()) parts.add(pp.partId());
        int px = x, rowsUsed = 1, hidden = 0;
        for (String id : parts) {
            String name = partName(id);
            int pw = font.width(name) + 8;
            if (px + pw > x + w) {
                if (rowsUsed == 2) { hidden++; continue; }
                rowsUsed++;
                px = x;
            }
            T.chip(g, font, px, y + (rowsUsed - 1) * 13, name, T.cardText());
            px += pw + 2;
        }
        if (parts.isEmpty()) g.drawString(font, Tidepool.tr("journal.you.no_parts"), x, y + 2, T.muted(), false);
        else if (hidden > 0) tip = hover(mx, my, x, y, w, 26) ? List.of(Tidepool.tr("journal.you.more_parts", hidden)) : null;
        y += rowsUsed * 13 + 2;

        String link = Tidepool.tr("journal.you.status", ClientJournal.keyName("status"));
        statusLink = new Tidepool.Rect(x, y, font.width(link), 10);
        boolean over = statusLink.contains(mx, my);
        g.drawString(font, link, x, y, over ? T.head() : LINK_INK, false);
        if (over) g.fill(x, y + 9, x + font.width(link), y + 10, T.head());
        return tip;
    }

    /** Right page: the next goal, the road out of this stage, today's instincts. Returns a tooltip or null. */
    private List<String> drawNext(GuiGraphics g, int x, int y, int w, int bottom, int mx, int my) {
        List<String> tip = null;
        T.heading(g, font, Tidepool.tr("journal.goal.title"), x, y + 2, w);
        y += 16;
        var goals = ClientState.hud.goals();
        if (goals.isEmpty()) {
            y = drawWrapped(g, Tidepool.tr("journal.goal.none"), x, y, w, T.muted()) + 4;
        } else {
            var goal = goals.get(0);
            JournalPages.GoalPlace place = snap.goal();
            int ch = 54;
            T.cardSelected(g, x, y, w, ch);
            int tx = x + 6;
            if (place.known()) {
                drawCompass(g, x + 22, y + ch / 2, place);
                tx = x + 44;
            }
            int tw = x + w - 6 - tx, ty = y + 4;
            for (FormattedCharSequence line : font.split(FormattedText.of(goal.text()), tw)) {
                if (ty > y + 24) break;
                g.drawString(font, line, tx, ty, T.cardText(), false);
                ty += 10;
            }
            if (place.known()) {
                g.drawString(font, Tidepool.fit(font, placeLine(place), tw), tx, ty, T.cardMuted(), false);
                ty += 10;
            }
            if (goal.need() > 0) {
                T.bar(g, tx, ty + 2, tw - 30, Math.min(1, goal.have() / (double) goal.need()), T.dna());
                Tidepool.right(g, font, Math.min(goal.have(), goal.need()) + "/" + goal.need(), tx + tw, ty, T.cardText(), false);
            }
            if (!place.lesson().isEmpty()) {
                String how = Tidepool.tr("journal.goal.how");
                int bw = font.width(how) + 10;
                howButton = new Tidepool.Rect(x + w - 4 - bw, y + ch - 16, bw, 13);
                boolean over = howButton.contains(mx, my);
                T.button(g, howButton.x(), howButton.y(), bw, 13, over ? 1 : 0, false);
                g.drawString(font, how, howButton.x() + 5, howButton.y() + 3, T.buttonText(false, true), false);
            }
            y += ch + 3;
            // Later goals on the tracker, one line each (the old Goals tab's list).
            for (int i = 1; i < goals.size() && i < 3; i++) {
                var later = goals.get(i);
                String line = later.need() > 0 ? later.text() + "  " + Math.min(later.have(), later.need()) + "/" + later.need() : later.text();
                g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.goal.then", line), w), x, y, T.muted(), false);
                y += 10;
            }
            y += 3;
        }

        // The road out of this stage.
        JournalPages.StageRoad road = snap.road();
        if (road.isEmpty()) {
            if (!snap.progress().stage().isEmpty()) {
                T.heading(g, font, Tidepool.tr("journal.you.stage", snap.progress().stage()), x, y, w);
                y += 14;
            }
        } else {
            T.heading(g, font, Tidepool.tr("journal.road.title", stageTitle(road.next())), x, y, w);
            y += 14;
            if ("creature".equals(road.stage())) {
                int top = y;
                y = drawLevelRoad(g, x, y, w);
                if (hover(mx, my, x, top, w, y - top)) tip = dnaTip();
            } else if (!road.tribe().isEmpty()) {
                g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.road.tribe_line", road.tribe(), road.members()), w), x, y, T.text(), false);
                y += 12;
            }
            if (road.ready()) {
                Tidepool.gem(g, "dna", x + 1, y + 1);
                g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.road.ready." + road.next()), w - 11), x + 11, y, GOOD_INK, false);
                y += 11;
            }
            for (JournalPages.RoadStep step : road.steps()) {
                Tidepool.gem(g, step.done() ? "dna" : "sand", x + 1, y + 1);
                String text = Tidepool.tr("journal.road." + step.key(), step.need());
                g.drawString(font, Tidepool.fit(font, text, w - 40), x + 11, y, step.done() ? T.muted() : T.text(), false);
                Tidepool.right(g, font, step.have() + "/" + step.need(), x + w, y, step.done() ? GOOD_INK : T.muted(), false);
                y += 11;
            }
            y += 3;
        }

        // Today's instincts, as many as fit.
        var today = ClientState.hud.today();
        if (!today.isEmpty() && y + 22 <= bottom) {
            g.drawString(font, Tidepool.tr("journal.today"), x, y, T.head(), false);
            y += 11;
            for (var inst : today) {
                if (y + 10 > bottom) break;
                boolean done = inst.have() >= inst.need();
                Tidepool.gem(g, done ? "dna" : "sand", x + 1, y + 1);
                g.drawString(font, Tidepool.fit(font, inst.text(), w - 40), x + 11, y, done ? T.muted() : T.text(), false);
                if (inst.need() > 0) Tidepool.right(g, font, Math.min(inst.have(), inst.need()) + "/" + inst.need(), x + w, y, T.muted(), false);
                y += 11;
            }
        }
        return tip;
    }

    /** The Creature stage's five evolution levels as nodes on a line, with the DNA to the next one. */
    private int drawLevelRoad(GuiGraphics g, int x, int y, int w) {
        JournalPages.StageProgress p = snap.progress();
        int n = Math.max(2, p.maxLevel());
        int x0 = x + 6, x1 = x + w - 6, cy = y + 4;
        g.fill(x0, cy, x1, cy + 2, T.trough());
        double reached = Math.min(n - 1, p.level() - 1 + (p.atTop() ? 0 : p.progress()));
        g.fill(x0, cy, x0 + (int) Math.round((x1 - x0) * reached / (n - 1)), cy + 2, T.dna());
        for (int i = 0; i < n; i++) {
            int nx = x0 + (x1 - x0) * i / (n - 1);
            boolean got = i < p.level();
            g.fill(nx - 4, cy - 3, nx + 5, cy + 5, 0xFF5A3A22);
            g.fill(nx - 3, cy - 2, nx + 4, cy + 4, got ? T.dna() : T.troughFill());
            String num = String.valueOf(i + 1);
            g.drawString(font, num, nx - font.width(num) / 2 + 1, cy - 2, got ? 0xFFF2E8D0 : T.muted(), false);
        }
        y += 12;
        String line = p.atTop() ? Tidepool.tr("journal.road.top", p.level(), p.maxLevel())
                : Tidepool.tr("journal.road.next_level", p.level(), p.maxLevel(), Tidepool.number(p.nextLevelDna() - p.lifetimeDna()), p.level() + 1);
        line = Tidepool.fit(font, line, w);
        g.drawString(font, line, x + (w - font.width(line)) / 2, y, T.text(), false);
        return y + 13;
    }

    /** The old Progress page's DNA breakdown, as a tooltip on the level road. */
    private List<String> dnaTip() {
        List<String> out = new ArrayList<>();
        out.add(Tidepool.tr("journal.progress.sources"));
        if (snap.dna().isEmpty()) out.add(Tidepool.tr("journal.progress.no_dna"));
        for (JournalPages.DnaRow r : snap.dna())
            out.add(Tidepool.tr("journal.dna." + r.source().id()) + ": " + Tidepool.number(r.dna()) + " (" + Math.round(r.share() * 100) + "%)");
        out.add(Tidepool.tr("journal.progress.dna") + ": " + Tidepool.number(snap.progress().lifetimeDna()));
        return out;
    }

    /** "the Reed skitter, 84 blocks north-east", from where you stand now. */
    private String placeLine(JournalPages.GoalPlace place) {
        var player = Minecraft.getInstance().player;
        if (player == null) return place.what();
        double dx = place.x() + 0.5 - player.getX(), dz = place.z() + 0.5 - player.getZ();
        int dist = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
        if (dist < 4) return Tidepool.tr("journal.goal.here", place.what());
        return Tidepool.tr("journal.goal.where", place.what(), dist, Tidepool.tr("journal.dir." + JournalPages.GoalPlace.heading(dx, dz).replace('-', '_')));
    }

    /**
     * A small compass: a ring with N at the top of the card, and a needle that points where the goal lies relative to
     * the way you face (straight up means straight ahead), so it turns as you turn, like the Goal Scent.
     */
    private void drawCompass(GuiGraphics g, int cx, int cy, JournalPages.GoalPlace place) {
        int r = 15;
        for (int a = 0; a < 360; a += 8) {
            double rad = Math.toRadians(a);
            int px = cx + (int) Math.round(Math.sin(rad) * r), py = cy - (int) Math.round(Math.cos(rad) * r);
            g.fill(px, py, px + 1, py + 1, T.rule());
        }
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        double dx = place.x() + 0.5 - player.getX(), dz = place.z() + 0.5 - player.getZ();
        // Minecraft yaw: 0 faces south (+z), 90 faces west (-x); the target's yaw the same way.
        double targetYaw = Math.toDegrees(Math.atan2(-dx, dz));
        double rel = Math.toRadians(targetYaw - player.getYRot());
        double sx = Math.sin(rel), sy = -Math.cos(rel);
        for (double t = -r * 0.55; t <= r - 2; t += 0.5) {
            int px = cx + (int) Math.round(sx * t), py = cy + (int) Math.round(sy * t);
            g.fill(px, py, px + 2, py + 2, t < 0 ? T.muted() : BAD_INK);
        }
        // A wider head near the tip.
        for (double side = -2.5; side <= 2.5; side += 0.5) {
            double t = r - 6;
            int px = cx + (int) Math.round(sx * t - sy * side), py = cy + (int) Math.round(sy * t + sx * side);
            g.fill(px, py, px + 2, py + 2, BAD_INK);
        }
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, T.text());
    }

    private static boolean hover(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    /** "Tribe" for "tribe", from the stage list. */
    private static String stageTitle(String id) {
        return dev.primordia.core.stage.Stage.byId(id).map(dev.primordia.core.stage.Stage::title).orElse(id);
    }

    // ---- text and colours ------------------------------------------------------------------------------------

    /** Darker greens and reds that read on the journal's cream pages. */
    private static final int GOOD_INK = 0xFF3E7D3A, WARY_INK = 0xFFA0701A, BAD_INK = 0xFFA4301E, LINK_INK = 0xFF2D5F9A;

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
