package dev.primordia.neoforge.client;

import dev.primordia.core.genome.PaintColours;
import dev.primordia.core.voyage.BeltRules;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipDesign;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ShipRules;
import dev.primordia.core.voyage.ship.FirstShip;
import dev.primordia.core.voyage.ship.FlightCheck;
import dev.primordia.core.voyage.ship.Lines;
import dev.primordia.core.voyage.ship.ModuleKind;
import dev.primordia.core.voyage.ship.ModuleSkin;
import dev.primordia.core.voyage.ship.ModuleVariant;
import dev.primordia.core.voyage.ship.Modules;
import dev.primordia.core.voyage.ship.ShipClass;
import dev.primordia.core.voyage.ship.ShipCost;
import dev.primordia.core.voyage.ship.CockpitFit;
import dev.primordia.core.voyage.ship.ShipFixes;
import dev.primordia.core.voyage.ship.ShipGoals;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;
import dev.primordia.core.voyage.ship.ShipPalettes;
import dev.primordia.core.voyage.ship.ShipReasons;
import dev.primordia.core.voyage.ship.ShipStats;
import dev.primordia.core.voyage.ship.Snap;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.client.editor.PaintPicker;
import dev.primordia.neoforge.client.ui.CardRow;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Pictures;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What is put together from modules on a grid: the ship in the Shipyard ({@link ShipBuilderScreen}) and the vehicle in the Workshop's editor
 * ({@link VehicleEditorScreen}). Here is all that is done to it, whichever it is: taking up, placing, moving, turning, picking one or a group, the mirror,
 * undo, paint, the check of what is wrong and what mends it. Each of the two lays out its own words round that; the ones here are the Workshop's: one row
 * of cards along the foot under a few words, the numbers top left, and top right the bone button with what it costs.
 *
 * <p>Gold plates show where what is carried can join, and it shows faintly in the nearest place: let go there, or click once to pick it up and again
 * to place it. R turns what is carried or picked, F flips it, G takes up another like it, and with the mirror on both sides are built at once. A right
 * drag turns the view; Page Up shows one deck.
 *
 * <p>The flight check runs on every change, and offers a way to mend each line ({@link ShipFixes}); the ship only changes when the player does it.
 * Everything edits a local layout; Build sends it to the server, which checks it all again, takes what is new and gives back what came off.
 */
public abstract class ShipEditorScreen extends Screen implements Slides {
    private static final int[] PALETTE = {
            0xF2F4F6, 0xC8CED6, 0x8A929E, 0x3A4048, 0x1E2228, 0xE8D9A8, 0xD8A23A, 0xC8553A,
            0x9A2E2A, 0x7A3E8A, 0x3A5AA8, 0x2E8CA0, 0x3E9A6A, 0x8AB84A, 0xE87A9A, 0x5A3A26};
    private static final int GOLD = 0xFFFFD65A;
    private static final int CARD_W = 62, CARD_H = 39, SAY_MS = 6000, SURE_MS = 4000, SLOT = 19;
    /** From one item of the cost to the next: "15/40" has to fit. */
    private static final int PAY = 38;

    /** One of the words over the cards, which shows its own. */
    interface Shelf {
        String title();
    }

    /** A whole ship on a card that isn't a starter: the player's own as it is, a new one, or one on a Ship Plan. */
    record Own(Kind kind, ShipLayout ship, int row) {
        enum Kind { OUT, NEW, PLAN }
    }

    /** What a card stands for: a module, a belt tool, or a whole ship to start from (its hull, or nothing at all for an empty build space). */
    record Entry(String module, ShipPart tool, Hull ship, Own own) {
        static Entry of(Own own) {
            return new Entry(null, null, null, own);
        }

        static Entry of(String module) {
            return new Entry(module, null, null, null);
        }

        static Entry of(ShipPart tool) {
            return new Entry(null, tool, null, null);
        }

        static Entry of(Hull ship) {
            return new Entry(null, null, ship, null);
        }

        ModuleVariant variant() {
            return module == null ? null : Modules.get(module).orElse(null);
        }

        String title() {
            return module != null ? variant() == null ? module : variant().name() : tool != null ? tool.title
                    : ship != null ? ship.title : own != null ? own.kind() == Own.Kind.NEW ? Tidepool.tr("voyage.hangar.new") : own.ship().name() : Tidepool.tr("voyage.editor.empty_ship");
        }

        /** What its picture is kept under. */
        Object key() {
            return own != null ? List.of(own.kind(), own.row(), own.ship().name(), own.ship().modules().size()) : module != null ? module : tool != null ? tool : ship != null ? ship : "";
        }
    }

    /** The kinds of parts there are to choose from. Every kind of module is in one, so a module a datapack adds always shows. */
    enum Sort implements Shelf {
        COCKPITS("puffin_cockpit_1", ModuleKind.COCKPIT), ROOMS("dome_bunk_room", ModuleKind.CABIN, ModuleKind.STATION), DOORS("velvet_bay_door", ModuleKind.BAY_DOOR),
        REACTORS("pinlock_reactor_3", ModuleKind.REACTOR), DRIVES("slipstone_drive_1", ModuleKind.DRIVE), ENGINES("dayfly_engine_7", ModuleKind.ENGINE),
        ENERGY("gourd_cell_4", ModuleKind.CELL), HOLDS("creel_hold_3", ModuleKind.HOLD, ModuleKind.PEN), GEAR("cat_paw_gear", ModuleKind.GEAR),
        WEAPONS("undertow_beam_1", ModuleKind.HARDPOINT), SHIELDS("glance_ward_shield_1", ModuleKind.SHIELD), TOOLS("tool_mount", ModuleKind.TOOL_MOUNT, ModuleKind.FITTING),
        HULL("parlour_nose_5", ModuleKind.STRUCTURE), DOCKING("crossing_hatch", ModuleKind.COLLAR), SHIPS("");

        /** The module it is shown by. */
        final String picture;
        final Set<ModuleKind> kinds;

        Sort(String picture, ModuleKind... kinds) {
            this.picture = picture;
            this.kinds = Set.of(kinds);
        }

        static Sort of(ModuleKind k) {
            for (Sort t : values()) if (t.kinds.contains(k)) return t;
            return HULL;
        }

        @Override
        public String title() {
            return Tidepool.tr("voyage.editor.sort." + name().toLowerCase(Locale.ROOT));
        }
    }

    final VoyagePayloads.ShipEditor msg;
    /** What Build starts from: the ship on the pad, or nothing for a new one. */
    ShipLayout from;
    final Set<String> found;
    FlightCheck.Aboard aboard;
    /** Held back from what comes off, since the ship was made again at half price. */
    Map<String, Integer> owed;
    /** Whether a new ship is being drawn up, in place of a change to the one on the pad. */
    boolean fresh;
    CompoundTag yard;
    ShipLayout design;
    /** What it was opened with, or last kept as: anything else would be lost by leaving. */
    ShipLayout kept;
    String nameValue;
    Shelf group = Sort.ENGINES;
    /** The module picked on the ship, or null. */
    Placed selected;
    /** The belt slot picked, or -1. */
    int beltSlot = -1;

    final Deque<ShipLayout> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    String note = "";
    long noteAt;

    // What the mouse carries: a module (from the shelf, or lifted off the ship), or a belt tool (from the shelf, or off the belt).
    Entry carried;
    Placed lifted;
    int fromBelt = -1;
    int turn;
    boolean flip;
    /** Whether a placing is also made on the other side of the ship. */
    static boolean mirror = true;
    /** Where the button went down on what is carried or picked, whether it has moved since, and the module it was on. */
    double pressX, pressY;
    boolean down;
    boolean moved;
    Placed pressed;
    Placed snap;
    /** Which layout, module and way round {@link #points} was worked out for. */
    private Object pointsFor;
    List<Placed> points = List.of();
    private List<Snap.Face> faces = List.of();

    // A group: what a box was drawn round, and how many whole steps it is carried across, up and along, or null.
    final Set<Placed> chosen = new java.util.LinkedHashSet<>();
    int[] step;
    private Object stepsFor;
    private List<int[]> steps = List.of();
    boolean boxing;
    /** A module put in the place of another, shown on the ship until the player takes it or not. */
    ShipFixes.Fix proposal;
    private Placed clicked;
    private long clickedAt;
    /** The place a controller has what is carried at, until the mouse moves. */
    Placed padAt;
    double padX, padY;

    // The view: angles, zoom, the point of the build space it looks at, and the last transform to the screen.
    float yaw = 215, pitch = 24, zoom = 1, zoomTarget = 1, fitted;
    float[] focus, lookAt;
    Angle angle = Angle.FREE;
    /** The way round it is seen from at first. */
    float home = 215;
    /** The one deck that is shown, or -1 for all. */
    int deck = -1;
    boolean turned, orbiting, rightDown;
    Matrix4f view;
    int pvX0, pvX1, pvTop, pvBottom;
    /** The angles to swing to. */
    float[] swing;

    ShipLayout checked;
    private List<Line> issues = List.of();

    // Paint: which colour the picker is on (0 plates, 1 trim, 2 glow), or -1 when it is closed.
    int paintSlot = -1;
    /** The sections being painted, or none for the whole ship. */
    final Set<Placed> painting = new java.util.LinkedHashSet<>();
    /** When Test was pressed, while it plays the gear, the ramp and the engines in the view; else 0. */
    long testing;
    private boolean paintPress;
    ShipLayout paintOpenedWith;
    static List<Integer> recentColours = List.of();
    private PaintPicker picker;
    EditBox hexBox;

    // The shelf along the foot.
    String searched = "";
    static boolean onlyMine;
    final List<Entry> shelf = new ArrayList<>();
    Object shelfOf;
    private Object shelfAt;
    final Pictures cards = new Pictures(256);
    final CardRow row = cardRow(new CardRow.Host() {
        @Override
        public void press(int i, double mouseX, double mouseY) {
            ShipEditorScreen.this.press(shelf.get(i), mouseX, mouseY);
        }

        @Override
        public void step(int i) {
            byKeys = true;
        }
    });
    boolean searching, naming, byKeys;
    /** The mark each line's card was turned to, by line ({@link Lines}). */
    private final Map<String, String> marks = new java.util.HashMap<>();
    /** What is picked under "What do you want?", or null: the shelf then has what helps with it, from every group. */
    ShipGoals.Goal goal;
    /** Whether the goals stand in place of the words over the shelf. */
    boolean goals;
    private Map<String, ShipGoals.Help> helps = Map.of();
    final ShipGuide guide;

    // Layout, in fine pixels ({@link Fine}) but for barY, which is where the shelf begins on the screen.
    double w, h, tabsEnd, searchAt, nameRoom;
    int barY;
    /** When Leave was pressed once with something to lose. */
    long leaving;
    @Nullable FinePress main, pin;
    /** The words down the right, and how far across the numbers at the left reach: the pin keeps off both. */
    final List<FinePress> side = new ArrayList<>();
    double numbersTo;
    /** Whether all the numbers are shown. */
    static boolean numbers;
    /** Whether the mouse is on a number. */
    private boolean onNumber;
    String pendingTip;

    // The pin: which of the things that are wrong it is on, whether the player asked for it, and what it offers.
    ShipLayout pinnedFor;
    int pinOn;
    boolean pinAsked;
    /** Where the pin is, in the screen's own units: x, y, then the far corner; or null. */
    @Nullable private double[] pinBox;
    @Nullable Line pinned;
    @Nullable ShipFixes.Fix mend;
    List<Placed> mends = List.of();

    private Object wouldOf;
    @Nullable private ShipLayout would;

    public ShipEditorScreen(VoyagePayloads.ShipEditor msg) {
        super(Component.literal(Tidepool.tr("voyage.editor.title")));
        this.msg = msg;
        this.yard = msg.yard();
        this.found = new HashSet<>(msg.found());
        this.guide = new ShipGuide(yard.getCompound("Learn"), what -> act("learn", what, 0));
        if (yard.getBoolean("None")) startNew();
        else startOut();
        ShipLayout.decode(yard.getString("Plan")).filter(l -> !yard.getString("Plan").isEmpty()).ifPresent(l -> {
            design = l;
            nameValue = l.name();
        });
        kept = current();
        bodyId = yard.contains("Body") ? yard.getInt("Body") : -1;
        planRev = yard.getInt("PlanRev");
        synced = design;
        shared = WalkClient.builders(bodyId) > 0;
    }

    /** For something else that is put together the same way: it has no pad, no hangar, no guide and nobody aboard. */
    ShipEditorScreen(String title, net.minecraft.core.BlockPos pos, ShipLayout from, ShipLayout design, Shelf shelf) {
        super(Component.literal(title));
        this.msg = new VoyagePayloads.ShipEditor(pos, "", List.of(), 0, new VoyagePayloads.Aboard(0, 0, 0), new CompoundTag());
        this.yard = msg.yard();
        this.found = Set.of();
        this.guide = new ShipGuide(yard, what -> {});
        this.aboard = FlightCheck.Aboard.NOTHING;
        this.owed = Map.of();
        this.from = from;
        this.design = design;
        this.nameValue = design.name();
        this.group = shelf;
    }

    /** The ship that stands here, or null. */
    @Nullable
    private ShipEntity body() {
        var level = Minecraft.getInstance().level;
        return level != null && bodyId >= 0 && level.getEntity(bodyId) instanceof ShipEntity s ? s : null;
    }

    /** Words for the screen. An editor of something else says some of them its own way. */
    String word(String key, Object... args) {
        return Tidepool.tr(key, args);
    }

    /** Works on the ship on the pad, from how it is now. */
    private void startOut() {
        fresh = false;
        from = ShipLayout.decode(msg.design()).orElseGet(() -> ShipLayout.starter(Hull.DART));
        aboard = new FlightCheck.Aboard(msg.aboard().crew(), msg.aboard().stacks(), msg.aboard().creatures());
        owed = new java.util.HashMap<>();
        for (String k : yard.getCompound("Owed").getAllKeys()) owed.put(k, yard.getCompound("Owed").getInt(k));
        begin(from);
    }

    /** Works on a new ship, from the first starter. */
    private void startNew() {
        fresh = true;
        from = ShipLayout.empty("");
        aboard = FlightCheck.Aboard.NOTHING;
        owed = Map.of();
        begin(ShipLayout.starter(Hull.DART));
    }

    private void begin(ShipLayout l) {
        design = l;
        nameValue = l.name();
        kept = current();
        checked = null;
    }

