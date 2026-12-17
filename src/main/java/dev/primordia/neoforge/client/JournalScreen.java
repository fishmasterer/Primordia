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
        YOU("you", "nest_home"), PACK("pack", "order_rally"), SPECIES("species", "rapport"), GUIDE("guide", "ability_style"), PARTS("parts", "nest_evolve"),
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

    /** Entries per list row: the species catalogue is a grid of tiles, the other lists one entry per row. */
    private int cols() { return grid() ? GRID_COLS : 1; }

    private int unitH() { return grid() ? TILE + 2 : ROW_H; }

    /** The species catalogue and the parts are grids of tiles. */
    private boolean grid() { return tab == Tab.SPECIES || tab == Tab.PARTS; }

    /** How many entries fit on the left page at once. */
    private int visibleRows() { return Math.max(1, (listBottom() - listY()) / unitH()) * cols(); }

    private static final int GRID_COLS = 4, TILE = 34;

    /** A tab's ribbon above the book's top edge; the chosen one stands 2 pixels taller. */
    private Tidepool.Rect tabRect(Tab t) {
        int x = frame().x() + 14;
        for (Tab o : Tab.values()) {
            int w = font.width(Tidepool.tr("journal." + o.key + ".tab")) + 24;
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
                for (JournalPages.CatalogueEntry e : catalogue()) out.add(new Row(e.name(), e.biome(), T.muted(), e.known() != JournalPages.Known.MET));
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
            case PACK -> {
                for (JournalPages.CompanionRow c : snap.companions()) {
                    String sub = c.downed() ? Tidepool.tr("journal.pack.downed")
                            : !c.inPack() ? Tidepool.tr("journal.pack.order.nest") : Tidepool.tr("journal.pack.tier." + c.tier().id());
                    out.add(new Row(c.name(), sub, c.downed() ? BAD_INK : c.inPack() ? T.dna() : T.muted(), !c.loaded()));
                }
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
        int vis = visibleRows(), c = cols();
        scroll = clampScroll(scroll);
        if (selected < scroll) scroll = selected / c * c;
        if (selected >= scroll + vis) scroll = (selected / c + 1) * c - vis;
        scroll = clampScroll(scroll);
    }

    /** A first-visible entry that is a whole grid row and doesn't scroll past the end. */
    private int clampScroll(int s) {
        int n = rows().size(), c = cols();
        int lastRowStart = Math.max(0, ((n + c - 1) / c) * c - visibleRows());
        return Math.max(0, Math.min(s / c * c, lastRowStart));
    }

    private void select(Tab t, int row) {
        if (t != tab && minecraft != null) minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                dev.primordia.neoforge.sound.PrimordiaSounds.PAGE_TURN.get(), 1f, 0.6f));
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
            if (tab == Tab.GUIDE) {
                if (readButton != null && readButton.contains(mx, my)) { reading = !reading; pageScroll = 0; return true; }
                var sc = dev.primordia.core.journal.JournalScenes.forPage(scenePage);
                if (!reading && sc.isPresent()) {
                    int n = sc.get().steps().size();
                    if (replayButton != null && replayButton.contains(mx, my)) { goToStep(0, false); sceneAuto = true; scenePrevStep = -1; return true; }
                    if (prevButton != null && prevButton.contains(mx, my)) { goToStep(Math.max(0, sceneStep - 1), true); return true; }
                    if (nextButton != null && nextButton.contains(mx, my)) { goToStep(Math.min(n - 1, sceneStep + 1), true); return true; }
                }
            }
            if (tab == Tab.SPECIES && trackButton != null && trackButton.contains(mx, my)) {
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.network.TrackSpeciesPayload(trackSpecies));
                Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                        net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
                return true;
            }
            if (mx >= listX() && mx < listX() + listW() && my >= listY() && my < listBottom()) {
                int col = grid() ? Math.min(GRID_COLS - 1, (int) ((mx - listX()) / (TILE + 2))) : 0;
                int i = scroll + (int) ((my - listY()) / unitH()) * cols() + col;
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
            scroll = clampScroll(scroll - (int) Math.signum(dy) * cols());
            return true;
        }
        if (tab == Tab.GUIDE) {
            pageScroll = Math.max(0, Math.min(pageScroll - (int) Math.signum(dy) * 2, Math.max(0, pageLines - pageFit)));
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    private void moveTo(int i) {
        pageScroll = 0;
        selected = i;
        clampSelection();
        lastRow[tab.ordinal()] = selected;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        int n = rows().size();
        int across = cols();
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN && n > 0) { moveTo(Math.min(n - 1, selected + across)); return true; }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_UP && n > 0) { moveTo(Math.max(0, selected - across)); return true; }
        if (across > 1 && key == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT && n > 0) { moveTo(Math.min(n - 1, selected + 1)); return true; }
        if (across > 1 && key == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT && n > 0) { moveTo(Math.max(0, selected - 1)); return true; }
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
        mouseX = mx;
        mouseY = my;
        tileTip = null;
        trackTip = null;
        studyTip = null;
        trackButton = null;
        readButton = replayButton = prevButton = nextButton = null;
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
            case SPECIES -> Tidepool.tr("journal.species.footer", knownCount(), catalogue().size());
            case PARTS -> Tidepool.tr("journal.parts.footer", snap.progress().partsFound(), snap.progress().partsTotal());
            case YOU -> "";
            case LINEAGE -> Tidepool.tr("journal.lineage.footer", snap.lineage().size());
            case NESTS -> Tidepool.tr("journal.nests.footer", snap.nests().size());
            case PACK -> Tidepool.tr("journal.pack.footer", snap.companions().size());
        };
        g.drawString(font, Tidepool.fit(font, footer, listW()), listX(), f.bottom() - 16, T.muted(), false);

        switch (tab) {
            case GUIDE -> drawGuide(g);
            case SPECIES -> drawSpecies(g);
            case PARTS -> drawPart(g);
            case LINEAGE -> drawLineage(g);
            case NESTS -> drawNest(g);
            case PACK -> drawCompanion(g);
            case YOU -> { }
        }
        if ((tab == Tab.SPECIES || tab == Tab.PARTS) && tileTip != null) T.tooltip(g, font, List.of(tileTip), mx, my, width, height);
        if (tab == Tab.SPECIES && trackTip != null) T.tooltip(g, font, List.of(trackTip), mx, my, width, height);
        if (tab == Tab.SPECIES && studyTip != null) T.tooltip(g, font, studyTip, mx, my, width, height);
    }

    private void drawList(GuiGraphics g, List<Row> rows) {
        if (tab == Tab.SPECIES && !rows.isEmpty()) {
            drawGrid(g);
            return;
        }
        if (tab == Tab.PARTS && !rows.isEmpty()) {
            drawPartGrid(g);
            return;
        }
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
        var scene = dev.primordia.core.journal.JournalScenes.forPage(p.id());
        // The Read / Watch switch in the title row (pages without a scene are text only).
        readButton = null;
        String right = "";
        if (scene.isPresent()) {
            String label = Tidepool.tr(reading ? "journal.scene.watch" : "journal.scene.read");
            int bw = font.width(label) + 10;
            readButton = new Tidepool.Rect(pageX() + pageW() - bw, frame().y() + 10, bw, 13);
            T.button(g, readButton.x(), readButton.y(), bw, 13, readButton.contains(mouseX, mouseY) ? 1 : 0, false);
            g.drawString(font, label, readButton.x() + 5, readButton.y() + 3, T.buttonText(false, true), false);
        }
        if (scene.isPresent() && !reading) {
            int top = pageTitle(g, Tidepool.fit(font, Tidepool.tr("journal.guide." + p.id() + ".title"), pageW() - (readButton == null ? 0 : readButton.w() + 6)), right);
            drawScene(g, scene.get(), top);
            return;
        }
        int top = pageTitle(g, Tidepool.fit(font, Tidepool.tr("journal.guide." + p.id() + ".title"), pageW() - (readButton == null ? 0 : readButton.w() + 6)), right);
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

    // ---- How-to scenes ---------------------------------------------------------------------------------------

    /** Whether the How-to page shows its paragraphs instead of its scene (remembered while the journal is open). */
    private static boolean reading;
    private Tidepool.Rect readButton, replayButton, prevButton, nextButton;
    /** The scene's page, the step shown, and when that step started (ms). */
    private String scenePage = "";
    private int sceneStep, scenePrevStep = -1;
    private long stepStart;
    /** Steps advance on their own every few seconds until the player steps by hand. */
    private boolean sceneAuto = true;
    private static final long STEP_MS = 3600, SLIDE_MS = 600;

    private void goToStep(int step, boolean byHand) {
        scenePrevStep = sceneStep;
        sceneStep = step;
        stepStart = net.minecraft.Util.getMillis();
        if (byHand) sceneAuto = false;
    }

    /**
     * Plays a scene on the right page: a card with a strip of ground, the step's creatures and items in their spots
     * (an actor that moved since the last step slides over), floating glyphs, keys and bars, then the caption, the
     * step dots and Replay, back and next.
     */
    private void drawScene(GuiGraphics g, dev.primordia.core.journal.JournalScenes.Scene scene, int top) {
        long now = net.minecraft.Util.getMillis();
        if (!scene.page().equals(scenePage)) {
            scenePage = scene.page();
            sceneStep = 0;
            scenePrevStep = -1;
            stepStart = now;
            sceneAuto = true;
        }
        int n = scene.steps().size();
        if (sceneAuto && now - stepStart > STEP_MS) goToStep((sceneStep + 1) % n, false);
        var step = scene.steps().get(Math.min(sceneStep, n - 1));
        var prev = scenePrevStep >= 0 && scenePrevStep < n ? scene.steps().get(scenePrevStep) : null;
        float t = Math.min(1f, (now - stepStart) / (float) SLIDE_MS);
        float ease = 1 - (1 - t) * (1 - t);

        int x = pageX(), w = pageW(), vh = 96;
        int vy = top;
        T.card(g, x, vy, w, vh);
        // Ground: a grass edge over earth, like a slice of the world.
        int gy = vy + vh - 18;
        g.fill(x + 3, gy, x + w - 3, gy + 3, 0xFF6FA34A);
        g.fill(x + 3, gy + 3, x + w - 3, vy + vh - 3, 0xFF8A5A3A);
        for (int i = 0; i < w - 6; i += 7) g.fill(x + 3 + i, gy + 3, x + 6 + i, gy + 4, 0xFF5E8E3E);

        var you = ClientForms.self().map(f -> f.genome).orElse(null);
        var wild = wildBody();
        int[] count = new int[dev.primordia.core.journal.JournalScenes.Kind.values().length];
        for (var prop : step.props()) {
            int[] at = spot(prop.spot(), x, w, gy);
            // An actor of this kind that stood elsewhere last step slides from there.
            if (prev != null && t < 1 && isActor(prop.kind())) {
                int k = count[prop.kind().ordinal()];
                var from = nthOfKind(prev, prop.kind(), k);
                if (from != null && from.spot() != prop.spot()) {
                    int[] a = spot(from.spot(), x, w, gy);
                    at = new int[]{Math.round(a[0] + (at[0] - a[0]) * ease), at[1]};
                }
            }
            count[prop.kind().ordinal()]++;
            int cx = at[0], base = at[1];
            float bob = (float) Math.sin(now / 300.0) * 1.5f;
            switch (prop.kind()) {
                case YOU, KIN, WILD -> {
                    var body = prop.kind() == dev.primordia.core.journal.JournalScenes.Kind.WILD ? wild : you;
                    if (body == null) break;
                    boolean facingLeft = prop.spot() == dev.primordia.core.journal.JournalScenes.Spot.RIGHT
                            || prop.kind() == dev.primordia.core.journal.JournalScenes.Kind.WILD && prop.spot() != dev.primordia.core.journal.JournalScenes.Spot.LEFT;
                    float yaw = facingLeft ? 150 : dev.primordia.neoforge.client.ui.CreaturePortrait.FRONT;
                    dev.primordia.neoforge.client.ui.CreaturePortrait.draw(g, body, cx - 30, base - 44, cx + 30, base + 6, yaw, 8, false,
                            new dev.primordia.core.look.FaceInput(0, 0, body.name().hashCode() + prop.kind().ordinal(), false, false));
                }
                case ITEM -> {
                    var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(prop.id()));
                    boolean above = isAbove(prop.spot());
                    int iy = above ? base - 8 + Math.round(bob) : base - 16;
                    g.pose().pushPose();
                    g.pose().translate(0, 0, 200);
                    g.renderItem(new net.minecraft.world.item.ItemStack(item), cx - 8, iy);
                    g.pose().popPose();
                }
                case GLYPH -> {
                    int size = prop.id().startsWith("icon_") ? 18 : prop.id().startsWith("gem_") ? 14 : 16;
                    g.pose().pushPose();
                    g.pose().translate(0, 0, 200);
                    g.blitSprite(Tidepool.sprite(prop.id()), cx - size / 2, base - size / 2 + Math.round(bob), size, size);
                    g.pose().popPose();
                }
                case KEY -> {
                    String k = ClientJournal.keyName(prop.id());
                    int kw = font.width(k) + 8;
                    g.pose().pushPose();
                    g.pose().translate(0, 0, 200);
                    g.fill(cx - kw / 2, base - 6, cx + kw / 2, base + 7, 0xFF5A3A22);
                    g.fill(cx - kw / 2 + 1, base - 6, cx + kw / 2 - 1, base + 6, 0xFFF2E8D0);
                    g.drawString(font, k, cx - font.width(k) / 2, base - 3, T.cardText(), false);
                    g.pose().popPose();
                }
                case BAR -> {
                    double fill;
                    try { fill = Double.parseDouble(prop.id()); } catch (NumberFormatException e) { fill = 1; }
                    g.pose().pushPose();
                    g.pose().translate(0, 0, 200);
                    Tidepool.glyph(g, "rapport", cx - 26, base - 8);
                    T.bar(g, cx - 9, base - 2, 34, fill * Math.min(1, (now - stepStart) / 1200.0), 0xFF4FA25E);
                    g.pose().popPose();
                }
            }
        }

        // Caption, pinned under the scene.
        int cy = vy + vh + 3;
        T.cardSelected(g, x, cy, w, 24);
        g.drawString(font, Tidepool.fit(font, sceneText(scene.page(), sceneStep, "caption", step.caption()), w - 10), x + 5, cy + 3, T.cardText(), false);
        g.drawString(font, Tidepool.fit(font, sceneText(scene.page(), sceneStep, "sub", step.sub()), w - 10), x + 5, cy + 13, T.cardMuted(), false);

        // Step dots, then Replay, back and next.
        int ty = cy + 29;
        for (int i = 0; i < n; i++) {
            int dx = x + 4 + i * 14;
            boolean on = i <= sceneStep;
            if (i < n - 1) g.fill(dx + 3, ty + 4, dx + 14, ty + 5, on && i < sceneStep ? T.dna() : T.troughFill());
            g.fill(dx - 1, ty + 1, dx + 6, ty + 8, 0xFF5A3A22);
            g.fill(dx, ty + 2, dx + 5, ty + 7, on ? T.dna() : T.troughFill());
        }
        int bx = x + w;
        nextButton = button(g, ">", bx -= 16, ty - 2, 16);
        prevButton = button(g, "<", bx -= 18, ty - 2, 16);
        String replay = Tidepool.tr("journal.scene.replay");
        replayButton = button(g, replay, bx -= font.width(replay) + 12, ty - 2, font.width(replay) + 10);
    }

    private Tidepool.Rect button(GuiGraphics g, String label, int x, int y, int w) {
        Tidepool.Rect r = new Tidepool.Rect(x, y, w, 13);
        T.button(g, x, y, w, 13, r.contains(mouseX, mouseY) ? 1 : 0, false);
        g.drawString(font, label, x + (w - font.width(label)) / 2, y + 3, T.buttonText(false, true), false);
        return r;
    }

    /** A scene line from the lang file ("primordia.ui.journal.scene.social.2.caption"), keys resolved. */
    private static String sceneText(String page, int step, String part, String fallback) {
        String key = "primordia.ui.journal.scene." + page + "." + step + "." + part;
        String text = net.minecraft.client.resources.language.I18n.exists(key) ? net.minecraft.client.resources.language.I18n.get(key) : fallback;
        return ClientJournal.guideText(text);
    }

    private static boolean isActor(dev.primordia.core.journal.JournalScenes.Kind k) {
        return k == dev.primordia.core.journal.JournalScenes.Kind.YOU || k == dev.primordia.core.journal.JournalScenes.Kind.WILD
                || k == dev.primordia.core.journal.JournalScenes.Kind.KIN;
    }

    private static boolean isAbove(dev.primordia.core.journal.JournalScenes.Spot s) {
        return s.name().startsWith("ABOVE");
    }

    private static dev.primordia.core.journal.JournalScenes.Prop nthOfKind(dev.primordia.core.journal.JournalScenes.Step step,
                                                                          dev.primordia.core.journal.JournalScenes.Kind kind, int n) {
        for (var p : step.props()) if (p.kind() == kind && n-- == 0) return p;
        return null;
    }

    /** The centre x and the baseline y of a spot: feet on the ground, or 46 pixels up for floating props. */
    private static int[] spot(dev.primordia.core.journal.JournalScenes.Spot s, int x, int w, int ground) {
        int cx = switch (s) {
            case LEFT, ABOVE_LEFT -> x + w / 5;
            case MID, ABOVE_MID -> x + w / 2;
            case RIGHT, ABOVE_RIGHT -> x + w * 4 / 5;
        };
        return new int[]{cx, isAbove(s) ? ground - 58 : ground + 2};
    }

    /** A wild creature for the scenes: the first species you met, or seen, else your own body. */
    private dev.primordia.core.genome.Genome wildBody() {
        for (var e : catalogue()) if (e.known() == JournalPages.Known.MET && e.body().isPresent()) return e.body().get();
        for (var e : catalogue()) if (e.body().isPresent()) return e.body().get();
        return ClientForms.self().map(f -> f.genome).orElse(null);
    }

    // ---- the species catalogue -------------------------------------------------------------------------------

    private List<JournalPages.CatalogueEntry> catalogue() {
        return snap.catalogue();
    }

    private int knownCount() {
        int n = 0;
        for (var e : catalogue()) if (e.known() != JournalPages.Known.UNKNOWN) n++;
        return n;
    }

    /** Hovered tile's biome, for a tooltip after the page is drawn. */
    private String tileTip, trackTip;
    private List<String> studyTip;
    /** The Track button on a met species' page, and the id it sends (empty to stop tracking). */
    private Tidepool.Rect trackButton;
    private String trackSpecies = "";

    /**
     * The left page as a grid of tiles, like a Pokédex: met species idle as live models with a standing dot, seen
     * ones are dark shapes, unknown ones are "?" (hover for the biome they live in).
     */
    private void drawGrid(GuiGraphics g) {
        var entries = catalogue();
        int mx = mouseX, my = mouseY;
        tileTip = null;
        for (int i = scroll; i < entries.size() && i < scroll + visibleRows(); i++) {
            var e = entries.get(i);
            int k = i - scroll;
            int x = listX() + (k % GRID_COLS) * (TILE + 2), y = listY() + (k / GRID_COLS) * (TILE + 2);
            if (i == selected) T.cardSelected(g, x, y, TILE, TILE);
            else T.card(g, x, y, TILE, TILE);
            switch (e.known()) {
                case MET -> {
                    e.body().ifPresent(b -> portrait(g, b, x + 2, y + 2, x + TILE - 2, y + TILE - 2, false));
                    snap.met(e.id()).ifPresent(r -> {
                        int c = r.bond().equals("DOMINATED") ? BAD_INK : bandColour(r.band());
                        g.fill(x + TILE - 7, y + 3, x + TILE - 3, y + 7, 0xFF2E2A3A);
                        g.fill(x + TILE - 6, y + 4, x + TILE - 4, y + 6, c);
                    });
                }
                case SEEN -> e.body().ifPresent(b -> portrait(g, b, x + 2, y + 2, x + TILE - 2, y + TILE - 2, true));
                case UNKNOWN -> g.drawString(font, "?", x + (TILE - font.width("?")) / 2, y + (TILE - 8) / 2, T.muted(), false);
            }
            if (mx >= x && mx < x + TILE && my >= y && my < y + TILE) {
                String what = e.known() == JournalPages.Known.UNKNOWN ? Tidepool.tr("journal.species.unknown") : e.name();
                tileTip = e.biome().isEmpty() ? what : what + "  ·  " + e.biome();
            }
        }
        if (entries.size() > visibleRows()) {
            int track = listBottom() - listY();
            int total = (entries.size() + GRID_COLS - 1) / GRID_COLS, vis = visibleRows() / GRID_COLS;
            int thumb = Math.max(8, track * vis / total);
            int top = listY() + (track - thumb) * (scroll / GRID_COLS) / Math.max(1, total - vis);
            g.fill(spineX() - 3, top, spineX() - 1, top + thumb, T.rule());
        }
    }

    private int mouseX, mouseY;

    /** A live model in a box; {@code shadow} draws it as a dark shape (seen but not met). */
    private void portrait(GuiGraphics g, dev.primordia.core.genome.Genome body, int x0, int y0, int x1, int y1, boolean shadow) {
        if (shadow) com.mojang.blaze3d.systems.RenderSystem.setShaderColor(0.16f, 0.13f, 0.11f, 1f);
        dev.primordia.neoforge.client.ui.CreaturePortrait.draw(g, body, x0, y0, x1, y1, dev.primordia.neoforge.client.ui.CreaturePortrait.FRONT,
                12, false, new dev.primordia.core.look.FaceInput(0, 0, body.name().hashCode(), false, false));
        if (shadow) com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
    }

    /**
     * The right page for the chosen species. Met: the model on a stand, diet, home, standing and counts, then field
     * notes that open up as you befriend more of them (Hunter's Journal style). Seen or unknown: what little you know
     * and how to learn more.
     */
    private void drawSpecies(GuiGraphics g) {
        var entries = catalogue();
        if (entries.isEmpty()) {
            pageTitle(g, Tidepool.tr("journal.species.none_title"), "");
            drawWrapped(g, Tidepool.tr("journal.species.none"), pageX(), frame().y() + 30, pageW(), T.text());
            return;
        }
        var e = entries.get(Math.min(selected, entries.size() - 1));
        int x = pageX(), w = pageW();
        if (e.known() == JournalPages.Known.UNKNOWN) {
            int y = pageTitle(g, Tidepool.tr("journal.species.unknown"), "");
            drawWrapped(g, Tidepool.tr("journal.species.unknown_text", e.biome()), x, y, w, T.text());
            return;
        }
        var met = snap.met(e.id());
        var body = e.body().orElse(null);
        if (met.isEmpty()) {
            int y = pageTitle(g, Tidepool.tr("journal.species.seen_title"), "");
            if (body != null) {
                T.card(g, x, y, 88, 66);
                portrait(g, body, x + 3, y + 3, x + 85, y + 63, true);
            }
            drawWrapped(g, Tidepool.tr(e.biome().isEmpty() ? "journal.species.seen_text_nowhere" : "journal.species.seen_text", e.biome()),
                    x + (body != null ? 94 : 0), y, w - (body != null ? 94 : 0), T.text());
            return;
        }
        JournalPages.SpeciesRow s = met.get();
        String bond = s.bond().isEmpty() ? bandName(s.band()) : bondName(s.bond());
        int bondColour = s.bond().equals("DOMINATED") ? BAD_INK : bandColour(s.band());
        // Track: the Goal Scent and the You page's compass lead to the nearest herd of this species.
        boolean tracking = snap.goal().tracking().equals(s.id());
        String trackLabel = Tidepool.tr(tracking ? "journal.species.untrack" : "journal.species.track");
        int tbw = font.width(trackLabel) + 10;
        int y = pageTitle(g, Tidepool.fit(font, s.name(), w - tbw - 6), "");
        trackButton = new Tidepool.Rect(x + w - tbw, frame().y() + 10, tbw, 13);
        boolean overTrack = trackButton.contains(mouseX, mouseY);
        T.button(g, trackButton.x(), trackButton.y(), tbw, 13, overTrack ? 1 : 0, !tracking);
        g.drawString(font, trackLabel, trackButton.x() + 5, trackButton.y() + 3, T.buttonText(!tracking, true), false);
        trackSpecies = tracking ? "" : s.id();
        if (overTrack) trackTip = Tidepool.tr(tracking ? "journal.species.untrack.tip" : "journal.species.track.tip");

        int ph = 66, pw = 88;
        T.card(g, x, y, pw, ph);
        if (body != null) {
            float yaw = dev.primordia.neoforge.client.ui.CreaturePortrait.FRONT + (net.minecraft.Util.getMillis() % 40_000L) * 360f / 40_000f;
            dev.primordia.neoforge.client.ui.CreaturePortrait.draw(g, body, x + 3, y + 3, x + pw - 3, y + ph - 3, yaw, 12, true,
                    new dev.primordia.core.look.FaceInput(0, 0, body.name().hashCode(), false, false));
        }
        int ix = x + pw + 6, iw = x + w - ix, iy = y;
        dev.primordia.core.progress.Diet diet = body == null ? null : dev.primordia.core.progress.Diet.of(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
        if (diet != null) {
            String icon = StatusScreen.dietIcon(diet);
            if (icon != null) Tidepool.icon(g, icon, ix, iy - 1);
            g.drawString(font, Tidepool.tr("diet." + diet.id()), ix + (icon != null ? 11 : 0), iy, T.text(), false);
            iy += 11;
        }
        if (!e.biome().isEmpty()) {
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.species.home", e.biome()), iw), ix, iy, T.muted(), false);
            iy += 11;
        }
        g.drawString(font, bond, ix, iy, bondColour, false);
        Tidepool.right(g, font, (s.reputation() > 0 ? "+" : "") + s.reputation(), x + w, iy, bondColour, false);
        iy += 10;
        T.bar(g, ix, iy, iw, (s.reputation() - Reputation.MIN) / (double) (Reputation.MAX - Reputation.MIN), bondColour);
        iy += 8;
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.species.counts", s.befriended(), s.hunted()), iw), ix, iy, T.text(), false);
        iy += 10;
        g.drawString(font, Tidepool.fit(font, s.firstMetDay() < 0 ? Tidepool.tr("journal.species.long_ago")
                : Tidepool.tr("journal.species.met_day", s.firstMetDay() + 1), iw), ix, iy, T.muted(), false);
        iy += 10;
        drawStudy(g, s.study(), ix, iy, iw);

        // Field notes: each tier opens as you befriend more of them.
        y = Math.max(y + ph + 5, iy + 13);
        T.heading(g, font, Tidepool.tr("journal.species.notes"), x, y, w);
        y += 14;
        int lx = x + 46, lw = w - 46;
        var taste = body == null ? null : dev.primordia.core.social.Taste.generate(
                body.id().getMostSignificantBits() ^ body.id().getLeastSignificantBits(),
                dev.primordia.core.social.SocialRules.powers(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE), diet);
        // Met: how to meet them well.
        y = noteTier(g, y, true, Tidepool.tr("journal.species.tier.met"), Tidepool.tr("journal.species.band." + s.band().name().toLowerCase(java.util.Locale.ROOT)), lx, lw);
        // One befriended: what it likes.
        boolean friend = s.befriended() >= 1;
        if (friend && taste != null) {
            tierLabel(g, y, true, Tidepool.tr("journal.species.tier.friend"));
            g.drawString(font, Tidepool.tr("journal.species.likes"), lx, y, T.text(), false);
            int gx = lx + font.width(Tidepool.tr("journal.species.likes")) + 3;
            for (var d : taste.likes()) {
                Tidepool.glyph(g, "display_" + d.name().toLowerCase(java.util.Locale.ROOT), gx, y - 4);
                gx += 17;
            }
            var food = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(taste.food()));
            g.renderItem(new net.minecraft.world.item.ItemStack(food), gx, y - 4);
            gx += 18;
            String dislike = Tidepool.tr("journal.species.dislikes", taste.dislike().displayName);
            if (gx + font.width(dislike) <= x + w) g.drawString(font, dislike, gx, y, T.muted(), false);
            y += 14;
        } else {
            y = noteTier(g, y, false, Tidepool.tr("journal.species.tier.friend"), Tidepool.tr("journal.species.learn_likes"), lx, lw);
        }
        // Allied: what it can teach you.
        int need = dev.primordia.core.progress.CreatureGoals.ALLY_AT;
        boolean allied = s.bond().equals("ALLIED");
        if (allied && body != null) {
            java.util.LinkedHashSet<String> parts = new java.util.LinkedHashSet<>();
            for (var pp : body.parts()) parts.add(partName(pp.partId()));
            noteTier(g, y, true, Tidepool.tr("journal.species.tier.ally"), Tidepool.tr("journal.species.parts", String.join(", ", parts)), lx, lw);
        } else if (s.bond().equals("DOMINATED")) {
            noteTier(g, y, true, Tidepool.tr("journal.species.tier.ally"), Tidepool.tr("journal.species.dominated"), lx, lw);
        } else {
            noteTier(g, y, false, Tidepool.tr("journal.species.tier.ally"),
                    Tidepool.tr("journal.species.learn_parts", Math.min(s.befriended(), need), need), lx, lw);
        }
    }

    /**
     * The study ladder (0.18) on one line: five firsts per species, each paying DNA once. A dot per rung, filled when
     * reached; hovering lists the rungs and what each still pays.
     */
    private void drawStudy(GuiGraphics g, int mask, int x, int y, int w) {
        int studied = dev.primordia.core.progress.StudyLadder.count(mask);
        String label = Tidepool.tr("journal.species.study", studied, dev.primordia.core.progress.StudyLadder.RUNGS);
        g.drawString(font, label, x, y, T.muted(), false);
        int dx = x + font.width(label) + 4;
        for (var r : dev.primordia.core.progress.StudyLadder.Rung.values()) {
            boolean done = dev.primordia.core.progress.StudyLadder.has(mask, r);
            g.fill(dx, y + 1, dx + 6, y + 7, done ? GOOD_INK : T.rule());
            if (!done) g.fill(dx + 1, y + 2, dx + 5, y + 6, T.trough());
            dx += 8;
        }
        if (mouseX < x || mouseX >= x + w || mouseY < y - 1 || mouseY >= y + 9) return;
        List<String> tip = new java.util.ArrayList<>();
        tip.add(label);
        for (var r : dev.primordia.core.progress.StudyLadder.Rung.values()) {
            boolean done = dev.primordia.core.progress.StudyLadder.has(mask, r);
            int dna = r == dev.primordia.core.progress.StudyLadder.Rung.BOND ? dev.primordia.core.progress.CreatureGoals.BOND_DNA : r.dna;
            tip.add((done ? "\u2714 " : "\u25CB ") + Tidepool.tr("journal.species.study." + r.name().toLowerCase(java.util.Locale.ROOT))
                    + "  " + (done ? Tidepool.tr("journal.species.study.done") : Tidepool.tr("journal.species.study.dna", dna)));
        }
        if (studied < dev.primordia.core.progress.StudyLadder.RUNGS)
            tip.add(Tidepool.tr("journal.species.study.complete", dev.primordia.core.progress.StudyLadder.COMPLETE_DNA));
        studyTip = tip;
    }

    private void tierLabel(GuiGraphics g, int y, boolean open, String label) {
        if (open) Tidepool.gem(g, "dna", pageX(), y + 1);
        else Tidepool.icon(g, "lock", pageX() - 1, y);
        g.drawString(font, Tidepool.fit(font, label, 34), pageX() + 10, y, open ? T.head() : T.muted(), false);
    }

    private int noteTier(GuiGraphics g, int y, boolean open, String label, String text, int lx, int lw) {
        tierLabel(g, y, open, label);
        int bottom = frame().bottom() - 10;
        for (FormattedCharSequence line : font.split(FormattedText.of(text), lw)) {
            if (y + 9 > bottom) break;
            g.drawString(font, line, lx, y, open ? T.text() : T.muted(), false);
            y += 10;
        }
        return y + 3;
    }

    // ---- parts ------------------------------------------------------------------------------------------------

    /** Your body wearing one part, for the part tiles: same-kind parts (another mouth) are taken off first. */
    private final java.util.Map<String, dev.primordia.core.genome.Genome> specimens = new java.util.HashMap<>();

    private dev.primordia.core.genome.Genome specimen(String partId) {
        var self = ClientForms.self().map(f -> f.genome).orElse(null);
        var def = dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(partId).orElse(null);
        if (self == null || def == null) return null;
        return specimens.computeIfAbsent(partId, id -> {
            var kind = def.slot().kind();
            List<dev.primordia.core.genome.PartPlacement> kept = new ArrayList<>();
            for (var pp : self.parts()) {
                var other = dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(pp.partId()).orElse(null);
                boolean single = kind == dev.primordia.core.part.PartSlot.Kind.MOUTH || kind == dev.primordia.core.part.PartSlot.Kind.EYES;
                if (other != null && single && other.slot().kind() == kind) continue;
                if (pp.partId().equals(id)) continue;
                kept.add(pp);
            }
            return dev.primordia.core.genome.GenomeEdits.addPart(self.withParts(kept), def);
        });
    }

    /** The parts as tiles: found ones on your body with a DNA gem, locked ones dark with a lock. */
    private void drawPartGrid(GuiGraphics g) {
        var parts = snap.parts();
        tileTip = null;
        for (int i = scroll; i < parts.size() && i < scroll + visibleRows(); i++) {
            var p = parts.get(i);
            int k = i - scroll;
            int x = listX() + (k % GRID_COLS) * (TILE + 2), y = listY() + (k / GRID_COLS) * (TILE + 2);
            if (i == selected) T.cardSelected(g, x, y, TILE, TILE);
            else T.card(g, x, y, TILE, TILE);
            var body = specimen(p.id());
            if (body != null) portrait(g, body, x + 2, y + 2, x + TILE - 2, y + TILE - 2, !p.found());
            if (p.found()) Tidepool.gem(g, "dna", x + TILE - 9, y + 2);
            else Tidepool.icon(g, "lock", x + 2, y + 2);
            if (mouseX >= x && mouseX < x + TILE && mouseY >= y && mouseY < y + TILE)
                tileTip = partName(p.id()) + "  ·  " + slotName(p.slot());
        }
        if (parts.size() > visibleRows()) {
            int track = listBottom() - listY();
            int total = (parts.size() + GRID_COLS - 1) / GRID_COLS, vis = visibleRows() / GRID_COLS;
            int thumb = Math.max(8, track * vis / total);
            int top = listY() + (track - thumb) * (scroll / GRID_COLS) / Math.max(1, total - vis);
            g.fill(spineX() - 3, top, spineX() - 1, top + thumb, T.rule());
        }
    }

    /** One part: your body wearing it (dark while locked), how it was found or where to look, and what it gives. */
    private void drawPart(GuiGraphics g) {
        if (snap.parts().isEmpty()) {
            pageTitle(g, Tidepool.tr("journal.parts.list"), "");
            return;
        }
        JournalPages.PartRow p = snap.parts().get(Math.min(selected, snap.parts().size() - 1));
        int x = pageX(), w = pageW();
        int y = pageTitle(g, partName(p.id()), slotName(p.slot()));
        int ph = 62;
        T.card(g, x, y, w, ph);
        var body = specimen(p.id());
        if (body != null) {
            if (!p.found()) com.mojang.blaze3d.systems.RenderSystem.setShaderColor(0.16f, 0.13f, 0.11f, 1f);
            float yaw = dev.primordia.neoforge.client.ui.CreaturePortrait.FRONT + (net.minecraft.Util.getMillis() % 40_000L) * 360f / 40_000f;
            dev.primordia.neoforge.client.ui.CreaturePortrait.draw(g, body, x + 3, y + 3, x + w - 3, y + ph - 3, yaw, 12, true,
                    new dev.primordia.core.look.FaceInput(0, 0, body.name().hashCode(), false, false));
            if (!p.found()) com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        }
        y += ph + 5;
        if (p.found()) {
            Tidepool.gem(g, "dna", x, y + 1);
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.parts.found") + "  ·  " + p.note(), w - 10), x + 10, y, GOOD_INK, false);
            y += 12;
        } else {
            Tidepool.icon(g, "lock", x, y);
            g.drawString(font, Tidepool.tr("journal.parts.locked"), x + 11, y, T.muted(), false);
            y += 12;
            g.drawString(font, Tidepool.tr("journal.parts.where"), x, y, T.head(), false);
            y += 10;
            y = drawWrapped(g, p.note(), x, y, w, T.text()) + 3;
        }
        var def = dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(p.id()).orElse(null);
        int bottom = frame().bottom() - 8;
        if (def != null) {
            // Stats as icon chips, as on the You page.
            int cx = x;
            String[] icons = {"health", "speed", "attack", "armour", "senses", "jump"};
            var st = def.stats();
            double[] v = {st.health(), st.speed() / 0.22 * 100, st.attack(), st.defence(), st.perception(), st.jump()};
            String[] fmt = {"%+.0f", "%+.0f%%", "%+.1f", "%+.0f", "%+.0f", "%+.2f"};
            boolean anyStat = false;
            for (int i = 0; i < icons.length; i++) {
                if (Math.abs(v[i]) < 1e-6) continue;
                String text = String.format(java.util.Locale.ROOT, fmt[i], v[i]);
                int cw = font.width(text) + 12;
                if (cx + cw > x + w) { cx = x; y += 11; }
                Tidepool.icon(g, icons[i], cx, y - 1);
                g.drawString(font, text, cx + 10, y, v[i] < 0 ? BAD_INK : GOOD_INK, false);
                cx += cw + 4;
                anyStat = true;
            }
            if (anyStat) y += 12;
            // Each ability with what it does, and the key it unlocks.
            List<String> abilities = new ArrayList<>(def.abilities());
            java.util.Collections.sort(abilities);
            for (String a : abilities) {
                if (y + 9 > bottom) break;
                var ab = dev.primordia.core.companion.Abilities.REGISTRY.get(a).orElse(null);
                String name = ab != null ? ab.name() : a.substring(a.indexOf(':') + 1).replace('_', ' ');
                String text = name + ": " + (ab != null ? ab.description() : "");
                for (var act : dev.primordia.core.companion.Abilities.active())
                    if (act.requires.equals(a) && act.key < ABILITY_KEY.length)
                        text += " " + Tidepool.tr("journal.parts.unlocks", act.displayName, ClientJournal.keyName(ABILITY_KEY[act.key]));
                y = drawClipped(g, text, x, y, w, T.text(), bottom) + 1;
            }
            if (def.diet() != dev.primordia.core.progress.Diet.NONE && y + 9 <= bottom)
                y = drawClipped(g, Tidepool.tr("journal.parts.diet." + def.diet().id()), x, y, w, T.text(), bottom) + 1;
            if (!def.display().isNone() && y + 9 <= bottom) {
                String d = def.display().type();
                d = d.substring(d.indexOf(':') + 1);
                y = drawClipped(g, Tidepool.tr("journal.parts.display", Tidepool.tr("journal.parts.display." + d), def.display().power()), x, y, w, T.text(), bottom) + 1;
            }
            if (y + 9 <= bottom) {
                g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.parts.cost", def.cost(), def.complexity()), w), x, y + 2, T.muted(), false);
                y += 13;
            }
        }
        if (p.found() && y + 9 <= bottom) {
            var you = ClientForms.self().map(f -> f.genome).orElse(null);
            boolean wearing = you != null && you.parts().stream().anyMatch(pp -> pp.partId().equals(p.id()));
            drawClipped(g, Tidepool.tr(wearing ? "journal.parts.wearing" : "journal.parts.use"), x, y, w, T.muted(), bottom);
        }
    }

    private static final String[] ABILITY_KEY = {"ability1", "ability2", "ability3", "ability4"};

    /** Wrapped text that stops at {@code bottom}. */
    private int drawClipped(GuiGraphics g, String text, int x, int y, int w, int colour, int bottom) {
        for (FormattedCharSequence line : font.split(FormattedText.of(text), w)) {
            if (y + 9 > bottom) break;
            g.drawString(font, line, x, y, colour, false);
            y += 10;
        }
        return y;
    }

    /** "Attack +1.0, Speed -5%. Bite. Diet: carnivore" from a part's numbers. */
    private static String gives(dev.primordia.core.part.PartDefinition def) {
        List<String> out = new ArrayList<>();
        var st = def.stats();
        if (st.health() != 0) out.add(Tidepool.tr("stat.health") + String.format(java.util.Locale.ROOT, " %+.0f", st.health()));
        if (st.speed() != 0) out.add(Tidepool.tr("stat.speed") + String.format(java.util.Locale.ROOT, " %+.0f%%", st.speed() / 0.22 * 100));
        if (st.attack() != 0) out.add(Tidepool.tr("stat.attack") + String.format(java.util.Locale.ROOT, " %+.1f", st.attack()));
        if (st.defence() != 0) out.add(Tidepool.tr("stat.armour") + String.format(java.util.Locale.ROOT, " %+.0f", st.defence()));
        if (st.perception() != 0) out.add(Tidepool.tr("stat.senses") + String.format(java.util.Locale.ROOT, " %+.0f", st.perception()));
        if (st.jump() != 0) out.add(Tidepool.tr("stat.jump") + String.format(java.util.Locale.ROOT, " %+.2f", st.jump()));
        String s = String.join(", ", out);
        if (!def.abilities().isEmpty()) {
            List<String> ab = new ArrayList<>();
            for (String a : def.abilities()) {
                String n = a.contains(":") ? a.substring(a.indexOf(':') + 1) : a;
                ab.add(n.replace('_', ' '));
            }
            s = s.isEmpty() ? String.join(", ", ab) : s + ". " + String.join(", ", ab);
        }
        if (def.diet() != dev.primordia.core.progress.Diet.NONE)
            s = (s.isEmpty() ? "" : s + ". ") + Tidepool.tr("diet." + def.diet().id());
        return s;
    }

    /** The mark the current stage leans toward ("Grazer" from "Grazer: 40 plants, 3 meat"). */
    private String leanMark() {
        int colon = snap.lean().indexOf(':');
        return colon < 0 ? snap.lean() : snap.lean().substring(0, colon);
    }

    /** One finished stage: its mark, the body at that moment, what earned it and what it did next. */
    /** "120 blocks north-east" on this level, or the dimension's name if it's elsewhere. */
    private String whereFromHere(JournalPages.NestRow n) {
        return whereFromHere(n.dimension(), n.x(), n.z());
    }

    private String whereFromHere(String dimension, int x, int z) {
        var p = Minecraft.getInstance().player;
        if (p == null) return "";
        if (!p.level().dimension().location().toString().equals(dimension)) return dimensionName(dimension);
        double dx = x + 0.5 - p.getX(), dz = z + 0.5 - p.getZ();
        int d = (int) Math.round(Math.hypot(dx, dz));
        if (d < 4) return Tidepool.tr("journal.nests.here");
        return Tidepool.tr("journal.nests.away", Tidepool.number(d), Tidepool.tr("journal.nests.dir." + JournalPages.direction(dx, dz)));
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


    /**
     * One companion: its live model, order and job, health, where it is, then its bond (tier, what the next tier needs,
     * what the bond gives now), any care request, its favourite food and its abilities.
     */
    private void drawCompanion(GuiGraphics g) {
        List<JournalPages.CompanionRow> rows = snap.companions();
        if (selected >= rows.size()) return;
        JournalPages.CompanionRow c = rows.get(selected);
        var body = c.body().orElse(null);
        int x = pageX(), w = pageW();
        int y = pageTitle(g, c.name(), body == null ? "" : Tidepool.fit(font, body.name(), w / 2));
        int ph = 66, pw = 88;
        T.card(g, x, y, pw, ph);
        if (body != null) {
            float yaw = dev.primordia.neoforge.client.ui.CreaturePortrait.FRONT + (net.minecraft.Util.getMillis() % 40_000L) * 360f / 40_000f;
            dev.primordia.neoforge.client.ui.CreaturePortrait.draw(g, body, x + 3, y + 3, x + pw - 3, y + ph - 3, yaw, 12, true,
                    new dev.primordia.core.look.FaceInput(0, 0, c.id().hashCode(), c.downed(), false));
        }
        int ix = x + pw + 6, iw = x + w - ix, iy = y;
        // Order and job.
        String orderIcon = switch (c.order()) { case "follow", "hunt", "stay" -> "order_" + c.order(); default -> "food"; };
        Tidepool.icon(g, orderIcon, ix, iy - 1);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.pack.order." + c.order()), iw - 11), ix + 11, iy, T.text(), false);
        iy += 11;
        if (!c.job().equals("idle")) {
            Tidepool.icon(g, "role_" + c.job(), ix, iy - 1);
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.pack.job." + c.job()), iw - 11), ix + 11, iy, T.text(), false);
            iy += 11;
        }
        // Health, or that it is too far away to know.
        if (c.downed()) {
            Tidepool.icon(g, "downed", ix, iy - 1);
            g.drawString(font, Tidepool.tr("journal.pack.downed"), ix + 11, iy, BAD_INK, false);
            iy += 11;
        } else if (c.loaded() && c.maxHealth() > 0) {
            Tidepool.icon(g, "health", ix, iy - 1);
            g.drawString(font, Tidepool.number(Math.round(c.health())) + " / " + Tidepool.number(Math.round(c.maxHealth())), ix + 11, iy, T.text(), false);
            iy += 10;
            T.bar(g, ix, iy, iw, c.health() / c.maxHealth(), c.health() < c.maxHealth() / 3 ? BAD_INK : GOOD_INK);
            iy += 8;
        } else {
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.pack.far"), iw), ix, iy, T.muted(), false);
            iy += 11;
        }
        g.drawString(font, Tidepool.fit(font, whereFromHere(c.dimension(), c.x(), c.z()), iw), ix, iy, T.muted(), false);

        // Bond.
        y += ph + 5;
        var tier = c.tier();
        T.heading(g, font, Tidepool.tr("journal.pack.bond"), x, y, w);
        y += 14;
        g.drawString(font, Tidepool.tr("journal.pack.tier." + tier.id()), x, y, T.dna(), false);
        Tidepool.right(g, font, c.bond() + " / " + dev.primordia.core.companion.Bond.MAX, x + w, y, T.muted(), false);
        y += 10;
        T.bar(g, x, y, w, c.bond() / (double) dev.primordia.core.companion.Bond.MAX, T.dna());
        y += 8;
        int pct = (int) Math.round(dev.primordia.core.companion.Bond.MAX_STAT_BONUS * 100 * c.bond() / dev.primordia.core.companion.Bond.MAX);
        int hold = (int) Math.round(dev.primordia.core.companion.Bond.HOLD_ON_CHANCE[tier.ordinal()] * 100);
        String gives = hold > 0 ? Tidepool.tr("journal.pack.gives_hold", pct, hold) : Tidepool.tr("journal.pack.gives", pct);
        if (tier.ordinal() + 1 < dev.primordia.core.companion.Bond.Tier.values().length) {
            var next = dev.primordia.core.companion.Bond.Tier.values()[tier.ordinal() + 1];
            gives += " " + Tidepool.tr("journal.pack.next", Tidepool.tr("journal.pack.tier." + next.id()), next.from - c.bond());
        }
        y = drawWrapped(g, gives, x, y, w, T.text()) + 2;
        // Care request.
        String favName = c.favourite().isEmpty() ? "" : net.minecraft.core.registries.BuiltInRegistries.ITEM
                .get(net.minecraft.resources.ResourceLocation.parse(c.favourite())).getDescription().getString();
        if (!c.want().isEmpty()) {
            String want = Tidepool.tr("journal.pack.want." + c.want(), favName);
            if (c.wantSecs() > 0) want += " " + Tidepool.tr("journal.pack.want_left", (c.wantSecs() + 59) / 60);
            y = drawWrapped(g, want, x, y, w, WARY_INK);
        } else {
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.pack.no_want"), w), x, y, T.muted(), false);
            y += 10;
        }
        // Favourite food and abilities.
        if (!c.favourite().isEmpty()) {
            g.renderItem(new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM
                    .get(net.minecraft.resources.ResourceLocation.parse(c.favourite()))), x, y - 2);
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.pack.favourite", favName), w - 20), x + 20, y + 3, T.text(), false);
            y += 16;
        }
        if (body != null) {
            List<String> names = new ArrayList<>();
            for (String a : dev.primordia.core.part.StatCalculator.profile(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE).abilities())
                names.add(dev.primordia.core.companion.Abilities.REGISTRY.get(a).map(dev.primordia.core.companion.AbilityDef::name)
                        .orElse(a.substring(a.indexOf(':') + 1).replace('_', ' ')));
            java.util.Collections.sort(names);
            String text = names.isEmpty() ? Tidepool.tr("journal.pack.no_abilities") : Tidepool.tr("journal.pack.abilities", String.join(", ", names));
            for (FormattedCharSequence line : font.split(FormattedText.of(text), w)) {
                if (y + 9 > frame().bottom() - 8) break;
                g.drawString(font, line, x, y, T.muted(), false);
                y += 10;
            }
        }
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
        int tier = dev.primordia.core.part.PartTiers.tierOf(id);
        if (tier > 1) return dev.primordia.neoforge.client.ui.Tidepool.tr("part.tier." + tier, partName(dev.primordia.core.part.PartTiers.baseOf(id)));
        String key = "part." + id.replace(':', '.');
        if (net.minecraft.client.resources.language.I18n.exists(key)) return net.minecraft.client.resources.language.I18n.get(key);
        return dev.primordia.neoforge.progress.Progression.prettyPart(id);
    }
}
