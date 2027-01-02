package dev.primordia.neoforge.client;

import dev.primordia.core.diorama.Daylight;
import dev.primordia.core.diorama.Setting;
import dev.primordia.core.progress.StageBadges;
import dev.primordia.core.voyage.Badges;
import dev.primordia.core.crown.Crown;
import dev.primordia.core.journal.JournalGuide;
import dev.primordia.core.journal.JournalPages;
import dev.primordia.core.journal.LifeStats;
import dev.primordia.core.journal.RulersPage;
import dev.primordia.core.social.Reputation;
import dev.primordia.core.lineage.YourPast;
import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.client.editor.EditorStage;
import dev.primordia.neoforge.client.ui.FaceStills;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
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
 * what stands in the picture. What matters most is written at the top left with its bar, the one thing to do hangs at the top
 * right, and the rest stands down the two sides in small groups ({@link JournalGroup}) that open in place. Typing anywhere
 * searches every page.
 *
 * <p>Opened by the Creature Journal item or the J key; the server sends the pages ({@link JournalPages.Snapshot}) each time.
 */
public class JournalScreen extends Screen implements Slides, Busy {
    public enum Tab {
        YOU("you"), HOME("home"), PACK("pack"), SPECIES("species"), PARTS("parts"), GUIDE("guide"), LINEAGE("lineage"), PLANETS("planets"), RELICS("relics"),
        CATALOGUE("catalogue"), BADGES("badges"), DEEDS("deeds"), NEWS("news"), CROWN("crown"), RULERS("rulers"), SEARCH("search");

        final String key;

        Tab(String key) { this.key = key; }
    }

    /** The one row of words, each with the kinds of things on its shelf. */
    enum Word {
        YOU(Tab.YOU, Tab.CROWN, Tab.PACK), SPECIES(Tab.SPECIES), PARTS(Tab.PARTS), GUIDE(Tab.GUIDE), STORY(Tab.LINEAGE, Tab.NEWS, Tab.BADGES, Tab.CATALOGUE), HOME(Tab.HOME), RULERS(Tab.RULERS),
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
        if (ClientJournal.rulers().isEmpty()) out.remove(Tab.RULERS); // shown once your town has met a rival city
        if (ClientJournal.crown().isEmpty()) out.remove(Tab.CROWN); // shown from your first apex
        if (ShipClient.planets().isEmpty()) out.remove(Tab.PLANETS); // shown from your first landing
        if (ShipClient.relics().isEmpty()) out.remove(Tab.RELICS); // shown from your first relic
        if (ShipClient.deeds().early().isEmpty()) out.remove(Tab.BADGES); // shown from the first thing a badge counts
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

    private JournalPages.Snapshot snap;
    private Tab tab = lastTab;
    private int selected;
    /** What was shown before searching, to go back to. */
    private Tab before = Tab.YOU;
    /** The first tile on the shelf, and the first row in the Guide's list. */
    private int shelfAt, listAt;
    private int listFit = 1;
    /** How far the creature has been turned by dragging. */
    private float turned;
    private boolean turning;

    private final JournalScene scene = new JournalScene();
    private final dev.primordia.neoforge.client.ui.Pictures faces = new dev.primordia.neoforge.client.ui.Pictures();
    private final dev.primordia.neoforge.client.editor.PartThumbs partPictures = new dev.primordia.neoforge.client.editor.PartThumbs();

    // ---- inks ---------------------------------------------------------------------------------------------------

    /** The skin of what is said beside the mouse, the same in every stage. */
    private static final Theme T = Theme.CIV;
    /** The raid colour of the HUD's ember rim. */
    private static final int EMBER_INK = 0xFFD8402A;
    /** What is written over the picture. */
    static final int BRIGHT = 0xFFFFFAEA, CREAM = 0xFFF4EAD0, DIM = 0xFFD9C9A4, FAINT = 0xFFB9A888, GOLD = 0xFFF0D08C, OUTLINE = 0xFF140D0B, GOOD = 0xFF9BE39A, BAD = 0xFFFF9A7A;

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

    /** Asks for the journal and opens it on the News page. */
    static void requestNews() { request(Tab.NEWS); }

    /** The next opening's world, set by {@link #requestWorld}. Cleared once used. */
    private static String pendingWorld;

    /** Asks the server for the journal and opens it on a planet's page, or on Home's for {@link dev.primordia.core.voyage.ship.FindShelf#HOME}. */
    static void requestWorld(String id) {
        boolean home = id.equals(dev.primordia.core.voyage.ship.FindShelf.HOME);
        pendingWorld = home ? null : id;
        request(home ? Tab.HOME : Tab.PLANETS);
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
            int row = t == Tab.PACK ? s.packItems().size() - 1 : 0;
            if (t == Tab.PLANETS && pendingWorld != null) { // someone else's ship may show a world you never saw
                var all = ShipClient.planets().planets();
                for (int i = 0; i < all.size(); i++) if (all.get(i).id().equals(pendingWorld)) row = i;
                pendingWorld = null;
            }
            if (s.tabs().contains(t)) s.select(t, row);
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
        JournalRulers.forget();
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

    /** How long what is on the paper was when last drawn: a short page is on a short paper. */
    private int written = 9999;

    /** The lowest thing written on the paper so far this frame. */
    private int low;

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
        if (noteHere != null) {
            if (noteKey == null) {
                openGroup("note");
                startNote(noteHere);
            }
        } else search("");
        return true;
    }

