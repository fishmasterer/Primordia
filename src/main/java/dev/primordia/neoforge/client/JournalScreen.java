package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.Badges;
import dev.primordia.core.journal.JournalGuide;
import dev.primordia.core.journal.JournalPages;
import dev.primordia.core.social.Reputation;
import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The creature journal: an open book with six labelled ribbon tabs along its top edge (You, Pack, Species, Parts,
 * Guide, Lineage). Its skin follows the player's stage: basalt and water in the Tide Pool, leather for a creature,
 * laced hide for a tribe and dressed stone for a town; inside a textured cover it lays two flat leaves so text never
 * sits on a busy texture. The left leaf is a list or grid and the right leaf the chosen entry; the You tab is one
 * spread. An entry that needs more room has a second page, turned with the arrows at the foot of the right leaf, so
 * nothing is cut off at the page edge. Opened by the Creature Journal item or the J key; the server sends the pages
 * ({@link JournalPages.Snapshot}) each time.
 */
public class JournalScreen extends Screen {
    private static final int W = 400, H = 214;
    /** Room above the book for the ribbon tabs. */
    private static final int TAB_ROOM = 14, TAB_H = 18;
    private static final int ROW_H = 22;
    /** The bottom of the right leaf kept for the page arrows. */
    private static final int PAGER_H = 22;

    public enum Tab {
        YOU("you", "nest_home"), HOME("home", "team"), PACK("pack", "order_rally"), SPECIES("species", "rapport"), PARTS("parts", "nest_evolve"),
        GUIDE("guide", "ability_style"), LINEAGE("lineage", "pack"), PLANETS("planets", "display_glow"), RELICS("relics", "rapport"), CATALOGUE("catalogue", "order_work"), DEEDS("deeds", "order_defend"), NEWS("news", "nest_call"), SEARCH("search", "search");

        final String key, glyph;

        Tab(String key, String glyph) { this.key = key; this.glyph = glyph; }
    }

    /** The tabs shown: the Tribe or Town tab only once the player leads one (cohesion design, proposal D). */
    private static List<Tab> tabs() {
        List<Tab> out = new java.util.ArrayList<>(List.of(Tab.values()));
        if (ClientJournal.home().isEmpty()) out.remove(Tab.HOME);
        if (ShipClient.planets().isEmpty()) out.remove(Tab.PLANETS); // shown from your first landing
        if (ShipClient.relics().isEmpty()) out.remove(Tab.RELICS); // shown from your first relic
        if (ShipClient.deeds().isEmpty()) out.remove(Tab.DEEDS); // shown from Voyage, or a passenger's first deed
        return out;
    }

    /** A tab's ribbon label; the home tab is "Tribe" or "Town". */
    private static String tabLabel(Tab t) {
        return t == Tab.HOME ? Tidepool.tr("journal.home.tab." + ClientJournal.home().kind()) : Tidepool.tr("journal." + t.key + ".tab");
    }

    /** The tab and row the journal was last left on, so it reopens there. */
    private static Tab lastTab = Tab.YOU;
    private static final int[] lastRow = new int[Tab.values().length];

    private JournalPages.Snapshot snap;
    private Tab tab = lastTab;
    private int selected;
    private int scroll;
    /** Lines scrolled on a long guide text page. */
    private int pageScroll;
    private int pageLines, pageFit;
    /** How far the You page's portrait has been turned by dragging; it also turns slowly on its own. */
    private float portraitDrag;
    private boolean draggingPortrait;
    /** Hit boxes drawn this frame: "Show me how" on the goal card, and the You page's portrait. */
    private Tidepool.Rect howButton, portraitBox;

    // ---- the skin -----------------------------------------------------------------------------------------------

    /** The book's skin for the player's stage, and the inks that read on its leaves. */
    private Theme T = Theme.CREATURE;
    private int GOOD_INK, WARY_INK, BAD_INK, LINK_INK;
    /** The raid colour of the HUD's ember rim. */
    private static final int EMBER_INK = 0xFFD8402A;

    /** The skin for a stage: the same skins the HUD and the stage's other menus use. */
    static Theme skinFor(String stage) {
        return Theme.forStage(stage);
    }

    private void applySkin() {
        T = skinFor(snap.stage());
        if (T != Theme.CIV) { // light inks on dark slate, wood and blueprint glass
            GOOD_INK = 0xFF7BD389; WARY_INK = 0xFFF0C96A; BAD_INK = 0xFFFF8A6A; LINK_INK = 0xFF9AD8FF;
        } else { // cream paper and stone
            GOOD_INK = 0xFF3E7D3A; WARY_INK = 0xFFA0701A; BAD_INK = 0xFFA4301E; LINK_INK = 0xFF2D5F9A;
        }
    }

    public JournalScreen(JournalPages.Snapshot snap) {
        super(Component.translatable("item.primordia.journal"));
        this.snap = snap;
        if (!tabs().contains(tab)) tab = Tab.YOU;
        this.selected = lastRow[tab.ordinal()];
        applySkin();
    }

    /** The next opening's tab, set by {@link #request}. Cleared once used. */
    private static Tab pendingTab;

    /** Asks the server for the journal and opens it on {@code t}; {@code Tab.PACK} lands on the team row. */
    public static void request(Tab t) {
        pendingTab = t;
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(dev.primordia.neoforge.network.OpenJournalPayload.INSTANCE);
    }

    /** The next opening's How-to page, set by {@link #requestLesson}. Cleared once used. */
    private static String pendingLesson;

    /** Asks the server for the journal and opens it on the How-to page with this id ("pack"). */
    public static void requestLesson(String pageId) {
        pendingLesson = pageId;
        request(Tab.GUIDE);
    }