    /** Opens on the shelf that was open before the hangar changed. */
    void like(ShipEditorScreen old) {
        if (old.getClass() != getClass()) return;
        group = old.group;
        marks.putAll(old.marks);
        goal = old.goal;
    }

    /** On a new ship, from the dock. */
    ShipEditorScreen anew() {
        startNew();
        group = Sort.SHIPS;
        return this;
    }

    boolean mine() {
        return yard.getBoolean("Mine");
    }

    private ListTag hangar() {
        return yard.getList("Hangar", Tag.TAG_COMPOUND);
    }

    void act(String act, String text, int n) {
        PacketDistributor.sendToServer(new VoyagePayloads.Yard(msg.pos(), yard.getUUID("Owner"), act, text, n));
    }

    /** What Build takes and gives back. */
    ShipCost.Change cost() {
        return ShipCost.refit(from, current(), owed);
    }

    // ---- for pictures -----------------------------------------------------------------------------------------

    private void click(int[] at) {
        if (at == null) return;
        mouseClicked(at[0] + at[2] / 2.0, at[1] + at[3] / 2.0, 0);
        mouseReleased(at[0] + at[2] / 2.0, at[1] + at[3] / 2.0, 0);
    }

    /** Development screenshots: a module picked on the ship. */
    public void devPick(int module) {
        selected = design.modules().get(module);
        rebuildWidgets();
    }

    /** Development screenshots: the paint card open on a slot, these sections picked, and Test this many milliseconds in (0: off). */
    public void devPaint(ShipLayout look, int slot, List<Placed> sections, long testedFor) {
        design = look;
        paintSlot = -1;
        chosen.clear();
        chosen.addAll(sections);
        selected = null;
        openPaint(slot);
        paintOpenedWith = ShipLayout.starter(Hull.DART);
        testing = testedFor > 0 ? Util.getMillis() - testedFor : 0;
        yaw = 205;
        pitch = 22;
        rebuildWidgets();
    }

    /** Holds what {@link #devShow} carries in place, with no mouse to follow. */
    boolean devHeld;

    // ---- the shelf --------------------------------------------------------------------------------------------

    /** The row of cards. An editor of something else has its own size of them. */
    CardRow cardRow(CardRow.Host host) {
        return new CardRow(CARD_W, CARD_H, 4, cards, this::lit, host).named();
    }

    /** Whether a card has the gold frame. */
    boolean lit(int i) {
        return carried != null && lifted == null && shelf.get(i).equals(carried) || proposal != null && shelf.get(i).module() != null && shelf.get(i).module().equals(proposal.module());
    }

    /** What is on the open shelf, or with something typed in the search box, everything whose name has it. */
    List<Entry> entries() {
        List<Entry> out = new ArrayList<>();
        String want = searched.strip().toLowerCase(Locale.ROOT);
        helps = Map.of();
        if (goal != null && want.isEmpty()) {
            helps = new java.util.LinkedHashMap<>();
            for (ShipGoals.Help h : ShipGoals.of(goal, design)) {
                ModuleVariant v = h.tool() ? null : Modules.get(h.id()).orElse(null);
                if (v != null && !shown(h.id(), v)) continue;
                helps.put(h.id(), h);
                out.add(h.tool() ? Entry.of(ShipPart.byId(h.id()).orElseThrow()) : Entry.of(h.id()));
            }
            if (onlyMine) out.removeIf(e -> !usable(e));
            // What goes on the ship as it is comes first, then what needs something before it, and last what isn't yours yet.
            out.sort(Comparator.comparing((Entry e) -> !usable(e)).thenComparing(e -> !help(e).needs().isEmpty()));
            // Of a line only the mark that helps most, which now comes first.
            Set<String> lines = new HashSet<>();
            out.removeIf(e -> e.module() != null && !Lines.of(e.module()).isEmpty() && !lines.add(Lines.of(e.module())));
            return out;
        }
        if (group == Sort.SHIPS && want.isEmpty()) {
            if (mine() && !yard.getBoolean("None")) {
                out.add(Entry.of(new Own(Own.Kind.OUT, ShipLayout.decode(msg.design()).orElse(from), -1)));
                if (!yard.getBoolean("Visit")) out.add(Entry.of(new Own(Own.Kind.NEW, ShipLayout.empty(""), -1)));
            }
            var p = Minecraft.getInstance().player;
            if (p != null) for (var s : p.getInventory().items) dev.primordia.neoforge.voyage.ShipPlans.read(s).ifPresent(l -> out.add(Entry.of(new Own(Own.Kind.PLAN, l, -1))));
            for (Hull h : Hull.values()) out.add(Entry.of(h));
            out.add(new Entry(null, null, null, null));
            return out;
        }
        for (Sort g : want.isEmpty() ? List.of((Sort) group) : List.of(Sort.values())) {
            List<String> modules = new ArrayList<>();
            for (String id : Modules.ids()) if (Modules.get(id).map(v -> g.kinds.contains(v.kind()) && v.name().toLowerCase(Locale.ROOT).contains(want) && shown(id, v)).orElse(false)) modules.add(id);
            List<Entry> some = new ArrayList<>(), tools = new ArrayList<>();
            for (String id : Lines.folded(modules, marks, id -> usable(Entry.of(id)), design.shipClass())) some.add(Entry.of(id));
            if (g == Sort.WEAPONS || g == Sort.TOOLS) for (ShipPart t : ShipPart.of(ShipPart.Slot.BELT))
                if (t != ShipPart.WARD_SHIELD && BeltRules.tool(t).weapon() == (g == Sort.WEAPONS) && t.title.toLowerCase(Locale.ROOT).contains(want)) tools.add(Entry.of(t));
            for (List<Entry> all : List.of(some, tools)) {
                if (onlyMine) all.removeIf(e -> !usable(e));
                all.sort(Comparator.comparing((Entry e) -> !usable(e))); // what you can fit first
                out.addAll(all);
            }
        }
        return out;
    }

    /** Fills the shelf, where it isn't the same as before. */
    void fill() {
        Object at = List.of(searched.strip(), group, goal == null ? "" : goal), of = List.of(at, onlyMine, Map.copyOf(marks), goal == null ? design.shipClass() : design);
        if (of.equals(shelfOf) && group != Sort.SHIPS) return;
        boolean same = at.equals(shelfAt);
        shelfOf = of;
        shelfAt = at;
        shelf.clear();
        shelf.addAll(entries());
        row.show(shelf.stream().map(e -> new CardRow.Card(e.key(), e.title(), head(e), !usable(e), e.module() != null && guide.isNew(e.module()),
                (g, cx, cy, size) -> paintThumb(g, e, cx, cy, size), marked(e) ? mark(e) : "")).toList(), same ? -1 : 0);
    }

    /** What a card stands under. */
    String head(Entry e) {
        if (goal != null && searched.isBlank()) return Tidepool.tr(!usable(e) ? "voyage.goal.locked" : help(e).needs().isEmpty() ? "voyage.goal.title" : "voyage.goal.needs");
        if (e.module() != null) return e.variant() == null ? "" : Sort.of(e.variant().kind()).title();
        if (e.tool() != null) return Tidepool.tr("voyage.editor.on_belt");
        return Tidepool.tr("voyage.editor.head." + (e.own() == null ? "starters" : e.own().kind() == Own.Kind.PLAN ? "plans" : "yours"));
    }

    /** What the picked goal has to say of a card, or null. */
    @Nullable
    ShipGoals.Help help(Entry e) {
        return goal == null ? null : helps.get(e.module() != null ? e.module() : e.tool() != null ? e.tool().id : "");
    }

    /** Whether a card stands for one mark of a line of them. */
    boolean marked(Entry e) {
        return e.module() != null && goal == null && !Lines.of(e.module()).isEmpty() && Lines.marks(e.module()).size() > 1;
    }

    /** "2/6": which mark it is of how many. */
    private static String mark(Entry e) {
        List<String> all = Lines.marks(e.module());
        return all.indexOf(e.module()) + 1 + "/" + all.size();
    }

    /** Turns a card, and what is in the hand from it, to the next mark of its line; after the last comes the first. */
    boolean turnMark(@Nullable Entry e, int by) {
        if (e == null || lifted != null || !marked(e)) return false;
        List<String> all = Lines.marks(e.module());
        String to = all.get(Math.floorMod(all.indexOf(e.module()) + by, all.size()));
        marks.put(Lines.of(to), to);
        if (e.equals(carried)) {
            carried = Entry.of(to);
            snap = padAt = null;
        }
        Tidepool.click();
        rebuildWidgets();
        return true;
    }

    /** A maker's module is listed once you may build it or the ship has one, so the shelf isn't mostly locks. One held back is only listed for a ship that has it. */
    private boolean shown(String id, ModuleVariant v) {
        return from.count(id) > 0 || !v.withheld() && (v.maker().isEmpty() || FlightCheck.available(v, found));
    }

    /** What keeps something on the shelf from being yours, or "". */
    String unlock(Entry e) {
        if (e.own() != null) return "";
        if (e.tool() != null) return ShipRules.available(e.tool(), found) || from.belt().contains(e.tool()) ? "" : e.tool().unlock;
        if (e.variant() != null) return FlightCheck.available(e.variant(), found) || from.count(e.module()) > 0 ? "" : e.variant().missing(found);
        if (e.ship() != null) for (Placed p : ShipLayout.starter(e.ship()).modules()) {
            String u = unlock(Entry.of(p.id()));
            if (!u.isEmpty()) return u;
        }
        return "";
    }

    boolean usable(Entry e) {
        if (e.own() != null && e.own().kind() == Own.Kind.NEW) return hangar().size() + 1 < yard.getInt("Slots");
        return unlock(e).isEmpty();
    }

    /** How to get what isn't yours yet. */
    static String howFound(Entry e, String unlock) {
        return e.tool() != null ? ShipRules.howFound(e.tool()) : ShipRules.howFound(unlock);
    }

    /** A press on a card. */
    abstract void press(Entry e, double mx, double my);

    /** The words over the shelf, in the order they stand. */
    List<? extends Shelf> shelves() {
        return List.of(Sort.values());
    }

    /** The shelf by the name of a group on it, for development screenshots. */
    Shelf shelf(String name) {
        return Sort.valueOf(name);
    }

    Tooltip tip(String key) {
        return Tooltip.create(Component.literal(word(key)));
    }

    /** Shows what helps with a goal, or with null the open shelf again. The ship itself never changes for it. */
    void want(@Nullable ShipGoals.Goal g) {
        goal = g;
        goals = searching = false;
        searched = "";
        rebuildWidgets();
        setFocused(row);
    }

    void open(Shelf gr) {
        group = gr;
        want(null);
    }

    void search() {
        searching = true;
        goals = false;
        rebuildWidgets();
    }

    /** What a module gives, the main thing first: "+6 thrust". Nearly everything gives some hull, so that comes last. */
    private static final List<String> GIVES = List.of("make", "ring", "thrust", "turn", "seats", "cargo", "pens", "energy", "turret", "belt", "carry", "shield", "refill", "mend", "throw", "spool", "found", "em", "lock", "aim", "hull", "stations", "fits");

    List<String> gives(Entry e) {
        ModuleVariant v = e.variant();
        List<String> out = new ArrayList<>();
        int[] n = v.gives().values();
        if (v.gun() != null) {
            var t = v.gun().numbers();
            String every = String.format(Locale.ROOT, "%.1f", t.cooldown() / 20.0), far = String.valueOf((int) t.range());
            out.add(t.damage() > 0 ? Tidepool.tr("voyage.editor.gives.gun", String.format(Locale.ROOT, t.damage() % 1 == 0 ? "%.0f" : "%.1f", t.damage()), every, far) : Tidepool.tr("voyage.editor.gives.gun_em", every, far));
            out.add(Tidepool.tr("voyage.editor.gives.shot", String.format(Locale.ROOT, "%.2f", t.energy() / 100.0)));
        }
        for (String key : GIVES) {
            int by = n[ModuleVariant.Gives.KEYS.indexOf(key)];
            if (by == 0) continue;
            // Against the plain part: "+30% repair speed". A drive says what mass it throws.
            if (key.equals("throw")) out.add(Tidepool.tr("voyage.editor.gives.throw", by));
            else if (key.equals("fits")) out.add(Tidepool.tr("voyage.editor.gives.fits", String.format(Locale.ROOT, "%.1f", by / 10.0)));
            else if (key.equals("stations")) out.add(Tidepool.tr("voyage.editor.gives.stations", by - 1));
            else if (key.equals("mend") || key.equals("spool") || key.equals("refill") || key.equals("found") || key.equals("em") || key.equals("lock") || key.equals("aim")) {
                if (by != 100) out.add((by > 100 ? "+" : "\u2212") + Math.abs(by - 100) + "% " + Tidepool.tr("voyage.editor.gives." + key));
            }
            else out.add((by > 0 ? "+" : "\u2212") + Math.abs(by) + " " + Tidepool.tr("voyage.editor.gives." + (key.equals("seats") && by == 1 ? "seat" : key)));
        }
        return out;
    }

    /** The rest there is to know of a module: what it weighs, wants and needs. The power it wants comes second, if it wants any. */
    List<String> asksFor(Entry e) {
        ModuleVariant v = e.variant();
        List<String> out = new ArrayList<>(List.of(weighs(v)));
        if (v.power() > 0) out.add(Tidepool.tr("voyage.editor.gives.power", v.power()));
        return out;
    }

    String weighs(ModuleVariant v) {
        return v.mass() + " " + word("voyage.editor.gives.mass");
    }
    /** What a card or a tool costs, in words. */
    static String items(Map<String, Integer> cost) {
        List<String> items = new ArrayList<>();
        cost.forEach((k, v) -> items.add(v + " " + Vehicles.itemWords(k)));
        return String.join(", ", items);
    }

    /** The part that is told about: under the mouse, in the hand, picked on the ship, or where the keys are on the shelf. */
    @Nullable
    Entry told(int mouseX, int mouseY) {
        int over = carried == null ? row.over(mouseX, mouseY) : -1;
        if (over >= 0) return shelf.get(over);
        if (carried != null) return carried;
        if (proposal != null && proposal.module() != null) return Entry.of(proposal.module());
        if (selected != null) return Entry.of(selected.id());
        if (design.onBelt(beltSlot) != null) return Entry.of(design.onBelt(beltSlot));
        return byKeys && row.isFocused() && row.focus() < shelf.size() ? shelf.get(row.focus()) : null;
    }