    /** Whether letters are wanted now: the search, or a note. For a phone's keyboard. */
    boolean typing() {
        return noteKey != null || tab == Tab.SEARCH;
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
            if (reads(items.get(Math.min(selected, items.size() - 1))) && turnPage(1)) return true;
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

    // ---- links -------------------------------------------------------------------------------------------------

    /** Something to press, with or without the click of a button: collected each frame. */
    private record Link(Tidepool.Rect r, Runnable go, boolean sound) {
        Link(Tidepool.Rect r, Runnable go) { this(r, go, true); }
    }

    private final List<Link> links = new ArrayList<>();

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
                if (open.contains(Tab.CROWN)) out.add(new Tile(Tab.CROWN, 0, 0, Tidepool.tr("journal.crown.title"), sign("icon_crown")));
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
                out.add(new Tile(Tab.LINEAGE, PAST_ROW, 0, Tidepool.tr("journal.past.title"), sign(pastIcon())));
                out.add(new Tile(Tab.LINEAGE, CHRONICLE_ROW, 1, Tidepool.tr("journal.chronicle.title"), sign("icon_level"), false, -1, isNew(dev.primordia.core.journal.JournalExtras.CHRONICLE)));
                var bodies = snap.bodies();
                for (int i = 0; i < bodies.size(); i++) {
                    var b = bodies.get(bodies.size() - 1 - i).body();
                    out.add(new Tile(Tab.LINEAGE, CHRONICLE_ROW + 1 + i, 2, b.name(), creature(b, false)));
                }
                if (bodies.isEmpty()) out.add(new Tile(Tab.LINEAGE, CHRONICLE_ROW + 1, 2, Tidepool.tr("journal.bodies.title"), sign("icon_parts")));
                out.add(new Tile(Tab.LINEAGE, recordsRow(), 3, Tidepool.tr("journal.records.title"), sign("icon_attack")));
                out.add(new Tile(Tab.NEWS, 0, 4, Tidepool.tr("journal.news.list"), sign("nest_call"), false, -1, hasNews(Tab.NEWS)));
                if (open.contains(Tab.BADGES)) for (int i = 0; i < rowsIn(Tab.BADGES); i++) {
                    var o = StageBadges.ALL.get(i);
                    out.add(new Tile(Tab.BADGES, i, 5 + Stage.order(o.stage()), Tidepool.tr("badge." + o.badge().id()), sign("icon_crown"), o.badge().tier(ShipClient.deeds().early().get(i)) == 0, -1, false));
                }
                var cards = JournalCatalogue.shown();
                if (cards.isEmpty()) out.add(new Tile(Tab.CATALOGUE, 0, 20, Tidepool.tr("journal.catalogue.title"), sign("icon_role_builder")));
                for (int i = 0; i < cards.size(); i++) {
                    var c = cards.get(i);
                    out.add(new Tile(Tab.CATALOGUE, i, 20, JournalCatalogue.name(c), sign(JournalCatalogue.sign(c.kind()))));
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
            case RULERS -> {
                var all = ClientJournal.rulers().shelf();
                int group = 0;
                for (int i = 0; i < all.size(); i++) {
                    if (all.get(i) instanceof RulersPage.Realm r) out.add(new Tile(Tab.RULERS, i, ++group, r.name(), (g, x, y) -> JournalRulers.banner(g, x + TILE / 2, y + TILE / 2, 14, r.colour())));
                    else if (all.get(i) instanceof RulersPage.Leader l) {
                        if (l.realm().isEmpty() && i > 0 && all.get(i - 1) instanceof RulersPage.Leader b && !b.realm().isEmpty()) group++;
                        out.add(new Tile(Tab.RULERS, i, group, leaderTitle(l), l.body().map(b -> creature(b, false)).orElse(sign(l.ruler() ? "icon_crown" : "icon_banner"))));
                    }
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
            case YOU, NEWS, CROWN -> 1;
            case GUIDE -> guideItems().size();
            case SPECIES -> shownSpecies().size();
            case PARTS -> parts().size();
            case HOME -> 1 + ClientJournal.home().rivals().size();
            case RULERS -> ClientJournal.rulers().realms().size() + ClientJournal.rulers().leaders().size();
            case LINEAGE -> recordsRow() + 1;
            case PACK -> packItems().size();
            case CATALOGUE -> Math.max(1, JournalCatalogue.shown().size());
            case SEARCH -> found().size();
            case RELICS -> dev.primordia.core.voyage.Relics.Set.values().length;
            case PLANETS -> ShipClient.planets().planets().size();
            case BADGES -> Math.min(ShipClient.deeds().early().size(), StageBadges.ALL.size());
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
            showRows(rowOf(selected), rowOf(selected));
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
        if (t != tab) opened = null;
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
        rolled[0] = rolled[1] = 0;
        paragraph = 0;
        turned = 0;
        clampSelection();
        if (tab != Tab.SEARCH) lastRow[tab.ordinal()] = selected;
        // A lesson counts as read once chosen.
        if (tab == Tab.GUIDE && selected < guideItems().size()) {
            seenLessons.add(guideItems().get(selected).page());
            looked(dev.primordia.core.civ.CivTopics.key(guideItems().get(selected).page()));
            unfolded = JournalGuide.groupOf(guideItems().get(selected).page());
        }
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
    public void busy(Places to) {
        for (Link l : links) to.gui(l.r());
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        // A click anywhere keeps the note being typed (a click on the note itself starts typing again).
        if (noteKey != null) endNote(true);
        if (button != 0) return super.mouseClicked(mx, my, button);
        for (Link l : List.copyOf(links)) {
            if (Touch.sliding() || !l.r().contains(mx, my)) continue;
            if (l.sound()) Tidepool.click();
            l.go().run();
            return true;
        }
        if (tab != Tab.SEARCH && my < wordsY() - 4) turning = true;
        return true;
    }

    @Override
    public dev.primordia.core.phone.Finger.Slide slide(double x, double y, double dx, double dy) {
        boolean list = tab == Tab.SEARCH || y >= wordsY() - 4 || tab == Tab.GUIDE && x < LIST_W + 12
                || tab != Tab.GUIDE && (rollBox[0] != null && rollBox[0].contains(x, y) || rollBox[1] != null && rollBox[1].contains(x, y));
        return list ? dev.primordia.core.phone.Finger.Slide.WHEEL : dev.primordia.core.phone.Finger.Slide.DRAG;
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
        } else if (tab != Tab.GUIDE && (rollBox[0] != null && rollBox[0].contains(mx, my) && roll(0, by * 24) || rollBox[1] != null && rollBox[1].contains(mx, my) && roll(1, by * 24))) {
            return true;
        } else if (tab == Tab.GUIDE && mx < LIST_W + 12 && my < wordsY() - 6) {
            int n = guideRows().size();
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
            } else stepGroup(down ? 1 : -1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_TAB) {
            var all = words();
            choose(all.get(Math.floorMod(all.indexOf(word()) + ((mods & 1) != 0 ? -1 : 1), all.size())));
            return true;
        }
        if (key == GLFW.GLFW_KEY_PAGE_DOWN || key == GLFW.GLFW_KEY_PAGE_UP) { // controllers: the other stick, see the Controlify bridge
            int by = key == GLFW.GLFW_KEY_PAGE_DOWN ? 1 : -1;
            if (tab == Tab.GUIDE) turnPage(by);
            else if (!(roll(0, by * 60) | roll(1, by * 60)) && by > 0 && opened == null) stepGroup(1);
            return true;
        }
        if (PlayerFormClient.JOURNAL.matches(key, scan)) { onClose(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    // ---- what is chosen, in a few words -------------------------------------------------------------------------

    /** The one thing to do with what is chosen, on the plaque at the top right. */
    private record Act(String text, Runnable go) {}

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
            case NEWS -> headNews(h);
            case CATALOGUE -> headBuilt(h);
            case HOME -> headHome(h);
            case RULERS -> headRulers(h);
            case PLANETS -> headPlanet(h);
            case RELICS -> headRelics(h);
            case BADGES -> headBadge(h);
            case DEEDS -> headDeeds(h);
            case CROWN -> headCrown(h);
            case GUIDE, SEARCH -> { }
        }
        return h;
    }

    private void headYou(Head h, dev.primordia.core.genome.Genome self) {
        if (self == null) {
            h.name = Tidepool.tr("journal.word.you");
            h.then(Tidepool.tr("journal.you.unhatched")); // says nothing of what a Nest does to them, and links to no lesson that would
            return;
        }
        JournalPages.YouCard card = snap.you();
        h.name = card.isEmpty() ? self.name() : card.name();
        String diet = Tidepool.tr("diet." + dev.primordia.core.progress.Diet.of(self, dev.primordia.neoforge.data.PartDataLoader.INSTANCE).id());
        h.sub = switch (card.sub()) {
            case "" -> stageTitle(snap.stage()) + ", " + diet;
            case "spawnling" -> Tidepool.tr("journal.you.spawnling");
            case "chief" -> Tidepool.tr("journal.you.chief", self.name());
            default -> card.sub();
        } + ", " + Tidepool.tr("journal.you.generation", self.generation()).toLowerCase(java.util.Locale.ROOT);

        // The goal, how far along it is, where to go for it, and the last hurdle of this stage.
        if (card.alarm()) h.then(card.today()).icon("attack").all(BAD);
        var goals = ClientState.hud.goals();
        if (goals.isEmpty()) h.then(Tidepool.tr("journal.goal.none"));
        else h.big(goals.get(0).text(), goals.get(0).have(), goals.get(0).need());
        if (snap.goal().known()) h.then(placeLine(snap.goal())).pic(needle(snap.goal()));
        var road = snap.road();
        if (road.ready()) h.then(Tidepool.tr("journal.road.ready." + road.next())).pic(done(true)).colour(GOOD);
        else for (int i = road.steps().size() - 1; i >= 0; i--) {
            var step = road.steps().get(i);
            if (step.done()) continue;
            h.then(Tidepool.tr("journal.road." + step.key(), step.need())).value(step.have() + "/" + step.need(), DIM);
            break;
        }
        if (!snap.goal().lesson().isEmpty()) h.act = new Act(Tidepool.tr("journal.goal.how"), () -> showLesson(snap.goal().lesson()));

        groupToday(h, card);
        groupRoad(h, road);
        groupDna(h);
        groupBody(h, card, self);
        if (MoneyClient.used()) h.right("purse", Tidepool.tr("journal.you.purse", Tidepool.money(MoneyClient.balance()))).word(Tidepool.tr("journal.you.purse_word")).go(() -> MoneyScreen.ask(this));
    }

    /** Today: the Tide Pool's lean, a creature's instincts, the tribe's food days. */
    private void groupToday(Head h, JournalPages.YouCard card) {
        if (!card.isEmpty()) {
            if (!card.alarm()) h.left("today", Tidepool.tr(Stage.TIDE_POOL.equals(snap.stage()) ? "journal.you.first_body" : "journal.today.title")).words(card.today());
            return;
        }
        var today = ClientState.hud.today();
        int done = (int) today.stream().filter(i -> i.have() >= i.need()).count();
        var q = h.left("today", Tidepool.tr("journal.today.title")).value(today.isEmpty() ? "" : Tidepool.tr("journal.today.done", done, today.size()));
        for (int i = 0; i < today.size(); i++) {
            var inst = today.get(i);
            boolean ok = inst.have() >= inst.need();
            int need = Math.max(1, inst.need()), index = i;
            var l = q.line(inst.text()).value(Math.min(inst.have(), need) + "/" + need, DIM).full(ok ? 1 : inst.have() / (double) need, ok ? BAR_DONE : BAR_ON).colour(ok ? FAINT : CREAM);
            if (ok) l.tip(inst.text(), Tidepool.tr("journal.species.study.done"));
            else l.tip(inst.text(), Tidepool.tr("journal.count", inst.have(), need), Tidepool.tr("journal.today.swap")) // the daily swap; the server says if today's is used
                    .go(() -> net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.network.RerollInstinctPayload(index)));
        }
    }

    /** The whole road out of this stage: its steps, your level, and the rivals on the way. */
    private void groupRoad(Head h, JournalPages.StageRoad road) {
        if (road.isEmpty()) return;
        var q = h.left("road", Tidepool.tr("journal.road.title", stageTitle(road.next()))).word(Tidepool.tr("journal.road.word")).brief(0);
        for (var step : road.steps())
            q.line(Tidepool.tr("journal.road." + step.key(), step.need())).pic(done(step.done())).value(step.have() + "/" + step.need(), step.done() ? GOOD : DIM).colour(step.done() ? FAINT : CREAM);
        if (road.ready()) q.words(Tidepool.tr("journal.road.ready." + road.next())).colour(GOOD);
        if (Stage.CREATURE.equals(road.stage())) {
            var p = snap.progress();
            q.heading(p.atTop() ? Tidepool.tr("journal.progress.level", p.level(), p.maxLevel()) : Tidepool.tr("journal.progress.next", Tidepool.number(p.nextLevelDna() - p.lifetimeDna()), p.level() + 1));
            for (int i = 1; i <= p.maxLevel(); i++) {
                boolean got = i <= p.level();
                double full = got ? 1 : i == p.level() + 1 ? p.progress() : 0;
                int more = dev.primordia.core.progress.DnaRewards.packSlots(i) - (i == 1 ? 0 : dev.primordia.core.progress.DnaRewards.packSlots(i - 1));
                q.line(i > 1 && more > 0 ? Tidepool.tr("journal.ledger.next_slot", i) : Tidepool.tr("journal.records.level") + " " + i).full(full, got ? BAR_DONE : BAR_ON).colour(got ? FAINT : CREAM);
            }
        }
        if (road.rivals().isEmpty()) return;
        q.heading(Tidepool.tr(Stage.CIVILIZATION.equals(road.stage()) ? "journal.road.cities" : "journal.road.tribes"));
        for (var r : road.rivals()) rival(q, r);
    }

    private void rival(JournalGroup q, JournalPages.Rival r) {
        String state = r.won() ? "won" : r.state();
        var held = dev.primordia.core.civ.rival.HeldKind.byId(r.state());
        String text = r.won() && held.isPresent() ? held.get().displayName : r.won() ? Tidepool.tr("journal.road.rival.won")
                : r.need() > 0 && !r.route().isEmpty() ? Tidepool.tr("journal.road.rival.route." + r.route(), r.have(), r.need())
                : List.of("friendly", "wary", "hostile").contains(state) ? Tidepool.tr("journal.road.rival." + state) : "";
        var l = q.line(r.name()).pic(done(r.won())).value(text, switch (state) { case "won", "friendly" -> GOOD; case "wary" -> GOLD; case "hostile" -> BAD; default -> DIM; });
        if (!r.won() && r.need() > 0) {
            l.full(r.have() / (double) r.need(), BAR_ON);
            if (!text.isEmpty()) l.tip(r.name(), text);
        }
        if (!tabs().contains(Tab.HOME)) return;
        var rivals = ClientJournal.home().rivals();
        for (int i = 0; i < rivals.size(); i++) {
            int row = i + 1;
            if (rivals.get(i).name().equals(r.name())) l.go(() -> select(Tab.HOME, row));
        }
    }

    /** What DNA buys now; opened, where it came from, what hasn't been tried yet and the firsts still to be had. */
    private void groupDna(Head h) {
        JournalPages.Ledger l = snap.ledger();
        var q = h.right("dna", Tidepool.tr("journal.you.dna", Tidepool.number(l.spendable()))).word(Tidepool.tr("journal.ledger.title")).brief(4);
        for (var b : l.affordable()) q.line("dna", partName(b.what()), String.valueOf(b.cost())).valueColour = GOOD;
        for (int i = 0; i < l.affordable().size(); i++) {
            String id = l.affordable().get(i).what();
            q.lines.get(i).go(() -> showPart(id));
        }
        if (l.affordable().isEmpty()) {
            if (l.cheapest() > 0) q.line("lock", Tidepool.tr("journal.ledger.new_parts"), Tidepool.tr("journal.ledger.from", l.cheapest())).all(FAINT);
            else q.words(Tidepool.tr("journal.ledger.no_parts"));
        }
        if (l.next() != null) {
            var b = l.next();
            boolean can = b.open() && b.cost() <= l.spendable();
            q.line(b.open() ? "dna" : "lock", Tidepool.tr("journal.ledger.buy." + b.what()), String.valueOf(b.cost())).all(can ? GOOD : b.open() ? CREAM : FAINT);
        }
        q.words(Tidepool.tr("journal.ledger.level_note")).colour(DIM);
        q.heading(Tidepool.tr("journal.ledger.from_title"));
        if (snap.dna().isEmpty()) q.words(Tidepool.tr("journal.progress.no_dna")).colour(DIM);
        for (var r : snap.dna()) q.line(Tidepool.tr("journal.dna." + r.source().id())).value(Math.round(r.share() * 100) + "%").full(r.share(), BAR_ON).tip(Tidepool.tr("journal.dna." + r.source().id()), "+" + Tidepool.number(r.dna()) + " DNA");
        q.words(Tidepool.tr("journal.ledger.earned", Tidepool.number(snap.progress().lifetimeDna()))).colour(DIM);
        var firsts = JournalPages.firstsLeft(snap.species());
        if (firsts.count() > 0) q.words(Tidepool.tr("journal.ledger.firsts", firsts.count(), Tidepool.number(firsts.dna()))).go(() -> select(Tab.SPECIES, 0));
        var untried = JournalPages.untried(snap.dna());
        if (untried.isEmpty()) return;
        q.heading(Tidepool.tr("journal.ledger.untried"));
        for (var s : untried) q.words(Tidepool.tr("journal.dna." + s.id()) + ": " + Tidepool.tr("journal.ledger.how." + s.id()));
    }

    /** Your numbers, and all that can be opened about them. */
    private void groupBody(Head h, JournalPages.YouCard card, dev.primordia.core.genome.Genome self) {
        var profile = dev.primordia.core.part.StatCalculator.profile(self, dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
        String stage = snap.stage();
        var q = h.right("body", card.isEmpty() ? Tidepool.tr("journal.you.body") : h.name).word(Tidepool.tr(card.isEmpty() ? "journal.you.body" : "journal.you.numbers")).brief(3);
        if (!card.chips().isEmpty()) {
            q.pairs(card.chips().stream().map(c -> stat(c.icon(), Tidepool.tr("journal.chip." + c.label()), c.value())).toList());
            if (!Stage.TIDE_POOL.equals(stage)) q.heading(Tidepool.tr("journal.you.body"));
        }
        if (card.chips().isEmpty() || !Stage.TIDE_POOL.equals(stage)) q.pairs(statLines(profile.stats()));
        if (Stage.TIDE_POOL.equals(stage)) q.words(Tidepool.tr("journal.you.swim_editor")) // the server checks the mate and the water
                .go(() -> net.neoforged.neoforge.network.PacketDistributor.sendToServer(dev.primordia.neoforge.network.OpenSwimEditorPayload.INSTANCE));
        else q.words(Tidepool.tr("journal.you.status")).go(() -> Minecraft.getInstance().setScreen(new StatusScreen()));
        if (Stage.TRIBE.equals(stage)) q.words(Tidepool.tr("journal.you.totem")).colour(DIM);
        if (Stage.CIVILIZATION.equals(stage)) q.words(Tidepool.tr("journal.you.town_hall")).colour(DIM);
        if (!profile.abilities().isEmpty()) {
            q.heading(Tidepool.tr("journal.pack.can_do"));
            abilities(q, profile.abilities(), true);
        }
        q.heading(Tidepool.tr("journal.you.wearing"));
        for (String id : wornIds().stream().sorted(Comparator.comparing(JournalScreen::partName)).toList()) q.words(partName(id)).go(() -> showPart(id));
    }

    // ---- your pack, your Nests and your team ----------------------------------------------------------------------------

    private void headPack(Head h) {
        var items = packItems();
        if (selected >= items.size()) return;
        PackItem it = items.get(selected);
        if (it.companion() != null) {
            headCompanion(h, it.companion());
            return;
        }
        h.name = it.heading();
        if (it.nest() != null) {
            headNest(h, it.nest());
            // Whoever lives there stands for it.
            h.body = selected + 1 < items.size() && items.get(selected + 1).companion() != null ? items.get(selected + 1).companion().body().orElse(null) : null;
        } else if (TEAM_ROW.equals(it.dimension())) headTeam(h);
        else if (it.dimension().isEmpty()) {
            int in = (int) snap.companions().stream().filter(JournalPages.CompanionRow::inPack).count();
            h.sub = Tidepool.tr("journal.pack.footer", snap.companions().size(), snap.progress().packSlots());
            h.big(Tidepool.tr("journal.pack.room"), in, snap.progress().packSlots());
            var q = h.left("who", Tidepool.tr("journal.pack.team_list")).brief(5);
            for (int i = 0; i < items.size(); i++) if (items.get(i).companion() != null) q.lines.add(companionLine(items.get(i).companion(), i));
            h.left("how", Tidepool.tr("journal.pack.how")).words(Tidepool.tr(snap.companions().isEmpty() ? "journal.pack.empty" : "journal.pack.with_you_text"));
        } else h.then(Tidepool.tr("journal.pack.left_text", dimensionName(it.dimension())));
    }

    /** A companion's name, how it is, and the way to it. */
    private JournalGroup.Line companionLine(JournalPages.CompanionRow c, int row) {
        var l = new JournalGroup.Line(c.name()).go(() -> select(Tab.PACK, row));
        c.body().ifPresent(b -> l.pic(face(b, false)));
        if (c.downed()) l.value(Tidepool.tr("journal.pack.downed")).all(BAD);
        else if (c.loaded() && c.maxHealth() > 0) l.full(c.health() / c.maxHealth(), c.health() < c.maxHealth() / 3 ? BAR_BAD : BAR_DONE);
        else l.value(Tidepool.tr("journal.pack.order." + c.order()), DIM);
        return l;
    }

    private void headNest(Head h, JournalPages.NestRow n) {
        h.sub = dimensionName(n.dimension());
        h.big(Tidepool.tr("journal.nests.living"), n.residents().size(), n.residentCapacity());
        h.then(whereFromHere(n)).icon("compass_find");
        var who = h.left("who", Tidepool.tr("journal.nests.who")).brief(5);
        var items = packItems();
        for (String name : n.residents()) {
            var l = who.line(name).icon("heart_social");
            for (int i = 0; i < items.size(); i++) if (items.get(i).companion() != null && items.get(i).companion().name().equals(name)) {
                int row = i;
                l.go(() -> select(Tab.PACK, row));
            }
        }
        var q = h.right("nest", Tidepool.tr("journal.nests.about"));
        q.line("level", Tidepool.tr("journal.nests.level"), String.valueOf(n.level()));
        q.line("speed", Tidepool.tr("journal.nests.roams"), String.valueOf(n.radius()));
        if (n.foodCapacity() > 0) q.line("food", Tidepool.tr("journal.nests.food"), n.food() + "/" + n.foodCapacity());
        q.line("compass_goal", Tidepool.tr("journal.nests.at"), n.x() + ", " + n.y() + ", " + n.z());
        h.right("home", Tidepool.tr("journal.nests.what")).brief(1).words(Tidepool.tr(n.home() ? "journal.nests.home_note" : "journal.nests.note"));
    }

    /** Your team: its members with level and state, and a way to leave. */
    private void headTeam(Head h) {
        askTeam();
        var info = TeamScreen.last;
        h.sub = info.inTeam() ? info.name() : Tidepool.tr("team.title_none");
        if (!info.inTeam()) {
            var q = h.left("how", Tidepool.tr("journal.pack.how")).brief(3);
            for (String line : Tidepool.tr(info.scoreboard() ? "team.help_scoreboard" : "team.help").split("\n")) q.words(line);
            return;
        }
        h.big(Tidepool.tr("journal.pack.members"), info.members().size(), info.maxSize());
        var q = h.left("who", Tidepool.tr("journal.pack.together")).brief(6);
        for (var m : info.members()) {
            String tag = (m.leader() ? " " + Tidepool.tr("team.leader_tag") : "") + (m.self() ? " " + Tidepool.tr("team.you") : "");
            q.line(m.downed() ? "downed" : "heart_social", m.name() + tag, Tidepool.tr("level_short", m.level())).colour(m.downed() ? BAD : CREAM).tip(m.name() + tag, m.state());
        }
        h.act = new Act(Tidepool.tr("team.open_menu"), () -> minecraft.setScreen(new TeamScreen())); // it says what leaving costs before it is done
    }

    private void headCompanion(Head h, JournalPages.CompanionRow c) {
        h.body = c.body().orElse(null);
        h.name = c.name();
        h.sub = (h.body == null ? "" : h.body.name() + ", ") + Tidepool.tr("journal.pack.order." + c.order()).toLowerCase(java.util.Locale.ROOT);
        var tier = c.tier();
        h.big(Tidepool.tr("journal.pack.tier." + tier.id()), c.bond(), dev.primordia.core.companion.Bond.MAX);
        if (c.downed()) h.then(Tidepool.tr("journal.pack.downed")).icon("downed").colour(BAD);
        if (c.want().isEmpty()) h.then(Tidepool.tr("journal.pack.no_want")).colour(DIM);
        else {
            var l = h.then(Tidepool.tr("journal.pack.want_short." + c.want(), c.favourite().isEmpty() ? "" : itemName(c.favourite()))).colour(GOLD);
            if (c.want().equals("favourite") && !c.favourite().isEmpty()) l.pic(item(c.favourite()));
            else l.icon("heart_social");
            if (c.wantSecs() > 0) l.value(Tidepool.tr("journal.pack.want_left_short", (c.wantSecs() + 59) / 60), DIM);
            h.then(Tidepool.tr("journal.pack.want_how." + c.want())).value(Tidepool.tr("journal.pack.want_reward", dev.primordia.core.companion.Bond.WANT_GAIN), GOOD);
        }

        var now = h.left("now", Tidepool.tr("journal.pack.now")).brief(4);
        if (!c.downed() && c.loaded() && c.maxHealth() > 0)
            now.line("health", Tidepool.tr("stat.health"), Math.round(c.health()) + "/" + Math.round(c.maxHealth())).full(c.health() / c.maxHealth(), c.health() < c.maxHealth() / 3 ? BAR_BAD : BAR_DONE)
                    .tip(Tidepool.tr("stat.health") + " " + Math.round(c.health()) + "/" + Math.round(c.maxHealth()));
        else if (!c.downed()) now.words(Tidepool.tr("journal.pack.far")).colour(DIM);
        now.line(switch (c.order()) { case "follow", "hunt", "stay" -> "order_" + c.order(); default -> "food"; }, Tidepool.tr("journal.pack.order." + c.order()), "");
        now.line(roleIcon(c.job()), Tidepool.tr("journal.pack.job." + (c.job().isEmpty() ? "idle" : c.job())), "").colour(roleIcon(c.job()).equals("role_idle") ? DIM : CREAM);
        now.words(whereFromHere(c.dimension(), c.x(), c.z())).icon("compass_find");

        var bond = h.left("bond", Tidepool.tr("journal.pack.bond_gives")).word(Tidepool.tr("journal.pack.bond")).brief(1);
        int hold = (int) Math.round(dev.primordia.core.companion.Bond.HOLD_ON_CHANCE[tier.ordinal()] * 100);
        bond.words(hold > 0 ? Tidepool.tr("journal.pack.gives_hold", hold) : Tidepool.tr("journal.pack.gives"));
        if (tier != dev.primordia.core.companion.Bond.Tier.WARY) bond.words(Tidepool.tr("journal.pack.in_fight", dev.primordia.core.companion.BondPerks.describe(tier)));
        var tiers = dev.primordia.core.companion.Bond.Tier.values();
        for (var t : tiers) {
            boolean got = t.ordinal() <= tier.ordinal();
            bond.line(Tidepool.tr("journal.pack.tier." + t.id())).pic(done(got)).value(String.valueOf(t.from), got ? GOOD : DIM).colour(got ? FAINT : CREAM);
        }

        var body = h.body;
        if (body == null) return;
        var kind = kindOf(body);
        kind.ifPresent(e -> h.act = new Act(Tidepool.tr("journal.act.kind"), () -> showSpecies(e.id())));
        var profile = dev.primordia.core.part.StatCalculator.profile(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
        h.right("body", Tidepool.tr("journal.pack.body")).brief(3).pairs(statLines(profile.stats()));
        var can = h.right("can", Tidepool.tr("journal.pack.can_do")).brief(2);
        // Its signature move: set by its body, the one it opens with when you point the whistle.
        var sig = dev.primordia.core.companion.SignatureMoves.of(dev.primordia.core.companion.MoveRules.Body.of(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE));
        can.words(sig.displayName + ": " + sig.effect + ".").icon("attack").tip(Tidepool.tr("journal.pack.signature"), sig.displayName);
        if (profile.abilities().isEmpty()) can.words(Tidepool.tr("journal.pack.no_abilities")).colour(DIM);
        abilities(can, profile.abilities(), false);
        var likes = h.right("likes", Tidepool.tr("journal.species.likes")).brief(2);
        if (!c.favourite().isEmpty()) likes.line(itemName(c.favourite())).pic(item(c.favourite()));
        for (var d : taste(body).likes()) likes.line(d.displayName).icon("heart_social");
    }

    static dev.primordia.core.social.Taste taste(dev.primordia.core.genome.Genome body) {
        var parts = dev.primordia.neoforge.data.PartDataLoader.INSTANCE;
        return dev.primordia.core.social.Taste.generate(body.id().getMostSignificantBits() ^ body.id().getLeastSignificantBits(),
                dev.primordia.core.social.SocialRules.powers(body, parts), dev.primordia.core.progress.Diet.of(body, parts));
    }

    static String itemName(String id) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(id)).getDescription().getString();
    }

    // ---- a species ------------------------------------------------------------------------------------------------------

    private void headSpecies(Head h) {
        var entries = shownSpecies();
        h.body = null;
        if (entries.isEmpty()) {
            boolean filtered = speciesFilter != JournalPages.SpeciesFilter.ALL;
            h.name = Tidepool.tr(filtered ? "journal.species.filter." + speciesFilter.id : "journal.species.none_title");
            h.then(Tidepool.tr(filtered ? "journal.species.filter.none" : "journal.species.none"));
            return;
        }
        var e = entries.get(Math.min(selected, entries.size() - 1));
        h.body = e.known() == JournalPages.Known.UNKNOWN ? null : e.body().orElse(null);
        h.place = country(e.biome());
        var met = snap.met(e.id());
        h.dark = met.isEmpty();
        if (met.isEmpty()) {
            boolean unknown = e.known() == JournalPages.Known.UNKNOWN;
            h.name = Tidepool.tr(unknown ? "journal.species.unknown" : "journal.species.seen_title");
            h.sub = e.biome().isEmpty() ? "" : Tidepool.tr("journal.species.home", e.biome());
            h.then(unknown ? Tidepool.tr("journal.species.unknown_text", e.biome()) : Tidepool.tr("journal.species.go_closer"));
            if (h.body != null) {
                h.left("how", Tidepool.tr("journal.species.how")).words(Tidepool.tr(e.biome().isEmpty() ? "journal.species.seen_text_nowhere" : "journal.species.seen_text", e.biome()));
                goodAt(h, h.body);
            }
            return;
        }
        var s = met.get();
        looked(dev.primordia.core.journal.JournalExtras.speciesKey(s.id()));
        h.name = s.name();
        h.sub = e.biome().isEmpty() ? "" : livesIn(e);
        relation(h, s.bond().isEmpty() ? Tidepool.tr("journal.species.to_you", bandName(s.band())) : bondName(s.bond()), s.reputation());
        h.then(habitText(e.habit())).colour(DIM);
        // The Goal Scent and your page's needle lead to the nearest herd of this species.
        boolean tracking = snap.goal().tracking().equals(s.id());
        if (tracking && snap.goal().known()) h.then(placeLine(snap.goal())).pic(needle(snap.goal())).colour(GOLD);
        h.act = new Act(Tidepool.tr(tracking ? "journal.act.untrack" : "journal.act.track"), () -> net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                new dev.primordia.neoforge.network.TrackSpeciesPayload(tracking ? "" : s.id())));

        // Five firsts to study, each paying DNA once.
        int rungs = dev.primordia.core.progress.StudyLadder.RUNGS, studied = dev.primordia.core.progress.StudyLadder.count(s.study());
        var study = h.left("study", Tidepool.tr("journal.species.studied")).value(Tidepool.tr("journal.count", studied, rungs)).brief(rungs);
        for (var r : dev.primordia.core.progress.StudyLadder.Rung.values()) {
            boolean done = dev.primordia.core.progress.StudyLadder.has(s.study(), r);
            int dna = r == dev.primordia.core.progress.StudyLadder.Rung.BOND ? dev.primordia.core.progress.CreatureGoals.BOND_DNA : r.dna;
            study.line(Tidepool.tr("journal.species.study." + r.name().toLowerCase(java.util.Locale.ROOT))).full(done ? 1 : 0, BAR_DONE).colour(done ? FAINT : CREAM)
                    .value(done ? "" : Tidepool.tr("journal.species.study.dna", dna), DIM).tip(done ? Tidepool.tr("journal.species.study.done") : Tidepool.tr("journal.species.study.dna", dna));
        }
        if (studied < rungs) study.words(Tidepool.tr("journal.species.study.complete", dev.primordia.core.progress.StudyLadder.COMPLETE_DNA)).colour(DIM);
        var body = h.body;
        fieldNotes(h, s, body);
        if (body != null) outline(h, body, s.pieces());
        h.left.add(noteGroup(dev.primordia.core.journal.JournalExtras.speciesKey(s.id())));

        if (body != null) goodAt(h, body);
        between(h, s);
    }

    /** A job's mark. */
    private static String roleIcon(String job) {
        return "role_" + (job.isEmpty() ? "idle" : job);
    }

    /** What this species' body would be good at, and what it eats. */
    private void goodAt(Head h, dev.primordia.core.genome.Genome body) {
        var q = h.right("good", Tidepool.tr("work.good_at"));
        for (var r : dev.primordia.neoforge.client.ui.WorkPips.best(body)) q.line(roleIcon(r.role()), dev.primordia.neoforge.client.ui.WorkPips.name(r.role()), "").tip(Tidepool.tr("work.tip"))
                .full(r.pips() / (double) dev.primordia.core.nest.NestRoles.MAX_PIPS, BAR_GOLD);
        var diet = dev.primordia.core.progress.Diet.of(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
        if (diet == dev.primordia.core.progress.Diet.NONE) return;
        String icon = StatusScreen.dietIcon(diet), name = Tidepool.tr("diet." + diet.id());
        q.line(icon == null ? "food" : icon, name.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + name.substring(1), "");
    }

    /** What you learn of them as you befriend more: how to meet them, what they like, what they can teach you. */
    private void fieldNotes(Head h, JournalPages.SpeciesRow s, dev.primordia.core.genome.Genome body) {
        var q = h.left("notes", Tidepool.tr("journal.species.notes")).word(Tidepool.tr("journal.species.notes_word")).brief(0);
        q.words(Tidepool.tr("journal.species.band." + s.band().name().toLowerCase(java.util.Locale.ROOT)));
        if ((s.befriended() >= 1 || dev.primordia.core.progress.StudyLadder.aboard(s.study())) && body != null) {
            var taste = taste(body);
            for (var d : taste.likes()) q.line("heart_social", Tidepool.tr("journal.species.likes") + " " + d.displayName, "");
            q.line(Tidepool.tr("journal.species.likes") + " " + itemName(taste.food())).pic(item(taste.food()));
            String hates = Tidepool.tr("journal.species.dislikes", taste.dislike().displayName);
            q.line("attack", hates.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + hates.substring(1), "");
        } else q.words(Tidepool.tr("journal.species.learn_likes")).icon("lock").colour(DIM);
        int need = dev.primordia.core.progress.CreatureGoals.ALLY_AT;
        if (s.bond().equals("ALLIED") && body != null) {
            java.util.LinkedHashSet<String> parts = new java.util.LinkedHashSet<>();
            for (var pp : body.parts()) if (!dev.primordia.core.look.ApexLook.is(pp.partId())) parts.add(partName(pp.partId()));
            q.words(Tidepool.tr("journal.species.parts", String.join(", ", parts))).icon("parts");
        } else if (s.bond().equals("DOMINATED")) q.words(Tidepool.tr("journal.species.dominated"));
        else q.words(Tidepool.tr("journal.species.learn_parts", Math.min(s.befriended(), need), need)).icon("lock").colour(DIM);
    }

    /** One line for each part of the species' body, with how you came to know it. */
    private void outline(Head h, dev.primordia.core.genome.Genome body, java.util.Map<String, String> pieces) {
        var outline = dev.primordia.core.remains.BodyPieces.outline(body);
        if (outline.isEmpty()) return;
        int held = dev.primordia.core.remains.BodyPieces.held(outline, pieces);
        var q = h.left("outline", Tidepool.tr("journal.species.body")).word(Tidepool.tr("journal.species.body_word")).value(Tidepool.tr("journal.count", held, outline.size())).brief(0);
        q.words(Tidepool.tr(held == outline.size() ? "journal.species.outline.done" : "journal.species.outline.tip")).colour(held == outline.size() ? GOOD : DIM);
        for (String part : outline) {
            String stamp = pieces.get(part);
            var l = q.line(partName(part)).pic(done(stamp != null)).colour(stamp == null ? CREAM : FAINT);
            if (stamp != null) l.value(dev.primordia.core.remains.BodyPieces.Stamp.parse(stamp).map(st -> st.title).orElse(""), stamp.equals("taken") ? BAD : stamp.equals("given") ? GOOD : GOLD);
        }
    }

    /** Your history with them: the totals, then when each thing happened and where they were last seen. */
    private void between(Head h, JournalPages.SpeciesRow s) {
        var q = h.right("between", Tidepool.tr("journal.species.between")).brief(3);
        q.line("heart_social", Tidepool.tr("journal.species.befriended"), String.valueOf(s.befriended()));
        q.line("attack", Tidepool.tr("journal.species.hunted"), String.valueOf(s.hunted()));
        q.line("compass_goal", Tidepool.tr("journal.species.first_met"), s.firstMetDay() < 0 ? Tidepool.tr("journal.species.long_ago") : Tidepool.tr("journal.species.day", s.firstMetDay() + 1));
        for (var e : snap.chronicle()) {
            if (!e.detail().equals(s.id())) continue;
            switch (e.kind()) {
                case BEFRIENDED, HUNTED, ALLIED, DOMINATED -> q.line(chronicleIcon(e.kind()), Tidepool.tr("journal.species.history." + e.kind().id), Tidepool.tr("journal.species.day", e.day() + 1));
                default -> { }
            }
        }
        q.heading(Tidepool.tr("journal.species.history.last_seen"));
        var seen = s.seen();
        if (!seen.known()) {
            q.words(Tidepool.tr("journal.species.history.not_seen")).colour(DIM);
            return;
        }
        q.words(whereFromHere(seen.dimension(), seen.x(), seen.z())).icon("compass_find");
        q.line("compass_goal", Tidepool.tr("journal.chronicle.day", seen.day() + 1), "");
        q.line("senses", Tidepool.tr("journal.species.history.days"), String.valueOf(seen.days()));
    }

    // ---- a part -----------------------------------------------------------------------------------------------------------

    private void headPart(Head h) {
        var all = parts();
        h.place = JournalScene.Place.of(Setting.PEAKS, Daylight.DAY);
        if (all.isEmpty()) return;
        var p = all.get(Math.min(selected, all.size() - 1));
        looked(dev.primordia.core.journal.JournalExtras.partKey(p.id()));
        boolean wearing = wornIds().contains(p.id());
        h.name = partName(p.id());
        h.sub = slotName(p.slot());
        h.part = p.id();
        if (!wearing) h.body = specimen(p.id());
        h.dark = !p.found();
        var parts = dev.primordia.neoforge.data.PartDataLoader.INSTANCE;
        var def = parts.get(p.id()).orElse(null);
        if (wearing) {
            h.big = Tidepool.tr("journal.parts.wearing_big");
            h.then(Tidepool.tr("journal.parts.found_how", p.note())).colour(DIM);
        } else if (p.found()) {
            if (def != null) h.big(Tidepool.tr("journal.parts.costs", def.cost()), snap.ledger().spendable(), def.cost());
            h.then(Tidepool.tr("journal.parts.use"));
        } else {
            h.big = Tidepool.tr("journal.parts.locked");
            h.then(p.note()).icon("lock");
        }
        var wearers = wearers(p.id());
        wearers.stream().filter(e -> e.known() == JournalPages.Known.MET).findFirst().ifPresent(e -> h.act = new Act(Tidepool.tr("journal.act.wearer"), () -> showSpecies(e.id())));
        if (def != null) {
            String blurbKey = "primordia.ui.journal.parts.blurb." + p.id().replace(':', '.');
            var q = h.left("does", Tidepool.tr("journal.parts.does")).brief(3);
            q.words(net.minecraft.client.resources.language.I18n.exists(blurbKey) ? net.minecraft.client.resources.language.I18n.get(blurbKey) : JournalPages.blurb(def));
            dev.primordia.core.companion.SenseRules.of(def).ifPresent(s -> q.words(Tidepool.tr(s.key())));
            for (var s : dev.primordia.core.sense.Sense.of(def).stream().sorted().toList()) q.words(Tidepool.tr("editor.scouts." + s.id()));
            abilities(q, def.abilities(), true);
            if (!def.display().isNone()) {
                String d = def.display().type();
                q.words(Tidepool.tr("journal.parts.display", Tidepool.tr("journal.parts.display." + d.substring(d.indexOf(':') + 1)), def.display().power())).icon("heart_social");
            }
            // A warning when wearing it would change what you eat.
            var self = ClientForms.self().map(f -> f.genome).orElse(null);
            if (def.diet() != dev.primordia.core.progress.Diet.NONE && self != null) {
                var after = dev.primordia.core.progress.Diet.of(specimen(p.id()) == null ? self : specimen(p.id()), parts);
                if (after != dev.primordia.core.progress.Diet.of(self, parts) && after != dev.primordia.core.progress.Diet.NONE)
                    q.words(Tidepool.tr("journal.parts.changes_diet", Tidepool.tr("diet." + after.id()))).icon(StatusScreen.dietIcon(after) == null ? "food" : StatusScreen.dietIcon(after)).colour(GOLD);
            }
        }
        var note = noteGroup(dev.primordia.core.journal.JournalExtras.partKey(p.id()));
        h.left.add(note);
        if (def != null) partNumbers(h, def, wearing);

        var on = h.right("on", Tidepool.tr("journal.parts.seen_on")).value(wearers.isEmpty() ? "" : String.valueOf(wearers.size())).brief(3);
        if (wearers.isEmpty()) on.words(Tidepool.tr("journal.parts.seen_on.none")).colour(DIM);
        for (var e : wearers) {
            boolean met = e.known() == JournalPages.Known.MET;
            var row = snap.met(e.id());
            on.line(met ? e.name() : Tidepool.tr("journal.species.seen_title")).pic(face(e.body().get(), !met)).go(() -> showSpecies(e.id()))
                    .value(row.map(r -> bandName(r.band())).orElse(e.biome()), row.map(r -> standing(r.band())).orElse(DIM));
        }
        if (!p.found()) return;
        var how = h.right("found", Tidepool.tr("journal.parts.found")).brief(1);
        how.words(p.note());
        for (var e : snap.chronicle()) if (e.kind() == dev.primordia.core.journal.Chronicle.Kind.PART && e.subject().equals(p.id())) {
            how.words(Tidepool.tr("journal.parts.found_day", e.day() + 1)).colour(DIM);
            break;
        }
    }

    /** What wearing it changes, against the part you wear in its place, and what it takes. */
    private void partNumbers(Head h, dev.primordia.core.part.PartDefinition def, boolean wearing) {
        List<dev.primordia.core.part.PartDefinition> wears = new ArrayList<>();
        for (String id : wornIds()) dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(id).ifPresent(wears::add);
        var worn = JournalPages.worn(def, wears);
        var q = h.right("numbers", wearing ? Tidepool.tr("journal.parts.gives") : worn.map(o -> Tidepool.tr("journal.parts.against", partName(o.id()))).orElse(Tidepool.tr("journal.parts.adds")))
                .word(Tidepool.tr("journal.parts.numbers")).brief(5);
        var deltas = JournalPages.compare(def, wearing ? java.util.Optional.empty() : worn);
        if (deltas.isEmpty()) q.words(Tidepool.tr("journal.parts.same")).colour(DIM);
        for (var d : deltas) q.line(d.stat(), Tidepool.tr("stat." + d.stat()), statText(JournalPages.STATS.indexOf(d.stat()), d.delta())).valueColour = d.better() ? GOOD : BAD;
        q.line("dna", Tidepool.tr("journal.parts.cost_word"), String.valueOf(def.cost()));
        q.line("complexity", Tidepool.tr("journal.parts.complexity"), String.valueOf(def.complexity()));
    }

    // ---- your story --------------------------------------------------------------------------------------------------------

    private void headStory(Head h) {
        if (selected == PAST_ROW) {
            headPast(h);
            return;
        }
        h.place = JournalScene.Place.of(Setting.FOREST, Daylight.NIGHT);
        var bodies = snap.bodies();
        var lines = snap.chronicle();
        h.act = lines.isEmpty() ? null : new Act(Tidepool.tr(net.minecraft.Util.getMillis() - copiedAt < 2000 ? "journal.chronicle.copied" : "journal.act.copy"), () -> {
            Minecraft.getInstance().keyboardHandler.setClipboard(storyText(lines));
            copiedAt = net.minecraft.Util.getMillis();
        });
        if (selected == CHRONICLE_ROW) {
            looked(dev.primordia.core.journal.JournalExtras.CHRONICLE);
            h.name = Tidepool.tr("journal.chronicle.title");
            h.sub = Tidepool.tr("journal.chronicle.count", lines.size());
            if (lines.isEmpty()) {
                h.then(Tidepool.tr("journal.chronicle.empty"));
                return;
            }
            h.wide = !small();
            days(h.left("days", Tidepool.tr("journal.chronicle.newest")), dev.primordia.core.journal.Chronicle.only(lines, chronicleGroup));
            var show = h.right("show", Tidepool.tr("journal.chronicle.show")).brief(9);
            for (var c : dev.primordia.core.journal.Chronicle.Group.values()) {
                boolean on = c == chronicleGroup;
                show.line(Tidepool.tr("journal.chronicle.group." + c.id)).pic(done(on)).value(String.valueOf(dev.primordia.core.journal.Chronicle.only(lines, c).size()), DIM).colour(on ? BRIGHT : CREAM)
                        .go(() -> {
                            chronicleGroup = c;
                            openGroup(null);
                        });
            }
        } else if (selected < recordsRow()) {
            if (bodies.isEmpty()) {
                h.name = Tidepool.tr("journal.bodies.title");
                h.then(Tidepool.tr("journal.bodies.empty"));
                return;
            }
            int back = selected - CHRONICLE_ROW, at = bodies.size() - back;
            var e = bodies.get(at);
            h.body = e.body();
            h.name = e.body().name().isEmpty() ? Tidepool.tr("journal.bodies.title") : e.body().name();
            h.sub = (back == 1 ? Tidepool.tr("journal.bodies.now", e.day() + 1) : Tidepool.tr("journal.act.days", e.day() + 1, bodies.get(at + 1).day() + 1))
                    + ", " + Tidepool.tr("journal.you.generation", e.body().generation()).toLowerCase(java.util.Locale.ROOT);
            bodyChange(h, at);
            long to = back == 1 ? Long.MAX_VALUE : bodies.get(at + 1).day();
            days(h.right("then", Tidepool.tr("journal.bodies.then")).brief(5), lines.stream().filter(l -> l.day() >= e.day() && l.day() <= to).toList());
        } else {
            h.name = Tidepool.tr("journal.records.title");
            h.sub = Tidepool.tr("journal.records.sub");
            headRecords(h);
        }
    }

    /** The records: your whole life and what stands out in it, and a group for each stage that has something to tell. */
    private void headRecords(Head h) {
        var stats = ClientJournal.stats();
        var groups = new java.util.EnumMap<LifeStats.Group, JournalGroup>(LifeStats.Group.class);
        for (var at : LifeStats.Group.values()) {
            String title = at == LifeStats.Group.LIFE ? Tidepool.tr("journal.records.life") : stageTitle(at.id);
            groups.put(at, (at.ordinal() <= LifeStats.Group.CREATURE.ordinal() ? h.left(at.id, title) : h.right(at.id, title)).brief(5));
        }
        var most = h.right("most", Tidepool.tr("journal.records.most")).word(Tidepool.tr("journal.records.most_word")).brief(5);
        for (var r : JournalPages.records(snap)) (switch (JournalPages.recordPlace(r.key())) {
            case LIFE -> groups.get(LifeStats.Group.LIFE);
            case CREATURE -> groups.get(LifeStats.Group.CREATURE);
            case MOST -> most;
        }).line(Tidepool.tr("journal.records." + r.key())).value(r.value());
        groups.forEach((at, q) -> {
            boolean young = stats.young(at);
            String since = young ? Tidepool.tr("journal.records.since", stats.since() + 1) : "";
            for (var r : stats.of(at)) {
                boolean late = young && r.stat().counted;
                var l = q.line(Tidepool.tr("journal.records." + r.stat().id())).value(recordValue(r) + (late ? "*" : ""));
                if (late) l.tip(since);
            }
            if (young) q.words("* " + since).colour(DIM);
        });
    }

    private static String recordValue(LifeStats.Row r) {
        String n = String.format(java.util.Locale.ROOT, "%,d", r.n()) + (r.atLeast() ? "+" : "");
        return switch (r.stat().form) {
            case COUNT -> n;
            case TIME -> LifeStats.time(r.n());
            case WAY -> LifeStats.way(r.n());
            case SKILL -> Tidepool.tr("skill." + r.text()) + " (" + n + ")";
            case NAME -> r.text() + " (" + n + ")";
        };
    }

    // ---- your past ---------------------------------------------------------------------------------------------------------

    /** The Story's first rows; your bodies and the records come after them. */
    private static final int PAST_ROW = 0, CHRONICLE_ROW = 1;
    private static final int CORD = 0xFF8F6A42, BONE = 0xFFE9DFC4;

    /** The life that is looked at, by its place on the cord; one past the last is the player now. -1 for the latest that ended. */
    private int life = -1;

    private int life() {
        int n = snap.lineage().size();
        return life < 0 || life > n ? Math.max(0, n - 1) : life;
    }

    private static String iconOf(dev.primordia.core.lineage.Path path) { return path.hasIcon() ? "icon_" + path.icon : "icon_dna"; }

    private String pastIcon() {
        var all = snap.lineage();
        return all.isEmpty() ? "icon_compass_unknown" : iconOf(dev.primordia.core.lineage.Path.ofName(all.getLast().mark()));
    }

    /** What the four lives made you, once you are in Space; null before. */
    private static dev.primordia.core.voyage.Philosophy philosophy() {
        return dev.primordia.core.voyage.Philosophy.byId(ShipClient.deeds().philosophy()).orElse(null);
    }

    /** One finished stage: where it was lived, by whom, and everything it gave, by whether that still works. */
    private void headPast(Head h) {
        h.name = Tidepool.tr("journal.past.title");
        h.rightY = cord().bottom();
        var all = snap.lineage();
        var made = philosophy();
        if (life() >= all.size()) {
            h.place = here(false);
            h.sub = Tidepool.tr("journal.lineage.now_title");
            if (made != null) {
                h.sub = Tidepool.tr("journal.past.together");
                h.big = Tidepool.tr("philosophy." + made.id());
                h.then(Tidepool.tr("philosophy." + made.id() + ".why"));
                h.left("power", Tidepool.tr("journal.deeds.power")).words(Tidepool.tr("philosophy." + made.id() + ".power"));
            } else if (snap.lean().isEmpty()) h.then(Tidepool.tr("journal.lineage.none"));
            else {
                h.big = Tidepool.tr("journal.lineage.leaning", leanMark());
                h.then(snap.lean().substring(Math.min(snap.lean().length(), leanMark().length() + 1)).trim());
                h.left("how", Tidepool.tr("journal.pack.how")).words(Tidepool.tr("journal.lineage.how"));
            }
            return;
        }
        var r = all.get(life());
        h.place = switch (r.id()) {
            case Stage.TIDE_POOL -> JournalScene.Place.of(Setting.SEABED, Daylight.DUSK);
            case Stage.CREATURE -> new JournalScene.Place(Setting.FOREST, false, Daylight.DUSK, EditorStage.Scene.NEST, false);
            case Stage.TRIBE -> new JournalScene.Place(Setting.PLAINS, false, Daylight.DUSK, EditorStage.Scene.CAMP, false);
            case Stage.CIVILIZATION -> new JournalScene.Place(Setting.PLAINS, false, Daylight.DUSK, EditorStage.Scene.TOWN, false);
            default -> JournalScene.Place.SPACE;
        };
        h.body = r.body().orElse(h.body);
        h.sub = r.day() < 0 ? r.stage() : Tidepool.tr("journal.past.until", r.stage(), r.day() + 1);
        h.big = r.mark();
        h.then(r.detail());
        for (var x : r.gifts()) {
            JournalGroup q = switch (x.when()) {
                case KEPT -> group(h.left, "kept");
                case NOW -> group(h.right, "now");
                case OVER -> group(h.right, "over");
                case LATER -> group(h.right, x.kind() == YourPast.Kind.CHIEF_POWER ? "chief" : x.kind() == YourPast.Kind.STAGE_POWER ? "space" : "next");
            };
            gift(q, r, x);
        }
        if (made != null) {
            var q = h.right("together", Tidepool.tr("journal.past.together"));
            q.line(Tidepool.tr("philosophy." + made.id())).colour(BRIGHT);
            q.words(Tidepool.tr("philosophy." + made.id() + ".why")).colour(DIM);
            q.go(() -> life = all.size());
        }
    }

    private static JournalGroup group(List<JournalGroup> side, String id) {
        for (JournalGroup q : side) if (q.id.equals(id)) return q;
        var q = new JournalGroup(id, Tidepool.tr("journal.past." + id));
        side.add(q);
        return q;
    }

    /** A gift's name, and what it does under it. */
    private static void gift(JournalGroup q, JournalPages.LineageRow r, YourPast.Gift x) {
        String name, does;
        switch (x.kind()) {
            case ABILITY -> {
                var s = dev.primordia.core.progress.StageGoals.Style.parse(x.id());
                name = s.ability;
                does = Character.toUpperCase(s.effect.charAt(0)) + s.effect.substring(1) + ".";
            }
            case POINTS -> {
                boolean free = x.id().isEmpty();
                name = free ? Tidepool.tr("journal.past.points.free") : Tidepool.tr("journal.past.points", Tidepool.tr("attribute." + x.id()));
                does = free ? Tidepool.tr("journal.past.points.free.does") : Tidepool.tr("journal.past.points.does", Tidepool.tr("skill." + x.focus()));
            }
            case TOWN_STYLE -> {
                var s = dev.primordia.core.civ.TownStyle.parse(x.id());
                name = Tidepool.tr("journal.past.town", s.displayName);
                does = s.perk() + ".";
            }
            case CHIEF_POWER -> {
                name = Tidepool.tr("chief_power." + x.id());
                does = Tidepool.tr("journal.past.as_chief", Tidepool.tr("chief_power." + x.id() + ".effect"));
            }
            case STAGE_POWER -> {
                name = Tidepool.tr("stage_power." + x.id());
                does = Tidepool.tr("stage_power." + x.id() + ".does");
            }
            default -> {
                name = Tidepool.tr("journal.past.mark", r.mark());
                does = x.when() == YourPast.When.KEPT ? r.effect() + "." : Tidepool.tr("journal.past.in_stage", r.effect(), Stage.byId(r.id()).flatMap(Stage::nextStage).map(Stage::title).orElse(""));
            }
        }
        boolean over = x.when() == YourPast.When.OVER;
        q.line(name).colour(over ? DIM : BRIGHT);
        q.words(does).colour(over ? FAINT : DIM);
    }

    /** Where the cord hangs: the middle of its first life, how far it is to the next, how high it is, and how large the faces are. */
    private record Cord(int x, int step, int y, int r, boolean named) {
        /** Under the names. */
        int bottom() { return y + r + (named ? 40 : 27); }
    }

    private Cord cord() {
        int n = snap.lineage().size(), from = EDGE + (small() ? 120 : LEFT_W) + 24, to = width - EDGE - 24;
        boolean big = width >= 600 && height >= 330;
        int step = n == 0 ? 0 : Math.min(big ? 92 : 58, (to - from) / n);
        int x = Math.max(from, Math.min(width / 2, to) - step * n / 2);
        if (x + step * n > to) x = to - step * n;
        return new Cord(x, step, big ? 32 : 18, big ? 15 : 9, step >= 70);
    }

    /** Your lives on a cord, each a round face in the colour of its path, and the player now at its end. */
    private void drawCord(GuiGraphics g) {
        var all = snap.lineage();
        Cord c = cord();
        int n = all.size(), on = life(), end = c.x + c.step * n;
        for (int x = c.x; x < end; x++) {
            int y = c.y + (int) Math.round(3 * Math.pow(Math.sin((x - c.x) / (double) c.step * Math.PI), 2));
            g.fill(x, y, x + 1, y + 2, CORD);
            g.fill(x, y + 2, x + 1, y + 3, OUTLINE);
        }
        g.flush();
        try (Fine f = Fine.open(g, 1)) {
            for (int i = 0; i < n; i++) {
                var row = all.get(i);
                var path = dev.primordia.core.lineage.Path.ofName(row.mark());
                int x = c.x + c.step * i, r = c.r + (i == on ? c.r / 4 : 0);
                f.disc(x, c.y, r + 2.5, OUTLINE);
                f.disc(x, c.y, r + 1.5, i == on ? GOLD : path.colour);
                if (row.body().isPresent()) f.face(FaceStills.Who.of(row.body().get()), x - r, c.y - r, 2 * r, false);
                else f.disc(x, c.y, r, 0xFF2B201A);
                int by = c.y + r - 3;
                g.fill(x - 6, by - 1, x + 6, by + 11, OUTLINE);
                g.fill(x - 5, by, x + 5, by + 10, path.colour);
                g.blitSprite(Tidepool.sprite(iconOf(path)), x - 4, by, 9, 9);
            }
        }
        g.fill(end - 4, c.y - 3, end + 4, c.y + 5, on == n ? GOLD : OUTLINE);
        g.fill(end - 3, c.y - 2, end + 3, c.y + 4, BONE);
        var made = philosophy();
        for (int i = 0; i <= n; i++) {
            int x = c.x + c.step * i, y = c.y + c.r + (c.named ? 13 : 15), at = i;
            var box = new Tidepool.Rect(x - c.r - 5, c.y - c.r - 4, 2 * c.r + 10, 2 * c.r + 14);
            boolean hot = box.contains(mouseX, mouseY);
            // Where there is no room for every name, the one looked at has its own at the left already.
            if (c.named || hot) {
                String name = i < n ? all.get(i).mark() : made != null ? Tidepool.tr("philosophy." + made.id()) : Tidepool.tr("journal.past.you_now");
                String stage = i < n ? all.get(i).stage() : Stage.byId(snap.stage()).map(Stage::title).orElse("");
                int lx = Math.min(x, width - EDGE - (c.named ? Math.max(font.width(name), font.width(stage)) : font.width(name)) / 2);
                say(g, Component.literal(name), lx, y, i == on || hot ? GOLD : BRIGHT, 0.5);
                if (c.named) say(g, Component.literal(stage), lx, y + 11, DIM, 0.5);
            }
            if (i != on) links.add(new Link(box, () -> {
                life = at;
                openGroup(null);
            }));
        }
    }

    /** What the body gained and lost against the one before it. */
    private void bodyChange(Head h, int at) {
        var bodies = snap.bodies();
        var body = bodies.get(at).body();
        if (at == 0) h.then(Tidepool.tr("journal.bodies.first"));
        else {
            var change = dev.primordia.core.journal.BodyHistory.diff(bodies.get(at - 1).body(), body);
            if (change.none()) h.then(Tidepool.tr("journal.bodies.reshaped"));
            partList(h.left("gained", Tidepool.tr("journal.bodies.gained_title")), change.gained(), GOOD);
            partList(h.left("lost", Tidepool.tr("journal.bodies.lost_title")), change.lost(), BAD);
        }
        partList(h.left("parts", Tidepool.tr("journal.bodies.parts")).value(String.valueOf(body.parts().size())).brief(at == 0 ? 4 : 0), body.parts().stream().map(pp -> pp.partId()).toList(), CREAM);
    }

    private void partList(JournalGroup q, List<String> ids, int colour) {
        java.util.LinkedHashMap<String, Integer> n = new java.util.LinkedHashMap<>();
        for (String id : ids) n.merge(id, 1, Integer::sum);
        n.forEach((id, k) -> {
            var l = q.line("parts", partName(id), k > 1 ? "x" + k : "").colour(colour);
            if (snap.parts().stream().anyMatch(p -> p.id().equals(id))) l.go(() -> showPart(id));
        });
    }

    /** What happened, the newest day first, each day under its own heading. */
    private void days(JournalGroup q, List<dev.primordia.core.journal.Chronicle.Entry> lines) {
        for (var day : dev.primordia.core.journal.Chronicle.pages(dev.primordia.core.journal.Chronicle.byDay(lines), Integer.MAX_VALUE)) for (var line : day) {
            if (line.entry() == null) {
                q.heading(Tidepool.tr("journal.chronicle.day", line.day() + 1));
                continue;
            }
            q.words(chronicleText(line.entry())).icon(chronicleIcon(line.entry().kind())).colour(line.entry().kind().small ? DIM : CREAM).go(chronicleGo(line.entry()));
        }
        if (q.lines.isEmpty()) q.words(Tidepool.tr("journal.chronicle.group.none")).colour(DIM);
    }

    /** The first row of the Story after your bodies: the records. */
    private int recordsRow() {
        return CHRONICLE_ROW + 1 + Math.max(1, snap.bodies().size());
    }

    /** Everything the game told you this session, the newest first. */
    private void headNews(Head h) {
        h.name = Tidepool.tr("journal.news.list");
        h.place = JournalScene.Place.of(Setting.FOREST, Daylight.NIGHT);
        var all = ClientNews.entries();
        if (all.isEmpty()) {
            h.then(Tidepool.tr("journal.news.empty"));
            return;
        }
        h.wide = !small();
        long now = net.minecraft.Util.getMillis();
        var q = h.left("news", Tidepool.tr("journal.news.footer"));
        for (var e : all) {
            q.words(e.title().getString()).value(ago(now - e.at()), DIM).colour(e.alert() ? BAD : BRIGHT);
            q.words(e.detail().getString()).colour(e.alert() ? BAD : DIM);
        }
    }

    /** A thing you built or met: its numbers, who made it, and what can be done with it. */
    private void headBuilt(Head h) {
        h.place = JournalScene.Place.of(Setting.FOREST, Daylight.NIGHT);
        var cards = JournalCatalogue.shown();
        h.name = Tidepool.tr("journal.catalogue.title");
        if (cards.isEmpty()) {
            h.then(Tidepool.tr(!JournalCatalogue.asked() ? "journal.catalogue.wait" : JournalCatalogue.onShelf() ? "journal.catalogue.how_shelf" : "journal.catalogue.how"));
            return;
        }
        var c = JournalCatalogue.coded(cards.get(Math.min(selected, cards.size() - 1)));
        h.name = JournalCatalogue.name(c);
        h.sub = JournalCatalogue.sub(c);
        h.body = null;
        if (c.kind().space()) h.place = JournalScene.Place.SPACE;
        h.hero = (g, cx, feet, size, by) -> JournalCatalogue.model(g, c, cx - size / 2, feet - size + size / 10, cx + size / 2, feet + size / 10, by);
        if (!JournalCatalogue.said().isEmpty()) h.then(JournalCatalogue.said()).colour(GOOD);
        var q = h.left("facts", Tidepool.tr("journal.catalogue.facts")).brief(8);
        for (var f : c.facts()) q.line(Tidepool.tr("journal.catalogue.fact." + f.key())).value(JournalCatalogue.value(f));
        var about = h.left("about", Tidepool.tr("journal.catalogue.about")).brief(3);
        for (String line : JournalCatalogue.lines(c, JournalScreen::dimensionName)) about.words(line);
        var can = h.right("do", Tidepool.tr("journal.catalogue.can")).brief(8);
        for (var a : JournalCatalogue.actions(c)) can.words(Tidepool.tr("journal.catalogue.do." + a.key())).go(a.go());
    }

    // ---- your tribe or town, and space ---------------------------------------------------------------------------------------

    /** What the Totem or Town Hall shows, read-only, or a rival. Actions stay at the block. */
    private void headHome(Head h) {
        var home = ClientJournal.home();
        if (selected > 0 && selected <= home.rivals().size()) {
            var r = home.rivals().get(selected - 1);
            h.name = r.name();
            h.sub = Tidepool.tr("journal.home.rival." + home.kind());
            relation(h, r.won() ? homeState(r.state()) : Tidepool.bandName(r.relation()), r.relation());
            h.then(r.note());
            if (home.kind().equals("town")) ClientJournal.rulers().of(r.name()).ifPresent(l -> h.act = new Act(Tidepool.tr("journal.rulers.led_by", l.name()), () -> showRuler(l.id())));
            return;
        }
        h.name = home.name();
        h.sub = home.kind().equals("tribe") ? Tidepool.tr("journal.home.chief") : home.sub();
        var road = snap.road();
        if (!road.steps().isEmpty() && (home.kind().equals("tribe") ? Stage.TRIBE : Stage.CIVILIZATION).equals(road.stage())) {
            int k = home.kind().equals("tribe") ? Math.min(1, road.steps().size() - 1) : 0;
            var step = road.steps().get(k);
            h.big(Tidepool.tr("journal.road." + step.key(), step.need()), step.have(), step.need());
        }
        h.then(Tidepool.tr("journal.home.footer." + home.kind())).colour(DIM);
        var q = h.left("facts", Tidepool.tr("journal.home.now")).brief(8);
        for (var f : home.facts()) q.line(homeIcon(f.label()), Tidepool.tr("journal.home.fact." + f.label()), f.value());
        var rivals = h.right("rivals", Tidepool.tr("journal.home.rivals")).brief(8);
        if (home.rivals().isEmpty()) rivals.words(Tidepool.tr("journal.home.empty")).colour(DIM);
        for (int i = 0; i < home.rivals().size(); i++) {
            var r = home.rivals().get(i);
            int row = i + 1;
            rivals.line(r.won() ? "crown" : dev.primordia.core.social.Feeling.of(r.relation()).icon, r.name(), r.won() ? homeState(r.state()) : Tidepool.bandName(r.relation()))
                    .go(() -> select(Tab.HOME, row)).valueColour = r.won() ? GOOD : standing(Reputation.band(r.relation()));
        }
        if (!snap.goal().lesson().isEmpty()) h.act = new Act(Tidepool.tr("journal.goal.how"), () -> showLesson(snap.goal().lesson()));
    }

    // ---- who leads whom ----------------------------------------------------------------------------------------------------

    /** "Wainee, Ruler of Loreth". */
    private static String leaderTitle(RulersPage.Leader l) { return l.name() + ", " + leads(l); }

    private static String leads(RulersPage.Leader l) { return l.ruler() ? Tidepool.tr("journal.rulers.ruler", l.rules()) : Tidepool.tr(l.house().landless() ? "journal.rulers.serves" : "journal.rulers.lord", l.city()); }

    /** Opens the page of a civilization or a leader. */
    private void showRuler(String id) {
        int row = ClientJournal.rulers().row(id);
        if (row >= 0) select(Tab.RULERS, row);
    }

    private void headRulers(Head h) {
        var all = ClientJournal.rulers().shelf();
        h.body = null;
        if (selected >= all.size()) return;
        if (all.get(selected) instanceof RulersPage.Realm r) headRealm(h, r);
        else if (all.get(selected) instanceof RulersPage.Leader l) headLeader(h, l);
    }

    /** A civilization: who rules it, what of it your town knows, and its wars. */
    private void headRealm(Head h, RulersPage.Realm r) {
        var page = ClientJournal.rulers();
        var ruler = page.leader(r.ruler());
        h.name = r.name();
        h.sub = Tidepool.tr(r.fallen() ? "journal.rulers.fallen" : "journal.rulers.realm");
        if (ruler.isPresent() && ruler.get().body().isPresent()) h.hero = (g, cx, feet, size, by) -> JournalRulers.draw(g, ruler.get(), cx, feet, size, by);
        else h.hero = (g, cx, feet, size, by) -> JournalRulers.banner(g, cx, feet - size / 2, size * 2 / 3, r.colour());
        if (ruler.isPresent()) {
            relation(h, Tidepool.bandName(ruler.get().relation()), ruler.get().relation());
            h.then(Tidepool.tr("journal.rulers.ruled_by", ruler.get().name())).icon("crown").go(() -> showRuler(r.ruler()));
        } else if (!r.fallen()) h.then(Tidepool.tr("journal.rulers.unmet_ruler")).colour(DIM);
        h.then(r.agreed()).colour(GOLD);
        var holds = h.left("holds", Tidepool.tr("journal.rulers.holds")).brief(8);
        places(holds, r.places());
        if (r.unmet() > 0) holds.words(Tidepool.tr("journal.rulers.unmet", r.unmet())).colour(DIM);
        var lost = h.left("lost", Tidepool.tr("journal.rulers.lost")).brief(3);
        for (String c : r.lost()) lost.line(c);
        if (!r.fallen()) wars(h, r.wars());
        var allies = h.right("allies", Tidepool.tr("journal.rulers.allies"));
        for (String a : r.allies()) allies.line("crown", a, Tidepool.tr("journal.rulers.allies.tip"));
        var friends = h.right("friends", Tidepool.tr("journal.rulers.friends")).brief(4);
        for (String f : r.friends()) friends.line("coin", f, "");
    }

    /** A lord or ruler: who they are, what they hold, whom they fight and what they think of your town. */
    private void headLeader(Head h, RulersPage.Leader l) {
        h.name = l.name();
        h.sub = leads(l);
        if (l.body().isPresent()) h.hero = (g, cx, feet, size, by) -> JournalRulers.draw(g, l, cx, feet, size, by);
        relation(h, Tidepool.bandName(l.relation()), l.relation());
        h.then(Tidepool.tr("journal.rulers.at." + l.at().name().toLowerCase(java.util.Locale.ROOT), l.city()));
        var who = h.left("who", Tidepool.tr("journal.rulers.who")).brief(5);
        ClientJournal.rulers().realm(l.realm()).ifPresent(r -> who.line(Tidepool.tr("journal.rulers.realm")).value(r.name()).go(() -> showRuler(r.id())));
        if (!l.species().isEmpty()) who.line(Tidepool.tr("journal.rulers.people")).value(l.species());
        who.line(Tidepool.tr("journal.rulers.temper")).value(l.temper()).tip(l.temper(), l.likes());
        if (l.since() >= 0) who.line(Tidepool.tr("journal.rulers.since")).value(Tidepool.tr("journal.rulers.day", l.since() + 1));
        if (!l.realm().isEmpty()) who.line(Tidepool.tr("journal.rulers.sway")).value(String.valueOf(l.house().sway())).tip(Tidepool.tr("journal.rulers.sway"), Tidepool.tr("journal.rulers.sway.tip"));
        who.words(l.likes());
        if (l.family()) who.words(Tidepool.tr("journal.rulers.family"));
        places(h.left("holds", Tidepool.tr("journal.rulers.holds")).brief(4), l.places());
        var why = h.right("why", Tidepool.tr("journal.rulers.why")).brief(4);
        for (String s : l.why()) why.words(s);
        var agreed = h.right("agreed", Tidepool.tr("journal.rulers.agreed")).brief(3);
        for (String s : l.agreed()) agreed.words(s);
        wars(h, l.wars());
    }

    private void places(JournalGroup q, List<RulersPage.Place> all) {
        for (var p : all) {
            var leader = ClientJournal.rulers().leader(p.leader());
            var line = q.line(switch (p.kind()) { case CAPITAL -> "crown"; case CITY -> "role_builder"; case CASTLE -> "role_guard"; }, p.name(),
                    leader.map(RulersPage.Leader::name).orElseGet(() -> Tidepool.tr("journal.rulers.kind." + p.kind().name().toLowerCase(java.util.Locale.ROOT))));
            leader.ifPresent(l -> line.tip(p.name(), Tidepool.tr("journal.rulers.kind." + p.kind().name().toLowerCase(java.util.Locale.ROOT)) + ", " + leaderTitle(l)).go(() -> showRuler(l.id())));
        }
    }

    private void wars(Head h, RulersPage.Wars wars) {
        var q = h.right("wars", Tidepool.tr("journal.rulers.wars")).brief(4);
        if (wars.isEmpty()) q.words(Tidepool.tr("journal.rulers.wars.none")).colour(DIM);
        for (var f : wars.foes()) {
            var line = q.line("attack", f.name(), f.you() ? Tidepool.tr("journal.rulers.wars.you") : "").all(f.you() ? BAD : CREAM);
            if (ClientJournal.rulers().row(f.id()) >= 0) line.go(() -> showRuler(f.id()));
        }
        if (wars.unmet() > 0) q.words(Tidepool.tr("journal.rulers.wars.unmet", wars.unmet())).colour(DIM);
    }

    /** A planet: what it is, how your body stands up to it, and its firsts with what each paid or will pay. */
    private void headPlanet(Head h) {
        var all = ShipClient.planets().planets();
        h.place = JournalScene.Place.SPACE;
        h.body = null;
        if (selected >= all.size()) return;
        var e = all.get(selected);
        h.name = e.name();
        h.sub = e.family().isEmpty() ? "" : Tidepool.tr("journal.planets.family", e.family());
        h.hero = (g, cx, feet, size, by) -> JournalCatalogue.planet(g, e.id(), cx, feet - size * 9 / 20, size * 9 / 20, dev.primordia.neoforge.client.BlueprintPreview.yaw(by), 2);
        h.big = Tidepool.tr("journal.planets.cover");
        h.bigValue = e.cover() + "%";
        h.full = e.cover() / 100.0;
        h.bar = e.cover() >= 100 ? BAR_DONE : e.cover() >= 40 ? BAR_GOLD : BAR_BAD;
        h.then(e.blurb()).colour(DIM);
        var traits = h.left("traits", Tidepool.tr("journal.planets.traits")).brief(5);
        for (String line : e.traits()) traits.words(GalaxyMapScreen.traitLine(line));
        h.left("marks", Tidepool.tr("journal.planets.marks")).line("level", Tidepool.tr("journal.planets.footer", ShipClient.planets().waymarks(), ShipClient.planets().waymarksNeeded()), "");
        var q = h.right("firsts", Tidepool.tr("journal.planets.firsts")).value(e.lines().isEmpty() ? "" : Tidepool.tr("journal.count", e.done(), e.lines().size())).brief(10);
        for (var l : e.lines()) q.line(Tidepool.tr("journal.planets.line." + l.key(), l.arg())).pic(done(l.done())).colour(l.done() ? FAINT : CREAM)
                .value(l.dna() == 0 ? "" : Tidepool.tr(l.done() ? "journal.planets.paid" : "journal.planets.pays", l.dna()), l.done() ? FAINT : BRIGHT);
    }

    /** A set of relics: each one found with where and what it tells, and what the whole set gives. */
    private void headRelics(Head h) {
        var sets = dev.primordia.core.voyage.Relics.Set.values();
        var s = sets[Math.min(selected, sets.length - 1)];
        var found = ShipClient.relics();
        int have = dev.primordia.core.voyage.Relics.count(s, found.keySet()), of = dev.primordia.core.voyage.Relics.PER_SET;
        h.name = Tidepool.tr("relic.set." + s.id());
        h.sub = Tidepool.tr("journal.relics.footer", dev.primordia.core.voyage.Relics.finished(found.keySet()).size());
        h.place = JournalScene.Place.SPACE;
        h.body = null;
        h.big(Tidepool.tr("journal.relics.found"), have, of);
        h.then(Tidepool.tr(have == of ? "journal.relics.gave" : "journal.relics.gives", Tidepool.tr("relic.set." + s.id() + ".gives"), dev.primordia.core.voyage.Relics.SET_DNA)).colour(have == of ? GOOD : DIM);
        List<String> ids = new ArrayList<>();
        var q = h.left("set", Tidepool.tr("journal.relics.set")).brief(of);
        var tells = h.right("tells", Tidepool.tr("journal.relics.tells")).brief(6);
        for (int i = 1; i <= of; i++) {
            String id = s.id() + "." + i, where = found.get(id);
            if (where == null) {
                q.line(Tidepool.tr("journal.relics.unknown")).pic(done(false)).colour(FAINT);
                continue;
            }
            ids.add(id);
            String name = net.minecraft.client.resources.language.I18n.get("primordia.relic." + id);
            q.line(name).pic(done(true)).tip(name, Tidepool.tr("journal.relics.where", where));
            tells.words(name).colour(BRIGHT);
            tells.words(Tidepool.tr("journal.relics.where", where) + " " + net.minecraft.client.resources.language.I18n.get("primordia.relic." + id + ".text")).colour(DIM);
        }
        h.hero = (g, cx, feet, size, by) -> {
            for (int i = 0; i < ids.size(); i++) JournalCatalogue.relic(g, ids.get(i), cx + (i % 3 - (Math.min(3, ids.size()) - 1) / 2f) * size / 2.4f, feet - size * 0.65f + i / 3 * size / 2.4f, size / (ids.size() == 1 ? 24f : 48f), by);
        };
    }

    /** They read that joining the team's tribe closes the crown, and pressed all the same. */
    private boolean joinSure;

    /** King of creatures: the twelve lands by how hard their apex is, what became of each, and the map a press asks the Nest for. */
    private void headCrown(Head h) {
        var page = ClientJournal.crown();
        h.name = Tidepool.tr("journal.crown.title");
        h.sub = Tidepool.tr(!page.route().isEmpty() ? "journal.crown.won." + page.route().toLowerCase(java.util.Locale.ROOT) : page.open() ? "journal.crown.open" : "journal.crown.closed");
        h.big(Tidepool.tr("journal.crown.dealt"), page.done(), page.rows().size());
        boolean more = page.open() && page.done() < page.rows().size();
        if (more) h.then(Tidepool.tr(page.nest() ? "journal.crown.pick" : "journal.crown.at_nest")).colour(DIM);
        for (var step : Crown.Step.values()) {
            String id = "journal.crown.step." + step.name().toLowerCase(java.util.Locale.ROOT);
            var rows = page.rows().stream().filter(r -> r.land().step == step).toList();
            var q = (step.skulls() <= 2 ? h.left(step.name(), Tidepool.tr(id)) : h.right(step.name(), Tidepool.tr(id))).word(Tidepool.tr(id + ".word"))
                    .value(Tidepool.tr("journal.count", rows.stream().filter(r -> r.state().done()).count(), rows.size())).brief(4);
            for (var r : rows) {
                String land = Tidepool.tr("journal.crown.land." + r.land().name().toLowerCase(java.util.Locale.ROOT));
                boolean asks = more && page.nest() && !r.state().done();
                String now = r.state().done() ? r.state().name().toLowerCase(java.util.Locale.ROOT) : r.map() ? "map" : !r.fits() ? "unfit" : asks ? "ask" : "waiting";
                var l = q.line(r.clawed() ? Tidepool.tr("journal.crown.clawed.land", land) : land).pic(done(r.state().done())).colour(r.state().done() ? FAINT : CREAM)
                        .value(Tidepool.tr("journal.crown.state." + now), r.state().done() ? GOOD : r.map() ? GOLD : !r.fits() ? BAD : asks ? BRIGHT : DIM);
                List<String> tip = new ArrayList<>(List.of(land, Tidepool.tr("journal.crown.skulls", step.skulls())));
                if (r.clawed()) tip.add(Tidepool.tr("journal.crown.clawed"));
                if (!r.state().done() && !r.fits()) tip.add(lacks(r.land()));
                if (asks) {
                    tip.add(Tidepool.tr("journal.crown.ask"));
                    l.go(() -> net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.network.CrownAskPayload(r.land().ordinal())));
                }
                l.tip(tip.toArray(String[]::new));
            }
        }
        if (!page.tribe().isEmpty()) {
            var team = h.right("team", Tidepool.tr("journal.crown.team"));
            team.words(Tidepool.tr("journal.crown.team.closes", page.done(), page.rows().size())).colour(BAD);
            team.line(Tidepool.tr(joinSure ? "journal.crown.team.sure" : "journal.crown.team.join", page.tribe())).colour(BRIGHT).go(() -> {
                if (joinSure) net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.network.CrownAskPayload(dev.primordia.neoforge.network.CrownAskPayload.JOIN));
                joinSure = !joinSure;
            });
        }
        if (!page.route().isEmpty()) {
            var crest = h.right("crest", Tidepool.tr("journal.crown.crest"));
            crest.words(Tidepool.tr("journal.crown.right")).colour(CREAM);
            crest.line(Tidepool.tr("journal.crown.kind." + page.route().toLowerCase(java.util.Locale.ROOT))).colour(BRIGHT).value(Tidepool.tr(page.crest() ? "journal.crown.crest.on" : "journal.crown.crest.off"), page.crest() ? GOLD : DIM)
                    .tip(Tidepool.tr(page.crest() ? "journal.crown.crest.take_off" : "journal.crown.crest.put_on"))
                    .go(() -> net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.network.CrownAskPayload(dev.primordia.neoforge.network.CrownAskPayload.CREST)));
        }
        if (!page.roll().isEmpty()) {
            var roll = h.right("roll", Tidepool.tr("journal.crown.roll")).value(String.valueOf(page.roll().size())).brief(4);
            for (int i = 0; i < page.roll().size(); i++) {
                var king = page.roll().get(i);
                String kind = Tidepool.tr("journal.crown.kind." + king.route().toLowerCase(java.util.Locale.ROOT));
                roll.line(king.name()).colour(i == 0 ? GOLD : CREAM).value(i == 0 ? Tidepool.tr("journal.crown.roll.first") : kind, i == 0 ? GOLD : DIM)
                        .tip(king.name(), kind, Tidepool.tr("journal.crown.roll.day", king.day()));
            }
        }
        // What this body lacks for a land still to come, and the parts that give it: those found first.
        var unfit = page.rows().stream().filter(r -> !r.state().done() && !r.fits()).toList();
        if (!page.open() || unfit.isEmpty()) return;
        boolean sea = unfit.stream().anyMatch(r -> r.land() == Crown.Land.REEF);
        var body = h.right("lacks", Tidepool.tr("journal.crown.body")).brief(4);
        body.words(lacks(unfit.get(0).land())).colour(CREAM);
        var gives = sea ? List.of(dev.primordia.core.companion.Abilities.GILLS, dev.primordia.core.companion.Abilities.SEALED) : List.of(dev.primordia.core.companion.Abilities.LUNGS);
        snap.parts().stream().filter(p -> dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(p.id()).filter(d -> !d.unlock().secret() && d.abilities().stream().anyMatch(gives::contains)).isPresent())
                .sorted(java.util.Comparator.comparing((JournalPages.PartRow p) -> !p.found())).limit(4)
                .forEach(p -> body.line(partName(p.id())).pic(done(p.found())).value(Tidepool.tr(p.found() ? "journal.crown.part.yours" : "journal.crown.part.find"), p.found() ? GOOD : DIM)
                        .tip(partName(p.id()), p.note()));
        if (sea && !page.offer().isEmpty()) {
            var l = body.line(Tidepool.tr("journal.crown.offer", partName(page.offer()))).icon("dna").value(String.valueOf(page.offerDna()), page.nest() ? BRIGHT : DIM);
            l.tip(Tidepool.tr("journal.crown.offer.tip"), Tidepool.tr(page.nest() ? "journal.crown.offer.press" : "journal.crown.at_nest"));
            if (page.nest()) l.go(() -> net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.network.CrownAskPayload(dev.primordia.neoforge.network.CrownAskPayload.PART)));
        }
    }

