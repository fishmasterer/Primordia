package dev.primordia.neoforge.client;

import dev.primordia.core.diorama.Daylight;
import dev.primordia.core.diorama.Setting;
import dev.primordia.core.voyage.Badges;
import dev.primordia.core.journal.JournalGuide;
import dev.primordia.core.journal.JournalPages;
import dev.primordia.core.social.Reputation;
import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.client.editor.EditorStage;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The creature journal: one full screen, with no book and no window. Behind everything is a living picture
 * ({@link JournalScene}): your creature where you stand, a species in its own country, a planet among the stars. Along the
 * foot is one row of words ({@link Word}) and one shelf of tiles, the things of the chosen word; choosing another only changes
 * what stands in the picture. What matters most is written at the top left, the one thing to do hangs at the top right, and all
 * the rest is on one paper ("Notes") that scrolls. Typing anywhere searches every page.
 *
 * <p>Opened by the Creature Journal item or the J key; the server sends the pages ({@link JournalPages.Snapshot}) each time.
 */
public class JournalScreen extends Screen {
    public enum Tab {
        YOU("you"), HOME("home"), PACK("pack"), SPECIES("species"), PARTS("parts"), GUIDE("guide"), LINEAGE("lineage"), PLANETS("planets"), RELICS("relics"),
        CATALOGUE("catalogue"), DEEDS("deeds"), NEWS("news"), SEARCH("search");

        final String key;

        Tab(String key) { this.key = key; }
    }

    /** The one row of words, each with the kinds of things on its shelf. */
    enum Word {
        YOU(Tab.YOU, Tab.PACK), SPECIES(Tab.SPECIES), PARTS(Tab.PARTS), GUIDE(Tab.GUIDE), STORY(Tab.LINEAGE, Tab.NEWS, Tab.CATALOGUE), HOME(Tab.HOME),
        SPACE(Tab.PLANETS, Tab.RELICS, Tab.DEEDS);

        final List<Tab> tabs;

        Word(Tab... tabs) { this.tabs = List.of(tabs); }

        static Word of(Tab t) {
            for (Word w : values()) if (w.tabs.contains(t)) return w;
            return YOU;
        }

        String label() {
            return this == HOME ? Tidepool.tr("journal.home.tab." + ClientJournal.home().kind()) : Tidepool.tr("journal.word." + name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    /** The kinds of things there are to show: a tribe or town only once the player leads one (cohesion design, proposal D). */
    private static List<Tab> tabs() {
        List<Tab> out = new java.util.ArrayList<>(List.of(Tab.values()));
        if (ClientJournal.home().isEmpty()) out.remove(Tab.HOME);
        if (ShipClient.planets().isEmpty()) out.remove(Tab.PLANETS); // shown from your first landing
        if (ShipClient.relics().isEmpty()) out.remove(Tab.RELICS); // shown from your first relic
        if (ShipClient.deeds().isEmpty()) out.remove(Tab.DEEDS); // shown from Voyage, or a passenger's first deed
        return out;
    }

    private static List<Word> words() {
        var tabs = tabs();
        List<Word> out = new ArrayList<>();
        for (Word w : Word.values()) if (w.tabs.stream().anyMatch(tabs::contains)) out.add(w);
        return out;
    }

    /** What the journal was last left on, so it reopens there: the kind, its row, and the kind each word was left on. */
    private static Tab lastTab = Tab.YOU;
    private static final int[] lastRow = new int[Tab.values().length];
    private static final java.util.Map<Word, Tab> lastOf = new java.util.EnumMap<>(Word.class);
    /** Whether the paper is out; kept while the game runs. */
    private static boolean notes;

    private JournalPages.Snapshot snap;
    private Tab tab = lastTab;
    private int selected;
    /** What was shown before searching, to go back to. */
    private Tab before = Tab.YOU;
    /** The first tile on the shelf, the first lesson in the Guide's list, and how far down the paper is, in pixels. */
    private int shelfAt, listAt, paperAt;
    private int listFit = 1, paperMost;
    /** How far the creature has been turned by dragging. */
    private float turned;
    private boolean turning;

    private final JournalScene scene = new JournalScene();
    private final dev.primordia.neoforge.client.ui.Pictures faces = new dev.primordia.neoforge.client.ui.Pictures();
    private final dev.primordia.neoforge.client.editor.PartThumbs partPictures = new dev.primordia.neoforge.client.editor.PartThumbs();

    // ---- inks ---------------------------------------------------------------------------------------------------

    /** The paper's skin, the same in every stage, and the inks that read on it. */
    private static final Theme T = Theme.CIV;
    private static final int GOOD_INK = 0xFF3E7D3A, WARY_INK = 0xFF8F5F10, BAD_INK = 0xFFA4301E, LINK_INK = 0xFF2D5F9A;
    /** The raid colour of the HUD's ember rim. */
    private static final int EMBER_INK = 0xFFD8402A;
    /** What is written over the picture. */
    private static final int BRIGHT = 0xFFFFFAEA, CREAM = 0xFFF4EAD0, DIM = 0xFFD9C9A4, FAINT = 0xFFB9A888, GOLD = 0xFFF0D08C, OUTLINE = 0xFF140D0B, GOOD = 0xFF9BE39A, BAD = 0xFFFF9A7A;
    private static final int PAPER = 0xFFECDCB4;

    /** The skin for a stage: the same skins the HUD and the stage's other menus use. */
    static Theme skinFor(String stage) {
        return Theme.forStage(stage);
    }

    public JournalScreen(JournalPages.Snapshot snap) {
        super(Component.translatable("item.primordia.journal"));
        this.snap = snap;
        if (!tabs().contains(tab) || tab == Tab.SEARCH) tab = Tab.YOU;
        this.selected = lastRow[tab.ordinal()];
    }

    /** The next opening's tab, set by {@link #request}. Cleared once used. */
    private static Tab pendingTab;

    /** Asks the server for the journal and opens it on {@code t}; {@code Tab.PACK} lands on the team row. */
    public static void request(Tab t) {
        pendingTab = t;
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(dev.primordia.neoforge.network.OpenJournalPayload.INSTANCE);
    }

    /** The next opening's Guide page, set by {@link #requestLesson}. Cleared once used. */
    private static String pendingLesson;

    /** Asks the server for the journal and opens it on the Guide page with this id ("pack"). */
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
        showSelected();
    }

    /** Another screen is up, or none: the pictures' textures are let go of, and made again if this one comes back. */
    @Override
    public void removed() {
        super.removed();
        scene.close();
        faces.close();
        partPictures.close();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {}

    // ---- layout ------------------------------------------------------------------------------------------------

    private static final int EDGE = 9, TILE = 21, GAP = 5, GROUP = 8;

    private boolean small() { return width < 400; }

    private int shelfY() { return height - 31; }

    private int wordsY() { return shelfY() - 25; }

    /** The paper: beside what is chosen, or under a lesson's name. */
    private Tidepool.Rect paper() {
        int w = tab == Tab.GUIDE ? small() ? 194 : 208 : small() ? 176 : 200, y = tab == Tab.GUIDE ? 24 : 30;
        return new Tidepool.Rect(width - w - EDGE, y, w, Math.min(wordsY() - 8 - y, Math.max(40, written + 16)));
    }

    /** How long what is on the paper was when last drawn: a short page is on a short paper. */
    private int written = 9999;

    private boolean paperOut() { return tab == Tab.GUIDE || tab != Tab.SEARCH && notes; }

    private int pageX() { return paper().x() + 9; }

    private int pageW() { return paper().w() - 21; }

    /** Where the paper's text starts; above the screen once it is scrolled. */
    private int pageTop() { return paper().y() + 8 - paperAt; }

    /** The lowest y an entry may draw to: the paper scrolls, so there is none. */
    private int pageBottom() { return 1_000_000; }

    /** The lowest thing written on the paper so far this frame. */
    private int low;

    private int mark(int y) {
        low = Math.max(low, y);
        return y;
    }

    /** Whether a line at y can be seen on the paper. */
    private boolean seen(int y) {
        return y > paper().y() - 12 && y < paper().bottom();
    }

    // ---- new-dots: what changed since the player last looked ---------------------------------------------------

    /** Whether a word has something new: a companion that is downed or wants something, or a lesson not yet read. */
    private boolean hasNews(Word w) {
        for (Tab t : w.tabs) if (hasNews(t)) return true;
        return false;
    }

    private boolean hasNews(Tab t) {
        return switch (t) {
            case PACK -> snap.companions().stream().anyMatch(c -> c.downed() || !c.want().isEmpty());
            case GUIDE -> guideItems().stream().anyMatch(i -> isNewLesson(i.page()));
            case NEWS -> tab != Tab.NEWS && ClientNews.unread();
            case SPECIES -> anyNew("species:");
            case PARTS -> anyNew("part:");
            case LINEAGE -> isNew(dev.primordia.core.journal.JournalExtras.CHRONICLE);
            default -> false;
        };
    }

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

    /** The note on the paper drawn last, where it is, and where the way into the search is; null where there is none. */
    private String noteHere;
    private Tidepool.Rect noteBox, searchBox;

    /** Starts typing in what this page has to type in: your note on the paper, or the search. */
    public boolean padType() {
        if (tab == Tab.SEARCH) return true;
        if (paperOut() && noteHere != null) {
            if (noteKey == null) startNote(noteHere);
        } else search("");
        return true;
    }

    /** What is typed in now, so that the keys on the screen don't cover it. */
    public Tidepool.Rect padTypeBox() {
        return noteKey != null && noteBox != null ? noteBox : new Tidepool.Rect(EDGE, 8, 200, 24);
    }

    /** Whether a click there, just made, was to type. */
    public boolean padTypes(double mx, double my) {
        return noteKey != null || tab == Tab.SEARCH && searchBox != null && searchBox.contains(mx, my);
    }

    /** The keys on the screen were put away: the note is kept. */
    public void padTyped() {
        endNote(true);
    }

    /** Presses the button that matters most on this page. False if it has none, and Enter does. */
    public boolean padPress() {
        return tab != Tab.SEARCH && act();
    }

    /** Does the one thing there is to do here: the plaque's, or on to the next lesson. */
    private boolean act() {
        if (tab == Tab.GUIDE) {
            var items = guideItems();
            if (selected + 1 >= items.size()) return false;
            moveTo(selected + 1);
            return true;
        }
        Act a = head().act;
        if (a == null) return false;
        Tidepool.click();
        a.go().run();
        return true;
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
        return mark(y + 4);
    }

    // ---- links -------------------------------------------------------------------------------------------------

    /** Something to press, with or without the click of a button: collected each frame. */
    private record Link(Tidepool.Rect r, Runnable go, boolean sound) {
        Link(Tidepool.Rect r, Runnable go) { this(r, go, true); }
    }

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
        mark(y + 11);
        return w;
    }

    /** Opens the Species shelf on the entry with this id. */
    private void showSpecies(String id) {
        speciesFilter = JournalPages.SpeciesFilter.ALL; // so the entry is on the shelf
        var all = shownSpecies();
        for (int i = 0; i < all.size(); i++) if (all.get(i).id().equals(id)) { select(Tab.SPECIES, i); return; }
    }

    /** Opens the Parts shelf on this part, with the slot filter cleared so that it is there. */
    private void showPart(String id) {
        slotFilter = "";
        var all = parts();
        for (int i = 0; i < all.size(); i++) if (all.get(i).id().equals(id)) { select(Tab.PARTS, i); return; }
    }

    // ---- things on the shelf ---------------------------------------------------------------------------------------

    /** Draws a tile's picture in the square at (x, y). */
    private interface Face {
        void draw(GuiGraphics g, int x, int y);
    }

    /** One tile: what it opens, its group (a little air and a line stand between two), its name, and a share of health or -1. */
    private record Tile(Tab tab, int row, int group, String name, Face face, boolean unknown, double health, boolean fresh) {
        Tile(Tab tab, int row, int group, String name, Face face) { this(tab, row, group, name, face, false, -1, false); }
    }

    private Word word() {
        return Word.of(tab == Tab.SEARCH ? before : tab);
    }

    private Face creature(dev.primordia.core.genome.Genome body, boolean dark) {
        return (g, x, y) -> faces.draw(g, body.id() + (dark ? " dark" : ""), x + TILE / 2, y + TILE / 2, TILE - 2, (to, cx, cy, size) -> {
            if (dark) com.mojang.blaze3d.systems.RenderSystem.setShaderColor(0.10f, 0.08f, 0.07f, 1f);
            dev.primordia.neoforge.client.ui.CreaturePortrait.face(to, body, cx, cy, size * 5 / 4);
            if (dark) com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        });
    }

    /** A sprite of the kit in the middle of a tile. */
    private static Face sign(String sprite) {
        int size = sprite.startsWith("icon_") ? 12 : 16;
        return (g, x, y) -> g.blitSprite(Tidepool.sprite(sprite), x + (TILE - size) / 2, y + (TILE - size) / 2, size, size);
    }

    private Face yours() {
        return ClientForms.self().map(f -> creature(f.genome, false)).orElse(sign("nest_home"));
    }

    private static final java.util.Map<String, String> CHAPTER_ICON = java.util.Map.of("start", "icon_compass_goal", "questions", "icon_senses", "tide_pool", "icon_food", "creature",
            "icon_heart_social", "tribe", "icon_role_gatherer", "civilization", "icon_role_builder", "voyage", "icon_speed", "journal", "icon_dna");

    /** The shelf of the chosen word. */
    private List<Tile> tiles() {
        List<Tile> out = new ArrayList<>();
        var open = tabs();
        switch (word()) {
            case YOU -> {
                out.add(new Tile(Tab.YOU, 0, 0, ClientForms.self().map(f -> f.genome.name()).orElse(Tidepool.tr("journal.word.you")), yours()));
                var items = packItems();
                int group = 0;
                for (int i = 0; i < items.size(); i++) {
                    var it = items.get(i);
                    if (it.companion() != null) {
                        var c = it.companion();
                        out.add(new Tile(Tab.PACK, i, group, c.name(), c.body().map(b -> creature(b, false)).orElse(sign("icon_heart_social")), false,
                                c.loaded() && c.maxHealth() > 0 ? c.health() / c.maxHealth() : -1, c.downed() || !c.want().isEmpty()));
                        continue;
                    }
                    out.add(new Tile(Tab.PACK, i, ++group, it.heading(), sign(it.nest() != null ? "nest_home" : TEAM_ROW.equals(it.dimension()) ? "icon_heart_social"
                            : it.dimension().isEmpty() ? "pack" : "icon_order_stay")));
                }
            }
            case SPECIES -> {
                var all = shownSpecies();
                for (int i = 0; i < all.size(); i++) {
                    var e = all.get(i);
                    boolean met = e.known() == JournalPages.Known.MET;
                    out.add(new Tile(Tab.SPECIES, i, e.known().ordinal(), met ? e.name() : Tidepool.tr("journal.species.seen_title") + (e.biome().isEmpty() ? "" : ", " + e.biome()),
                            e.known() == JournalPages.Known.UNKNOWN || e.body().isEmpty() ? (g, x, y) -> {} : creature(e.body().get(), !met), !met, -1,
                            isNew(dev.primordia.core.journal.JournalExtras.speciesKey(e.id()))));
                }
            }
            case PARTS -> {
                var all = parts();
                var self = ClientForms.self().map(f -> f.genome).orElse(null);
                var worn = wornIds();
                for (int i = 0; i < all.size(); i++) {
                    var p = all.get(i);
                    var def = dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(p.id()).orElse(null);
                    out.add(new Tile(Tab.PARTS, i, worn.contains(p.id()) ? 0 : p.found() ? 1 : 2, partName(p.id()), def == null || self == null ? sign("icon_parts")
                            : (g, x, y) -> partPictures.draw(g, def, self, x + TILE / 2, y + TILE / 2, TILE - 2), !p.found(), -1,
                            isNew(dev.primordia.core.journal.JournalExtras.partKey(p.id()))));
                }
            }
            case GUIDE -> {
                int row = 0;
                for (var c : JournalGuide.CHAPTERS) {
                    out.add(new Tile(Tab.GUIDE, row, JournalGuide.LOOK_UP.contains(c.id()) || c.id().equals("start") ? c.id().equals("journal") ? 2 : 0 : 1, chapterTitle(c.id()),
                            sign(CHAPTER_ICON.getOrDefault(c.id(), "icon_dna")), false, -1, c.pages().stream().anyMatch(this::isNewLesson)));
                    row += c.pages().size();
                }
            }
            case STORY -> {
                out.add(new Tile(Tab.LINEAGE, 0, 0, Tidepool.tr("journal.chronicle.title"), sign("icon_level"), false, -1, isNew(dev.primordia.core.journal.JournalExtras.CHRONICLE)));
                var bodies = snap.bodies();
                for (int i = 0; i < bodies.size(); i++) {
                    var b = bodies.get(bodies.size() - 1 - i).body();
                    out.add(new Tile(Tab.LINEAGE, 1 + i, 1, b.name(), creature(b, false)));
                }
                if (bodies.isEmpty()) out.add(new Tile(Tab.LINEAGE, 1, 1, Tidepool.tr("journal.bodies.title"), sign("icon_parts")));
                out.add(new Tile(Tab.LINEAGE, recordsRow(), 2, Tidepool.tr("journal.records.title"), sign("icon_attack")));
                for (int i = 0; i < snap.lineage().size(); i++) {
                    String mark = snap.lineage().get(i).mark();
                    var path = dev.primordia.core.lineage.Path.ofName(mark);
                    out.add(new Tile(Tab.LINEAGE, recordsRow() + 1 + i, 3, mark, sign(path.hasIcon() ? "icon_" + path.icon : "icon_dna")));
                }
                out.add(new Tile(Tab.LINEAGE, recordsRow() + 1 + snap.lineage().size(), 3, Tidepool.tr("journal.lineage.now_title"), sign("icon_compass_unknown")));
                out.add(new Tile(Tab.NEWS, 0, 4, Tidepool.tr("journal.news.list"), sign("nest_call"), false, -1, hasNews(Tab.NEWS)));
                var cards = JournalCatalogue.shown();
                if (cards.isEmpty()) out.add(new Tile(Tab.CATALOGUE, 0, 5, Tidepool.tr("journal.catalogue.title"), sign("icon_role_builder")));
                for (int i = 0; i < cards.size(); i++) {
                    var c = cards.get(i);
                    out.add(new Tile(Tab.CATALOGUE, i, 5, JournalCatalogue.name(c), sign(JournalCatalogue.sign(c.kind()))));
                }
            }
            case HOME -> {
                out.add(new Tile(Tab.HOME, 0, 0, ClientJournal.home().name(), sign(ClientJournal.home().kind().equals("tribe") ? "icon_role_gatherer" : "plan_hall")));
                var rivals = ClientJournal.home().rivals();
                for (int i = 0; i < rivals.size(); i++) {
                    var r = rivals.get(i);
                    out.add(new Tile(Tab.HOME, i + 1, 1, r.name(), sign(r.won() ? "icon_crown" : "icon_" + dev.primordia.core.social.Feeling.of(r.relation()).icon)));
                }
            }
            case SPACE -> {
                if (open.contains(Tab.PLANETS)) {
                    var all = ShipClient.planets().planets();
                    for (int i = 0; i < all.size(); i++) {
                        String id = all.get(i).id();
                        out.add(new Tile(Tab.PLANETS, i, 0, all.get(i).name(), (g, x, y) -> JournalCatalogue.planet(g, id, x + TILE / 2, y + TILE / 2, 8, 0, 1)));
                    }
                }
                if (open.contains(Tab.RELICS)) {
                    var sets = dev.primordia.core.voyage.Relics.Set.values();
                    for (int i = 0; i < sets.length; i++) out.add(new Tile(Tab.RELICS, i, 1, Tidepool.tr("relic.set." + sets[i].id()), sign("icon_dna")));
                }
                if (open.contains(Tab.DEEDS)) for (int i = 0; i < rowsIn(Tab.DEEDS); i++)
                    out.add(new Tile(Tab.DEEDS, i, i == 0 ? 2 : 3, i == 0 ? Tidepool.tr("rank." + dev.primordia.core.voyage.Ranks.rank(ShipClient.deeds().points()))
                            : Tidepool.tr("badge." + Badges.ALL.get(i - 1).id()), sign(i == 0 ? "icon_crown" : "icon_level"), false, -1, false));
            }
        }
        return out;
    }

    /** How many rows a kind has: at least one wherever an empty page has something to say. */
    private int rowsIn(Tab t) {
        return switch (t) {
            case YOU, NEWS -> 1;
            case GUIDE -> guideItems().size();
            case SPECIES -> shownSpecies().size();
            case PARTS -> parts().size();
            case HOME -> 1 + ClientJournal.home().rivals().size();
            case LINEAGE -> recordsRow() + 2 + snap.lineage().size();
            case PACK -> packItems().size();
            case CATALOGUE -> Math.max(1, JournalCatalogue.shown().size());
            case SEARCH -> found().size();
            case RELICS -> dev.primordia.core.voyage.Relics.Set.values().length;
            case PLANETS -> ShipClient.planets().planets().size();
            case DEEDS -> 1 + Math.min(ShipClient.deeds().counts().size(), Badges.ALL.size());
        };
    }

    /** Which of the tiles is chosen, or -1. */
    private int chosen(List<Tile> tiles) {
        if (tab == Tab.SEARCH) return -1;
        int at = -1;
        for (int i = 0; i < tiles.size(); i++) {
            var t = tiles.get(i);
            if (t.tab() == tab && (tab == Tab.GUIDE ? t.row() <= selected : t.row() == selected)) at = i;
        }
        return at;
    }

    private void clampSelection() {
        int n = rowsIn(tab);
        selected = n == 0 ? 0 : Math.max(0, Math.min(selected, n - 1));
    }

    private static int tilesWide(List<Tile> tiles, int from, int to) {
        int w = 0;
        for (int i = from; i < to; i++) w += TILE + GAP + (i > from && tiles.get(i).group() != tiles.get(i - 1).group() ? GROUP : 0);
        return w;
    }

    /** How many tiles from the first one on fit across. */
    private int tilesFit(List<Tile> tiles) {
        int n = 0;
        while (shelfAt + n < tiles.size() && tilesWide(tiles, shelfAt, shelfAt + n + 1) <= width - 2 * EDGE - 18) n++;
        return Math.max(1, n);
    }

    /** Moves the shelf and the lessons so that what is chosen can be seen, with a neighbour on each side. */
    private void showSelected() {
        if (width == 0) return;
        var tiles = tiles();
        int at = chosen(tiles);
        if (at >= 0) {
            if (at - 1 < shelfAt) shelfAt = Math.max(0, at - 1);
            while (shelfAt < at && tilesWide(tiles, shelfAt, Math.min(tiles.size(), at + 2)) > width - 2 * EDGE - 18) shelfAt++;
        }
        shelfAt = Math.max(0, Math.min(shelfAt, tiles.size() - 1));
        if (tab == Tab.GUIDE) {
            listFit = Math.max(1, (wordsY() - 6 - LIST_Y) / 11);
            int k = lessonAt();
            if (k < listAt) listAt = k;
            if (k >= listAt + listFit) listAt = k - listFit + 1;
        }
    }

    private void select(Tab t, int row) {
        endNote(true);
        if (t != tab && minecraft != null) minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                dev.primordia.neoforge.sound.PrimordiaSounds.PAGE_TURN.get(), 1f, 0.6f));
        if (tab != Tab.SEARCH) {
            lastRow[tab.ordinal()] = selected;
            before = tab;
        }
        if (Word.of(t) != Word.of(tab) || tab == Tab.SEARCH) shelfAt = 0;
        if (t != Tab.SEARCH && (Word.of(t) != Word.STORY || word() != Word.STORY)) said = false;
        tab = t;
        if (t != Tab.SEARCH) {
            lastTab = t;
            lastOf.put(Word.of(t), t);
            if (Word.of(t) == Word.STORY && !said) {
                said = true;
                JournalCatalogue.ask();
            }
        }
        if (t == Tab.NEWS) ClientNews.markRead();
        selected = row;
        listAt = 0;
        changed();
    }