    /** The ship as it would be with what is in the hand, or with a card at its best place; or null. */
    @Nullable
    ShipLayout would(@Nullable Entry e) {
        if (carried != null) return snap == null || lifted != null ? null : shown();
        if (proposal != null) return proposal.ship();
        if (e == null || !shelf.contains(e) || selected != null && selected.id().equals(e.module())) return null;
        Object of = List.of(design, e.key(), mirror);
        if (!of.equals(wouldOf)) {
            wouldOf = of;
            would = e.module() != null ? ShipGoals.swap(design, e.module()).or(() -> Snap.best(design, e.module()).map(p -> with(design, Snap.placed(design, p, mirror)))).orElse(null)
                    : e.tool() != null ? design.belt().contains(e.tool()) || design.gun(e.tool()).isPresent() ? null : design.withBelt(design.belt().size(), e.tool())
                    : e.ship() != null ? design.withModules(ShipLayout.starter(e.ship()).modules()).withoutCoats() : null;
        }
        return would;
    }

    // ---- the flight check -------------------------------------------------------------------------------------

    /**
     * One line of the check.
     *
     * @param where the module at fault, or null when no one is
     * @param kind  the kind of module that is missing, or null
     * @param shelf where to look for what is missing, or null
     * @param deck  whether it is about the landing deck, and not the ship
     * @param why   why it matters, or ""
     * @param fix   what is offered for it
     */
    record Line(String text, boolean error, Placed where, ModuleKind kind, Shelf shelf, boolean deck, String why, java.util.function.Supplier<java.util.Optional<ShipFixes.Fix>> fix) {}

    /** What the pin is on and what mends that, worked out again only when the ship changes. What only could be better is pinned when it is asked for. */
    void lookOver() {
        if (pinnedFor == design) return;
        if (pinnedFor != null) {
            pinOn = 0;
            pinAsked = false;
        }
        pinnedFor = design;
        List<Line> all = issues();
        pinned = pinOn < all.size() && (pinAsked || all.get(pinOn).error() || advises()) ? all.get(pinOn) : null;
        mend = pinned == null ? null : pinned.fix().get().orElse(null);
        mends = mend == null || mend.how() != ShipFixes.How.ADD ? List.of() : Snap.best(design, mend.module()).map(p -> Snap.placed(design, p, mirror)).orElse(List.of());
    }

    /** Whether what isn't wrong, but could be better, is pinned without being asked for. */
    boolean advises() {
        return false;
    }

    boolean pins() {
        lookOver();
        return pinned != null && carried == null && proposal == null && step == null && !boxing && paintSlot < 0;
    }

    /** Puts the pin on the next thing that is wrong or could be better, and turns the view to it. After the last, only what is wrong is left. */
    void next() {
        lookOver();
        List<Line> all = issues();
        if (all.isEmpty()) return;
        int to = pinned == null ? 0 : pinOn + 1;
        unpick();
        pinAsked = to < all.size();
        pinOn = pinAsked ? to : 0;
        pinnedFor = null; // to look again, from there
        Tidepool.click();
        lookOver();
        if (pinned != null && pinned.where() != null) look(pinned.where());
        rebuildWidgets();
    }

    /** What the pin's button says, or "" where it offers nothing. */
    String offer() {
        if (pinned.deck()) return Tidepool.tr(lays() ? "voyage.editor.pin.lay" : "voyage.editor.pin.show");
        if (mend == null) return pinned.shelf() == null ? "" : Tidepool.tr("voyage.editor.pin.open", pinned.shelf().title());
        return switch (mend.how()) {
            case GO -> Tidepool.tr("voyage.editor.pin.go");
            case ADD -> mends.isEmpty() ? plain(mend.says()) : Tidepool.tr("voyage.editor.pin.add", Entry.of(mend.module()).title());
            case FIX -> plain(mend.says());
        };
    }

    /** What stands under what the pin says: why it matters, or what the player has to do there. */
    String because() {
        return plain(mend != null && mend.how() == ShipFixes.How.GO ? mend.says() : pinned.why());
    }

    static String plain(String s) {
        return s.replaceFirst("\\.$", "");
    }

    /** Does what the pin offers. Returns whether there was anything. */
    boolean mend() {
        if (!pins()) return false;
        if (pinned.deck()) {
            doDeck();
            return true;
        }
        if (mend == null) {
            if (pinned.shelf() == null) return false;
            open(pinned.shelf());
            return true;
        }
        switch (mend.how()) {
            case GO -> show(mend.where());
            case FIX -> {
                Tidepool.click();
                change(mend.ship());
            }
            case ADD -> {
                if (mends.isEmpty()) carry(Entry.of(mend.module()));
                else {
                    play(net.minecraft.sounds.SoundEvents.ANVIL_PLACE, 1.6f, 0.25f);
                    change(with(design, mends));
                }
            }
        }
        return true;
    }

    /** Where the pin stands, on the screen. */
    private float[] pinAt() {
        if (!mends.isEmpty()) return middle(mends.get(0));
        if (pinned.where() != null && design.modules().contains(pinned.where())) return middle(pinned.where());
        float[] m = middle(design);
        return onScreen(m[0], m[1], m[2]);
    }

    // ---- layout -----------------------------------------------------------------------------------------------

    /** Of a half of a split screen, where there is less room across. */
    boolean narrow() {
        return w < 400;
    }

    static int px(double fine) {
        return (int) Math.round(fine / Fine.from(1));
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        w = Fine.from(width);
        h = Fine.from(height);
        barY = px(h - 78);
        side.clear();
        main = pin = null;
        picker = null;
        hexBox = null;
        if (paintSlot >= 0) buildPaintPicker();
        else build();
    }

    /** What has the keys stays as it is laid out. */
    @Override
    protected void setInitialFocus() {}

    /** All that stands on the screen but the paint card. */
    void build() {
        double x = YardDraw.EDGE, right = w - YardDraw.EDGE;
        nameRoom = (w - 130) * 0.8;
        name(x, naming ? 120 : Math.min(w - 130, Tidepool.font().width(Tidepool.title(nameValue)) + 4));

        main = addRenderableWidget(FinePress.plaque(does(), this::refit));
        main.at(right - main.wide(), 9.5);
        main.active = canRefit();
        if (!doesTip().isEmpty()) main.setTooltip(Tooltip.create(Component.literal(doesTip())));
        for (FinePress b : words()) side.add(addRenderableWidget(b));
        laySide(sideTop());

        List<FinePress> over = tabs();
        for (FinePress b : over) x += addRenderableWidget(b).at(x, h - 75).wide() + (narrow() ? 8 : 12);
        tabsEnd = x;
        if (searching) {
            EditBox box = new EditBox(font, px(right - 100), px(h - 79), px(100), 14, Component.literal(Tidepool.tr("voyage.editor.search")));
            box.setHint(Component.literal(Tidepool.tr("voyage.editor.search")));
            box.setMaxLength(24);
            box.setValue(searched);
            box.setResponder(v -> {
                searched = v;
                fill();
            });
            addRenderableWidget(box);
            if (carried == null && proposal == null && selected == null && chosen.size() < 2) setFocused(box); // else the keys are for what is in the hand
            searchAt = right - 104;
        } else {
            FinePress b = FinePress.word(searchWord(), this::search);
            addRenderableWidget(b.at(searchAt = right - b.wide(), h - 75));
        }
        keys();
        lookOver();
        if (pinned != null) {
            pin = addRenderableWidget(FinePress.key("", offer(), this::mend));
            pin.visible = false; // until it is known where
        }
        addRenderableWidget(row.at(YardDraw.EDGE, rowTop(), w));
        fill();
        if (getFocused() == null) setFocused(row);
    }

    /** The name, or the box to write it in, from here. */
    void name(double x, double wide) {
        if (!naming) {
            addRenderableWidget(new Name(px(x), px(6), px(wide), px(15)));
            return;
        }
        EditBox box = new EditBox(font, px(x), px(5), px(wide), 14, Component.literal(Tidepool.tr("voyage.editor.name")));
        box.setMaxLength(ShipDesign.MAX_NAME); // a vehicle's name has as many
        box.setValue(nameValue);
        box.setResponder(v -> nameValue = v);
        addRenderableWidget(box);
        setFocused(box);
    }

    // What an editor of something else has its own of.

    /** Where the cards begin. */
    double rowTop() {
        return h - 46;
    }

    /** What the bone button says. */
    String does() {
        return Tidepool.tr("voyage.editor.refit");
    }

    /** What more there is to say of it, or "". */
    String doesTip() {
        return Tidepool.tr("voyage.editor.refit.tip");
    }

    String searchWord() {
        return Tidepool.tr("voyage.editor.search");
    }

    /** Where the words under the bone button begin: under what it costs. */
    abstract double sideTop();

    private void laySide(double y) {
        for (FinePress b : side) {
            b.at(w - YardDraw.EDGE - b.wide(), y);
            y += YardDraw.WORD;
        }
    }

    /** The words over the shelf: its tabs. */
    List<FinePress> tabs() {
        List<FinePress> out = new ArrayList<>();
        for (Shelf t : shelves()) out.add(FinePress.word(t.title(), () -> open(t)).on(() -> group == t && searched.isBlank()));
        return out;
    }

    /** The words under the bone button. */
    abstract List<FinePress> words();

    /** What the keys do now, in a line over the shelf. */
    abstract void keys();

    /** Leaves alone what was picked, carried or offered. */
    void unpick() {
        selected = null;
        beltSlot = -1;
        letGo();
    }

    void say(String s) {
        note = s;
        noteAt = Util.getMillis();
    }

    /** The name of what is built. A press on it changes it. */
    private final class Name extends AbstractWidget {
        Name(int x, int y, int wide, int high) {
            super(x, y, wide, high, Component.literal(nameValue));
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            naming = true;
            rebuildWidgets();
        }