    private static String lacks(Crown.Land land) { return Tidepool.tr(land == Crown.Land.REEF ? "journal.crown.lacks.water" : "journal.crown.lacks.air"); }

    /** A badge: its count toward the next tier, how it is earned, and what each tier pays. */
    private void badge(Head h, Badges.Badge b, int n, java.util.function.IntUnaryOperator dna) {
        int tier = b.tier(n);
        h.name = Tidepool.tr("badge." + b.id());
        h.sub = tier == 0 ? Tidepool.tr("journal.deeds.no_tier") : Tidepool.tr("journal.deeds.tier", tier);
        h.big(Tidepool.tr("journal.deeds.next"), n, b.next(n));
        h.then(Tidepool.tr("badge." + b.id() + ".how"));
        var q = h.left("tiers", Tidepool.tr("journal.deeds.tiers")).brief(Badges.TIERS);
        for (int t = 1; t <= Badges.TIERS; t++) {
            int need = b.tiers().get(t - 1);
            q.line(Tidepool.tr("journal.deeds.need", t, Math.min(n, need), need)).pic(done(t <= tier)).colour(t <= tier ? FAINT : CREAM)
                    .value(Tidepool.tr(t <= tier ? "journal.planets.paid" : "journal.planets.pays", dna.applyAsInt(t)), t <= tier ? FAINT : BRIGHT);
        }
    }

