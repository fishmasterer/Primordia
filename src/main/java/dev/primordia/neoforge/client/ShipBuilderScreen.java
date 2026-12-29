package dev.primordia.neoforge.client;

import dev.primordia.core.civ.vehicle.PadCamera;
import dev.primordia.core.genome.PaintColours;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ship.FirstShip;
import dev.primordia.core.voyage.ship.HangarBay;
import dev.primordia.core.voyage.ship.Lines;
import dev.primordia.core.voyage.ship.ModuleKind;
import dev.primordia.core.voyage.ship.ModuleVariant;
import dev.primordia.core.voyage.ship.Modules;
import dev.primordia.core.voyage.ship.PowerSystem;
import dev.primordia.core.voyage.ship.RoomKind;
import dev.primordia.core.voyage.ship.ShipClass;
import dev.primordia.core.voyage.ship.ShipCost;
import dev.primordia.core.voyage.ship.ShipGoals;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;
import dev.primordia.core.voyage.ship.ShipPalettes;
import dev.primordia.core.voyage.ship.ShipReasons;
import dev.primordia.core.voyage.ship.ShipStats;
import dev.primordia.core.voyage.ship.Snap;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.client.ui.Board;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntConsumer;

/**
 * The Shipyard's screen: the ship stands in its hangar ({@link ShipHangar}), with a bar over it and a bar under it and nothing else. The four words
 * along the top, Parts, Ship, Paint and Check, each open one panel at the right, and the ship moves over for it. Along the foot is what the ship can
 * do, and the few keys that do something just now.
 *
 * <p>Parts goes from the kinds of parts to a list of one kind; pointing at one shows at the foot what it would change. One that is taken up is put on
 * the ship by a click where it glows gold, with what it asks for on a card at the left. A click on the ship picks a part, and a card says what it is.
 * Check numbers what is wrong, on the panel and on the ship, and mends it where it can. Esc always goes one step back.
 */
public final class ShipBuilderScreen extends ShipEditorScreen {
    /** What the right side can be open on. */
    private enum Place {
        PARTS, SHIP, PAINT, CHECK, BUILD;

        String title() {
            return Tidepool.tr("voyage.editor.place." + name().toLowerCase(Locale.ROOT));
        }
    }

    /** What can lie over it all until the next click. */
    private enum Popup { VIEW, KEYS, NUMBER }

    /** One of the keys along the foot; without anything to run it only says what the mouse does. */
    private record Hint(String key, String text, @Nullable Runnable run) {
        double wide() {
            return Fine.keyWide(key) + 3 + Tidepool.font().width(text);
        }
    }

    /** A kept palette on the panel, by its slot. */
    private record Kept(int slot) {}

    private static final double TOP = 25, PANEL = 178, HAND = 166, IN = 8, HEAD = 30, TELLS = 78;
    private static final int BAR = 0xE1100B0A, COPPER = 0xFFC88A5A, LIT = 0x46FFD870, DARK = 0x60000000, LINE = 0x6EC8B18A, RED = 0xFFC84030, AMBER = 0xFFB88020, WARM = 0xFFFFC860;
    /** What the last column of a list shows. */
    private static final Map<Sort, String> MAIN = new EnumMap<>(Map.of(Sort.COCKPITS, "seats", Sort.REACTORS, "make", Sort.DRIVES, "ring", Sort.ENGINES, "thrust", Sort.ENERGY, "energy",
            Sort.HOLDS, "cargo", Sort.GEAR, "carry", Sort.SHIELDS, "shield", Sort.HULL, "hull"));
    /** Where to look for what changes a number. */
    private static final Map<ShipReasons.Number, Sort> FROM = new EnumMap<>(Map.of(ShipReasons.Number.MASS, Sort.GEAR, ShipReasons.Number.HULL, Sort.HULL, ShipReasons.Number.SHIELD, Sort.SHIELDS,
            ShipReasons.Number.CARGO, Sort.HOLDS, ShipReasons.Number.SEATS, Sort.COCKPITS, ShipReasons.Number.TANK, Sort.ENERGY, ShipReasons.Number.REACH, Sort.DRIVES,
            ShipReasons.Number.SPEED, Sort.ENGINES, ShipReasons.Number.TURN, Sort.ENGINES));

    @Nullable private Place place;
    /** The kind of parts that is listed, or null for all the kinds. */
    @Nullable private Sort listed;
    @Nullable private Popup popup;
    private ShipReasons.Number about = ShipReasons.Number.MASS;

    private final ShipHangar hangarBay = new ShipHangar();
    private final Board panel = new Board(), card = new Board(), over = new Board();
    /** Where the boards that are shown lie, with their edges: x, y, across and down. */
    @Nullable private double[] panelBox, cardBox, overBox, guideBox;
    private String panelTitle = "", panelRight = "";
    private boolean panelBack;
    private double footHigh = 41;
    private boolean stacked;
    private final double[][] figureAt = new double[ShipReasons.Number.values().length][];
    private final List<Hint> dull = new ArrayList<>();
    private final List<Double> dullAt = new ArrayList<>();
    private HangarBay.Free free = new HangarBay.Free(0, 0, 1, 1);
    private final Map<Place, Tab> places = new EnumMap<>(Place.class);
    @Nullable private EditBox searchBox;
    @Nullable private GuiEventListener keysTo;
    /** The letter of the key that opened the search box is still to come, and isn't for it. */
    private boolean notTyped;
    /** Whether a click that began on nothing puts the panel away. */
    private boolean closes, onFigure;
    /** The last note was good news. */
    private boolean glad;
    // The colour that is being mixed.
    private double hue, full, bright;
    private int mixed = -1;

    public ShipBuilderScreen(VoyagePayloads.ShipEditor msg) {
        super(msg);
        home = yaw = HangarBay.HOME;
        pitch = 15;
        turned = true;
    }

    // ---- going from place to place --------------------------------------------------------------------------------

    /** Opens a place, or with null, or the one that is open, puts it away. */
    private void go(@Nullable Place to) {
        popup = null;
        if (to == place) to = null;
        if (paintSlot >= 0) {
            place = to;
            closePaint();
        }
        drop();
        if (to != Place.PAINT) {
            selected = null;
            beltSlot = -1;
            chosen.clear();
        }
        goal = null;
        goals = searching = naming = false;
        searched = "";
        listed = null;
        lookAt = null;
        panel.top();
        Tidepool.click();
        if (to == Place.PAINT) {
            openPaint(0);
            return;
        }
        place = to;
        if (to == Place.CHECK) pinTo(0);
        rebuildWidgets();
    }

    @Override
    void open(Shelf gr) {
        group = gr;
        listed = (Sort) gr;
        toParts(null, false);
    }

    @Override
    void want(@Nullable ShipGoals.Goal g) {
        listed = null;
        toParts(g, false);
    }

    private void toParts(@Nullable ShipGoals.Goal g, boolean ask) {
        if (paintSlot >= 0) closePaint();
        drop();
        selected = null;
        beltSlot = -1;
        chosen.clear();
        popup = null;
        place = Place.PARTS;
        goal = g;
        goals = ask;
        searching = false;
        searched = "";
        panel.top();
        Tidepool.click();
        rebuildWidgets();
    }

    /** To all the kinds, with the keys in the search box. */
    @Override
    void search() {
        listed = null;
        toParts(null, false);
        toKeys(searchBox);
    }

    /** Gives something the keys, and gives them back to it after a click on what is no longer there. */
    private void toKeys(@Nullable GuiEventListener to) {
        keysTo = to;
        setFocused(to);
    }

    private boolean lists() {
        return place == Place.PARTS && paintSlot < 0 && !goals && (listed != null || goal != null || !searched.isBlank());
    }

    /** One step back. Returns whether there was one, and not just the whole screen left to leave. */
    private boolean back() {
        if (popup != null) {
            popup = null;
            rebuildWidgets();
        } else if (paintSlot >= 0) closePaint();
        else if (carried != null || proposal != null || step != null || selected != null || beltSlot >= 0 || !chosen.isEmpty()) {
            lookAt = null;
            unpick();
        } else if (place == Place.PARTS && (listed != null || goal != null || goals || !searched.isBlank())) {
            listed = null;
            toParts(null, false);
        } else if (place != null) go(null);
        else return false;
        return true;
    }

    private void pinTo(int i) {
        pinOn = i;
        pinAsked = true;
        pinnedFor = null;
        lookOver();
    }

    /** On Check the first thing on the list is always chosen; elsewhere nothing is offered. */
    @Override
    boolean advises() {
        return true;
    }

    @Override
    boolean pins() {
        return place == Place.CHECK && super.pins();
    }

    @Override
    void next() {
        lookOver();
        if (place != Place.CHECK) {
            if (paintSlot >= 0) closePaint();
            unpick();
            place = Place.CHECK;
            panel.top();
            toProblem(0);
        } else if (!issues().isEmpty()) toProblem((pinOn + 1) % issues().size());
    }

    /** Chooses one of the things that are wrong, and turns the view to it. */
    private void toProblem(int i) {
        popup = null;
        unpick();
        pinTo(i);
        Tidepool.click();
        if (pinned != null && pinned.where() != null) face(pinned.where());
        rebuildWidgets();
    }

    @Override
    void like(ShipEditorScreen old) {
        super.like(old);
        if (!(old instanceof ShipBuilderScreen b)) return;
        place = b.place == Place.PAINT ? null : b.place;
        listed = b.listed;
        yaw = b.yaw;
        pitch = b.pitch;
    }

    @Override
    ShipEditorScreen anew() {
        super.anew();
        place = Place.PARTS;
        listed = Sort.SHIPS;
        return this;
    }

    // ---- the ship in the hand -------------------------------------------------------------------------------------

    @Override
    void press(Entry e, double mx, double my) {
        if (usable(e) || e.ship() != null) pick(e, mx, my);
        else {
            Tidepool.click();
            say(e.own() != null ? Tidepool.tr("voyage.hangar.tip.full") : howFound(e, unlock(e)));
        }
    }

    @Override
    void pick(Entry e, double mx, double my) {
        super.pick(e, mx, my);
        if (e.module() == null && e.tool() == null) { // a whole ship: it has the screen
            hangarBay.anew();
            down = false;
            place = null;
            listed = null;
            rebuildWidgets();
        }
    }

    @Override
    void carry(Entry e) {
        super.carry(e);
        if (e.module() != null) Snap.best(design, e.module()).ifPresent(this::face);
    }

    /** Takes a part off the ship to put it somewhere else. */
    private void move(Placed p) {
        Entry e = Entry.of(p.id());
        drop();
        carried = e;
        lifted = p;
        turn = p.turn();
        flip = p.flip();
        Tidepool.click();
        rebuildWidgets();
    }

    @Override
    void place(Placed at) {
        String what = carried.title();
        boolean new_ = lifted == null;
        super.place(at);
        if (!new_ || carried != null) return;
        selected = null;
        done(what);
    }

    @Override
    void accept() {
        String what = proposal.module() == null ? "" : Entry.of(proposal.module()).title();
        super.accept();
        if (!what.isEmpty()) done(what);
    }

    /** Something new is on the ship, which is shown with nothing beside it. */
    private void done(String what) {
        if (place == Place.PARTS) {
            place = null;
            listed = null;
            goal = null;
            searched = "";
        }
        say(Tidepool.tr("voyage.editor.put_on", what));
        glad = true;
        rebuildWidgets();
    }

    /** A tool is on the belt at once: there is nowhere else it could go. */
    @Override
    void fit(ShipPart t, int at) {
        super.fit(t, at);
        if (!design.belt().contains(t) || !note.isEmpty()) return;
        beltSlot = -1;
        done(t.title);
    }

    @Override
    void say(String s) {
        super.say(s);
        glad = false;
    }

    /** The part that is picked made the next mark of its line that is the player's and fits where it stands. */
    private void nextMark(Placed p) {
        List<String> all = Lines.of(p.id()).isEmpty() ? List.of() : Lines.marks(p.id());
        for (int i = 1; i < all.size(); i++) {
            String id = all.get((all.indexOf(p.id()) + i) % all.size());
            if (!unlock(Entry.of(id)).isEmpty()) continue;
            ShipLayout to = design.swap(p, id).orElse(null);
            Placed twin = twin(p);
            if (to != null && twin != null) to = to.swap(twin, id).orElse(null);
            if (to == null) continue;
            Placed now = to.at(p.x(), p.y(), p.z()).orElse(null);
            Tidepool.click();
            change(to);
            selected = now;
            rebuildWidgets();
            return;
        }
        say(Tidepool.tr("voyage.editor.no_mark"));
    }

    private static boolean ranked(String id) {
        return !Lines.of(id).isEmpty() && Lines.marks(id).size() > 1;
    }