        @Override
        public boolean keyPressed(int key, int scan, int mods) {
            if (!net.minecraft.client.gui.navigation.CommonInputs.selected(key)) return false;
            onClick(0, 0);
            return true;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            try (Fine f = Fine.open(g)) {
                String s = nameValue.isBlank() ? Tidepool.tr("voyage.editor.name") : nameValue;
                f.say(Tidepool.title(Tidepool.fit(font, s, (int) nameRoom)), YardDraw.EDGE, 8, isHoveredOrFocused() ? YardDraw.GOLD : YardDraw.WHITE, 0);
            }
            if (isHovered()) pendingTip = word("voyage.editor.name.tip");
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    // ---- leaving ----------------------------------------------------------------------------------------------

    /** Whether leaving would lose something. What others build in first person too is the plan, which stays. */
    boolean dirty() {
        return !shared && !current().equals(kept);
    }

    String sure() {
        return Tidepool.tr("voyage.editor.leave_sure");
    }

    /** With something to lose, Leave takes a second press. */
    @Override
    public void onClose() {
        if (dirty() && Util.getMillis() - leaving > SURE_MS) {
            leaving = Util.getMillis();
            say(sure());
            rebuildWidgets();
        } else leave();
    }

    /** Back to the dock, where it was opened from there. */
    void leave() {
        minecraft.setScreen(yard.getBoolean("Straight") || yard.getBoolean("None") ? null : new DockScreen(msg));
    }

    /** Leave asks again once a while has gone by. */
    void calm() {
        if (leaving == 0 || Util.getMillis() - leaving <= SURE_MS) return;
        leaving = 0;
        if (paintSlot < 0) rebuildWidgets();
    }

    // ---- looking ----------------------------------------------------------------------------------------------

    /** Where the ship is seen from. */
    enum Angle {
        TOP, SIDE, FRONT, FREE;

        String title() {
            return Tidepool.tr("voyage.editor.view." + name().toLowerCase(Locale.ROOT));
        }
    }

    void view(Angle a) {
        angle = a;
        turned = true;
        lookAt = null;
        zoomTarget = 1;
        // The way round that has the ship's nose toward the eye.
        float front = 0;
        for (int k = 1; k < 4; k++) if (near(90 * k, 0, 0, 0, 1) > near(front, 0, 0, 0, 1)) front = 90 * k;
        swing = switch (a) {
            case FRONT -> new float[]{front, 0};
            case SIDE -> new float[]{front - 90, 0};
            case TOP -> new float[]{front + 180, 89.9f};
            case FREE -> new float[]{home, 24};
        };
        Tidepool.click();
        rebuildWidgets();
    }

    /** One deck up or down; past the lowest and the highest all of them are shown again. */
    void deck(int by) {
        int top = 0;
        for (Placed p : design.modules()) top = Math.max(top, p.y());
        if (carried != null) top = Math.min(top + 1, space().high() - 1);
        showDeck(deck < 0 ? by > 0 ? 0 : top : deck + by > top || deck + by < 0 ? -1 : deck + by);
    }

    /** Shows one deck, or with -1 all of them. */
    void showDeck(int which) {
        deck = which;
        if (selected != null && !onDeck(selected)) selected = null;
        chosen.removeIf(p -> !onDeck(p));
        pointsFor = null;
        Tidepool.click();
        rebuildWidgets();
    }

    boolean onDeck(Placed p) {
        return deck < 0 || p.y() == deck;
    }

    // ---- editing ----------------------------------------------------------------------------------------------

    ShipLayout current() {
        return design.withName(nameValue);
    }

    /** The build space, which grows with a ship's class. */
    ShipLayout.Space space() {
        return design.space();
    }

    /** What is wrong with the ship as it is now, worked out again only when it changes. */
    final List<Line> issues() {
        if (checked != design) {
            issues = check();
            checked = design;
        }
        return issues;
    }

    /** What is wrong with the design, errors first. */
    List<Line> check() {
        ShipLayout l = design, was = from;
        List<Line> out = new ArrayList<>();
        for (FlightCheck.Issue i : FlightCheck.of(l, found, was, aboard))
            out.add(new Line(i.text(), i.error(), i.where(), i.kind(), i.kind() != null ? Sort.of(i.kind()) : i.code() == FlightCheck.Code.BELT ? Sort.WEAPONS : null, false,
                    ShipFixes.why(i), () -> ShipFixes.of(i, l, found, was)));
        // Whoever builds it is who flies it: a cockpit too small for them costs them some of its turning.
        var me = Minecraft.getInstance().player;
        double high = me == null ? 0 : dev.primordia.neoforge.form.Movement.drawnHeight(me);
        CockpitFit.issue(l, high).ifPresent(i -> out.add(new Line(i.text(), false, i.where(), i.kind(), Sort.of(i.kind()), false, ShipFixes.why(i), () -> CockpitFit.fix(i, l, high, found, was))));
        // The deck comes after what is wrong with the ship and before the warnings.
        String deck = dev.primordia.core.voyage.ship.DeckRules.says(l.shipClass(), deckState());
        if (!deck.isEmpty()) out.add((int) out.stream().filter(Line::error).count(), new Line(deck, true, null, null, null, true, dev.primordia.core.voyage.ship.DeckRules.why(l), java.util.Optional::empty));
        return out;
    }

    /** How the landing deck at this pad stands for the ship's class; ready where none is needed. */
    dev.primordia.core.voyage.ship.DeckRules.State deckState() {
        int[] n = yard.getCompound("Deck").getIntArray(dev.primordia.core.voyage.ship.DeckRules.far(design) ? "Far" : design.shipClass().name());
        return n.length < 3 ? dev.primordia.core.voyage.ship.DeckRules.State.READY : new dev.primordia.core.voyage.ship.DeckRules.State(n[0], n[1], n[2]);
    }

    /** The server laid some plates: the flight check is worked out again. */
    void deck(CompoundTag now) {
        yard.put("Deck", now);
        checked = pinnedFor = null;
        rebuildWidgets();
    }

    /** Whether the plates there are would do for the deck, with nothing in its way. */
    private boolean lays() {
        var stands = deckState();
        return stands.blocked() + stands.away() == 0 && yard.getCompound("Deck").getInt("Plates") > 0;
    }

    /** Lays the plates there are, or closes the screen and shows what is wanted in the world. */
    private void doDeck() {
        boolean lay = lays();
        Tidepool.click();
        act("lay", design.shipClass().name() + (dev.primordia.core.voyage.ship.DeckRules.far(design) ? "+" : ""), lay ? 1 : 0);
        if (!lay) minecraft.setScreen(null);
    }

    // ---- one plan with those who build in first person (Walks) ------------------------------------------------

    /** The ship on the pad's body, or -1; the number of the plan this layout was made from; and the plan as the server has it. */
    private int bodyId = -1, planRev;
    private ShipLayout synced;
    /** Whether anyone is building this ship in first person now: then this screen's layout is the plan they see, and theirs is this one. */
    private boolean shared;

    /** Whether the ship on the pad is what is being changed here: not a new ship, nor one in the hangar. */
    private boolean onThePad() {
        return !fresh && bodyId >= 0 && !yard.getBoolean("None");
    }

    /**
     * The server's plan for a ship, as it tells everyone who sees it. While nobody builds in first person this screen keeps
     * its own layout, as ever. While somebody does, a plan that isn't this layout is theirs and takes its place: Undo starts
     * again from there, so that it never takes off what another builder put on.
     *
     * @param reset the server left out what this screen sent, and this is the plan to go on from
     */
    void planned(int ship, @org.jetbrains.annotations.Nullable ShipLayout plan, int walkers, int rev, boolean reset) {
        if (ship != bodyId || !onThePad()) return;
        if (!reset && rev < planRev) return; // the answer to an older layout of ours; the answer to the last one follows
        planRev = rev;
        shared = walkers > 0;
        ShipLayout server = plan == null ? from : plan;
        boolean news = !server.equals(synced);
        synced = server;
        if (!shared || !news || server.withName(design.name()).equals(design)) return;
        drop();
        design = server.withName(design.name());
        synced = design;
        undo.clear();
        redo.clear();
        settle();
        say(Tidepool.tr("voyage.walk.plan_moved"));
    }

    /** The view stays with the ship. While others build in first person, whatever changed here goes to the plan, with the number of the plan it came from. */
    @Override
    public void tick() {
        super.tick();
        calm();
        if (!shared || !onThePad() || design.equals(synced)) return;
        PacketDistributor.sendToServer(new dev.primordia.neoforge.voyage.Walks.Act(msg.pos(), yard.getUUID("Owner"), "set",
                design.withName(from.name()).equals(from) ? "" : design.encode(), planRev, 0, 0, 0));
        synced = design;
        planRev++; // what the plan's number will be when the server has taken it
    }

    /** Every change goes through here, so each is one undo step. */
    void change(ShipLayout next) {
        proposal = null;
        if (!next.equals(design)) {
            undo.push(design);
            redo.clear();
            design = next;
            note = "";
        }
        settle();
    }

    /** After the ship changed some way: forget what is picked if it is gone, and build the widgets again. */
    private void settle() {
        if (selected != null && !design.modules().contains(selected)) selected = null;
        chosen.removeIf(p -> !design.modules().contains(p));
        if (beltSlot >= design.belt().size()) beltSlot = -1;
        rebuildWidgets();
    }

    void undo() {
        step(undo, redo);
    }

    void redo() {
        step(redo, undo);
    }

    private void step(Deque<ShipLayout> back, Deque<ShipLayout> ahead) {
        if (back.isEmpty()) return;
        drop();
        ahead.push(design);
        design = back.pop();
        Tidepool.click();
        settle();
    }

    /** The ship with a module in the place of the one of its kind that it has, for what a ship has only one of; else null. */
    @Nullable
    ShipLayout swapped(String id) {
        return ShipGoals.swap(design, id).orElse(null);
    }

    /** Takes what a card stands for: a module or a tool is carried from here, and a ship takes the place of the one on the pad. */
    void pick(Entry e, double mx, double my) {
        drop();
        if (e.own() != null) {
            Tidepool.click();
            selected = null;
            beltSlot = -1;
            focus = null;
            undo.clear();
            redo.clear();
            take(e.own());
            rebuildWidgets();
            return;
        }
        if (e.module() == null && e.tool() == null) {
            ShipLayout s = e.ship() == null ? ShipLayout.empty(nameValue) : ShipLayout.starter(e.ship());
            // A name still a starter's follows the ship; one the player typed stays.
            boolean plain = nameValue.isBlank();
            for (Hull h : Hull.values()) plain |= nameValue.equals(h.title);
            if (plain && e.ship() != null) nameValue = e.ship().title;
            selected = null;
            focus = null;
            play(net.minecraft.sounds.SoundEvents.ANVIL_PLACE, 1.4f, 0.25f);
            change(design.withModules(s.modules()).withoutCoats().withName(nameValue));
            return;
        }
        ShipLayout swapped = e.module() == null ? null : swapped(e.module());
        if (swapped != null) { // a ship has one of these: it is offered in the old one's place
            Placed old = design.of(e.variant().kind()).get(0);
            proposal = new ShipFixes.Fix(ShipFixes.How.FIX, e.module(), old, swapped, Tidepool.tr("voyage.goal.swap", e.title(), Entry.of(old.id()).title()));
            Tidepool.click();
            look(old);
            rebuildWidgets();
            press(mx, my);
            return;
        }
        carry(e);
        press(mx, my);
    }

    /** A whole one was picked in the list. */
    void take(Own own) {
        switch (own.kind()) {
            case OUT -> startOut();
            case NEW -> {
                startNew();
                say(Tidepool.tr("voyage.hangar.new.note"));
            }
            case PLAN -> {
                nameValue = own.ship().name();
                change(own.ship());
            }
        }
    }

    /** Takes a module or a tool in the hand. */
    void carry(Entry e) {
        drop();
        carried = e;
        turn = 0;
        flip = false;
        selected = null;
        chosen.clear();
        beltSlot = -1;
        Tidepool.click();
        rebuildWidgets();
    }

    /** Lets go of what is carried, offered or picked. */
    void letGo() {
        drop();
        chosen.clear();
        rebuildWidgets();
    }

    /** Takes what is offered. */
    void accept() {
        ShipLayout next = proposal.ship();
        play(net.minecraft.sounds.SoundEvents.ANVIL_PLACE, 1.6f, 0.25f);
        change(next);
    }

    /** Puts the group down where it is held. */
    private void putGroup() {
        int[] by = step;
        List<Placed> to = chosen.stream().map(p -> p.to(p.x() + by[0], p.y() + by[1], p.z() + by[2], p.turn(), p.flip())).toList();
        ShipLayout next = Snap.moved(design, chosen, by[0], by[1], by[2]).orElse(design);
        step = null;
        pressed = null;
        if (next.equals(design)) {
            rebuildWidgets();
            return;
        }
        play(net.minecraft.sounds.SoundEvents.ANVIL_PLACE, 1.6f, 0.25f);
        undo.push(design);
        redo.clear();
        design = next;
        chosen.clear();
        chosen.addAll(to);
        settle();
    }

    private void press(double mx, double my) {
        down = true;
        moved = false;
        pressX = mx;
        pressY = my;
    }

    /** Lets go of whatever is carried without changing anything. */
    void drop() {
        carried = null;
        lifted = null;
        fromBelt = -1;
        snap = null;
        padAt = null;
        step = null;
        boxing = false;
        proposal = null;
        pressed = null;
        down = false;
        devHeld = false;
    }

    /** The module on the other side of {@code p}, when the mirror is on and there is one just like it. */
    Placed twin(Placed p) {
        if (!mirror) return null;
        Placed there = p.mirrored();
        return p.over(there) ? null : design.at(there.x(), there.y(), there.z()).filter(q -> q.id().equals(p.id()) && q.x() == there.x() && q.z() == there.z()).orElse(null);
    }

    /** The ship without what is being carried off it. */
    ShipLayout base() {
        return lifted == null ? design : without(lifted);
    }

    private ShipLayout without(Placed p) {
        Placed t = twin(p);
        ShipLayout l = design.remove(p);
        return t == null ? l : l.remove(t);
    }

    /** {@code l} with the paint the section of {@code was} had on the design moved to where {@code now} stands. */
    private ShipLayout recoat(ShipLayout l, Placed was, Placed now) {
        return design.coat(was.x(), was.y(), was.z()).map(c -> l.withCoats(List.of(c.to(now.x(), now.y(), now.z())))).orElse(l);
    }

    static ShipLayout with(ShipLayout l, List<Placed> all) {
        for (Placed p : all) l = l.place(p);
        return l;
    }

    /** Puts down what is carried here. Returns whether that did something. */
    private boolean put(double mx, double my) {
        if (carried.tool() != null) return putTool(mx, my);
        Placed at = devHeld ? snap : snapAt(mx, my);
        if (at == null) return false;
        place(at);
        return true;
    }

    void place(Placed at) {
        ShipLayout next = with(base(), Snap.placed(base(), at, mirror));
        // A module carried off the ship takes its section's paint with it.
        if (lifted != null) next = recoat(next, lifted, at);
        boolean more = hasShiftDown() && lifted == null;
        Entry again = carried;
        drop();
        if (more) carried = again;
        else selected = at;
        play(net.minecraft.sounds.SoundEvents.ANVIL_PLACE, 1.6f, 0.25f);
        change(next);
    }

    /** A belt tool goes in the slot under the mouse, or the next free one from anywhere over the ship. One of each. */
    private boolean putTool(double mx, double my) {
        int at = beltAt(mx, my);
        if (at < 0 && (fromBelt >= 0 || !inPreview(mx, my))) return false;
        fit(carried.tool(), at);
        return true;
    }

    void fit(ShipPart t, int at) {
        ShipLayout next = design;
        int had = next.belt().indexOf(t);
        if (next.gun(t).isPresent() && fromBelt < 0) { // its module is that weapon already
            drop();
            say(Tidepool.tr("voyage.editor.gun_aboard", next.called(t)));
            settle();
            return;
        }
        if (had >= 0) next = next.withBelt(had, null);
        int slots = ShipStats.of(design).belt();
        int to = Math.min(at < 0 ? next.belt().size() : at, next.belt().size());
        if (to >= Math.max(1, slots)) {
            drop();
            say(Tidepool.tr("voyage.editor.belt_full"));
            settle();
            return;
        }
        next = next.withBelt(to, t);
        drop();
        beltSlot = next.belt().indexOf(t);
        selected = null;
        play(net.minecraft.sounds.SoundEvents.ANVIL_PLACE, 1.6f, 0.25f);
        change(next);
    }

    /** Takes off the module or the tool that is picked (or being carried off the ship), with its twin when the mirror is on. */
    void remove() {
        if (chosen.size() > 1) {
            ShipLayout next = design;
            for (Placed p : chosen) next = next.remove(p);
            chosen.clear();
            drop();
            play(net.minecraft.sounds.SoundEvents.ITEM_FRAME_REMOVE_ITEM, 1f, 0.6f);
            change(next);
            return;
        }
        Placed p = lifted != null ? lifted : selected;
        int slot = fromBelt >= 0 ? fromBelt : beltSlot;
        // The Ward shield is a module as well as a tool: it leaves the belt when the module comes off.
        if (p == null && design.onBelt(slot) == ShipPart.WARD_SHIELD) p = design.of(ModuleKind.SHIELD).get(0);
        else if (p == null && design.onBelt(slot) != null) p = design.gun(design.onBelt(slot)).orElse(null);
        if (p == null && design.onBelt(slot) == null) return;
        ShipLayout next = p != null ? without(p) : design.withBelt(slot, null);
        drop();
        play(net.minecraft.sounds.SoundEvents.ITEM_FRAME_REMOVE_ITEM, 1f, 0.6f);
        change(next);
    }

    void turn() {
        around(1, false);
    }

    void flip() {
        around(0, true);
    }

    /** Turns or flips what is carried, or else the module that is picked where it stands. */
    private void around(int quarter, boolean over) {
        if (carried != null) {
            turn = turn + quarter & 3;
            flip ^= over;
            Tidepool.click();
            return;
        }
        if (selected == null) return;
        Placed p = selected, next = p.to(p.x(), p.y(), p.z(), p.turn() + quarter, p.flip() ^ over);
        boolean pair = twin(p) != null;
        if (next.size().cells() > 1 && !Snap.fits(without(p), next)) { // it would take the place of others
            say(Tidepool.tr("voyage.editor.no_room"));
            return;
        }
        ShipLayout l = recoat(without(p).place(next), p, next);
        if (pair && next.size().cells() > 1 && !Snap.fits(l, next.mirrored())) {
            say(Tidepool.tr("voyage.editor.no_room"));
            return;
        }
        if (pair) l = recoat(l.place(next.mirrored()), p.mirrored(), next.mirrored());
        selected = next;
        Tidepool.click();
        change(l);
    }

    void toggleMirror() {
        mirror = !mirror;
        pinnedFor = null;
        Tidepool.click();
        rebuildWidgets();
    }

    /** Picks a module and turns the view to it. */
    void show(Placed p) {
        selected = p;
        beltSlot = -1;
        look(p);
        rebuildWidgets();
    }

    /** How near the eye a step across, up and along the ship comes, seen from these angles. */
    float near(float yaw, float pitch, float x, float y, float z) {
        return ShipPreview.nearness(yaw, pitch, x, y, z);
    }

    void look(Placed p) {
        if (!onDeck(p)) deck = -1;
        angle = Angle.FREE;
        lookAt = p.centre();
        zoomTarget = 1.5f;
        turned = true;
        // Of the angles round the ship, the one that brings the module nearest.
        float[] mid = middle(design);
        double best = -1e9;
        for (int k = 0; k < 8; k++) for (float tip : new float[]{24, -10}) {
            float turn = 35 + 45 * k;
            double near = near(turn, tip, lookAt[0] - mid[0], lookAt[1] - mid[1], lookAt[2] - mid[2]) + (tip > 0 ? 0.3 : 0);
            if (near > best) {
                best = near;
                swing = new float[]{turn, tip};
            }
        }
    }

    private static void play(net.minecraft.sounds.SoundEvent sound, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    /** What it costs doesn't matter here: the dry dock takes it from the chests by the pad, and waits for what is missing. */
    boolean canRefit() {
        return !current().equals(from) && issues().stream().noneMatch(Line::error) && fits();
    }

    /** Whether everyone and everything aboard has a place on the ship as it is now: the server won't throw anything out. */
    private boolean fits() {
        ShipStats s = ShipStats.of(design);
        return aboard.fits(s) && aboard.crew() <= s.seats();
    }

    void refit() {
        guide.built();
        PacketDistributor.sendToServer(new VoyagePayloads.Refit(msg.pos(), yard.getUUID("Owner"), current().encode(), fresh));
        minecraft.setScreen(null);
    }

    // ---- Walk mode --------------------------------------------------------------------------------------------

    /** Whether the ship on the pad can be built in first person from here: there is one, and this isn't a new ship. */
    boolean canWalk() {
        return !fresh && !yard.getBoolean("None") && !yard.getBoolean("Crippled") && !yard.getBoolean("Visit");
    }

    /** Tab: out of the Overview and onto the ship in first person, on the same plan (this design as it stands). */
    void walk() {
        String start = design.equals(from) ? "" : design.encode();
        PacketDistributor.sendToServer(new dev.primordia.neoforge.voyage.Walks.Act(msg.pos(), yard.getUUID("Owner"), "enter", start, 0, 0, 0, 0));
        minecraft.setScreen(null);
    }

    // ---- paint ------------------------------------------------------------------------------------------------

    /** The trim of what has none of its own. */
    int speciesPaint() {
        return ShipClient.speciesPaint(Minecraft.getInstance().player);
    }

    /** The three colours a paint slot can be: plates, trim and glow. */
    static final String[] PAINT_KEYS = {"voyage.editor.paint.plates", "voyage.editor.paint.trim", "voyage.editor.paint.glow"};

    /** What comes with a slot: white plates, trim in your species colour, glow as each module has it. */
    int stockColour(int slot) {
        return slot == 1 ? speciesPaint() : 0xFFFFFF;
    }

    /** What the button for the stock colour paints a whole ship. */
    int stock(int slot) {
        return ShipLayout.STOCK;
    }

    private static int own(ShipLayout d, int slot) {
        return slot == 0 ? d.hullPaint() : slot == 1 ? d.trimPaint() : d.glowPaint();
    }

    private static int own(ShipLayout.Coat c, int slot) {
        return slot == 0 ? c.plates() : slot == 1 ? c.trim() : c.glow();
    }

    /** The colour a paint slot shows: of the first section being painted, else the design's own, or what it comes with. */
    int slotColour(ShipLayout d, int slot) {
        if (!painting.isEmpty()) {
            Placed p = painting.iterator().next();
            ShipLayout.Colours c = d.colours(p);
            int v = slot == 0 ? c.plates() : slot == 1 ? c.trim() : c.glow();
            return v >= 0 ? v : stockColour(slot);
        }
        int v = own(d, slot);
        return v >= 0 ? v : stockColour(slot);
    }

    /** The design with a slot painted {@code rgb}: on the sections being painted, or the whole ship. */
    ShipLayout painted(ShipLayout d, int slot, int rgb) {
        if (painting.isEmpty())
            return d.withPaint(slot == 0 ? rgb : d.hullPaint(), slot == 1 ? rgb : d.trimPaint(), slot == 2 ? rgb : d.glowPaint());
        List<ShipLayout.Coat> coats = new ArrayList<>();
        for (Placed p : painting) {
            ShipLayout.Coat c = d.coat(p.x(), p.y(), p.z()).orElse(new ShipLayout.Coat(p.x(), p.y(), p.z(), ShipLayout.STOCK, ShipLayout.STOCK, ShipLayout.STOCK));
            coats.add(new ShipLayout.Coat(p.x(), p.y(), p.z(), slot == 0 ? rgb : c.plates(), slot == 1 ? rgb : c.trim(), slot == 2 ? rgb : c.glow()));
        }
        ShipLayout out = d.withCoats(coats);
        if (out == d && !coats.isEmpty() && coats.stream().anyMatch(c -> d.coat(c.x(), c.y(), c.z()).filter(c::equals).isEmpty()))
            say(word("voyage.editor.paint.too_many"));
        return out;
    }

    void openPaint(int slot) {
        if (paintSlot < 0) {
            paintOpenedWith = design;
            // What is picked is what gets painted; nothing picked paints the whole ship.
            painting.clear();
            if (!chosen.isEmpty()) painting.addAll(chosen);
            else if (selected != null) painting.add(selected);
        } else rememberColour();
        paintSlot = slot;
        deck = -1;
        play(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_PAINT.get(), 0.9f + slot * 0.1f, 0.6f);
        rebuildWidgets();
    }

    /** Done (or Esc): keep the colours, as one undo step. */
    void closePaint() {
        rememberColour();
        if (paintOpenedWith != null && !paintOpenedWith.equals(design)) {
            undo.push(paintOpenedWith);
            redo.clear();
        }
        paintSlot = -1;
        paintOpenedWith = null;
        testing = 0;
        rebuildWidgets();
    }

    void rememberColour() {
        if (paintSlot < 0 || paintOpenedWith == null) return;
        int now = slotColour(design, paintSlot);
        if (now != slotColour(paintOpenedWith, paintSlot)) recentColours = PaintColours.remember(recentColours, now);
    }

    void setColour(int rgb) {
        design = painted(design, paintSlot, rgb);
        String hex = String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF);
        if (hexBox != null && !hexBox.getValue().equalsIgnoreCase(hex)) hexBox.setValue(hex);
    }

    /** A click on the ship while painting: that module's section is what gets painted (Shift adds or takes it away), off the ship the whole ship. */
    private void paintPick(double mx, double my) {
        rememberColour();
        Placed p = moduleAt(mx, my);
        if (p == null) painting.clear();
        else if (hasShiftDown()) {
            if (!painting.remove(p)) painting.add(p);
        } else if (painting.size() == 1 && painting.contains(p)) painting.clear();
        else {
            painting.clear();
            painting.add(p);
            // With the mirror on, its twin is painted too.
            Placed t = twin(p);
            if (t != null) painting.add(t);
        }
        Tidepool.click();
        rebuildWidgets();
    }

    /** The paints kept to use again, from the server: a slot's three colours, or empty. */
    List<java.util.Optional<ShipPalettes.Palette>> palettes() {
        List<String> lines = new ArrayList<>();
        var list = yard.getCompound("Learn").getList("Palettes", Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) if (!list.getString(i).isEmpty()) lines.add(ShipPalettes.line(i, ShipPalettes.Palette.decode(list.getString(i)).orElse(new ShipPalettes.Palette(-1, -1, -1))));
        return ShipPalettes.read(lines);
    }

    /** Keeps the colours now on the ship (or the section) in a slot, here and on the server. */
    void keepPalette(int slot) {
        ShipPalettes.Palette pal = new ShipPalettes.Palette(slotColour(design, 0), slotColour(design, 1), slotColour(design, 2));
        // What comes with it is kept as that, so a palette follows whoever uses it.
        if (painting.isEmpty()) pal = ShipPalettes.Palette.of(design);
        act("learn", "palette:" + slot + "=" + pal.encode(), 0);
        CompoundTag learn = yard.getCompound("Learn");
        var list = learn.getList("Palettes", Tag.TAG_STRING);
        while (list.size() < ShipPalettes.SLOTS) list.add(net.minecraft.nbt.StringTag.valueOf(""));
        list.set(slot, net.minecraft.nbt.StringTag.valueOf(pal.encode()));
        learn.put("Palettes", list);
        yard.put("Learn", learn);
        say(Tidepool.tr("voyage.editor.paint.kept", slot + 1));
        rebuildWidgets();
    }

    void usePalette(ShipPalettes.Palette pal) {
        rememberColour();
        if (painting.isEmpty()) design = pal.on(design);
        else for (int slot = 0; slot < 3; slot++) {
            int v = slot == 0 ? pal.plates() : slot == 1 ? pal.trim() : pal.glow();
            design = painted(design, slot, v);
        }
        Tidepool.click();
        rebuildWidgets();
    }

    /** How high the strip over the picker is, which says what is being painted. */
    int paintStrip() {
        return 20;
    }

    /** The creature editor's picker card, low on the right so the ship stays in view, with the palettes over it. */
    void buildPaintPicker() {
        int x = Math.max(4, width - PaintPicker.W - 6), y = Math.max(4 + paintStrip(), height - PaintPicker.H - 6);
        double k = Fine.from(1), left = (x + 8) * k, right = (x + PaintPicker.W - 8) * k;
        int colour = slotColour(design, paintSlot);
        picker = new PaintPicker(x, y, null, PALETTE, () -> recentColours, colour, this::setColour);
        addRenderableWidget(picker);
        double at = left;
        for (int i = 0; i < 2; i++) {
            final int slot = i;
            FinePress b = FinePress.word(word(PAINT_KEYS[i]), () -> { if (slot != paintSlot) openPaint(slot); }).on(() -> slot == paintSlot);
            at += addRenderableWidget(b).at(at, (y + 9) * k).wide() + 14;
        }
        EditBox hex = new EditBox(font, x + PaintPicker.NOW_X, y + PaintPicker.NOW_Y + PaintPicker.NOW_H + 4, PaintPicker.NOW_W, 14,
                Component.literal(Tidepool.tr("voyage.editor.paint.hex")));
        hex.setMaxLength(7);
        hex.setValue(String.format(Locale.ROOT, "#%06X", colour));
        hex.setResponder(v -> {
            int rgb = PaintColours.parseHex(v);
            if (rgb < 0 || rgb == slotColour(design, paintSlot)) return;
            setColour(rgb);
            picker.show(rgb);
        });
        hexBox = hex;
        addRenderableWidget(hex);

        double foot = (y + PaintPicker.H) * k - Fine.PLAQUE_H - 5;
        boolean section = !painting.isEmpty();
        FinePress plain = FinePress.word(word(section ? "voyage.editor.paint.like_ship" : "voyage.editor.paint.stock"), () -> {
            design = painted(design, paintSlot, section ? ShipLayout.STOCK : stock(paintSlot));
            rebuildWidgets();
        });
        plain.setTooltip(tip(section ? "voyage.editor.paint.like_ship.tip" : "voyage.editor.paint.stock.tip"));
        addRenderableWidget(plain.at(left, foot + 3.5));
        FinePress revert = FinePress.word(Tidepool.tr("voyage.editor.paint.revert"), () -> {
            design = paintOpenedWith;
            rebuildWidgets();
        });
        revert.active = paintOpenedWith != null && !paintOpenedWith.equals(design);
        addRenderableWidget(revert.at(left + plain.wide() + 14, foot + 3.5));
        FinePress done = addRenderableWidget(FinePress.plaque(Tidepool.tr("voyage.editor.paint.done"), this::closePaint));
        done.at(right - done.wide(), foot);

        // Over the card: what is being painted.
                if (section) {
            FinePress whole = FinePress.word(word("voyage.editor.paint.whole"), () -> {
                rememberColour();
                painting.clear();
                rebuildWidgets();
            });
            addRenderableWidget(whole.at(right - whole.wide(), (y - 15) * k));
        }
    }

    /** What the paint card stands on, with the line that says what is being painted. */
    private void renderPaintScope(Fine f) {
        double k = Fine.from(1), x = picker.getX() * k, y = picker.getY() * k;
        f.box(x, y - (paintStrip() - 2) * k, PaintPicker.W * k, (paintStrip() - 4) * k, PaintPicker.BACK);
        String what = painting.isEmpty() ? word("voyage.editor.paint.scope.ship") : Tidepool.tr("voyage.editor.paint.scope.sections", painting.size());
        double room = (PaintPicker.W - 16) * k - (painting.isEmpty() ? 0 : font.width(word("voyage.editor.paint.whole")) + 8);
        f.say(YardDraw.text(Tidepool.fit(font, what, (int) room)), x + 8 * k, y - 15 * k, YardDraw.WHITE, 0);
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** The pad in the world is behind it. Where that isn't near, a dark yard, with nothing but the ship lit. */
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (YardView.on()) return;
        backdrop(g);
        g.flush();
        com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX); // the ship reaches behind it
    }