    /** Opens the journal, or refreshes it in place if it is already open. */
    public static void open(JournalPages.Snapshot snap) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof JournalScreen s) {
            s.snap = snap;
            s.localExtras = null;
            s.foundList = null;
            s.applySkin();
            s.clampSelection();
        } else mc.setScreen(new JournalScreen(snap));
        if (pendingTab != null && mc.screen instanceof JournalScreen s) {
            Tab t = pendingTab;
            pendingTab = null;
            s.select(t, t == Tab.PACK ? s.packItems().size() - 1 : 0);
        }
        if (pendingLesson != null && mc.screen instanceof JournalScreen s) {
            String id = pendingLesson;
            pendingLesson = null;
            if (s.tabs().contains(Tab.GUIDE)) s.showLesson(id);
        }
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

    /** Left page: the list. The Parts grid sits under its slot filter. */
    private int listX() { return frame().x() + 12; }

    private int listY() { return frame().y() + 28 + (tab == Tab.PARTS || tab == Tab.SEARCH || tab == Tab.SPECIES ? 15 : tab == Tab.CATALOGUE ? 30 : 0); }

    private int listW() { return frame().w() * 2 / 5 - 18; }

    private int listBottom() { return frame().bottom() - 22; }

    private int spineX() { return frame().x() + frame().w() * 2 / 5; }

    /** The You spread's spine. */
    private int youSpine() { return frame().x() + frame().w() * 2 / 5 + 4; }

    /** Right page: the entry. */
    private int pageX() { return spineX() + 10; }

    private int pageW() { return frame().right() - 12 - pageX(); }

    /** The lowest y an entry may draw to: below it the page arrows live. */
    private int pageBottom() { return frame().bottom() - PAGER_H; }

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
        boolean compact = compactTabs();
        for (Tab o : tabs()) {
            int w = tabWidth(o, compact);
            if (o == t) return new Tidepool.Rect(x, frame().y() - TAB_ROOM, w, TAB_H);
            x += w + 2;
        }
        throw new IllegalStateException();
    }

    /** A tab's width: its glyph and label, or the glyph alone on a compact ribbon (all but the chosen tab). */
    private int tabWidth(Tab o, boolean compact) {
        return compact && o != tab ? 22 : font.width(tabLabel(o)) + 24;
    }

    /** Whether the ribbon is too wide for the book with every label shown, so the other tabs show their glyph only. */
    private boolean compactTabs() {
        int w = 0;
        for (Tab o : tabs()) w += font.width(tabLabel(o)) + 26;
        return w > frame().w() - 28;
    }

    /** Whether a tab has something new: a companion that is downed or wants something, or a lesson not yet read. */
    private boolean hasNews(Tab t) {
        return switch (t) {
            case PACK -> snap.companions().stream().anyMatch(c -> c.downed() || !c.want().isEmpty());
            case GUIDE -> guideItems().stream().anyMatch(i -> i.page() != null && isNewLesson(i.page()));
            case NEWS -> tab != Tab.NEWS && ClientNews.unread();
            case SPECIES -> anyNew("species:");
            case PARTS -> anyNew("part:");
            case LINEAGE -> isNew(dev.primordia.core.journal.JournalExtras.CHRONICLE);
            default -> false;
        };
    }

    // ---- new-dots: what changed since the player last looked ---------------------------------------------------

    /** Entries looked at since these pages came, so their dot goes at once; the server is told too. */
    private final Set<String> readNow = new HashSet<>();

    /** Whether an entry ("species:<id>", "part:<id>", "chronicle") has something the player has not looked at. */
    private boolean isNew(String key) {
        return snap.extras().isUnread(key) && !readNow.contains(key);
    }

    private boolean anyNew(String prefix) {
        for (String k : snap.extras().unread()) if (k.startsWith(prefix) && !readNow.contains(k)) return true;
        return false;
    }

    /** The player is looking at this entry: its dot goes, here and in the saved journal. */
    private void looked(String key) {
        if (!isNew(key)) return;
        readNow.add(key);
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(dev.primordia.neoforge.network.JournalMarkPayload.read(key));
    }

    /** The ember new-dot, as on the tabs. */
    private static void newDot(GuiGraphics g, int x, int y) {
        g.fill(x, y, x + 5, y + 5, 0xFF5A1A10);
        g.fill(x + 1, y + 1, x + 4, y + 4, EMBER_INK);
    }

    // ---- the player's own notes and pins --------------------------------------------------------------------------

    /** The extras with what the player did since these pages came, so a note or pin shows at once. */
    private dev.primordia.core.journal.JournalExtras localExtras;
    /** The entry whose note is being typed (null when none), and the text so far. */
    private String noteKey, noteDraft = "";

    private dev.primordia.core.journal.JournalExtras extras() {
        return localExtras != null ? localExtras : snap.extras();
    }

    private void sendMark(int action, String key, String text) {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.network.JournalMarkPayload(action, key, text));
    }

    private void startNote(String key) {
        noteKey = key;
        noteDraft = extras().note(key);
    }

    /** Keeps the note being typed (when {@code keep}) and stops typing. */
    private void endNote(boolean keep) {
        if (noteKey == null) return;
        if (keep) {
            var after = extras().withNote(noteKey, noteDraft);
            if (after != extras()) {
                localExtras = after;
                foundList = null;
                sendMark(dev.primordia.neoforge.network.JournalMarkPayload.NOTE, noteKey, noteDraft);
            }
        }
        noteKey = null;
        noteDraft = "";
    }

    // ---- on a controller ----------------------------------------------------------------------------------------

    /** The note on the page drawn last, where it is, and where the box to search in is; null where there is none. */
    private String noteHere;
    private Tidepool.Rect noteBox, searchBox;

    /** Starts typing in what this page has to type in: the search box, or your note. */
    public boolean padType() {
        if (searchBox != null) return true;
        if (noteHere == null) return false;
        if (noteKey == null) startNote(noteHere);
        return true;
    }

    /** What is typed in now, or where the search box is, so that the keys on the screen don't cover it. */
    public Tidepool.Rect padTypeBox() {
        return searchBox != null ? searchBox : noteBox != null ? noteBox : new Tidepool.Rect(pageX(), pageBottom(), pageW(), 1);
    }

    /** Whether a click there, just made, was to type. */
    public boolean padTypes(double mx, double my) {
        return noteKey != null || searchBox != null && searchBox.contains(mx, my);
    }

    /** The keys on the screen were put away: the note is kept. */
    public void padTyped() {
        endNote(true);
    }

    /** Presses the button that matters most on this page. False if it has none, and Enter does. */
    public boolean padPress() {
        Tidepool.Rect r = switch (tab) {
            case SPECIES -> trackButton;
            case YOU -> howButton;
            case GUIDE -> selected < guideItems().size() && guideItems().get(selected).page() != null ? nextButton : null;
            default -> null;
        };
        return r != null && mouseClicked(r.x() + r.w() / 2.0, r.y() + r.h() / 2.0, 0);
    }

    private void togglePin(String key) {
        localExtras = extras().togglePin(key);
        foundList = null;
        sendMark(dev.primordia.neoforge.network.JournalMarkPayload.PIN, key, "");
    }

    /**
     * "Your note" on an entry's page: the heading with Pin or Unpin on its right, then the note. Clicking the note
     * starts typing; Enter keeps it and Esc drops the change. Returns the y under it.
     */
    private int drawNote(GuiGraphics g, String key, int y) {
        int x = pageX(), w = pageW();
        T.heading(g, font, Tidepool.tr("journal.note.title"), x, y, w - 50);
        boolean pinned = extras().pinned(key);
        link(g, Tidepool.tr(pinned ? "journal.note.unpin" : "journal.note.pin"), x + w, y + 2, true, () -> togglePin(key));
        y += 14;
        noteHere = key;
        boolean typing = key.equals(noteKey);
        String text = typing ? noteDraft + (net.minecraft.Util.getMillis() / 500 % 2 == 0 ? "_" : " ") : extras().note(key);
        int top = y;
        if (!typing && text.isEmpty()) {
            g.drawString(font, Tidepool.fit(font, PadKeys.type.get().map(b -> Tidepool.tr("journal.note.empty_pad", b)).orElseGet(() -> Tidepool.tr("journal.note.empty")), w), x, y, T.muted(), false);
            y += 10;
        } else {
            y = drawWrapped(g, text, x, y, w, typing ? T.head() : T.text());
        }
        if (typing) {
            g.drawString(font, Tidepool.fit(font, Tidepool.tr(PadKeys.type.get().isPresent() ? "journal.note.typing_pad" : "journal.note.typing", noteDraft.length(), dev.primordia.core.journal.JournalExtras.NOTE_MAX), w), x, y, T.muted(), false);
            y += 10;
        } else {
            links.add(new Link(new Tidepool.Rect(x, top - 1, w, y - top + 1), () -> startNote(key)));
        }
        noteBox = new Tidepool.Rect(x, top - 1, w, y - top + 1);
        return y + 4;
    }

    // ---- pages within an entry -----------------------------------------------------------------------------------

    /** The entry's page (0 or 1), how many it has, and the arrows drawn this frame. */
    private int page, pageCount = 1;
    private Tidepool.Rect pagePrev, pageNext;

    /**
     * Declares the entry's pages by name and draws the arrows, "1 / 2" and the other page's name at the foot of the
     * right leaf, as in a vanilla book. Call before drawing the entry, so {@link #page} is in range.
     */
    private void pager(GuiGraphics g, int right, String... names) {
        pageCount = Math.max(1, names.length);
        pagePrev = pageNext = null;
        page = Math.max(0, Math.min(page, pageCount - 1));
        if (pageCount < 2) return;
        int y = frame().bottom() - 19, x = right;
        pageNext = button(g, ">", x -= 13, y, 13);
        String num = (page + 1) + " / " + pageCount;
        x -= font.width(num) + 4;
        g.drawString(font, num, x, y + 3, T.muted(), false);
        pagePrev = button(g, "<", x -= 15, y, 13);
        Tidepool.right(g, font, names[(page + 1) % names.length], x - 4, y + 3, T.muted(), false);
    }

    private void turn(int by) {
        int to = Math.max(0, Math.min(page + by, pageCount - 1));
        if (to != page) {
            page = to;
            pageScroll = 0;
            Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                    dev.primordia.neoforge.sound.PrimordiaSounds.PAGE_TURN.get(), 1f));
        }
    }

    // ---- links -------------------------------------------------------------------------------------------------

    /** Blue text ending in ">" that jumps elsewhere: collected each frame for clicks. */
    private record Link(Tidepool.Rect r, Runnable go) {}

    private final List<Link> links = new ArrayList<>();

    /** Draws a link at (x, y), or right-aligned to x when {@code alignRight}; returns its width. */
    private int link(GuiGraphics g, String text, int x, int y, boolean alignRight, Runnable go) {
        int w = font.width(text);
        int lx = alignRight ? x - w : x;
        Tidepool.Rect r = new Tidepool.Rect(lx, y - 1, w, 10);
        boolean over = r.contains(mouseX, mouseY);
        g.drawString(font, text, lx, y, over ? T.head() : LINK_INK, false);
        if (over) g.fill(lx, y + 9, lx + w, y + 10, T.head());
        links.add(new Link(r, go));
        return w;
    }

    /** Opens the Species tab on the catalogue entry with this id. */
    private void showSpecies(String id) {
        var cat = catalogue();
        for (int i = 0; i < cat.size(); i++)
            if (cat.get(i).id().equals(id)) {
                speciesFilter = JournalPages.SpeciesFilter.ALL; // so the entry is in the grid, at this place
                select(Tab.SPECIES, i);
                return;
            }
    }

    /** Opens the Parts tab on this part, with the slot filter cleared so it is in the grid. */
    private void showPart(String id) {
        slotFilter = "";
        var all = snap.parts();
        for (int i = 0; i < all.size(); i++) if (all.get(i).id().equals(id)) { select(Tab.PARTS, i); return; }
    }

    // ---- rows ------------------------------------------------------------------------------------------------

    private record Row(String title, String sub, int subColour, boolean faded) {}

    private List<Row> rows() {
        List<Row> out = new ArrayList<>();
        switch (tab) {
            case YOU -> { } // a full spread, no list
            case GUIDE -> {
                for (GuideItem i : guideItems())
                    out.add(new Row(i.page() == null ? chapterTitle(i.chapter()) : Tidepool.tr("journal.guide." + i.page() + ".title"), "", T.muted(), false));
            }
            case SPECIES -> {
                for (JournalPages.CatalogueEntry e : shownSpecies()) out.add(new Row(e.name(), e.biome(), T.muted(), e.known() != JournalPages.Known.MET));
            }
            case PARTS -> {
                for (JournalPages.PartRow p : parts()) {
                    out.add(new Row(partName(p.id()), p.found() ? Tidepool.tr("journal.parts.found") : Tidepool.tr("journal.parts.locked"),
                            p.found() ? GOOD_INK : T.muted(), !p.found()));
                }
            }
            case HOME -> {
                for (var r : ClientJournal.home().rivals()) {
                    var band = dev.primordia.core.social.Reputation.band(r.relation());
                    out.add(new Row(r.name(), r.won() ? homeState(r.state()) : Tidepool.bandName(r.relation()), r.won() ? T.dna() : band.colour, false));
                }
            }
            case LINEAGE -> {
                // The chronicle comes first: the story is read more often than the marks are.
                boolean fresh = isNew(dev.primordia.core.journal.JournalExtras.CHRONICLE);
                out.add(new Row(Tidepool.tr("journal.chronicle.row"), Tidepool.tr(fresh ? "journal.chronicle.count_new" : "journal.chronicle.count",
                        snap.chronicle().size()), fresh ? EMBER_INK : T.muted(), false));
                out.add(new Row(Tidepool.tr("journal.bodies.row"), Tidepool.tr("journal.bodies.count", snap.bodies().size()), T.muted(), false));
                out.add(new Row(Tidepool.tr("journal.records.row"), Tidepool.tr("journal.records.sub"), T.muted(), false));
                for (JournalPages.LineageRow r : snap.lineage()) out.add(new Row(r.mark(), r.stage(), dev.primordia.core.lineage.Path.ofName(r.mark()).colour, false));
                if (!snap.lean().isEmpty()) out.add(new Row(Tidepool.tr("journal.lineage.now"), leanMark(), T.muted(), true));
            }
            case PACK -> {
                for (PackItem i : packItems()) out.add(new Row(i.heading(), "", T.muted(), false));
            }
            case CATALOGUE -> {
                for (var c : JournalCatalogue.shown()) out.add(new Row(JournalCatalogue.name(c), JournalCatalogue.sub(c), T.muted(), false));
            }
            case SEARCH -> {
                for (Found f : found())
                    out.add(new Row(f.hit().item().title(), Tidepool.tr("journal.search.kind." + f.hit().item().kind().id), T.muted(), false));
            }
            case RELICS -> {
                for (var s : dev.primordia.core.voyage.Relics.Set.values()) {
                    int n = dev.primordia.core.voyage.Relics.count(s, ShipClient.relics().keySet());
                    out.add(new Row(Tidepool.tr("relic.set." + s.id()), Tidepool.tr("journal.count", n, dev.primordia.core.voyage.Relics.PER_SET),
                            n == dev.primordia.core.voyage.Relics.PER_SET ? GOOD_INK : T.muted(), false));
                }
            }
            case PLANETS -> {
                for (var e : ShipClient.planets().planets())
                    out.add(new Row(e.name(), Tidepool.tr("journal.count", e.done(), e.lines().size()), e.done() == e.lines().size() ? GOOD_INK : T.muted(), false));
            }
            case DEEDS -> {
                var d = ShipClient.deeds();
                int rank = dev.primordia.core.voyage.Ranks.rank(d.points());
                out.add(new Row(d.philosophy().isEmpty() ? Tidepool.tr("journal.deeds.rank", rank) : Tidepool.tr("philosophy." + d.philosophy()),
                        d.philosophy().isEmpty() ? Tidepool.tr("rank." + rank) : Tidepool.tr("journal.deeds.rank_name", rank, Tidepool.tr("rank." + rank)), T.dna(), false));
                for (int i = 0; i < d.counts().size() && i < Badges.ALL.size(); i++) {
                    var b = Badges.ALL.get(i);
                    int n = d.counts().get(i), tier = b.tier(n);
                    out.add(new Row(Tidepool.tr("badge." + b.id()), Tidepool.tr(tier == 0 ? "journal.count" : "journal.deeds.tier_count", n, b.next(n), tier),
                            tier == Badges.TIERS ? GOOD_INK : T.muted(), false));
                }
            }
            case NEWS -> {
                long now = net.minecraft.Util.getMillis();
                for (ClientNews.Entry e : ClientNews.entries())
                    out.add(new Row(e.title().getString(), ago(now - e.at()), e.alert() ? ALERT_INK : T.muted(), false));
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
        endNote(true);
        if (t != tab && minecraft != null) minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                dev.primordia.neoforge.sound.PrimordiaSounds.PAGE_TURN.get(), 1f, 0.6f));
        lastRow[tab.ordinal()] = selected;
        tab = t;
        lastTab = t;
        if (t == Tab.NEWS) ClientNews.markRead();
        if (t == Tab.CATALOGUE) JournalCatalogue.ask();
        selected = row;
        scroll = 0;
        pageScroll = 0;
        page = 0;
        clampSelection();
        lastRow[tab.ordinal()] = selected;
        onSelect();
    }

    /** A guide lesson counts as read once chosen; a chapter heading opens or folds its chapter. */
    private void onSelect() {
        if (tab != Tab.GUIDE) return;
        var items = guideItems();
        if (selected < items.size() && items.get(selected).page() != null) seenLessons.add(items.get(selected).page());
    }

    // ---- input -----------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        // A click anywhere keeps the note being typed (a click on the note itself starts typing again).
        if (noteKey != null) endNote(true);
        if (button == 0) {
            for (Tab t : tabs()) {
                if (tabRect(t).contains(mx, my)) {
                    if (t != tab) select(t, lastRow[t.ordinal()]);
                    return true;
                }
            }
            if (pagePrev != null && pagePrev.contains(mx, my)) { turn(-1); return true; }
            if (pageNext != null && pageNext.contains(mx, my)) { turn(1); return true; }
            for (Link l : List.copyOf(links)) {
                if (l.r().contains(mx, my)) {
                    Tidepool.click();
                    l.go().run();
                    return true;
                }
            }
            if (tab == Tab.YOU) {
                if (howButton != null && howButton.contains(mx, my) && !snap.goal().lesson().isEmpty()) {
                    showLesson(snap.goal().lesson());
                    return true;
                }
                if (portraitBox != null && portraitBox.contains(mx, my)) {
                    draggingPortrait = true;
                    return true;
                }
                return super.mouseClicked(mx, my, button);
            }
            if (tab == Tab.CATALOGUE && portraitBox != null && portraitBox.contains(mx, my)) {
                draggingPortrait = true;
                return true;
            }
            if (tab == Tab.GUIDE) {
                if (tryButton != null && tryButton.contains(mx, my)) { onClose(); return true; }
                var sc = dev.primordia.core.journal.JournalScenes.forPage(scenePage);
                if (page == 0 && sc.isPresent()) {
                    int n = sc.get().steps().size();
                    if (replayButton != null && replayButton.contains(mx, my)) { goToStep(0, false); sceneAuto = true; scenePrevStep = -1; return true; }
                    if (prevButton != null && prevButton.contains(mx, my)) { goToStep(Math.max(0, sceneStep - 1), true); return true; }
                    if (nextButton != null && nextButton.contains(mx, my)) { goToStep(Math.min(n - 1, sceneStep + 1), true); return true; }
                }
            }
            if (tab == Tab.SPECIES && filterBox != null && filterBox.contains(mx, my)) {
                var all = JournalPages.SpeciesFilter.values();
                speciesFilter = all[Math.floorMod(speciesFilter.ordinal() + (mx < filterBox.x() + filterBox.w() / 2.0 ? -1 : 1), all.length)];
                selected = 0;
                scroll = 0;
                page = 0;
                lastRow[tab.ordinal()] = 0;
                Tidepool.click();
                return true;
            }
            if (tab == Tab.CATALOGUE && filterBox != null && filterBox.contains(mx, my)) {
                JournalCatalogue.turnFilter(mx < filterBox.x() + filterBox.w() / 2.0 ? -1 : 1);
                moveTo(0);
                Tidepool.click();
                return true;
            }
            if (tab == Tab.PARTS && filterBox != null && filterBox.contains(mx, my)) {
                cycleFilter(mx < filterBox.x() + filterBox.w() / 2.0 ? -1 : 1);
                return true;
            }
            if (tab == Tab.SPECIES && trackButton != null && trackButton.contains(mx, my)) {
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.network.TrackSpeciesPayload(trackSpecies));
                Tidepool.click();
                return true;
            }
            if (mx >= listX() && mx < listX() + listW() && my >= listY() && my < listBottom()) {
                int col = grid() ? Math.min(GRID_COLS - 1, (int) ((mx - listX()) / (TILE + 2))) : 0;
                int i = scroll + (int) ((my - listY()) / unitH()) * cols() + col;
                if (i < rows().size()) {
                    // A chapter heading opens or folds its chapter; the rows above it don't move.
                    if (tab == Tab.GUIDE && guideItems().get(i).page() == null) toggleChapter(guideItems().get(i).chapter());
                    // A second click on the chosen search result opens its page.
                    if (tab == Tab.SEARCH && i == selected && i < found().size()) {
                        Tidepool.click();
                        found().get(i).go().run();
                        return true;
                    }
                    if (i != selected) { pageScroll = 0; page = 0; }
                    selected = Math.min(i, rows().size() - 1);
                    lastRow[tab.ordinal()] = selected;
                    onSelect();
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

    /** Opens the Guide on the lesson with this id ("social"), from the goal card's "Show me how". */
    void showLesson(String id) {
        String chapter = JournalGuide.chapterOf(id);
        if (!chapterOpen(chapter)) toggleChapter(chapter);
        var items = guideItems();
        for (int i = 0; i < items.size(); i++) {
            if (id.equals(items.get(i).page())) {
                select(Tab.GUIDE, i);
                return;
            }
        }
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        int spine = tab == Tab.YOU ? youSpine() : spineX();
        if (tab != Tab.YOU && mx < spine) {
            scroll = clampScroll(scroll - (int) Math.signum(dy) * cols());
            return true;
        }
        if (mx >= spine) {
            // A long guide text scrolls first; otherwise the wheel turns the page.
            if (tab == Tab.GUIDE && page == pageCount - 1 && pageLines > pageFit) {
                int before = pageScroll;
                pageScroll = Math.max(0, Math.min(pageScroll - (int) Math.signum(dy) * 2, pageLines - pageFit));
                if (pageScroll != before || dy < 0) return true;
            }
            turn(dy < 0 ? 1 : -1);
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    private void moveTo(int i) {
        endNote(true);
        pageScroll = 0;
        page = 0;
        selected = i;
        clampSelection();
        lastRow[tab.ordinal()] = selected;
        onSelect();
    }

    @Override
    public boolean charTyped(char c, int mods) {
        if (noteKey != null) {
            if (c >= ' ' && c != 127 && noteDraft.length() < dev.primordia.core.journal.JournalExtras.NOTE_MAX) noteDraft += c;
            return true;
        }
        if (tab == Tab.SEARCH && c >= ' ' && c != 127) {
            if (query.length() < QUERY_MAX) setQuery(query + c);
            return true;
        }
        if (tab == Tab.CATALOGUE && c >= ' ' && c != 127) {
            if (JournalCatalogue.query.length() < QUERY_MAX) JournalCatalogue.query += c;
            moveTo(0);
            return true;
        }
        return super.charTyped(c, mods);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        // While a note is typed every key belongs to it: Enter keeps it, Esc drops the change.
        if (noteKey != null) {
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) endNote(true);
            else if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) endNote(false);
            else if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE && !noteDraft.isEmpty())
                noteDraft = hasControlDown() ? "" : noteDraft.substring(0, noteDraft.length() - 1);
            return true;
        }
        // Ctrl+F (Cmd+F on a Mac) opens Search from any tab.
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_F && hasControlDown() && tab != Tab.SEARCH) { select(Tab.SEARCH, 0); return true; }
        if (tab == Tab.SEARCH) {
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE) {
                if (!query.isEmpty()) setQuery(hasControlDown() ? "" : query.substring(0, query.length() - 1));
                return true;
            }
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) {
                var f = found();
                if (selected < f.size()) { Tidepool.click(); f.get(selected).go().run(); }
                return true;
            }
        }
        if (tab == Tab.CATALOGUE && key == org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE) {
            String q = JournalCatalogue.query;
            if (!q.isEmpty()) JournalCatalogue.query = hasControlDown() ? "" : q.substring(0, q.length() - 1);
            moveTo(0);
            return true;
        }
        int n = rows().size();
        int across = cols();
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN && n > 0) { moveTo(Math.min(n - 1, selected + across)); return true; }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_UP && n > 0) { moveTo(Math.max(0, selected - across)); return true; }
        if (across > 1 && key == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT && n > 0) { moveTo(Math.min(n - 1, selected + 1)); return true; }
        if (across > 1 && key == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT && n > 0) { moveTo(Math.max(0, selected - 1)); return true; }
        if (tab == Tab.GUIDE && (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE) && n > 0) {
            var it = guideItems().get(selected);
            if (it.page() == null) { toggleChapter(it.chapter()); return true; }
        }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_TAB) {
            List<Tab> shown = tabs();
            int at = Math.max(0, shown.indexOf(tab));
            Tab next = shown.get((at + ((mods & 1) != 0 ? shown.size() - 1 : 1)) % shown.size());
            select(next, lastRow[next.ordinal()]);
            return true;
        }
        // Page Up / Page Down turn the entry's page (controllers: the triggers, see the Controlify bridge). A long
        // guide text scrolls before it turns.
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_DOWN || key == org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_UP) {
            boolean down = key == org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_DOWN;
            if (tab == Tab.GUIDE && page == pageCount - 1 && pageLines > pageFit) {
                int before = pageScroll;
                pageScroll = Math.max(0, Math.min(pageScroll + (down ? 2 : -2), pageLines - pageFit));
                if (pageScroll != before) return true;
            }
            turn(down ? 1 : -1);
            return true;
        }
        // On the Search and Catalogue tabs every letter is typed, the journal key too; Esc still closes.
        if (tab != Tab.SEARCH && tab != Tab.CATALOGUE && PlayerFormClient.JOURNAL.matches(key, scan)) { onClose(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    // ---- drawing ---------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBook(g, mx, my, pt);
        if (!compactTabs()) return;
        for (Tab t : tabs()) {
            if (t != tab && tabRect(t).contains(mx, my)) T.tooltip(g, font, List.of(tabLabel(t)), mx, my, width, height);
        }
    }

    private void renderBook(GuiGraphics g, int mx, int my, float pt) {
        mouseX = mx;
        mouseY = my;
        tileTip = null;
        trackTip = null;
        studyTip = null;
        trackButton = null;
        filterBox = null;
        links.clear();
        noteHere = null;
        noteBox = searchBox = null;
        tryButton = replayButton = prevButton = nextButton = null;
        renderBackground(g, mx, my, pt);
        Tidepool.Rect f = frame();
        // Ribbon tabs first, so the book covers their lower ends; the chosen one stands taller.
        for (Tab t : tabs()) {
            Tidepool.Rect r = tabRect(t);
            int drop = t == tab ? 0 : 2;
            T.tab(g, r.x(), r.y() + drop, r.w(), r.h(), t == tab);
            Tidepool.glyph(g, t.glyph, r.x() + 3, r.y() + drop);
            if (t == tab || !compactTabs()) g.drawString(font, tabLabel(t), r.x() + 21, r.y() + drop + 5, t == tab ? T.cardText() : T.muted(), false);
            if (hasNews(t)) {
                g.fill(r.x() + r.w() - 7, r.y() + drop + 2, r.x() + r.w() - 2, r.y() + drop + 7, 0xFF5A1A10);
                g.fill(r.x() + r.w() - 6, r.y() + drop + 3, r.x() + r.w() - 3, r.y() + drop + 6, EMBER_INK);
            }
        }
        T.panel(g, f);
        int spine = tab == Tab.YOU ? youSpine() : spineX();
        if (T != Theme.CREATURE) {
            // The cover follows the stage; inside it two flat leaves, so text never sits on the cover's texture.
            T.card(g, f.x() + 6, f.y() + 6, spine - f.x() - 8, f.h() - 12);
            T.card(g, spine + 2, f.y() + 6, f.right() - 6 - spine - 2, f.h() - 12);
        } else {
            g.fill(spine, f.y() + 8, spine + 1, f.bottom() - 8, T.rule());
        }
        if (tab == Tab.YOU) {
            drawYou(g, mx, my);
            return;
        }

        List<Row> rows = rows();
        String count = switch (tab) {
            case SPECIES -> Tidepool.tr("journal.count", knownCount(), catalogue().size());
            case PARTS -> Tidepool.tr("journal.count", snap.progress().partsFound(), snap.progress().partsTotal());
            case PACK -> String.valueOf(snap.companions().size());
            case GUIDE -> Tidepool.tr("journal.count", lessonsDone(), JournalGuide.lessons());
            case LINEAGE -> String.valueOf(snap.lineage().size());
            case HOME -> String.valueOf(ClientJournal.home().rivals().size());
            case NEWS -> String.valueOf(ClientNews.entries().size());
            case SEARCH -> query.isBlank() && found().isEmpty() ? "" : String.valueOf(found().size());
            case PLANETS -> String.valueOf(ShipClient.planets().planets().size());
            case RELICS -> Tidepool.tr("journal.count", ShipClient.relics().size(), dev.primordia.core.voyage.Relics.all().size());
            case DEEDS -> Tidepool.tr("journal.count", badgesHeld(), Badges.ALL.size());
            case CATALOGUE -> String.valueOf(rows.size());
            case YOU -> "";
        };
        T.heading(g, font, Tidepool.tr(tab == Tab.HOME ? "journal.home.list." + ClientJournal.home().kind() : "journal." + tab.key + ".list"), listX(), f.y() + 12, listW() - font.width(count) - 6);
        Tidepool.right(g, font, count, listX() + listW(), f.y() + 14, T.muted(), false);
        if (tab == Tab.PARTS || tab == Tab.SPECIES) drawFilter(g);
        if (tab == Tab.SEARCH) drawSearchBox(g, query, "journal.search.hint", f.y() + 27);
        if (tab == Tab.CATALOGUE) {
            drawFilter(g);
            drawSearchBox(g, JournalCatalogue.query, "journal.catalogue.hint", f.y() + 42);
        }
        drawList(g, rows);
        String footer = switch (tab) {
            case GUIDE -> Tidepool.tr("journal.guide.footer", ClientJournal.keyName("journal"));
            case SPECIES -> Tidepool.tr("journal.species.footer", knownCount(), catalogue().size());
            case PARTS -> Tidepool.tr("journal.parts.footer", snap.progress().partsFound(), snap.progress().partsTotal());
            case YOU -> "";
            case HOME -> Tidepool.tr("journal.home.footer." + ClientJournal.home().kind());
            case LINEAGE -> Tidepool.tr("journal.lineage.footer");
            case PACK -> Tidepool.tr("journal.pack.footer", snap.companions().size(), snap.progress().packSlots());
            case NEWS -> Tidepool.tr("journal.news.footer");
            case SEARCH -> PadKeys.press.get().isPresent() && !found().isEmpty() ? Tidepool.tr("journal.search.footer_pad", PadKeys.press.get().get()) : Tidepool.tr(query.isBlank() && !found().isEmpty() ? "journal.search.footer_pins" : "journal.search.footer");
            case PLANETS -> Tidepool.tr("journal.planets.footer", ShipClient.planets().waymarks(), ShipClient.planets().waymarksNeeded());
            case RELICS -> Tidepool.tr("journal.relics.footer", dev.primordia.core.voyage.Relics.finished(ShipClient.relics().keySet()).size());
            case DEEDS -> Tidepool.tr("journal.deeds.footer", ShipClient.deeds().points());
            case CATALOGUE -> PadKeys.type.get().map(b -> Tidepool.tr("journal.search.hint_pad", b)).orElseGet(() -> Tidepool.tr("journal.catalogue.footer"));
        };
        g.drawString(font, Tidepool.fit(font, footer, listW()), listX(), f.bottom() - 16, T.muted(), false);

        switch (tab) {
            case GUIDE -> drawGuide(g);
            case SPECIES -> drawSpecies(g);
            case PARTS -> drawPart(g);
            case LINEAGE -> {
                if (selected == 0) drawChronicle(g);
                else if (selected == 1) drawBodies(g);
                else if (selected == 2) drawRecords(g);
                else { pager(g, pageX() + pageW()); drawLineage(g); }
            }
            case PACK -> drawPack(g);
            case HOME -> drawHome(g);
            case NEWS -> drawNews(g);
            case SEARCH -> drawSearch(g);
            case PLANETS -> drawPlanet(g);
            case RELICS -> drawRelics(g);
            case DEEDS -> drawDeeds(g);
            case CATALOGUE -> drawCatalogue(g);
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
            drawWrapped(g, tab == Tab.SPECIES && speciesFilter != JournalPages.SpeciesFilter.ALL ? Tidepool.tr("journal.species.filter.none")
                    : tab == Tab.CATALOGUE && !JournalCatalogue.asked() ? Tidepool.tr("journal.catalogue.wait")
                    : tab == Tab.SEARCH && !query.isBlank() ? Tidepool.tr("journal.search.none", query.trim())
                    : Tidepool.tr("journal." + tab.key + ".empty"), listX(), listY() + 2, listW(), T.muted());
            return;
        }
        int y = listY();
        for (int i = scroll; i < rows.size() && i < scroll + visibleRows(); i++) {
            if (i == selected) T.cardSelected(g, listX() - 4, y - 1, listW() + 6, ROW_H - 1);
            switch (tab) {
                case PACK -> drawPackRow(g, packItems().get(i), y, i == selected);
                case GUIDE -> drawGuideRow(g, guideItems().get(i), y, i == selected);
                default -> {
                    Row r = rows.get(i);
                    int x = listX();
                    if (r.faded()) {
                        Tidepool.icon(g, "lock", x, y + 2);
                        x += 11;
                    } else if (tab == Tab.LINEAGE) {
                        // Each mark shows its path's icon, the same in every stage (docs/glossary.md).
                        var path = dev.primordia.core.lineage.Path.ofName(r.title());
                        if (path.hasIcon()) {
                            Tidepool.icon(g, path.icon, x, y + 2);
                            x += 11;
                        }
                    }
                    g.drawString(font, Tidepool.fit(font, r.title(), listW() - (x - listX())), x, y + 2, r.faded() ? T.muted() : rowText(i == selected), false);
                    if (!r.sub().isEmpty()) g.drawString(font, Tidepool.fit(font, r.sub(), listW()), listX(), y + 11, r.subColour(), false);
                }
            }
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

    /** Text on a list row: card text on the selected card, page text elsewhere. */
    private int rowText(boolean selectedRow) {
        return selectedRow ? T.cardText() : T.text();
    }

    /** The right page's title line, with optional right-aligned text. */
    private int pageTitle(GuiGraphics g, String title, String right) {
        int y = frame().y() + 12;
        T.heading(g, font, Tidepool.fitTitle(font, title, pageW() - (right.isEmpty() ? 0 : font.width(right) + 8)), pageX(), y,
                pageW() - (right.isEmpty() ? 0 : font.width(right) + 6));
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

    /** A section heading on the right page; returns the y under it. */
    private int section(GuiGraphics g, String title, String right, int y) {
        T.heading(g, font, title, pageX(), y, pageW() - (right.isEmpty() ? 0 : font.width(right) + 6));
        if (!right.isEmpty()) Tidepool.right(g, font, right, pageX() + pageW(), y + 2, T.muted(), false);
        return y + 14;
    }

    // ---- the Guide: chapters by stage --------------------------------------------------------------------------

    /** One line of the Guide list: a chapter heading ({@code page} null) or one of its lessons. */
    private record GuideItem(String chapter, String page) {}

    /** Chapters opened or folded by hand, against their default (only your stage's chapter starts open). */
    private static final Set<String> toggled = new HashSet<>();
    /** Lessons chosen since the game started, so new ones can carry a dot. */
    private static final Set<String> seenLessons = new HashSet<>();

    /** The chapter of the player's stage: the Creature chapter before hatching. */
    private String currentChapter() {
        String s = snap.stage();
        for (var c : JournalGuide.CHAPTERS) if (c.id().equals(s)) return s;
        return Stage.CREATURE;
    }

    private boolean chapterOpen(String id) {
        // Whoever hasn't hatched yet finds the first pages open; after that they fold and stay at the top.
        boolean byDefault = id.equals(currentChapter()) || id.equals("start") && !snap.lessonsDone().contains("nest") && Stage.order(currentChapter()) <= Stage.order(Stage.CREATURE);
        return toggled.contains(id) != byDefault;
    }

    private void toggleChapter(String id) {
        if (!toggled.remove(id)) toggled.add(id);
        clampSelection();
    }

    /** A stage chapter the player is past. */
    private boolean chapterDone(String id) {
        int o = Stage.order(id);
        return o >= 0 && Stage.order(snap.stage()) > o;
    }

    /** A stage chapter still ahead: folded and marked "later", but it can be opened to read ahead. */
    private boolean chapterLater(String id) {
        int o = Stage.order(id);
        return o >= 0 && o > Stage.order(currentChapter());
    }

    private List<GuideItem> guideItems() {
        List<GuideItem> out = new ArrayList<>();
        for (var c : JournalGuide.CHAPTERS) {
            out.add(new GuideItem(c.id(), null));
            if (chapterOpen(c.id())) for (String p : c.pages()) out.add(new GuideItem(c.id(), p));
        }
        return out;
    }

    private static String chapterTitle(String id) {
        return Tidepool.tr("journal.guide.chapter." + id);
    }

    private int lessonsDone() {
        int n = 0;
        for (var p : JournalGuide.PAGES) if (snap.lessonsDone().contains(p.id())) n++;
        return n;
    }

    /** A lesson of your stage's chapter that you haven't done or opened yet. */
    private boolean isNewLesson(String id) {
        return JournalGuide.chapterOf(id).equals(currentChapter()) && !snap.lessonsDone().contains(id) && !seenLessons.contains(id)
                && !lessonLater(id);
    }

    /** A page of a system the player hasn't met or been brought to yet: marked "later", but it can be read ahead. */
    private boolean lessonLater(String id) {
        return JournalGuide.unmet(id, snap.lessonsDone()) || dev.primordia.core.civ.CivTopics.later(id, snap.lessonsDone());
    }

    /** A chapter heading with its state, or a lesson with its mark: a tick, the gem of your goal, or a new-dot. */
    private void drawGuideRow(GuiGraphics g, GuideItem it, int y, boolean sel) {
        int x = listX();
        if (it.page() == null) {
            String id = it.chapter();
            boolean open = chapterOpen(id);
            g.drawString(font, open ? "\u25BE" : "\u25B8", x, y + 6, T.muted(), false);
            g.drawString(font, Tidepool.title(Tidepool.fit(font, chapterTitle(id), listW() - 50)), x + 9, y + 6, sel ? T.cardText() : T.head(), false);
            var chapter = JournalGuide.CHAPTERS.stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow();
            int done = (int) chapter.pages().stream().filter(snap.lessonsDone()::contains).count();
            if (JournalGuide.LOOK_UP.contains(id)) return;
            if (chapterDone(id) || done == chapter.pages().size()) tick(g, x + listW() - 8, y + 6, GOOD_INK);
            else if (chapterLater(id)) Tidepool.right(g, font, Tidepool.tr("journal.guide.later"), x + listW(), y + 6, T.muted(), false);
            else Tidepool.right(g, font, done + "/" + chapter.pages().size(), x + listW(), y + 6, T.muted(), false);
            return;
        }
        String id = it.page();
        x += 9;
        boolean done = snap.lessonsDone().contains(id);
        boolean goal = id.equals(snap.goal().lesson());
        boolean later = lessonLater(id);
        String mark = Tidepool.tr("journal.guide.later");
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.guide." + id + ".title"), listW() - (later ? font.width(mark) + 14 : 22)), x, y + 2, done || later && !sel ? T.muted() : rowText(sel), false);
        if (goal) {
            Tidepool.gem(g, "dna", x, y + 12);
            g.drawString(font, Tidepool.tr("journal.guide.your_goal"), x + 9, y + 11, T.dna(), false);
        }
        if (done) tick(g, listX() + listW() - 8, y + 2, GOOD_INK);
        else if (later) Tidepool.right(g, font, mark, listX() + listW(), y + 2, T.muted(), false);
        else if (isNewLesson(id)) {
            g.fill(listX() + listW() - 6, y + 3, listX() + listW() - 1, y + 8, 0xFF5A1A10);
            g.fill(listX() + listW() - 5, y + 4, listX() + listW() - 2, y + 7, EMBER_INK);
        }
    }

    /** A small tick mark. */
    private static void tick(GuiGraphics g, int x, int y, int colour) {
        g.fill(x, y + 4, x + 2, y + 6, colour);
        g.fill(x + 1, y + 5, x + 3, y + 7, colour);
        for (int i = 0; i < 5; i++) g.fill(x + 3 + i, y + 5 - i, x + 5 + i, y + 7 - i, colour);
    }

    private void drawGuide(GuiGraphics g) {
        var items = guideItems();
        if (items.isEmpty()) return;
        GuideItem it = items.get(Math.min(selected, items.size() - 1));
        if (it.page() == null) {
            pager(g, pageX() + pageW());
            drawChapter(g, it.chapter());
            return;
        }
        JournalGuide.Page p = JournalGuide.page(it.page());
        var scene = dev.primordia.core.journal.JournalScenes.forPage(p.id());
        String lesson = Tidepool.tr("journal.guide.lesson", JournalGuide.CHAPTERS.stream().filter(c -> c.id().equals(it.chapter()))
                .findFirst().map(c -> c.pages().indexOf(p.id()) + 1).orElse(1), JournalGuide.CHAPTERS.stream()
                .filter(c -> c.id().equals(it.chapter())).findFirst().map(c -> c.pages().size()).orElse(1));
        if (scene.isPresent()) pager(g, pageX() + pageW(), Tidepool.tr("journal.guide.page.scene"), Tidepool.tr("journal.guide.page.text"));
        else pager(g, pageX() + pageW());
        int top = pageTitle(g, Tidepool.tr("journal.guide." + p.id() + ".title"), lesson);
        if (scene.isPresent() && page == 0) {
            drawScene(g, scene.get(), top);
            return;
        }
        // Paragraphs as wrapped lines, with a half-blank line (null) between them.
        List<FormattedCharSequence> lines = new ArrayList<>();
        for (int i = 0; i < p.paragraphs().size(); i++) {
            String key = "primordia.ui.journal.guide." + p.id() + "." + i;
            String text = net.minecraft.client.resources.language.I18n.exists(key)
                    ? net.minecraft.client.resources.language.I18n.get(key) : p.paragraphs().get(i);
            if (i > 0) lines.add(null);
            lines.addAll(font.split(FormattedText.of(ClientJournal.guideText(text)), pageW()));
        }
        int bottom = pageBottom() - 2;
        pageLines = lines.size();
        pageFit = Math.max(1, (bottom - top) / 10);
        pageScroll = Math.max(0, Math.min(pageScroll, Math.max(0, pageLines - pageFit)));
        int y = top;
        for (int i = pageScroll; i < lines.size() && i < pageScroll + pageFit; i++) {
            if (lines.get(i) != null) g.drawString(font, lines.get(i), pageX(), y, T.text(), false);
            y += 10;
        }
        if (pageScroll + pageFit < pageLines) g.drawString(font, Tidepool.tr("journal.more"), pageX(), frame().bottom() - 16, T.muted(), false);
        else if (p.id().equals("squad_upgrades") || p.id().equals("recruits")) link(g, Tidepool.tr("troops.all") + " >", pageX(), frame().bottom() - 16, false, TroopScreen::openAll);
        else if (p.id().equals("shipyard")) {
            if (shipAgain) g.drawString(font, Tidepool.tr("journal.guide.shipyard.replayed"), pageX(), frame().bottom() - 16, T.muted(), false);
            else link(g, Tidepool.tr("journal.guide.shipyard.replay") + " >", pageX(), frame().bottom() - 16, false, () -> {
                shipAgain = true;
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.voyage.VoyagePayloads.Yard(
                        net.minecraft.core.BlockPos.ZERO, net.minecraft.Util.NIL_UUID, "learn", "again", 0));
            });
        }
    }

    /** Whether the First ship guide was set to play again from here. */
    private boolean shipAgain;

    /** A chapter heading's page: its lessons, each with its mark. */
    private void drawChapter(GuiGraphics g, String id) {
        pageLines = pageFit = 0;
        var chapter = JournalGuide.CHAPTERS.stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow();
        String state = chapterDone(id) ? Tidepool.tr("journal.guide.done") : chapterLater(id) ? Tidepool.tr("journal.guide.later") : "";
        int y = pageTitle(g, chapterTitle(id), state);
        y = drawWrapped(g, Tidepool.tr("journal.guide.chapter." + id + ".about"), pageX(), y, pageW(), T.muted()) + 4;
        for (String p : chapter.pages()) {
            if (y + 10 > pageBottom()) break;
            boolean done = snap.lessonsDone().contains(p);
            if (done) tick(g, pageX(), y, GOOD_INK);
            else Tidepool.gem(g, p.equals(snap.goal().lesson()) ? "dna" : "sand", pageX() + 1, y + 1);
            String title = Tidepool.tr("journal.guide." + p + ".title");
            link(g, title + " >", pageX() + 12, y, false, () -> showLesson(p));
            if (p.equals(snap.goal().lesson())) Tidepool.right(g, font, Tidepool.tr("journal.guide.your_goal"), pageX() + pageW(), y, T.dna(), false);
            else if (lessonLater(p)) Tidepool.right(g, font, Tidepool.tr("journal.guide.later"), pageX() + pageW(), y, T.muted(), false);
            y += 12;
        }
    }

    // ---- How-to scenes ---------------------------------------------------------------------------------------

    private Tidepool.Rect tryButton, replayButton, prevButton, nextButton;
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
            g.fill(dx - 1, ty + 1, dx + 6, ty + 8, T.trough());
            g.fill(dx, ty + 2, dx + 5, ty + 7, on ? T.dna() : T.troughFill());
        }
        int bx = x + w;
        nextButton = button(g, ">", bx -= 16, ty - 2, 16);
        prevButton = button(g, "<", bx -= 18, ty - 2, 16);
        String replay = Tidepool.tr("journal.scene.replay");
        replayButton = button(g, replay, bx -= font.width(replay) + 12, ty - 2, font.width(replay) + 10);
        // Try it: close the book and do it.
        String tryIt = Tidepool.tr("journal.scene.try");
        int tw = font.width(tryIt) + 10;
        tryButton = new Tidepool.Rect(bx -= tw + 2, ty - 2, tw, 13);
        T.button(g, tryButton.x(), tryButton.y(), tw, 13, tryButton.contains(mouseX, mouseY) ? 1 : 0, true);
        g.drawString(font, tryIt, tryButton.x() + 5, tryButton.y() + 3, T.buttonText(true, true), false);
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

    /** The filter above the Species grid; kept while the game runs. */
    private static JournalPages.SpeciesFilter speciesFilter = JournalPages.SpeciesFilter.ALL;

    /** The catalogue entries the Species grid shows: the catalogue through its filter. */
    private List<JournalPages.CatalogueEntry> shownSpecies() {
        return JournalPages.filter(snap.catalogue(), snap.species(), speciesFilter);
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
        var entries = shownSpecies();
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
            if (isNew(dev.primordia.core.journal.JournalExtras.speciesKey(e.id()))) newDot(g, x + 2, y + 2);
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
        // No arrows until the entry declares its pages. Not pager() with no names: that clamps the page back to 0
        // every frame, so ">" on a met species never reached its Field notes (tribe playtest, Dec 2026).
        pageCount = 1;
        pagePrev = pageNext = null;
        var entries = shownSpecies();
        if (entries.isEmpty() && speciesFilter != JournalPages.SpeciesFilter.ALL) {
            int y = pageTitle(g, Tidepool.tr("journal.species.filter." + speciesFilter.id), "");
            drawWrapped(g, Tidepool.tr("journal.species.filter.none"), pageX(), y, pageW(), T.muted());
            return;
        }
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
            if (body != null) drawGoodAt(g, body, x, y + 72, w);
            return;
        }
        JournalPages.SpeciesRow s = met.get();
        looked(dev.primordia.core.journal.JournalExtras.speciesKey(s.id()));
        pager(g, pageX() + pageW(), Tidepool.tr("journal.species.page.card"), Tidepool.tr("journal.species.page.notes"),
                Tidepool.tr("journal.species.page.history"));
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

        if (page == 1) {
            drawFieldNotes(g, s, body, y);
            return;
        }
        if (page == 2) {
            drawSpeciesHistory(g, s, y);
            return;
        }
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
            g.drawString(font, Tidepool.fit(font, livesIn(e), iw), ix, iy, T.muted(), false);
            iy += 11;
        }
        String habit = habitText(e.habit());
        if (!habit.isEmpty()) {
            g.drawString(font, Tidepool.fit(font, habit, iw), ix, iy, T.muted(), false);
            iy += 11;
        }
        g.drawString(font, bond, ix, iy, bondColour, false);
        Tidepool.right(g, font, (s.reputation() > 0 ? "+" : "") + s.reputation(), x + w, iy, bondColour, false);
        iy += 10;
        Tidepool.relationBar(g, ix, iy, iw, s.reputation());
        iy += 8;
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.species.counts", s.befriended(), s.hunted()), iw), ix, iy, T.text(), false);
        iy += 10;
        g.drawString(font, Tidepool.fit(font, s.firstMetDay() < 0 ? Tidepool.tr("journal.species.long_ago")
                : Tidepool.tr("journal.species.met_day", s.firstMetDay() + 1), iw), ix, iy, T.muted(), false);
        iy += 10;
        drawStudy(g, s.study(), ix, iy, iw);
        // Under the card: what each first still pays, and a pointer to the notes.
        y = Math.max(y + ph + 6, iy + 14);
        if (body != null) y = drawGoodAt(g, body, x, y, w);
        if (body != null) y = drawOutline(g, body, s.pieces(), x, y, w);
        int left = dev.primordia.core.progress.StudyLadder.RUNGS - dev.primordia.core.progress.StudyLadder.count(s.study());
        if (left > 0) y = drawClipped(g, Tidepool.tr("journal.species.firsts_left", left), x, y, w, T.text(), pageBottom()) + 2;
        if (y + 10 <= pageBottom()) link(g, Tidepool.fit(font, Tidepool.tr("journal.species.notes_next") + " >", w), x, y, false, () -> turn(1));
    }

    /**
     * A met species' third page: where and when you last saw one, then your history with it, a dated line for each
     * first from the Chronicle, and the totals.
     */
    private void drawSpeciesHistory(GuiGraphics g, JournalPages.SpeciesRow s, int y) {
        int x = pageX(), w = pageW(), bottom = pageBottom();
        y = drawNote(g, dev.primordia.core.journal.JournalExtras.speciesKey(s.id()), y);
        y = section(g, Tidepool.tr("journal.species.history.last_seen"), "", y);
        var seen = s.seen();
        if (!seen.known()) {
            y = drawClipped(g, Tidepool.tr("journal.species.history.not_seen"), x, y, w, T.muted(), bottom) + 4;
        } else {
            var player = Minecraft.getInstance().player;
            String where;
            if (player != null && player.level().dimension().location().toString().equals(seen.dimension())) {
                double dx = seen.x() + 0.5 - player.getX(), dz = seen.z() + 0.5 - player.getZ();
                int dist = (int) Math.round(Math.hypot(dx, dz));
                where = dist < 16 ? Tidepool.tr("journal.species.history.here")
                        : Tidepool.tr("journal.species.history.where", dist, Tidepool.tr("journal.dir." + JournalPages.GoalPlace.heading(dx, dz).replace('-', '_')));
            } else {
                where = Tidepool.tr("journal.species.history.elsewhere");
            }
            y = fact(g, Tidepool.tr("journal.chronicle.day", seen.day() + 1), Tidepool.fit(font, where, w - 50), y, T.text());
            y = fact(g, Tidepool.tr("journal.species.history.days"), String.valueOf(seen.days()), y, T.text()) + 3;
        }
        y = section(g, Tidepool.tr("journal.species.history.yours"), "", y);
        boolean any = false;
        for (var e : snap.chronicle()) {
            if (!e.detail().equals(s.id())) continue;
            String what = switch (e.kind()) {
                case MET, BEFRIENDED, HUNTED, ALLIED, DOMINATED -> Tidepool.tr("journal.species.history." + e.kind().id);
                default -> null;
            };
            if (what == null) continue;
            if (y + 10 > bottom) return;
            Tidepool.icon(g, chronicleIcon(e.kind()), x, y - 1);
            g.drawString(font, Tidepool.fit(font, what, w - 60), x + 12, y, e.kind().small ? T.text() : T.dna(), false);
            Tidepool.right(g, font, Tidepool.tr("journal.chronicle.day", e.day() + 1), x + w, y, T.muted(), false);
            y += 11;
            any = true;
        }
        if (!any) y = drawClipped(g, s.firstMetDay() < 0 ? Tidepool.tr("journal.species.long_ago")
                : Tidepool.tr("journal.species.met_day", s.firstMetDay() + 1), x, y, w, T.muted(), bottom) + 1;
        y += 3;
        if (y + 22 > bottom) return;
        y = fact(g, Tidepool.tr("journal.species.history.befriended"), String.valueOf(s.befriended()), y, T.text());
        y = fact(g, Tidepool.tr("journal.species.history.hunted"), String.valueOf(s.hunted()), y, T.text());
        if (!s.pieces().isEmpty() && y + 11 <= bottom) fact(g, Tidepool.tr("journal.species.history.pieces"), String.valueOf(s.pieces().size()), y, T.text());
    }

    /** A met species' second page: field notes, each tier opening as you befriend more of them (Hunter's Journal style). */
    private void drawFieldNotes(GuiGraphics g, JournalPages.SpeciesRow s, dev.primordia.core.genome.Genome body, int y) {
        int x = pageX(), w = pageW();
        dev.primordia.core.progress.Diet diet = body == null ? null : dev.primordia.core.progress.Diet.of(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
        y = section(g, Tidepool.tr("journal.species.notes"), "", y);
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
            for (var pp : body.parts()) if (!dev.primordia.core.look.ApexLook.is(pp.partId())) parts.add(partName(pp.partId()));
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

    /** What this species' body would be good at, in work pips (Nest system design). */
    private int drawGoodAt(GuiGraphics g, dev.primordia.core.genome.Genome body, int x, int y, int w) {
        var good = dev.primordia.neoforge.client.ui.WorkPips.best(body);
        if (good.isEmpty() || y + 9 > pageBottom()) return y;
        if (dev.primordia.neoforge.client.ui.WorkPips.rowWidth(font, good) > w) good = good.subList(0, 1);
        dev.primordia.neoforge.client.ui.WorkPips.row(g, font, good, x, y, T.text(), dev.primordia.neoforge.client.ui.WorkPips.CARD_ON,
                dev.primordia.neoforge.client.ui.WorkPips.CARD_OFF);
        if (mouseX >= x && mouseX < x + w && mouseY >= y - 1 && mouseY < y + 9) studyTip = List.of(Tidepool.tr("work.good_at"), Tidepool.tr("work.tip"));
        return y + 12;
    }

    /**
     * The body outline (creature loot, step 2): one tile per part of the species' body, lit in its stamp's colour
     * (Taken red, Given green, Found sand) once you know it. Hover names the parts.
     */
    private int drawOutline(GuiGraphics g, dev.primordia.core.genome.Genome body, java.util.Map<String, String> pieces, int x, int y, int w) {
        var outline = dev.primordia.core.remains.BodyPieces.outline(body);
        if (outline.isEmpty() || y + 20 > pageBottom()) return y;
        int held = dev.primordia.core.remains.BodyPieces.held(outline, pieces);
        boolean done = held == outline.size();
        String label = done ? Tidepool.tr("journal.species.outline.done") : Tidepool.tr("journal.species.outline", held, outline.size());
        g.drawString(font, Tidepool.fit(font, label, w), x, y, done ? GOOD_INK : T.muted(), false);
        int ty = y + 10, dx = x;
        List<String> tip = new java.util.ArrayList<>();
        tip.add(Tidepool.tr("journal.species.outline.tip"));
        for (String part : outline) {
            if (dx + 9 > x + w) break;
            String stamp = pieces.get(part);
            int colour = stamp == null ? 0 : switch (stamp) {
                case "taken" -> BAD_INK;
                case "given" -> GOOD_INK;
                default -> Tidepool.SAND;
            };
            g.fill(dx, ty, dx + 8, ty + 8, T.rule());
            g.fill(dx + 1, ty + 1, dx + 7, ty + 7, stamp == null ? T.trough() : colour);
            tip.add((stamp == null ? "\u25CB " : "\u2714 ") + partName(part)
                    + (stamp == null ? "" : "  " + dev.primordia.core.remains.BodyPieces.Stamp.parse(stamp).map(st -> st.title).orElse("")));
            dx += 10;
        }
        if (mouseX >= x && mouseX < x + w && mouseY >= y - 1 && mouseY < ty + 9) studyTip = tip;
        return ty + 13;
    }

    private void tierLabel(GuiGraphics g, int y, boolean open, String label) {
        if (open) Tidepool.gem(g, "dna", pageX(), y + 1);
        else Tidepool.icon(g, "lock", pageX() - 1, y);
        g.drawString(font, Tidepool.fit(font, label, 34), pageX() + 10, y, open ? T.head() : T.muted(), false);
    }

    private int noteTier(GuiGraphics g, int y, boolean open, String label, String text, int lx, int lw) {
        tierLabel(g, y, open, label);
        int bottom = pageBottom();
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

    /** The parts list, filtered to one slot when a filter is chosen. */
    private static String slotFilter = "";
    private Tidepool.Rect filterBox;

    private List<JournalPages.PartRow> parts() {
        if (slotFilter.isEmpty()) return snap.parts();
        List<JournalPages.PartRow> out = new ArrayList<>();
        for (var p : snap.parts()) if (p.slot().equals(slotFilter)) out.add(p);
        return out.isEmpty() ? snap.parts() : out;
    }

    /** The slots that have parts, in the order the editor lists them. */
    private List<String> slots() {
        java.util.TreeSet<String> s = new java.util.TreeSet<>(Comparator.comparingInt((String id) -> dev.primordia.core.part.PartSlot.byId(id)
                .map(dev.primordia.core.part.PartSlot::ordinal).orElse(99)).thenComparing(id -> id));
        for (var p : snap.parts()) s.add(p.slot());
        return new ArrayList<>(s);
    }

    private void cycleFilter(int by) {
        List<String> all = new ArrayList<>();
        all.add("");
        all.addAll(slots());
        int i = Math.max(0, all.indexOf(slotFilter));
        slotFilter = all.get(Math.floorMod(i + by, all.size()));
        selected = 0;
        scroll = 0;
        page = 0;
        lastRow[tab.ordinal()] = 0;
    }

    /** The slot filter above the Parts grid: "< All slots >", clicked on either half to step through the slots. */
    private void drawFilter(GuiGraphics g) {
        int y = frame().y() + 27;
        String label = tab == Tab.CATALOGUE ? JournalCatalogue.filterName() : tab == Tab.SPECIES ? Tidepool.tr("journal.species.filter." + speciesFilter.id)
                : slotFilter.isEmpty() ? Tidepool.tr("journal.parts.filter.all") : slotName(slotFilter);
        int w = listW();
        filterBox = new Tidepool.Rect(listX(), y, w, 13);
        T.card(g, listX(), y, w, 13);
        g.drawString(font, "<", listX() + 4, y + 3, filterBox.contains(mouseX, mouseY) && mouseX < listX() + w / 2 ? T.head() : T.cardMuted(), false);
        g.drawString(font, ">", listX() + w - 9, y + 3, filterBox.contains(mouseX, mouseY) && mouseX >= listX() + w / 2 ? T.head() : T.cardMuted(), false);
        g.drawString(font, label, listX() + (w - font.width(label)) / 2, y + 3, T.cardText(), false);
    }

    /** Part ids on your body now. */
    private Set<String> wornIds() {
        Set<String> out = new HashSet<>();
        ClientForms.self().ifPresent(f -> f.genome.parts().forEach(pp -> out.add(pp.partId())));
        return out;
    }

    /** The parts as tiles: found ones on your body with a DNA gem, locked ones dark with a lock, the worn ones with a teal corner. */
    private void drawPartGrid(GuiGraphics g) {
        var parts = parts();
        var worn = wornIds();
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
            if (isNew(dev.primordia.core.journal.JournalExtras.partKey(p.id()))) newDot(g, x + 2, y + 2);
            if (worn.contains(p.id())) {
                for (int d = 0; d < 6; d++) g.fill(x + 2, y + TILE - 3 - d, x + 8 - d, y + TILE - 2 - d, 0xFF1F8A7C);
            }
            if (mouseX >= x && mouseX < x + TILE && mouseY >= y && mouseY < y + TILE)
                tileTip = partName(p.id()) + "  ·  " + slotName(p.slot()) + (worn.contains(p.id()) ? "  ·  " + Tidepool.tr("journal.parts.wearing_short") : "");
        }
        if (parts.size() > visibleRows()) {
            int track = listBottom() - listY();
            int total = (parts.size() + GRID_COLS - 1) / GRID_COLS, vis = visibleRows() / GRID_COLS;
            int thumb = Math.max(8, track * vis / total);
            int top = listY() + (track - thumb) * (scroll / GRID_COLS) / Math.max(1, total - vis);
            g.fill(spineX() - 3, top, spineX() - 1, top + thumb, T.rule());
        }
    }

    private static final String[] STAT_FMT = {"%+.0f", "%+.0f%%", "%+.1f", "%+.0f", "%+.0f", "%+.2f"};

    /** A stat value as the journal shows it: speed as a percentage of the base walk. */
    private static String statText(int i, double v) {
        return String.format(java.util.Locale.ROOT, STAT_FMT[i], i == 1 ? v / 0.22 * 100 : v);
    }

    /**
     * One part, on two pages. "What it does": your body wearing it, cost and complexity, one sentence on what it is
     * for, its stats against the part you wear in that slot, its abilities and any diet change. "Where to find": how it
     * is unlocked, the species you know that wear it, and how you found it.
     */
    private void drawPart(GuiGraphics g) {
        var all = parts();
        if (all.isEmpty()) {
            pager(g, pageX() + pageW());
            pageTitle(g, Tidepool.tr("journal.parts.list"), "");
            return;
        }
        JournalPages.PartRow p = all.get(Math.min(selected, all.size() - 1));
        looked(dev.primordia.core.journal.JournalExtras.partKey(p.id()));
        pager(g, pageX() + pageW(), Tidepool.tr("journal.parts.page.does"), Tidepool.tr("journal.parts.page.where"));
        int x = pageX(), w = pageW();
        int y = pageTitle(g, partName(p.id()), slotName(p.slot()));
        var def = dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(p.id()).orElse(null);
        if (page == 1) {
            drawPartWhere(g, p, def, y);
            return;
        }
        int ph = 50;
        T.card(g, x, y, w, ph);
        var body = specimen(p.id());
        if (body != null) {
            if (!p.found()) com.mojang.blaze3d.systems.RenderSystem.setShaderColor(0.16f, 0.13f, 0.11f, 1f);
            float yaw = dev.primordia.neoforge.client.ui.CreaturePortrait.FRONT + (net.minecraft.Util.getMillis() % 40_000L) * 360f / 40_000f;
            dev.primordia.neoforge.client.ui.CreaturePortrait.draw(g, body, x + 3, y + 3, x + w - 3, y + ph - 3, yaw, 12, true,
                    new dev.primordia.core.look.FaceInput(0, 0, body.name().hashCode(), false, false));
            if (!p.found()) com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        }
        y += ph + 4;
        int bottom = pageBottom();
        if (def == null) return;
        // DNA cost, complexity, found or not.
        Tidepool.icon(g, "dna", x, y - 1);
        g.drawString(font, String.valueOf(def.cost()), x + 11, y, T.text(), false);
        int cx = x + 16 + font.width(String.valueOf(def.cost()));
        Tidepool.icon(g, "complexity", cx, y - 1);
        g.drawString(font, String.valueOf(def.complexity()), cx + 11, y, T.text(), false);
        Tidepool.right(g, font, Tidepool.tr(p.found() ? "journal.parts.found" : "journal.parts.locked"), x + w, y, p.found() ? GOOD_INK : T.muted(), false);
        y += 12;
        // What it is for, in one sentence.
        String blurbKey = "primordia.ui.journal.parts.blurb." + p.id().replace(':', '.');
        String blurb = net.minecraft.client.resources.language.I18n.exists(blurbKey)
                ? net.minecraft.client.resources.language.I18n.get(blurbKey) : JournalPages.blurb(def);
        y = drawClipped(g, blurb, x, y, w, T.text(), bottom) + 3;
        // Against the part you wear in that slot.
        List<dev.primordia.core.part.PartDefinition> wearing = new ArrayList<>();
        for (String id : wornIds()) dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(id).ifPresent(wearing::add);
        var worn = JournalPages.worn(def, wearing);
        boolean wearingThis = wornIds().contains(p.id());
        if (y + 22 <= bottom) {
            String head = wearingThis ? Tidepool.tr("journal.parts.gives") : worn.map(o -> Tidepool.tr("journal.parts.against", partName(o.id())))
                    .orElse(Tidepool.tr("journal.parts.adds"));
            y = section(g, Tidepool.fit(font, head, w), "", y);
            var deltas = wearingThis ? JournalPages.compare(def, java.util.Optional.empty()) : JournalPages.compare(def, worn);
            cx = x;
            if (deltas.isEmpty()) g.drawString(font, Tidepool.tr("journal.parts.same"), x, y, T.muted(), false);
            for (var d : deltas) {
                int i = JournalPages.STATS.indexOf(d.stat());
                String text = statText(i, d.delta());
                int cw = font.width(text) + 12;
                if (cx + cw > x + w) { cx = x; y += 11; }
                Tidepool.icon(g, d.stat(), cx, y - 1);
                g.drawString(font, text, cx + 10, y, d.better() ? GOOD_INK : BAD_INK, false);
                cx += cw + 4;
            }
            y += 13;
        }
        // Each ability, the key it binds and what it does.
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
            Tidepool.gem(g, "coral", x, y + 1);
            y = drawClipped(g, text, x + 10, y, w - 10, T.text(), bottom) + 1;
        }
        if (!def.display().isNone() && y + 9 <= bottom) {
            String d = def.display().type();
            d = d.substring(d.indexOf(':') + 1);
            y = drawClipped(g, Tidepool.tr("journal.parts.display", Tidepool.tr("journal.parts.display." + d), def.display().power()), x, y, w, T.text(), bottom) + 1;
        }
        // A warning when wearing it would change what you eat.
        var self = ClientForms.self().map(f -> f.genome).orElse(null);
        if (def.diet() != dev.primordia.core.progress.Diet.NONE && self != null && y + 9 <= bottom) {
            var now = dev.primordia.core.progress.Diet.of(self, dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
            var after = dev.primordia.core.progress.Diet.of(specimen(p.id()) == null ? self : specimen(p.id()), dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
            if (after != now && after != dev.primordia.core.progress.Diet.NONE) {
                String icon = StatusScreen.dietIcon(after);
                if (icon != null) Tidepool.icon(g, icon, x, y - 1);
                drawClipped(g, Tidepool.tr("journal.parts.changes_diet", Tidepool.tr("diet." + after.id())), x + 11, y, w - 11, WARY_INK, bottom);
            }
        }
    }

    /** A part's second page: how to unlock it, the species you know that wear it, and how you found it. */
    private void drawPartWhere(GuiGraphics g, JournalPages.PartRow p, dev.primordia.core.part.PartDefinition def, int y) {
        int x = pageX(), w = pageW(), bottom = pageBottom();
        y = drawNote(g, dev.primordia.core.journal.JournalExtras.partKey(p.id()), y);
        if (p.found()) {
            Tidepool.gem(g, "dna", x, y + 1);
            y = drawClipped(g, Tidepool.tr("journal.parts.found_how", p.note()), x + 10, y, w - 10, GOOD_INK, bottom) + 1;
            for (var e : snap.chronicle())
                if (e.kind() == dev.primordia.core.journal.Chronicle.Kind.PART && e.subject().equals(p.id())) {
                    y = drawClipped(g, Tidepool.tr("journal.parts.found_day", e.day() + 1), x + 10, y, w - 10, T.muted(), bottom) + 1;
                    break;
                }
            boolean wearing = wornIds().contains(p.id());
            y = drawClipped(g, Tidepool.tr(wearing ? "journal.parts.wearing" : "journal.parts.use"), x, y, w, T.muted(), bottom) + 4;
        } else {
            y = section(g, Tidepool.tr("journal.parts.where"), "", y);
            Tidepool.gem(g, "sand", x + 1, y + 1);
            y = drawClipped(g, p.note(), x + 11, y, w - 11, T.text(), bottom) + 4;
        }
        // Seen on: species you know that wear this part, each a link to its entry.
        List<JournalPages.CatalogueEntry> wearers = new ArrayList<>();
        for (var e : catalogue()) {
            if (e.known() == JournalPages.Known.UNKNOWN || e.body().isEmpty()) continue;
            if (e.body().get().parts().stream().anyMatch(pp -> pp.partId().equals(p.id()))) wearers.add(e);
        }
        if (y + 24 > bottom) return;
        y = section(g, Tidepool.tr("journal.parts.seen_on"), wearers.isEmpty() ? "" : String.valueOf(wearers.size()), y);
        if (wearers.isEmpty()) {
            drawClipped(g, Tidepool.tr("journal.parts.seen_on.none"), x, y, w, T.muted(), bottom);
            return;
        }
        for (var e : wearers) {
            if (y + 20 > bottom) break;
            boolean met = e.known() == JournalPages.Known.MET;
            T.card(g, x, y, w, 20);
            portrait(g, e.body().get(), x + 2, y + 1, x + 24, y + 19, !met);
            g.drawString(font, Tidepool.fit(font, met ? e.name() : Tidepool.tr("journal.species.seen_title"), w - 60), x + 27, y + 2, T.cardText(), false);
            String where = e.biome().isEmpty() ? "" : e.biome();
            var row = snap.met(e.id());
            if (row.isPresent()) where = bandName(row.get().band()) + (where.isEmpty() ? "" : ", " + where);
            g.drawString(font, Tidepool.fit(font, where, w - 60), x + 27, y + 11, row.map(r -> bandColour(r.band())).orElse(T.cardMuted()), false);
            String id = e.id();
            link(g, ">", x + w - 5, y + 6, true, () -> showSpecies(id));
            y += 22;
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

    /** The mark the current stage leans toward ("Grazer" from "Grazer: 40 plants, 3 meat"). */
    private String leanMark() {
        int colon = snap.lean().indexOf(':');
        return colon < 0 ? snap.lean() : snap.lean().substring(0, colon);
    }

    /** "120 blocks north-east" on this level, or the dimension's name if it's elsewhere. */
    private String whereFromHere(JournalPages.NestRow n) {
        return whereFromHere(n.dimension(), n.x(), n.z());
    }

    static String whereFromHere(String dimension, int x, int z) {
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

    // ---- Pack: companions and Nests ----------------------------------------------------------------------------

    /**
     * One line of the Pack list: a group heading (With you, one of your Nests, or a place companions were left) or a
     * companion. {@code nest} is set on a Nest's heading, {@code dimension} on a left-behind group's heading.
     */
    private record PackItem(String heading, JournalPages.NestRow nest, String dimension, JournalPages.CompanionRow companion) {}

    /** Downed first, then the pack order (closest bond first, then by name). */
    private static final Comparator<JournalPages.CompanionRow> DOWNED_FIRST =
            Comparator.comparing((JournalPages.CompanionRow c) -> !c.downed()).thenComparing(JournalPages.CompanionRow.ORDER);

    /**
     * The Pack list in groups: the companions with you, then each Nest with those that live there, then companions
     * left in another dimension under where they were left.
     */
    private List<PackItem> packItems() {
        List<PackItem> out = new ArrayList<>();
        var comps = snap.companions();
        var nests = snap.nests();
        if (comps.isEmpty() && nests.isEmpty()) {
            out.add(new PackItem(Tidepool.tr("journal.pack.team"), null, TEAM_ROW, null));
            return out;
        }
        var player = Minecraft.getInstance().player;
        String here = player == null ? "" : player.level().dimension().location().toString();
        List<JournalPages.CompanionRow> with = new ArrayList<>();
        java.util.Map<Integer, List<JournalPages.CompanionRow>> atNest = new java.util.HashMap<>();
        java.util.Map<String, List<JournalPages.CompanionRow>> left = new java.util.TreeMap<>();
        for (var c : comps) {
            if (c.inPack() && (here.isEmpty() || c.dimension().equals(here))) { with.add(c); continue; }
            int best = -1;
            double bestDist = 0;
            for (int i = 0; i < nests.size(); i++) {
                var n = nests.get(i);
                if (!n.dimension().equals(c.dimension())) continue;
                double d = Math.hypot(n.x() - c.x(), n.z() - c.z());
                if (best < 0 || d < bestDist) { best = i; bestDist = d; }
            }
            if (!c.inPack() && best >= 0) atNest.computeIfAbsent(best, k -> new ArrayList<>()).add(c);
            else left.computeIfAbsent(c.dimension(), k -> new ArrayList<>()).add(c);
        }
        out.add(new PackItem(Tidepool.tr("journal.pack.with_you"), null, "", null));
        with.sort(DOWNED_FIRST);
        for (var c : with) out.add(new PackItem("", null, "", c));
        for (int i = 0; i < nests.size(); i++) {
            var n = nests.get(i);
            out.add(new PackItem(Tidepool.tr(n.home() ? "journal.nests.home" : "journal.nests.nest"), n, "", null));
            var group = new ArrayList<>(atNest.getOrDefault(i, List.of()));
            group.sort(DOWNED_FIRST);
            for (var c : group) out.add(new PackItem("", null, "", c));
        }
        for (var e : left.entrySet()) {
            out.add(new PackItem(Tidepool.tr("journal.pack.left_in", dimensionName(e.getKey())), null, e.getKey(), null));
            var group = new ArrayList<>(e.getValue());
            group.sort(DOWNED_FIRST);
            for (var c : group) out.add(new PackItem("", null, "", c));
        }
        // Your team, last: the old Team screen folded into the Pack page (cohesion design, proposal D).
        out.add(new PackItem(Tidepool.tr("journal.pack.team"), null, TEAM_ROW, null));
        return out;
    }

    /** The Pack page's team row is marked by this in place of a dimension. */
    private static final String TEAM_ROW = "#team";
    private boolean teamAsked;

    /** Your team: its members with level and state, and a way to leave (was the Team screen on K). */
    private void drawTeam(GuiGraphics g) {
        if (!teamAsked) {
            teamAsked = true;
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(dev.primordia.neoforge.network.TeamActionPayload.refresh());
        }
        var info = TeamScreen.last;
        int y = pageTitle(g, info.inTeam() && !info.name().isEmpty() ? info.name() : Tidepool.tr(info.inTeam() ? "team.title" : "team.title_none"),
                info.inTeam() ? Tidepool.tr("team.count", info.members().size(), info.maxSize()) : "");
        if (!info.inTeam()) {
            for (String line : Tidepool.tr(info.scoreboard() ? "team.help_scoreboard" : "team.help").split("\n"))
                y = drawWrapped(g, line, pageX(), y, pageW(), T.text()) + 2;
            return;
        }
        for (var m : info.members()) {
            if (y + 20 > frame().bottom() - 30) break;
            int ink = m.downed() ? BAD_INK : T.text();
            String tag = (m.leader() ? " " + Tidepool.tr("team.leader_tag") : "") + (m.self() ? " " + Tidepool.tr("team.you") : "");
            g.drawString(font, Tidepool.fit(font, m.name() + tag, pageW() - 40), pageX(), y, ink, false);
            Tidepool.right(g, font, Tidepool.tr("level_short", m.level()), pageX() + pageW(), y, T.head(), false);
            g.drawString(font, Tidepool.fit(font, m.state(), pageW()), pageX(), y + 10, m.downed() ? BAD_INK : T.muted(), false);
            y += 22;
        }
        link(g, Tidepool.tr("team.open_menu"), pageX() + pageW(), frame().bottom() - 28, true,
                () -> minecraft.setScreen(new TeamScreen()));
        if (!info.scoreboard())
            link(g, Tidepool.tr("team.leave"), pageX(), frame().bottom() - 28, false,
                    () -> minecraft.setScreen(new TeamScreen())); // the team menu says what leaving costs before it is done
    }

    /** A group heading, or a companion with a small portrait, its bond tier, a health bar and a "wants" mark. */
    private void drawPackRow(GuiGraphics g, PackItem it, int y, boolean sel) {
        int x = listX(), w = listW();
        if (it.companion() == null) {
            String right = it.nest() != null ? whereFromHere(it.nest())
                    : it.dimension().isEmpty() ? it.heading().isEmpty() ? "" : snap.companions().stream().filter(JournalPages.CompanionRow::inPack).count()
                    + "/" + snap.progress().packSlots() : "";
            int rw = right.isEmpty() ? 0 : font.width(right) + 6;
            String title = Tidepool.fit(font, it.heading(), w - rw);
            g.drawString(font, Tidepool.title(title), x, y + 6, sel ? T.cardText() : T.head(), false);
            int tw = font.width(Tidepool.title(title));
            if (w - rw > tw + 8) g.fill(x + tw + 5, y + 10, x + w - rw, y + 11, T.rule());
            if (!right.isEmpty()) Tidepool.right(g, font, right, x + w, y + 6, T.muted(), false);
            return;
        }
        var c = it.companion();
        c.body().ifPresent(b -> portrait(g, b, x, y, x + 18, y + 19, false));
        int tx = x + 21, tw = w - 21 - 38;
        g.drawString(font, Tidepool.fit(font, c.name(), tw), tx, y + 2, c.loaded() ? rowText(sel) : T.muted(), false);
        String sub = c.downed() ? Tidepool.tr("journal.pack.downed") : Tidepool.tr("journal.pack.tier." + c.tier().id());
        g.drawString(font, Tidepool.fit(font, sub, tw), tx, y + 11, c.downed() ? BAD_INK : T.dna(), false);
        if (c.loaded() && c.maxHealth() > 0)
            T.bar(g, x + w - 34, y + 3, 34, c.health() / c.maxHealth(), c.health() < c.maxHealth() / 3 ? BAD_INK : GOOD_INK);
        if (!c.want().isEmpty()) {
            g.fill(x + w - 34, y + 12, x + w - 29, y + 17, WARY_INK);
            g.drawString(font, Tidepool.tr("journal.pack.wants_mark"), x + w - 27, y + 11, WARY_INK, false);
        }
    }

    private void drawPack(GuiGraphics g) {
        var items = packItems();
        if (items.isEmpty() || selected >= items.size()) {
            pager(g, pageX() + pageW());
            return;
        }
        PackItem it = items.get(selected);
        if (it.companion() != null) { drawCompanion(g, it.companion()); return; }
        pager(g, pageX() + pageW());
        if (it.nest() != null) { drawNest(g, it.nest()); return; }
        if (TEAM_ROW.equals(it.dimension())) { drawTeam(g); return; }
        if (!it.dimension().isEmpty()) {
            int y = pageTitle(g, it.heading(), "");
            drawWrapped(g, Tidepool.tr("journal.pack.left_text", dimensionName(it.dimension())), pageX(), y, pageW(), T.text());
            return;
        }
        // With you: the pack's slots and how to grow them.
        long inPack = snap.companions().stream().filter(JournalPages.CompanionRow::inPack).count();
        int y = pageTitle(g, Tidepool.tr("journal.pack.with_you"), Tidepool.tr("journal.pack.slots", inPack, snap.progress().packSlots()));
        int slots = snap.progress().packSlots();
        int sw = Math.min(30, (pageW() - (slots - 1) * 3) / Math.max(1, slots));
        for (int i = 0; i < slots; i++) {
            int sx = pageX() + i * (sw + 3);
            if (i < inPack) T.cardSelected(g, sx, y, sw, 12);
            else T.card(g, sx, y, sw, 12);
        }
        y += 18;
        drawWrapped(g, Tidepool.tr(snap.companions().isEmpty() ? "journal.pack.empty" : "journal.pack.with_you_text"), pageX(), y, pageW(), T.text());
    }

    /** One of your Nests: where it is, which way and how far, and who lives there. The rest is on the Nest's own Nests tab. */
    private void drawNest(GuiGraphics g, JournalPages.NestRow n) {
        int y = pageTitle(g, Tidepool.tr(n.home() ? "journal.nests.home" : "journal.nests.nest"), dimensionName(n.dimension()));
        y = fact(g, Tidepool.tr("journal.nests.at"), n.x() + ", " + n.y() + ", " + n.z(), y, T.text());
        y = fact(g, Tidepool.tr("journal.nests.from_here"), whereFromHere(n), y, T.text());
        y = fact(g, Tidepool.tr("journal.nests.level"), Tidepool.tr("journal.nests.level_value", n.level(), n.radius()), y, T.text());
        y = fact(g, Tidepool.tr("journal.nests.living"), n.residents().size() + " / " + n.residentCapacity(), y, T.text());
        if (!n.residents().isEmpty()) {
            y = drawClipped(g, String.join(", ", n.residents()), pageX(), y, pageW(), T.dna(), pageBottom()) + 2;
        }
        y += 3;
        g.fill(pageX(), y, pageX() + pageW(), y + 1, T.rule());
        y += 5;
        drawClipped(g, Tidepool.tr(n.home() ? "journal.nests.home_note" : "journal.nests.note"), pageX(), y, pageW(), T.muted(), pageBottom());
    }

    /**
     * One companion, on two pages. "Now": its portrait, order, job, health and where it is, then the one thing you can
     * act on (its care request, with time left and reward), then its bond as five named tiers. "Body": its stats, what
     * each ability does for you, what it likes, and a link to its kind in the catalogue.
     */
    private void drawCompanion(GuiGraphics g, JournalPages.CompanionRow c) {
        pager(g, pageX() + pageW(), Tidepool.tr("journal.pack.page.now"), Tidepool.tr("journal.pack.page.body"));
        var body = c.body().orElse(null);
        int x = pageX(), w = pageW();
        int y = pageTitle(g, c.name(), body == null ? "" : Tidepool.fit(font, body.name(), w / 2));
        if (page == 1) {
            drawCompanionBody(g, c, body, y);
            return;
        }
        int ph = 58, pw = 80;
        T.card(g, x, y, pw, ph);
        if (body != null) {
            float yaw = dev.primordia.neoforge.client.ui.CreaturePortrait.FRONT + (net.minecraft.Util.getMillis() % 40_000L) * 360f / 40_000f;
            dev.primordia.neoforge.client.ui.CreaturePortrait.draw(g, body, x + 3, y + 3, x + pw - 3, y + ph - 3, yaw, 12, true,
                    new dev.primordia.core.look.FaceInput(0, 0, c.id().hashCode(), c.downed(), false));
        }
        int ix = x + pw + 6, iw = x + w - ix, iy = y + 1;
        String orderIcon = switch (c.order()) { case "follow", "hunt", "stay" -> "order_" + c.order(); default -> "food"; };
        Tidepool.icon(g, orderIcon, ix, iy - 1);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.pack.order." + c.order()), iw - 11), ix + 11, iy, T.text(), false);
        iy += 11;
        Tidepool.icon(g, "role_" + (c.job().equals("idle") ? "idle" : c.job()), ix, iy - 1);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.pack.job." + c.job()), iw - 11), ix + 11, iy, c.job().equals("idle") ? T.muted() : T.text(), false);
        iy += 11;
        if (c.downed()) {
            Tidepool.icon(g, "downed", ix, iy - 1);
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.pack.downed"), iw - 11), ix + 11, iy, BAD_INK, false);
            iy += 11;
        } else if (c.loaded() && c.maxHealth() > 0) {
            Tidepool.icon(g, "health", ix, iy - 1);
            String hp = Tidepool.number(Math.round(c.health())) + "/" + Tidepool.number(Math.round(c.maxHealth()));
            T.bar(g, ix + 11, iy + 2, iw - 13 - font.width(hp), c.health() / c.maxHealth(), c.health() < c.maxHealth() / 3 ? BAD_INK : GOOD_INK);
            Tidepool.right(g, font, hp, ix + iw, iy, T.text(), false);
            iy += 11;
        } else {
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.pack.far"), iw), ix, iy, T.muted(), false);
            iy += 11;
        }
        g.drawString(font, Tidepool.fit(font, whereFromHere(c.dimension(), c.x(), c.z()), iw), ix, iy, T.muted(), false);
        y += ph + 4;

        // Wants: the one thing to act on.
        String favName = c.favourite().isEmpty() ? "" : net.minecraft.core.registries.BuiltInRegistries.ITEM
                .get(net.minecraft.resources.ResourceLocation.parse(c.favourite())).getDescription().getString();
        if (!c.want().isEmpty()) {
            T.cardSelected(g, x, y, w, 24);
            if (c.want().equals("favourite") && !c.favourite().isEmpty())
                g.renderItem(new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM
                        .get(net.minecraft.resources.ResourceLocation.parse(c.favourite()))), x + 4, y + 4);
            else Tidepool.icon(g, "heart_social", x + 7, y + 7);
            String left = c.wantSecs() > 0 ? Tidepool.tr("journal.pack.want_left_short", (c.wantSecs() + 59) / 60) : "";
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.pack.want_short." + c.want(), favName), w - 30 - font.width(left)), x + 24, y + 3, WARY_INK, false);
            if (!left.isEmpty()) Tidepool.right(g, font, left, x + w - 4, y + 3, T.cardMuted(), false);
            String reward = Tidepool.tr("journal.pack.want_reward", dev.primordia.core.companion.Bond.WANT_GAIN);
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.pack.want_how." + c.want()), w - 34 - font.width(reward)), x + 24, y + 13, T.cardMuted(), false);
            Tidepool.right(g, font, reward, x + w - 4, y + 13, GOOD_INK, false);
            y += 27;
        } else {
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.pack.no_want"), w), x, y, T.muted(), false);
            y += 12;
        }

        // Bond: five segments named by tier, and what it gives now.
        var tier = c.tier();
        y = section(g, Tidepool.tr("journal.pack.bond"), c.bond() + " / " + dev.primordia.core.companion.Bond.MAX, y);
        var tiers = dev.primordia.core.companion.Bond.Tier.values();
        int segW = (w - (tiers.length - 1) * 2) / tiers.length;
        for (int i = 0; i < tiers.length; i++) {
            int sx = x + i * (segW + 2);
            int from = tiers[i].from, to = i + 1 < tiers.length ? tiers[i + 1].from : dev.primordia.core.companion.Bond.MAX + 1;
            double fill = to <= from ? (c.bond() >= from ? 1 : 0) : Math.max(0, Math.min(1, (c.bond() - from + 1) / (double) (to - from)));
            T.bar(g, sx, y, segW, fill, i == tier.ordinal() ? T.dna() : GOOD_INK);
            String name = Tidepool.fit(font, Tidepool.tr("journal.pack.tier." + tiers[i].id()), segW);
            g.drawString(font, name, sx + (segW - font.width(name)) / 2, y + 7, i == tier.ordinal() ? T.text() : T.muted(), false);
        }
        y += 19;
        int pct = (int) Math.round(dev.primordia.core.companion.Bond.MAX_STAT_BONUS * 100 * c.bond() / dev.primordia.core.companion.Bond.MAX);
        int hold = (int) Math.round(dev.primordia.core.companion.Bond.HOLD_ON_CHANCE[tier.ordinal()] * 100);
        String gives = hold > 0 ? Tidepool.tr("journal.pack.gives_hold", pct, hold) : Tidepool.tr("journal.pack.gives", pct);
        if (tier != dev.primordia.core.companion.Bond.Tier.WARY) // what this tier unlocks in a fight (plan A4)
            gives += " " + Tidepool.tr("journal.pack.in_fight", dev.primordia.core.companion.BondPerks.describe(tier));
        if (tier.ordinal() + 1 < tiers.length) {
            var next = tiers[tier.ordinal() + 1];
            gives += " " + Tidepool.tr("journal.pack.next", Tidepool.tr("journal.pack.tier." + next.id()), next.from - c.bond());
        }
        drawClipped(g, gives, x, y, w, T.text(), pageBottom());
    }

    /** A companion's second page: stats, what its abilities do for you, what it likes, and its kind. */
    private void drawCompanionBody(GuiGraphics g, JournalPages.CompanionRow c, dev.primordia.core.genome.Genome body, int y) {
        int x = pageX(), w = pageW(), bottom = pageBottom();
        if (body == null) {
            drawWrapped(g, Tidepool.tr("journal.pack.far"), x, y, w, T.muted());
            return;
        }
        var profile = dev.primordia.core.part.StatCalculator.profile(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
        y = statChips(g, profile.stats(), x, y, w) + 3;
        // Its signature move (plan A2): set by its body, the one it opens with when you point the whistle.
        var sig = dev.primordia.core.companion.SignatureMoves.of(dev.primordia.core.companion.MoveRules.Body.of(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE));
        y = section(g, Tidepool.tr("journal.pack.signature"), sig.displayName, y);
        y = drawClipped(g, sig.effect.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + sig.effect.substring(1) + ".", x, y, w, T.text(), bottom - 36) + 2;
        // What it can do, for you as a companion.
        y = section(g, Tidepool.tr("journal.pack.can_do"), "", y);
        List<String> abilities = new ArrayList<>(profile.abilities());
        java.util.Collections.sort(abilities);
        if (abilities.isEmpty()) {
            g.drawString(font, Tidepool.tr("journal.pack.no_abilities"), x, y, T.muted(), false);
            y += 11;
        }
        for (String a : abilities) {
            if (y + 9 > bottom - 36) break;
            var ab = dev.primordia.core.companion.Abilities.REGISTRY.get(a).orElse(null);
            String name = ab != null ? ab.name() : a.substring(a.indexOf(':') + 1).replace('_', ' ');
            Tidepool.gem(g, "coral", x, y + 1);
            y = drawClipped(g, name + ": " + (ab != null ? ab.description() : ""), x + 10, y, w - 10, T.text(), bottom - 36);
        }
        y += 2;
        // Likes: its favourite food and the displays its kind answers best.
        if (y + 16 <= bottom - 22) {
            int lx = x;
            g.drawString(font, Tidepool.tr("journal.species.likes"), lx, y + 4, T.muted(), false);
            lx += font.width(Tidepool.tr("journal.species.likes")) + 4;
            if (!c.favourite().isEmpty()) {
                g.renderItem(new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM
                        .get(net.minecraft.resources.ResourceLocation.parse(c.favourite()))), lx, y);
                lx += 18;
            }
            var diet = dev.primordia.core.progress.Diet.of(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
            var taste = dev.primordia.core.social.Taste.generate(body.id().getMostSignificantBits() ^ body.id().getLeastSignificantBits(),
                    dev.primordia.core.social.SocialRules.powers(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE), diet);
            for (var d : taste.likes()) {
                if (lx + 16 > x + w) break;
                Tidepool.glyph(g, "display_" + d.name().toLowerCase(java.util.Locale.ROOT), lx, y);
                lx += 17;
            }
            y += 18;
        }
        // Its kind: a card that opens its species entry.
        var kind = catalogue().stream().filter(e -> e.body().map(b -> b.id().equals(body.id())).orElse(false)
                || e.known() != JournalPages.Known.UNKNOWN && e.name().equals(body.name())).findFirst();
        if (kind.isPresent() && y + 20 <= bottom) {
            var e = kind.get();
            T.card(g, x, y, w, 20);
            portrait(g, body, x + 2, y + 1, x + 24, y + 19, false);
            g.drawString(font, Tidepool.fit(font, e.name().isEmpty() ? body.name() : e.name(), w - 80), x + 27, y + 2, T.cardText(), false);
            var row = snap.met(e.id());
            String standing = row.map(r -> r.bond().isEmpty() ? bandName(r.band()) : bondName(r.bond())).orElse(Tidepool.tr("journal.pack.its_kind"));
            g.drawString(font, Tidepool.fit(font, standing, w - 80), x + 27, y + 11, row.map(r -> bandColour(r.band())).orElse(T.cardMuted()), false);
            String id = e.id();
            link(g, Tidepool.tr("journal.link.species"), x + w - 5, y + 6, true, () -> showSpecies(id));
        }
    }


    /** The six stats as shown on cards: health, speed (against a plain walker), attack, armour, senses, jump. */
    public static String[] statValues(dev.primordia.core.part.Stats st) {
        double speedPct = (st.speed() / 0.22 - 1) * 100;
        return new String[]{
                String.format(java.util.Locale.ROOT, "%.0f", Math.max(8, Math.min(60, st.health()))),
                String.format(java.util.Locale.ROOT, "%+.0f%%", Math.max(-40, Math.min(60, speedPct))),
                String.format(java.util.Locale.ROOT, "%.1f", Math.max(1, st.attack())),
                String.format(java.util.Locale.ROOT, "%.0f", st.defence()),
                String.format(java.util.Locale.ROOT, "%.0f", st.perception()),
                String.format(java.util.Locale.ROOT, "%.2f", st.jump())};
    }

    /** Six stat chips in two columns; returns the y under them. */
    private int statChips(GuiGraphics g, dev.primordia.core.part.Stats st, int x, int y, int w) {
        String[] shown = statValues(st);
        List<JournalPages.Chip> chips = new ArrayList<>();
        for (int i = 0; i < 6; i++) chips.add(new JournalPages.Chip(STAT_ICON[i], STAT_ICON[i], shown[i]));
        return chips(g, chips, x, y, w, "stat.");
    }

    /** Chips in two columns of three: icon, label and value. Labels are lang keys under {@code prefix}. */
    private int chips(GuiGraphics g, List<JournalPages.Chip> chips, int x, int y, int w, String prefix) {
        int cw = (w - 3) / 2;
        for (int i = 0; i < chips.size(); i++) {
            var c = chips.get(i);
            int cx = x + (i % 2) * (cw + 3), cy = y + (i / 2) * 13;
            T.card(g, cx, cy, cw, 12);
            Tidepool.icon(g, c.icon(), cx + 2, cy + 1);
            g.drawString(font, Tidepool.fit(font, Tidepool.tr(prefix + c.label()), cw - 14 - font.width(c.value()) - 4), cx + 13, cy + 2, T.cardMuted(), false);
            Tidepool.right(g, font, c.value(), cx + cw - 3, cy + 2, T.cardText(), false);
        }
        return y + (chips.size() + 1) / 2 * 13;
    }

    /** One finished stage: its mark, the body at that moment, what earned it and what it did next. */
    private void drawLineage(GuiGraphics g) {
        List<JournalPages.LineageRow> rows = snap.lineage();
        int selected = this.selected - LINEAGE_ROWS; // the first rows are the chronicle, the bodies and the records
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

    // ---- the chronicle: the player's own story, a dated line for each first ---------------------------------------

    /** One chronicle line as a sentence. */
    private static String chronicleText(dev.primordia.core.journal.Chronicle.Entry e) {
        String key = "journal.chronicle." + e.kind().id;
        return switch (e.kind()) {
            case PART -> Tidepool.tr(key, partName(e.subject()));
            case FELL -> e.subject().startsWith("cause:") ? Tidepool.tr("journal.chronicle.fell." + e.subject().substring(6)) : Tidepool.tr(key, e.subject());
            case FOUNDED -> Tidepool.tr(key + (e.detail().equals("town") ? ".town" : ".tribe"), e.subject());
            case RIVAL -> Tidepool.tr(key + (List.of("raid", "trade", "trials").contains(e.detail()) ? "." + e.detail() : ""), e.subject());
            case CITY -> Tidepool.tr(key, e.subject(), e.detail());
            case BEAST -> Tidepool.tr(key + (List.of("alpha", "giant", "apex").contains(e.detail()) ? "." + e.detail() : ""), e.subject());
            case LOST -> e.detail().isEmpty() ? Tidepool.tr(key, e.subject()) : Tidepool.tr("journal.chronicle.lost_named", e.subject(), e.detail());
            case STAGE -> Tidepool.tr(key, stageTitle(e.subject()), e.detail());
            case EVOLVED -> Tidepool.tr(key, e.subject(), e.detail());
            default -> Tidepool.tr(key, e.subject());
        };
    }

    /** Where a chronicle line leads when clicked: its species or its part. Null for a line that leads nowhere. */
    private Runnable chronicleGo(dev.primordia.core.journal.Chronicle.Entry e) {
        return switch (e.kind()) {
            case MET, BEFRIENDED, HUNTED, ALLIED, DOMINATED ->
                    catalogue().stream().anyMatch(c -> c.id().equals(e.detail())) ? () -> showSpecies(e.detail()) : null;
            case PART -> snap.parts().stream().anyMatch(p -> p.id().equals(e.subject())) ? () -> showPart(e.subject()) : null;
            default -> null;
        };
    }

    /** The icon in front of a chronicle line. */
    private static String chronicleIcon(dev.primordia.core.journal.Chronicle.Kind k) {
        return switch (k) {
            case MET -> "senses";
            case BEFRIENDED, ALLIED -> "heart_social";
            case HUNTED, DOMINATED -> "attack";
            case PART, EVOLVED -> "parts";
            case LEVEL -> "level";
            case MILESTONE, STAGE -> "dna";
            case FELL, LOST -> "downed";
            case FOUNDED, RIVAL, CITY -> "level";
            case BEAST -> "attack";
        };
    }

    /** Which lines the Chronicle page shows; kept while the game runs. */
    private static dev.primordia.core.journal.Chronicle.Group chronicleGroup = dev.primordia.core.journal.Chronicle.Group.ALL;
    /** When the story was last copied, for the "Copied" word. */
    private long copiedAt = -10_000;

    /** The story as plain text, oldest day first, to paste anywhere: a title, then each day and its lines. */
    private String storyText(List<dev.primordia.core.journal.Chronicle.Entry> lines) {
        StringBuilder out = new StringBuilder();
        String name = ClientForms.self().map(f -> f.genome.name()).orElse("");
        out.append(name.isEmpty() ? Tidepool.tr("journal.chronicle.title") : Tidepool.tr("journal.chronicle.story_of", name)).append('\n');
        long day = -1;
        for (var e : lines) {
            if (e.day() != day) {
                day = e.day();
                out.append('\n').append(Tidepool.tr("journal.chronicle.day", day + 1)).append('\n');
            }
            out.append("  ").append(chronicleText(e)).append('\n');
        }
        return out.toString();
    }

    /** Arrows and "2 / 5" at the foot of the right leaf, for an entry with any number of unnamed pages. */
    private void pagerCount(GuiGraphics g, int right, int count) {
        pageCount = Math.max(1, count);
        pagePrev = pageNext = null;
        page = Math.max(0, Math.min(page, pageCount - 1));
        if (pageCount < 2) return;
        int y = frame().bottom() - 19, x = right;
        pageNext = button(g, ">", x -= 13, y, 13);
        String num = (page + 1) + " / " + pageCount;
        x -= font.width(num) + 4;
        g.drawString(font, num, x, y + 3, T.muted(), false);
        pagePrev = button(g, "<", x -= 15, y, 13);
    }

    /**
     * The chronicle, newest day first: a heading for each day, then that day's lines. A line too long for the page
     * is cut and shows whole when pointed at.
     */
    private void drawChronicle(GuiGraphics g) {
        looked(dev.primordia.core.journal.JournalExtras.CHRONICLE);
        var shown = dev.primordia.core.journal.Chronicle.only(snap.chronicle(), chronicleGroup);
        var days = dev.primordia.core.journal.Chronicle.byDay(shown);
        int top = frame().y() + 12 + 16, fit = Math.max(4, (pageBottom() - top) / 10);
        var pages = dev.primordia.core.journal.Chronicle.pages(days, fit);
        pagerCount(g, pageX() + pageW(), pages.size());
        int y = pageTitle(g, Tidepool.tr("journal.chronicle.title"), "");
        if (!snap.chronicle().isEmpty()) {
            // On the title line: which lines are shown, clicked to step through the groups. At the foot: copy as text.
            link(g, Tidepool.tr("journal.chronicle.group." + chronicleGroup.id, shown.size()), pageX() + pageW(), frame().y() + 14, true, () -> {
                var all = dev.primordia.core.journal.Chronicle.Group.values();
                chronicleGroup = all[(chronicleGroup.ordinal() + 1) % all.length];
                page = 0;
            });
            boolean copied = net.minecraft.Util.getMillis() - copiedAt < 2000;
            if (!shown.isEmpty()) link(g, Tidepool.tr(copied ? "journal.chronicle.copied" : "journal.chronicle.copy"), pageX(), frame().bottom() - 16, false, () -> {
                Minecraft.getInstance().keyboardHandler.setClipboard(storyText(shown));
                copiedAt = net.minecraft.Util.getMillis();
            });
        }
        if (pages.isEmpty()) {
            drawWrapped(g, Tidepool.tr(snap.chronicle().isEmpty() ? "journal.chronicle.empty" : "journal.chronicle.group.none"), pageX(), y, pageW(), T.muted());
            return;
        }
        String tip = null;
        for (var line : pages.get(page)) {
            if (line.entry() == null) {
                g.drawString(font, Tidepool.tr(line.continued() ? "journal.chronicle.day_more" : "journal.chronicle.day", line.day() + 1), pageX(), y, T.muted(), false);
                g.fill(pageX() + font.width(Tidepool.tr(line.continued() ? "journal.chronicle.day_more" : "journal.chronicle.day", line.day() + 1)) + 4, y + 4, pageX() + pageW(), y + 5, T.rule());
            } else {
                String text = chronicleText(line.entry());
                Tidepool.icon(g, chronicleIcon(line.entry().kind()), pageX(), y - 1);
                Runnable go = chronicleGo(line.entry());
                boolean over = go != null && hover(mouseX, mouseY, pageX(), y - 1, pageW(), 10);
                g.drawString(font, Tidepool.fit(font, text, pageW() - 12), pageX() + 12, y, over ? LINK_INK : line.entry().kind().small ? T.text() : T.dna(), false);
                if (go != null) links.add(new Link(new Tidepool.Rect(pageX(), y - 1, pageW(), 10), go));
                if (font.width(text) > pageW() - 12 && hover(mouseX, mouseY, pageX(), y - 1, pageW(), 10)) tip = text;
            }
            y += 10;
        }
        if (tip != null) T.tooltip(g, font, List.of(tip), mouseX, mouseY, width, height);
    }

    // ---- the bodies worn: how the creature changed ----------------------------------------------------------------

    /**
     * Every body the player has worn, one to a page, the newest first: the body on a stand, its generation and day,
     * and the parts it gained and lost against the body before.
     */
    private void drawBodies(GuiGraphics g) {
        var bodies = snap.bodies();
        pagerCount(g, pageX() + pageW(), bodies.size());
        if (bodies.isEmpty()) {
            int y = pageTitle(g, Tidepool.tr("journal.bodies.title"), "");
            drawWrapped(g, Tidepool.tr("journal.bodies.empty"), pageX(), y, pageW(), T.muted());
            return;
        }
        int at = bodies.size() - 1 - page; // page 1 is the body worn now
        var e = bodies.get(at);
        int x = pageX(), w = pageW(), bottom = pageBottom();
        int y = pageTitle(g, e.body().name().isEmpty() ? Tidepool.tr("journal.bodies.title") : e.body().name(),
                Tidepool.tr(page == 0 ? "journal.bodies.now" : "journal.chronicle.day", e.day() + 1));
        int boxH = 70;
        T.card(g, x, y, w, boxH);
        float yaw = dev.primordia.neoforge.client.ui.CreaturePortrait.FRONT + (net.minecraft.Util.getMillis() % 40_000L) * 360f / 40_000f;
        dev.primordia.neoforge.client.ui.CreaturePortrait.draw(g, e.body(), x + 3, y + 3, x + w - 3, y + boxH - 3, yaw, 12, true,
                new dev.primordia.core.look.FaceInput(0, 0, e.body().name().hashCode(), false, false));
        y += boxH + 4;
        y = fact(g, Tidepool.tr("journal.lineage.generation"), String.valueOf(e.body().generation()), y, T.text());
        y = fact(g, Tidepool.tr("journal.lineage.day"), String.valueOf(e.day() + 1), y, T.text());
        y = fact(g, Tidepool.tr("journal.bodies.parts"), String.valueOf(e.body().parts().size()), y, T.text()) + 2;
        if (at == 0) {
            drawClipped(g, Tidepool.tr("journal.bodies.first"), x, y, w, T.muted(), bottom);
            return;
        }
        var change = dev.primordia.core.journal.BodyHistory.diff(bodies.get(at - 1).body(), e.body());
        if (change.none()) {
            drawClipped(g, Tidepool.tr("journal.bodies.reshaped"), x, y, w, T.muted(), bottom);
            return;
        }
        if (!change.gained().isEmpty()) y = drawClipped(g, Tidepool.tr("journal.bodies.gained", partNames(change.gained())), x, y, w, GOOD_INK, bottom) + 1;
        if (!change.lost().isEmpty()) drawClipped(g, Tidepool.tr("journal.bodies.lost", partNames(change.lost())), x, y, w, BAD_INK, bottom);
    }

    /** Part ids as names in a row: "Fangs, Big Feet x2". */
    private static String partNames(List<String> ids) {
        java.util.LinkedHashMap<String, Integer> n = new java.util.LinkedHashMap<>();
        for (String id : ids) n.merge(partName(id), 1, Integer::sum);
        List<String> out = new ArrayList<>();
        n.forEach((name, k) -> out.add(k > 1 ? name + " x" + k : name));
        return String.join(", ", out);
    }

    // ---- Records: the player's totals and the species that stand out ---------------------------------------------

    /** Rows of the Lineage list that come before the marks: the Chronicle, Your bodies and Records. */
    private static final int LINEAGE_ROWS = 3;

    private void drawRecords(GuiGraphics g) {
        var rows = JournalPages.records(snap);
        int top = frame().y() + 12 + 16, fit = Math.max(4, (pageBottom() - top) / 11);
        pagerCount(g, pageX() + pageW(), (rows.size() + fit - 1) / fit);
        int y = pageTitle(g, Tidepool.tr("journal.records.title"), "");
        for (int i = page * fit; i < rows.size() && i < (page + 1) * fit; i++) {
            var r = rows.get(i);
            String label = Tidepool.tr("journal.records." + r.key());
            y = fact(g, label, Tidepool.fit(font, r.value(), pageW() - font.width(label) - 8), y, T.text());
        }
    }

    // ---- Search: one box over the whole book ------------------------------------------------------------------

    /** What is typed in the search box; kept while the game runs, so the journal reopens on the same search. */
    private static String query = "";
    private static final int QUERY_MAX = 32, HITS_MAX = 60;

    /** A hit and what opening it does. */
    private record Found(dev.primordia.core.journal.JournalSearch.Hit hit, Runnable go) {}

    /** The hits for {@link #query}, kept until the query changes. */
    private List<Found> foundList;
    private String foundFor;

    private void setQuery(String q) {
        query = q;
        selected = 0;
        scroll = 0;
        page = 0;
        lastRow[Tab.SEARCH.ordinal()] = 0;
    }

    private List<Found> found() {
        if (foundList != null && query.equals(foundFor)) return foundList;
        java.util.Map<dev.primordia.core.journal.JournalSearch.Item, Runnable> go = new java.util.IdentityHashMap<>();
        var items = searchItems(go);
        List<Found> out = new ArrayList<>();
        if (query.isBlank()) {
            // Nothing typed: the pinned pages, in the order pinned, each with the player's note.
            for (String key : extras().pins())
                for (var it : items)
                    if (key.equals(entryKey(it))) out.add(new Found(new dev.primordia.core.journal.JournalSearch.Hit(it, 0, extras().note(key)), go.get(it)));
        } else {
            for (var h : dev.primordia.core.journal.JournalSearch.find(query, items, HITS_MAX)) out.add(new Found(h, go.get(h.item())));
        }
        foundFor = query;
        return foundList = out;
    }

    /** A search item's entry key ("species:<id>", "part:<id>"), or null for a kind that can't be noted or pinned. */
    private static String entryKey(dev.primordia.core.journal.JournalSearch.Item it) {
        return switch (it.kind()) {
            case SPECIES -> dev.primordia.core.journal.JournalExtras.speciesKey(it.id());
            case PART -> dev.primordia.core.journal.JournalExtras.partKey(it.id());
            default -> null;
        };
    }

    /** Everything the player may find: only what the book already shows them (no unknown species, no locked secrets). */
    private List<dev.primordia.core.journal.JournalSearch.Item> searchItems(java.util.Map<dev.primordia.core.journal.JournalSearch.Item, Runnable> go) {
        List<dev.primordia.core.journal.JournalSearch.Item> out = new ArrayList<>();
        java.util.function.BiConsumer<dev.primordia.core.journal.JournalSearch.Item, Runnable> add = (it, run) -> { out.add(it); go.put(it, run); };
        for (var e : catalogue()) {
            if (e.known() == JournalPages.Known.UNKNOWN) continue;
            StringBuilder text = new StringBuilder(e.biome());
            String habit = habitText(e.habit());
            if (!habit.isEmpty()) text.append(". ").append(habit);
            e.body().ifPresent(b -> {
                var diet = dev.primordia.core.progress.Diet.of(b, dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
                text.append(". ").append(Tidepool.tr("diet." + diet.id()));
                if (e.known() == JournalPages.Known.MET) {
                    java.util.LinkedHashSet<String> worn = new java.util.LinkedHashSet<>();
                    for (var pp : b.parts()) if (!dev.primordia.core.look.ApexLook.is(pp.partId())) worn.add(partName(pp.partId()));
                    text.append(". ").append(String.join(", ", worn));
                }
            });
            snap.met(e.id()).ifPresent(m -> text.append(". ").append(m.bond().isEmpty() ? bandName(m.band()) : bondName(m.bond())));
            String speciesNote = extras().note(dev.primordia.core.journal.JournalExtras.speciesKey(e.id()));
            if (!speciesNote.isEmpty()) text.append(". ").append(speciesNote);
            String id = e.id();
            add.accept(new dev.primordia.core.journal.JournalSearch.Item(dev.primordia.core.journal.JournalSearch.Kind.SPECIES, id, e.name(), text.toString()), () -> showSpecies(id));
        }
        for (var p : snap.parts()) {
            var def = dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(p.id()).orElse(null);
            String blurbKey = "primordia.ui.journal.parts.blurb." + p.id().replace(':', '.');
            String blurb = net.minecraft.client.resources.language.I18n.exists(blurbKey) ? net.minecraft.client.resources.language.I18n.get(blurbKey)
                    : def == null ? "" : JournalPages.blurb(def);
            String id = p.id();
            add.accept(new dev.primordia.core.journal.JournalSearch.Item(dev.primordia.core.journal.JournalSearch.Kind.PART, id, partName(id),
                    slotName(p.slot()) + ". " + blurb + " " + p.note() + " " + extras().note(dev.primordia.core.journal.JournalExtras.partKey(id))), () -> showPart(id));
        }
        for (var pg : JournalGuide.PAGES) {
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < pg.paragraphs().size(); i++) {
                String key = "primordia.ui.journal.guide." + pg.id() + "." + i;
                text.append(ClientJournal.guideText(net.minecraft.client.resources.language.I18n.exists(key)
                        ? net.minecraft.client.resources.language.I18n.get(key) : pg.paragraphs().get(i))).append(' ');
            }
            String id = pg.id();
            add.accept(new dev.primordia.core.journal.JournalSearch.Item(dev.primordia.core.journal.JournalSearch.Kind.GUIDE, id,
                    Tidepool.tr("journal.guide." + id + ".title"), text.toString().trim()), () -> showLesson(id));
        }
        var marks = snap.lineage();
        for (int i = 0; i < marks.size(); i++) {
            var r = marks.get(i);
            int row = i + LINEAGE_ROWS; // the chronicle, the bodies and the records come first
            add.accept(new dev.primordia.core.journal.JournalSearch.Item(dev.primordia.core.journal.JournalSearch.Kind.LINEAGE, String.valueOf(row), r.mark(),
                    r.stage() + ". " + r.detail() + ". " + r.effect()), () -> select(Tab.LINEAGE, row));
        }
        if (tabs().contains(Tab.HOME)) {
            var rivals = ClientJournal.home().rivals();
            for (int i = 0; i < rivals.size(); i++) {
                var r = rivals.get(i);
                int row = i;
                add.accept(new dev.primordia.core.journal.JournalSearch.Item(dev.primordia.core.journal.JournalSearch.Kind.RIVAL, String.valueOf(row), r.name(),
                        (r.won() ? homeState(r.state()) : Tidepool.bandName(r.relation())) + ". " + r.note()), () -> select(Tab.HOME, row));
            }
        }
        var lines = snap.chronicle();
        for (int i = lines.size() - 1; i >= 0; i--) { // newest first, so equal hits list the latest on top
            var e = lines.get(i);
            Runnable to = chronicleGo(e);
            add.accept(new dev.primordia.core.journal.JournalSearch.Item(dev.primordia.core.journal.JournalSearch.Kind.CHRONICLE, String.valueOf(i), chronicleText(e),
                    Tidepool.tr("journal.chronicle.day", e.day() + 1)), to != null ? to : () -> select(Tab.LINEAGE, 0));
        }
        return out;
    }

    /** The box above the hits: what is typed, with a blinking caret. */
    private void drawSearchBox(GuiGraphics g, String query, String hint, int y) {
        int w = listW();
        T.card(g, listX(), y, w, 13);
        searchBox = new Tidepool.Rect(listX(), y, w, 13);
        boolean caret = net.minecraft.Util.getMillis() / 500 % 2 == 0;
        if (query.isEmpty()) {
            g.drawString(font, Tidepool.fit(font, PadKeys.type.get().map(b -> Tidepool.tr("journal.search.hint_pad", b)).orElseGet(() -> Tidepool.tr(hint)), w - 10), listX() + 5, y + 3, T.cardMuted(), false);
            if (caret) g.fill(listX() + 4, y + 2, listX() + 5, y + 11, T.cardText());
            return;
        }
        // A long query shows its end, where the typing is.
        String shown = query;
        while (font.width(shown) > w - 12 && shown.length() > 1) shown = shown.substring(1);
        g.drawString(font, shown, listX() + 5, y + 3, T.cardText(), false);
        if (caret) g.fill(listX() + 5 + font.width(shown), y + 2, listX() + 6 + font.width(shown), y + 11, T.cardText());
    }

    /** The right page: the chosen hit's name, what it is, the words around the match, and the way to its page. */
    private void drawSearch(GuiGraphics g) {
        var f = found();
        if (f.isEmpty()) {
            int y = pageTitle(g, Tidepool.tr("journal.search.title"), "");
            drawWrapped(g, Tidepool.tr(query.isBlank() ? "journal.search.how" : "journal.search.none_help"), pageX(), y, pageW(), T.muted());
            return;
        }
        Found hit = f.get(Math.min(selected, f.size() - 1));
        var it = hit.hit().item();
        int y = pageTitle(g, it.title(), Tidepool.tr("journal.search.kind." + it.kind().id));
        if (!hit.hit().snippet().isEmpty()) y = drawClipped(g, hit.hit().snippet(), pageX(), y, pageW(), T.text(), pageBottom() - 14) + 6;
        link(g, Tidepool.tr("journal.search.open"), pageX(), y, false, hit.go());
    }

    // ---- the News page: what the game told you this session, in place of chat scroll-back --------------------------

    /** Title ink for an alert on the News page: the danger red. */
    private static final int ALERT_INK = 0xFFB0301E;

    /** "just now", "4 min ago", "2 h ago". */
    private static String ago(long ms) {
        long min = ms / 60_000L;
        if (min < 1) return Tidepool.tr("journal.news.now");
        if (min < 60) return Tidepool.tr("journal.news.min", min);
        return Tidepool.tr("journal.news.hours", min / 60);
    }

    private void drawNews(GuiGraphics g) {
        List<ClientNews.Entry> all = ClientNews.entries();
        if (all.isEmpty()) {
            int y = pageTitle(g, Tidepool.tr("journal.news.list"), "");
            drawWrapped(g, Tidepool.tr("journal.news.empty"), pageX(), y, pageW(), T.muted());
            return;
        }
        ClientNews.Entry e = all.get(Math.min(selected, all.size() - 1));
        // The time on its own line under the title, and a title too long for the heading in full under that, so
        // nothing runs into anything (tribe playtest, Dec 2026: the title ran over the time).
        String title = e.title().getString();
        int y = pageTitle(g, title, "");
        if (!Tidepool.fitTitle(font, title, pageW()).equals(title)) y = drawWrapped(g, title, pageX(), y, pageW(), T.text()) + 2;
        g.drawString(font, ago(net.minecraft.Util.getMillis() - e.at()), pageX(), y, e.alert() ? ALERT_INK : T.muted(), false);
        y += 14;
        if (e.detail().getString().isEmpty()) return;
        for (FormattedCharSequence line : font.split(e.detail(), pageW())) {
            if (y > pageBottom() - 10) break;
            g.drawString(font, line, pageX(), y, e.alert() ? ALERT_INK : T.text(), false);
            y += 10;
        }
    }

    // ---- the Tribe or Town page (cohesion design, proposal D) ------------------------------------------------------

    /** A won rival's state as words: "Won", or a held city's kind ("Befriended"). */
    private static String homeState(String state) {
        if (state.equals("won")) return Tidepool.tr("journal.road.rival.won");
        return dev.primordia.core.civ.rival.HeldKind.byId(state).map(k -> k.displayName).orElse(state);
    }

    /**
     * The right page: what the Totem or Town Hall shows, read-only, then the chosen rival with the one relationship
     * bar. Actions stay at the block.
     */
    /** A planet's page: what it is, how your body stands up to it, and its firsts with what each paid or will pay. */
    private void drawPlanet(GuiGraphics g) {
        var all = ShipClient.planets().planets();
        if (selected >= all.size()) return;
        var e = all.get(selected);
        int y = pageTitle(g, e.name(), e.family().isEmpty() ? "" : Tidepool.tr("journal.planets.family", e.family()));
        y = drawWrapped(g, e.blurb(), pageX(), y, pageW(), T.muted()) + 3;
        y = fact(g, Tidepool.tr("journal.planets.cover"), e.cover() + "%", y, e.cover() >= 100 ? GOOD_INK : e.cover() >= 40 ? WARY_INK : BAD_INK);
        for (String line : e.traits()) y = drawWrapped(g, GalaxyMapScreen.traitLine(line), pageX(), y, pageW(), T.muted());
        y += 3;
        g.fill(pageX(), y, pageX() + pageW(), y + 1, T.rule());
        y += 5;
        for (var l : e.lines()) {
            String dna = l.dna() == 0 ? "" : Tidepool.tr(l.done() ? "journal.planets.paid" : "journal.planets.pays", l.dna());
            if (l.done()) tick(g, pageX(), y, GOOD_INK);
            else Tidepool.gem(g, "sand", pageX() + 1, y + 1);
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.planets.line." + l.key(), l.arg()), pageW() - 16 - font.width(dna)),
                    pageX() + 11, y, l.done() ? T.text() : T.muted(), false);
            Tidepool.right(g, font, dna, pageX() + pageW(), y, l.done() ? T.muted() : T.dna(), false);
            y += 11;
        }
    }

    /** A set of relics: each one found with where and what it tells, the rest unknown, and what the whole set gives. */
    private void drawRelics(GuiGraphics g) {
        var sets = dev.primordia.core.voyage.Relics.Set.values();
        if (selected >= sets.length) return;
        var s = sets[selected];
        var found = ShipClient.relics();
        int y = pageTitle(g, Tidepool.tr("relic.set." + s.id()), Tidepool.tr("journal.count", dev.primordia.core.voyage.Relics.count(s, found.keySet()), dev.primordia.core.voyage.Relics.PER_SET));
        boolean done = dev.primordia.core.voyage.Relics.count(s, found.keySet()) == dev.primordia.core.voyage.Relics.PER_SET;
        y = drawWrapped(g, Tidepool.tr(done ? "journal.relics.gave" : "journal.relics.gives", Tidepool.tr("relic.set." + s.id() + ".gives"), dev.primordia.core.voyage.Relics.SET_DNA),
                pageX(), y, pageW(), done ? GOOD_INK : T.muted()) + 3;
        g.fill(pageX(), y, pageX() + pageW(), y + 1, T.rule());
        y += 5;
        for (int i = 1; i <= dev.primordia.core.voyage.Relics.PER_SET && y < pageBottom(); i++) {
            String id = s.id() + "." + i, where = found.get(id);
            if (where == null) {
                Tidepool.gem(g, "sand", pageX() + 1, y + 1);
                g.drawString(font, Tidepool.tr("journal.relics.unknown"), pageX() + 11, y, T.muted(), false);
                y += 12;
                continue;
            }
            tick(g, pageX(), y, GOOD_INK);
            g.drawString(font, Tidepool.fit(font, net.minecraft.client.resources.language.I18n.get("primordia.relic." + id), pageW() - 11), pageX() + 11, y, T.text(), false);
            y += 10;
            y = drawWrapped(g, Tidepool.tr("journal.relics.where", where) + " " + net.minecraft.client.resources.language.I18n.get("primordia.relic." + id + ".text"), pageX() + 11, y, pageW() - 11, T.muted()) + 3;
        }
    }

    // ---- the Catalogue ---------------------------------------------------------------------------------------------

    /** A card: the thing itself, turning (drag it to turn it by hand), its numbers, and what can be done with it. */
    private void drawCatalogue(GuiGraphics g) {
        portraitBox = null;
        var cards = JournalCatalogue.shown();
        if (cards.isEmpty()) {
            int y = pageTitle(g, Tidepool.tr("journal.catalogue.title"), "");
            drawWrapped(g, Tidepool.tr(JournalCatalogue.onShelf() ? "journal.catalogue.how_shelf" : "journal.catalogue.how"), pageX(), y, pageW(), T.muted());
            return;
        }
        var c = JournalCatalogue.coded(cards.get(Math.min(selected, cards.size() - 1)));
        int x = pageX(), w = pageW(), y = pageTitle(g, JournalCatalogue.name(c), Tidepool.tr("journal.catalogue.kind." + c.kind().id));
        int pw = 96, ph = 80;
        T.card(g, x, y, pw, ph);
        portraitBox = new Tidepool.Rect(x, y, pw, ph);
        JournalCatalogue.model(g, c, x + 3, y + 3, x + pw - 3, y + ph - 3, portraitDrag);
        int ix = x + pw + 6, iw = x + w - ix, iy = y;
        for (var f : c.facts()) {
            String value = JournalCatalogue.value(f);
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.catalogue.fact." + f.key()), iw - font.width(value) - 4), ix, iy, T.muted(), false);
            Tidepool.right(g, font, value, x + w, iy, T.text(), false);
            iy += 11;
        }
        y = Math.max(y + ph, iy) + 6;
        for (String line : JournalCatalogue.lines(c, JournalScreen::dimensionName)) y = drawWrapped(g, line, x, y, w, T.text());
        y += 4;
        for (var a : JournalCatalogue.actions(c)) {
            if (y + 10 > pageBottom() + 8) break;
            link(g, Tidepool.fit(font, Tidepool.tr("journal.catalogue.do." + a.key()) + " >", w), x, y, false, a.go());
            y += 12;
        }
        if (!JournalCatalogue.said().isEmpty()) drawClipped(g, JournalCatalogue.said(), x, y, w, GOOD_INK, frame().bottom() - 8);
    }

    /** For {@link DevShots}: the Catalogue on this row. */
    void devCatalogue(int row) {
        select(Tab.CATALOGUE, row);
    }

    /** For {@link DevShots}: the Deeds tab on this row. */
    void devSpecies(int row) { select(Tab.SPECIES, row); }

    void devShow(int row) {
        select(Tab.DEEDS, row);
    }

    private static int badgesHeld() {
        int n = 0;
        var counts = ShipClient.deeds().counts();
        for (int i = 0; i < counts.size() && i < Badges.ALL.size(); i++) if (Badges.ALL.get(i).tier(counts.get(i)) > 0) n++;
        return n;
    }

    /** The first row is who you are in space (philosophy, power and rank); the rest are the badges. */
    private void drawDeeds(GuiGraphics g) {
        var d = ShipClient.deeds();
        if (selected == 0) drawPhilosophy(g, d);
        else if (selected <= d.counts().size() && selected <= Badges.ALL.size()) drawBadge(g, Badges.ALL.get(selected - 1), d.counts().get(selected - 1));
    }

    private void drawPhilosophy(GuiGraphics g, dev.primordia.core.journal.DeedPage d) {
        var f = dev.primordia.core.voyage.Philosophy.byId(d.philosophy()).orElse(null);
        int rank = dev.primordia.core.voyage.Ranks.rank(d.points());
        int y;
        if (f == null) y = drawWrapped(g, Tidepool.tr("journal.deeds.no_philosophy"), pageX(), pageTitle(g, Tidepool.tr("rank." + rank), ""), pageW(), T.muted()) + 4;
        else {
            y = pageTitle(g, Tidepool.tr("philosophy." + f.id()), "");
            y = drawWrapped(g, Tidepool.tr("philosophy." + f.id() + ".why"), pageX(), y, pageW(), T.muted()) + 2;
            // The four earlier stages, each with its path's icon.
            int cell = pageW() / 4;
            for (int i = 0; i < d.paths().size() && i < 4; i++) {
                var path = d.paths().get(i);
                int x = pageX() + i * cell;
                if (path.hasIcon()) Tidepool.icon(g, path.icon, x, y);
                else g.fill(x + 1, y + 4, x + 8, y + 5, T.muted());
                g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.deeds.stage." + dev.primordia.core.voyage.Philosophy.STAGES.get(i)), cell - 14), x + 11, y + 1, path.hasIcon() ? T.text() : T.muted(), false);
            }
            y = section(g, Tidepool.tr("journal.deeds.power"), Tidepool.tr(d.ready() ? "journal.deeds.ready" : "journal.deeds.used"), y + 15);
            y = drawWrapped(g, Tidepool.tr("philosophy." + f.id() + ".power"), pageX(), y, pageW(), T.text());
            y = drawWrapped(g, Tidepool.tr("journal.deeds.power_key", ClientJournal.keyName("power")), pageX(), y, pageW(), T.muted()) + 4;
            // What each earlier stage left (Spore parity D1): always on, nothing to press.
            y = section(g, Tidepool.tr("journal.deeds.stage_powers"), "", y);
            var held = dev.primordia.core.voyage.StagePower.of(d.paths());
            for (int i = 0; i < held.size(); i++) {
                String stage = Tidepool.tr("journal.deeds.stage." + dev.primordia.core.voyage.Philosophy.STAGES.get(i));
                String line = held.get(i).map(sp -> Tidepool.tr("journal.deeds.stage_power", stage, Tidepool.tr("stage_power." + sp.id()), Tidepool.tr("stage_power." + sp.id() + ".does")))
                        .orElse(Tidepool.tr("journal.deeds.stage_power.none", stage));
                y = drawWrapped(g, line, pageX(), y, pageW(), held.get(i).isPresent() ? T.text() : T.muted());
            }
            y += 4;
        }
        y = section(g, Tidepool.tr("journal.deeds.rank_name", rank, Tidepool.tr("rank." + rank)), Tidepool.tr("journal.deeds.points", d.points()), y);
        if (rank < dev.primordia.core.voyage.Ranks.MAX) {
            int from = dev.primordia.core.voyage.Ranks.needs(rank), to = dev.primordia.core.voyage.Ranks.needs(rank + 1);
            Tidepool.bar(g, pageX(), y, pageW(), (d.points() - from) / (double) (to - from), T.dna());
            drawWrapped(g, Tidepool.tr("journal.deeds.next_rank", to - d.points(), Tidepool.tr("rank." + (rank + 1))), pageX(), y + 9, pageW(), T.muted());
        } else drawWrapped(g, Tidepool.tr("journal.deeds.top_rank"), pageX(), y, pageW(), T.muted());
    }

    private void drawBadge(GuiGraphics g, Badges.Badge b, int count) {
        int tier = b.tier(count);
        int y = pageTitle(g, Tidepool.tr("badge." + b.id()), tier == 0 ? "" : Tidepool.tr("journal.deeds.tier", tier));
        y = drawWrapped(g, Tidepool.tr("badge." + b.id() + ".how"), pageX(), y, pageW(), T.text()) + 5;
        Tidepool.bar(g, pageX(), y, pageW(), Math.min(1, count / (double) b.next(count)), T.dna());
        y += 12;
        for (int t = 1; t <= Badges.TIERS; t++) {
            boolean done = t <= tier;
            int need = b.tiers().get(t - 1);
            if (done) tick(g, pageX(), y, GOOD_INK);
            else Tidepool.gem(g, "sand", pageX() + 1, y + 1);
            g.drawString(font, Tidepool.tr("journal.deeds.need", t, Math.min(count, need), need), pageX() + 11, y, done ? T.text() : T.muted(), false);
            Tidepool.right(g, font, Tidepool.tr(done ? "journal.planets.paid" : "journal.planets.pays", Badges.dna(t)), pageX() + pageW(), y, done ? T.muted() : T.dna(), false);
            y += 12;
        }
        for (var k : dev.primordia.core.voyage.GearRules.from(b.id()))
            y = drawWrapped(g, Tidepool.tr("journal.deeds.gear", net.minecraft.network.chat.Component.translatable("item.primordia.gear_" + k.id).getString()), pageX(), y + 3, pageW(), T.text());
    }

    private void drawHome(GuiGraphics g) {
        var home = ClientJournal.home();
        int y = pageTitle(g, home.name(), home.kind().equals("tribe") ? Tidepool.tr("journal.home.chief") : home.sub());
        for (var f : home.facts())
            y = fact(g, Tidepool.tr("journal.home.fact." + f.label()), Tidepool.fit(font, f.value(), pageW() - 70), y, T.text());
        var rivals = home.rivals();
        if (selected >= rivals.size()) return;
        var r = rivals.get(selected);
        y += 3;
        g.fill(pageX(), y, pageX() + pageW(), y + 1, T.rule());
        y += 5;
        var band = dev.primordia.core.social.Reputation.band(r.relation());
        g.drawString(font, Tidepool.fit(font, r.name(), pageW() - 60), pageX(), y, T.text(), false);
        Tidepool.right(g, font, r.won() ? homeState(r.state()) : Tidepool.bandName(r.relation()), pageX() + pageW(), y, r.won() ? T.dna() : band.colour, false);
        y += 11;
        if (home.kind().equals("town")) Tidepool.icon(g, dev.primordia.core.social.Feeling.of(r.relation()).icon, pageX() + pageW() - 9, y - 1); // a city's feelings are a face
        else Tidepool.relationBar(g, pageX(), y, pageW(), r.relation());
        y += home.kind().equals("town") ? 0 : 9;
        if (!r.note().isEmpty()) drawWrapped(g, r.note(), pageX(), y, pageW() - (home.kind().equals("town") ? 12 : 0), T.muted());
    }

    // ---- the You page ------------------------------------------------------------------------------------------

    static final String[] STAT_ICON = {"health", "speed", "attack", "armour", "senses", "jump"};

    /**
     * The You page, a full spread on two pages. Page 1, what to do now: on the left your card (your creature, then the
     * Spawnling, tribe or town that "you" are), six chips, your DNA and links; on the right the next goal with a
     * compass, the road out of the stage and today's line. Page 2 is the DNA ledger.
     */
    private void drawYou(GuiGraphics g, int mx, int my) {
        Tidepool.Rect f = frame();
        int spine = youSpine();
        howButton = null;
        portraitBox = null;
        pager(g, f.right() - 12, Tidepool.tr("journal.you.page.you"), Tidepool.tr("journal.you.page.ledger"));
        List<String> tip;
        if (page == 1) {
            tip = drawLedger(g, f.x() + 12, f.y() + 10, spine - 10 - (f.x() + 12), spine + 10, f.right() - 12 - (spine + 10), mx, my);
        } else {
            tip = drawSelf(g, f.x() + 12, f.y() + 10, spine - 10 - (f.x() + 12), mx, my);
            List<String> tip2 = drawNext(g, spine + 10, f.y() + 10, f.right() - 12 - (spine + 10), f.bottom() - PAGER_H, mx, my);
            if (tip2 != null) tip = tip2;
        }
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
        JournalPages.YouCard card = snap.you();
        String stage = snap.stage();

        int ph = 72;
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
        y += ph + 4;

        // Name: your body's, or your Spawnling's, tribe's or town's, with what you are on the right.
        String name = card.isEmpty() ? genome.name() : card.name();
        String sub = switch (card.sub()) {
            case "" -> Tidepool.tr("journal.you.generation", genome.generation());
            case "spawnling" -> Tidepool.tr("journal.you.spawnling");
            case "chief" -> Tidepool.tr("journal.you.chief", genome.name());
            default -> card.sub();
        };
        T.heading(g, font, Tidepool.fit(font, name, w - font.width(sub) - 6), x, y, 0);
        Tidepool.right(g, font, sub, x + w, y + 2, T.muted(), false);
        y += 13;
        String dietIcon = StatusScreen.dietIcon(diet);
        int tx = x;
        if (dietIcon != null) { Tidepool.icon(g, dietIcon, x, y - 1); tx += 11; }
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("diet." + diet.id()) + "  ·  " + Tidepool.tr("journal.you.stage", stageTitle(stage)),
                w - (tx - x)), tx, y, T.muted(), false);
        y += 12;

        // Six chips: the body's stats for a creature, the stage's own numbers otherwise.
        if (card.chips().isEmpty()) y = statChips(g, profile.stats(), x, y, w) + 2;
        else y = chips(g, card.chips(), x, y, w, "journal.chip.") + 2;

        // The DNA line: what you can spend, and the way to the ledger.
        T.card(g, x, y, w, 13);
        Tidepool.gem(g, "dna", x + 3, y + 3);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.you.dna", Tidepool.number(snap.ledger().spendable())), w - 60), x + 13, y + 3, T.cardText(), false);
        link(g, Tidepool.tr("journal.link.ledger"), x + w - 4, y + 3, true, () -> turn(1));
        y += 16;

        // Links for the stage.
        if (Stage.TIDE_POOL.equals(stage)) {
            // The Swim Editor (the old status key's job for a Spawnling): the server checks the mate and the water.
            link(g, Tidepool.fit(font, Tidepool.tr("journal.you.swim_editor"), w), x, y, false,
                    () -> net.neoforged.neoforge.network.PacketDistributor.sendToServer(dev.primordia.neoforge.network.OpenSwimEditorPayload.INSTANCE));
            y += 10;
        } else if (Stage.TRIBE.equals(stage)) {
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.you.totem"), w), x, y, T.muted(), false);
            y += 10;
        } else if (Stage.CIVILIZATION.equals(stage)) {
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.you.town_hall"), w), x, y, T.muted(), false);
            y += 10;
        }
        if (!Stage.TIDE_POOL.equals(stage)) {
            String status = Tidepool.tr(card.isEmpty() ? "journal.you.status" : "journal.you.status_body");
            link(g, Tidepool.fit(font, status, w), x, y, false, () -> Minecraft.getInstance().setScreen(new StatusScreen()));
            y += 10;
        }
        if (MoneyClient.used()) {
            link(g, Tidepool.fit(font, Tidepool.tr("journal.you.purse", Tidepool.money(MoneyClient.balance())), w), x, y, false, () -> MoneyScreen.ask(this));
            y += 10;
        }
        if (card.isEmpty()) {
            snap.nests().stream().filter(JournalPages.NestRow::home).findFirst().ifPresent(n -> {
                String home = Tidepool.tr("journal.you.home_nest", whereFromHere(n));
                int at = frame().bottom() - 18;
                link(g, Tidepool.fit(font, home, w), x, at, false, () -> {
                    var items = packItems();
                    for (int i = 0; i < items.size(); i++) if (items.get(i).nest() == n) { select(Tab.PACK, i); return; }
                });
            });
        }
        return null;
    }

    /** Right page: the next goal, the road out of this stage, today's line. Returns a tooltip or null. */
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
            int ch = 50;
            T.cardSelected(g, x, y, w, ch);
            int tx = x + 6;
            if (place.known()) {
                drawCompass(g, x + 22, y + ch / 2, place);
                tx = x + 44;
            }
            int tw = x + w - 6 - tx, ty = y + 4;
            for (FormattedCharSequence line : font.split(FormattedText.of(goal.text()), tw)) {
                if (ty > y + 14) break;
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
                howButton = new Tidepool.Rect(x + w - 4 - bw, y + ch - 15, bw, 13);
                boolean over = howButton.contains(mx, my);
                T.button(g, howButton.x(), howButton.y(), bw, 13, over ? 1 : 0, false);
                g.drawString(font, how, howButton.x() + 5, howButton.y() + 3, T.buttonText(false, true), false);
            }
            y += ch + 4;
        }

        JournalPages.StageRoad road = snap.road();
        String stage = snap.stage();
        if (road.isEmpty()) {
            y = section(g, x, w, Tidepool.tr("journal.you.stage", stageTitle(stage)), "", y);
        } else if ("tribe".equals(road.stage())) {
            y = drawTribeRoad(g, road, x, y, w);
        } else if ("civilization".equals(road.stage())) {
            y = drawCityRoad(g, road, x, y, w);
        } else {
            y = section(g, x, w, Tidepool.tr("journal.road.title", stageTitle(road.next())), "", y);
            if ("creature".equals(road.stage())) {
                int top = y;
                y = drawLevelRoad(g, x, y, w);
                if (hover(mx, my, x, top, w, y - top)) tip = dnaTip();
            } else {
                y = drawNodes(g, x, y, w, road.steps().get(0).have(), road.steps().get(0).need(), null);
                String line = Tidepool.fit(font, Tidepool.tr("journal.road.growth", road.steps().get(0).have(), road.steps().get(0).need()), w);
                g.drawString(font, line, x + (w - font.width(line)) / 2, y, T.text(), false);
                y += 12;
            }
            if (road.ready()) {
                Tidepool.gem(g, "dna", x + 1, y + 1);
                g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.road.ready." + road.next()), w - 11), x + 11, y, GOOD_INK, false);
                y += 11;
            }
            for (JournalPages.RoadStep step : road.steps()) y = roadStep(g, step, x, y, w);
            y += 3;
        }

        // Today: the Tide Pool's lean, a creature's instincts, the tribe's food days, a town's raid warning.
        JournalPages.YouCard card = snap.you();
        if (card.alarm() && !card.today().isEmpty()) {
            int ay = Math.min(y, bottom - 16);
            g.fill(x, ay, x + w, ay + 14, 0xFF5A1A10);
            g.fill(x + 1, ay + 1, x + w - 1, ay + 13, 0xFFF6D8C8);
            g.drawString(font, Tidepool.fit(font, card.today(), w - 8), x + 4, ay + 3, EMBER_INK, false);
        } else if (Stage.TIDE_POOL.equals(stage) && !card.today().isEmpty() && y + 22 <= bottom) {
            y = section(g, x, w, Tidepool.tr("journal.you.first_body"), "", y);
            drawClipped(g, card.today(), x, y, w, T.text(), bottom);
        } else if (Stage.TRIBE.equals(stage) && !card.today().isEmpty() && y + 10 <= bottom) {
            Tidepool.icon(g, "food", x, y - 1);
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.today_line", card.today()), w - 11), x + 11, y, card.today().matches("Food for \\d+ more days") ? T.text() : WARY_INK, false);
        } else if (card.isEmpty()) {
            var today = ClientState.hud.today();
            if (!today.isEmpty() && y + 22 <= bottom) {
                int done = (int) today.stream().filter(i -> i.have() >= i.need()).count();
                y = section(g, x, w, Tidepool.tr("journal.today"), Tidepool.tr("journal.today.done", done, today.size()), y);
                for (int i = 0; i < today.size(); i++) {
                    var inst = today.get(i);
                    if (y + 10 > bottom) break;
                    boolean ok = inst.have() >= inst.need();
                    if (ok) tick(g, x, y, GOOD_INK);
                    else Tidepool.gem(g, "sand", x + 1, y + 1);
                    String swap = Tidepool.tr("journal.today.swap");
                    int room = ok ? 40 : 40 + font.width(swap) + 6;
                    g.drawString(font, Tidepool.fit(font, inst.text(), w - room), x + 11, y, ok ? T.muted() : T.text(), false);
                    if (!ok) { // the daily swap (was /instinct reroll); the server says if today's is used
                        final int index = i;
                        link(g, swap, x + w - 34, y, true,
                                () -> net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.network.RerollInstinctPayload(index)));
                    }
                    if (inst.need() > 0) Tidepool.right(g, font, Math.min(inst.have(), inst.need()) + "/" + inst.need(), x + w, y, ok ? GOOD_INK : T.muted(), false);
                    y += 11;
                }
            }
        }
        return tip;
    }

    /** A heading at any x on the spread; returns the y under it. */
    private int section(GuiGraphics g, int x, int w, String title, String right, int y) {
        T.heading(g, font, title, x, y, w - (right.isEmpty() ? 0 : font.width(right) + 6));
        if (!right.isEmpty()) Tidepool.right(g, font, right, x + w, y + 2, T.muted(), false);
        return y + 14;
    }

    private int roadStep(GuiGraphics g, JournalPages.RoadStep step, int x, int y, int w) {
        if (step.done()) tick(g, x, y, GOOD_INK);
        else Tidepool.gem(g, "sand", x + 1, y + 1);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.road." + step.key(), step.need()), w - 40), x + 11, y, step.done() ? T.muted() : T.text(), false);
        Tidepool.right(g, font, step.have() + "/" + step.need(), x + w, y, step.done() ? GOOD_INK : T.muted(), false);
        return y + 11;
    }

    /** The Tribe's road to a town: each rival tribe as a chip with its standing and route, then the members bar. */
    private int drawTribeRoad(GuiGraphics g, JournalPages.StageRoad road, int x, int y, int w) {
        y = section(g, x, w, Tidepool.tr("journal.road.town"), "", y);
        var rivals = road.steps().get(0);
        y = roadStep(g, rivals, x, y, w);
        int cols = 3, cw = (w - (cols - 1) * 3) / cols, i = 0;
        for (var r : road.rivals()) {
            if (i >= 6) break;
            int cx = x + (i % cols) * (cw + 3), cy = y + (i / cols) * 22;
            T.card(g, cx, cy, cw, 20);
            String state = r.won() ? "won" : r.state();
            int col = switch (state) { case "won", "friendly" -> GOOD_INK; case "wary" -> WARY_INK; case "hostile" -> BAD_INK; default -> T.cardMuted(); };
            g.blitSprite(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(dev.primordia.neoforge.Primordia.MODID, "tribe/rival_" + state),
                    cx + 2, cy + 2, 16, 16);
            g.drawString(font, Tidepool.fit(font, r.name(), cw - 21), cx + 19, cy + 2, T.cardText(), false);
            String line = r.won() ? Tidepool.tr("journal.road.rival.won") : r.need() > 0 && !r.route().isEmpty()
                    ? Tidepool.tr("journal.road.rival.route." + r.route(), r.have(), r.need()) : Tidepool.tr("journal.road.rival." + state);
            g.drawString(font, Tidepool.fit(font, line, cw - 21), cx + 19, cy + 11, col, false);
            i++;
        }
        y += (Math.min(i, 6) + cols - 1) / cols * 22 + 1;
        var members = road.steps().get(1);
        y = roadStep(g, members, x, y, w);
        T.bar(g, x, y, w, Math.min(1, road.members() / (double) Math.max(1, members.need())), T.dna());
        return y + 9;
    }

    /** The Civilization stage: rival cities won by route, then the town's growth from village to city. */
    private int drawCityRoad(GuiGraphics g, JournalPages.StageRoad road, int x, int y, int w) {
        var cities = road.steps().get(0);
        y = section(g, x, w, Tidepool.tr("journal.road.cities"), Tidepool.tr("journal.road.cities.won", cities.have(), road.rivals().size()), y);
        int bx = x;
        java.util.Set<String> kinds = new java.util.LinkedHashSet<>();
        for (var r : road.rivals()) {
            if (bx + 14 > x + w) break;
            boolean won = r.won();
            T.card(g, bx, y, 13, 13);
            if (won) {
                String letter = r.state().substring(0, 1).toUpperCase(java.util.Locale.ROOT);
                g.drawString(font, letter, bx + (13 - font.width(letter)) / 2 + 1, y + 3, GOOD_INK, false);
                kinds.add(r.state());
            } else if (r.state().equals("met") && r.have() > 0) {
                g.fill(bx + 2, y + 10, bx + 2 + Math.max(1, 9 * r.have() / Math.max(1, r.need())), y + 11, T.dna());
            }
            bx += 15;
        }
        y += 16;
        if (!kinds.isEmpty()) {
            StringBuilder key = new StringBuilder();
            for (String k : kinds) key.append(key.length() == 0 ? "" : "  ").append(k.substring(0, 1).toUpperCase(java.util.Locale.ROOT)).append(' ')
                    .append(Tidepool.tr("journal.road.city." + k));
            g.drawString(font, Tidepool.fit(font, key.toString(), w), x, y, T.muted(), false);
            y += 11;
        }
        var growth = road.steps().get(1);
        y = section(g, x, w, Tidepool.tr("journal.road.growth_title"), "", y + 1);
        String[] names = {Tidepool.tr("journal.road.size.village"), Tidepool.tr("journal.road.size.town"), Tidepool.tr("journal.road.size.city")};
        return drawNodes(g, x, y, w, growth.have() + 1, 3, names);
    }

    /** Nodes on a line, the first {@code reached} filled, numbered or with a name under each. Returns the y under it. */
    private int drawNodes(GuiGraphics g, int x, int y, int w, int reached, int n, String[] names) {
        n = Math.max(2, n);
        int x0 = x + 8, x1 = x + w - 8, cy = y + 4;
        g.fill(x0, cy, x1, cy + 2, T.trough());
        g.fill(x0, cy, x0 + (int) Math.round((x1 - x0) * Math.max(0, Math.min(n - 1, reached - 1)) / (double) (n - 1)), cy + 2, T.dna());
        for (int i = 0; i < n; i++) {
            int nx = x0 + (x1 - x0) * i / (n - 1);
            boolean got = i < reached;
            g.fill(nx - 4, cy - 3, nx + 5, cy + 5, T.trough());
            g.fill(nx - 3, cy - 2, nx + 4, cy + 4, got ? T.dna() : T.troughFill());
            if (names == null) {
                String num = String.valueOf(i + 1);
                g.drawString(font, num, nx - font.width(num) / 2 + 1, cy - 2, got ? 0xFFF2E8D0 : T.muted(), false);
            } else {
                String s = names[i];
                int sx = i == 0 ? nx - 4 : i == n - 1 ? nx + 4 - font.width(s) : nx - font.width(s) / 2;
                g.drawString(font, s, sx, cy + 7, got ? T.text() : T.muted(), false);
            }
        }
        return y + (names == null ? 12 : 20);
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
            g.fill(nx - 4, cy - 3, nx + 5, cy + 5, T.trough());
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

    /** Where your DNA came from, as a tooltip on the level road. */
    private List<String> dnaTip() {
        List<String> out = new ArrayList<>();
        out.add(Tidepool.tr("journal.progress.sources"));
        if (snap.dna().isEmpty()) out.add(Tidepool.tr("journal.progress.no_dna"));
        for (JournalPages.DnaRow r : snap.dna())
            out.add(Tidepool.tr("journal.dna." + r.source().id()) + ": " + Tidepool.number(r.dna()) + " (" + Math.round(r.share() * 100) + "%)");
        out.add(Tidepool.tr("journal.progress.dna") + ": " + Tidepool.number(snap.progress().lifetimeDna()));
        return out;
    }

    /**
     * The DNA ledger, the You tab's second page. Left: DNA to spend, DNA earned in all, the level track and what the
     * next level gives, then what it buys. Right: where it came from, biggest first, the sources not tried yet, and the
     * species firsts left. It answers how much do I have, what should I buy, where do I get more.
     */
    private List<String> drawLedger(GuiGraphics g, int x, int y, int w, int rx, int rw, int mx, int my) {
        JournalPages.Ledger l = snap.ledger();
        JournalPages.StageProgress p = snap.progress();
        int bottom = frame().bottom() - 10;
        y = section(g, x, w, Tidepool.tr("journal.ledger.title"), "", y + 2);
        T.cardSelected(g, x, y, w, 28);
        g.blitSprite(Tidepool.sprite("icon_dna"), x + 5, y + 5, 18, 18);
        String spend = Tidepool.number(l.spendable());
        g.drawString(font, Tidepool.title(spend), x + 28, y + 4, T.dna(), false);
        g.drawString(font, Tidepool.tr("journal.ledger.to_spend"), x + 32 + font.width(Tidepool.title(spend)), y + 4, T.cardText(), false);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.ledger.earned", Tidepool.number(p.lifetimeDna())), w - 32), x + 28, y + 15, T.cardMuted(), false);
        y += 33;
        y = drawLevelRoad(g, x, y, w);
        if (!p.atTop()) {
            int more = dev.primordia.core.progress.DnaRewards.packSlots(p.level() + 1) - dev.primordia.core.progress.DnaRewards.packSlots(p.level());
            String gives = Tidepool.tr(more > 0 ? "journal.ledger.next_slot" : "journal.ledger.next_level", p.level() + 1);
            g.drawString(font, Tidepool.fit(font, gives, w), x + (w - Math.min(w, font.width(gives))) / 2, y - 2, T.muted(), false);
            y += 9;
        }
        y = section(g, x, w, Tidepool.tr("journal.ledger.buys"), "", y);
        if (l.cheapest() > 0) {
            Tidepool.gem(g, "sand", x + 1, y + 1);
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.ledger.new_parts"), w - 50), x + 10, y, T.text(), false);
            Tidepool.right(g, font, Tidepool.tr("journal.ledger.from", l.cheapest()), x + w, y, l.cheapest() <= l.spendable() ? GOOD_INK : T.muted(), false);
            y += 11;
        }
        for (var b : l.affordable()) {
            if (y + 10 > bottom - 11) break;
            Tidepool.gem(g, "dna", x + 7, y + 1);
            g.drawString(font, Tidepool.fit(font, partName(b.what()), w - 40), x + 16, y, GOOD_INK, false);
            Tidepool.right(g, font, String.valueOf(b.cost()), x + w, y, GOOD_INK, false);
            y += 11;
        }
        if (l.cheapest() == 0 && l.affordable().isEmpty()) {
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.ledger.no_parts"), w), x, y, T.muted(), false);
            y += 11;
        }
        if (l.next() != null && y + 10 <= bottom) {
            var b = l.next();
            if (b.open()) Tidepool.gem(g, "dna", x + 1, y + 1);
            else Tidepool.icon(g, "lock", x, y);
            boolean afford = b.open() && b.cost() <= l.spendable();
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.ledger.buy." + b.what()), w - 40), x + 11, y, b.open() ? T.text() : T.muted(), false);
            Tidepool.right(g, font, String.valueOf(b.cost()), x + w, y, afford ? GOOD_INK : T.muted(), false);
            y += 13;
        }
        if (y + 20 <= bottom) drawClipped(g, Tidepool.tr("journal.ledger.level_note"), x, y, w, T.muted(), bottom);

        // Right: where it came from.
        int ry = frame().y() + 12;
        int total = 0;
        for (var r : snap.dna()) total += r.dna();
        ry = section(g, rx, rw, Tidepool.tr("journal.ledger.from_title"), Tidepool.number(total), ry);
        int rbottom = frame().bottom() - PAGER_H;
        var untried = JournalPages.untried(snap.dna());
        var firsts = JournalPages.firstsLeft(snap.species());
        // Keep room for "Not tried yet" (heading and two lines) and the firsts card.
        int reserve = (untried.isEmpty() ? 0 : 14 + Math.min(2, untried.size()) * 10) + 18;
        if (snap.dna().isEmpty()) {
            g.drawString(font, Tidepool.tr("journal.progress.no_dna"), rx, ry, T.muted(), false);
            ry += 12;
        }
        for (var r : snap.dna()) {
            if (ry + 17 > rbottom - reserve) break;
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.dna." + r.source().id()), rw - 70), rx, ry, T.text(), false);
            String amount = Tidepool.number(r.dna());
            Tidepool.right(g, font, amount, rx + rw, ry, T.dna(), false);
            Tidepool.right(g, font, Math.round(r.share() * 100) + "%", rx + rw - font.width(amount) - 8, ry, T.muted(), false);
            T.bar(g, rx, ry + 10, rw, r.dna() / (double) Math.max(1, snap.dna().get(0).dna()), T.dna());
            ry += 17;
        }
        if (!untried.isEmpty() && ry + 24 <= rbottom - 18) {
            ry = section(g, rx, rw, Tidepool.tr("journal.ledger.untried"), "", ry + 1);
            for (var s : untried) {
                if (ry + 10 > rbottom - 18) break;
                Tidepool.gem(g, "sand", rx + 1, ry + 1);
                String name = Tidepool.tr("journal.dna." + s.id()) + ": ";
                g.drawString(font, name, rx + 10, ry, T.text(), false);
                g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.ledger.how." + s.id()), rw - 10 - font.width(name)), rx + 10 + font.width(name), ry, T.muted(), false);
                ry += 10;
            }
            ry += 2;
        }
        if (firsts.count() > 0 && ry + 15 <= rbottom) {
            T.cardSelected(g, rx, ry, rw, 15);
            String species = Tidepool.tr("journal.link.species");
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.ledger.firsts", firsts.count(), Tidepool.number(firsts.dna())), rw - font.width(species) - 12),
                    rx + 4, ry + 4, T.cardText(), false);
            link(g, species, rx + rw - 4, ry + 4, true, () -> select(Tab.SPECIES, 0));
        }
        return null;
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
        return Stage.byId(id).map(Stage::title).orElse(Stage.NONE.equals(id) ? Stage.byId(Stage.CREATURE).orElseThrow().title() : id);
    }

    // ---- text and colours ------------------------------------------------------------------------------------

    int bandColour(Reputation.Band b) {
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

    /** "Uncommon · dusk and night · herds of 2 to 3", from a catalogue entry's packed habit; empty if none. */
    /** "Lives in: Sea (warm ocean)", or by its biome alone for one whose place isn't known. */
    private static String livesIn(JournalPages.CatalogueEntry e) {
        return JournalPages.parseHabit(e.habit()).map(h -> Tidepool.tr("journal.species.home_at", Tidepool.tr("dwelling." + h[4]), e.biome()))
                .orElseGet(() -> Tidepool.tr("journal.species.home", e.biome()));
    }

    static String habitText(String packed) {
        var h = JournalPages.parseHabit(packed);
        if (h.isEmpty()) return "";
        Object[] p = h.get();
        @SuppressWarnings("unchecked") java.util.List<String> times = (java.util.List<String>) p[1];
        String when = times.isEmpty() ? Tidepool.tr("journal.species.time.any") : String.join(", ",
                times.stream().sorted(java.util.Comparator.comparingInt(t -> java.util.List.of("dawn", "day", "dusk", "night").indexOf(t)))
                        .map(t -> Tidepool.tr("journal.species.time." + t)).toList());
        int min = (Integer) p[2], max = (Integer) p[3];
        String herd = max <= 1 ? Tidepool.tr("journal.species.herd.alone")
                : min == max ? Tidepool.tr("journal.species.herd.exact", min) : Tidepool.tr("journal.species.herd.range", min, max);
        return Tidepool.tr("journal.species.rarity." + p[0]) + "  ·  " + when + "  ·  " + herd;
    }
}