    private static String markOf(String id) {
        List<String> all = Lines.marks(id);
        return Tidepool.tr("voyage.editor.mark_of", all.indexOf(id) + 1, all.size());
    }

    /** Swings round to where a part is seen best, without going nearer. */
    private void face(Placed p) {
        look(p);
        lookAt = null;
        zoomTarget = 1;
    }

    /** The hangar shows the ship as it stands in the world. */
    @Override
    float near(float yaw, float pitch, float x, float y, float z) {
        double[] out = new PadCamera(0, 0, 0, 0).out(yaw, pitch);
        return (float) (out[0] * x * ShipLayout.ACROSS + out[1] * y * ShipLayout.UP + out[2] * z * ShipLayout.ACROSS);
    }

    @Override
    void fill() {
        shelf.clear();
        if (lists()) {
            if (listed != null) group = listed;
            shelf.addAll(entries());
        }
    }

    @Nullable
    @Override
    Entry told(int mouseX, int mouseY) {
        if (carried != null) return carried;
        if (proposal != null && proposal.module() != null) return Entry.of(proposal.module());
        return popup != null ? null : pointed(mouseX, mouseY);
    }

    /** The part on the list under the mouse, or where the keys are. */
    @Nullable
    private Entry pointed(double mx, double my) {
        if (!lists()) return null;
        Board.Item i = panel.over(mx, my);
        if (i == null) i = panel.focused();
        return i != null && i.key instanceof Entry e ? e : null;
    }

    // ---- laying it out --------------------------------------------------------------------------------------------

    @Override
    void buildPaintPicker() {
        build();
    }

    @Override
    void build() {
        if (paintSlot >= 0) place = Place.PAINT;
        else if (place == Place.PAINT) place = null;
        stacked = w < 560;
        footHigh = stacked ? 51 : 41;
        barY = px(h - footHigh);
        searchBox = null;
        panel.visible = card.visible = over.visible = false;
        panelBox = cardBox = overBox = null;
        lookOver();
        tops();
        fill();
        if (carried != null || proposal != null) handCard();
        else if (paintSlot >= 0) showPanel();
        else if (selected != null || chosen.size() > 1) pickedCard();
        else if (place != null) showPanel();
        if (popup != null) showPopup();
        hints();
        Board keysOn = popup != null ? over : card.visible ? card : panel.visible ? panel : null;
        toKeys(getFocused() != null ? getFocused() : carried == null && proposal == null ? keysOn : null);
    }

    private void tops() {
        places.clear();
        int wrong = issues().size();
        boolean changed = !current().equals(from), errors = issues().stream().anyMatch(Line::error);
        FinePress build = FinePress.plaque(does(), () -> go(Place.BUILD));
        double right = w - 10 - Math.max(build.wide(), font.width(Tidepool.tr("voyage.editor.no_changes")) * (w < 480 ? 0 : 1));
        // The places stand in the middle; where there is no room they lose their keys, and then the name its end.
        boolean keys = true;
        double all = 0;
        for (int go = 0; go < 2; go++) {
            all = 0;
            for (Place p : Place.values()) if (p != Place.BUILD) all += Tab.wide(p, keys, p == Place.CHECK && wrong > 0) + (keys ? 4 : 0);
            if (all + 60 < right) break;
            keys = false;
        }
        double name = Math.min(font.width(Tidepool.title(nameValue)) + 6, 150), x = Math.max(12 + name, Math.min((w - all) / 2, right - all - 6));
        if (x + all > right) x = Math.max(12, right - all);
        nameRoom = Math.max(20, x - 18);
        name(10, Math.min(nameRoom, naming ? 130 : name));
        for (Place p : Place.values()) {
            if (p == Place.BUILD) continue;
            boolean pip = p == Place.CHECK && wrong > 0;
            Tab t = new Tab(p, x, keys, pip ? wrong : 0, errors);
            places.put(p, addRenderableWidget(t));
            x += Tab.wide(p, keys, pip) + (keys ? 4 : 0);
        }
        main = changed ? addRenderableWidget(build) : null;
        if (main != null) {
            main.at(w - 10 - main.wide(), 5);
            main.active = canRefit();
            main.setTooltip(Tooltip.create(Component.literal(Tidepool.tr(main.active ? "voyage.editor.refit.tip" : errors ? "voyage.editor.refit.wrong" : "voyage.editor.riders"))));
        }
    }

    /** One of the places along the top, with the key that opens it. */
    private final class Tab extends AbstractWidget {
        private final Place to;
        private final double fx;
        private final boolean key, errors;
        private final int wrong;

        Tab(Place to, double x, boolean key, int wrong, boolean errors) {
            super(px(x), 0, px(wide(to, key, wrong > 0)), px(TOP - 1), Component.literal(to.title()));
            this.to = to;
            this.fx = x;
            this.key = key;
            this.wrong = wrong;
            this.errors = errors;
        }

        static double wide(Place p, boolean key, boolean pip) {
            return 12 + (key ? 14 : 0) + Tidepool.font().width(p.title()) + (pip ? 15 : 0);
        }

        @Override
        public void onClick(double mx, double my) {
            go(to);
        }

        @Override
        public void playDownSound(net.minecraft.client.sounds.SoundManager sounds) {}