    /** What stands behind the ship where its pad isn't seen. */
    void backdrop(GuiGraphics g) {
        g.fillGradient(0, 0, width, height, 0xFF141B26, 0xFF07090E);
    }

    /** The dots that mark the space there is to build in. */
    int spaceDots() {
        return 0x70F3E2C2;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        pendingTip = null;
        List<Integer> colours = List.of(slotColour(design, 1), slotColour(design, 0));
        pictures.frame(g, colours);
        cards.frame(g, colours);
        renderBackground(g, mouseX, mouseY, partialTick);
        if (paintSlot < 0 && carried != null && !devHeld) snap = carried.module() == null ? null : padAt != null ? padAt : snapAt(mouseX, mouseY);
        if (paintSlot < 0 && step != null && !devHeld) step = stepAt(mouseX, mouseY);
        renderPreview(g, partialTick);
        g.flush();
        com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX); // all else is over the ship, however near it comes
        if (paintSlot >= 0) {
            if (view != null) for (Placed p : painting) cell(g, p, GOLD);
            try (Fine f = Fine.open(g)) {
                renderPaintScope(f);
                if (!note.isEmpty() && Util.getMillis() - noteAt < SAY_MS) YardDraw.note(f, note, h - 14);
            }
            for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
            return;
        }
        if (view != null) renderFrames(g, mouseX, mouseY);
        Entry e = told(mouseX, mouseY);
        try (Fine f = Fine.open(g)) {
            YardDraw.shades(f, shadeTop(e));
            left(f, e, Fine.from(mouseX), Fine.from(mouseY));
            pay(f, e, Fine.from(mouseX), Fine.from(mouseY));
            tell(f, e);
            said(f, e);
            pin(f);
            if (shelf.isEmpty()) f.say(YardDraw.text(Tidepool.tr(searched.isBlank() ? "voyage.editor.none_mine" : "voyage.editor.none_found")), YardDraw.EDGE, h - 30, YardDraw.SOFT, 0);
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
        if (carried != null && snap == null && !devHeld && padAt == null) thumb(g, carried, mouseX, mouseY, 26);
        if (carried == null && step == null && !orbiting && !boxing && !overWidget(mouseX, mouseY) && view != null && pendingTip == null) {
            Placed hot = moduleAt(mouseX, mouseY);
            if (hot != null) pendingTip = Entry.of(hot.id()).title();
        }
        if (pendingTip != null && carried == null && step == null && !rightDown) tip(g, mouseX, mouseY);
    }