    /** A badge of one of the stages before Voyage. */
    private void headBadge(Head h) {
        var early = ShipClient.deeds().early();
        if (selected < 0 || selected >= Math.min(early.size(), StageBadges.ALL.size())) return;
        var o = StageBadges.ALL.get(selected);
        badge(h, o.badge(), early.get(selected), StageBadges::dna);
        int held = 0, of = 0;
        for (int i = 0; i < early.size() && i < StageBadges.ALL.size(); i++) if (StageBadges.ALL.get(i).stage().equals(o.stage())) {
            of++;
            if (StageBadges.ALL.get(i).badge().tier(early.get(i)) > 0) held++;
        }
        h.right("stage", Tidepool.tr("journal.badges.stage", dev.primordia.neoforge.stage.Lineage.stageTitle(o.stage()))).words(Tidepool.tr("journal.badges.held", held, of));
    }

    /** The first is who you are in space (philosophy, power and rank); the rest are the badges. */
    private void headDeeds(Head h) {
        var d = ShipClient.deeds();
        h.place = JournalScene.Place.SPACE;
        if (selected > 0 && selected <= Badges.ALL.size() && selected <= d.counts().size()) {
            var b = Badges.ALL.get(selected - 1);
            badge(h, b, d.counts().get(selected - 1), Badges::dna);
            var gear = h.right("gear", Tidepool.tr("journal.deeds.also"));
            for (var k : dev.primordia.core.voyage.GearRules.from(b.id()))
                gear.words(Tidepool.tr("journal.deeds.gear", net.minecraft.network.chat.Component.translatable("item.primordia.gear_" + k.id).getString()));
            return;
        }
        var f = dev.primordia.core.voyage.Philosophy.byId(d.philosophy()).orElse(null);
        int rank = dev.primordia.core.voyage.Ranks.rank(d.points());
        h.name = f == null ? Tidepool.tr("rank." + rank) : Tidepool.tr("philosophy." + f.id());
        h.sub = Tidepool.tr("journal.count", badgesHeld(), Badges.ALL.size()) + " " + Tidepool.tr("journal.deeds.badges") + ", " + Tidepool.tr("journal.deeds.points", d.points());
        h.big = Tidepool.tr("journal.deeds.rank_name", rank, Tidepool.tr("rank." + rank));
        if (rank < dev.primordia.core.voyage.Ranks.MAX) {
            int from = dev.primordia.core.voyage.Ranks.needs(rank), to = dev.primordia.core.voyage.Ranks.needs(rank + 1);
            h.full = (d.points() - from) / (double) (to - from);
            h.then(Tidepool.tr("journal.deeds.next_rank", to - d.points(), Tidepool.tr("rank." + (rank + 1)))).colour(DIM);
        } else h.then(Tidepool.tr("journal.deeds.top_rank")).colour(DIM);
        if (f == null) {
            h.left("why", Tidepool.tr("journal.deeds.philosophy")).words(Tidepool.tr("journal.deeds.no_philosophy"));
            return;
        }
        var why = h.left("why", Tidepool.tr("journal.deeds.philosophy")).brief(5);
        why.words(Tidepool.tr("philosophy." + f.id() + ".why"));
        for (int i = 0; i < d.paths().size() && i < 4; i++) {
            var path = d.paths().get(i);
            var l = why.line(Tidepool.tr("journal.deeds.stage." + dev.primordia.core.voyage.Philosophy.STAGES.get(i)));
            if (path.hasIcon()) l.icon(path.icon);
            else l.pic(done(false)).colour(DIM);
        }
        var power = h.right("power", Tidepool.tr("journal.deeds.power")).value(Tidepool.tr(d.ready() ? "journal.deeds.ready" : "journal.deeds.used")).brief(2);
        power.words(Tidepool.tr("philosophy." + f.id() + ".power"));
        power.words(Tidepool.tr("journal.deeds.power_key", ClientJournal.keyName("power"))).colour(DIM);
        // What each earlier stage left: always on, nothing to press.
        var left = h.right("left", Tidepool.tr("journal.deeds.stage_powers")).word(Tidepool.tr("journal.deeds.past")).brief(4);
        var held = dev.primordia.core.voyage.StagePower.of(d.paths());
        for (int i = 0; i < held.size(); i++) {
            String stage = Tidepool.tr("journal.deeds.stage." + dev.primordia.core.voyage.Philosophy.STAGES.get(i));
            left.words(held.get(i).map(sp -> Tidepool.tr("journal.deeds.stage_power", stage, Tidepool.tr("stage_power." + sp.id()), Tidepool.tr("stage_power." + sp.id() + ".does")))
                    .orElse(Tidepool.tr("journal.deeds.stage_power.none", stage))).colour(held.get(i).isPresent() ? CREAM : FAINT);
        }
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
            if (h.act != null) right = plaque(g, h.act.text(), right, h.act.go());
            boolean past = tab == Tab.LINEAGE && selected == PAST_ROW;
            drawHead(g, h, past ? cord().x - cord().r - 8 - EDGE : right - 8 - EDGE);
            if (past) drawCord(g);
        }
        drawWords(g);
        drawShelf(g);
        if (tip != null) T.tooltip(g, font, tip, mx, my, width, height);
    }

    private void drawPicture(GuiGraphics g, Head h) {
        boolean guide = tab == Tab.GUIDE;
        JournalScene.Place place = guide ? JournalScene.Place.of(Setting.SEA, Daylight.DUSK) : h.place;
        double cx = small() ? width * 0.76 : h.wide ? leftW(h) + (width - leftW(h) - RIGHT_W) / 2.0 : (EDGE + LEFT_W + width - EDGE - RIGHT_W) / 2.0, feet = height * (small() ? 0.70 : 0.735), tall = Math.min(small() ? 100 : 150, height * 0.56);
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

    // ---- the groups beside the picture ------------------------------------------------------------------------------

    /** Where the two columns start, how wide they are, and how high a line is. */
    private static final int LEFT_W = 150, RIGHT_W = 140, COLUMN_Y = 42, PITCH = 12;
    /** Bars: done, under way, and what the goal's bar is made of. */
    private static final int BAR_DONE = 0xFF7FC45A, BAR_ON = 0xFF5FD0C0, BAR_GOLD = 0xFFE0AE4A, BAR_BAD = 0xFFD8603C, TROUGH = 0xE6786854;

    /** The group whose heading was pressed, or null; and how far each column is moved up, in pixels, and can be. */
    private String opened;
    private final int[] rolled = new int[2], rollMost = new int[2];
    private final Tidepool.Rect[] rollBox = new Tidepool.Rect[2];

    private void openGroup(String id) {
        endNote(true);
        opened = id;
        rolled[0] = rolled[1] = 0;
    }

    private boolean roll(int side, int by) {
        if (rollBox[side] == null || rollMost[side] == 0) return false;
        rolled[side] = Math.max(0, Math.min(rolled[side] + by, rollMost[side]));
        return true;
    }

    private int leftW(Head h) { return h.wide ? Math.min(230, width / 2 - 30) : Math.min(small() ? 160 : LEFT_W, width - 2 * EDGE); }

    /** Opens the next group of the page, or the one before; past either end they all stand together again. */
    private void stepGroup(int by) {
        Head h = head();
        var all = JournalGroup.filled(java.util.stream.Stream.concat(h.left.stream(), h.right.stream())).stream().filter(q -> q.go == null).toList();
        if (all.isEmpty()) return;
        int at = -1;
        for (int i = 0; i < all.size(); i++) if (all.get(i).id.equals(opened)) at = i;
        int to = at < 0 && by < 0 ? all.size() - 1 : at + by;
        openGroup(to < 0 || to >= all.size() ? null : all.get(to).id);
    }

    /** The dark at one side of the picture, gone before the middle. */
    private void side(GuiGraphics g, int from, int to) {
        int step = from < to ? 4 : -4, n = Math.abs(to - from) / 4;
        for (int i = 0; i < n; i++) {
            double at = i / (double) n, a = at < 0.6 ? 0.66 - at / 0.6 * 0.24 : 0.42 * (1 - (at - 0.6) / 0.4);
            int x = from + i * step;
            g.fill(Math.min(x, x + step), 0, Math.max(x, x + step), height, (int) (a * 255) << 24 | 0x120B08);
        }
    }

    private void drawHead(GuiGraphics g, Head h, int room) {
        int w = leftW(h), bottom = wordsY() - 9;
        side(g, 0, w + 65);
        say(g, Tidepool.title(Tidepool.fitTitle(font, h.name, room)), EDGE, 10, BRIGHT, 0);
        say(g, Tidepool.fit(font, h.sub, room), EDGE, 22, DIM);
        int y = COLUMN_Y;
        if (!h.big.isEmpty()) {
            int vw = h.bigValue.isEmpty() ? 0 : font.width(h.bigValue) + 6;
            var lines = font.getSplitter().splitLines(Tidepool.title(h.big), w - vw, net.minecraft.network.chat.Style.EMPTY);
            for (int i = 0; i < lines.size() && i < 3; i++) say(g, Tidepool.title(lines.get(i).getString().trim()), EDGE, y + i * 11, BRIGHT, 0);
            y += (Math.min(3, lines.size()) - 1) * 11;
            if (vw > 0) say(g, Component.literal(h.bigValue), EDGE + w, y + 1, CREAM, 1);
            y += 13;
            if (h.full >= 0) {
                bar(g, EDGE, y, w, 6, h.full, h.bar);
                y += 12;
            }
        }
        int rows = h.left.isEmpty() && h.right.isEmpty() ? 12 : 3;
        for (JournalGroup.Line l : h.then) y = drawLine(g, l, EDGE, y, w, false, rows);
        if (y > COLUMN_Y) y += 9;
        var left = JournalGroup.filled(h.left.stream());
        var right = JournalGroup.filled(h.right.stream());
        rollBox[0] = rollBox[1] = null;
        if (small()) {
            List<JournalGroup> all = new ArrayList<>(left);
            all.addAll(right);
            drawOne(g, all, EDGE, y, w, bottom);
            return;
        }
        drawColumn(g, left, 0, EDGE, y, w, bottom);
        if (right.isEmpty()) return;
        side(g, width, width - RIGHT_W - 65);
        drawColumn(g, right, 1, width - EDGE - RIGHT_W, h.rightY, RIGHT_W, bottom);
    }

    /** A bar with a dark line round it and a light along its top. */
    private static void bar(GuiGraphics g, int x, int y, int w, int h, double full, int colour) {
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, OUTLINE);
        g.fill(x, y, x + w, y + h, TROUGH);
        int f = full <= 0 ? 0 : Math.max(1, (int) Math.round(w * Math.min(1, full)));
        g.fill(x, y, x + f, y + h, colour);
        g.fill(x, y, x + f, y + Math.max(1, h / 4), 0x59FFFFFF);
    }

    /** Lines that stand two by two stand one under another in a group where one of them would be cut short. */
    private void singly(JournalGroup q, int w) {
        int half = (w - 8) / 2;
        if (q.lines.stream().noneMatch(l -> l.beside != null && (font.width(l.text) > room(l, w, false) || font.width(l.beside.text) > room(l.beside, half, false)))) return;
        List<JournalGroup.Line> all = new ArrayList<>();
        for (JournalGroup.Line l : q.lines) {
            all.add(l);
            if (l.beside != null) all.add(l.beside);
            l.beside = null;
        }
        q.brief += all.size() - q.lines.size();
        q.lines.clear();
        q.lines.addAll(all);
    }

    /** One column: its groups with their first few lines, or the one that is open with all of it. */
    private void drawColumn(GuiGraphics g, List<JournalGroup> groups, int side, int x, int y, int w, int bottom) {
        if (groups.isEmpty()) return;
        for (JournalGroup q : groups) singly(q, w);
        JournalGroup open = groups.stream().filter(q -> q.id.equals(opened)).findFirst().orElse(null);
        if (open != null || groups.size() == 1 && groups.get(0).go == null) {
            JournalGroup q = open != null ? open : groups.get(0);
            if (open != null) heading(g, "< " + q.title, q.value, x, y, w, () -> openGroup(null));
            else heading(g, q.title, q.value, x, y, w, null);
            drawAll(g, q, side, x, y + 13, w, bottom);
            return;
        }
        int[] n = JournalGroup.shown(groups, bottom - y, (q, k) -> tall(q, k, w));
        for (int i = 0; i < n.length; i++) {
            JournalGroup q = groups.get(i);
            boolean more = q.go != null || q.lines.size() > n[i];
            for (int k = 0; k < n[i] && !more; k++) more = cut(q.lines.get(k), w);
            if (y + 9 > bottom) return;
            heading(g, q.title + (more ? "  >" : ""), q.value, x, y, w, !more ? null : q.go != null ? q.go : () -> openGroup(q.id));
            int top = y;
            y += 13;
            for (int k = 0; k < n[i]; k++) y = drawLine(g, q.lines.get(k), x, y, w, false, 2);
            y = top + tall(q, n[i], w);
        }
    }

    /** In a small window: the groups' names in rows of words, and the chosen one under them. */
    private void drawOne(GuiGraphics g, List<JournalGroup> groups, int x, int y, int w, int bottom) {
        if (groups.isEmpty()) return;
        for (JournalGroup q : groups) singly(q, w);
        JournalGroup open = groups.stream().filter(q -> q.id.equals(opened)).findFirst().orElse(groups.get(0));
        int wx = x;
        if (groups.size() > 1) {
            for (JournalGroup q : groups) {
                int ww = font.width(q.word);
                if (wx > x && wx + ww > x + w + 40) {
                    wx = x;
                    y += 13;
                }
                var r = new Tidepool.Rect(wx - 3, y - 3, ww + 6, 13);
                boolean on = q == open;
                say(g, q.word, wx, y, on || r.contains(mouseX, mouseY) ? GOLD : DIM);
                if (on) g.fill(wx, y + 10, wx + ww, y + 11, GOLD);
                else links.add(new Link(r, q.go != null ? q.go : () -> openGroup(q.id)));
                wx += ww + 9;
            }
            y += 16;
            if (!open.title.equals(open.word)) {
                heading(g, open.title, open.value, x, y, w, null);
                y += 13;
            }
        } else {
            heading(g, open.title, open.value, x, y, w, null);
            y += 13;
        }
        drawAll(g, open, 0, x, y, w, bottom);
    }

    private void heading(GuiGraphics g, String title, String value, int x, int y, int w, Runnable go) {
        String t = Tidepool.fit(font, title, w - (value.isEmpty() ? 0 : font.width(value) + 6));
        var r = new Tidepool.Rect(x - 2, y - 2, w + 4, 12);
        say(g, t, x, y, go != null && r.contains(mouseX, mouseY) ? BRIGHT : GOLD);
        if (!value.isEmpty()) say(g, Component.literal(value), x + w, y, DIM, 1);
        if (go != null) links.add(new Link(r, go));
    }

    /** Every line of a group, moved by the wheel when there are more than fit. */
    private void drawAll(GuiGraphics g, JournalGroup q, int side, int x, int y, int w, int bottom) {
        int all = 0, room = bottom - y;
        for (var l : q.lines) all += tall(l, w, true, 99) + (l.heading ? 5 : 0);
        rollMost[side] = Math.max(0, all - room);
        rolled[side] = Math.min(rolled[side], rollMost[side]);
        rollBox[side] = new Tidepool.Rect(x - 6, y - 2, w + 10, room + 4);
        int mx = mouseX, my = mouseY, first = links.size();
        if (!rollBox[side].contains(mx, my)) mouseX = mouseY = -9999; // nothing cut off is under the mouse
        g.enableScissor(x - 2, y - 1, x + w + 2, bottom + 1);
        int at = y - rolled[side];
        for (var l : q.lines) {
            if (l.heading) at += 5;
            int h = tall(l, w, true, 99);
            if (at + h >= y && at <= bottom) drawLine(g, l, x, at, w, true, 99);
            at += h;
        }
        g.flush();
        g.disableScissor();
        mouseX = mx;
        mouseY = my;
        for (int i = links.size() - 1; i >= first; i--) if (links.get(i).r().bottom() <= y || links.get(i).r().y() >= bottom) links.remove(i);
        if (rollMost[side] == 0) return;
        int thumb = Math.max(10, room * room / all), top = y + (room - thumb) * rolled[side] / rollMost[side], bx = side == 0 ? x - 6 : x + w + 3;
        g.fill(bx, y, bx + 2, y + room, 0x66140D0B);
        g.fill(bx, top, bx + 2, top + thumb, 0xFFC8B18A);
    }

    /** What stands at the right end of a line. */
    private static String end(JournalGroup.Line l, boolean open) {
        if (!l.value.isEmpty() && (l.full < 0 || open)) return l.value;
        return l.go != null && l.full < 0 && !l.note ? ">" : "";
    }

    /** How much of a line's width is left for its words. */
    private int room(JournalGroup.Line l, int w, boolean open) {
        String end = end(l, open);
        return (l.beside == null ? w : (w - 8) / 2) - (l.pic == null ? 0 : 12) - (l.full < 0 ? 0 : 36) - (end.isEmpty() ? 0 : font.width(end) + 6);
    }

    /** A line's words, in as many rows as they get. */
    private List<String> rows(JournalGroup.Line l, int w, boolean open, int most) {
        int room = Math.max(20, room(l, w, open));
        if (!l.wraps && !open || l.beside != null) return List.of(Tidepool.fit(font, l.text, room));
        List<String> out = new ArrayList<>();
        for (var s : font.getSplitter().splitLines(l.text, room, net.minecraft.network.chat.Style.EMPTY)) out.add(s.getString());
        if (out.isEmpty()) out.add("");
        if (out.size() <= most) return out;
        String last = Tidepool.fit(font, out.get(most - 1) + " " + out.get(most), room);
        out = new ArrayList<>(out.subList(0, most - 1));
        out.add(last);
        return out;
    }

    /** Whether a line doesn't show all it says in a group that isn't open. */
    private boolean cut(JournalGroup.Line l, int w) {
        return l.beside == null && (l.wraps ? rows(l, w, true, 99).size() > 2 : font.width(l.text) > room(l, w, false));
    }

    private int tall(JournalGroup.Line l, int w, boolean open, int most) { return PITCH + 10 * (rows(l, w, open, most).size() - 1); }

    /** How high a group is with its first {@code n} lines and the air under it. */
    private int tall(JournalGroup q, int n, int w) {
        int h = 13;
        for (int i = 0; i < n; i++) h += tall(q.lines.get(i), w, false, 2);
        return h + (n == 0 ? 3 : 9);
    }

    /** Draws a line and returns the y under it. */
    private int drawLine(GuiGraphics g, JournalGroup.Line l, int x, int y, int w, boolean open, int most) {
        var rows = rows(l, w, open, most);
        int h = tall(l, w, open, most), mine = l.beside == null ? w : (w - 8) / 2;
        var r = new Tidepool.Rect(x - 2, y - 2, mine + 4, h);
        boolean hot = r.contains(mouseX, mouseY), lit = hot && l.go != null;
        if (l.pic != null) l.pic.draw(g, x, y - 1);
        int tx = x + (l.pic == null ? 0 : 12), ty = y;
        for (String s : rows) {
            say(g, s, tx, ty, lit ? GOLD : l.colour);
            ty += 10;
        }
        int right = x + mine;
        if (l.full >= 0) {
            bar(g, right - 30, y + 2, 30, 3, l.full, l.bar);
            right -= 36;
        }
        String end = end(l, open);
        if (!end.isEmpty()) say(g, Component.literal(end), right, y, lit ? GOLD : l.value.isEmpty() ? DIM : l.valueColour, 1);
        if (hot) {
            if (l.tip != null) tip = l.tip;
            else if (!open && cut(l, w)) tip = List.of(l.text);
        }
        if (l.go != null) links.add(new Link(r, l.go));
        if (l.note) noteBox = r;
        if (l.beside != null) {
            var other = l.beside;
            l.beside = null;
            drawLine(g, other, x + mine + 8, y, mine, false, 1);
            l.beside = other;
        }
        return y + h;
    }

    /** "Your note" on an entry: pressing it starts typing; Enter keeps it and Esc drops the change. Then the pin. */
    private JournalGroup noteGroup(String key) {
        noteHere = key;
        boolean typing = key.equals(noteKey), pinned = extras().pinned(key);
        String note = extras().note(key);
        var q = new JournalGroup("note", Tidepool.tr("journal.note.title")).word(Tidepool.tr("journal.note.word")).brief(1);
        JournalGroup.Line l;
        if (typing) l = q.words(noteDraft + (net.minecraft.Util.getMillis() / 500 % 2 == 0 ? "_" : " ")).colour(BRIGHT);
        else l = note.isEmpty() ? q.words(PadKeys.type.get().map(b -> Tidepool.tr("journal.note.empty_pad", b)).orElseGet(() -> Tidepool.tr("journal.note.empty"))).colour(FAINT) : q.words(note);
        l.note = true;
        if (typing) q.words(Tidepool.tr(PadKeys.type.get().isPresent() ? "journal.note.typing_pad" : "journal.note.typing", noteDraft.length(), dev.primordia.core.journal.JournalExtras.NOTE_MAX)).colour(DIM);
        else l.go(() -> {
            openGroup("note");
            startNote(key);
        });
        q.words(Tidepool.tr(pinned ? "journal.note.unpin" : "journal.note.pin")).go(() -> togglePin(key));
        return q;
    }

    /** A small tick, or a hollow square for what is still to do. */
    private static JournalGroup.Pic done(boolean done) {
        return (g, x, y) -> {
            if (done) tick(g, x, y, GOOD);
            else {
                g.fill(x + 1, y + 2, x + 7, y + 8, OUTLINE);
                g.fill(x + 2, y + 3, x + 6, y + 7, 0xFF8A7759);
            }
        };
    }

    private static JournalGroup.Pic item(String id) {
        var stack = new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(id)));
        return (g, x, y) -> {
            g.pose().pushPose();
            g.pose().translate(x - 1, y - 1, 0);
            g.pose().scale(11 / 16f, 11 / 16f, 1);
            g.renderItem(stack, 0, 0);
            g.pose().popPose();
        };
    }

    /** A creature's face, small. */
    private JournalGroup.Pic face(dev.primordia.core.genome.Genome body, boolean dark) {
        return (g, x, y) -> faces.draw(g, body.id() + (dark ? " dark" : "") + " small", x + 5, y + 4, 11, (to, cx, cy, size) -> {
            if (dark) com.mojang.blaze3d.systems.RenderSystem.setShaderColor(0.10f, 0.08f, 0.07f, 1f);
            dev.primordia.neoforge.client.ui.CreaturePortrait.face(to, body, cx, cy, size * 5 / 4);
            if (dark) com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        });
    }

    /** A needle towards a place, straight up when it is straight ahead, so it turns as you turn. */
    private static JournalGroup.Pic needle(JournalPages.GoalPlace place) {
        return (g, x, y) -> {
            var player = Minecraft.getInstance().player;
            if (player == null) return;
            double dx = place.x() + 0.5 - player.getX(), dz = place.z() + 0.5 - player.getZ();
            g.pose().pushPose();
            g.pose().translate(x + 4.5f, y + 4.5f, 0);
            g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees((float) Math.toDegrees(Math.atan2(-dx, dz)) - player.getYRot()));
            for (int i = 0; i < 2; i++) {
                int c = i == 0 ? OUTLINE : GOLD, o = 1 - i;
                g.fill(-1 - o, -4 - o, 1 + o, 4 + o, c);
                g.fill(-3 - o, -2 - o, 3 + o, o, c);
            }
            g.pose().popPose();
        };
    }

    // ---- what each page has to say ------------------------------------------------------------------------------------

    /** What is written at the top left and beside the picture, who stands in it and where. */
    private static final class Head {
        String name = "", sub = "";
        /** The one big line, its number, and how full its bar is (-1 for none). */
        String big = "", bigValue = "";
        double full = -1;
        int bar = BAR_GOLD;
        /** A line or two under the bar. */
        final List<JournalGroup.Line> then = new ArrayList<>();
        final List<JournalGroup> left = new ArrayList<>(), right = new ArrayList<>();
        /** The left column has the page to itself. */
        boolean wide;
        /** Where the right column starts. */
        int rightY = COLUMN_Y;
        Act act;
        dev.primordia.core.genome.Genome body;
        boolean dark;
        String part = "";
        JournalScene.Place place;
        /** Something other than a creature that stands in the picture. */
        Hero hero;

        void big(String text, int have, int need) {
            big = text;
            if (need <= 0) return;
            bigValue = Tidepool.number(Math.min(have, need)) + "/" + Tidepool.number(need);
            full = Math.min(1, have / (double) need);
        }

        JournalGroup.Line then(String text) {
            var l = new JournalGroup.Line(text).wraps();
            if (!text.isEmpty()) then.add(l);
            return l;
        }

        JournalGroup left(String id, String title) {
            var q = new JournalGroup(id, title);
            left.add(q);
            return q;
        }

        JournalGroup right(String id, String title) {
            var q = new JournalGroup(id, title);
            right.add(q);
            return q;
        }
    }

    private static JournalGroup.Line stat(String icon, String label, String value) {
        return new JournalGroup.Line(label).icon(icon).value(value);
    }

    private static List<JournalGroup.Line> statLines(dev.primordia.core.part.Stats st) {
        String[] v = statValues(st);
        List<JournalGroup.Line> out = new ArrayList<>();
        for (int i = 0; i < v.length; i++) out.add(stat(STAT_ICON[i], Tidepool.tr("stat." + STAT_ICON[i]), v[i]));
        return out;
    }

    /** What each ability does. */
    private static void abilities(JournalGroup q, java.util.Collection<String> ids, boolean keys) {
        for (String a : ids.stream().sorted().toList()) {
            var ab = dev.primordia.core.companion.Abilities.REGISTRY.get(a).orElse(null);
            String text = (ab != null ? ab.name() : a.substring(a.indexOf(':') + 1).replace('_', ' ')) + ": " + (ab != null ? ab.description() : "");
            if (keys) for (var act : dev.primordia.core.companion.Abilities.active())
                if (act.requires.equals(a) && act.key < ABILITY_KEY.length)
                    text += " " + Tidepool.tr("journal.parts.unlocks", act.displayName, ClientJournal.keyName(ABILITY_KEY[act.key]));
            q.words(text).pic((g, x, y) -> Tidepool.gem(g, "coral", x, y + 2));
        }
    }

    private static int standing(Reputation.Band b) {
        return switch (b) { case ALLIED, FRIENDLY -> GOOD; case WARY -> GOLD; case HOSTILE -> BAD; case NEUTRAL -> CREAM; };
    }

    /** A relation from -100 to 100 as the big line. */
    private static void relation(Head h, String text, int n) {
        h.big = text;
        h.bigValue = (n > 0 ? "+" : "") + n;
        h.full = Math.abs(n) / 100.0;
        h.bar = n < 0 ? BAR_BAD : BAR_GOLD;
    }

    /** The one row of words, with the way into the search at its end. */
    private void drawWords(GuiGraphics g) {
        int y = wordsY(), gap = 12, all = 0;
        var words = words();
        for (Word w : words) all += font.width(w.label());
        if (all + gap * (words.size() - 1) > width - 2 * EDGE - 16) gap = 6;
        if (all + gap * (words.size() - 1) > width - 2 * EDGE - 16) gap = 4;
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
            case SPECIES -> Tidepool.tr("journal.species.filter." + speciesFilter.id) + ", " + Tidepool.tr("journal.count", knownCount(), catalogue().size()) + " >";
            case PARTS -> (slotFilter.isEmpty() ? Tidepool.tr("journal.parts.filter.all") : slotName(slotFilter)) + ", " + Tidepool.tr("journal.count", snap.progress().partsFound(), snap.progress().partsTotal()) + " >";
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

    /** The group of the open chapter whose lessons are listed, by its id; null when all are folded. The open lesson's own at first. */
    private String unfolded;

    /** A row of the Guide's list: a lesson, by its place in the whole Guide, or a group's heading (-1). */
    private record GuideRow(JournalGuide.Group group, int lesson) {}

    /** The list as it stands: every group's heading, with the lessons of the unfolded one under it. A short chapter is only its lessons. */
    private List<GuideRow> guideRows() {
        var item = guideItems().get(Math.min(selected, guideItems().size() - 1));
        var chapter = JournalGuide.CHAPTERS.stream().filter(c -> c.id().equals(item.chapter())).findFirst().orElseThrow();
        List<GuideRow> out = new ArrayList<>();
        int at = guideItems().indexOf(lessons().get(0));
        for (var group : chapter.groups()) {
            if (chapter.grouped()) out.add(new GuideRow(group, -1));
            if (!chapter.grouped() || group.id().equals(unfolded)) for (int i = 0; i < group.pages().size(); i++) out.add(new GuideRow(group, at + i));
            at += group.pages().size();
        }
        return out;
    }

    /** The row a lesson is on: its group's heading while that is folded. */
    private int rowOf(int lesson) {
        var rows = guideRows();
        String group = JournalGuide.groupOf(guideItems().get(lesson).page());
        int heading = 0;
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).lesson() == lesson) return i;
            if (rows.get(i).lesson() < 0 && rows.get(i).group().id().equals(group)) heading = i;
        }
        return heading;
    }

    /** Moves the list as little as it takes to show these rows, the first above all. */
    private void showRows(int first, int last) {
        if (last >= listAt + listFit) listAt = last - listFit + 1;
        if (first < listAt) listAt = first;
    }

    /** Lists a group's lessons in place of the last one's, or folds it again. The lesson that is open stays open. */
    private void unfold(JournalGuide.Group group) {
        boolean fold = group.id().equals(unfolded);
        unfolded = fold ? null : group.id();
        var rows = guideRows();
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).lesson() < 0 && rows.get(i).group().equals(group)) {
            showRows(i, fold ? i : i + group.pages().size());
            return;
        }
    }

    private static String chapterTitle(String id) {
        return Tidepool.tr("journal.guide.chapter." + id);
    }

    /** A lesson of your stage's chapter that you haven't done or opened yet. */
    private boolean isNewLesson(String id) {
        return isNew(dev.primordia.core.civ.CivTopics.key(id)) || JournalGuide.chapterOf(id).equals(currentChapter()) && !snap.lessonsDone().contains(id) && !seenLessons.contains(id)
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

    private static final int LIST_Y = 38, LIST_W = 118;

    /** Whether a lesson's words are up in place of what its scene says, and which paragraph; kept while the game runs. */
    private static boolean reading;
    private int paragraph;

    /** A lesson's words, a short paragraph at a time; a chapter's first lesson starts with what the chapter is about. */
    private List<String> paragraphs(GuideItem it, boolean first) {
        JournalGuide.Page p = JournalGuide.page(it.page());
        List<String> out = new ArrayList<>();
        if (first) out.add(Tidepool.tr("journal.guide.chapter." + it.chapter() + ".about"));
        for (int i = 0; i < p.paragraphs().size(); i++) {
            String key = "primordia.ui.journal.guide." + p.id() + "." + i;
            out.add(ClientJournal.guideText(net.minecraft.client.resources.language.I18n.exists(key) ? net.minecraft.client.resources.language.I18n.get(key) : p.paragraphs().get(i)));
            if (i == 0 && p.id().equals("grand_acts")) ownActs().ifPresent(out::add);
        }
        return out;
    }

    /** The grand acts this player's own earlier lives bring their town, by name. */
    private java.util.Optional<String> ownActs() {
        var marks = java.util.Arrays.stream(dev.primordia.core.lineage.LineageRules.Mark.values())
                .filter(m -> snap.lineage().stream().anyMatch(r -> r.id().equals(m.stage) && r.mark().equals(m.displayName))).toList();
        String names = dev.primordia.core.civ.act.GrandActRules.given(marks).stream().map(a -> dev.primordia.neoforge.civ.act.GrandActs.name(a).getString())
                .collect(java.util.stream.Collectors.joining(", "));
        return names.isEmpty() ? java.util.Optional.empty() : java.util.Optional.of(Tidepool.tr("journal.guide.grand_acts.own", names));
    }

    /** The scene of the lesson that is open, if it has one and there is room to act it. */
    private java.util.Optional<dev.primordia.core.journal.JournalScenes.Scene> acted(String page) {
        return small() ? java.util.Optional.empty() : dev.primordia.core.journal.JournalScenes.forPage(page);
    }

    private boolean reads(GuideItem it) { return reading || acted(it.page()).isEmpty(); }

    /** On to the next paragraph or back one; false at either end. */
    private boolean turnPage(int by) {
        var it = guideItems().get(Math.min(selected, guideItems().size() - 1));
        int n = paragraphs(it, lessonAt() == 0).size();
        if (!reads(it)) {
            if (by > 0) reading = true;
            return by > 0;
        }
        if (paragraph + by < 0 || paragraph + by >= n) return false;
        paragraph += by;
        return true;
    }

    /** The chapter's lessons down the left; beside them the lesson, acted on the beach or read a paragraph at a time. */
    private void drawGuide(GuiGraphics g) {
        var item = guideItems().get(Math.min(selected, guideItems().size() - 1));
        String id = item.page();
        var lessons = lessons();
        int n = lessons.size(), room = small() ? 96 : LIST_W, at = lessonAt();
        var scene = acted(id);
        boolean reads = reads(item);
        // What can be done here: read it all, or go back to the scene, and what belongs to this lesson alone.
        int right = width - EDGE;
        if (scene.isPresent()) right = plaque(g, Tidepool.tr(reads ? "journal.act.scene" : "journal.act.read"), right, () -> {
            reading = !reading;
            paragraph = 0;
        }) - GAP;
        if (id.equals("squad_upgrades") || id.equals("recruits")) right = plaque(g, Tidepool.tr("troops.all"), right, TroopScreen::openAll) - GAP;
        else if (id.equals("shipyard")) right = plaque(g, Tidepool.tr(shipAgain ? "journal.guide.shipyard.again" : "journal.guide.shipyard.replay"), right, () -> {
            shipAgain = true;
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.voyage.VoyagePayloads.Yard(
                    net.minecraft.core.BlockPos.ZERO, net.minecraft.Util.NIL_UUID, "learn", "again", 0));
        }) - GAP;
        side(g, 0, room + 90);
        int x0 = EDGE + room + 14, w = width - EDGE - x0;
        say(g, Tidepool.title(Tidepool.fitTitle(font, chapterTitle(item.chapter()), right - EDGE - 6)), EDGE, 10, BRIGHT, 0);
        int done = (int) lessons.stream().filter(i -> snap.lessonsDone().contains(i.page())).count();
        say(g, Tidepool.fit(font, JournalGuide.LOOK_UP.contains(item.chapter()) ? Tidepool.tr("journal.guide.pages", n) : chapterLater(item.chapter())
                ? Tidepool.tr("journal.guide.lessons_later", n) : Tidepool.tr("journal.guide.lessons", n, done), right - EDGE - 6), EDGE, 22, DIM);
        drawLessons(g, room);
        String title = Tidepool.tr("journal.guide." + id + ".title");
        if (reads) {
            // Dark behind the words, not a sheet: the picture goes on under them.
            g.fillGradient(0, LIST_Y - 6, width, LIST_Y + 60, 0x00120B08, 0x8C120B08);
            g.fillGradient(0, LIST_Y + 60, width, wordsY() - 8, 0x8C120B08, 0x00120B08);
            int tw = Math.min(w, 270), tx = small() ? x0 : x0 + (w - tw) / 2;
            say(g, Tidepool.title(Tidepool.fitTitle(font, title, tw)), tx, LIST_Y, GOLD, 0);
            var all = paragraphs(item, at == 0);
            paragraph = Math.max(0, Math.min(paragraph, all.size() - 1));
            int y = sayWrapped(g, all.get(paragraph), tx, LIST_Y + 16, tw, CREAM, 0, 12) + 6;
            for (int i = 0; i < all.size() && all.size() > 1; i++) {
                int to = i;
                dot(g, tx + i * 8, y, i == paragraph, () -> paragraph = to);
            }
            String next = Tidepool.tr(paragraph + 1 < all.size() ? "journal.guide.more" : "journal.guide.next");
            if (paragraph + 1 < all.size() || selected + 1 < guideItems().size()) {
                int nw = font.width(next);
                var r = new Tidepool.Rect(tx + tw - nw - 3, y - 3, nw + 6, 13);
                say(g, Component.literal(next), tx + tw, y, r.contains(mouseX, mouseY) ? GOLD : BRIGHT, 1);
                links.add(new Link(r, () -> { if (!turnPage(1)) moveTo(selected + 1); }));
            }
        }
        scene.ifPresent(s -> drawScene(g, s, x0, w, title, !reads));
    }

    /** One of the small squares that say how many there are and which is up. */
    private void dot(GuiGraphics g, int x, int y, boolean on, Runnable go) {
        g.fill(x, y, x + 6, y + 6, OUTLINE);
        g.fill(x + 1, y + 1, x + 5, y + 5, on ? GOLD : 0xFF6B5B45);
        links.add(new Link(new Tidepool.Rect(x - 1, y - 3, 8, 12), go, true));
    }

    /** The chapter's list down the left: its groups, one of them unfolded, or in a short chapter only its lessons. */
    private void drawLessons(GuiGraphics g, int room) {
        var rows = guideRows();
        int n = rows.size();
        listFit = Math.max(1, (wordsY() - 6 - LIST_Y) / 11);
        listAt = Math.max(0, Math.min(listAt, n - listFit));
        for (int k = listAt; k < n && k < listAt + listFit; k++) {
            var row = rows.get(k);
            int y = LIST_Y + (k - listAt) * 11;
            var r = new Tidepool.Rect(EDGE - 3, y - 2, room + 6, 11);
            if (row.lesson() < 0) drawGroup(g, row.group(), r, y, room);
            else drawLesson(g, row, r, y, room);
        }
        if (n > listFit) {
            int track = wordsY() - 8 - LIST_Y, thumb = Math.max(8, track * listFit / n), top = LIST_Y + (track - thumb) * listAt / (n - listFit);
            g.fill(3, LIST_Y, 5, LIST_Y + track, 0x66140D0B);
            g.fill(3, top, 5, top + thumb, 0xFFC8B18A);
        }
    }

    /** A group's heading: gold when the open lesson is in it, with how many lessons it has. */
    private void drawGroup(GuiGraphics g, JournalGuide.Group group, Tidepool.Rect r, int y, int room) {
        String chapter = guideItems().get(selected).chapter();
        boolean open = group.id().equals(unfolded), here = group.pages().contains(guideItems().get(selected).page()), hot = r.contains(mouseX, mouseY);
        int ink = here ? GOLD : hot ? BRIGHT : CREAM, right = EDGE + room;
        // An arrow: down when unfolded, to the right when folded.
        for (int i = 0; i < 3; i++) {
            if (open) g.fill(EDGE + i, y + 2 + i, EDGE + 5 - i, y + 3 + i, ink);
            else g.fill(EDGE + 1 + i, y + 1 + i, EDGE + 2 + i, y + 6 - i, ink);
        }
        String count = String.valueOf(group.pages().size());
        boolean goal = group.pages().contains(snap.goal().lesson()), done = snap.lessonsDone().containsAll(group.pages()), fresh = group.pages().stream().anyMatch(this::isNewLesson);
        say(g, Tidepool.fit(font, Tidepool.tr("journal.guide.group." + chapter + "." + group.id()), room - 9 - 22), EDGE + 9, y, ink);
        say(g, Component.literal(count), right - 11, y, FAINT, 1);
        // What its folded lessons would show.
        if (!open && goal) Tidepool.gem(g, "dna", right - 7, y);
        else if (done) tick(g, right - 8, y - 1, GOOD);
        else if (!open && fresh) newDot(g, right - 6, y + 1);
        links.add(new Link(r, () -> unfold(group), true));
    }

    private void drawLesson(GuiGraphics g, GuideRow row, Tidepool.Rect r, int y, int room) {
        String p = guideItems().get(row.lesson()).page();
        boolean on = row.lesson() == selected, was = snap.lessonsDone().contains(p), goal = p.equals(snap.goal().lesson()), hot = r.contains(mouseX, mouseY);
        int left = row.group().id().isEmpty() ? EDGE : EDGE + 9, x = on ? left + 5 : left, right = EDGE + room;
        if (on) g.fill(left, y + 1, left + 2, y + 6, GOLD);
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
        if (!on) links.add(new Link(r, () -> moveTo(row.lesson()), true));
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
    private void drawScene(GuiGraphics g, dev.primordia.core.journal.JournalScenes.Scene scene, int x, int w, String title, boolean says) {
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

        if (!says) return;
        // What it shows, over their heads.
        String cap = sceneText(scene.page(), sceneStep, "caption", step.caption()), sub = sceneText(scene.page(), sceneStep, "sub", step.sub());
        int tw = Math.min(w, 260), lines = font.split(FormattedText.of(cap), tw).size() + font.split(FormattedText.of(sub), tw).size();
        int y = Math.max(LIST_Y, gy - 98 - lines * 10);
        say(g, Tidepool.title(Tidepool.fitTitle(font, title, w)), mid, y, GOLD, 0.5);
        y = sayWrapped(g, cap, mid, y + 14, tw, BRIGHT, 0.5, 9);
        sayWrapped(g, sub, mid, y + 1, tw, DIM, 0.5, 9);
        for (int i = 0; i < n; i++) {
            int to = i;
            dot(g, mid - n * 4 + i * 8, gy + 14, i == sceneStep, () -> goToStep(to, true));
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

    // ---- the bodies worn: how the creature changed ----------------------------------------------------------------

    // ---- Records: the player's totals and the species that stand out ---------------------------------------------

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
            int at = i;
            StringBuilder gave = new StringBuilder();
            var q = new JournalGroup("", "");
            for (var x : r.gifts()) gift(q, r, x);
            for (var l : q.lines) gave.append(' ').append(l.text).append(l.text.endsWith(".") ? "" : ".");
            add.accept(new dev.primordia.core.journal.JournalSearch.Item(dev.primordia.core.journal.JournalSearch.Kind.LINEAGE, String.valueOf(i), r.mark(),
                    r.stage() + ". " + r.detail() + "." + gave), () -> {
                life = at;
                select(Tab.LINEAGE, PAST_ROW);
            });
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
        for (var e : tabs().contains(Tab.RULERS) ? ClientJournal.rulers().shelf() : List.<RulersPage.Entry>of()) {
            String id = e.id();
            if (e instanceof RulersPage.Realm r) add.accept(new dev.primordia.core.journal.JournalSearch.Item(dev.primordia.core.journal.JournalSearch.Kind.REALM, id, r.name(),
                    r.places().stream().map(RulersPage.Place::name).collect(java.util.stream.Collectors.joining(", "))), () -> showRuler(id));
            else if (e instanceof RulersPage.Leader l) add.accept(new dev.primordia.core.journal.JournalSearch.Item(dev.primordia.core.journal.JournalSearch.Kind.LEADER, id, l.name(),
                    leads(l) + ", " + l.city() + ". " + l.species() + ", " + l.temper() + ". " + Tidepool.bandName(l.relation())), () -> showRuler(id));
        }
        var cards = JournalCatalogue.all();
        for (var c : cards) add.accept(new dev.primordia.core.journal.JournalSearch.Item(dev.primordia.core.journal.JournalSearch.Kind.BUILT, c.id(), JournalCatalogue.name(c), JournalCatalogue.sub(c)),
                () -> select(Tab.CATALOGUE, JournalCatalogue.rowOf(c)));
        var lines = snap.chronicle();
        for (int i = lines.size() - 1; i >= 0; i--) { // newest first, so equal hits list the latest on top
            var e = lines.get(i);
            Runnable to = chronicleGo(e);
            add.accept(new dev.primordia.core.journal.JournalSearch.Item(dev.primordia.core.journal.JournalSearch.Kind.CHRONICLE, String.valueOf(i), chronicleText(e),
                    Tidepool.tr("journal.chronicle.day", e.day() + 1)), to != null ? to : () -> select(Tab.LINEAGE, CHRONICLE_ROW));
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

    /** "just now", "4 min ago", "2 h ago". */
    private static String ago(long ms) {
        long min = ms / 60_000L;
        if (min < 1) return Tidepool.tr("journal.news.now");
        if (min < 60) return Tidepool.tr("journal.news.min", min);
        return Tidepool.tr("journal.news.hours", min / 60);
    }

    // ---- your tribe or town, and the planets ----------------------------------------------------------------------

    /** A won rival's state as words: "Won", or a held city's kind ("Befriended"). */
    private static String homeState(String state) {
        if (state.equals("won")) return Tidepool.tr("journal.road.rival.won");
        return dev.primordia.core.civ.rival.HeldKind.byId(state).map(k -> k.displayName).orElse(state);
    }

    // ---- what you built and met -------------------------------------------------------------------------------------

    /** For {@link CatalogueShots}: the card on this row. */
    void devCatalogue(int row) { devOpen(Tab.CATALOGUE, row, null); }

    /** For {@link DevShots}: this row of the species. */
    void devSpecies(int row) { devOpen(Tab.SPECIES, row, null); }

    /** For {@link DevShots}: this row of the badges. */
    void devShow(int row) { devOpen(Tab.DEEDS, row, null); }

    /** For {@link JournalShots}: the Guide's row of the lesson with this id. */
    static int devLesson(String id) {
        for (int i = 0; i < LESSONS.size(); i++) if (LESSONS.get(i).page().equals(id)) return i;
        return 0;
    }

    /** For {@link JournalShots}: anything there is, with this group of it open, or none; "read" reads a lesson. */
    void devOpen(Tab t, int row, String group) {
        select(t, row);
        reading = "read".equals(group);
        openGroup(group);
    }

    private static int badgesHeld() {
        int n = 0;
        var counts = ShipClient.deeds().counts();
        for (int i = 0; i < counts.size() && i < Badges.ALL.size(); i++) if (Badges.ALL.get(i).tier(counts.get(i)) > 0) n++;
        return n;
    }

    // ---- you ---------------------------------------------------------------------------------------------------

    static final String[] STAT_ICON = {"health", "speed", "attack", "armour", "senses", "jump"};

    /** "the Reed skitter, 84 blocks north-east", from where you stand now. */
    private String placeLine(JournalPages.GoalPlace place) {
        var player = Minecraft.getInstance().player;
        if (player == null) return place.what();
        double dx = place.x() + 0.5 - player.getX(), dz = place.z() + 0.5 - player.getZ();
        int dist = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
        if (dist < 4) return Tidepool.tr("journal.goal.here", place.what());
        return Tidepool.tr("journal.goal.where", place.what(), dist, Tidepool.tr("journal.dir." + JournalPages.GoalPlace.heading(dx, dz).replace('-', '_')));
    }

    /** "Tribe" for "tribe", from the stage list. */
    private static String stageTitle(String id) {
        return Stage.byId(id).map(Stage::title).orElse(Stage.NONE.equals(id) ? Stage.byId(Stage.CREATURE).orElseThrow().title() : id);
    }

    // ---- text and colours ------------------------------------------------------------------------------------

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