        @Override
        public boolean keyPressed(int k, int scan, int mods) {
            if (!active || !visible || !net.minecraft.client.gui.navigation.CommonInputs.selected(k)) return false;
            go(to);
            return true;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean on = place == to;
            double x = fx + 6, wide = wide(to, key, wrong > 0);
            try (Fine f = Fine.open(g)) {
                if (on) f.box(fx, 0, wide, TOP - 1, 0x2AFFD870);
                else if (isHoveredOrFocused()) f.box(fx, 0, wide, TOP - 1, 0x18FFFFFF);
                if (on) f.box(fx, TOP - 3.5, wide, 2.5, 0xFFFFD870);
                if (key) {
                    f.key(String.valueOf(to.ordinal() + 1), x, 6, on);
                    x += 14;
                }
                f.say(getMessage(), x, 8, on ? Board.GOLD : Board.WHITE, 0);
                if (wrong > 0) disc(f, wrong, x + font.width(getMessage()) + 10, 12, errors);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    private static void disc(Fine f, int n, double cx, double cy, boolean error) {
        f.disc(cx, cy, 6.5, 0xFF140D0B);
        f.disc(cx, cy, 5.5, error ? RED : AMBER);
        f.say(Component.literal(String.valueOf(n)), cx + 0.5, cy - 4, Board.WHITE, 0.5);
    }

    /** The keys that do something now, in the middle of the foot. */
    private void hints() {
        List<Hint> all = new ArrayList<>();
        boolean touch = Touch.on();
        Hint esc = new Hint("Esc", Tidepool.tr("voyage.editor.key.close"), this::back);
        if (popup != null) {
            if (popup == Popup.VIEW) all.add(new Hint("V", Tidepool.tr("voyage.editor.key.next_view"), this::turnView));
            if (popup == Popup.NUMBER) all.add(new Hint("N", Tidepool.tr("voyage.editor.key.next_number"), this::nextNumber));
            all.add(esc);
        } else if (proposal != null) {
            all.add(new Hint(Tidepool.tr("voyage.editor.key.click"), Tidepool.tr("voyage.editor.key.swap"), null));
            all.add(new Hint("Esc", Tidepool.tr("voyage.editor.key.put_back"), this::back));
        } else if (carried != null) {
            all.add(new Hint(Tidepool.tr("voyage.editor.key.click"), Tidepool.tr(carried.tool() != null ? "voyage.editor.key.fit" : "voyage.editor.key.place"), null));
            if (carried.module() != null) {
                all.add(new Hint("R", Tidepool.tr("voyage.editor.turn"), this::turn));
                if (lifted == null && marked(carried)) all.add(new Hint("Q", Tidepool.tr("voyage.editor.key.next_mark"), () -> turnMark(carried, 1)));
                all.add(new Hint("M", Tidepool.tr(mirror ? "voyage.editor.mirror.on" : "voyage.editor.mirror.off"), this::toggleMirror));
            }
            all.add(new Hint("Esc", Tidepool.tr("voyage.editor.key.put_back"), this::back));
        } else if (paintSlot >= 0) {
            all.add(new Hint(Tidepool.tr("voyage.editor.key.click"), Tidepool.tr("voyage.editor.key.paint_one"), null));
            all.add(new Hint("Esc", Tidepool.tr("voyage.editor.paint.done"), this::back));
        } else if (selected != null || chosen.size() > 1) {
            if (chosen.size() > 1) all.add(new Hint(Tidepool.tr("voyage.editor.key.drag"), Tidepool.tr("voyage.editor.key.move_them"), null));
            else {
                all.add(new Hint("R", Tidepool.tr("voyage.editor.turn"), this::turn));
                all.add(new Hint("G", Tidepool.tr("voyage.editor.another"), () -> another(selected)));
                if (ranked(selected.id())) all.add(new Hint("Q", Tidepool.tr("voyage.editor.key.next_mark"), () -> nextMark(selected)));
            }
            all.add(new Hint("Del", Tidepool.tr("voyage.editor.remove"), this::remove));
            all.add(new Hint("Esc", Tidepool.tr("voyage.editor.let_go"), this::back));
        } else if (place == Place.PARTS) {
            boolean inner = listed != null || goal != null || goals || !searched.isBlank();
            all.add(new Hint(Tidepool.tr("voyage.editor.key.click"), Tidepool.tr(lists() ? "voyage.editor.key.take" : "voyage.editor.key.open"), null));
            if (!touch && lists() && listed != Sort.SHIPS && goal == null) all.add(new Hint("Q", Tidepool.tr("voyage.editor.key.next_mark"), null));
            all.add(new Hint("F", Tidepool.tr("voyage.editor.search"), this::search));
            all.add(inner ? new Hint("Esc", Tidepool.tr("voyage.editor.key.all_parts"), this::back) : esc);
        } else if (place == Place.CHECK) {
            if (pinned != null && !offer().isEmpty()) all.add(new Hint("F", Tidepool.tr("voyage.editor.key.do_that"), this::mend));
            if (issues().size() > 1) all.add(new Hint("C", Tidepool.tr("voyage.editor.key.next_problem"), this::next));
            all.add(esc);
        } else if (place != null) {
            if (place == Place.SHIP && canWalk()) all.add(new Hint("Tab", Tidepool.tr("voyage.editor.walk"), this::walk));
            all.add(esc);
        } else {
            if (issues().stream().anyMatch(Line::error)) all.add(new Hint("C", Tidepool.tr("voyage.editor.key.show_wrong"), this::next));
            all.add(new Hint(Tidepool.tr("voyage.editor.key.click"), Tidepool.tr("voyage.editor.key.pick"), null));
            all.add(new Hint(Tidepool.tr("voyage.editor.key.drag"), Tidepool.tr("voyage.editor.key.turn_ship"), null));
            all.add(new Hint("V", Tidepool.tr("voyage.editor.key.view"), this::turnOrView));
            all.add(new Hint("H", Tidepool.tr("voyage.editor.key.all_keys"), () -> pop(Popup.KEYS)));
            if (!undo.isEmpty()) all.add(new Hint("Z", Tidepool.tr("voyage.editor.undo"), this::undo));
            all.add(new Hint("Esc", Tidepool.tr(leaving > 0 ? "voyage.editor.leave_anyway" : "voyage.editor.leave"), this::onClose));
        }
        double gap = 16, wide = wide(all, gap);
        while (wide > w - 16 && all.size() > 2) { // the last way out stays
            if (gap > 9) gap = 8;
            else all.remove(all.stream().anyMatch(k -> k.run() == null) ? firstDull(all) : all.size() - 2);
            wide = wide(all, gap);
        }
        dull.clear();
        dullAt.clear();
        double x = (w - wide) / 2, y = h - 17;
        for (Hint k : all) {
            if (k.run() == null) {
                dull.add(k);
                dullAt.add(x);
            } else addRenderableWidget(FinePress.key(k.key(), k.text(), k.run()).at(x, y));
            x += k.wide() + gap;
        }
    }

    private static double wide(List<Hint> all, double gap) {
        return all.stream().mapToDouble(k -> k.wide() + gap).sum() - gap;
    }

    private static int firstDull(List<Hint> all) {
        for (int i = 0; i < all.size(); i++) if (all.get(i).run() == null) return i;
        return 0;
    }

    // ---- the panel ------------------------------------------------------------------------------------------------

    /** The panel at the right, its words laid on the board from the top, as high as they need or there is room for. */
    private void showPanel() {
        double wide = Math.min(PANEL, w - 24), x = w - wide - 12, y = TOP + 9, most = h - footHigh - 10 - y, tells = lists() ? TELLS : 0, search = 0;
        panelTitle = place.title();
        panelRight = "";
        panelBack = false;
        if (place == Place.PARTS && !goals && listed == null && goal == null) {
            search = 16;
            searchBox(x + IN, y + HEAD - 3, wide - 2 * IN);
        }
        // The rows need to know how wide they are first.
        panel.at(x + IN, y + HEAD + search, wide - 2 * IN, 10);
        if (paintSlot >= 0) hex(x + wide - IN - 52, y + 5, 52);
        layPanel();
        double high = Math.max(20, Math.min(panel.down(), most - HEAD - search - tells - 6));
        panel.at(x + IN, y + HEAD + search, wide - 2 * IN, high);
        panel.visible = true;
        panelBox = new double[]{x, y, wide, HEAD + search + high + tells + 6};
        addRenderableWidget(panel);
    }

    private void layPanel() {
        panel.clear();
        switch (place) {
            case PARTS -> {
                if (goals) goalPage();
                else if (lists()) listPage();
                else kindsPage();
            }
            case SHIP -> shipPage();
            case PAINT -> paintPage();
            case CHECK -> checkPage();
            case BUILD -> buildPage();
        }
    }

    private void searchBox(double x, double y, double wide) {
        EditBox box = new EditBox(font, px(x), px(y), px(wide), Math.max(12, px(13)), Component.literal(Tidepool.tr("voyage.editor.search_all")));
        box.setHint(Component.literal(Tidepool.tr("voyage.editor.search_all")));
        box.setMaxLength(24);
        box.setValue(searched);
        box.setResponder(v -> {
            if (v.equals(searched)) return;
            searched = v;
            panel.top();
            int at = searchBox.getCursorPosition();
            rebuildWidgets();
            toKeys(searchBox);
            searchBox.moveCursorTo(at, false);
        });
        searchBox = addRenderableWidget(box);
    }

    // Parts.

    private void kindsPage() {
        Sort[] all = Sort.values();
        double gap = 4, wide = (panel.wide() + gap) / 3 - gap, y = panel.down() + 2;
        for (int i = 0; i < all.length; i++) {
            Sort s = all[i];
            boolean news = s != Sort.SHIPS && Modules.ids().stream().anyMatch(id -> guide.isNew(id) && Modules.get(id).map(v -> s.kinds.contains(v.kind())).orElse(false));
            Entry shows = s == Sort.SHIPS ? Entry.of(Hull.DART) : Entry.of(s.picture);
            panel.put(i % 3 * (wide + gap), y + i / 3 * 39, wide, 36, s.title(), (f, x, ay, aw, hot) -> {
                f.box(x, ay, aw, 36, hot ? LIT : DARK);
                picture(f, shows, x + aw / 2, ay + 12.5, 25);
                f.say(Component.literal(s.title()), x + aw / 2, ay + 25.5, hot ? Board.GOLD : Board.WHITE, 0.5);
                if (news) f.sprite("pip_gold", x + aw - 6, ay + 2, 8, 10);
            }).key(s).press(() -> open(s));
        }
        panel.gap(4);
        double at = panel.down();
        panel.button(Tidepool.tr("voyage.goal.button"), 0, at, true, () -> toParts(null, true)).key("goals").tip(Tidepool.tr("voyage.goal.ask.tip"));
        mineButton(at);
    }

    private void mineButton(double y) {
        String t = Tidepool.tr("voyage.editor.only_mine");
        double x = panel.wide() - font.width(t) - 2;
        panel.put(x, y, font.width(t) + 2, 14, t, (f, ax, ay, aw, hot) -> {
            f.say(Component.literal(t), ax, ay + 3, hot || onlyMine ? Board.WHITE : Board.SOFT, 0);
            if (onlyMine) f.rule(ax, ay + 12, aw - 2);
        }).tip(Tidepool.tr("voyage.editor.only_mine.tip")).press(() -> {
            onlyMine = !onlyMine;
            Tidepool.click();
            rebuildWidgets();
        });
    }

    private void goalPage() {
        panelTitle = Tidepool.tr("voyage.goal.button");
        panelBack = true;
        for (ShipGoals.Goal g : ShipGoals.Goal.values()) {
            List<String> says = Board.split(Tidepool.tr("voyage.goal." + g.id() + ".tip"), panel.wide() - 8);
            panel.line(17 + says.size() * 10, Tidepool.tr("voyage.goal." + g.id()), (f, x, y, wide, hot) -> {
                f.box(x - 3, y, wide + 6, 14 + says.size() * 10, hot ? LIT : DARK);
                f.say(Component.literal(Tidepool.tr("voyage.goal." + g.id())), x + 2, y + 3, Board.GOLD, 0);
                for (int i = 0; i < says.size(); i++) f.say(Component.literal(says.get(i)), x + 2, y + 13 + i * 10, Board.SOFT, 0);
            }).key(g).press(() -> want(g));
        }
    }

    private void listPage() {
        panelBack = true;
        panelTitle = goal != null ? Tidepool.tr("voyage.goal." + goal.id()) : listed != null ? listed.title() : Tidepool.tr("voyage.editor.found");
        String unit = goal == null && searched.isBlank() && listed != null ? listed == Sort.WEAPONS ? "damage" : MAIN.getOrDefault(listed, "") : "";
        double wide = panel.wide(), kind = unit.isEmpty() ? wide - 14 : wide - 42;
        if (shelf.isEmpty()) {
            panel.words(Tidepool.tr(searched.isBlank() ? "voyage.editor.none_mine" : "voyage.editor.none_found"), Board.SOFT);
            panel.gap(4);
            if (onlyMine) mineButton(panel.down());
            return;
        }
        if (goal == null && listed != Sort.SHIPS) panel.line(11, Tidepool.tr("voyage.editor.col.class"), (f, x, y, aw, hot) -> {
            f.say(Component.literal(Tidepool.tr("voyage.editor.col.class")), unit.isEmpty() ? x + aw : x + kind, y, Board.SOFT, unit.isEmpty() ? 1 : 0.5);
            if (!unit.isEmpty()) f.say(Component.literal(Tidepool.tr("voyage.editor.col." + unit)), x + aw, y, Board.SOFT, 1);
        });
        String under = "";
        int row = 0;
        for (Entry e : shelf) {
            String head = goal != null || listed == Sort.SHIPS || listed == null ? head(e) : "";
            if (!head.equals(under)) {
                under = head;
                panel.gap(2);
                panel.head(head, "", 0);
                row = 0;
            }
            boolean mine = usable(e), odd = row++ % 2 == 0;
            ModuleVariant v = e.variant();
            String letter = v != null ? v.shipClass().toString() : e.own() != null && e.own().ship().modules().isEmpty() ? "" : e.ship() != null ? ShipLayout.starter(e.ship()).shipClass().toString() : e.own() != null ? e.own().ship().shipClass().toString() : "";
            String much = unit.isEmpty() ? "" : amount(e, unit), name = shortName(e);
            double room = (unit.isEmpty() ? wide - 14 : kind - 8) - 29;
            panel.line(17.5, e.title(), (f, x, y, aw, hot) -> {
                boolean on = hot || e.equals(pointed);
                if (on || odd) f.box(x - 3, y, aw + 6, 17.5, on ? LIT : 0x46000000);
                picture(f, e, x + 12, y + 8.5, 17);
                if (!mine) f.box(x, y + 0.5, 24, 16.5, 0x90160E0B);
                int c = !mine ? 0xFF94866C : on ? Board.GOLD : Board.WHITE;
                f.say(Component.literal(Tidepool.fit(font, name, (int) room)), x + 28, y + 4.5, c, 0);
                f.say(Component.literal(letter), unit.isEmpty() ? x + aw : x + kind, y + 4.5, c, unit.isEmpty() ? 1 : 0.5);
                if (!much.isEmpty()) f.say(Component.literal(much), x + aw, y + 4.5, c, 1);
                if (!mine) f.icon("lock", x + 17, y + 9);
                else if (e.module() != null && guide.isNew(e.module())) f.sprite("pip_gold", x + 20, y + 1, 8, 10);
            }).key(e).press((mx, my) -> press(e, mx, my));
        }
        panel.gap(5);
        mineButton(panel.down());
    }

    /** A name without what the list is of: "Dayfly engine 7" under Engines is "Dayfly 7". */
    private String shortName(Entry e) {
        String cut = listed == null || goal != null ? "" : Tidepool.tr("voyage.editor.cut." + listed.name().toLowerCase(Locale.ROOT)), name = e.title();
        for (String word : cut.split(",")) if (!word.isBlank() && name.contains(" " + word)) return name.replace(" " + word, "");
        return name;
    }

    /** What a part gives of what its list compares, or "". */
    private static String amount(Entry e, String unit) {
        ModuleVariant v = e.variant();
        if (unit.equals("damage")) {
            var t = v != null && v.gun() != null ? v.gun().numbers() : e.tool() != null ? dev.primordia.core.voyage.BeltRules.tool(e.tool()) : null;
            return t == null ? "" : t.damage() <= 0 ? "-" : String.format(Locale.ROOT, t.damage() % 1 == 0 ? "%.0f" : "%.1f", t.damage());
        }
        if (v == null) return "";
        int n = v.gives().values()[ModuleVariant.Gives.KEYS.indexOf(unit)];
        return n == 0 ? "-" : String.valueOf(n);
    }

    private void picture(Fine f, Entry e, double cx, double cy, int size) {
        f.g.flush();
        thumb(f.g, e, (int) Math.round(cx), (int) Math.round(cy), size);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
    }

    /** What was told of last: it keeps its light while the mouse is on its way elsewhere on the panel. */
    @Nullable private Entry pointed;

    /** Under the list: the rest there is to know of the part that is pointed at. */
    private void tells(Fine f) {
        double x = panelBox[0] + IN, wide = panelBox[2] - 2 * IN, y = panelBox[1] + panelBox[3] - TELLS - 2, foot = panelBox[1] + panelBox[3] - 10;
        f.box(x, y, wide, 1, LINE);
        y += 5;
        Entry e = pointed;
        if (e == null) {
            lines(f, Tidepool.tr("voyage.editor.point"), x, y, wide, foot, Board.SOFT);
            return;
        }
        ModuleVariant v = e.variant();
        String right = marked(e) ? markOf(e.module()) : "", no = unlock(e);
        f.say(Component.literal(Tidepool.fit(font, e.title(), (int) (wide - font.width(right) - 4))), x, y, Board.GOLD, 0);
        f.say(Component.literal(right), x + wide, y, Board.SOFT, 1);
        y += 11;
        ShipGoals.Help help = help(e);
        if (help != null) {
            y = lines(f, help.says() + Tidepool.tr("voyage.goal.here") + (help.swaps().isEmpty() ? "" : " " + Tidepool.tr("voyage.goal.swaps", help.swaps())), x, y, wide, foot, YardDraw.GOOD);
            if (!help.needs().isEmpty()) y = lines(f, help.needs(), x, y, wide, foot, WARM);
        }
        if (v != null) {
            List<String> all = new ArrayList<>();
            if (v.power() > 0) all.add(Tidepool.tr("voyage.editor.power") + " " + v.power());
            all.add(Tidepool.tr("voyage.editor.stat.mass") + " " + v.mass());
            all.addAll(gives(e));
            y = lines(f, String.join(", ", all), x, y, wide, no.isEmpty() ? foot : foot - 20, Board.WHITE);
        } else if (e.ship() != null) y = lines(f, Tidepool.tr("voyage.editor.ship_line", e.ship().seats, e.ship().cargo), x, y, wide, foot, Board.WHITE);
        String says = !no.isEmpty() ? howFound(e, no) : v != null ? v.description() : e.tool() != null ? e.tool().description
                : e.own() != null ? Tidepool.tr(usable(e) ? "voyage.hangar.tip." + e.own().kind().name().toLowerCase(Locale.ROOT) : "voyage.hangar.tip.full")
                : e.ship() != null ? e.ship().description + " " + Tidepool.tr("voyage.editor.ship.tip") : word(e.module() != null ? "voyage.editor.unknown" : "voyage.editor.empty_ship.tip");
        lines(f, says, x, y, wide, foot, no.isEmpty() ? Board.SOFT : YardDraw.BAD);
    }

    /** Words over as many lines as there is room for down to {@code foot}. Returns where the next begin. */
    private double lines(Fine f, String s, double x, double y, double wide, double foot, int colour) {
        List<String> all = Board.split(s, wide);
        for (int i = 0; i < all.size() && y <= foot; i++, y += 10) {
            boolean cut = y + 10 > foot && i + 1 < all.size();
            f.say(Component.literal(cut ? Tidepool.fit(font, all.get(i) + " " + all.get(i + 1), (int) wide) : all.get(i)), x, y, colour, 0);
        }
        return y;
    }

    // Ship.

    private void shipPage() {
        panelTitle = Tidepool.tr("voyage.editor.your_ship");
        panelRight = Tidepool.tr("voyage.editor.class", design.shipClass().toString());
        ShipStats s = ShipStats.of(design);
        double wide = panel.wide();
        if (aboard.crew() > s.seats()) panel.words(Tidepool.tr("voyage.editor.riders"), YardDraw.BAD);
        panel.head(Tidepool.tr("voyage.editor.power"), Tidepool.tr("voyage.editor.power_used", s.powerWanted(), s.powerMade()), s.powerWanted() > s.powerMade() ? YardDraw.BAD : Board.WHITE);
        Map<PowerSystem, Integer> asks = new EnumMap<>(PowerSystem.class);
        for (Placed p : design.modules()) p.variant().ifPresent(v -> PowerSystem.of(v).ifPresent(k -> asks.merge(k, v.power(), Integer::sum)));
        int most = Math.max(12, asks.values().stream().mapToInt(Integer::intValue).max().orElse(0));
        for (PowerSystem k : PowerSystem.values()) {
            int n = asks.getOrDefault(k, 0);
            if (n == 0) continue;
            String name = Tidepool.tr("voyage.editor.system." + k.id());
            panel.line(10.5, name + " " + n, (f, x, y, aw, hot) -> {
                f.say(Component.literal(name), x, y, Board.SOFT, 0);
                double from = x + 58, step = (aw - 58 - 16) / most;
                for (int i = 0; i < most; i++) f.box(from + i * step, y + 1.5, step - 1, 5.5, i < n ? 0xFFFFD060 : 0xFF463A32);
                f.say(Component.literal(String.valueOf(n)), x + aw, y, Board.WHITE, 1);
            });
        }
        panel.gap(6);
        panel.head(Tidepool.tr("voyage.editor.on_board"), Tidepool.tr("voyage.editor.parts", design.modules().size()), Board.WHITE);
        has("reactor", ModuleKind.REACTOR, "");
        int engines = design.of(ModuleKind.ENGINE).size();
        first(panel.row(Tidepool.tr("voyage.editor.has.engines"), Tidepool.tr("voyage.editor.has.thrust", engines, s.thrust()), Board.WHITE), ModuleKind.ENGINE);
        has("drive", ModuleKind.DRIVE, "");
        has("shield", ModuleKind.SHIELD, "");
        String rooms = s.rooms().stream().map(r -> r.title).collect(java.util.stream.Collectors.joining(", "));
        first(panel.row(Tidepool.tr("voyage.editor.has.rooms"), rooms.isEmpty() ? Tidepool.tr("voyage.editor.none") : rooms, Board.WHITE).tip(rooms.isEmpty() ? null : rooms), ModuleKind.STATION);
        panel.row(Tidepool.tr("voyage.editor.stat.seats"), Tidepool.tr("voyage.editor.has.crew", s.seats(), s.bunks()), Board.WHITE);
        first(panel.row(Tidepool.tr("voyage.editor.has.gear"), Tidepool.tr("voyage.editor.has.carry", design.of(ModuleKind.GEAR).size(), s.carry()), s.mass() > s.carry() ? YardDraw.BAD : Board.WHITE), ModuleKind.GEAR);
        has("docking", ModuleKind.COLLAR, "");
        if (!design.modules().isEmpty()) {
            ShipMesh.Frame m = ShipMesh.model(design).frame();
            panel.row(Tidepool.tr("voyage.editor.has.size"), Tidepool.tr("voyage.editor.has.blocks", Math.round(m.hw() * 2), Math.round(m.high()), Math.round(m.hl() * 2)), Board.WHITE);
        }
        ShipClass c = design.shipClass();
        panel.row(Tidepool.tr("voyage.editor.has.most"), Tidepool.tr("voyage.editor.has.blocks", (int) (c.wide * ShipLayout.ACROSS), (int) (c.high * ShipLayout.UP), (int) (c.length * ShipLayout.ACROSS)), Board.WHITE);
        if (s.mend() != 100) panel.row(Tidepool.tr("voyage.editor.has.mend"), s.mend() + "%", Board.WHITE);
        if (s.refill() != 100) panel.row(Tidepool.tr("voyage.editor.has.refill"), s.refill() + "%", Board.WHITE);
        panel.gap(6);

        // The belt, whose slots are pressed to take a tool off or to look for one.
        int slots = beltCount(), room = s.belt();
        panel.head(Tidepool.tr("voyage.editor.tool_belt"), Tidepool.tr("voyage.editor.power_used", design.belt().size(), room), design.belt().size() > room ? YardDraw.BAD : Board.WHITE);
        double gap = 3, cell = (wide + gap) / 5 - gap, y = panel.down();
        for (int i = 0; i < slots; i++) {
            int slot = i;
            ShipPart p = design.onBelt(i);
            panel.put(i % 5 * (cell + gap), y + i / 5 * 27, cell, 24, p == null ? Tidepool.tr("voyage.editor.empty") : p.title, (f, x, ay, aw, hot) -> {
                f.box(x, ay, aw, 24, slot >= room ? 0xC0501818 : slot == beltSlot ? 0x90FFD870 : hot ? LIT : 0x70000000);
                if (p != null) picture(f, Entry.of(p), x + aw / 2, ay + 12, 21);
                f.say(Component.literal(String.valueOf(slot + 1)), x + 2, ay + 1, p == null ? Board.SOFT : Board.GOLD, 0);
            }).tip(Tidepool.tr("voyage.editor.belt_slot", i + 1) + ": " + (p == null ? Tidepool.tr("voyage.editor.empty") : p.title)).press(() -> {
                if (p == null) {
                    open(Sort.TOOLS);
                    return;
                }
                beltSlot = beltSlot == slot ? -1 : slot;
                Tidepool.click();
                rebuildWidgets();
            });
        }
        if (slots == 0) panel.words(Tidepool.tr("voyage.editor.no_slots"), Board.SOFT);
        ShipPart picked = design.onBelt(beltSlot);
        if (picked != null) {
            panel.gap(3);
            panel.words(picked.title, Board.WHITE);
            panel.buttons(Tidepool.tr("voyage.editor.remove"), (Runnable) this::remove);
        }
        panel.gap(9);
        List<Object> does = new ArrayList<>(List.of(Tidepool.tr("voyage.editor.copy"), (Runnable) this::copy, Tidepool.tr("voyage.editor.copy.tip"), Tidepool.tr("voyage.editor.paste"), (Runnable) this::paste, Tidepool.tr("voyage.editor.paste.tip"),
                Tidepool.tr("voyage.hangar.write_plan"), (Runnable) this::writePlan, Tidepool.tr("voyage.hangar.write_plan.tip")));
        if (canWalk()) does.addAll(List.of(Tidepool.tr("voyage.editor.walk"), (Runnable) this::walk, Tidepool.tr("voyage.editor.walk.tip")));
        panel.buttons(does.toArray());
    }

    /** A line for the one part of a kind, which shows it on the ship. */
    private void has(String key, ModuleKind k, String none) {
        List<Placed> all = design.of(k);
        first(panel.row(Tidepool.tr("voyage.editor.has." + key), all.isEmpty() ? Tidepool.tr("voyage.editor.none") : Entry.of(all.get(0).id()).title(), Board.WHITE), k);
    }

    private void first(Board.Item i, ModuleKind k) {
        List<Placed> all = design.of(k);
        if (!all.isEmpty()) i.press(() -> {
            Tidepool.click();
            show(all.get(0));
        });
    }

    // Paint.

    private void hex(double x, double y, double wide) {
        EditBox box = new EditBox(font, px(x), px(y), px(wide), Math.max(12, px(14)), Component.literal(Tidepool.tr("voyage.editor.paint.hex")));
        box.setMaxLength(7);
        box.setValue(String.format(Locale.ROOT, "#%06X", slotColour(design, paintSlot)));
        box.setTooltip(tip("voyage.editor.paint.hex"));
        box.setResponder(v -> {
            int rgb = PaintColours.parseHex(v);
            if (rgb >= 0 && rgb != slotColour(design, paintSlot)) setColour(rgb);
        });
        hexBox = addRenderableWidget(box);
    }

    private void mix() {
        int now = slotColour(design, paintSlot);
        if (now == mixed) return;
        double[] c = PaintColours.toHsv(now);
        if (c[1] > 0.01 && c[2] > 0.01) hue = c[0];
        full = c[1];
        bright = c[2];
        mixed = now;
    }

    private void mixTo(double h, double s, double v) {
        hue = h;
        full = s;
        bright = v;
        mixed = PaintColours.fromHsv(h, s, v);
        setColour(mixed);
    }

    private void paintPage() {
        boolean some = !painting.isEmpty();
        panel.head(some ? painting.size() == 1 ? Entry.of(painting.iterator().next().id()).title() : Tidepool.tr("voyage.editor.parts", painting.size()) : Tidepool.tr("voyage.editor.paint.whole"), "", 0);
        panel.words(Tidepool.tr(some ? "voyage.editor.paint.scope.some" : "voyage.editor.paint.scope.whole"), Board.SOFT);
        panel.gap(3);
        for (int i = 0; i < 3; i++) {
            int slot = i;
            String name = Tidepool.tr(PAINT_KEYS[i]);
            panel.line(21, name, (f, x, y, wide, hot) -> {
                int c = slotColour(design, slot);
                f.box(x - 3, y, wide + 6, 19, slot == paintSlot ? 0x5AFFD870 : hot ? 0x40FFFFFF : 0x46000000);
                f.box(x + 1, y + 3, 22, 13, 0xFF0E0A09);
                f.box(x + 2, y + 4, 20, 11, 0xFF000000 | c);
                f.say(Component.literal(name), x + 30, y + 5.5, slot == paintSlot ? Board.GOLD : Board.WHITE, 0);
                f.say(Component.literal(String.format(Locale.ROOT, "#%06X", c)), x + wide, y + 5.5, Board.SOFT, 1);
            }).key("slot" + i).press(() -> {
                if (slot != paintSlot) openPaint(slot);
            });
        }
        panel.gap(4);
        panel.head(Tidepool.tr("voyage.editor.paint.colours"), "", 0);
        double y = panel.down(), step = panel.wide() / 9;
        double[] deep = {0.25, 0.55, 0.8, 0.75}, light = {0.92, 0.85, 0.7, 0.42}, grey = {0.95, 0.7, 0.42, 0.16};
        for (int r = 0; r < 4; r++) for (int k = 0; k < 9; k++) swatch(k * step, y + r * 14, step - 1.5, k == 0 ? PaintColours.fromHsv(0, 0, grey[r]) : PaintColours.fromHsv((k - 1) / 8.0, deep[r], light[r]));
        if (!recentColours.isEmpty()) {
            panel.gap(2);
            double at = panel.down();
            for (int i = 0; i < Math.min(9, recentColours.size()); i++) swatch(i * step, at, step - 1.5, recentColours.get(i));
        }
        panel.gap(4);
        panel.line(11, Tidepool.tr("voyage.editor.paint.mix"), (f, x, ay, wide, hot) -> {
            mix();
            for (int i = 0; i < 54; i++) f.box(x + i * wide / 54, ay, wide / 54 + 0.5, 8, 0xFF000000 | PaintColours.fromHsv(i / 54.0, 0.85, 0.95));
            f.box(x + hue * wide - 1.5, ay - 1, 3, 10, 0xFF140D0B);
            f.box(x + hue * wide - 0.5, ay - 1, 1, 10, 0xFFFFFFFF);
        }).drag((a, b) -> mixTo(Math.min(a, 0.999), full < 0.05 ? 0.7 : full, bright < 0.05 ? 0.8 : bright));
        panel.line(44, Tidepool.tr("voyage.editor.paint.mix"), (f, x, ay, wide, hot) -> {
            int n = 27;
            for (int i = 0; i < n; i++) {
                f.g.pose().pushPose();
                f.g.pose().translate(x + i * wide / n, ay, 0);
                f.g.pose().scale((float) (wide / n), 1, 1);
                f.g.fillGradient(0, 0, 1, 40, 0xFF000000 | PaintColours.fromHsv(hue, (i + 0.5) / n, 1), 0xFF000000);
                f.g.pose().popPose();
            }
            double cx = x + full * wide, cy = ay + (1 - bright) * 40;
            f.box(cx - 2.5, cy - 2.5, 5, 5, 0xFF140D0B);
            f.box(cx - 1.5, cy - 1.5, 3, 3, 0xFFFFFFFF);
        }).drag((a, b) -> mixTo(hue, a, 1 - Math.min(1, b * 1.1)));
        panel.gap(1);
        panel.head(Tidepool.tr("voyage.editor.paint.kept_paints"), "", 0);
        List<java.util.Optional<ShipPalettes.Palette>> kept = palettes();
        double at = panel.down(), cell = panel.wide() / ShipPalettes.SLOTS;
        for (int i = 0; i < ShipPalettes.SLOTS; i++) {
            int slot = i;
            ShipPalettes.Palette pal = kept.get(i).orElse(null);
            panel.put(i * cell, at, cell - 2, 15, Tidepool.tr("voyage.editor.paint.palette", i + 1), (f, x, ay, wide, hot) -> {
                f.box(x, ay, wide, 14, hot ? 0xFFFFFFFF : 0xFF0E0A09);
                if (pal == null) {
                    f.box(x + 1, ay + 1, wide - 2, 12, 0xFF2A211D);
                    f.say(Component.literal("+"), x + wide / 2 + 0.5, ay + 3, Board.SOFT, 0.5);
                    return;
                }
                int[] c = {pal.plates() >= 0 ? pal.plates() : 0xFFFFFF, pal.trim() >= 0 ? pal.trim() : speciesPaint(), pal.glow() >= 0 ? pal.glow() : 0xFFD070};
                for (int k = 0; k < 3; k++) f.box(x + 1 + k * (wide - 2) / 3, ay + 1, (wide - 2) / 3, 12, 0xFF000000 | c[k]);
            }).key(new Kept(i)).tip(Tidepool.tr(pal == null ? "voyage.editor.paint.palette.empty" : "voyage.editor.paint.palette.tip", i + 1)).press(() -> {
                if (pal == null || hasShiftDown()) keepPalette(slot);
                else usePalette(pal);
            });
        }
        panel.gap(6);
        List<Object> does = new ArrayList<>(List.of(Tidepool.tr(testing > 0 ? "voyage.editor.paint.testing" : "voyage.editor.paint.try"), (Runnable) () -> {
            testing = testing > 0 ? 0 : Util.getMillis();
            rebuildWidgets();
        }, Tidepool.tr("voyage.editor.paint.test.tip"), Tidepool.tr(some ? "voyage.editor.paint.like_ship" : "voyage.editor.paint.stock"), (Runnable) () -> {
            design = painted(design, paintSlot, some ? ShipLayout.STOCK : stock(paintSlot));
            rebuildWidgets();
        }));
        if (some) does.addAll(List.of(Tidepool.tr("voyage.editor.paint.whole"), (Runnable) () -> {
            rememberColour();
            painting.clear();
            rebuildWidgets();
        }));
        does.addAll(List.of(Tidepool.tr("voyage.editor.paint.undo"), (Runnable) () -> {
            design = paintOpenedWith;
            rebuildWidgets();
        }));
        panel.buttons(does.toArray());
    }

    private void swatch(double x, double y, double wide, int rgb) {
        panel.put(x, y, wide, 13, String.format(Locale.ROOT, "#%06X", rgb), (f, ax, ay, aw, hot) -> {
            boolean on = slotColour(design, paintSlot) == rgb;
            if (hot || on) f.box(ax - 1, ay - 1, aw + 2, 14.5, on ? 0xFFFFD870 : 0xFFFFFFFF);
            f.box(ax, ay, aw, 12.5, 0xFF000000 | rgb);
        }).press(() -> {
            Tidepool.click();
            setColour(rgb);
        });
    }

    // Check.

    private void checkPage() {
        panelTitle = Tidepool.tr("voyage.editor.flight_check");
        List<Line> all = issues();
        int wrong = (int) all.stream().filter(Line::error).count();
        if (all.isEmpty()) {
            panel.words(Tidepool.tr("voyage.editor.ready"), YardDraw.GOOD);
            panel.words(Tidepool.tr("voyage.editor.ready.none"), Board.SOFT);
            panel.gap(6);
        } else if (wrong > 0) panel.words(Tidepool.tr(wrong == 1 ? "voyage.editor.to_mend.one" : "voyage.editor.to_mend", wrong), YardDraw.BAD);
        else panel.words(Tidepool.tr("voyage.editor.can_build"), YardDraw.GOOD);
        panel.gap(3);
        for (int i = 0; i < all.size(); i++) {
            Line l = all.get(i);
            if (i == wrong) {
                panel.gap(3);
                panel.words(Tidepool.tr("voyage.editor.could_be"), WARM);
                panel.gap(1);
            }
            int n = i;
            boolean on = i == pinOn && pinned != null;
            List<String> text = Board.split(plain(l.text()), panel.wide() - 18), why = on && !because().isEmpty() ? Board.split(because(), panel.wide() - 18) : List.of();
            String offer = on ? offer() : "";
            double y = panel.down(), high = 7 + text.size() * 10 + why.size() * 10 + (offer.isEmpty() ? 0 : Fine.PLAQUE_H + 7);
            Board.Item item = panel.put(0, y, panel.wide(), high + 3, l.text(), (f, x, ay, wide, hot) -> {
                f.box(x - 3, ay, wide + 6, high, on ? 0x2EFFD870 : hot ? 0x40FFFFFF : 0x50000000);
                disc(f, n + 1, x + 6, ay + 8.5, l.error());
                for (int k = 0; k < text.size(); k++) f.say(Component.literal(text.get(k)), x + 17, ay + 4.5 + k * 10, Board.WHITE, 0);
                for (int k = 0; k < why.size(); k++) f.say(Component.literal(why.get(k)), x + 17, ay + 5.5 + (text.size() + k) * 10, Board.SOFT, 0);
            });
            if (!on) item.press(() -> toProblem(n));
            else if (!offer.isEmpty()) panel.button(Tidepool.fit(font, offer, (int) panel.wide() - 34), 17, y + 7 + (text.size() + why.size()) * 10, true, this::mend).key("mend");
        }
        if (wrong > 0) return;
        ShipStats s = ShipStats.of(design);
        panel.gap(all.isEmpty() ? 0 : 6);
        List<String> fine = new ArrayList<>(List.of(Tidepool.tr("voyage.editor.tick.ways")));
        if (s.powerWanted() <= s.powerMade()) fine.add(Tidepool.tr("voyage.editor.tick.power", s.powerMade() - s.powerWanted()));
        fine.addAll(List.of(Tidepool.tr("voyage.editor.tick.drive"), Tidepool.tr("voyage.editor.tick.gear", s.mass(), s.carry()), Tidepool.tr("voyage.editor.tick.joined", design.modules().size())));
        for (String t : fine) panel.line(14, t, (f, x, y, wide, hot) -> {
            double[][] at = {{0, 3}, {1, 4}, {2, 5}, {3, 4}, {4, 3}, {5, 2}, {6, 1}};
            for (double[] p : at) f.box(x + 1 + p[0], y + 0.5 + p[1], 1, 2, 0xFF80D070);
            f.say(Component.literal(t), x + 14, y + 1, Board.WHITE, 0);
        });
    }

    // Build.

    private void buildPage() {
        ShipCost.Change c = cost();
        List<Placed> off = new ArrayList<>(from.modules()), on = new ArrayList<>(design.modules());
        off.removeAll(design.modules());
        on.removeAll(from.modules());
        if (fresh) panel.words(Tidepool.tr("voyage.hangar.new.about"), Board.SOFT);
        else if (on.isEmpty() && off.isEmpty()) panel.words(Tidepool.tr("voyage.editor.only_looks"), Board.SOFT);
        else panel.words(Tidepool.tr("voyage.editor.on_off", on.size(), off.size()), Board.SOFT);
        panel.gap(4);
        var me = Minecraft.getInstance().player;
        boolean free = me != null && me.getAbilities().instabuild;
        boolean[] short_ = {false};
        if (!c.pay().isEmpty()) panel.head(Tidepool.tr("voyage.editor.costs"), Tidepool.tr("voyage.editor.you_have"), Board.SOFT);
        c.pay().forEach((item, n) -> {
            int there = free ? n : have(item);
            short_[0] |= there < n;
            goods(item, n, there);
        });
        if (c.pay().isEmpty()) panel.words(Tidepool.tr("voyage.editor.free"), Board.WHITE);
        if (short_[0]) {
            panel.gap(2);
            panel.words(Tidepool.tr("voyage.editor.waits"), WARM);
        }
        if (!c.back().isEmpty()) {
            panel.gap(4);
            panel.head(Tidepool.tr("voyage.editor.comes_back"), "", 0);
            c.back().forEach((item, n) -> goods(item, n, -1));
        }
        if (!c.owed().equals(owed)) panel.words(word("voyage.editor.owed"), Board.SOFT);
        int more = issues().size();
        if (more > 0) {
            panel.gap(3);
            panel.words(Tidepool.tr(more == 1 ? "voyage.editor.advice.one" : "voyage.editor.advice", more), WARM);
        }
        panel.gap(6);
        double y = panel.down();
        String no = Tidepool.tr("voyage.editor.not_yet");
        panel.button(Tidepool.tr("voyage.editor.build_it"), 0, y, canRefit(), this::refit).key("build").tip(Tidepool.tr("voyage.editor.refit.tip"));
        panel.button(no, panel.wide() - Board.buttonWide(no), y, true, () -> go(null));
    }

    /** An item, how many it takes, and how many there are ({@code there} under 0: that isn't said). */
    private void goods(String item, int n, int there) {
        String name = Vehicles.itemWords(item);
        panel.line(16, n + " " + name, (f, x, y, wide, hot) -> {
            item(f, item, x, y, 14);
            f.say(Component.literal(Tidepool.fit(font, name, (int) wide - 80)), x + 19, y + 3.5, Board.WHITE, 0);
            f.say(Component.literal(String.valueOf(n)), there < 0 ? x + wide : x + wide - 30, y + 3.5, there >= 0 && there < n ? YardDraw.BAD : Board.WHITE, 1);
            if (there >= 0) f.say(Component.literal(there > 999 ? "999+" : String.valueOf(there)), x + wide, y + 3.5, there < n ? YardDraw.BAD : Board.SOFT, 1);
        });
    }

    private static void item(Fine f, String item, double x, double y, double size) {
        f.g.pose().pushPose();
        f.g.pose().translate(x, y, 0);
        f.g.pose().scale((float) size / 16, (float) size / 16, 1);
        f.g.renderItem(picture(item), 0, 0);
        f.g.pose().popPose();
        f.g.flush();
    }

    // ---- the cards ------------------------------------------------------------------------------------------------

    /** What a part is: its picture beside its name, its kind and class, and its mark. */
    private void aboutPart(Entry e) {
        ModuleVariant v = e.variant();
        double room = card.wide() - 56;
        List<String> name = Board.split(e.title(), room);
        String what = v == null ? "" : Tidepool.tr("voyage.editor.kind_class", Sort.of(v.kind()).title(), v.shipClass()), mark = e.module() != null && ranked(e.module()) ? markOf(e.module()) : "";
        card.line(Math.max(38, name.size() * 10 + 24), e.title(), (f, x, y, wide, hot) -> {
            f.box(x, y, 50, 34, 0xFF302826);
            f.box(x + 0.5, y + 0.5, 49, 33, 0xFF1E1919);
            picture(f, e, x + 25, y + 17, 34);
            double at = y;
            for (String s : name) {
                f.say(Component.literal(s), x + 56, at, Board.WHITE, 0);
                at += 10;
            }
            if (!what.isEmpty()) f.say(Component.literal(Tidepool.fit(font, what, (int) room)), x + 56, at + 1, Board.SOFT, 0);
            if (!mark.isEmpty()) f.say(Component.literal(mark), x + 56, at + 11, Board.SOFT, 0);
        });
    }

    private void showCard(double x, double wide, java.util.function.Consumer<Board> lay) {
        double y = TOP + 9, most = h - footHigh - 10 - y - 14;
        card.clear();
        card.top();
        card.at(x + IN, y + IN, wide - 2 * IN, 10);
        lay.accept(card);
        double high = Math.min(card.down(), most);
        card.at(x + IN, y + IN, wide - 2 * IN, high);
        card.visible = true;
        cardBox = new double[]{x, y, wide, high + 2 * IN - 2};
        addRenderableWidget(card);
    }

    /** At the left, while a part is in the hand: what it asks of the ship, and what it costs. */
    private void handCard() {
        Entry e = carried != null ? carried : Entry.of(proposal.module() == null ? design.modules().get(0).id() : proposal.module());
        double wide = Math.min(HAND, w * 0.55);
        showCard(10, wide, b -> {
            aboutPart(e);
            b.gap(4);
            if (proposal != null) b.words(proposal.says(), Board.WHITE);
            ShipStats s = ShipStats.of(base());
            ModuleVariant v = e.variant();
            if (v != null && carried != null) {
                int spare = s.powerMade() - s.powerWanted(), more = v.gives().make();
                if (v.power() > 0) {
                    b.row(Tidepool.tr("voyage.editor.wants_power"), String.valueOf(v.power()), Board.WHITE);
                    b.row(Tidepool.tr("voyage.editor.your_reactor"), spare >= 0 ? Tidepool.tr("voyage.editor.spare", spare) : Tidepool.tr("voyage.editor.short", -spare), spare + more >= v.power() ? Board.WHITE : WARM);
                    if (spare + more < v.power()) b.words(Tidepool.tr("voyage.editor.short.tip", v.power() - Math.max(0, spare + more)), WARM);
                } else b.words(String.join(", ", gives(e)), Board.WHITE);
            } else if (e.tool() != null) b.words(e.tool().description, Board.SOFT);
            if (lifted != null) return;
            ShipLayout then = proposal != null ? proposal.ship() : e.module() == null ? design.withBelt(design.belt().size(), e.tool())
                    : Snap.best(design, e.module()).map(p -> with(design, Snap.placed(design, p, mirror))).orElse(null);
            if (then == null) return;
            ShipCost.Change c = ShipCost.refit(design, then);
            costs(b, "voyage.editor.costs", c.pay(), true);
            costs(b, "voyage.editor.comes_back", c.back(), false);
        });
    }

    /** Items side by side, over as many lines as they take. */
    private void costs(Board b, String title, Map<String, Integer> all, boolean pays) {
        if (all.isEmpty()) return;
        b.line(8, "", (f, x, y, wide, hot) -> f.box(x, y + 3, wide, 1, LINE));
        b.words(Tidepool.tr(title), Board.SOFT);
        double x = 0, y = b.down();
        var me = Minecraft.getInstance().player;
        boolean free = !pays || me != null && me.getAbilities().instabuild;
        for (var i : all.entrySet()) {
            String n = String.valueOf(i.getValue());
            double wide = 16 + font.width(n) + 6;
            if (x > 0 && x + wide > b.wide()) {
                x = 0;
                y += 16;
            }
            boolean enough = free || have(i.getKey()) >= i.getValue();
            b.put(x, y, wide, 15, n + " " + Vehicles.itemWords(i.getKey()), (f, ax, ay, aw, hot) -> {
                item(f, i.getKey(), ax, ay, 13);
                f.say(Component.literal(n), ax + 15, ay + 3, enough ? Board.WHITE : YardDraw.BAD, 0);
            }).tip(i.getValue() + " " + Vehicles.itemWords(i.getKey()) + (pays && !free ? "\n" + Tidepool.tr("voyage.editor.you_have_n", have(i.getKey())) : ""));
            x += wide;
        }
    }

    /** At the right: the part, or the parts, that are picked on the ship. */
    private void pickedCard() {
        double wide = Math.min(PANEL, w - 24);
        showCard(w - wide - 12, wide, b -> {
            if (chosen.size() > 1) {
                b.words(Tidepool.tr("voyage.editor.parts_picked", chosen.size()), Board.GOLD);
                int mass = chosen.stream().mapToInt(p -> p.variant().map(ModuleVariant::mass).orElse(0)).sum(), power = chosen.stream().mapToInt(p -> p.variant().map(ModuleVariant::power).orElse(0)).sum();
                b.row(Tidepool.tr("voyage.editor.stat.mass"), String.valueOf(mass), Board.WHITE);
                b.row(Tidepool.tr("voyage.editor.wants_power"), String.valueOf(power), Board.WHITE);
                b.words(Tidepool.tr("voyage.editor.hint.group"), Board.SOFT);
                b.gap(5);
                b.buttons(Tidepool.tr("voyage.editor.mode.paint"), (Runnable) () -> openPaint(0), Tidepool.tr("voyage.editor.remove"), (Runnable) this::remove);
                return;
            }
            Placed p = selected;
            Entry e = Entry.of(p.id());
            ModuleVariant v = e.variant();
            aboutPart(e);
            b.gap(4);
            if (v == null) b.words(Tidepool.tr("voyage.editor.unknown"), YardDraw.BAD);
            else {
                if (v.power() > 0) b.row(Tidepool.tr("voyage.editor.wants_power"), String.valueOf(v.power()), Board.WHITE);
                b.row(Tidepool.tr("voyage.editor.stat.mass"), String.valueOf(v.mass()), Board.WHITE);
                if (!gives(e).isEmpty()) b.words(String.join(", ", gives(e)), Board.WHITE);
                b.gap(2);
                b.words(v.description(), Board.SOFT);
            }
            b.gap(5);
            b.buttons(Tidepool.tr("voyage.editor.move"), (Runnable) () -> move(p), Tidepool.tr("voyage.editor.mode.paint"), (Runnable) () -> openPaint(0), Tidepool.tr("voyage.editor.remove"), (Runnable) this::remove);
        });
    }

    // ---- what lies over it ----------------------------------------------------------------------------------------

    private void pop(Popup p) {
        popup = popup == p ? null : p;
        naming = false;
        over.top();
        Tidepool.click();
        rebuildWidgets();
    }

    /** The first press of V says how it is looked at, and each after that goes on to the next way. */
    private void turnOrView() {
        if (popup == Popup.VIEW) turnView();
        else pop(Popup.VIEW);
    }

    private void nextNumber() {
        ShipReasons.Number[] all = ShipReasons.Number.values();
        about = popup == Popup.NUMBER ? all[(about.ordinal() + 1) % all.length] : about;
        popup = Popup.NUMBER;
        over.top();
        Tidepool.click();
        rebuildWidgets();
    }

    private void showPopup() {
        double wide = Math.min(w - 20, popup == Popup.VIEW ? 212 : popup == Popup.KEYS ? 384 : 190), most = h - footHigh - TOP - 30;
        over.clear();
        over.at(0, 0, wide - 2 * IN, 10);
        switch (popup) {
            case VIEW -> {
                choices("voyage.editor.pop.look", List.of(Angle.values()).stream().map(Angle::title).toList(), angle.ordinal(), i -> view(Angle.values()[i]));
                List<String> decks = new ArrayList<>(List.of(Tidepool.tr("voyage.editor.pop.all")));
                int top = design.modules().stream().mapToInt(Placed::y).max().orElse(0);
                for (int i = top; i >= 0; i--) decks.add(String.valueOf(i + 1));
                choices("voyage.editor.pop.deck", decks, deck < 0 ? 0 : top - deck + 1, i -> showDeck(i == 0 ? -1 : top - i + 1));
                choices("voyage.editor.pop.mirror", List.of(Tidepool.tr("voyage.editor.pop.off"), Tidepool.tr("voyage.editor.pop.on")), mirror ? 1 : 0, i -> {
                    if (mirror != (i == 1)) toggleMirror();
                });
                over.words(Tidepool.tr("voyage.editor.mirror.tip"), Board.SOFT);
            }
            case KEYS -> keysPage();
            case NUMBER -> {
                Number n = numbers(fresh ? design : from, design).get(about.ordinal());
                over.head(n.name() + " " + n.now(), n.same() ? "" : Tidepool.tr("voyage.editor.was", n.was()), Board.SOFT);
                over.words(n.tip().get(), Board.WHITE);
                over.gap(5);
                Sort s = FROM.get(about);
                over.buttons(Tidepool.tr("voyage.editor.look_at", s.title()), (Runnable) () -> open(s));
            }
        }
        double high = Math.min(over.down(), most), x = (w - wide) / 2, y = popup == Popup.KEYS ? Math.max(TOP + 10, (h - footHigh + TOP - high) / 2 - IN) : h - footHigh - high - 2 * IN - 8;
        if (popup == Popup.NUMBER && figureAt[about.ordinal()] != null) x = Math.clamp(figureAt[about.ordinal()][0] - 20, 10, w - 10 - wide);
        over.at(x + IN, y + IN, wide - 2 * IN, high);
        over.visible = true;
        overBox = new double[]{x, y, wide, high + 2 * IN - 2};
        addRenderableWidget(over);
    }

    private void choices(String title, List<String> all, int on, IntConsumer to) {
        double y = over.down() + 2, x = 48;
        String name = Tidepool.tr(title);
        over.put(0, y, 44, 12, name, (f, ax, ay, aw, hot) -> f.say(Component.literal(name), ax, ay, Board.SOFT, 0));
        for (int i = 0; i < all.size(); i++) {
            int n = i;
            String s = all.get(i);
            double wide = Math.max(font.width(s), 8);
            if (x + wide > over.wide()) {
                x = 48;
                y += 15;
            }
            over.put(x, y, wide, 13, s, (f, ax, ay, aw, hot) -> {
                f.say(Component.literal(s), ax, ay, n == on ? Board.GOLD : hot ? Board.WHITE : Board.SOFT, 0);
                if (n == on) f.rule(ax, ay + 10, aw);
            }).press(() -> {
                Tidepool.click();
                to.accept(n);
                rebuildWidgets();
            });
            x += wide + 13;
        }
        over.gap(6);
    }

    private void keysPage() {
        String[][] any = {{"1 2 3 4", "places"}, {"V", "next_view"}, {"PgUp", "deck_up"}, {"PgDn", "deck_down"}, {"M", "mirror"}, {"C", "next_problem"}, {"N", "next_number"}, {"Z", "undo"}, {"Y", "redo"}, {"Tab", "walk"}, {"Esc", "back"}};
        String[][] part = {{Tidepool.tr("voyage.editor.key.click"), "pick_place"}, {Tidepool.tr("voyage.editor.key.drag"), "move_or_turn"}, {"R", "turn"}, {"F", "flip"}, {"Q", "next_mark"}, {"G", "copy"}, {"J", "paint_it"}, {"Del", "take_off"}, {"Shift", "more"}};
        boolean two = over.wide() > 300;
        double start = over.down(), half = two ? (over.wide() - 12) / 2 : over.wide(), y = start;
        int side = 0;
        for (String[][] all : List.of(any, part)) {
            double x = two ? side++ * (half + 12) : 0;
            String title = Tidepool.tr(all == any ? "voyage.editor.keys.any" : "voyage.editor.keys.part");
            if (two) y = start;
            over.put(x, y, half, 14, title, (f, ax, ay, aw, hot) -> f.say(Component.literal(title), ax, ay, Board.GOLD, 0));
            y += 14;
            for (String[] k : all) {
                if (Touch.noKey(k[0])) continue;
                String says = Tidepool.tr("voyage.editor.keys." + k[1]);
                over.put(x, y, half, 15, k[0] + ": " + says, (f, ax, ay, aw, hot) -> {
                    f.key(k[0], ax, ay, false);
                    f.say(Component.literal(says), ax + Math.max(Fine.keyWide(k[0]) + 5, 40), ay + 1.5, Board.WHITE, 0);
                });
                y += 15;
            }
            y += 6;
        }
        if (mine()) {
            over.gap(4);
            over.buttons(Tidepool.tr(guide.over() ? "voyage.first.again" : guide.on() ? "voyage.first.off" : "voyage.first.on"), (Runnable) () -> {
                popup = null;
                guide();
            });
        }
    }

    // ---- drawing --------------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        pendingTip = null;
        List<Integer> colours = List.of(slotColour(design, 1), slotColour(design, 0));
        pictures.frame(g, colours);
        if (paintSlot < 0 && carried != null && !devHeld) snap = carried.module() == null ? null : padAt != null ? padAt : snapAt(mouseX, mouseY);
        if (paintSlot < 0 && step != null && !devHeld) step = stepAt(mouseX, mouseY);
        Entry now = pointed(mouseX, mouseY);
        if (now != null || !lists()) pointed = now;
        if (pointed != null && !shelf.contains(pointed)) pointed = null;
        if (now != null && now.module() != null) guide.looked(now.module());
        renderPreview(g, partialTick);
        g.flush();
        if (paintSlot >= 0) for (Placed p : painting) cell(g, p, 0xFFFFD65A);
        else {
            renderFrames(g, mouseX, mouseY);
            pinsOnShip(g);
        }
        Entry e = told(mouseX, mouseY);
        try (Fine f = Fine.open(g)) {
            f.box(0, 0, w, TOP - 1, BAR);
            f.box(0, TOP - 1, w, 1, COPPER);
            f.box(0, h - footHigh, w, footHigh, BAR);
            f.box(0, h - footHigh - 1, w, 1, COPPER);
            if (main == null) f.say(Component.literal(Tidepool.tr(w < 480 ? "voyage.editor.no_changes.short" : "voyage.editor.no_changes")), w - 10, 8, Board.SOFT, 1);
            figures(f, e, Fine.from(mouseX), Fine.from(mouseY));
            for (int i = 0; i < dull.size(); i++) {
                double x = dullAt.get(i);
                f.key(dull.get(i).key(), x, h - 18.5, false);
                f.say(Component.literal(dull.get(i).text()), x + Fine.keyWide(dull.get(i).key()) + 3, h - 17, Board.WHITE, 0);
            }
            guideCard(f);
            if (panelBox != null) panelBack(f);
            if (cardBox != null) Board.planks(f, cardBox[0], cardBox[1], cardBox[2], cardBox[3]);
            toast(f);
        }
        for (var r : renderables) if (r != over) r.render(g, mouseX, mouseY, partialTick);
        if (popup != null && overBox != null) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 250); // over the items on what is under it
            try (Fine f = Fine.open(g)) {
                Board.planks(f, overBox[0], overBox[1], overBox[2], overBox[3]);
            }
            over.render(g, mouseX, mouseY, partialTick);
            g.pose().popPose();
        }
        if (carried != null && snap == null && !devHeld && padAt == null) thumb(g, carried, mouseX, mouseY, 26);
        light(g);
        teach();
        if (popup == null) for (Board b : List.of(panel, card)) if (b.visible && b.isMouseOver(mouseX, mouseY)) {
            Board.Item i = b.over(mouseX, mouseY);
            if (i != null && i.tip != null) pendingTip = i.tip;
        }
        if (carried == null && step == null && !orbiting && !boxing && popup == null && !overWidget(mouseX, mouseY) && pendingTip == null) {
            Placed hot = moduleAt(mouseX, mouseY);
            if (hot != null) pendingTip = Entry.of(hot.id()).title();
        }
        if (pendingTip != null && (carried == null || overWidget(mouseX, mouseY)) && step == null && !rightDown) tip(g, mouseX, mouseY);
    }