    /** By the mouse, or under the pin where it would cover that. */
    void tip(GuiGraphics g, int mouseX, int mouseY) {
        List<net.minecraft.util.FormattedCharSequence> lines = new ArrayList<>();
        for (String part : pendingTip.split("\n")) lines.addAll(font.split(Component.literal(part), 180));
        int wide = lines.stream().mapToInt(font::width).max().orElse(0), y = mouseY;
        if (pinBox != null && mouseX + 8 < pinBox[2] && mouseX + 16 + wide > pinBox[0] && mouseY - 16 < pinBox[3] && mouseY + 10 * lines.size() > pinBox[1])
            y = (int) pinBox[3] + 17;
        g.renderTooltip(font, lines, mouseX, y);
    }

    /** Where the shade under the words at the foot begins: it reaches higher while there is something to tell. */
    double shadeTop(@Nullable Entry e) {
        return e == null ? h - 90 : h - 108;
    }

    /** Top left: the numbers. With a card pointed at or a part in the hand they show what they would be with it. */
    abstract void left(Fine f, @Nullable Entry e, double mx, double my);

    /** Under the bone button: what it costs. */
    abstract void pay(Fine f, @Nullable Entry e, double mx, double my);

    private Object payOf;
    private ShipCost.Change payIs;

    private ShipCost.Change payFor(ShipLayout l) {
        if (!l.equals(payOf)) {
            payIs = ShipCost.refit(from, l, owed);
            payOf = l;
        }
        return payIs;
    }

    /** How many of an item there are to pay with: what is carried, and what lies in the chests by the pad. */
    int have(String item) {
        var p = Minecraft.getInstance().player;
        return (p == null ? 0 : Vehicles.count(p, item)) + yard.getCompound("Chests").getInt(item);
    }

    /** What a part is, gives and asks for. */
    abstract void tell(Fine f, @Nullable Entry e);

    /** What just happened, or what to do with what is in the hand. */
    private void said(Fine f, @Nullable Entry e) {
        String s = !note.isEmpty() && Util.getMillis() - noteAt < SAY_MS ? note : proposal != null ? proposal.says() + " " + word("voyage.editor.hint.fix")
                : step != null || chosen.size() > 1 ? word("voyage.editor.hint." + (step != null ? "step" : "group")) : "";
        if (!s.isEmpty()) YardDraw.note(f, s, noteFoot(e));
    }

    /** Where the last line of a note is: over what is told of a part. */
    double noteFoot(@Nullable Entry e) {
        return e == null ? h - 106 : h - 127;
    }

    /** How low the pin may stand. */
    double pinFoot() {
        return h - 176;
    }

    /** What is wrong, at the place, with what mends it under that. */
    private void pin(Fine f) {
        pinBox = null;
        if (pin == null) return;
        String offer = pins() ? offer() : "", why = pins() ? because() : "";
        pin.visible = view != null && !offer.isEmpty();
        if (!pins() || view == null) return;
        float[] at = pinAt();
        String text = plain(pinned.text());
        double top = why.isEmpty() ? 92 : 62, y = Math.clamp(Fine.from(at[1]) - 14, top, Math.max(top, pinFoot())), left = Math.max(YardDraw.EDGE, numbersTo) + 10, right = w - YardDraw.EDGE;
        for (FinePress b : side) if (b.top() < y + 38 && b.top() + YardDraw.WORD > y) right = Math.min(right, b.left() - 8);
        double room = Math.min(right - left, 230), wide = Math.min(room, Math.max(Math.max(font.width(text), font.width(why)), pin.wide()));
        double x = Math.clamp(Fine.from(at[0]) + 8, left, Math.max(left, right - wide));
        f.sprite("pip_gold", x - 6, y + 1, 8, 10);
        double under = YardDraw.lines(f, text, x, y, room, pinned.error() ? YardDraw.BAD : YardDraw.GOLD) + 3;
        if (!why.isEmpty()) under = YardDraw.lines(f, why, x, under - 3, room, YardDraw.SOFT) + 3;
        pin.setKey(selected == null ? "F" : "");
        pin.at(x, under);
        double unit = Fine.from(1);
        pinBox = new double[]{(x - 6) / unit, y / unit, (x + wide) / unit, (under + 13) / unit};
    }

    // ---- the ship ---------------------------------------------------------------------------------------------

    /** The middle of a ship in its build space, in cells: what the view turns about. */
    static float[] middle(ShipLayout l) {
        if (l.modules().isEmpty()) return new float[]{ShipLayout.MIDDLE + 0.5f, 1.5f, 3.5f};
        ShipMesh.Model m = ShipMesh.model(l);
        float[] o = m.origin();
        return new float[]{-o[0] / ShipLayout.WIDE, (float) (-o[1] / ShipLayout.HIGH + m.frame().high() * 8 / ShipLayout.HIGH), -o[2] / ShipLayout.WIDE};
    }

    /** The ship as it would be with what is carried, or offered, in its place. */
    ShipLayout shown() {
        if (proposal != null) return proposal.ship();
        if (step != null) return Snap.moved(design, chosen, step[0], step[1], step[2]).orElse(design);
        return snap == null ? base() : with(base(), Snap.placed(base(), snap, mirror));
    }

    /** Some of a ship's modules as a ship of their own, in its colours. */
    static ShipLayout only(ShipLayout l, java.util.function.Predicate<Placed> which, boolean tools) {
        return new ShipLayout(l.name(), l.modules().stream().filter(which).toList(), tools ? l.belt() : List.of(), l.hullPaint(), l.trimPaint(), l.glowPaint(), l.coats());
    }

    /** Goes on toward where the view is to be. */
    void easeView() {
        zoom += (zoomTarget - zoom) * 0.3f;
        if (swing != null) {
            float by = net.minecraft.util.Mth.wrapDegrees(swing[0] - yaw);
            yaw += by * 0.25f;
            pitch += (swing[1] - pitch) * 0.25f;
            if (Math.abs(by) < 0.3f && Math.abs(swing[1] - pitch) < 0.3f) {
                yaw = swing[0];
                pitch = swing[1];
                swing = null;
            }
        }
    }

    /** What is seen of the ship: the decks that are shown, the others faint, and what isn't on it yet see-through; and a plate on each face where what is carried can join. */
    void layers(List<ShipPreview.Layer> layers, List<ShipPreview.Plate> plates) {
        ShipLayout all = shown(), sure = proposal != null || step != null ? design : base();
        Set<Placed> new_ = new HashSet<>(all.modules());
        new_.removeAll(sure.modules());
        boolean ghosts = paintSlot < 0 && !new_.isEmpty();
        java.util.function.Predicate<Placed> stays = p -> !ghosts || !new_.contains(p);
        layers.add(new ShipPreview.Layer(deck < 0 ? ghosts ? only(all, stays, true) : all : only(all, p -> stays.test(p) && onDeck(p), false), 1));
        if (deck >= 0) layers.add(new ShipPreview.Layer(only(all, p -> stays.test(p) && !onDeck(p), false), 0.16f));
        if (ghosts) layers.add(new ShipPreview.Layer(only(all, new_::contains, false), 0.6f));
        if (paintSlot < 0 && carried != null && carried.module() != null) for (Snap.Face p : faces())
            if (snap == null || !snap.at(p.x(), p.y(), p.z())) plates.add(face(p, (int) (glow(p) * 255) << 24 | GOLD & 0xFFFFFF));
        // What the pin would put on is seen too, fainter than what is in the hand.
        if (pins() && !mends.isEmpty()) layers.add(new ShipPreview.Layer(only(with(design, mends), mends::contains, false), 0.35f + 0.1f * (float) Math.sin(Util.getMillis() / 250.0)));
    }

    /** How bright the plate on a face is: faint, so that the ship is seen through them all, but for those near the mouse. */
    private float glow(Snap.Face p) {
        float faint = 0.17f + 0.05f * (float) Math.sin(Util.getMillis() / 300.0);
        if (view == null) return faint;
        float[] at = onScreen(p.x() + 0.5f, p.y() + 0.5f, p.z() + 0.5f), by = padAt != null ? middle(padAt) : new float[]{(float) padX, (float) padY};
        double near = 1 - Math.hypot(at[0] - by[0], at[1] - by[1]) / (cellSize() * 2.5);
        return faint + 0.5f * (float) Math.max(0, near);
    }

    /** On its pad in the world; or, where that isn't near, by itself in a dark yard. */
    void renderPreview(GuiGraphics g, float partialTick) {
        boolean pad = YardView.on(), paints = paintSlot >= 0;
        if (pad) { // there is ground under it
            pitch = Math.max(4, pitch);
            if (swing != null) swing[1] = Math.max(4, swing[1]);
        }
        easeView();
        pvX0 = 0;
        pvX1 = width;
        pvTop = 0;
        pvBottom = paints ? height : barY;
        float[] motion = testMotion();
        List<ShipPreview.Layer> layers = new ArrayList<>();
        List<ShipPreview.Plate> plates = new ArrayList<>();
        if (pad) {
            layers(layers, plates);
            YardView.alive(motion, pilot(partialTick));
            YardView.from(yaw, pitch, zoom);
            YardView.show(design, layers, plates, carried != null || step != null || boxing, lookAt);
            view = YardView.view(width, height);
            return;
        }
        // It turns slowly by itself until you take hold of it.
        if (!turned && carried == null) yaw += partialTick * 0.35f;
        int bottom = paints ? height - 10 : px(h - 96);
        if (paints && picker != null) {
            // Beside the picker when there is room, else above it.
            if (picker.getX() - 14 >= 90) pvX1 = picker.getX() - 6;
            else bottom = pvBottom = Math.max(44, picker.getY() - paintStrip() - 4);
        }
        // The ship keeps its place while something is carried; then the view eases to its middle again.
        float[] to = lookAt != null ? lookAt : middle(design);
        boolean still = carried != null || step != null || boxing;
        if (focus == null) focus = to.clone();
        else if (!still) for (int k = 0; k < 3; k++) focus[k] += (to[k] - focus[k]) * 0.2f;
        ShipMesh.Frame f = ShipMesh.model(design).frame();
        boolean none = design.modules().isEmpty();
        float tall = space().equals(ShipLayout.Space.VEHICLE) ? ShipLayout.VEHICLE_TALL : 1;
        double hl = none ? 2.5 : f.hl(), hw = none ? 2 : f.hw(), high = (none ? 2 : f.high()) * tall;
        double reach = Math.hypot(hl, hw) + 0.2, rad = Math.toRadians(24);
        float scale = 1.15f * (float) Math.min((pvX1 - pvX0) / (2 * reach), (bottom - 26) / (high * Math.cos(rad) + 2 * reach * Math.sin(rad)));
        if (fitted <= 0) fitted = scale;
        else if (!still) fitted += (scale - fitted) * 0.2f;
        floor(plates);
        layers(layers, plates);
        ShipPreview.gear = motion[0];
        ShipPreview.ramp = motion[1];
        ShipClient.ShipRenderer.glowLevel = motion[2];
        view = ShipPreview.build(g, layers, plates, (pvX0 + pvX1) / 2, bottom / 2 + 4, 0, 0, width, height, yaw, pitch, fitted * zoom, focus, tall, speciesPaint(), pilot(partialTick));
        ShipPreview.gear = ShipPreview.ramp = 0;
        ShipClient.ShipRenderer.glowLevel = 1;
    }

    /**
     * What Test plays, over and over until it is pressed again: the ramp closes, the engines light, the gear folds as if it
     * took off, then it all comes back down. The gear, the ramp (0 down, 1 up) and how bright the engines are.
     */
    float[] testMotion() {
        if (testing <= 0) return new float[]{0, 0, 1};
        double t = (Util.getMillis() - testing) / 1000.0 % 6.0;
        float ramp = (float) clamp01(t / 0.8) * (float) (1 - clamp01((t - 4.6) / 0.8));
        float lit = 0.35f + 0.65f * (float) (clamp01((t - 0.6) / 0.6) * (1 - clamp01((t - 4.2) / 0.6)));
        float gear = (float) (clamp01((t - 1.4) / 1.0) * (1 - clamp01((t - 3.4) / 1.0)));
        return new float[]{gear, ramp, lit};
    }

    private static double clamp01(double v) {
        return v < 0 ? 0 : v > 1 ? 1 : v;
    }

    /** The player's own creature in the cockpit, or null when there is none to see it in. */
    java.util.function.Consumer<com.mojang.blaze3d.vertex.PoseStack> pilot(float partialTick) {
        var me = Minecraft.getInstance().player;
        Placed room = ShipMesh.room(design, 0).orElse(null);
        if (me == null || room == null || !onDeck(room) || room.variant().map(v -> v.kind() != ModuleKind.COCKPIT).orElse(true)) return null;
        return pose -> {
            pose.translate(room.x() + 0.5, room.y() + 0.12, room.z() + 0.5);
            float block = 16f / ShipLayout.WIDE;
            pose.scale(block, 16f / ShipLayout.HIGH, block);
            HelmClient.sitFor(me, pose, partialTick, CockpitFit.room(design));
        };
    }