    /** Whether the cards of what you built have been asked for since the Story was opened. */
    private boolean said;

    /** Another thing of the same kind. */
    private void moveTo(int row) {
        endNote(true);
        String was = tab == Tab.GUIDE && selected < guideItems().size() ? guideItems().get(selected).chapter() : "";
        selected = row;
        clampSelection();
        if (tab == Tab.GUIDE && !guideItems().get(selected).chapter().equals(was)) listAt = 0;
        changed();
    }

    private void changed() {
        paperAt = 0;
        turned = 0;
        clampSelection();
        if (tab != Tab.SEARCH) lastRow[tab.ordinal()] = selected;
        // A lesson counts as read once chosen.
        if (tab == Tab.GUIDE && selected < guideItems().size()) seenLessons.add(guideItems().get(selected).page());
        showSelected();
    }

    private void choose(Word w) {
        Tab t = lastOf.getOrDefault(w, w.tabs.get(0));
        var open = tabs();
        if (!open.contains(t)) t = w.tabs.stream().filter(open::contains).findFirst().orElse(Tab.YOU);
        select(t, t == Tab.GUIDE && lastRow[t.ordinal()] == 0 ? bestLesson(currentChapter()) : lastRow[t.ordinal()]);
    }

    private void choose(Tile t) {
        int row = t.tab() == Tab.GUIDE ? bestLesson(guideItems().get(t.row()).chapter()) : t.row();
        if (t.tab() == tab) {
            Tidepool.click();
            moveTo(row);
        } else select(t.tab(), row);
    }

    /** The lesson to open a chapter on: your goal's, else the first not yet done, else its first. */
    private int bestLesson(String chapter) {
        var items = guideItems();
        int first = -1, fresh = -1;
        for (int i = 0; i < items.size(); i++) {
            if (!items.get(i).chapter().equals(chapter)) continue;
            String p = items.get(i).page();
            if (p.equals(snap.goal().lesson())) return i;
            if (first < 0) first = i;
            if (fresh < 0 && !snap.lessonsDone().contains(p) && !lessonLater(p)) fresh = i;
        }
        return Math.max(0, fresh >= 0 && !JournalGuide.LOOK_UP.contains(chapter) ? fresh : first);
    }