    private void panelBack(Fine f) {
        double x = panelBox[0], y = panelBox[1], wide = panelBox[2];
        Board.planks(f, x, y, wide, panelBox[3]);
        double at = x + IN;
        if (panelBack) at += f.key("<", at, y + 7, false) + 5;
        f.say(Tidepool.title(Tidepool.fit(font, panelTitle, (int) (x + wide - at - font.width(panelRight) - (paintSlot >= 0 ? 66 : 10)))), at, y + 7, Board.WHITE, 0);
        if (!panelRight.isEmpty()) f.say(Component.literal(panelRight), x + wide - IN, y + 9, Board.SOFT, 1);
        f.box(x + IN, y + 23, wide - 2 * IN, 1, LINE);
        if (lists()) tells(f);
    }

    /** The nine numbers, each with what it changes by: against the ship as it stands with a part pointed at or in the hand, else against the one on the pad. */
    private void figures(Fine f, @Nullable Entry e, double mx, double my) {
        boolean hand = carried != null || proposal != null;
        ShipLayout then = carried != null && lifted != null && snap != null ? shown() : would(e), before = then != null || fresh || hand ? design : from, after = then != null ? then : design;
        List<Number> all = numbers(before, after);
        ShipStats now = ShipStats.of(after);
        List<Integer> shown = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) if (!hand || !all.get(i).same() || stacked) shown.add(i);
        String[] value = new String[all.size()], by = new String[all.size()];
        for (int i : shown) {
            Number n = all.get(i);
            value[i] = i == ShipReasons.Number.MASS.ordinal() ? stacked ? n.now() : Tidepool.tr("voyage.editor.mass_of", n.now(), now.carry()) : n.now();
            by[i] = n.same() ? "" : (n.by() > 0 ? "+" : "\u2212") + (int) Math.abs(n.by());
        }
        java.util.Arrays.fill(figureAt, null);
        double y = h - footHigh + 6;
        if (stacked) {
            double step = (w - 8) / shown.size();
            for (int k = 0; k < shown.size(); k++) {
                Number n = all.get(shown.get(k));
                double x = 4 + k * step, mid = x + step / 2;
                boolean fits = !by[shown.get(k)].isEmpty() && font.width(value[shown.get(k)] + " " + by[shown.get(k)]) < step - 2;
                f.say(Component.literal(Tidepool.fit(font, n.name(), (int) step)), mid, y - 2, Board.SOFT, 0.5);
                f.say(Component.literal(value[shown.get(k)] + (fits ? " " + by[shown.get(k)] : "")), mid, y + 9, n.colour(), 0.5);
                figureAt[shown.get(k)] = new double[]{x, y - 3, step, 23};
            }
        } else {
            double gap = 0, sum = 0;
            for (int go = 0; go < 2; go++) {
                sum = 0;
                for (int i : shown) sum += font.width(all.get(i).name()) + 5 + font.width(value[i]) + (by[i].isEmpty() ? 0 : 4 + font.width(by[i]));
                gap = Math.min(30, (w - 24 - sum) / Math.max(1, shown.size() - 1));
                if (gap >= 9) break;
                java.util.Arrays.fill(by, "");
            }
            double x = (w - sum - gap * (shown.size() - 1)) / 2;
            for (int i : shown) {
                Number n = all.get(i);
                double from = x;
                f.say(Component.literal(n.name()), x, y, Board.SOFT, 0);
                x += font.width(n.name()) + 5;
                f.say(Component.literal(value[i]), x, y, n.colour(), 0);
                x += font.width(value[i]);
                if (!by[i].isEmpty()) {
                    f.say(Component.literal(by[i]), x + 4, y, n.colour(), 0);
                    x += 4 + font.width(by[i]);
                }
                figureAt[i] = new double[]{from - 3, y - 3, x - from + 6, 14};
                x += gap;
            }
            if (shown.isEmpty()) f.say(Component.literal(Tidepool.tr(carried != null && snap == null && carried.module() != null ? "voyage.editor.point_gold" : "voyage.editor.no_change")), w / 2, y, Board.SOFT, 0.5);
        }
        int on = figure(mx, my);
        onFigure = on >= 0;
        if (on >= 0 && popup == null && carried == null) pendingTip = all.get(on).tip().get();
    }

    /** The number under the mouse, in fine pixels, or -1. */
    private int figure(double mx, double my) {
        for (int i = 0; i < figureAt.length; i++) if (figureAt[i] != null && in(figureAt[i], mx, my)) return i;
        return -1;
    }

    private static boolean in(@Nullable double[] box, double x, double y) {
        return box != null && x >= box[0] && x < box[0] + box[2] && y >= box[1] && y < box[1] + box[3];
    }

    /** What just happened, or what to do with what is offered, under the bar at the top. */
    private void toast(Fine f) {
        String s = !note.isEmpty() && Util.getMillis() - noteAt < 6000 ? note : step != null ? word("voyage.editor.hint.step") : "";
        if (s.isEmpty()) return;
        double left = cardBox != null && carried != null ? cardBox[0] + cardBox[2] + 8 : 8, right = panelBox != null ? panelBox[0] - 8 : cardBox != null && carried == null ? cardBox[0] - 8 : w - 8;
        List<String> all = Board.split(s, Math.max(80, Math.min(300, right - left - 20)));
        double wide = all.stream().mapToInt(font::width).max().orElse(0) + 20, mid = Math.clamp(w / 2, left + wide / 2, Math.max(left + wide / 2, right - wide / 2));
        f.box(mid - wide / 2, TOP + 9, wide, all.size() * 10 + 6, BAR);
        for (int i = 0; i < all.size(); i++) f.say(Component.literal(all.get(i)), mid, TOP + 12.5 + i * 10, glad ? YardDraw.GOOD : Board.WHITE, 0.5);
    }

    /** The numbers of the check where they are on the ship. */
    private void pinsOnShip(GuiGraphics g) {
        if (!pins()) return;
        List<Line> all = issues();
        g.enableScissor(0, px(TOP), width, barY);
        try (Fine f = Fine.open(g)) {
            for (int i = all.size() - 1; i >= 0; i--) {
                double[] at = pinAt(i);
                if (at == null) continue;
                f.box(at[0] - 0.75, at[1] - 9, 1.5, 9, 0xFF140D0B);
                if (i == pinOn) f.disc(at[0], at[1] - 14, 8, 0xFFFFE278);
                disc(f, i + 1, at[0], at[1] - 14, all.get(i).error());
            }
        }
        g.disableScissor();
    }

    /** Where the pin of one of them points, in fine pixels, or null. */
    @Nullable
    private double[] pinAt(int i) {
        Line l = issues().get(i);
        float[] at = i == pinOn && !mends.isEmpty() ? middle(mends.get(0)) : l.where() != null && design.modules().contains(l.where()) ? middle(l.where()) : null;
        return at == null ? null : new double[]{Fine.from(at[0]), Fine.from(at[1])};
    }

    @Override
    void renderPreview(GuiGraphics g, float partialTick) {
        pitch = Math.max(2, pitch);
        if (swing != null) swing[1] = Math.max(4, swing[1]);
        easeView();
        pvX0 = 0;
        pvX1 = width;
        pvTop = px(TOP);
        pvBottom = barY;
        boolean still = carried != null || step != null || boxing;
        // While something is dragged the ship stays where it is under the mouse.
        if (!(down && still)) free = new HangarBay.Free(cardBox != null && (carried != null || proposal != null) ? (cardBox[0] + cardBox[2]) / w : 0, TOP / h,
                panelBox != null ? panelBox[0] / w : cardBox != null && carried == null && proposal == null ? cardBox[0] / w : 1, (h - footHigh) / h);
        List<ShipPreview.Layer> layers = new ArrayList<>();
        List<ShipPreview.Plate> plates = new ArrayList<>();
        layers(layers, plates);
        view = hangarBay.draw(g, width, height, new ShipHangar.Shot(design, layers, plates, still, lookAt, yaw, pitch, zoom, free, testMotion(), pilot(partialTick), speciesPaint()));
        fitted = hangarBay.cell(height);
    }

    @Override
    float cellSize() {
        return fitted;
    }

    @Override
    public void removed() {
        super.removed();
        hangarBay.close();
    }

    // ---- the First ship guide -------------------------------------------------------------------------------------

    /** The one thing to do next, at the left. */
    private void guideCard(Fine f) {
        guideBox = null;
        if (guide.shown() == null || popup != null || paintSlot < 0 && w < 400 && place != null) return;
        double wide = Math.min(158, w * 0.42), y = cardBox != null && cardBox[0] < 20 ? cardBox[1] + cardBox[3] + 10 : TOP + 9;
        double high = Board.split(Tidepool.tr("voyage.first." + guide.shown().id()), wide - 2 * IN).size() * 12 + 24;
        if (y + high > h - footHigh - 8) return;
        guideBox = new double[]{10, y, wide, high};
        Board.planks(f, 10, y, wide, high);
        guide.draw(f, 10 + IN, y + 7, wide - 2 * IN);
    }

    @Nullable
    private int[] where(FirstShip.Step step) {
        return switch (step) {
            case GOAL -> place != Place.PARTS ? around(places.get(Place.PARTS)) : goals ? panel.box(ShipGoals.Goal.FASTER) : panel.box("goals");
            case TAKE -> place != Place.PARTS ? around(places.get(Place.PARTS)) : toTake() == null ? null : panel.box(toTake());
            case NUMBER -> {
                double[] at = figureAt[ShipReasons.Number.SPEED.ordinal()];
                yield at == null ? null : new int[]{px(at[0]), px(at[1]), px(at[2]), px(at[3])};
            }
            case PAINT -> around(places.get(Place.PAINT));
            case FIX, DECK -> place != Place.CHECK ? around(places.get(Place.CHECK)) : panel.box("mend");
            case BUILD -> place != Place.BUILD ? around(main) : panel.box("build");
            default -> null;
        };
    }

    @Nullable
    private static int[] around(@Nullable AbstractWidget b) {
        return b == null || !b.visible ? null : new int[]{b.getX(), b.getY(), b.getWidth(), b.getHeight()};
    }

    /** The best thing on the list that goes on beside what is there, in place of nothing. */
    @Nullable
    private Entry toTake() {
        for (Entry e : shelf) {
            ShipGoals.Help h = e.module() == null ? null : help(e);
            if (h != null && h.swaps().isEmpty() && usable(e)) return e;
        }
        return null;
    }

    /** Lights what the guide asks the player to press next. */
    private void light(GuiGraphics g) {
        FirstShip.Step step = guide.shown();
        if (step == null || popup != null) return;
        if (step == FirstShip.Step.BREAK && paintSlot < 0) for (Placed p : design.of(ModuleKind.GEAR)) {
            cell(g, p, 0xFFFFD65A);
            break;
        }
        int[] at = where(step);
        if (at == null) return;
        int c = 150 + (int) (90 * Math.sin(Util.getMillis() / 220.0)) << 24 | 0xFFD65A;
        g.renderOutline(at[0] - 1, at[1] - 1, at[2] + 2, at[3] + 2, c);
        g.renderOutline(at[0] - 2, at[1] - 2, at[2] + 4, at[3] + 4, c);
    }

    /** Shows the guide what the player has done, and lays it out again when that finished a step. */
    private void teach() {
        if (!guide.on()) return;
        boolean broken = issues().stream().anyMatch(i -> i.error() && !i.deck());
        boolean painted = paintSlot < 0 && (design.hullPaint() != from.hullPaint() || design.trimPaint() != from.trimPaint()
                || design.glowPaint() != from.glowPaint() || !design.coats().equals(from.coats()));
        if (guide.see(design.modules().size(), new FirstShip.Sight(goal != null, carried != null && carried.module() != null, false, broken, onFigure && paintSlot < 0, painted, deckState().ready(), false)))
            rebuildWidgets();
    }

    private void guide() {
        guide.toggle();
        Tidepool.click();
        rebuildWidgets();
    }

    // ---- what the Ship page does ----------------------------------------------------------------------------------

    private void copy() {
        Minecraft.getInstance().keyboardHandler.setClipboard(current().encode());
        say(Tidepool.tr("voyage.editor.copied"));
    }

    private void paste() {
        var pasted = ShipLayout.decode(Minecraft.getInstance().keyboardHandler.getClipboard());
        if (pasted.isEmpty()) {
            say(word("voyage.editor.no_code"));
            return;
        }
        nameValue = pasted.get().name();
        change(pasted.get());
        say(Tidepool.tr("voyage.editor.pasted", pasted.get().name()));
    }

    private void writePlan() {
        act("plan", current().encode(), 0);
        say(Tidepool.tr("voyage.hangar.writing"));
    }

    @Override
    String sure() {
        return Tidepool.tr("voyage.editor.leave_again");
    }

    private void turnView() {
        view(Angle.values()[(angle.ordinal() + 1) % Angle.values().length]);
    }

    // ---- the mouse ------------------------------------------------------------------------------------------------

    @Override
    boolean overWidget(double mx, double my) {
        double x = Fine.from(mx), y = Fine.from(my);
        return super.overWidget(mx, my) || in(panelBox, x, y) || in(cardBox, x, y) || in(overBox, x, y) || in(guideBox, x, y) || y < TOP || y >= h - footHigh;
    }

    @Override
    boolean overPicker(double mx, double my) {
        return overWidget(mx, my);
    }

    /** There is no shelf at the foot: a part is put back by letting go of it anywhere it can't stand. */
    @Override
    boolean overList(double mx, double my) {
        return false;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        boolean out = click(mx, my, button);
        if (getFocused() != null && !children().contains(getFocused())) setFocused(keysTo);
        return out;
    }

    private boolean click(double mx, double my, int button) {
        double x = Fine.from(mx), y = Fine.from(my);
        closes = false;
        if (popup != null && !in(overBox, x, y)) { // the bars go on working; a click anywhere else only puts it away
            if ((y < TOP || y >= h - footHigh) && super.overWidget(mx, my)) return super.mouseClicked(mx, my, button);
            int n = figure(x, y);
            popup = null;
            rebuildWidgets();
            if (n < 0) return true;
        }
        if (popup == null && button == 1 && paintSlot >= 0 && panel.over(mx, my) instanceof Board.Item i && i.key instanceof Kept k) {
            keepPalette(k.slot());
            return true;
        }
        if (popup != null) {
            over.mouseClicked(mx, my, button);
            return true;
        }
        int n = figure(x, y);
        if (n >= 0 && button == 0 && carried == null && proposal == null) {
            about = ShipReasons.Number.values()[n];
            pop(Popup.NUMBER);
            return true;
        }
        if (panelBack && panelBox != null && popup == null && x >= panelBox[0] && x < panelBox[0] + panelBox[2] && y >= panelBox[1] && y < panelBox[1] + 22) {
            Tidepool.click();
            back();
            return true;
        }
        if (overWidget(mx, my) && !super.overWidget(mx, my)) { // on a panel, but on nothing there
            if (naming) {
                naming = false;
                rebuildWidgets();
            }
            return true;
        }
        if (button == 0 && paintSlot < 0 && !overWidget(mx, my) && carried == null && proposal == null) {
            Placed p = moduleAt(mx, my);
            if (p != null && hasShiftDown()) { // one more, or one less
                if (selected != null) chosen.add(selected);
                selected = null;
                if (!chosen.remove(p)) chosen.add(p);
                if (chosen.size() == 1) {
                    selected = chosen.iterator().next();
                    chosen.clear();
                }
                Tidepool.click();
                rebuildWidgets();
                return true;
            }
            closes = p == null && place != null && selected == null && chosen.isEmpty();
        }
        return super.mouseClicked(mx, my, button);
    }

    /** A drag from empty space turns the ship, or with Shift draws a box round parts. */
    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (button == 0 && down && !orbiting && !boxing && paintSlot < 0 && pressed == null && fromBelt < 0 && carried == null && proposal == null && step == null && !hasShiftDown()
                && Math.hypot(mx - pressX, my - pressY) > 4) orbiting = moved = true;
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        boolean closing = closes && button == 0 && !moved && !boxing;
        closes = false;
        boolean out = super.mouseReleased(mx, my, button);
        if (closing) go(null);
        return out;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (hasShiftDown() && popup == null && turnMark(pointed(mx, my), sy > 0 || sx > 0 ? 1 : -1)) return true;
        if (overWidget(mx, my)) {
            for (Board b : List.of(over, panel, card)) if (b.visible && b.mouseScrolled(mx, my, sx, sy)) return true;
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    // ---- the keys -------------------------------------------------------------------------------------------------

    @Override
    public boolean charTyped(char c, int mods) {
        if (!notTyped) return super.charTyped(c, mods);
        notTyped = false;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        notTyped = false;
        boolean esc = key == GLFW.GLFW_KEY_ESCAPE, enter = key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER;
        if (typing()) {
            if (naming && (esc || enter)) {
                naming = false;
                rebuildWidgets();
                return true;
            }
            if (getFocused() == searchBox && (enter || key == GLFW.GLFW_KEY_DOWN)) {
                setFocused(panel);
                panel.first();
                return true;
            }
            if (!esc) return enter || super.keyPressed(key, scan, mods);
            if (getFocused() == searchBox && searched.isBlank()) {
                setFocused(panel);
                return true;
            }
        }
        if (esc) {
            if (!back()) onClose();
            return true;
        }
        if (hasControlDown()) {
            if (key == GLFW.GLFW_KEY_F) {
                search();
                return true;
            }
            return super.keyPressed(key, scan, mods);
        }
        int place = key - GLFW.GLFW_KEY_1;
        if (place >= 0 && place < 4) {
            go(Place.values()[place]);
            return true;
        }
        boolean hand = carried != null || proposal != null;
        switch (key) {
            case GLFW.GLFW_KEY_V -> turnOrView();
            case GLFW.GLFW_KEY_H -> pop(Popup.KEYS);
            case GLFW.GLFW_KEY_N -> nextNumber();
            case GLFW.GLFW_KEY_Z -> { if (paintSlot < 0) undo(); }
            case GLFW.GLFW_KEY_Y -> { if (paintSlot < 0) redo(); }
            case GLFW.GLFW_KEY_F -> {
                if (hand || selected != null) flip();
                else if (this.place == Place.CHECK) mend();
                else {
                    search();
                    notTyped = true;
                }
            }
            case GLFW.GLFW_KEY_Q -> {
                if (carried != null) turnMark(carried, hasShiftDown() ? -1 : 1);
                else if (selected != null) nextMark(selected);
                else turnMark(pointed(padX, padY), hasShiftDown() ? -1 : 1);
            }
            default -> { return super.keyPressed(key, scan, mods); }
        }
        return true;
    }

    // ---- a controller ---------------------------------------------------------------------------------------------

    /** The bumpers go from place to place. */
    @Override
    public void padGroup(int by) {
        int n = main != null && main.active ? 5 : 4, at = place == null ? by > 0 ? -1 : n : place.ordinal();
        go(Place.values()[Math.floorMod(at + by, n)]);
        if (!panel.visible) return;
        setFocused(panel);
        panel.first();
    }

    @Override
    public boolean padBack() {
        return back();
    }

    /** On the list, left and right turn a part to the next mark of its line. */
    @Override
    public boolean padMark(int by) {
        return getFocused() == panel && lists() && panel.focused() != null && panel.focused().key instanceof Entry e && turnMark(e, by);
    }

    @Override
    public boolean padPick() {
        if (!(getFocused() instanceof Board b) || !b.visible || !b.pressFocused()) return false;
        down = false;
        if (carried != null && carried.tool() != null) fit(carried.tool(), -1); // there is nowhere else it could go
        else if (carried != null) padMove(0, 0);
        else if (getFocused() instanceof Board now && now.visible) now.first();
        return true;
    }

    @Override
    public void padUndo(boolean again) {
        if (popup == null) super.padUndo(again);
    }

    // ---- for pictures ---------------------------------------------------------------------------------------------

    /** Development screenshots ({@code DevShots}): shows this layout with a kind of parts listed or none, carrying a module over a cell or none. */
    public void devShow(ShipLayout l, @Nullable String kind, @Nullable String carry, int x, int y, int z) {
        design = l;
        nameValue = l.name();
        paintSlot = deck = -1;
        popup = null;
        goal = null;
        goals = false;
        searched = "";
        selected = null;
        lookAt = swing = null;
        pitch = 15;
        zoom = zoomTarget = 1;
        mirror = true;
        yaw = home;
        angle = Angle.FREE;
        chosen.clear();
        drop();
        hangarBay.anew();
        listed = kind == null ? null : Sort.valueOf(kind);
        place = kind == null ? null : Place.PARTS;
        if (carry != null) {
            carried = Entry.of(carry);
            snap = Snap.at(l, carry, x, y, z, 0, false).orElse(null);
        }
        devHeld = carry != null;
        rebuildWidgets();
    }

    /** Development screenshots: opens a place by its name, or puts them all away with "". */
    public void devPlace(String name) {
        if (paintSlot >= 0) closePaint();
        place = null;
        if (!name.isEmpty()) go(Place.valueOf(name));
        else rebuildWidgets();
    }

    /** Development screenshots: opens what lies over it by its name, or looks for a word. */
    public void devOpen(String name, String word) {
        if (!word.isEmpty()) {
            search();
            searched = word;
            rebuildWidgets();
        } else pop(Popup.valueOf(name));
    }

    /** Development screenshots: chooses one of the things that are wrong. */
    public void devProblem(int i) {
        place = Place.CHECK;
        toProblem(i);
    }

    /** Development screenshots: seen from the top, a side, the front or freely, one deck or all, with these picked and moved. */
    public void devLook(String from, int floor, List<Placed> some, int along) {
        view(Angle.valueOf(from));
        deck = floor;
        chosen.addAll(some);
        if (along != 0) step = new int[]{0, 0, along};
        devHeld = along != 0;
        rebuildWidgets();
    }

    /** Development screenshots: shows what helps with a goal, or with none the goals themselves. */
    public void devGoal(int i) {
        if (i >= 0) want(ShipGoals.Goal.values()[i]);
        else toParts(null, true);
    }

    /** Development screenshots: does what the First ship guide asks for, as a player would. Returns the step it was on, or "". */
    public String devTeach() {
        FirstShip.Step step = guide.shown();
        if (step == null) return "";
        devHeld = false;
        switch (step) {
            case GOAL -> want(ShipGoals.Goal.FASTER);
            case TAKE -> {
                if (toTake() != null) press(toTake(), 0, 0);
                down = false;
            }
            case SNAP -> {
                padAt = points().get(0);
                padPlace();
            }
            case BREAK -> {
                show(design.of(ModuleKind.GEAR).get(0));
                remove();
            }
            case FIX, DECK -> {
                if (place != Place.CHECK) next();
                mend();
                if (carried != null) {
                    padAt = points().get(0);
                    padPlace();
                }
            }
            case NUMBER -> guide.see(design.modules().size(), new FirstShip.Sight(false, false, false, false, true, false, false, false));
            case PAINT -> {
                openPaint(0);
                setColour(0x3A5AA8);
                closePaint();
            }
            case BUILD -> guide.built();
        }
        return step.id();
    }

    // What the shelf at the foot has, and this hasn't.

    @Override
    double sideTop() {
        return 0;
    }

    @Override
    List<FinePress> words() {
        return List.of();
    }

    @Override
    void keys() {}

    @Override
    void left(Fine f, @Nullable Entry e, double mx, double my) {}

    @Override
    void pay(Fine f, @Nullable Entry e, double mx, double my) {}

    @Override
    void tell(Fine f, @Nullable Entry e) {}
}