    /** The yard's floor under the build space: a faint grid that fades outward. */
    void floor(List<ShipPreview.Plate> out) {
        ShipLayout.Space c = space();
        float x0 = c.x0() - 3, x1 = c.x0() + c.wide() + 3, z0 = c.z0() - 3, z1 = c.z0() + c.length() + 3, y = -0.35f, thin = 0.02f;
        for (float x = x0; x <= x1; x++) out.add(new ShipPreview.Plate(new float[]{x - thin, y, z0, x + thin, y, z0, x + thin, y, z1, x - thin, y, z1}, line(Math.min(x - x0, x1 - x))));
        for (float z = z0; z <= z1; z++) out.add(new ShipPreview.Plate(new float[]{x0, y, z - thin, x1, y, z - thin, x1, y, z + thin, x0, y, z + thin}, line(Math.min(z - z0, z1 - z))));
    }

    private static int line(float in) {
        return (int) Math.min(80, 14 + 22 * in) << 24 | 0x3F8F9E;
    }

    /** A gold plate on the ship's side of a face that joins. */
    static ShipPreview.Plate face(Snap.Face f, int argb) {
        int[] n = {f.side().x, f.side().y, f.side().z};
        int axis = n[0] != 0 ? 0 : n[1] != 0 ? 1 : 2, a = (axis + 1) % 3, b = (axis + 2) % 3;
        float[] out = new float[12], cell = {f.x(), f.y(), f.z()};
        float in = 0.14f;
        float[][] at = {{in, in}, {1 - in, in}, {1 - in, 1 - in}, {in, 1 - in}};
        for (int k = 0; k < 4; k++) {
            out[k * 3 + axis] = cell[axis] + (n[axis] > 0 ? 1 - 0.05f : 0.05f);
            out[k * 3 + a] = cell[a] + at[k][0];
            out[k * 3 + b] = cell[b] + at[k][1];
        }
        return new ShipPreview.Plate(out, argb);
    }

    /** A point of the build space on the screen: x, y, and how near it is. */
    float[] onScreen(float x, float y, float z) {
        Vector4f v = view.transform(new Vector4f(x, y, z, 1));
        return new float[]{v.x() / v.w(), v.y() / v.w(), v.z() / v.w()};
    }

    /** Where what is carried would go from here: the nearest place, of those close together the one in front. */
    Placed snapAt(double mx, double my) {
        if (view == null || carried == null || carried.module() == null || !inPreview(mx, my)) return null;
        List<Placed> all = points();
        int i = nearest(all.stream().map(p -> middle(p)).toList(), mx, my);
        return i < 0 ? null : all.get(i);
    }

    /** How many pixels a cell takes on the screen. */
    float cellSize() {
        return YardView.on() ? YardView.cell(height) : fitted * zoom;
    }

    /** Of spots on the screen, the nearest to the mouse, or -1 if none is near. */
    private int nearest(List<float[]> spots, double mx, double my) {
        double least = 1e9;
        for (float[] s : spots) least = Math.min(least, Math.hypot(mx - s[0], my - s[1]));
        if (least > Math.max(28, cellSize() * 1.3)) return -1;
        int best = -1;
        for (int i = 0; i < spots.size(); i++) {
            float[] s = spots.get(i);
            if (Math.hypot(mx - s[0], my - s[1]) <= least + 5 && (best < 0 || s[2] > spots.get(best)[2])) best = i;
        }
        return best;
    }

    /** Where the group that is carried would go from here, as whole steps; none of them is where it stands. */
    int[] stepAt(double mx, double my) {
        if (view == null || pressed == null) return new int[3];
        List<int[]> all = steps();
        // It is held by the module it was taken up at.
        int i = nearest(all.stream().map(m -> onScreen(pressed.x() + m[0] + 0.5f, pressed.y() + m[1] + 0.5f, pressed.z() + m[2] + 0.5f)).toList(), mx, my);
        return i < 0 ? new int[3] : all.get(i);
    }

    private List<int[]> steps() {
        Object key = List.of(design, Set.copyOf(chosen));
        if (!key.equals(stepsFor)) {
            steps = new ArrayList<>(Snap.moves(design, chosen));
            steps.add(new int[3]);
            stepsFor = key;
        }
        return steps;
    }

    /** Every cell the carried module could go in, of the deck that is shown. */
    List<Placed> points() {
        ShipLayout base = base();
        Object key = List.of(base, carried.module(), turn, flip, deck);
        if (!key.equals(pointsFor)) {
            points = Snap.points(base, carried.module(), turn, flip).stream().filter(this::onDeck).toList();
            faces = Snap.faces(base, points);
            pointsFor = key;
        }
        return points;
    }

    List<Snap.Face> faces() {
        points();
        return faces;
    }

    /** The module under the mouse, or null: the nearest box a line into the screen goes through. */
    Placed moduleAt(double mx, double my) {
        if (view == null || !inPreview(mx, my)) return null;
        Matrix4f back = new Matrix4f(view).invert();
        Vector4f a = back.transform(new Vector4f((float) mx, (float) my, 2000, 1)), b = back.transform(new Vector4f((float) mx, (float) my, -2000, 1));
        a.div(a.w());
        b.div(b.w());
        float[] from = {a.x(), a.y(), a.z()}, way = {b.x() - a.x(), b.y() - a.y(), b.z() - a.z()};
        Placed best = null;
        float first = 2;
        for (Placed p : design.modules()) if (onDeck(p)) for (float[] box : ShipMesh.cells(p)) {
            float in = 0, out = 1;
            for (int k = 0; k < 3; k++) {
                float t0 = (box[k] - from[k]) / way[k], t1 = (box[k + 3] - from[k]) / way[k];
                in = Math.max(in, Math.min(t0, t1));
                out = Math.min(out, Math.max(t0, t1));
            }
            if (in <= out && in < first) {
                first = in;
                best = p;
            }
        }
        return best;
    }

    /** Over the ship: frames round what is picked, carried or wrong. */
    void renderFrames(GuiGraphics g, int mouseX, int mouseY) {
        g.enableScissor(0, 0, width, barY);
        if (carried != null && carried.module() != null) {
            ShipLayout.Space c = space();
            frame(g, c.x0(), 0, c.z0(), c.x0() + c.wide(), c.high(), c.z0() + c.length(), spaceDots(), 6);
            if (snap != null) for (Placed p : Snap.placed(base(), snap, mirror)) cell(g, p, GOLD);
        } else if (proposal != null) {
            for (Placed p : proposal.ship().modules()) if (!design.modules().contains(p)) cell(g, p, GOLD);
            if (proposal.where() != null && proposal.module() == null) cell(g, proposal.where(), Tidepool.BAD_LIGHT);
        } else {
            for (Line i : issues()) if (i.error() && i.where() != null && !i.where().equals(selected)) cell(g, i.where(), Tidepool.BAD_LIGHT);
            if (step != null) for (Placed p : chosen) cell(g, p.to(p.x() + step[0], p.y() + step[1], p.z() + step[2], p.turn(), p.flip()), GOLD);
            else for (Placed p : chosen) cell(g, p, GOLD);
            if (selected != null) {
                cell(g, selected, 0xFFFFFFFF);
                Placed t = twin(selected);
                if (t != null) cell(g, t, 0x90FFFFFF);
            }
        }
        if (boxing) {
            int x0 = (int) Math.min(pressX, mouseX), x1 = (int) Math.max(pressX, mouseX), y0 = (int) Math.min(pressY, mouseY), y1 = (int) Math.max(pressY, mouseY);
            g.fill(x0, y0, x1, y1, 0x20FFD65A);
            g.renderOutline(x0, y0, x1 - x0, y1 - y0, GOLD);
        }
        g.disableScissor();
    }

    /** The line that says how big it is: its class, and its blocks across and along. */
    String size() {
        ShipMesh.Frame f = ShipMesh.model(design).frame();
        return Tidepool.tr(design.modules().isEmpty() ? "voyage.editor.class" : "voyage.editor.class_size", design.shipClass().toString(), Math.round(f.hw() * 2), Math.round(f.hl() * 2));
    }

    void cell(GuiGraphics g, Placed p, int colour) {
        List<ShipLayout.Cell> all = p.cells();
        ShipLayout.Cell a = all.get(0), b = all.get(all.size() - 1);
        frame(g, Math.min(a.x(), b.x()), a.y(), Math.min(a.z(), b.z()), Math.max(a.x(), b.x()) + 1, b.y() + 1, Math.max(a.z(), b.z()) + 1, colour, 1);
    }

    float[] middle(Placed p) {
        float[] c = p.centre();
        return onScreen(c[0], c[1], c[2]);
    }

    /** The twelve edges of a box in the build space, dotted every {@code gap} pixels. */
    private void frame(GuiGraphics g, float x0, float y0, float z0, float x1, float y1, float z1, int colour, int gap) {
        float[][] c = new float[8][];
        for (int i = 0; i < 8; i++) c[i] = onScreen((i & 1) == 0 ? x0 : x1, (i & 2) == 0 ? y0 : y1, (i & 4) == 0 ? z0 : z1);
        for (int i = 0; i < 8; i++) for (int b = 1; b < 8; b <<= 1) if ((i & b) == 0) {
            float[] p = c[i], q = c[i | b];
            double len = Math.max(1, Math.max(Math.abs(q[0] - p[0]), Math.abs(q[1] - p[1])));
            for (double t = 0; t <= len; t += gap) {
                int x = (int) Math.round(p[0] + (q[0] - p[0]) * t / len), y = (int) Math.round(p[1] + (q[1] - p[1]) * t / len);
                g.fill(x, y, x + 1, y + 1, colour);
            }
        }
    }

    // ---- the belt ---------------------------------------------------------------------------------------------

    /** The slots there are: what the ship has, and past it whatever is on the belt that no longer fits. */
    int beltCount() {
        return Math.max(ShipStats.of(design).belt(), design.belt().size());
    }

    /** The belt slot under the mouse, or -1. */
    int beltAt(double mx, double my) {
        return -1;
    }

    // ---- the numbers ------------------------------------------------------------------------------------------

    /**
     * One of the numbers under the ship, before and now.
     *
     * @param by     how much it went up or down
     * @param better over 0 when that is good, under 0 when it is bad
     * @param had    what share of its bar it filled, from 0 to 1, and {@code has} now
     * @param bad    whether something is wrong with it
     * @param tip    what it is, and what gives it
     */
    record Number(String name, String was, String now, double by, int better, double had, double has, boolean bad, java.util.function.Supplier<String> tip) {
        boolean same() {
            return was.equals(now);
        }

        /** "15 > 21", or just how much it is. */
        String says() {
            return same() ? now : was + " > " + now;
        }

        int colour() {
            return bad || better < 0 ? YardDraw.BAD : better > 0 ? YardDraw.GOOD : YardDraw.WHITE;
        }
    }

    /** The numbers of what is shown against those of another. */
    List<Number> numbers(ShipLayout before, ShipLayout after) {
        ShipStats was = ShipStats.of(before), now = ShipStats.of(after);
        List<Number> out = new ArrayList<>();
        for (ShipReasons.Number n : ShipReasons.Number.values()) {
            int a = n.of(was), b = n.of(now);
            String key = "voyage.editor.stat." + n.name().toLowerCase(Locale.ROOT), sign = n == ShipReasons.Number.SHIELD ? "%" : "";
            out.add(new Number(Tidepool.tr(key), a + sign, b + sign, b - a, n.better(b, a), n.share(was), n.share(now), n == ShipReasons.Number.MASS && now.mass() > now.carry(),
                    () -> Tidepool.tr(key + ".tip") + "\n" + ShipReasons.why(n, after)));
        }
        return out;
    }

    /** What stands for an item, or for a tag of them ("#minecraft:planks"): a plain one, or its first. */
    static net.minecraft.world.item.ItemStack picture(String cost) {
        net.minecraft.world.item.Item plain = Vehicles.representative(cost);
        if (plain != net.minecraft.world.item.Items.AIR || !cost.startsWith("#")) return new net.minecraft.world.item.ItemStack(plain);
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.getTag(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, net.minecraft.resources.ResourceLocation.parse(cost.substring(1))))
                .flatMap(t -> t.stream().findFirst()).map(net.minecraft.world.item.ItemStack::new).orElse(net.minecraft.world.item.ItemStack.EMPTY);
    }

    // ---- pictures ---------------------------------------------------------------------------------------------

    /** The small pictures that aren't on a card, each drawn once in the ship's colours. */
    final Pictures pictures = new Pictures();

    @Override
    public void removed() {
        super.removed();
        pictures.close();
        cards.close();
        YardView.alive(null, null);
    }

    /** A small 3D picture of a module, a tool or a ship, centred on (cx, cy). */
    void thumb(GuiGraphics g, Entry e, int cx, int cy, int size) {
        if (!e.key().equals("")) pictures.draw(g, e.key(), cx, cy, size, (to, x, y, px) -> paintThumb(to, e, x, y, px));
    }

    void paintThumb(GuiGraphics g, Entry e, int cx, int cy, int size) {
        int trim = slotColour(design, 1), plates = painting.isEmpty() ? design.hullPaint() : design.colours(painting.iterator().next()).plates();
        if (e.tool() != null) {
            BeltClient.thumb(g, e.tool(), cx, cy, size, trim, plates);
            return;
        }
        List<ShipMesh.Face> faces = e.module() != null ? ModuleSkin.current().faces(e.module())
                : e.ship() != null ? ShipMesh.model(ShipLayout.starter(e.ship())).faces() : e.own() != null ? ShipMesh.model(e.own().ship()).faces() : List.of();
        if (!faces.isEmpty()) BeltClient.thumb(g, faces, ShipClient.ShipRenderer.modules(), ModuleSkin.current().sheet(), cx, cy, size, trim, plates, space().equals(ShipLayout.Space.VEHICLE) ? ShipLayout.VEHICLE_TALL : 1);
    }

    // ---- input ------------------------------------------------------------------------------------------------

    /** Over the ship, with no panel in the way. */
    private boolean inPreview(double mx, double my) {
        return mx >= pvX0 && mx < pvX1 && my >= pvTop && my < pvBottom + 1;
    }

    /** Over the card with the colours. */
    boolean overPicker(double mx, double my) {
        return picker == null || picker.isMouseOver(mx, my);
    }

    boolean overWidget(double mx, double my) {
        for (var w : children()) if (w.isMouseOver(mx, my)) return true;
        return false;
    }

    /** Over the shelf, or the words over that. */
    boolean overList(double mx, double my) {
        return my >= barY;
    }