    private void toggleNotes() {
        endNote(true);
        notes = !notes;
        paperAt = 0;
        Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                dev.primordia.neoforge.sound.PrimordiaSounds.PAGE_TURN.get(), 1f, 0.6f));
    }

    private void scrollPaper(int by) {
        paperAt = Math.max(0, Math.min(paperAt + by, paperMost));
    }

    /** Opens the search on these words. */
    private void search(String q) {
        if (tab != Tab.SEARCH) select(Tab.SEARCH, 0);
        setQuery(q);
    }

    private void leaveSearch() {
        setQuery("");
        select(before, lastRow[before.ordinal()]);
    }

    // ---- input -----------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        // A click anywhere keeps the note being typed (a click on the note itself starts typing again).
        if (noteKey != null) endNote(true);
        if (button != 0) return super.mouseClicked(mx, my, button);
        for (Link l : List.copyOf(links)) {
            if (!l.r().contains(mx, my)) continue;
            if (l.sound()) Tidepool.click();
            l.go().run();
            return true;
        }
        if (tab != Tab.SEARCH && my < wordsY() - 4 && !(paperOut() && paper().contains(mx, my))) turning = true;
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (!turning) return super.mouseDragged(mx, my, button, dx, dy);
        turned += (float) dx * 1.5f;
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        turning = false;
        return super.mouseReleased(mx, my, button);
    }

    /** Opens the Guide on the lesson with this id ("social"), from the goal's "Show me how". */
    void showLesson(String id) {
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
        int by = -(int) Math.signum(dy != 0 ? dy : dx);
        if (tab == Tab.SEARCH) {
            moveTo(Math.max(0, selected + by));
        } else if (paperOut() && paper().contains(mx, my)) {
            scrollPaper(by * 20);
        } else if (tab == Tab.GUIDE && mx < LIST_W + 12 && my < wordsY() - 6) {
            int n = lessons().size();
            listAt = Math.max(0, Math.min(listAt + by, n - listFit));
        } else if (my > wordsY() + 10) {
            var tiles = tiles();
            if (by > 0 && shelfAt + tilesFit(tiles) >= tiles.size()) return true;
            shelfAt = Math.max(0, shelfAt + by);
        }
        return true;
    }

    @Override
    public boolean charTyped(char c, int mods) {
        if (c < ' ' || c == 127) return false;
        if (noteKey != null) {
            if (noteDraft.length() < dev.primordia.core.journal.JournalExtras.NOTE_MAX) noteDraft += c;
        } else if (tab != Tab.SEARCH) {
            if (c != ' ') search(String.valueOf(c));
        } else if (query.length() < QUERY_MAX) setQuery(query + c);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        boolean enter = key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER;
        // While a note is typed every key belongs to it: Enter keeps it, Esc drops the change.
        if (noteKey != null) {
            if (enter) endNote(true);
            else if (key == GLFW.GLFW_KEY_ESCAPE) endNote(false);
            else if (key == GLFW.GLFW_KEY_BACKSPACE && !noteDraft.isEmpty())
                noteDraft = hasControlDown() ? "" : noteDraft.substring(0, noteDraft.length() - 1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_F && hasControlDown() && tab != Tab.SEARCH) { search(""); return true; }
        if (tab == Tab.SEARCH) {
            switch (key) {
                case GLFW.GLFW_KEY_ESCAPE -> leaveSearch();
                case GLFW.GLFW_KEY_BACKSPACE -> { if (!query.isEmpty()) setQuery(hasControlDown() ? "" : query.substring(0, query.length() - 1)); }
                case GLFW.GLFW_KEY_DOWN -> moveTo(selected + 1);
                case GLFW.GLFW_KEY_UP -> moveTo(Math.max(0, selected - 1));
                case GLFW.GLFW_KEY_TAB -> leaveSearch();
                default -> { if (enter && selected < found().size()) open(found().get(selected)); }
            }
            return true;
        }
        if (enter) return act() || super.keyPressed(key, scan, mods);
        if (key == GLFW.GLFW_KEY_RIGHT || key == GLFW.GLFW_KEY_LEFT) {
            var tiles = tiles();
            int at = chosen(tiles), to = Math.max(0, Math.min(tiles.size() - 1, at + (key == GLFW.GLFW_KEY_RIGHT ? 1 : -1)));
            if (to != at && !tiles.isEmpty()) choose(tiles.get(to));
            return true;
        }
        if (key == GLFW.GLFW_KEY_DOWN || key == GLFW.GLFW_KEY_UP) {
            boolean down = key == GLFW.GLFW_KEY_DOWN;
            if (tab == Tab.GUIDE) {
                int to = selected + (down ? 1 : -1);
                if (to >= 0 && to < guideItems().size()) moveTo(to);
            } else if (!notes || !down && paperAt == 0) toggleNotes(); // up from the top of the paper puts it away
            else scrollPaper(down ? 20 : -20);
            return true;
        }
        if (key == GLFW.GLFW_KEY_TAB) {
            var all = words();
            choose(all.get(Math.floorMod(all.indexOf(word()) + ((mods & 1) != 0 ? -1 : 1), all.size())));
            return true;
        }
        if (key == GLFW.GLFW_KEY_PAGE_DOWN || key == GLFW.GLFW_KEY_PAGE_UP) { // controllers: the other stick, see the Controlify bridge
            if (!paperOut()) toggleNotes();
            else scrollPaper(key == GLFW.GLFW_KEY_PAGE_DOWN ? 60 : -60);
            return true;
        }
        if (PlayerFormClient.JOURNAL.matches(key, scan)) { onClose(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    // ---- what is chosen, in a few words -------------------------------------------------------------------------

    private record Fact(String icon, String text, int colour) {}

    /** The one thing to do with what is chosen, on the plaque at the top right. */
    private record Act(String text, Runnable go) {}

    /** What is written at the top left, who stands in the picture and where. */
    private static final class Head {
        String name = "", sub = "";
        final List<Fact> facts = new ArrayList<>();
        /** Days and what happened on them, in place of facts. */
        final List<String[]> days = new ArrayList<>();
        Act act;
        dev.primordia.core.genome.Genome body;
        boolean dark;
        String part = "";
        JournalScene.Place place;
        /** Something other than a creature that stands in the picture. */
        Hero hero;

        void fact(String icon, String text, int colour) { if (!text.isEmpty()) facts.add(new Fact(icon, text, colour)); }

        void fact(String icon, String text) { fact(icon, text, CREAM); }
    }

    private interface Hero {
        void draw(GuiGraphics g, int cx, int feet, int size, float turned);
    }

    /** The country where you stand now: at a Nest there, until there is a camp or a town. */
    private JournalScene.Place here(boolean nest) {
        boolean afloat = Stage.TIDE_POOL.equals(snap.stage());
        return new JournalScene.Place(null, afloat, JournalScene.now(), nest && !afloat ? EditorStage.Scene.NEST : EditorStage.Scene.WIDE, false);
    }

    /** A species' own country, from its biome's name. */
    private static JournalScene.Place country(String biome) {
        String land = biome.isEmpty() ? "plains" : NestFrame.land("minecraft:overworld", "minecraft:" + biome.replace(' ', '_'));
        return JournalScene.Place.of(biome.contains("ocean") ? Setting.SEABED : Setting.of(land), Daylight.DAY);
    }

    private Head head() {
        Head h = new Head();
        var self = ClientForms.self().map(f -> f.genome).orElse(null);
        h.body = self;
        h.place = here(tab == Tab.YOU || tab == Tab.PACK);
        switch (tab) {
            case YOU -> headYou(h, self);
            case PACK -> headPack(h);
            case SPECIES -> headSpecies(h);
            case PARTS -> headPart(h);
            case LINEAGE -> headStory(h);
            case NEWS -> {
                h.name = Tidepool.tr("journal.news.list");
                h.sub = Tidepool.tr("journal.news.footer");
                h.place = JournalScene.Place.of(Setting.FOREST, Daylight.NIGHT);
                var all = ClientNews.entries();
                long now = net.minecraft.Util.getMillis();
                for (int i = 0; i < Math.min(4, all.size()); i++) h.days.add(new String[]{"", all.get(i).title().getString() + ", " + ago(now - all.get(i).at())});
            }
            case CATALOGUE -> {
                h.place = JournalScene.Place.of(Setting.FOREST, Daylight.NIGHT);
                var cards = JournalCatalogue.shown();
                h.name = Tidepool.tr("journal.catalogue.title");
                if (cards.isEmpty()) break;
                var c = JournalCatalogue.coded(cards.get(Math.min(selected, cards.size() - 1)));
                h.name = JournalCatalogue.name(c);
                h.sub = JournalCatalogue.sub(c);
                for (var f : c.facts()) if (h.facts.size() < 5) h.fact("dna", Tidepool.tr("journal.catalogue.fact." + f.key()) + " " + JournalCatalogue.value(f));
                h.body = null;
                if (c.kind().space()) h.place = JournalScene.Place.SPACE;
                h.hero = (g, cx, feet, size, by) -> JournalCatalogue.model(g, c, cx - size / 2, feet - size + size / 10, cx + size / 2, feet + size / 10, by);
            }
            case HOME -> {
                var home = ClientJournal.home();
                if (selected == 0 || selected > home.rivals().size()) {
                    h.name = home.name();
                    h.sub = home.kind().equals("tribe") ? Tidepool.tr("journal.home.chief") : home.sub();
                    for (var f : home.facts()) if (h.facts.size() < 5) h.fact(homeIcon(f.label()), Tidepool.tr("journal.home.fact." + f.label()) + " " + f.value());
                    if (!snap.goal().lesson().isEmpty()) h.act = new Act(Tidepool.tr("journal.goal.how"), () -> showLesson(snap.goal().lesson()));
                } else {
                    var r = home.rivals().get(selected - 1);
                    h.name = r.name();
                    h.sub = r.won() ? homeState(r.state()) : Tidepool.bandName(r.relation());
                    h.fact(dev.primordia.core.social.Feeling.of(r.relation()).icon, (r.relation() > 0 ? "+" : "") + r.relation() + ", " + Tidepool.bandName(r.relation()));
                }
            }
            case PLANETS -> {
                var all = ShipClient.planets().planets();
                if (selected >= all.size()) break;
                var e = all.get(selected);
                h.name = e.name();
                h.sub = Tidepool.tr("journal.count", e.done(), e.lines().size()) + (e.family().isEmpty() ? "" : ", " + Tidepool.tr("journal.planets.family", e.family()));
                h.fact("health", Tidepool.tr("journal.planets.cover") + " " + e.cover() + "%", e.cover() >= 100 ? GOOD : e.cover() >= 40 ? GOLD : BAD);
                h.place = JournalScene.Place.SPACE;
                h.body = null;
                h.hero = (g, cx, feet, size, by) -> JournalCatalogue.planet(g, e.id(), cx, feet - size * 9 / 20, size * 9 / 20, dev.primordia.neoforge.client.BlueprintPreview.yaw(by), 2);
            }
            case RELICS -> {
                var s = dev.primordia.core.voyage.Relics.Set.values()[Math.min(selected, dev.primordia.core.voyage.Relics.Set.values().length - 1)];
                var found = ShipClient.relics();
                h.name = Tidepool.tr("relic.set." + s.id());
                h.sub = Tidepool.tr("journal.count", dev.primordia.core.voyage.Relics.count(s, found.keySet()), dev.primordia.core.voyage.Relics.PER_SET);
                h.place = JournalScene.Place.SPACE;
                h.body = null;
                List<String> ids = new ArrayList<>();
                for (int i = 1; i <= dev.primordia.core.voyage.Relics.PER_SET; i++) {
                    String id = s.id() + "." + i;
                    if (!found.containsKey(id)) continue;
                    ids.add(id);
                    h.fact("dna", net.minecraft.client.resources.language.I18n.get("primordia.relic." + id));
                }
                h.hero = (g, cx, feet, size, by) -> {
                    for (int i = 0; i < ids.size(); i++) JournalCatalogue.relic(g, ids.get(i), cx + (i % 3 - (Math.min(3, ids.size()) - 1) / 2f) * size / 2.4f, feet - size * 0.65f + i / 3 * size / 2.4f, size / (ids.size() == 1 ? 24f : 48f), by);
                };
            }
            case DEEDS -> {
                var d = ShipClient.deeds();
                h.place = JournalScene.Place.SPACE;
                int rank = dev.primordia.core.voyage.Ranks.rank(d.points());
                if (selected == 0 || selected > Badges.ALL.size()) {
                    h.name = d.philosophy().isEmpty() ? Tidepool.tr("rank." + rank) : Tidepool.tr("philosophy." + d.philosophy());
                    h.sub = Tidepool.tr("journal.deeds.rank_name", rank, Tidepool.tr("rank." + rank));
                    h.fact("level", Tidepool.tr("journal.deeds.points", d.points()));
                    h.fact("level", Tidepool.tr("journal.count", badgesHeld(), Badges.ALL.size()) + " " + Tidepool.tr("journal.deeds.badges"));
                } else {
                    var b = Badges.ALL.get(selected - 1);
                    int n = d.counts().get(selected - 1), tier = b.tier(n);
                    h.name = Tidepool.tr("badge." + b.id());
                    h.sub = tier == 0 ? Tidepool.tr("journal.count", n, b.next(n)) : Tidepool.tr("journal.deeds.tier_count", n, b.next(n), tier);
                }
            }
            case GUIDE, SEARCH -> { }
        }
        return h;
    }

    private static String homeIcon(String label) {
        return switch (label) {
            case "food", "days" -> "food";
            case "materials" -> "materials";
            case "money" -> "coin";
            case "guards" -> "role_guard";
            case "builders", "huts", "districts" -> "role_builder";
            case "hunters", "raids" -> "attack";
            case "gatherers" -> "role_gatherer";
            case "cities", "rivals" -> "crown";
            case "level" -> "level";
            default -> "heart_social";
        };
    }

    private void headYou(Head h, dev.primordia.core.genome.Genome self) {
        if (self == null) {
            h.name = Tidepool.tr("journal.word.you");
            h.act = new Act(Tidepool.tr("journal.goal.how"), () -> showLesson("nest"));
            return;
        }
        JournalPages.YouCard card = snap.you();
        h.name = card.isEmpty() ? self.name() : card.name();
        String diet = Tidepool.tr("diet." + dev.primordia.core.progress.Diet.of(self, dev.primordia.neoforge.data.PartDataLoader.INSTANCE).id());
        h.sub = switch (card.sub()) {
            case "" -> Tidepool.tr("journal.you.stage", stageTitle(snap.stage())) + ", " + diet;
            case "spawnling" -> Tidepool.tr("journal.you.spawnling");
            case "chief" -> Tidepool.tr("journal.you.chief", self.name());
            default -> card.sub();
        };
        if (card.alarm() && !card.today().isEmpty()) h.fact("attack", card.today(), BAD);
        var goals = ClientState.hud.goals();
        if (!goals.isEmpty()) {
            var goal = goals.get(0);
            h.fact("compass_goal", goal.text() + (goal.need() > 0 ? ", " + Math.min(goal.have(), goal.need()) + "/" + goal.need() : ""), BRIGHT);
            if (snap.goal().known()) h.fact("compass_find", placeLine(snap.goal()));
        }
        h.fact("dna", Tidepool.tr("journal.you.dna", Tidepool.number(snap.ledger().spendable())));
        if (card.chips().isEmpty()) {
            String[] v = statValues(dev.primordia.core.part.StatCalculator.profile(self, dev.primordia.neoforge.data.PartDataLoader.INSTANCE).stats());
            for (int i : new int[]{0, 2}) h.fact(STAT_ICON[i], Tidepool.tr("stat." + STAT_ICON[i]) + " " + v[i]);
        } else for (int i = 0; i < Math.min(3, card.chips().size()); i++) {
            var c = card.chips().get(i);
            h.fact(c.icon(), Tidepool.tr("journal.chip." + c.label()) + " " + c.value());
        }
        if (!snap.goal().lesson().isEmpty()) h.act = new Act(Tidepool.tr("journal.goal.how"), () -> showLesson(snap.goal().lesson()));
    }

    private void headPack(Head h) {
        var items = packItems();
        if (selected >= items.size()) return;
        PackItem it = items.get(selected);
        var c = it.companion();
        if (c != null) {
            h.body = c.body().orElse(null);
            h.name = c.name();
            h.sub = (h.body == null ? "" : h.body.name() + ", ") + Tidepool.tr("journal.pack.tier." + c.tier().id());
            if (c.downed()) h.fact("downed", Tidepool.tr("journal.pack.downed"), BAD);
            h.fact(switch (c.order()) { case "follow", "hunt", "stay" -> "order_" + c.order(); default -> "food"; }, Tidepool.tr("journal.pack.order." + c.order()));
            if (!c.job().equals("idle")) h.fact("role_" + (c.job().equals("fisher") ? "gatherer" : c.job()), Tidepool.tr("journal.pack.job." + c.job()));
            if (!c.downed() && c.loaded() && c.maxHealth() > 0)
                h.fact("health", Tidepool.number(Math.round(c.health())) + "/" + Tidepool.number(Math.round(c.maxHealth())), c.health() < c.maxHealth() / 3 ? BAD : CREAM);
            h.fact("compass_find", whereFromHere(c.dimension(), c.x(), c.z()));
            if (!c.want().isEmpty()) h.fact("heart_social", Tidepool.tr("journal.pack.want_short." + c.want(), c.favourite().isEmpty() ? "" : itemName(c.favourite())), GOLD);
            var body = h.body;
            if (body != null) kindOf(body).ifPresent(e -> h.act = new Act(Tidepool.tr("journal.act.kind"), () -> showSpecies(e.id())));
            return;
        }
        h.name = it.heading();
        if (it.nest() != null) {
            var n = it.nest();
            h.sub = dimensionName(n.dimension());
            h.fact("compass_find", whereFromHere(n));
            h.fact("level", Tidepool.tr("journal.nests.level") + " " + Tidepool.tr("journal.nests.level_value", n.level(), n.radius()));
            h.fact("heart_social", Tidepool.tr("journal.nests.living") + " " + n.residents().size() + "/" + n.residentCapacity());
            // Whoever lives there stands for it.
            h.body = selected + 1 < items.size() && items.get(selected + 1).companion() != null ? items.get(selected + 1).companion().body().orElse(null) : null;
        } else if (TEAM_ROW.equals(it.dimension())) {
            askTeam();
            var info = TeamScreen.last;
            h.sub = info.inTeam() ? info.name().isEmpty() ? Tidepool.tr("team.count", info.members().size(), info.maxSize()) : info.name() : Tidepool.tr("team.title_none");
            for (var m : info.members()) if (h.facts.size() < 6) h.fact(m.downed() ? "downed" : "heart_social", m.name() + ", " + m.state(), m.downed() ? BAD : CREAM);
            if (info.inTeam()) h.act = new Act(Tidepool.tr("team.open_menu"), () -> minecraft.setScreen(new TeamScreen()));
        } else if (it.dimension().isEmpty()) {
            h.sub = Tidepool.tr("journal.pack.slots", snap.companions().stream().filter(JournalPages.CompanionRow::inPack).count(), snap.progress().packSlots());
        }
    }

    private static String itemName(String id) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(id)).getDescription().getString();
    }

    private void headSpecies(Head h) {
        var entries = shownSpecies();
        h.body = null;
        if (entries.isEmpty()) {
            h.name = Tidepool.tr(speciesFilter != JournalPages.SpeciesFilter.ALL ? "journal.species.filter." + speciesFilter.id : "journal.species.none_title");
            return;
        }
        var e = entries.get(Math.min(selected, entries.size() - 1));
        h.body = e.known() == JournalPages.Known.UNKNOWN ? null : e.body().orElse(null);
        h.place = country(e.biome());
        var met = snap.met(e.id());
        h.dark = met.isEmpty();
        if (met.isEmpty()) {
            h.name = Tidepool.tr(e.known() == JournalPages.Known.UNKNOWN ? "journal.species.unknown" : "journal.species.seen_title");
            h.sub = e.biome().isEmpty() ? "" : Tidepool.tr("journal.species.home", e.biome());
            h.fact("senses", Tidepool.tr("journal.species.go_closer"));
            return;
        }
        var s = met.get();
        h.name = s.name();
        h.sub = e.biome().isEmpty() ? "" : livesIn(e);
        h.fact("heart_social", (s.bond().isEmpty() ? bandName(s.band()) : bondName(s.bond())) + ", " + (s.reputation() > 0 ? "+" : "") + s.reputation(),
                s.band() == Reputation.Band.HOSTILE || s.bond().equals("DOMINATED") ? BAD : s.band() == Reputation.Band.NEUTRAL ? CREAM : s.band() == Reputation.Band.WARY ? GOLD : GOOD);
        if (h.body != null) {
            var diet = dev.primordia.core.progress.Diet.of(h.body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
            String icon = StatusScreen.dietIcon(diet);
            h.fact(icon == null ? "food" : icon, Tidepool.tr("diet." + diet.id()));
        }
        h.fact("senses", Tidepool.tr("journal.species.study", dev.primordia.core.progress.StudyLadder.count(s.study()), dev.primordia.core.progress.StudyLadder.RUNGS));
        // The Goal Scent and your page's compass lead to the nearest herd of this species.
        boolean tracking = snap.goal().tracking().equals(s.id());
        if (tracking && snap.goal().known()) h.fact("compass_find", placeLine(snap.goal()), GOLD);
        h.act = new Act(Tidepool.tr(tracking ? "journal.act.untrack" : "journal.act.track"), () -> net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                new dev.primordia.neoforge.network.TrackSpeciesPayload(tracking ? "" : s.id())));
    }

    private void headPart(Head h) {
        var all = parts();
        h.place = JournalScene.Place.of(Setting.PEAKS, Daylight.DAY);
        if (all.isEmpty()) return;
        var p = all.get(Math.min(selected, all.size() - 1));
        boolean wearing = wornIds().contains(p.id());
        h.name = partName(p.id());
        h.sub = slotName(p.slot()) + ", " + (wearing ? Tidepool.tr("journal.parts.wearing_short") : Tidepool.tr(p.found() ? "journal.parts.found" : "journal.parts.locked").toLowerCase(java.util.Locale.ROOT));
        h.part = p.id();
        if (!wearing) h.body = specimen(p.id());
        h.dark = !p.found();
        var def = dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(p.id()).orElse(null);
        if (!p.found()) {
            h.fact("lock", p.note());
            h.act = new Act(Tidepool.tr("journal.parts.where"), () -> { if (!notes) toggleNotes(); });
        } else {
            wearers(p.id()).stream().filter(e -> e.known() == JournalPages.Known.MET).findFirst()
                    .ifPresent(e -> h.act = new Act(Tidepool.tr("journal.act.wearer"), () -> showSpecies(e.id())));
        }
        if (def == null) return;
        for (var d : JournalPages.compare(def, java.util.Optional.empty())) {
            if (h.facts.size() >= 4) break;
            h.fact(d.stat(), Tidepool.tr("stat." + d.stat()) + " " + statText(JournalPages.STATS.indexOf(d.stat()), d.delta()));
        }
        for (String a : def.abilities()) {
            var ab = dev.primordia.core.companion.Abilities.REGISTRY.get(a).orElse(null);
            if (ab != null && h.facts.size() < 6) h.fact("speed", ab.name());
        }
        h.fact("dna", Tidepool.tr("journal.parts.cost", def.cost(), def.complexity()));
    }

    private void headStory(Head h) {
        h.place = JournalScene.Place.of(Setting.FOREST, Daylight.NIGHT);
        var bodies = snap.bodies();
        var lines = snap.chronicle();
        h.act = lines.isEmpty() ? null : new Act(Tidepool.tr(net.minecraft.Util.getMillis() - copiedAt < 2000 ? "journal.chronicle.copied" : "journal.act.copy"), () -> {
            Minecraft.getInstance().keyboardHandler.setClipboard(storyText(lines));
            copiedAt = net.minecraft.Util.getMillis();
        });
        if (selected == 0) {
            h.name = Tidepool.tr("journal.chronicle.title");
            h.sub = Tidepool.tr("journal.chronicle.count", lines.size());
            days(h, Long.MIN_VALUE, Long.MAX_VALUE);
        } else if (selected < recordsRow()) {
            if (bodies.isEmpty()) { h.name = Tidepool.tr("journal.bodies.title"); return; }
            int at = bodies.size() - selected;
            var e = bodies.get(at);
            h.body = e.body();
            h.name = e.body().name().isEmpty() ? Tidepool.tr("journal.bodies.title") : e.body().name();
            h.sub = selected == 1 ? Tidepool.tr("journal.bodies.now", e.day() + 1) : Tidepool.tr("journal.act.days", e.day() + 1, bodies.get(at + 1).day() + 1);
            days(h, e.day(), selected == 1 ? Long.MAX_VALUE : bodies.get(at + 1).day());
        } else if (selected == recordsRow()) {
            h.name = Tidepool.tr("journal.records.title");
            for (var r : JournalPages.records(snap)) if (h.facts.size() < 5) h.fact("level", Tidepool.tr("journal.records." + r.key()) + " " + r.value());
        } else {
            int mark = selected - recordsRow() - 1;
            if (mark < snap.lineage().size()) {
                var r = snap.lineage().get(mark);
                h.name = r.mark();
                h.sub = r.stage();
                h.body = r.body().orElse(h.body);
                h.fact("level", Tidepool.tr("journal.chronicle.day", r.day() + 1));
            } else {
                h.name = Tidepool.tr("journal.lineage.now_title");
                if (!snap.lean().isEmpty()) h.sub = Tidepool.tr("journal.lineage.leaning", leanMark());
            }
        }
    }

    /** The last few things that happened from one day to another. */
    private void days(Head h, long from, long to) {
        var lines = snap.chronicle();
        for (int i = lines.size() - 1; i >= 0 && h.days.size() < 5; i--)
            if (lines.get(i).day() >= from && lines.get(i).day() <= to) h.days.add(new String[]{String.valueOf(lines.get(i).day() + 1), chronicleText(lines.get(i))});
    }

    /** The first row of the Story after your bodies: the records. */
    private int recordsRow() {
        return 1 + Math.max(1, snap.bodies().size());
    }

    // ---- drawing ---------------------------------------------------------------------------------------------

    /** What to say beside the mouse, once everything else is drawn. */
    private List<String> tip;

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        mouseX = mx;
        mouseY = my;
        tip = null;
        links.clear();
        noteHere = null;
        noteBox = searchBox = null;
        faces.frame(g, "");
        ClientForms.self().ifPresent(f -> partPictures.frame(g, f.genome));
        Head h = head();
        drawPicture(g, h);
        // Darker at the top and behind the shelf, so that the words can be read over any country.
        g.fillGradient(0, 0, width, 75, 0x6A120B08, 0x00120B08);
        g.fillGradient(0, shelfY() - 44, width, shelfY() + 1, 0x00120B08, 0x9A120B08);
        g.fillGradient(0, shelfY() + 1, width, height, 0x9A120B08, 0xD0120B08);
        if (tab == Tab.SEARCH) drawSearch(g);
        else if (tab == Tab.GUIDE) drawGuide(g);
        else {
            int right = width - EDGE;
            if (h.act != null) right = plaque(g, h.act.text(), right, h.act.go()) - GAP;
            right = plaque(g, Tidepool.tr(notes ? "journal.act.close" : "journal.act.notes"), right, this::toggleNotes);
            drawHead(g, h, right - 8 - EDGE);
            if (notes) drawPaper(g, () -> drawPage(g));
        }
        drawWords(g);
        drawShelf(g);
        if (tip != null) T.tooltip(g, font, tip, mx, my, width, height);
    }

    private void drawPicture(GuiGraphics g, Head h) {
        boolean guide = tab == Tab.GUIDE, out = paperOut();
        JournalScene.Place place = guide ? JournalScene.Place.of(Setting.SEA, Daylight.DUSK) : h.place;
        double cx = width * (small() ? out ? 0.24 : 0.57 : out ? 0.37 : 0.5), feet = height * (small() ? 0.70 : 0.735), tall = Math.min(small() ? out ? 92 : 118 : 150, height * 0.56);
        if (height > 270) tall *= Math.min(1.6, height / 270.0);
        boolean body = !guide && tab != Tab.SEARCH && h.hero == null && h.body != null;
        float yaw = dev.primordia.neoforge.client.ui.CreaturePortrait.FRONT + turned + (float) Math.sin(net.minecraft.Util.getMillis() / 2600.0) * 4;
        var face = new dev.primordia.core.look.FaceInput(Math.max(-0.6, Math.min(0.6, (mouseX - cx) / 150.0)), Math.max(-0.3, Math.min(0.3, (mouseY - feet + tall / 2) / 200.0)),
                body ? h.body.name().hashCode() : 0, false, false);
        scene.draw(g, width, height, place, body ? new JournalScene.Who(h.body, h.dark, h.part) : JournalScene.Who.NOBODY, cx, feet, tall, yaw, face);
        if (h.hero != null && !guide) {
            h.hero.draw(g, (int) cx, (int) feet, (int) tall, turned);
            g.flush();
            com.mojang.blaze3d.systems.RenderSystem.clear(256, Minecraft.ON_OSX);
        }
    }

    private static final double[][] ROUND = {{-0.5, 0}, {0.5, 0}, {0, -0.5}, {0, 0.5}, {0.5, 0.5}, {-0.5, 0.5}, {0, 1}, {0.5, 1}};

    /** Text over the picture, with a thin dark line round it. {@code align}: 0 starts at x, 0.5 has its middle there, 1 ends there. */
    private void say(GuiGraphics g, Component text, int x, int y, int colour, double align) {
        int left = (int) Math.round(x - font.width(text) * align);
        for (double[] o : ROUND) {
            g.pose().pushPose();
            g.pose().translate(o[0], o[1], 0);
            g.drawString(font, text, left, y, OUTLINE, false);
            g.pose().popPose();
        }
        g.drawString(font, text, left, y, colour, false);
    }

    private void say(GuiGraphics g, String text, int x, int y, int colour) { say(g, Component.literal(text), x, y, colour, 0); }

    /** Text over the picture on as many lines as it takes, but no more than {@code most}; returns the y under it. */
    private int sayWrapped(GuiGraphics g, String text, int x, int y, int w, int colour, double align, int most) {
        for (var line : font.getSplitter().splitLines(text, w, net.minecraft.network.chat.Style.EMPTY)) {
            if (most-- <= 0) break;
            say(g, Component.literal(line.getString()), x, y, colour, align);
            y += 10;
        }
        return y;
    }

    /** A bone plaque that ends at {@code right}; returns where it starts. */
    private int plaque(GuiGraphics g, String text, int right, Runnable go) {
        int w = font.width(text) + 15;
        var r = new Tidepool.Rect(right - w, 8, w, 14);
        g.blitSprite(Tidepool.sprite(r.contains(mouseX, mouseY) ? "hide_bone_hover" : "hide_bone"), r.x(), r.y(), r.w(), r.h());
        g.drawString(font, text, r.x() + 8, r.y() + 3, 0xFF33200F, false);
        links.add(new Link(r, go, true));
        return r.x();
    }

    private void drawHead(GuiGraphics g, Head h, int room) {
        shade(g, 0, small() ? 130 : 190);
        say(g, Tidepool.title(Tidepool.fitTitle(font, h.name, room)), EDGE, 10, BRIGHT, 0);
        say(g, Tidepool.fit(font, h.sub, room), EDGE, 22, DIM);
        int y = 37, w = small() ? 128 : Math.min(170, width / 2 - 70);
        if (paperOut()) w = Math.min(w, paper().x() - EDGE - 16);
        for (String[] d : h.days) {
            int x = EDGE;
            if (!d[0].isEmpty()) {
                say(g, Component.literal(d[0]), EDGE + 12, y, GOLD, 1);
                x += 17;
            }
            y = sayWrapped(g, d[1], x, y, w - x + EDGE, CREAM, 0, 2) + 3;
        }
        for (Fact f : h.facts) {
            g.blitSprite(Tidepool.sprite("icon_" + f.icon()), EDGE - 1, y - 1, 9, 9);
            y = sayWrapped(g, f.text(), EDGE + 12, y, w - 12, f.colour(), 0, 2) + 2;
            if (y > wordsY() - 24) break;
        }
    }

    /** The one row of words, with the way into the search at its end. */
    private void drawWords(GuiGraphics g) {
        int y = wordsY(), gap = 12, all = 0;
        var words = words();
        for (Word w : words) all += font.width(w.label());
        if (all + gap * (words.size() - 1) > width - 2 * EDGE - 16) gap = 6;
        int x = EDGE;
        for (Word w : words) {
            String s = w.label();
            int sw = font.width(s);
            var r = new Tidepool.Rect(x - gap / 2, y - 5, sw + gap, 17);
            boolean on = tab != Tab.SEARCH && word() == w;
            say(g, s, x, y, on ? BRIGHT : r.contains(mouseX, mouseY) ? GOLD : DIM);
            if (on) {
                g.fill(x - 1, y + 10, x + sw + 1, y + 13, OUTLINE);
                g.fill(x, y + 11, x + sw, y + 12, CREAM);
            }
            if (hasNews(w)) newDot(g, x + sw + 1, y - 3);
            if (!on) links.add(new Link(r, () -> choose(w), false));
            x += sw + gap;
        }
        String find = PadKeys.type.get().map(b -> Tidepool.tr("journal.search.hint_pad", b)).orElseGet(() -> Tidepool.tr("journal.search.hint"));
        boolean words2 = x + font.width(find) + 4 <= width - EDGE;
        int fw = words2 ? font.width(find) : 10;
        searchBox = new Tidepool.Rect(width - EDGE - fw - 4, y - 5, fw + 8, 17);
        boolean hot = searchBox.contains(mouseX, mouseY);
        if (words2) say(g, Component.literal(find), width - EDGE, y, hot ? GOLD : FAINT, 1);
        else g.blitSprite(Tidepool.sprite("search"), width - EDGE - 10, y - 2, 11, 11);
        links.add(new Link(searchBox, () -> search(""), true));
    }

    private void drawShelf(GuiGraphics g) {
        var tiles = tiles();
        int at = chosen(tiles), fit = tilesFit(tiles), x = EDGE, shelf = shelfY();
        Tile hovered = null;
        int hoveredX = 0;
        for (int i = shelfAt; i < tiles.size() && i < shelfAt + fit; i++) {
            Tile t = tiles.get(i);
            if (i > shelfAt && t.group() != tiles.get(i - 1).group()) {
                g.fill(x + 1, shelf + 3, x + 2, shelf + TILE - 3, 0x66ECDFBF);
                x += GROUP;
            }
            var r = new Tidepool.Rect(x - 2, shelf - 4, TILE + 4, TILE + 10);
            boolean on = i == at, hot = r.contains(mouseX, mouseY);
            int y = shelf - (on ? 3 : hot ? 1 : 0);
            g.fill(x - 1, y - 1, x + TILE + 1, y + TILE + 1, 0xFF1A0F0A);
            g.fill(x, y, x + TILE, y + TILE, on ? GOLD : hot ? BRIGHT : 0xFFB9A27C);
            g.fillGradient(x + 1, y + 1, x + TILE - 1, y + TILE - 1, 0xFF7A6754, 0xFF2F231C);
            g.enableScissor(x + 1, y + 1, x + TILE - 1, y + TILE - 1);
            t.face().draw(g, x, y);
            g.disableScissor();
            if (t.unknown()) {
                if (t.tab() == Tab.PARTS) g.fill(x + 1, y + 1, x + TILE - 1, y + TILE - 1, 0xB0140D0B);
                say(g, Component.literal("?"), x + TILE / 2 + 1, y + 7, DIM, 0.5);
            }
            if (t.health() >= 0 && t.health() < 0.99) {
                g.fill(x, shelf + TILE + 1, x + TILE, shelf + TILE + 4, 0xFF1A0F0A);
                g.fill(x + 1, shelf + TILE + 2, x + 1 + (int) Math.round((TILE - 2) * t.health()), shelf + TILE + 3, t.health() < 0.34 ? 0xFFF0805C : 0xFF7AE2CE);
            }
            if (t.fresh()) newDot(g, x + TILE - 4, y - 2);
            if (hot) { hovered = t; hoveredX = x + TILE / 2; }
            links.add(new Link(r, () -> choose(t), false));
            x += TILE + GAP;
        }
        if (hovered != null) {
            int half = font.width(hovered.name()) / 2;
            say(g, Component.literal(hovered.name()), Math.max(EDGE + half, Math.min(width - EDGE - half, hoveredX)), shelf - 13, BRIGHT, 0.5);
        }
        if (fit < tiles.size()) {
            int most = tiles.size() - fit;
            for (int d = -1; d <= 1; d += 2) {
                boolean can = d < 0 ? shelfAt > 0 : shelfAt + fit < tiles.size();
                int ax = width - EDGE - (d < 0 ? 14 : 5);
                var r = new Tidepool.Rect(ax - 2, shelf + 2, 9, 17);
                say(g, d < 0 ? "<" : ">", ax, shelf + 7, !can ? 0xFF6B5B45 : r.contains(mouseX, mouseY) ? GOLD : CREAM);
                int by = d * Math.max(1, fit - 2);
                if (can) links.add(new Link(r, () -> shelfAt = Math.max(0, Math.min(shelfAt + by, tiles().size() - 1)), true));
            }
        }
        String filter = filterName();
        if (filter != null && hovered == null) {
            int fw = font.width(filter);
            var r = new Tidepool.Rect(width - EDGE - fw - 3, shelf - 15, fw + 6, 12);
            say(g, Component.literal(filter), width - EDGE, shelf - 13, r.contains(mouseX, mouseY) ? GOLD : FAINT, 1);
            links.add(new Link(r, this::turnFilter, true));
        }
    }

    /** What the shelf shows of its kind ("All species >"), or null where there is no choice. */
    private String filterName() {
        return switch (tab) {
            case SPECIES -> Tidepool.tr("journal.species.filter." + speciesFilter.id) + " >";
            case PARTS -> (slotFilter.isEmpty() ? Tidepool.tr("journal.parts.filter.all") : slotName(slotFilter)) + " >";
            case CATALOGUE -> JournalCatalogue.filterName() + " >";
            default -> null;
        };
    }

    private void turnFilter() {
        switch (tab) {
            case SPECIES -> {
                var all = JournalPages.SpeciesFilter.values();
                speciesFilter = all[(speciesFilter.ordinal() + 1) % all.length];
            }
            case PARTS -> {
                List<String> all = new ArrayList<>(slots());
                all.add(0, "");
                slotFilter = all.get((Math.max(0, all.indexOf(slotFilter)) + 1) % all.size());
            }
            case CATALOGUE -> JournalCatalogue.turnFilter(1);
            default -> { return; }
        }
        shelfAt = 0;
        moveTo(0);
    }

    /** The one paper, with whatever is written on it cut off at its edges, and a thumb when there is more than fits. */
    private void drawPaper(GuiGraphics g, Runnable page) {
        var p = paper();
        g.fill(p.x() + 1, p.y() + 2, p.right() + 2, p.bottom() + 2, 0x60000000);
        g.fill(p.x() - 1, p.y(), p.right() + 1, p.bottom(), 0xFF1A0F0A);
        g.fill(p.x(), p.y() - 1, p.right(), p.bottom() + 1, 0xFF1A0F0A);
        g.fill(p.x(), p.y(), p.right(), p.bottom(), PAPER);
        g.fill(p.x(), p.y(), p.right(), p.y() + 1, 0xFFFFF6DC);
        g.fill(p.x(), p.bottom() - 2, p.right(), p.bottom(), 0xFFC5A873);
        int mx = mouseX, my = mouseY;
        if (!p.contains(mx, my)) mouseX = mouseY = -9999; // nothing under the mouse is on the paper
        int first = links.size();
        low = pageTop();
        g.enableScissor(p.x() + 1, p.y() + 3, p.right() - 1, p.bottom() - 3);
        page.run();
        g.flush();
        g.disableScissor();
        mouseX = mx;
        mouseY = my;
        // What is scrolled off the paper can't be pressed.
        for (int i = links.size() - 1; i >= first; i--) if (links.get(i).r().y() < p.y() || links.get(i).r().bottom() > p.bottom()) links.remove(i);
        int inside = p.h() - 14, all = low - pageTop();
        written = all;
        paperMost = Math.max(0, all - inside);
        paperAt = Math.min(paperAt, paperMost);
        if (paperMost == 0) return;
        int track = p.h() - 14, thumb = Math.max(12, track * inside / all), top = p.y() + 7 + (track - thumb) * paperAt / paperMost;
        g.fill(p.right() - 6, p.y() + 7, p.right() - 4, p.bottom() - 7, 0x4078542C);
        g.fill(p.right() - 6, top, p.right() - 4, top + thumb, 0xFF8A5A2C);
    }

    /** Everything there is to say about what is chosen. */
    private void drawPage(GuiGraphics g) {
        switch (tab) {
            case YOU -> drawYou(g);
            case PACK -> drawPack(g);
            case SPECIES -> drawSpecies(g);
            case PARTS -> drawPart(g);
            case LINEAGE -> {
                if (selected == 0) drawChronicle(g);
                else if (selected < recordsRow()) drawBody(g);
                else if (selected == recordsRow()) drawRecords(g);
                else drawLineage(g);
            }
            case HOME -> drawHome(g);
            case NEWS -> drawNews(g);
            case PLANETS -> drawPlanet(g);
            case RELICS -> drawRelics(g);
            case DEEDS -> drawDeeds(g);
            case CATALOGUE -> drawCatalogue(g);
            case GUIDE, SEARCH -> { }
        }
        String foot = switch (tab) {
            case SPECIES -> Tidepool.tr("journal.species.footer", knownCount(), catalogue().size());
            case PARTS -> Tidepool.tr("journal.parts.footer", snap.progress().partsFound(), snap.progress().partsTotal());
            case HOME -> Tidepool.tr("journal.home.footer." + ClientJournal.home().kind());
            case PACK -> Tidepool.tr("journal.pack.footer", snap.companions().size(), snap.progress().packSlots());
            case PLANETS -> Tidepool.tr("journal.planets.footer", ShipClient.planets().waymarks(), ShipClient.planets().waymarksNeeded());
            case RELICS -> Tidepool.tr("journal.relics.footer", dev.primordia.core.voyage.Relics.finished(ShipClient.relics().keySet()).size());
            case DEEDS -> Tidepool.tr("journal.deeds.footer", ShipClient.deeds().points());
            default -> "";
        };
        if (!foot.isEmpty()) drawWrapped(g, foot, pageX(), low + 6, pageW(), T.muted());
    }

    /** Where a page starts: its name is already over the picture, so there is only {@code right} to say, if anything. */
    private int pageTitle(GuiGraphics g, String title, String right) {
        int y = pageTop();
        if (right.isEmpty()) return y;
        g.drawString(font, Tidepool.fit(font, right, pageW()), pageX(), y, T.muted(), false);
        return mark(y + 13);
    }

    private int drawWrapped(GuiGraphics g, String text, int x, int y, int w, int colour) {
        for (FormattedCharSequence line : font.split(FormattedText.of(text), w)) {
            if (seen(y)) g.drawString(font, line, x, y, colour, false);
            y += 10;
        }
        return mark(y);
    }

    /** A label on the left and a value on the right, like "Hunted ... 3 times". */
    private int fact(GuiGraphics g, String label, String value, int y, int valueColour) {
        g.drawString(font, label, pageX(), y, T.muted(), false);
        Tidepool.right(g, font, value, pageX() + pageW(), y, valueColour, false);
        return mark(y + 11);
    }

    /** A section heading on the paper; returns the y under it. */
    private int section(GuiGraphics g, String title, String right, int y) {
        return section(g, pageX(), pageW(), title, right, y);
    }

    // ---- the Guide: chapters by stage --------------------------------------------------------------------------

    /** One lesson, and the chapter it is in. */
    private record GuideItem(String chapter, String page) {}

    /** Lessons chosen since the game started, so new ones can carry a dot. */
    private static final Set<String> seenLessons = new HashSet<>();

    /** The chapter of the player's stage: the Creature chapter before hatching. */
    private String currentChapter() {
        String s = snap.stage();
        for (var c : JournalGuide.CHAPTERS) if (c.id().equals(s)) return s;
        return Stage.CREATURE;
    }

    /** A stage chapter still ahead: marked "later", but it can be read ahead. */
    private boolean chapterLater(String id) {
        int o = Stage.order(id);
        return o >= 0 && o > Stage.order(currentChapter());
    }

    private static final List<GuideItem> LESSONS = JournalGuide.CHAPTERS.stream().flatMap(c -> c.pages().stream().map(p -> new GuideItem(c.id(), p))).toList();

    private static List<GuideItem> guideItems() {
        return LESSONS;
    }

    /** The lessons of the chapter that is open. */
    private List<GuideItem> lessons() {
        String c = guideItems().get(Math.min(selected, guideItems().size() - 1)).chapter();
        return guideItems().stream().filter(i -> i.chapter().equals(c)).toList();
    }

    /** Which of its chapter's lessons is open. */
    private int lessonAt() {
        return Math.max(0, lessons().indexOf(guideItems().get(Math.min(selected, guideItems().size() - 1))));
    }

    private static String chapterTitle(String id) {
        return Tidepool.tr("journal.guide.chapter." + id);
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

    /** A small tick mark. */
    private static void tick(GuiGraphics g, int x, int y, int colour) {
        g.fill(x, y + 4, x + 2, y + 6, colour);
        g.fill(x + 1, y + 5, x + 3, y + 7, colour);
        for (int i = 0; i < 5; i++) g.fill(x + 3 + i, y + 5 - i, x + 5 + i, y + 7 - i, colour);
    }

    private static final int LIST_Y = 38, LIST_W = 106;

    /** The chapter's lessons down the left, the lesson on the paper, and between them its scene, acted on the beach. */
    private void drawGuide(GuiGraphics g) {
        var item = guideItems().get(Math.min(selected, guideItems().size() - 1));
        String id = item.page();
        var lessons = lessons();
        int n = lessons.size(), room = small() ? 88 : LIST_W, at = lessonAt(), base = selected - at;
        var sheet = paper();
        shade(g, 0, small() ? 130 : 190);
        say(g, Tidepool.title(Tidepool.fitTitle(font, chapterTitle(item.chapter()), sheet.x() - EDGE - 6)), EDGE, 10, BRIGHT, 0);
        int done = (int) lessons.stream().filter(i -> snap.lessonsDone().contains(i.page())).count();
        say(g, Tidepool.fit(font, JournalGuide.LOOK_UP.contains(item.chapter()) ? Tidepool.tr("journal.guide.pages", n) : chapterLater(item.chapter())
                ? Tidepool.tr("journal.guide.lessons_later", n) : Tidepool.tr("journal.guide.lessons", n, done), sheet.x() - EDGE - 6), EDGE, 22, DIM);
        listFit = Math.max(1, (wordsY() - 6 - LIST_Y) / 11);
        listAt = Math.max(0, Math.min(listAt, n - listFit));
        for (int k = listAt; k < n && k < listAt + listFit; k++) {
            String p = lessons.get(k).page();
            int y = LIST_Y + (k - listAt) * 11, row = base + k;
            var r = new Tidepool.Rect(EDGE - 3, y - 2, room + 6, 11);
            boolean on = k == at, was = snap.lessonsDone().contains(p), goal = p.equals(snap.goal().lesson()), hot = r.contains(mouseX, mouseY);
            int x = on ? EDGE + 5 : EDGE, right = EDGE + room;
            if (on) g.fill(EDGE, y + 1, EDGE + 2, y + 6, GOLD);
            say(g, Tidepool.fit(font, Tidepool.tr("journal.guide." + p + ".title"), right - x - (was || goal || isNewLesson(p) ? 10 : 0)), x, y,
                    on ? GOLD : hot ? BRIGHT : lessonLater(p) ? 0xFFA8977A : DIM);
            if (goal) Tidepool.gem(g, "dna", right - 7, y);
            else if (was) tick(g, right - 8, y - 1, GOOD);
            else if (isNewLesson(p)) newDot(g, right - 6, y + 1);
            if (hot) {
                tip = new ArrayList<>(List.of(Tidepool.tr("journal.guide." + p + ".title")));
                if (goal) tip.add(Tidepool.tr("journal.guide.your_goal"));
                if (lessonLater(p)) tip.add(Tidepool.tr("journal.guide.later"));
            }
            if (!on) links.add(new Link(r, () -> moveTo(row), true));
        }
        if (n > listFit) {
            int track = wordsY() - 8 - LIST_Y, thumb = Math.max(8, track * listFit / n), top = LIST_Y + (track - thumb) * listAt / (n - listFit);
            g.fill(3, LIST_Y, 5, LIST_Y + track, 0x66140D0B);
            g.fill(3, top, 5, top + thumb, 0xFFC8B18A);
        }
        say(g, Tidepool.title(Tidepool.fitTitle(font, Tidepool.tr("journal.guide." + id + ".title"), sheet.w())), sheet.x() + 2, 10, BRIGHT, 0);
        drawPaper(g, () -> drawLesson(g, item, at == 0));
        int x0 = EDGE + room + 6, w = sheet.x() - x0 - 6;
        if (!small() && w >= 110) dev.primordia.core.journal.JournalScenes.forPage(id).ifPresent(s -> drawScene(g, s, x0, w));
    }

    /** A dark side to the picture, fading out to the right. */
    private void shade(GuiGraphics g, int from, int to) {
        for (int x = from; x < to; x += 4) g.fill(x, 0, x + 4, height, (int) (0x96 * Math.pow(1 - (x - from) / (double) (to - from), 1.4)) << 24 | 0x120B08);
    }

    private void drawLesson(GuiGraphics g, GuideItem it, boolean first) {
        JournalGuide.Page p = JournalGuide.page(it.page());
        int x = pageX(), w = pageW(), y = pageTop();
        if (first) y = drawWrapped(g, Tidepool.tr("journal.guide.chapter." + it.chapter() + ".about"), x, y, w, T.muted()) + 5;
        for (int i = 0; i < p.paragraphs().size(); i++) {
            String key = "primordia.ui.journal.guide." + p.id() + "." + i;
            String text = net.minecraft.client.resources.language.I18n.exists(key) ? net.minecraft.client.resources.language.I18n.get(key) : p.paragraphs().get(i);
            y = drawWrapped(g, ClientJournal.guideText(text), x, y, w, T.text()) + 5;
        }
        if (p.id().equals("squad_upgrades") || p.id().equals("recruits")) link(g, Tidepool.tr("troops.all") + " >", x, y, false, TroopScreen::openAll);
        else if (p.id().equals("shipyard")) {
            if (shipAgain) drawWrapped(g, Tidepool.tr("journal.guide.shipyard.replayed"), x, y, w, T.muted());
            else link(g, Tidepool.tr("journal.guide.shipyard.replay") + " >", x, y, false, () -> {
                shipAgain = true;
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.voyage.VoyagePayloads.Yard(
                        net.minecraft.core.BlockPos.ZERO, net.minecraft.Util.NIL_UUID, "learn", "again", 0));
            });
        }
    }

    /** Whether the First ship guide was set to play again from here. */
    private boolean shipAgain;

    // ---- the Guide's scenes ----------------------------------------------------------------------------------

    /** The scene's page, the step shown, and when that step started (ms). */
    private String scenePage = "";
    private int sceneStep, scenePrevStep = -1;
    private long stepStart;
    /** Steps advance on their own every few seconds until the player picks one by hand. */
    private boolean sceneAuto = true;
    private static final long STEP_MS = 3600, SLIDE_MS = 600;

    private void goToStep(int step, boolean byHand) {
        scenePrevStep = sceneStep;
        sceneStep = step;
        stepStart = net.minecraft.Util.getMillis();
        if (byHand) sceneAuto = false;
    }

    /**
     * Plays a scene between {@code x} and {@code x + w}, on the ground of the picture: the step's creatures and items in their
     * spots (an actor that moved since the last step slides over), floating signs, keys and bars, what it shows written above, and
     * a dot for each step to press.
     */
    private void drawScene(GuiGraphics g, dev.primordia.core.journal.JournalScenes.Scene scene, int x, int w) {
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
        int gy = (int) (height * 0.70), mid = x + w / 2;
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
                    dev.primordia.neoforge.client.ui.CreaturePortrait.draw(g, body, cx - 38, base - 62, cx + 38, base + 8, yaw, 8, false,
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
                    g.drawString(font, k, cx - font.width(k) / 2, base - 3, 0xFF33200F, false);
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
        g.flush();
        com.mojang.blaze3d.systems.RenderSystem.clear(256, Minecraft.ON_OSX);

        // What it shows, over their heads.
        String cap = sceneText(scene.page(), sceneStep, "caption", step.caption()), sub = sceneText(scene.page(), sceneStep, "sub", step.sub());
        int lines = font.split(FormattedText.of(cap), w).size() + font.split(FormattedText.of(sub), w).size();
        int y = Math.max(LIST_Y, gy - 84 - lines * 10);
        y = sayWrapped(g, cap, mid, y, w, BRIGHT, 0.5, 9);
        sayWrapped(g, sub, mid, y + 1, w, DIM, 0.5, 9);

        for (int i = 0; i < n; i++) {
            int dx = mid - n * 4 + i * 8, dy = gy + 14, to = i;
            boolean on = i == sceneStep;
            g.fill(dx, dy, dx + 6, dy + 6, OUTLINE);
            g.fill(dx + 1, dy + 1, dx + 5, dy + 5, on ? GOLD : 0xFF6B5B45);
            links.add(new Link(new Tidepool.Rect(dx - 1, dy - 3, 8, 12), () -> goToStep(to, true), true));
        }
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
        return new int[]{cx, isAbove(s) ? ground - 74 : ground + 2};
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

    /** What the Species shelf shows; kept while the game runs. */
    private static JournalPages.SpeciesFilter speciesFilter = JournalPages.SpeciesFilter.ALL;

    /** The catalogue entries on the Species shelf: the catalogue through its filter. */
    private List<JournalPages.CatalogueEntry> shownSpecies() {
        // The ones you know stand first, then the dark shapes, then those nobody has told you of.
        return JournalPages.filter(snap.catalogue(), snap.species(), speciesFilter).stream().sorted(Comparator.comparingInt(JournalScreen::unknown)).toList();
    }

    private int knownCount() {
        int n = 0;
        for (var e : catalogue()) if (e.known() != JournalPages.Known.UNKNOWN) n++;
        return n;
    }

    private static int unknown(JournalPages.CatalogueEntry e) {
        return switch (e.known()) { case MET -> 0; case SEEN -> 1; case UNKNOWN -> 2; };
    }

    private int mouseX, mouseY;

    /** A live model in a box; {@code shadow} draws it as a dark shape (seen but not met). */
    private void portrait(GuiGraphics g, dev.primordia.core.genome.Genome body, int x0, int y0, int x1, int y1, boolean shadow) {
        if (shadow) com.mojang.blaze3d.systems.RenderSystem.setShaderColor(0.16f, 0.13f, 0.11f, 1f);
        dev.primordia.neoforge.client.ui.CreaturePortrait.draw(g, body, x0, y0, x1, y1, dev.primordia.neoforge.client.ui.CreaturePortrait.FRONT,
                12, false, new dev.primordia.core.look.FaceInput(0, 0, body.name().hashCode(), false, false));
        if (shadow) com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
    }

    /** The chosen species. Met: what they are, then the field notes that open up as you befriend more of them, then your history. */
    private void drawSpecies(GuiGraphics g) {
        var entries = shownSpecies();
        int x = pageX(), w = pageW(), y = pageTop();
        if (entries.isEmpty()) {
            drawWrapped(g, Tidepool.tr(speciesFilter != JournalPages.SpeciesFilter.ALL ? "journal.species.filter.none" : "journal.species.none"), x, y, w, T.text());
            return;
        }
        var e = entries.get(Math.min(selected, entries.size() - 1));
        if (e.known() == JournalPages.Known.UNKNOWN) {
            drawWrapped(g, Tidepool.tr("journal.species.unknown_text", e.biome()), x, y, w, T.text());
            return;
        }
        var met = snap.met(e.id());
        var body = e.body().orElse(null);
        if (met.isEmpty()) {
            y = drawWrapped(g, Tidepool.tr(e.biome().isEmpty() ? "journal.species.seen_text_nowhere" : "journal.species.seen_text", e.biome()), x, y, w, T.text()) + 4;
            if (body != null) drawGoodAt(g, body, x, y, w);
            return;
        }
        JournalPages.SpeciesRow s = met.get();
        looked(dev.primordia.core.journal.JournalExtras.speciesKey(s.id()));
        String habit = habitText(e.habit());
        if (!habit.isEmpty()) y = drawWrapped(g, habit, x, y, w, T.muted()) + 2;
        int ink = s.bond().equals("DOMINATED") ? BAD_INK : bandColour(s.band());
        g.drawString(font, s.bond().isEmpty() ? bandName(s.band()) : bondName(s.bond()), x, y, ink, false);
        Tidepool.right(g, font, (s.reputation() > 0 ? "+" : "") + s.reputation(), x + w, y, ink, false);
        Tidepool.relationBar(g, x, y + 10, w, s.reputation());
        y += 20;
        drawStudy(g, s.study(), x, y, w);
        y += 13;
        if (body != null) {
            y = drawGoodAt(g, body, x, y, w);
            y = drawOutline(g, body, s.pieces(), x, y, w);
        }
        int left = dev.primordia.core.progress.StudyLadder.RUNGS - dev.primordia.core.progress.StudyLadder.count(s.study());
        if (left > 0) y = drawWrapped(g, Tidepool.tr("journal.species.firsts_left", left), x, y, w, T.text());
        y = drawFieldNotes(g, s, body, y + 5) + 3;
        drawSpeciesHistory(g, s, y);
    }

    /**
     * Under the field notes: your note, where and when you last saw one, then your history with it, a dated line for each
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

    /** Field notes, each tier opening as you befriend more of them (Hunter's Journal style). */
    private int drawFieldNotes(GuiGraphics g, JournalPages.SpeciesRow s, dev.primordia.core.genome.Genome body, int y) {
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
            y = noteTier(g, y, true, Tidepool.tr("journal.species.tier.ally"), Tidepool.tr("journal.species.parts", String.join(", ", parts)), lx, lw);
        } else if (s.bond().equals("DOMINATED")) {
            y = noteTier(g, y, true, Tidepool.tr("journal.species.tier.ally"), Tidepool.tr("journal.species.dominated"), lx, lw);
        } else {
            y = noteTier(g, y, false, Tidepool.tr("journal.species.tier.ally"),
                    Tidepool.tr("journal.species.learn_parts", Math.min(s.befriended(), need), need), lx, lw);
        }
        return y;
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
        this.tip = tip;
    }

    /** What this species' body would be good at, in work pips (Nest system design). */
    private int drawGoodAt(GuiGraphics g, dev.primordia.core.genome.Genome body, int x, int y, int w) {
        var good = dev.primordia.neoforge.client.ui.WorkPips.best(body);
        if (good.isEmpty() || y + 9 > pageBottom()) return y;
        if (dev.primordia.neoforge.client.ui.WorkPips.rowWidth(font, good) > w) good = good.subList(0, 1);
        dev.primordia.neoforge.client.ui.WorkPips.row(g, font, good, x, y, T.text(), dev.primordia.neoforge.client.ui.WorkPips.CARD_ON,
                dev.primordia.neoforge.client.ui.WorkPips.CARD_OFF);
        if (mouseX >= x && mouseX < x + w && mouseY >= y - 1 && mouseY < y + 9) tip = List.of(Tidepool.tr("work.good_at"), Tidepool.tr("work.tip"));
        return mark(y + 12);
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
        if (mouseX >= x && mouseX < x + w && mouseY >= y - 1 && mouseY < ty + 9) this.tip = tip;
        return mark(ty + 13);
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
        return mark(y + 3);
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

    /** The parts on the shelf: worn ones first, then the others you found, then the locked ones. */
    private List<JournalPages.PartRow> parts() {
        var worn = wornIds();
        List<JournalPages.PartRow> out = new ArrayList<>();
        for (var p : snap.parts()) if (slotFilter.isEmpty() || p.slot().equals(slotFilter)) out.add(p);
        if (out.isEmpty()) out.addAll(snap.parts());
        out.sort(Comparator.comparingInt(p -> worn.contains(p.id()) ? 0 : p.found() ? 1 : 2));
        return out;
    }

    /** The slots that have parts, in the order the editor lists them. */
    private List<String> slots() {
        java.util.TreeSet<String> s = new java.util.TreeSet<>(Comparator.comparingInt((String id) -> dev.primordia.core.part.PartSlot.byId(id)
                .map(dev.primordia.core.part.PartSlot::ordinal).orElse(99)).thenComparing(id -> id));
        for (var p : snap.parts()) s.add(p.slot());
        return new ArrayList<>(s);
    }

    /** Part ids on your body now. */
    private Set<String> wornIds() {
        Set<String> out = new HashSet<>();
        ClientForms.self().ifPresent(f -> f.genome.parts().forEach(pp -> out.add(pp.partId())));
        return out;
    }

    private static final String[] STAT_FMT = {"%+.0f", "%+.0f%%", "%+.1f", "%+.0f", "%+.0f", "%+.2f"};

    /** A stat value as the journal shows it: speed as a percentage of the base walk. */
    private static String statText(int i, double v) {
        return String.format(java.util.Locale.ROOT, STAT_FMT[i], i == 1 ? v / 0.22 * 100 : v);
    }

    /**
     * One part: cost and complexity, one sentence on what it is for, its stats against the part you wear in that slot, its
     * abilities and any diet change; then how it is unlocked, the species you know that wear it, and how you found it.
     */
    private void drawPart(GuiGraphics g) {
        var all = parts();
        if (all.isEmpty()) {
            return;
        }
        JournalPages.PartRow p = all.get(Math.min(selected, all.size() - 1));
        looked(dev.primordia.core.journal.JournalExtras.partKey(p.id()));
        int x = pageX(), w = pageW(), y = pageTop();
        var def = dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(p.id()).orElse(null);
        if (def != null) y = drawPartDoes(g, p, def, x, y, w) + 4;
        drawPartWhere(g, p, y);
    }

    /** What a part does: returns the y under it. */
    private int drawPartDoes(GuiGraphics g, JournalPages.PartRow p, dev.primordia.core.part.PartDefinition def, int x, int y, int w) {
        int bottom = pageBottom();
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
                y = drawClipped(g, Tidepool.tr("journal.parts.changes_diet", Tidepool.tr("diet." + after.id())), x + 11, y, w - 11, WARY_INK, bottom);
            }
        }
        return mark(y);
    }

    /** Under what a part does: how to unlock it, the species you know that wear it, and how you found it. */
    private void drawPartWhere(GuiGraphics g, JournalPages.PartRow p, int y) {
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
        var wearers = wearers(p.id());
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
            y = mark(y + 22);
        }
    }

    /** The species you know that wear this part. */
    private List<JournalPages.CatalogueEntry> wearers(String part) {
        List<JournalPages.CatalogueEntry> out = new ArrayList<>();
        for (var e : catalogue()) {
            if (e.known() == JournalPages.Known.UNKNOWN || e.body().isEmpty()) continue;
            if (e.body().get().parts().stream().anyMatch(pp -> pp.partId().equals(part))) out.add(e);
        }
        return out;
    }

    private static final String[] ABILITY_KEY = {"ability1", "ability2", "ability3", "ability4"};

    /** Wrapped text that stops at {@code bottom}. */
    private int drawClipped(GuiGraphics g, String text, int x, int y, int w, int colour, int bottom) {
        for (FormattedCharSequence line : font.split(FormattedText.of(text), w)) {
            if (y + 9 > bottom) break;
            if (seen(y)) g.drawString(font, line, x, y, colour, false);
            y += 10;
        }
        return mark(y);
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

    /** Your team may have changed since it was last heard of: asks once. */
    private void askTeam() {
        if (teamAsked || minecraft.getConnection() == null) return;
        teamAsked = true;
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(dev.primordia.neoforge.network.TeamActionPayload.refresh());
    }

    /** Your team: its members with level and state, and a way to leave (was the Team screen on K). */
    private void drawTeam(GuiGraphics g) {
        askTeam();
        var info = TeamScreen.last;
        int y = pageTitle(g, info.inTeam() && !info.name().isEmpty() ? info.name() : Tidepool.tr(info.inTeam() ? "team.title" : "team.title_none"),
                info.inTeam() ? Tidepool.tr("team.count", info.members().size(), info.maxSize()) : "");
        if (!info.inTeam()) {
            for (String line : Tidepool.tr(info.scoreboard() ? "team.help_scoreboard" : "team.help").split("\n"))
                y = drawWrapped(g, line, pageX(), y, pageW(), T.text()) + 2;
            return;
        }
        for (var m : info.members()) {
            int ink = m.downed() ? BAD_INK : T.text();
            String tag = (m.leader() ? " " + Tidepool.tr("team.leader_tag") : "") + (m.self() ? " " + Tidepool.tr("team.you") : "");
            g.drawString(font, Tidepool.fit(font, m.name() + tag, pageW() - 40), pageX(), y, ink, false);
            Tidepool.right(g, font, Tidepool.tr("level_short", m.level()), pageX() + pageW(), y, T.head(), false);
            g.drawString(font, Tidepool.fit(font, m.state(), pageW()), pageX(), y + 10, m.downed() ? BAD_INK : T.muted(), false);
            y = mark(y + 22);
        }
        if (!info.scoreboard())
            link(g, Tidepool.tr("team.leave"), pageX(), y + 2, false,
                    () -> minecraft.setScreen(new TeamScreen())); // the team menu says what leaving costs before it is done
    }

    private void drawPack(GuiGraphics g) {
        var items = packItems();
        if (selected >= items.size()) return;
        PackItem it = items.get(selected);
        if (it.companion() != null) { drawCompanion(g, it.companion()); return; }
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
     * One companion: its order, job, health and where it is, then the one thing you can act on (its care request, with time
     * left and reward), its bond as five named tiers, its stats, what each ability does for you, what it likes, and its kind.
     */
    private void drawCompanion(GuiGraphics g, JournalPages.CompanionRow c) {
        var body = c.body().orElse(null);
        int x = pageX(), w = pageW(), ix = x, iw = w, y, iy = pageTop();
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
        y = iy + 15;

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
        y = drawClipped(g, gives, x, y, w, T.text(), pageBottom()) + 5;
        drawCompanionBody(g, c, body, y);
    }

    /** The rest about a companion: stats, what its abilities do for you, what it likes, and its kind. */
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
        y = drawClipped(g, sig.effect.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + sig.effect.substring(1) + ".", x, y, w, T.text(), bottom) + 2;
        // What it can do, for you as a companion.
        y = section(g, Tidepool.tr("journal.pack.can_do"), "", y);
        List<String> abilities = new ArrayList<>(profile.abilities());
        java.util.Collections.sort(abilities);
        if (abilities.isEmpty()) {
            g.drawString(font, Tidepool.tr("journal.pack.no_abilities"), x, y, T.muted(), false);
            y += 11;
        }
        for (String a : abilities) {
            if (y + 9 > bottom) break;
            var ab = dev.primordia.core.companion.Abilities.REGISTRY.get(a).orElse(null);
            String name = ab != null ? ab.name() : a.substring(a.indexOf(':') + 1).replace('_', ' ');
            Tidepool.gem(g, "coral", x, y + 1);
            y = drawClipped(g, name + ": " + (ab != null ? ab.description() : ""), x + 10, y, w - 10, T.text(), bottom);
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
            y = mark(y + 18);
        }
        // Its kind: a card that opens its species entry.
        var kind = kindOf(body);
        if (kind.isPresent()) {
            var e = kind.get();
            T.card(g, x, y, w, 20);
            mark(y + 22);
            portrait(g, body, x + 2, y + 1, x + 24, y + 19, false);
            g.drawString(font, Tidepool.fit(font, e.name().isEmpty() ? body.name() : e.name(), w - 80), x + 27, y + 2, T.cardText(), false);
            var row = snap.met(e.id());
            String standing = row.map(r -> r.bond().isEmpty() ? bandName(r.band()) : bondName(r.bond())).orElse(Tidepool.tr("journal.pack.its_kind"));
            g.drawString(font, Tidepool.fit(font, standing, w - 80), x + 27, y + 11, row.map(r -> bandColour(r.band())).orElse(T.cardMuted()), false);
            String id = e.id();
            link(g, Tidepool.tr("journal.link.species"), x + w - 5, y + 6, true, () -> showSpecies(id));
        }
    }

    /** What the book has on a body's own kind. */
    private java.util.Optional<JournalPages.CatalogueEntry> kindOf(dev.primordia.core.genome.Genome body) {
        return catalogue().stream().filter(e -> e.body().map(b -> b.id().equals(body.id())).orElse(false)
                || e.known() != JournalPages.Known.UNKNOWN && e.name().equals(body.name())).findFirst();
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
        return mark(y + (chips.size() + 1) / 2 * 13);
    }

    /** One finished stage: its mark, the body at that moment, what earned it and what it did next. */
    private void drawLineage(GuiGraphics g) {
        List<JournalPages.LineageRow> rows = snap.lineage();
        int selected = this.selected - recordsRow() - 1; // the chronicle, the bodies and the records come first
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

    /**
     * The chronicle, newest day first: a heading for each day, then that day's lines. A line too long for the paper
     * is cut and shows whole when pointed at.
     */
    private void drawChronicle(GuiGraphics g) {
        looked(dev.primordia.core.journal.JournalExtras.CHRONICLE);
        var shown = dev.primordia.core.journal.Chronicle.only(snap.chronicle(), chronicleGroup);
        var days = dev.primordia.core.journal.Chronicle.byDay(shown);
        var pages = dev.primordia.core.journal.Chronicle.pages(days, Integer.MAX_VALUE);
        int y = pageTop();
        if (!snap.chronicle().isEmpty()) {
            // Which lines are shown, clicked to step through the groups.
            link(g, Tidepool.tr("journal.chronicle.group." + chronicleGroup.id, shown.size()), pageX(), y, false, () -> {
                var all = dev.primordia.core.journal.Chronicle.Group.values();
                chronicleGroup = all[(chronicleGroup.ordinal() + 1) % all.length];
                paperAt = 0;
            });
            y += 14;
        }
        if (pages.isEmpty()) {
            drawWrapped(g, Tidepool.tr(snap.chronicle().isEmpty() ? "journal.chronicle.empty" : "journal.chronicle.group.none"), pageX(), y, pageW(), T.muted());
            return;
        }
        for (var line : pages.get(0)) {
            if (!seen(y)) {
                y += 10;
                continue;
            }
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
                if (font.width(text) > pageW() - 12 && hover(mouseX, mouseY, pageX(), y - 1, pageW(), 10)) tip = List.of(text);
            }
            y += 10;
        }
        mark(y);
    }

    // ---- the bodies worn: how the creature changed ----------------------------------------------------------------

    /** A body the player has worn: its generation and day, and the parts it gained and lost against the body before. */
    private void drawBody(GuiGraphics g) {
        var bodies = snap.bodies();
        int x = pageX(), w = pageW(), y = pageTop(), bottom = pageBottom();
        if (bodies.isEmpty()) {
            drawWrapped(g, Tidepool.tr("journal.bodies.empty"), x, y, w, T.muted());
            return;
        }
        int at = bodies.size() - selected; // the first is the body worn now
        var e = bodies.get(at);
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

    private void drawRecords(GuiGraphics g) {
        int y = pageTop();
        for (var r : JournalPages.records(snap)) {
            String label = Tidepool.tr("journal.records." + r.key());
            y = fact(g, label, Tidepool.fit(font, r.value(), pageW() - font.width(label) - 8), y, T.text());
        }
    }

    // ---- Search: every page, from anywhere ------------------------------------------------------------------

    /** What is typed in the search. */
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
            int row = recordsRow() + 1 + i; // the chronicle, the bodies and the records come first
            add.accept(new dev.primordia.core.journal.JournalSearch.Item(dev.primordia.core.journal.JournalSearch.Kind.LINEAGE, String.valueOf(row), r.mark(),
                    r.stage() + ". " + r.detail() + ". " + r.effect()), () -> select(Tab.LINEAGE, row));
        }
        if (tabs().contains(Tab.HOME)) {
            var rivals = ClientJournal.home().rivals();
            for (int i = 0; i < rivals.size(); i++) {
                var r = rivals.get(i);
                int row = i + 1; // your own home comes first
                add.accept(new dev.primordia.core.journal.JournalSearch.Item(dev.primordia.core.journal.JournalSearch.Kind.RIVAL, String.valueOf(row), r.name(),
                        (r.won() ? homeState(r.state()) : Tidepool.bandName(r.relation())) + ". " + r.note()), () -> select(Tab.HOME, row));
            }
        }
        var cards = JournalCatalogue.all();
        for (var c : cards) add.accept(new dev.primordia.core.journal.JournalSearch.Item(dev.primordia.core.journal.JournalSearch.Kind.BUILT, c.id(), JournalCatalogue.name(c), JournalCatalogue.sub(c)),
                () -> select(Tab.CATALOGUE, JournalCatalogue.rowOf(c)));
        var lines = snap.chronicle();
        for (int i = lines.size() - 1; i >= 0; i--) { // newest first, so equal hits list the latest on top
            var e = lines.get(i);
            Runnable to = chronicleGo(e);
            add.accept(new dev.primordia.core.journal.JournalSearch.Item(dev.primordia.core.journal.JournalSearch.Kind.CHRONICLE, String.valueOf(i), chronicleText(e),
                    Tidepool.tr("journal.chronicle.day", e.day() + 1)), to != null ? to : () -> select(Tab.LINEAGE, 0));
        }
        return out;
    }

    private void open(Found f) {
        Tidepool.click();
        query = "";
        f.go().run();
    }

    /** What is typed, and what was found for it, over the darkened picture. */
    private void drawSearch(GuiGraphics g) {
        g.fill(0, 0, width, height, 0x73120B08);
        boolean caret = net.minecraft.Util.getMillis() / 500 % 2 == 0;
        // A long query shows its end, where the typing is.
        String shown = query;
        while (font.width(Tidepool.title(shown)) > width - 2 * EDGE - 10 && shown.length() > 1) shown = shown.substring(1);
        say(g, Tidepool.title(shown + (caret ? "_" : "")), EDGE, 10, BRIGHT, 0);
        var f = found();
        String line = query.isBlank() ? Tidepool.tr(f.isEmpty() ? "journal.search.hint" : "journal.search.footer_pins") : f.isEmpty() ? Tidepool.tr("journal.search.none", query.trim())
                : PadKeys.press.get().map(b -> Tidepool.tr("journal.search.footer_pad", b)).orElseGet(() -> Tidepool.tr("journal.search.footer"));
        say(g, Tidepool.fit(font, line, width - 2 * EDGE), EDGE, 23, DIM);
        int w = Math.min(330, width - 2 * EDGE), y = 40, fit = Math.max(1, (wordsY() - 10 - y - 10) / 12), top = Math.max(0, Math.min(selected - fit / 2, f.size() - fit));
        if (f.isEmpty()) {
            sayWrapped(g, Tidepool.tr(query.isBlank() ? "journal.search.how" : "journal.search.none_help"), EDGE, y, w, CREAM, 0, 12);
            return;
        }
        for (int i = top; i < f.size() && i < top + fit; i++) {
            Found hit = f.get(i);
            var it = hit.hit().item();
            var r = new Tidepool.Rect(EDGE - 3, y - 2, w + 6, 12);
            boolean on = i == selected, hot = r.contains(mouseX, mouseY);
            String kind = Tidepool.tr("journal.search.kind." + it.kind().id), title = Tidepool.fit(font, it.title(), w - font.width(kind) - 8);
            if (on) g.fill(EDGE, y + 1, EDGE + 2, y + 6, GOLD);
            int x = on ? EDGE + 5 : EDGE;
            say(g, title, x, y, on ? GOLD : hot ? BRIGHT : CREAM);
            say(g, kind, x + font.width(title) + 8, y, FAINT);
            links.add(new Link(r, () -> open(hit), false));
            y += 12;
            if (on && !hit.hit().snippet().isEmpty()) {
                say(g, Tidepool.fit(font, hit.hit().snippet(), w - 5), EDGE + 5, y - 1, DIM);
                y += 11;
            }
        }
    }

    // ---- News: what the game told you this session, in place of chat scroll-back -------------------------------

    /** Title ink for an alert on the News page: the danger red. */
    private static final int ALERT_INK = 0xFFB0301E;

    /** "just now", "4 min ago", "2 h ago". */
    private static String ago(long ms) {
        long min = ms / 60_000L;
        if (min < 1) return Tidepool.tr("journal.news.now");
        if (min < 60) return Tidepool.tr("journal.news.min", min);
        return Tidepool.tr("journal.news.hours", min / 60);
    }

    /** Everything the game told you this session, the newest first. */
    private void drawNews(GuiGraphics g) {
        int x = pageX(), w = pageW(), y = pageTop();
        List<ClientNews.Entry> all = ClientNews.entries();
        if (all.isEmpty()) {
            drawWrapped(g, Tidepool.tr("journal.news.empty"), x, y, w, T.muted());
            return;
        }
        long now = net.minecraft.Util.getMillis();
        for (ClientNews.Entry e : all) {
            y = drawWrapped(g, e.title().getString(), x, y, w, e.alert() ? ALERT_INK : T.head());
            y = drawWrapped(g, ago(now - e.at()), x, y, w, T.muted());
            // Its own colours were picked for the dark chat, and can't be read on paper.
            if (!e.detail().getString().isEmpty()) y = drawWrapped(g, e.detail().getString(), x, y, w, e.alert() ? ALERT_INK : T.text());
            y = mark(y + 5);
        }
    }

    // ---- your tribe or town, and the planets ----------------------------------------------------------------------

    /** A won rival's state as words: "Won", or a held city's kind ("Befriended"). */
    private static String homeState(String state) {
        if (state.equals("won")) return Tidepool.tr("journal.road.rival.won");
        return dev.primordia.core.civ.rival.HeldKind.byId(state).map(k -> k.displayName).orElse(state);
    }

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
            y = mark(y + 11);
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
        for (int i = 1; i <= dev.primordia.core.voyage.Relics.PER_SET; i++) {
            String id = s.id() + "." + i, where = found.get(id);
            if (where == null) {
                Tidepool.gem(g, "sand", pageX() + 1, y + 1);
                g.drawString(font, Tidepool.tr("journal.relics.unknown"), pageX() + 11, y, T.muted(), false);
                y = mark(y + 12);
                continue;
            }
            tick(g, pageX(), y, GOOD_INK);
            g.drawString(font, Tidepool.fit(font, net.minecraft.client.resources.language.I18n.get("primordia.relic." + id), pageW() - 11), pageX() + 11, y, T.text(), false);
            y += 10;
            y = drawWrapped(g, Tidepool.tr("journal.relics.where", where) + " " + net.minecraft.client.resources.language.I18n.get("primordia.relic." + id + ".text"), pageX() + 11, y, pageW() - 11, T.muted()) + 3;
        }
    }

    // ---- what you built and met -------------------------------------------------------------------------------------

    /** A card: its numbers, who made it, and what can be done with it. The thing itself stands in the picture. */
    private void drawCatalogue(GuiGraphics g) {
        int x = pageX(), w = pageW(), y = pageTop();
        var cards = JournalCatalogue.shown();
        if (cards.isEmpty()) {
            drawWrapped(g, Tidepool.tr(!JournalCatalogue.asked() ? "journal.catalogue.wait" : JournalCatalogue.onShelf() ? "journal.catalogue.how_shelf" : "journal.catalogue.how"), x, y, w, T.muted());
            return;
        }
        var c = JournalCatalogue.coded(cards.get(Math.min(selected, cards.size() - 1)));
        for (var f : c.facts()) y = fact(g, Tidepool.tr("journal.catalogue.fact." + f.key()), JournalCatalogue.value(f), y, T.text());
        y += 3;
        for (String line : JournalCatalogue.lines(c, JournalScreen::dimensionName)) y = drawWrapped(g, line, x, y, w, T.text());
        y += 5;
        for (var a : JournalCatalogue.actions(c)) {
            link(g, Tidepool.fit(font, Tidepool.tr("journal.catalogue.do." + a.key()) + " >", w), x, y, false, a.go());
            y += 12;
        }
        if (!JournalCatalogue.said().isEmpty()) drawWrapped(g, JournalCatalogue.said(), x, y, w, GOOD_INK);
    }

    /** For {@link CatalogueShots}: the card on this row, with its paper out. */
    void devCatalogue(int row) {
        notes = true;
        select(Tab.CATALOGUE, row);
    }

    /** For {@link DevShots}: this row of the species, with its paper out. */
    void devSpecies(int row) {
        notes = true;
        select(Tab.SPECIES, row);
    }

    /** For {@link DevShots}: this row of the badges, with its paper out. */
    void devShow(int row) {
        notes = true;
        select(Tab.DEEDS, row);
    }

    /** For {@link JournalShots}: anything there is, with its paper out or away. */
    void devOpen(Tab t, int row, boolean paper) {
        notes = paper;
        select(t, row);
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
            y = mark(y + 12);
        }
        for (var k : dev.primordia.core.voyage.GearRules.from(b.id()))
            y = drawWrapped(g, Tidepool.tr("journal.deeds.gear", net.minecraft.network.chat.Component.translatable("item.primordia.gear_" + k.id).getString()), pageX(), y + 3, pageW(), T.text());
    }

    /** What the Totem or Town Hall shows, read-only, or a rival with the one relationship bar. Actions stay at the block. */
    private void drawHome(GuiGraphics g) {
        var home = ClientJournal.home();
        int y = pageTop();
        if (selected == 0) for (var f : home.facts())
            y = fact(g, Tidepool.tr("journal.home.fact." + f.label()), Tidepool.fit(font, f.value(), pageW() - 70), y, T.text());
        var rivals = home.rivals();
        if (selected == 0 || selected > rivals.size()) {
            if (rivals.isEmpty()) drawWrapped(g, Tidepool.tr("journal.home.empty"), pageX(), y + 4, pageW(), T.muted());
            return;
        }
        var r = rivals.get(selected - 1);
        var band = dev.primordia.core.social.Reputation.band(r.relation());
        g.drawString(font, Tidepool.fit(font, r.name(), pageW() - 60), pageX(), y, T.text(), false);
        Tidepool.right(g, font, r.won() ? homeState(r.state()) : Tidepool.bandName(r.relation()), pageX() + pageW(), y, r.won() ? T.dna() : band.colour, false);
        y += 11;
        if (home.kind().equals("town")) Tidepool.icon(g, dev.primordia.core.social.Feeling.of(r.relation()).icon, pageX() + pageW() - 9, y - 1); // a city's feelings are a face
        else Tidepool.relationBar(g, pageX(), y, pageW(), r.relation());
        y += home.kind().equals("town") ? 0 : 9;
        mark(y);
        if (!r.note().isEmpty()) drawWrapped(g, r.note(), pageX(), y, pageW() - (home.kind().equals("town") ? 12 : 0), T.muted());
    }

    // ---- you ---------------------------------------------------------------------------------------------------

    static final String[] STAT_ICON = {"health", "speed", "attack", "armour", "senses", "jump"};

    /** You: what to do now and the road out of the stage, your numbers and what you can open, then where your DNA comes from. */
    private void drawYou(GuiGraphics g) {
        int x = pageX(), w = pageW();
        if (ClientForms.self().isEmpty()) {
            drawWrapped(g, Tidepool.tr("journal.you.unhatched"), x, pageTop(), w, T.text());
            return;
        }
        drawNext(g, x, pageTop(), w, pageBottom());
        drawSelf(g, x, low + 6, w);
        drawLedger(g, x, low + 6, w);
    }

    /** Your numbers, and what opens from here in this stage. */
    private void drawSelf(GuiGraphics g, int x, int y, int w) {
        var genome = ClientForms.self().orElseThrow().genome;
        var profile = dev.primordia.core.part.StatCalculator.profile(genome, dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
        JournalPages.YouCard card = snap.you();
        String stage = snap.stage();
        y = section(g, x, w, genome.name(), Tidepool.tr("journal.you.generation", genome.generation()), y);
        // Six chips: the body's stats for a creature, the stage's own numbers otherwise.
        if (card.chips().isEmpty()) y = statChips(g, profile.stats(), x, y, w) + 2;
        else y = chips(g, card.chips(), x, y, w, "journal.chip.") + 2;

        // Links for the stage.
        if (Stage.TIDE_POOL.equals(stage)) {
            // The Swim Editor (the old status key's job for a Spawnling): the server checks the mate and the water.
            link(g, Tidepool.fit(font, Tidepool.tr("journal.you.swim_editor"), w), x, y, false,
                    () -> net.neoforged.neoforge.network.PacketDistributor.sendToServer(dev.primordia.neoforge.network.OpenSwimEditorPayload.INSTANCE));
            y += 10;
        } else if (Stage.TRIBE.equals(stage)) {
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.you.totem"), w), x, y, T.muted(), false);
            y = mark(y + 10);
        } else if (Stage.CIVILIZATION.equals(stage)) {
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.you.town_hall"), w), x, y, T.muted(), false);
            y = mark(y + 10);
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
                link(g, Tidepool.fit(font, home, w), x, low, false, () -> {
                    var items = packItems();
                    for (int i = 0; i < items.size(); i++) if (items.get(i).nest() == n) { select(Tab.PACK, i); return; }
                });
            });
        }
    }

    /** The next goal, the road out of this stage, today's line. */
    private void drawNext(GuiGraphics g, int x, int y, int w, int bottom) {
        T.heading(g, font, Tidepool.tr("journal.goal.title"), x, y, w);
        y += 14;
        var goals = ClientState.hud.goals();
        if (goals.isEmpty()) {
            y = drawWrapped(g, Tidepool.tr("journal.goal.none"), x, y, w, T.muted()) + 4;
        } else {
            var goal = goals.get(0);
            JournalPages.GoalPlace place = snap.goal();
            int ch = place.known() || goal.need() > 0 ? 46 : 27;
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
                if (hover(mouseX, mouseY, x, top, w, y - top)) tip = dnaTip();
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
            int ay = y;
            mark(ay + 16);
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
                    y = mark(y + 11);
                }
            }
        }
        mark(y);
    }

    /** A heading at any x on the spread; returns the y under it. */
    private int section(GuiGraphics g, int x, int w, String title, String right, int y) {
        if (y > pageTop()) y += 4;
        T.heading(g, font, Tidepool.fitTitle(font, title, w - (right.isEmpty() ? 0 : font.width(right) + 8)), x, y, w - (right.isEmpty() ? 0 : font.width(right) + 6));
        if (!right.isEmpty()) Tidepool.right(g, font, right, x + w, y + 2, T.muted(), false);
        return mark(y + 14);
    }

    private int roadStep(GuiGraphics g, JournalPages.RoadStep step, int x, int y, int w) {
        if (step.done()) tick(g, x, y, GOOD_INK);
        else Tidepool.gem(g, "sand", x + 1, y + 1);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.road." + step.key(), step.need()), w - 40), x + 11, y, step.done() ? T.muted() : T.text(), false);
        Tidepool.right(g, font, step.have() + "/" + step.need(), x + w, y, step.done() ? GOOD_INK : T.muted(), false);
        return mark(y + 11);
    }

    /** The Tribe's road to a town: each rival tribe as a chip with its standing and route, then the members bar. */
    private int drawTribeRoad(GuiGraphics g, JournalPages.StageRoad road, int x, int y, int w) {
        y = section(g, x, w, Tidepool.tr("journal.road.town"), "", y);
        var rivals = road.steps().get(0);
        y = roadStep(g, rivals, x, y, w);
        int cols = 2, cw = (w - (cols - 1) * 3) / cols, i = 0;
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
        return mark(y + 9);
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
        return mark(y + (names == null ? 12 : 20));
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
        return mark(y + 13);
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
     * The DNA ledger: DNA to spend, DNA earned in all, the level track and what the next level gives, then what it buys; then
     * where it came from, biggest first, the sources not tried yet, and the species firsts left. It answers how much do I have,
     * what should I buy, where do I get more.
     */
    private void drawLedger(GuiGraphics g, int x, int y, int w) {
        JournalPages.Ledger l = snap.ledger();
        JournalPages.StageProgress p = snap.progress();
        int bottom = pageBottom();
        y = section(g, x, w, Tidepool.tr("journal.ledger.title"), "", y);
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
        y = drawClipped(g, Tidepool.tr("journal.ledger.level_note"), x, y, w, T.muted(), bottom);

        // Where it came from.
        int ry = y + 5, rx = x, rw = w;
        int total = 0;
        for (var r : snap.dna()) total += r.dna();
        ry = section(g, rx, rw, Tidepool.tr("journal.ledger.from_title"), Tidepool.number(total), ry);
        var untried = JournalPages.untried(snap.dna());
        var firsts = JournalPages.firstsLeft(snap.species());
        if (snap.dna().isEmpty()) {
            g.drawString(font, Tidepool.tr("journal.progress.no_dna"), rx, ry, T.muted(), false);
            ry += 12;
        }
        for (var r : snap.dna()) {
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.dna." + r.source().id()), rw - 70), rx, ry, T.text(), false);
            String amount = Tidepool.number(r.dna());
            Tidepool.right(g, font, amount, rx + rw, ry, T.dna(), false);
            Tidepool.right(g, font, Math.round(r.share() * 100) + "%", rx + rw - font.width(amount) - 8, ry, T.muted(), false);
            T.bar(g, rx, ry + 10, rw, r.dna() / (double) Math.max(1, snap.dna().get(0).dna()), T.dna());
            ry += 17;
        }
        if (!untried.isEmpty()) {
            ry = section(g, rx, rw, Tidepool.tr("journal.ledger.untried"), "", ry + 1);
            for (var s : untried) {
                Tidepool.gem(g, "sand", rx + 1, ry + 1);
                String name = Tidepool.tr("journal.dna." + s.id()) + ": ";
                g.drawString(font, name, rx + 10, ry, T.text(), false);
                g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.ledger.how." + s.id()), rw - 10 - font.width(name)), rx + 10 + font.width(name), ry, T.muted(), false);
                ry += 10;
            }
            ry += 2;
        }
        if (firsts.count() > 0) {
            T.cardSelected(g, rx, ry, rw, 15);
            mark(ry + 17);
            String species = Tidepool.tr("journal.link.species");
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("journal.ledger.firsts", firsts.count(), Tidepool.number(firsts.dna())), rw - font.width(species) - 12),
                    rx + 4, ry + 4, T.cardText(), false);
            link(g, species, rx + rw - 4, ry + 4, true, () -> select(Tab.SPECIES, 0));
        }
        mark(ry);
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

    /** "Lives in: Sea (warm ocean)", or by its biome alone for one whose place isn't known. */
    private static String livesIn(JournalPages.CatalogueEntry e) {
        return JournalPages.parseHabit(e.habit()).map(h -> Tidepool.tr("journal.species.home_at", Tidepool.tr("dwelling." + h[4]), e.biome()))
                .orElseGet(() -> Tidepool.tr("journal.species.home", e.biome()));
    }

    /** "Uncommon · dusk and night · herds of 2 to 3", from a catalogue entry's packed habit; empty if none. */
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