    /** Whether letters go into a box, and are no keys. */
    boolean typing() {
        return getFocused() instanceof EditBox box && box.isFocused();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        padAt = null;
        byKeys = false;
        if (naming && !overWidget(mx, my)) {
            naming = false;
            rebuildWidgets();
        }
        if (paintSlot >= 0) {
            if (super.mouseClicked(mx, my, button)) return true;
            if (button == 0 && inPreview(mx, my) && !overPicker(mx, my)) {
                orbiting = true;
                // A click that doesn't drag picks what to paint.
                paintPress = true;
                pressX = mx;
                pressY = my;
            }
            if (button == 1 && Touch.on() && !orbiting && inPreview(mx, my) && !overPicker(mx, my) && moduleAt(mx, my) instanceof Placed p) { // a held finger, for more than one
                if (!painting.remove(p)) painting.add(p);
                Tidepool.click();
                rebuildWidgets();
            }
            return orbiting;
        }
        // Offered in the place of another: a click on the ship takes it.
        if (proposal != null && button == 0 && inPreview(mx, my) && !overWidget(mx, my)) {
            accept();
            return true;
        }
        // Carried from a click before: this one puts it down.
        if (carried != null && button == 0 && !(overWidget(mx, my) && !overList(mx, my))) {
            if (put(mx, my)) return true;
            if (overList(mx, my)) {
                if (lifted != null || fromBelt >= 0) {
                    remove();
                    return true;
                }
                drop();
                rebuildWidgets();
            } else if (inPreview(mx, my)) return true; // nothing to snap to here: keep hold of it
        }
        if (button >= 1 && inPreview(mx, my) && !overWidget(mx, my)) {
            // A right or middle drag turns the ship, whatever is carried; a right click lets go, or takes off what it is on.
            rightDown = true;
            press(mx, my);
            return true;
        }
        if (super.mouseClicked(mx, my, button)) return true;
        setFocused(null);
        int slot = beltAt(mx, my);
        if (slot >= 0 && button <= 1) {
            selected = null;
            chosen.clear();
            beltSlot = slot;
            if (button == 1) remove();
            else {
                if (design.onBelt(slot) != null && carried == null) {
                    fromBelt = slot;
                    press(mx, my);
                }
                Tidepool.click();
                rebuildWidgets();
            }
            return true;
        }
        if (button != 0) return false;
        if (!inPreview(mx, my)) return false;
        Placed p = moduleAt(mx, my);
        beltSlot = -1;
        press(mx, my);
        long now = Util.getMillis();
        if (p != null && p.equals(clicked) && now - clickedAt < 300) {
            down = false;
            clicked = null;
            look(p);
            rebuildWidgets();
            return true;
        }
        clicked = p;
        clickedAt = now;
        if (p == null) {
            lookAt = null;
            chosen.clear();
            selected = null;
        } else {
            pressed = p;
            Tidepool.click();
            if (!chosen.contains(p)) { // a press on one of a group keeps it, to carry it off
                chosen.clear();
                selected = p;
            }
        }
        rebuildWidgets();
        return true;
    }

    @Override
    public void mouseMoved(double mx, double my) {
        if (Math.hypot(mx - padX, my - padY) > 2) padAt = null;
        padX = mx;
        padY = my;
        super.mouseMoved(mx, my);
    }

    @Override
    public dev.primordia.core.phone.Finger.Slide slide(double x, double y, double dx, double dy) {
        if (!inPreview(x, y) || overWidget(x, y)) return dev.primordia.core.phone.Finger.Slide.WHEEL;
        // What is in the hand goes with the finger, and is put down where that is lifted.
        return paintSlot < 0 && (carried != null || proposal != null) ? dev.primordia.core.phone.Finger.Slide.POINT : dev.primordia.core.phone.Finger.Slide.DRAG;
    }

    @Override
    public boolean keepsPointer() { return carried != null || proposal != null; }


    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (down && Math.hypot(mx - pressX, my - pressY) > 4) moved = true;
        if (orbiting || rightDown && moved) {
            orbit((float) dx * 1.2f, (float) dy * 0.8f);
            return true;
        }
        if (down && moved && proposal != null) return true; // off the shelf, to let go of on the ship
        if (down && moved && carried == null && step == null && button == 0) {
            if (pressed != null && chosen.size() > 1 && chosen.contains(pressed)) step = new int[3];
            else if (pressed != null) {
                carried = Entry.of(pressed.id());
                lifted = pressed;
                turn = pressed.turn();
                flip = pressed.flip();
                rebuildWidgets();
            } else if (fromBelt >= 0) carried = Entry.of(design.onBelt(fromBelt));
            else boxing = true;
        }
        if (carried != null || step != null || boxing) return true;
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    private void orbit(float dx, float dy) {
        turned = true;
        swing = null;
        yaw += dx;
        pitch = Math.max(-40, Math.min(89.9f, pitch + dy));
        if (angle != Angle.FREE) {
            angle = Angle.FREE;
            rebuildWidgets();
        }
    }

    /** Everything whose middle is in the box that was drawn, on the deck that is shown. */
    private void choose(double mx, double my) {
        chosen.clear();
        for (Placed p : design.modules()) if (onDeck(p)) {
            float[] s = middle(p);
            if (s[0] >= Math.min(pressX, mx) && s[0] <= Math.max(pressX, mx) && s[1] >= Math.min(pressY, my) && s[1] <= Math.max(pressY, my)) chosen.add(p);
        }
        selected = chosen.size() == 1 ? chosen.iterator().next() : null;
        if (chosen.size() == 1) chosen.clear();
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        orbiting = false;
        if (paintSlot >= 0 && paintPress && button == 0) {
            paintPress = false;
            if (Math.abs(mx - pressX) < 3 && Math.abs(my - pressY) < 3) paintPick(mx, my);
            return true;
        }
        paintPress = false;
        if (button >= 1 && rightDown) {
            boolean click = !moved && button == 1;
            rightDown = false;
            down = false;
            if (click && (carried != null || proposal != null)) letGo();
            else if (click) {
                Placed p = moduleAt(mx, my);
                beltSlot = -1;
                // A finger rests on a part to read about it or to pick it as well, so there only the button takes it off.
                if (Touch.on()) {
                    more(p);
                    return true;
                }
                if (!chosen.contains(p)) {
                    chosen.clear();
                    selected = p;
                }
                remove();
            }
            return true;
        }
        if (button == 0 && down) {
            down = false;
            if (proposal != null) {
                if (moved && inPreview(mx, my) && !overWidget(mx, my)) accept();
                return true;
            }
            if (boxing) {
                boxing = false;
                choose(mx, my);
                rebuildWidgets();
                return true;
            }
            if (step != null) {
                putGroup();
                return true;
            }
            pressed = null;
            if (carried == null) fromBelt = -1;
            else if (moved) {
                // The end of a drag: down here, off the ship onto the list, or back where it was.
                if (!put(mx, my)) {
                    if (overList(mx, my) && (lifted != null || fromBelt >= 0)) remove();
                    else {
                        drop();
                        rebuildWidgets();
                    }
                }
                return true;
            } else if (carried.tool() != null) {
                // A click on a tool puts it on the belt; there is nowhere else it could go.
                fit(carried.tool(), -1);
                return true;
            }
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        int card = hasShiftDown() ? row.over(mx, my) : -1;
        if (card >= 0 && turnMark(shelf.get(card), sy > 0 || sx > 0 ? 1 : -1)) return true;
        if (super.mouseScrolled(mx, my, sx, sy)) return true;
        if (inPreview(mx, my)) {
            zoomBy(sy > 0 ? 1.12 : 1 / 1.12);
            return true;
        }
        return false;
    }

    /** Picks one more module, or one less. */
    void more(@Nullable Placed p) {
        if (p == null) return;
        if (selected != null) chosen.add(selected);
        selected = null;
        if (!chosen.remove(p)) chosen.add(p);
        if (chosen.size() == 1) {
            selected = chosen.iterator().next();
            chosen.clear();
        }
        Tidepool.click();
        rebuildWidgets();
    }

    void zoomBy(double k) {
        zoomTarget = (float) Math.max(0.6, Math.min(3.2, zoomTarget * k));
    }

    /** Puts another of the module under the mouse, or of the one picked, in the hand, the same way round. */
    boolean copyModule() {
        double mx = minecraft.mouseHandler.xpos() * width / minecraft.getWindow().getScreenWidth(), my = minecraft.mouseHandler.ypos() * height / minecraft.getWindow().getScreenHeight();
        Placed p = carried != null ? null : moduleAt(mx, my) instanceof Placed at ? at : selected;
        return p != null && another(p);
    }

    boolean another(Placed p) {
        carry(Entry.of(p.id()));
        turn = p.turn();
        flip = p.flip();
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (paintSlot >= 0) {
            if (key != GLFW.GLFW_KEY_ESCAPE) return super.keyPressed(key, scan, mods);
            closePaint();
            return true;
        }
        boolean out = key == GLFW.GLFW_KEY_ESCAPE, enter = key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER;
        if (typing()) {
            if (!out && !enter) return super.keyPressed(key, scan, mods);
            if (naming) naming = false;
            else if (out || searched.isBlank()) {
                searching = false;
                searched = "";
            }
            setFocused(null);
            byKeys = true;
            rebuildWidgets();
            setFocused(row);
            return true;
        }
        if (out && (goals || carried != null || proposal != null || step != null || chosen.size() > 1 || selected != null || beltSlot >= 0)) {
            goals = false; // what is in the hand or picked first, and only then the screen
            unpick();
            return true;
        }
        if (hasControlDown()) switch (key) {
            case GLFW.GLFW_KEY_Z -> { if (hasShiftDown()) redo(); else undo(); return true; }
            case GLFW.GLFW_KEY_Y -> { redo(); return true; }
            case GLFW.GLFW_KEY_F -> { search(); return true; }
            default -> { return super.keyPressed(key, scan, mods); }
        }
        if (carried != null || proposal != null) {
            int dx = key == GLFW.GLFW_KEY_RIGHT ? 1 : key == GLFW.GLFW_KEY_LEFT ? -1 : 0, dy = key == GLFW.GLFW_KEY_DOWN ? 1 : key == GLFW.GLFW_KEY_UP ? -1 : 0;
            if (dx != 0 || dy != 0 || enter) {
                if (!enter) padMove(dx, dy);
                else if (proposal != null || carried.module() != null) padPlace();
                else fit(carried.tool(), -1);
                return true;
            }
        }
        switch (key) {
            case GLFW.GLFW_KEY_R -> turn();
            case GLFW.GLFW_KEY_F -> { if (carried != null || selected != null) flip(); else mend(); }
            case GLFW.GLFW_KEY_G -> copyModule();
            case GLFW.GLFW_KEY_Q -> turnMark(carried != null ? carried : pointed(), hasShiftDown() ? -1 : 1);
            case GLFW.GLFW_KEY_C -> next();
            case GLFW.GLFW_KEY_J -> openPaint(0);
            case GLFW.GLFW_KEY_TAB -> { if (!canWalk()) return super.keyPressed(key, scan, mods); walk(); }
            case GLFW.GLFW_KEY_M -> toggleMirror();
            case GLFW.GLFW_KEY_PAGE_UP -> deck(1);
            case GLFW.GLFW_KEY_PAGE_DOWN -> deck(-1);
            case GLFW.GLFW_KEY_DELETE, GLFW.GLFW_KEY_BACKSPACE -> remove();
            default -> { return super.keyPressed(key, scan, mods); }
        }
        return true;
    }

    /** The card under the mouse, or where the keys are on the shelf, or null. */
    @Nullable
    private Entry pointed() {
        int i = row.over(padX, padY);
        return i >= 0 ? shelf.get(i) : byKeys && row.isFocused() && row.focus() < shelf.size() ? shelf.get(row.focus()) : null;
    }

    // ---- a controller, without its pointer --------------------------------------------------------------------

    /** Whether the left stick moves something on the ship, and not from button to button. */
    public boolean padHolds() {
        return paintSlot < 0 && (proposal != null || carried != null && carried.module() != null);
    }

    /** Moves what is carried to the next place that way on the screen. */
    public void padMove(int dx, int dy) {
        if (carried == null || carried.module() == null || view == null) return;
        List<Placed> all = points();
        if (all.isEmpty()) return;
        if (padAt == null || !all.contains(padAt)) {
            padAt = Snap.best(base(), carried.module()).filter(all::contains).orElse(all.get(0));
            return;
        }
        double[][] at = new double[all.size()][];
        for (int i = 0; i < at.length; i++) {
            float[] s = onScreen(all.get(i).x() + 0.5f, all.get(i).y() + 0.5f, all.get(i).z() + 0.5f);
            at[i] = new double[]{s[0], s[1]};
        }
        float[] here = onScreen(padAt.x() + 0.5f, padAt.y() + 0.5f, padAt.z() + 0.5f);
        int i = Snap.toward(at, here[0], here[1], dx, dy);
        if (i >= 0) padAt = all.get(i);
    }

    /** A press: puts down what is carried, or takes what is offered. */
    public void padPlace() {
        if (proposal != null) accept();
        else if (padAt == null) padMove(0, 0);
        else place(padAt);
    }

    public void padLetGo() {
        letGo();
    }

    /** One step back: the goals, or what is picked. Returns whether there was one. */
    public boolean padBack() {
        if (paintSlot >= 0 || !goals && selected == null && beltSlot < 0 && chosen.size() < 2) return false;
        goals = false;
        unpick();
        return true;
    }

    public void padOrbit(float dx, float dy) {
        orbit(dx, dy);
    }

    public void padZoom(double by) {
        zoomBy(by);
    }

    /** The bumpers go from shelf to shelf. */
    public void padGroup(int by) {
        if (paintSlot >= 0) return;
        if (carried != null || proposal != null) letGo();
        byKeys = true;
        Tidepool.click();
        open(shelves().get(Math.floorMod(shelves().indexOf(group) + by, shelves().size())));
    }

    /** Turns what the keys are on to another mark of its line. Returns whether there was one. */
    public boolean padMark(int by) {
        return false;
    }

    public void padDeck(int by) {
        if (paintSlot < 0) deck(by);
    }

    public void padUndo(boolean again) {
        if (paintSlot >= 0) return;
        if (again) redo();
        else undo();
    }

    /** Takes up what the card in focus stands for. Returns whether there was one. */
    public boolean padPick() {
        if (paintSlot >= 0 || getFocused() != row || row.size() == 0) return false;
        byKeys = true;
        row.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
        down = false;
        if (carried != null && carried.tool() != null) fit(carried.tool(), -1); // there is nowhere else it could go
        else if (carried != null) padMove(0, 0);
        return true;
    }
}
