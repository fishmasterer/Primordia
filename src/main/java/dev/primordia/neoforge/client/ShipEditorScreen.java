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
import dev.primordia.core.voyage.ship.FlightCheck.Issue;
import dev.primordia.core.voyage.ship.Lines;
import dev.primordia.core.voyage.ship.ModuleKind;
import dev.primordia.core.voyage.ship.ModuleSkin;
import dev.primordia.core.voyage.ship.ModuleVariant;
import dev.primordia.core.voyage.ship.Modules;
import dev.primordia.core.voyage.ship.ShipClass;
import dev.primordia.core.voyage.ship.ShipCost;
import dev.primordia.core.voyage.ship.ShipFixes;
import dev.primordia.core.voyage.ship.ShipGoals;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;
import dev.primordia.core.voyage.ship.ShipPalettes;
import dev.primordia.core.voyage.ship.ShipReasons;
import dev.primordia.core.voyage.ship.ShipStats;
import dev.primordia.core.voyage.ship.Snap;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.client.ShipModuleList.Entry;
import dev.primordia.neoforge.client.ShipModuleList.Own;
import dev.primordia.neoforge.client.editor.PaintPicker;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.glfw.GLFW;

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
 * The Shipyard: a ship built from modules, in a dark yard that fills the screen, with panels over its edges. The ship has the
 * screen to itself. On the right open, one at a time, the modules in ten groups with a search, and the flight check. Left: the
 * ship's name and power, and what is picked. Below: what the keys do now, the ship's numbers, and Build.
 *
 * <p>Press a module in the list to carry it. Gold plates on the ship show where it can join, and it shows faintly in the
 * nearest place: let go there, or click once to pick it up and again to place it. A module on the ship is moved the same way.
 * R turns what is carried or picked, F flips it, G takes up another like it, and with the mirror on both sides are built at
 * once. A box drawn on empty space picks a group, which moves as one. A right drag turns the ship; the views above it look
 * from one side, and the decks show one floor.
 *
 * <p>The flight check runs on every change, and offers a way to mend each line ({@link ShipFixes}); the ship only changes when
 * the player clicks it. Everything edits a local layout; Build sends it to the server, which checks it all again, takes what
 * is new and gives back what came off.
 */
public class ShipEditorScreen extends Screen {
    private static final Theme T = Theme.VOYAGE;
    private static final int[] PALETTE = {
            0xF2F4F6, 0xC8CED6, 0x8A929E, 0x3A4048, 0x1E2228, 0xE8D9A8, 0xD8A23A, 0xC8553A,
            0x9A2E2A, 0x7A3E8A, 0x3A5AA8, 0x2E8CA0, 0x3E9A6A, 0x8AB84A, 0xE87A9A, 0x5A3A26};
    private static final int GOLD = 0xFFFFD65A;

    /** The groups the list is split into. Every kind is in one, so a module a datapack adds always shows. */
    private enum Group {
        SHIPS, COCKPITS(ModuleKind.COCKPIT), CABINS(ModuleKind.CABIN, ModuleKind.STATION, ModuleKind.COLLAR), POWER(ModuleKind.REACTOR, ModuleKind.CELL, ModuleKind.SHIELD),
        DRIVES(ModuleKind.DRIVE), ENGINES(ModuleKind.ENGINE), HOLDS(ModuleKind.HOLD, ModuleKind.BAY_DOOR, ModuleKind.PEN), WEAPONS(ModuleKind.HARDPOINT),
        TOOLS(ModuleKind.TOOL_MOUNT, ModuleKind.FITTING), STRUCTURE(ModuleKind.STRUCTURE, ModuleKind.GEAR);

        final Set<ModuleKind> kinds;

        Group(ModuleKind... kinds) {
            this.kinds = Set.of(kinds);
        }

        static Group of(ModuleKind k) {
            for (Group g : values()) if (g.kinds.contains(k)) return g;
            return STRUCTURE;
        }

        String title() {
            return Tidepool.tr("voyage.editor.group." + name().toLowerCase(Locale.ROOT));
        }

        /** What stands for it on its button: its first module, or a ship. */
        Entry picture() {
            if (this == SHIPS) return Entry.of(Hull.DART);
            for (ModuleKind k : ModuleKind.values()) if (kinds.contains(k)) for (String id : Modules.ids())
                if (Modules.get(id).filter(v -> v.kind() == k && v.maker().isEmpty()).isPresent()) return Entry.of(id);
            return null;
        }
    }

    private final VoyagePayloads.ShipEditor msg;
    /** What Build starts from: the ship on the pad, or nothing for a new one. */
    private ShipLayout from;
    private final Set<String> found;
    private FlightCheck.Aboard aboard;
    /** Held back from what comes off, since the ship was made again at half price. */
    private Map<String, Integer> owed;
    /** Whether a new ship is being drawn up, in place of a change to the one on the pad. */
    private boolean fresh;
    /** The row of the hangar that is picked, or -1. */
    private int hangarRow = -1;
    private CompoundTag yard;
    private ShipLayout design;
    private String nameValue;
    private Group group = Group.COCKPITS;
    /** The module picked on the ship, or null. */
    private Placed selected;
    /** The belt slot picked, or -1. */
    private int beltSlot = -1;

    private final Deque<ShipLayout> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private String note = "";
    private long noteAt;

    // What the mouse carries: a module (from the list, or lifted off the ship), or a belt tool (from the list, or off the belt).
    private Entry carried;
    private Placed lifted;
    private int fromBelt = -1;
    private int turn;
    private boolean flip;
    /** Whether a placing is also made on the other side of the ship. */
    private static boolean mirror = true;
    /** Where the button went down on what is carried or picked, whether it has moved since, and the module it was on. */
    private double pressX, pressY;
    private boolean down, moved;
    private Placed pressed;
    private Placed snap;
    /** Which layout, module and way round {@link #points} was worked out for. */
    private Object pointsFor;
    private List<Placed> points = List.of();
    private List<Snap.Face> faces = List.of();

    // A group: what a box was drawn round, and how many whole steps it is carried across, up and along, or null.
    private final Set<Placed> chosen = new java.util.LinkedHashSet<>();
    private int[] step;
    private Object stepsFor;
    private List<int[]> steps = List.of();
    private boolean boxing;
    /** What the flight check offers, shown on the ship until the player takes it or not. */
    private ShipFixes.Fix proposal;
    private Placed clicked;
    private long clickedAt;
    /** The place a controller has what is carried at, until the mouse moves. */
    private Placed padAt;
    private double padX, padY;

    // The view: angles, zoom, the point of the build space it looks at, and the last transform to the screen.
    private float yaw = 215, pitch = 24, zoom = 1, zoomTarget = 1, fitted;
    private float[] focus, lookAt;
    private Angle angle = Angle.FREE;
    /** The one deck that is shown, or -1 for all. */
    private int deck = -1;
    private boolean turned, orbiting, rightDown;
    private Matrix4f view;
    private int cardTall;
    /** Where across the screen the ship stands. */
    private float middle = Float.NaN;
    private int pvX0, pvX1, pvTop, pvBottom;
    /** The angles to swing to. */
    private float[] swing;

    private ShipLayout checked;
    private List<Issue> issues = List.of();

    // Paint: which colour the picker is on (0 plates, 1 trim, 2 glow), or -1 when it is closed.
    private int paintSlot = -1;
    /** The sections being painted, or none for the whole ship. */
    private final Set<Placed> painting = new java.util.LinkedHashSet<>();
    /** When Test was pressed, while it plays the gear, the ramp and the engines in the view; else 0. */
    private long testing;
    private boolean paintPress;
    private ShipLayout paintOpenedWith;
    private static List<Integer> recentColours = List.of();
    private PaintPicker picker;
    private EditBox hexBox;

    // Layout, set in init().
    private int rowY, rightX, rightW, prevX0, prevX1, barY, beltY, deckX, deckW;
    /** Which side panel is open where only one can be: 1 the modules, 2 the flight check, 0 neither. */
    private int open;
    private EditBox search;
    private String searched = "";
    private static boolean onlyMine;
    private final List<Row> rows = new ArrayList<>();
    private ShipModuleList list;
    private final double[] listScroll = {0};
    /** The mark each line's row was turned to, by line ({@link Lines}). */
    private final Map<String, String> marks = new java.util.HashMap<>();
    private Button refitButton;
    /** What is picked under "What do you want?", or null: the list then has what helps with it, from every group. */
    private ShipGoals.Goal goal;
    /** Whether the goals are shown in place of the list. */
    private boolean goals;
    private Map<String, ShipGoals.Help> helps = Map.of();
    private Button goalButton, paintButton, addButton, checkButton, letGoButton;
    private final ShipGuide guide;
    private String pendingTip;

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
        bodyId = yard.contains("Body") ? yard.getInt("Body") : -1;
        planRev = yard.getInt("PlanRev");
        synced = design;
        shared = WalkClient.builders(bodyId) > 0;
        if (!yard.getList("Hangar", Tag.TAG_COMPOUND).isEmpty()) group = Group.SHIPS;
        // With no ship to look at, what to begin with comes first.
        if (fresh) open = 1;
    }

    /** Works on the ship on the pad, from how it is now. */
    private void startOut() {
        fresh = false;
        from = ShipLayout.decode(msg.design()).orElseGet(() -> ShipLayout.starter(Hull.DART));
        aboard = new FlightCheck.Aboard(msg.aboard().crew(), msg.aboard().stacks(), msg.aboard().creatures());
        owed = new java.util.HashMap<>();
        for (String k : yard.getCompound("Owed").getAllKeys()) owed.put(k, yard.getCompound("Owed").getInt(k));
        design = from;
        nameValue = from.name();
        checked = null;
    }

    /** Works on a new ship, from the first starter. */
    private void startNew() {
        fresh = true;
        from = ShipLayout.empty("");
        aboard = FlightCheck.Aboard.NOTHING;
        owed = Map.of();
        design = ShipLayout.starter(Hull.DART);
        nameValue = design.name();
        checked = null;
    }

    /** Opens on the list that was open before the hangar changed. */
    void like(ShipEditorScreen old) {
        group = old.group;
        listScroll[0] = old.listScroll[0];
        marks.putAll(old.marks);
        goal = old.goal;
    }

    void crewChanged(VoyagePayloads.ShipEditor next) {
        yard = next.yard();
    }

    private boolean mine() {
        return yard.getBoolean("Mine");
    }

    private ListTag hangar() {
        return yard.getList("Hangar", Tag.TAG_COMPOUND);
    }

    private void act(String act, String text, int n) {
        PacketDistributor.sendToServer(new VoyagePayloads.Yard(msg.pos(), yard.getUUID("Owner"), act, text, n));
    }

    /** What Build takes and gives back. */
    private ShipCost.Change cost() {
        return ShipCost.refit(from, current(), owed);
    }

    private static TidepoolButton.Builder tb(String text, Button.OnPress onPress) {
        return TidepoolButton.tide(Component.literal(text), onPress).theme(T);
    }

    /** Development screenshots ({@code DevShots}): shows this layout with a group open, carrying a module over a cell or none. */
    public void devShow(ShipLayout l, String groupName, String carry, int x, int y, int z) {
        design = l;
        nameValue = l.name();
        group = Group.valueOf(groupName);
        selected = null;
        lookAt = focus = swing = null;
        fitted = 0;
        pitch = 24;
        zoom = zoomTarget = 1;
        turned = true;
        mirror = true;
        yaw = 215;
        deck = -1;
        angle = Angle.FREE;
        chosen.clear();
        searched = "";
        open = 0;
        drop();
        if (carry != null) {
            carried = Entry.of(carry);
            snap = Snap.at(l, carry, x, y, z, 0, false).orElse(null);
        }
        devHeld = carry != null;
        rebuildWidgets();
    }

    /** Development screenshots: does what the First ship guide asks for, as a player would. Returns the step it was on, or "". */
    public String devTeach() {
        FirstShip.Step step = guide.shown();
        if (step == null) return "";
        devHeld = false;
        switch (step) {
            case GOAL -> {
                if (!listOpen()) click(around(addButton));
                click(around(goalButton));
                click(around(goalButton));
            }
            case TAKE -> {
                if (!listOpen()) click(around(addButton));
                click(rowToTake());
            }
            case SNAP -> {
                padAt = points().get(0);
                padPlace();
            }
            case BREAK -> {
                show(design.of(ModuleKind.GEAR).get(0));
                remove();
            }
            case FIX -> {
                if (!checkOpen()) click(around(checkButton));
                click(fixAt(false));
                if (proposal != null) accept();
                else if (carried != null) {
                    padAt = points().get(0);
                    padPlace();
                }
            }
            case NUMBER -> guide.see(design.modules().size(), new FirstShip.Sight(false, false, false, false, true, false, false, false));
            case PAINT -> {
                if (paintSlot < 0) {
                    click(around(paintButton));
                    setColour(0x3A5AA8);
                } else click(around(paintButton));
            }
            case DECK -> {
                if (!checkOpen()) click(around(checkButton));
                click(fixAt(true));
            }
            case BUILD -> guide.built();
        }
        return step.id();
    }

    /** Development screenshots: lists what helps with a goal. */
    public void devGoal(int i) {
        open = 1;
        want(ShipGoals.Goal.values()[i]);
    }

    private void click(int[] at) {
        if (at == null) return;
        mouseClicked(at[0] + at[2] / 2.0, at[1] + at[3] / 2.0, 0);
        mouseReleased(at[0] + at[2] / 2.0, at[1] + at[3] / 2.0, 0);
    }

    /** Development screenshots: seen from the top, a side, the front or freely, one deck or all, with these picked and moved. */
    public void devLook(String from, int floor, List<Placed> some, int along) {
        view(Angle.valueOf(from));
        deck = floor;
        chosen.addAll(some);
        if (along != 0) step = new int[]{0, 0, along};
        devHeld = along != 0;
        open = 0;
        rebuildWidgets();
    }

    /** Development screenshots: opens a side panel of a narrow screen, or looks for a word. */
    public void devOpen(int which, String word) {
        open = which;
        middle = Float.NaN;
        searched = word;
        rebuildWidgets();
    }

    /** Development screenshots: the first press on Fix, Go or Add, or the paint picker opened on a slot (or closed). */
    public void devPress(boolean fix, int paint) {
        if (fix) {
            open = 2;
            rebuildWidgets();
        }
        if (fix && !rows.isEmpty() && rows.get(0).fix != null) take(rows.get(0));
        if (paint >= 0) {
            paintOpenedWith = design;
            design = design.withPaint(0x2E3440, 0xD8A23A);
        }
        paintSlot = paint;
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
        paintOpenedWith = dart();
        testing = testedFor > 0 ? net.minecraft.Util.getMillis() - testedFor : 0;
        yaw = 205;
        pitch = 22;
        rebuildWidgets();
    }

    private ShipLayout dart() {
        return ShipLayout.starter(Hull.DART);
    }

    /** Holds what {@link #devShow} carries in place, with no mouse to follow. */
    private boolean devHeld;

    // ---- layout -----------------------------------------------------------------------------------------------

    /** The strip along the bottom, and the button at its end. */
    private static final int BELT = 18, BAR_H = 23, BUILD_W = 62;
    /** Left of the screen: the ship's name and power, and the card of what is picked. */
    private static final int CARD_W = 142;

    /** Nothing but the ship is on the screen until it is asked for: what can be added, or the flight check, one at a time. */
    private boolean listOpen() {
        return open == 1;
    }

    private boolean checkOpen() {
        return open == 2;
    }

    private void toggle(int which) {
        open = open == which ? 0 : which;
        goals = false;
        rebuildWidgets();
    }

    /** A panel over the ship: dark glass with a line along its top, so that the ship stays the brightest thing there is. */
    private static void glass(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, 0xD0061219);
        g.fill(x, y, x + w, y + 1, 0xFF4A7AB0);
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        rightW = Math.max(132, Math.min(180, width * 30 / 100));
        rightX = width - rightW;
        barY = height - BAR_H;
        rowY = barY - KeyHint.HIGH - 2;
        beltY = rowY - 25 - BELT;
        prevX0 = 4;
        prevX1 = open != 0 && paintSlot < 0 ? rightX - 4 : width - 4;
        list = null;
        picker = null;
        hexBox = null;
        search = null;
        goalButton = paintButton = addButton = checkButton = letGoButton = null;
        if (paintSlot >= 0) {
            buildPaintPicker();
            return;
        }
        if (listOpen()) buildList();
        buildCards();
        buildTop();
        buildHands();
        buildBar();
    }

    /** What is in the open group, or with something typed in the search box, everything whose name has it. */
    private List<Entry> entries() {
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
            Map<String, ShipGoals.Help> by = helps;
            out.sort(Comparator.comparing((Entry e) -> !usable(e)).thenComparing(e -> !by.get(e.module() != null ? e.module() : e.tool().id).needs().isEmpty()));
            // Of a line only the mark that helps most, which now comes first.
            Set<String> lines = new HashSet<>();
            out.removeIf(e -> e.module() != null && !Lines.of(e.module()).isEmpty() && !lines.add(Lines.of(e.module())));
            return out;
        }
        if (group == Group.SHIPS && want.isEmpty()) {
            if (mine() && !yard.getBoolean("None")) {
                out.add(Entry.of(new Own(Own.Kind.OUT, ShipLayout.decode(msg.design()).orElse(from), -1, Tidepool.tr(yard.getBoolean("Crippled") ? "voyage.hangar.crippled" : "voyage.hangar.on_pad"))));
                for (int i = 0; i < hangar().size(); i++) {
                    CompoundTag t = hangar().getCompound(i);
                    String about = t.getBoolean("Crippled") ? Tidepool.tr("voyage.hangar.crippled") : t.getInt("Stacks") + t.getInt("Creatures") > 0
                            ? loaded(t.getInt("Stacks"), t.getInt("Creatures")) : Tidepool.tr("voyage.hangar.away");
                    int row = i;
                    ShipLayout.decode(t.getString("Design")).ifPresent(l -> out.add(Entry.of(new Own(Own.Kind.HANGAR, l, row, about))));
                }
                out.add(Entry.of(new Own(Own.Kind.NEW, ShipLayout.empty(""), -1, Tidepool.tr("voyage.hangar.slots", hangar().size() + 1, yard.getInt("Slots")))));
            }
            var p = Minecraft.getInstance().player;
            if (p != null) for (var s : p.getInventory().items) dev.primordia.neoforge.voyage.ShipPlans.read(s)
                    .ifPresent(l -> out.add(Entry.of(new Own(Own.Kind.PLAN, l, -1, Tidepool.tr("voyage.hangar.plan")))));
            for (Hull h : Hull.values()) out.add(Entry.of(h));
            out.add(new Entry(null, null, null));
            return out;
        }
        List<String> modules = new ArrayList<>();
        for (String id : Modules.ids()) if (Modules.get(id).map(v -> (want.isEmpty() ? group.kinds.contains(v.kind()) : v.name().toLowerCase(Locale.ROOT).contains(want)) && shown(id, v)).orElse(false)) modules.add(id);
        for (String id : Lines.folded(modules, marks, id -> usable(Entry.of(id)), design.shipClass())) out.add(Entry.of(id));
        if (!want.isEmpty() || group == Group.WEAPONS || group == Group.TOOLS)
            for (ShipPart t : ShipPart.of(ShipPart.Slot.BELT))
                if (t != ShipPart.WARD_SHIELD && (want.isEmpty() ? BeltRules.tool(t).weapon() == (group == Group.WEAPONS) : t.title.toLowerCase(Locale.ROOT).contains(want))) out.add(Entry.of(t));
        if (onlyMine) out.removeIf(e -> !usable(e));
        // What you can fit first; what you haven't found yet waits at the bottom.
        out.sort(Comparator.comparing((Entry e) -> !usable(e)));
        return out;
    }

    /** A maker's module is listed once you may build it or the ship has one, so the list isn't mostly locks. */
    private boolean shown(String id, ModuleVariant v) {
        return v.maker().isEmpty() || FlightCheck.available(v, found) || from.count(id) > 0;
    }

    /** What keeps something in the list from being yours, or "". */
    private String unlock(Entry e) {
        if (e.own() != null) return "";
        if (e.tool() != null) return ShipRules.available(e.tool(), found) || from.belt().contains(e.tool()) ? "" : e.tool().unlock;
        if (e.variant() != null) return FlightCheck.available(e.variant(), found) || from.count(e.module()) > 0 ? "" : e.variant().missing(found);
        if (e.ship() != null) for (Placed p : ShipLayout.starter(e.ship()).modules()) {
            String u = unlock(Entry.of(p.id()));
            if (!u.isEmpty()) return u;
        }
        return "";
    }

    private boolean usable(Entry e) {
        if (e.own() != null && e.own().kind() == Own.Kind.NEW) return hangar().size() + 1 < yard.getInt("Slots");
        return unlock(e).isEmpty();
    }

    private static final int GROUPS_ACROSS = 5, GROUP_H = 17;

    /** The left panel: the groups as pictures, a search box, and the list. */
    private void buildList() {
        int x = rightX + 6, w = rightW - 12, y = 18, each = w / GROUPS_ACROSS;
        for (Group gr : Group.values()) {
            int i = gr.ordinal();
            var b = tb("", btn -> open(gr)).bounds(x + i % GROUPS_ACROSS * each, y + i / GROUPS_ACROSS * GROUP_H, each - 1, GROUP_H - 1).tooltip(Tooltip.create(Component.literal(gr.title())));
            if (gr == group && goal == null) b.primary();
            addRenderableWidget(b.build());
        }
        y += 2 * GROUP_H + 2;
        if (group != Group.SHIPS || goal != null || guide.on()) {
            var want = tb(goal == null ? Tidepool.tr("voyage.goal.ask") : Tidepool.tr("voyage.goal." + goal.id()) + "  x", b -> {
                if (goal != null) want(null);
                else {
                    goals = !goals;
                    rebuildWidgets();
                }
            }).bounds(x, y, w, 14).tooltip(tip(goal == null ? "voyage.goal.ask.tip" : "voyage.goal.clear.tip"));
            if (goal != null || goals) want.primary();
            goalButton = addRenderableWidget(want.build());
            y += 16;
            if (goals) {
                for (ShipGoals.Goal g : ShipGoals.Goal.values()) {
                    Button b = addRenderableWidget(tb(Tidepool.tr("voyage.goal." + g.id()), btn -> want(g)).bounds(x, y, w, 15).tooltip(tip("voyage.goal." + g.id() + ".tip")).build());
                    if (g == ShipGoals.Goal.FASTER) goalButton = b;
                    y += 16;
                }
                return;
            }
        }
        int filter = font.width(Tidepool.tr("voyage.editor.only_mine")) + 8;
        EditBox box = new EditBox(font, x, y, w - filter - 3, 14, Component.literal(Tidepool.tr("voyage.editor.search")));
        box.setHint(Component.literal(Tidepool.tr("voyage.editor.search")));
        box.setMaxLength(24);
        box.setValue(searched);
        box.setResponder(v -> {
            if (v.equals(searched)) return;
            searched = v;
            listScroll[0] = 0;
            if (list != null) list.show(entries());
        });
        search = addRenderableWidget(box);
        var mineOnly = tb(Tidepool.tr("voyage.editor.only_mine"), b -> {
            onlyMine = !onlyMine;
            listScroll[0] = 0;
            rebuildWidgets();
        }).bounds(x + w - filter, y, filter, 14).tooltip(tip("voyage.editor.only_mine.tip"));
        if (onlyMine) mineOnly.primary();
        addRenderableWidget(mineOnly.build());
        y += 17;
        boolean codes = group == Group.SHIPS && goal == null;
        list = new ShipModuleList(x, y, w, barY - 5 - y - (codes ? 17 : 0), T, entries(), listScroll, new ShipModuleList.Host() {
            @Override public void press(Entry e, double mx, double my) { pick(e, mx, my); }
            @Override public boolean usable(Entry e) { return ShipEditorScreen.this.usable(e); }
            @Override public int aboard(Entry e) {
                return e.module() != null ? design.count(e.module()) : e.tool() != null && design.belt().contains(e.tool()) ? 1 : 0;
            }
            @Override public void line(GuiGraphics g, Entry e, int x, int y, int w) { rowLine(g, e, x, y, w); }
            @Override public String tip(Entry e) {
                if (e.module() != null) guide.looked(e.module());
                return tipFor(e);
            }
            @Override public int[] mark(Entry e) {
                if (e.module() == null || goal != null || Lines.of(e.module()).isEmpty()) return null;
                List<String> all = Lines.marks(e.module());
                return new int[]{all.indexOf(e.module()) + 1, all.size()};
            }
            @Override public void turn(Entry e, int by) {
                String to = Lines.step(e.module(), by);
                if (to.equals(e.module())) return;
                marks.put(Lines.of(to), to);
                Tidepool.click();
                if (list != null) list.swap(entries());
            }
            @Override public boolean isNew(Entry e) { return e.module() != null && guide.isNew(e.module()); }
            @Override public void thumb(GuiGraphics g, Entry e, int cx, int cy, int size) { ShipEditorScreen.this.thumb(g, e, cx, cy, size); }
        });
        addRenderableWidget(list);
        if (!codes) return;
        int half = (w - 2) / 2;
        addRenderableWidget(tb(Tidepool.tr("voyage.editor.copy"), b -> {
            Minecraft.getInstance().keyboardHandler.setClipboard(current().encode());
            say(Tidepool.tr("voyage.editor.copied"));
        }).bounds(x, barY - 19, half, 14).tooltip(tip("voyage.editor.copy.tip")).build());
        addRenderableWidget(tb(Tidepool.tr("voyage.editor.paste"), b -> paste()).bounds(x + half + 2, barY - 19, half, 14)
                .tooltip(tip("voyage.editor.paste.tip")).build());
    }

    private static Tooltip tip(String key) {
        return Tooltip.create(Component.literal(Tidepool.tr(key)));
    }

    private void paste() {
        var pasted = ShipLayout.decode(Minecraft.getInstance().keyboardHandler.getClipboard());
        if (pasted.isEmpty()) {
            say(Tidepool.tr("voyage.editor.no_code"));
            return;
        }
        nameValue = pasted.get().name();
        change(pasted.get());
        say(Tidepool.tr("voyage.editor.pasted", pasted.get().name()));
    }

    /** Lists what helps with a goal, or with null the open group again. The ship itself never changes for it. */
    private void want(ShipGoals.Goal g) {
        goal = g;
        goals = false;
        searched = "";
        listScroll[0] = 0;
        if (g == null && group == Group.SHIPS) group = Group.COCKPITS;
        rebuildWidgets();
    }

    private void open(Group gr) {
        goal = null;
        goals = false;
        if (gr != group) listScroll[0] = 0;
        group = gr;
        searched = "";
        open = 1;
        rebuildWidgets();
    }

    /** What a module gives, the main thing first: "+6 thrust". Nearly everything gives some hull, so that comes last. */
    private static final List<String> GIVES = List.of("make", "ring", "thrust", "turn", "seats", "cargo", "pens", "energy", "turret", "belt", "carry", "shield", "refill", "mend", "throw", "spool", "found", "em", "lock", "hull", "stations");

    private static List<String> gives(ModuleVariant v) {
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
            else if (key.equals("stations")) out.add(Tidepool.tr("voyage.editor.gives.stations", by - 1));
            else if (key.equals("mend") || key.equals("spool") || key.equals("refill") || key.equals("found") || key.equals("em") || key.equals("lock")) {
                if (by != 100) out.add((by > 100 ? "+" : "\u2212") + Math.abs(by - 100) + "% " + Tidepool.tr("voyage.editor.gives." + key));
            }
            else out.add((by > 0 ? "+" : "\u2212") + Math.abs(by) + " " + Tidepool.tr("voyage.editor.gives." + (key.equals("seats") && by == 1 ? "seat" : key)));
        }
        return out;
    }

    /** The small line of a row: a module's main number and the power it wants, or what would open it. */
    private void rowLine(GuiGraphics g, Entry e, int x, int y, int w) {
        String u = unlock(e);
        if (!u.isEmpty()) {
            g.drawString(font, Tidepool.fit(font, ShipRules.howFound(u), w), x, y, T.muted(), false);
            return;
        }
        ModuleVariant v = e.variant();
        ShipGoals.Help help = goal == null ? null : helps.get(e.module() != null ? e.module() : e.tool() != null ? e.tool().id : "");
        if (help != null) {
            boolean ready = help.needs().isEmpty();
            g.drawString(font, Tidepool.fit(font, ready ? help.says() : help.needs(), w), x, y, ready ? Tidepool.GOOD : T.dna(), false);
            return;
        }
        if (v == null) {
            g.drawString(font, Tidepool.fit(font, e.tool() != null ? Tidepool.tr("voyage.editor.on_belt") : e.own() != null ? e.own().about() : e.ship() == null ? Tidepool.tr("voyage.editor.empty_ship.line")
                    : Tidepool.tr("voyage.editor.ship_line", e.ship().seats, e.ship().cargo), w), x, y, T.head(), false);
            return;
        }
        if (v.power() > 0) {
            String p = String.valueOf(v.power());
            int px = x + w - font.width(p);
            g.drawString(font, p, px, y, T.dna(), false);
            g.fill(px - 5, y + 1, px - 2, y + 7, GOLD);
            w -= font.width(p) + 8;
        }
        List<String> gives = gives(v);
        String both = gives.size() > 1 ? gives.get(0) + ", " + gives.get(1) : "";
        if (!both.isEmpty() && font.width(both) <= w) gives = List.of(both);
        g.drawString(font, Tidepool.fit(font, gives.isEmpty() ? v.mass() + " " + Tidepool.tr("voyage.editor.gives.mass") : gives.get(0), w), x, y, gives.isEmpty() ? T.muted() : Tidepool.GOOD, false);
    }

    private String tipFor(Entry e) {
        String u = unlock(e), about;
        if (e.variant() != null) {
            List<String> all = gives(e.variant());
            all.add(e.variant().mass() + " " + Tidepool.tr("voyage.editor.gives.mass"));
            if (e.variant().power() > 0) all.add(Tidepool.tr("voyage.editor.gives.power", e.variant().power()));
            about = e.title() + "\n" + String.join(", ", all) + "\n" + e.variant().description() + costLine(e.variant().cost());
        }
        else if (e.tool() != null) about = e.tool().description + costLine(e.tool().cost);
        else if (e.own() != null) about = Tidepool.tr(usable(e) ? "voyage.hangar.tip." + e.own().kind().name().toLowerCase(Locale.ROOT) : "voyage.hangar.tip.full");
        else if (e.ship() != null) about = e.ship().description + "\n" + Tidepool.tr("voyage.editor.ship.tip");
        else about = Tidepool.tr("voyage.editor.empty_ship.tip");
        ShipGoals.Help help = goal == null ? null : helps.get(e.module() != null ? e.module() : e.tool() != null ? e.tool().id : "");
        if (help != null) about = help.says() + Tidepool.tr("voyage.goal.here") + (help.swaps().isEmpty() ? "" : " " + Tidepool.tr("voyage.goal.swaps", help.swaps())) + (help.needs().isEmpty() ? "" : "\n" + help.needs() + ".") + "\n" + about;
        return u.isEmpty() ? about : about + "\n" + (e.tool() != null ? ShipRules.howFound(e.tool()) : ShipRules.howFound(u));
    }

    private static String costLine(Map<String, Integer> cost) {
        return cost.isEmpty() ? "" : "\n" + Tidepool.tr("voyage.editor.costs", items(cost));
    }

    private static String items(Map<String, Integer> cost) {
        List<String> items = new ArrayList<>();
        cost.forEach((k, v) -> items.add(v + " " + Vehicles.itemWords(k)));
        return String.join(", ", items);
    }

    /** A line of the flight check and what is offered for it. */
    private record Row(Issue issue, ShipFixes.Fix fix, int y, int h, int first) {}

    /** The top of the flight check. */
    private int checkY() {
        return -1;
    }

    private int cardH() {
        return yardPanel() ? 76 : Math.min(104, rowY - 26 - cardY());
    }

    /** The card stands under the ship's name, and under the guide while that is out. */
    private int cardY() {
        return 32 + guide.high(font, CARD_W);
    }

    /** Whether there is a card of what is carried or picked, or of the hangar. */
    private boolean carded() {
        return yardPanel() || carried != null || selected != null || design.onBelt(beltSlot) != null;
    }

    private int adviceW() {
        int w = 0;
        for (ShipFixes.How h : ShipFixes.How.values()) w = Math.max(w, font.width(advice(h)));
        for (String k : new String[]{"lay", "show"}) w = Math.max(w, font.width(Tidepool.tr("voyage.editor.deck." + k)));
        return w + 8;
    }

    private static String advice(ShipFixes.How h) {
        return Tidepool.tr("voyage.editor.check." + h.name().toLowerCase(Locale.ROOT));
    }

    private void layRows() {
        // Why each line matters stands under it while there is room for them all, and in its tip always.
        if (!layRows(true)) layRows(false);
    }

    private String why(Issue i) {
        return i.code() == FlightCheck.Code.DECK ? dev.primordia.core.voyage.ship.DeckRules.why(design) : ShipFixes.why(i);
    }

    private boolean layRows(boolean why) {
        rows.clear();
        int y = checkY() + 21, w = rightW - 16 - 9 - adviceW() - 3;
        for (Issue i : issues()) {
            int first = Math.max(why ? 12 : 0, 10 * font.split(Component.literal(i.text()), w).size());
            int h = Math.max(15, first + (why ? 10 * font.split(Component.literal(why(i)), rightW - 16 - 9).size() : 0) + 3);
            if (y + h > barY - (rows.size() + 1 < issues().size() ? 15 : 6) && !(rows.isEmpty() && !why)) return false; // room to say how many more
            rows.add(new Row(i, ShipFixes.of(i, design, found, from).orElse(null), y, h, why ? first : 0));
            y += h;
        }
        return true;
    }

    /** The buttons of the yard's card, and one beside each line of the flight check while that is open. */
    private void buildCards() {
        int x = 10, w = CARD_W - 8, half = (w - 4) / 2;
        if (yardPanel()) {
            boolean row = hangarRow >= 0;
            int y = cardY() + cardH() - 18;
            var a = row ? tb(Tidepool.tr("voyage.hangar.take_out"), b -> act("swap", hangar().getCompound(hangarRow).getString("Design"), hangarRow)).primary()
                    : tb(Tidepool.tr("voyage.hangar.write_plan"), b -> writePlan()).tooltip(tip("voyage.hangar.write_plan.tip"));
            var c = row ? tb(Tidepool.tr(scrapping ? "voyage.hangar.scrap_sure" : "voyage.hangar.scrap"), b -> scrap()).tooltip(tip("voyage.hangar.scrap.tip"))
                    : tb(Tidepool.tr("voyage.crew.title"), b -> minecraft.setScreen(new ShipCrewScreen(this, new VoyagePayloads.ShipEditor(msg.pos(), msg.design(), msg.found(), msg.fuel(), msg.aboard(), yard))))
                    .tooltip(tip("voyage.crew.tip"));
            addRenderableWidget(a.bounds(x, y, half, 14).build());
            Button second = c.bounds(x + half + 4, y, half, 14).build();
            second.active = row || mine() && !yard.getBoolean("None");
            addRenderableWidget(second);
        }
        if (!checkOpen()) return;
        layRows();
        x = rightX + 8;
        w = rightW - 16;
        for (Row r : rows) if (r.issue.code() == FlightCheck.Code.DECK) addRenderableWidget(deckButton(x + w - adviceW(), r.y - 3));
        for (Row r : rows) if (r.fix != null)
            addRenderableWidget(tb(advice(r.fix.how()), b -> take(r)).bounds(x + w - adviceW(), r.y - 3, adviceW(), 14).tooltip(Tooltip.create(Component.literal(r.fix.says()))).build());
    }

    /** What the button beside a line of the flight check does. The ship itself only changes when the player clicks it. */
    private void take(Row r) {
        ShipFixes.Fix f = r.fix;
        drop();
        chosen.clear();
        open = 0;
        switch (f.how()) {
            case GO -> show(f.where());
            case FIX -> {
                proposal = f;
                selected = null;
                if (f.where() != null) look(f.where());
                rebuildWidgets();
            }
            case ADD -> {
                group = Group.of(Modules.get(f.module()).orElseThrow().kind());
                searched = "";
                carry(Entry.of(f.module()));
            }
        }
    }

    /** Whether the card has the hangar's buttons: the list of ships is open and nothing is picked on the ship. */
    private boolean yardPanel() {
        return listOpen() && group == Group.SHIPS && goal == null && carried == null && selected == null && design.onBelt(beltSlot) == null;
    }

    private void writePlan() {
        act("plan", current().encode(), 0);
        say(Tidepool.tr("voyage.hangar.writing"));
    }

    /** Whether Scrap was pressed once: the second press does it. */
    private boolean scrapping;

    private void scrap() {
        if (scrapping) act("scrap", hangar().getCompound(hangarRow).getString("Design"), hangarRow);
        scrapping = !scrapping;
        rebuildWidgets();
    }

    /** The ship's name, which a click changes, with the guide's button after it; on the right what can be undone, and the decks. */
    private void buildTop() {
        EditBox name = new EditBox(font, 7, 6, CARD_W - 18, 11, Component.literal(Tidepool.tr("voyage.editor.name")));
        name.setBordered(false);
        name.setMaxLength(ShipDesign.MAX_NAME);
        name.setValue(nameValue);
        name.setTextColor(GOLD);
        name.setHint(Component.literal(Tidepool.tr("voyage.editor.name")));
        name.setTooltip(tip("voyage.editor.name.tip"));
        name.setResponder(v -> {
            nameValue = v;
            if (refitButton != null) refitButton.active = canRefit();
        });
        addRenderableWidget(name);
        if (mine()) hint("", "?", b -> {
            guide.toggle();
            rebuildWidgets();
        }, guide.on(), guide.over() ? "voyage.first.again.tip" : guide.on() ? "voyage.first.off.tip" : "voyage.first.on.tip").setPosition(CARD_W - 6, 4);
        int right = prevX1;
        for (boolean again : new boolean[]{true, false}) {
            if ((again ? redo : undo).isEmpty()) continue;
            Button b = hint(again ? "^Y" : "^Z", Tidepool.tr(again ? "voyage.editor.redo" : "voyage.editor.undo"), x -> { if (again) redo(); else undo(); }, false, again ? "voyage.editor.redo.tip" : "voyage.editor.undo.tip");
            right -= b.getWidth();
            b.setPosition(right, 4);
            right -= 2;
        }
        // The decks stand one over another at the side, as they do on the ship.
        deckW = Math.max(font.width(Tidepool.tr("voyage.editor.deck", 9)), font.width(Tidepool.tr("voyage.editor.deck.all")));
        deckX = prevX1 - deckW;
        int y = (rowY - 40) / 2;
        for (int by : new int[]{1, -1}) {
            Button b = hint("", by > 0 ? "+" : "-", x -> deck(by), false, by > 0 ? "voyage.editor.deck.up" : "voyage.editor.deck.down");
            b.setPosition(deckX + (deckW - b.getWidth()) / 2, by > 0 ? y : y + 26);
        }
    }

    private Button hint(String cap, String says, Button.OnPress press, boolean on, String tip) {
        return hint(cap, says, "", 0, press, on, tip);
    }

    private Button hint(String cap, String says, String more, int colour, Button.OnPress press, boolean on, String tip) {
        Button b = addRenderableWidget(new KeyHint(cap, says, more, colour, on, press));
        b.setTooltip(tip(tip));
        return b;
    }

    /** The line over the strip: what the keys do now. With something in hand or picked, what can be done to it; else what the screen has. */
    private void buildHands() {
        boolean many = chosen.size() > 1, any = selected != null || carried != null && carried.module() != null, taken = many || selected != null || beltSlot >= 0 && design.onBelt(beltSlot) != null;
        List<Button> row = new ArrayList<>();
        int spare = 0; // how many at the start of the line can go first
        if (any || taken || carried != null || proposal != null) {
            if (carried == null && proposal == null) {
                row.add(checkHint());
                row.add(paintHint());
                spare = 2;
            }
            if (any) {
                row.add(hint("R", Tidepool.tr("voyage.editor.turn"), b -> turn(), false, "voyage.editor.turn.tip"));
                row.add(hint("F", Tidepool.tr("voyage.editor.flip"), b -> flip(), false, "voyage.editor.flip.tip"));
            }
            if (selected != null) row.add(hint("G", Tidepool.tr("voyage.editor.another"), b -> another(selected), false, "voyage.editor.another.tip"));
            if (taken) row.add(hint("Del", Tidepool.tr("voyage.editor.remove"), b -> remove(), false, "voyage.editor.remove.tip"));
            row.add(letGoButton = hint("Esc", Tidepool.tr("voyage.editor.let_go"), b -> unpick(), false, "voyage.editor.let_go.tip"));
        } else {
            row.add(addButton = hint("G", Tidepool.tr("voyage.editor.add"), b -> toggle(1), open == 1, "voyage.editor.add.tip"));
            row.add(checkHint());
            row.add(paintHint());
            row.add(hint("M", Tidepool.tr("voyage.editor.mirror"), b -> toggleMirror(), mirror, "voyage.editor.mirror.tip"));
            row.add(hint("V", angle.title(), b -> view(Angle.values()[(angle.ordinal() + 1) % Angle.values().length]), false, "voyage.editor.view." + angle.name().toLowerCase(Locale.ROOT) + ".tip"));
            if (open == 0) {
                Button board = hint("", Tidepool.tr("voyage.editor.board"), b -> {
                    PacketDistributor.sendToServer(new VoyagePayloads.Board(msg.pos()));
                    onClose();
                }, false, "voyage.editor.board.tip");
                board.active = mine() && !yard.getBoolean("None");
                row.add(board);
                Button walk = hint("Tab", Tidepool.tr("voyage.editor.walk"), b -> walk(), false, "voyage.editor.walk.tip");
                walk.active = canWalk();
                row.add(walk);
            }
            row.add(hint("Esc", Tidepool.tr(open == 0 ? "voyage.editor.close" : "voyage.editor.back"), b -> {
                if (open != 0) toggle(open);
                else onClose();
            }, false, open == 0 ? "voyage.editor.close.tip" : "voyage.editor.back.tip"));
        }
        // What has no room beside an open panel is a key only.
        while (row.size() > 2 && row.stream().mapToInt(b -> b.getWidth() + 2).sum() > prevX1 - 2) {
            Button last = row.remove(spare > 0 ? --spare : row.size() - 1);
            removeWidget(last);
            if (last == paintButton) paintButton = null;
            if (last == checkButton) checkButton = null;
        }
        // Under an open panel the line keeps to its left.
        int x = Math.max(4, prevX1 - row.stream().mapToInt(Button::getWidth).sum() - 2 * (row.size() - 1));
        for (Button b : row) {
            b.setPosition(x, rowY);
            x += b.getWidth() + 2;
        }
    }

    private Button checkHint() {
        int wrong = (int) issues().stream().filter(Issue::error).count(), all = issues().size();
        return checkButton = hint("C", Tidepool.tr("voyage.editor.check.short"), all == 0 ? Tidepool.tr("voyage.editor.check.ready") : String.valueOf(all), wrong > 0 ? Tidepool.BAD_LIGHT : all > 0 ? GOLD : Tidepool.GOOD,
                b -> toggle(2), open == 2, "voyage.editor.check.tip");
    }

    private Button paintHint() {
        return paintButton = hint("J", Tidepool.tr("voyage.editor.mode.paint"), b -> openPaint(0), false, "voyage.editor.mode.paint.tip");
    }

    /** Leaves alone what was picked, carried or offered. */
    private void unpick() {
        selected = null;
        beltSlot = -1;
        letGo();
    }

    /** At the end of the strip: Build. */
    private void buildBar() {
        refitButton = tb(Tidepool.tr(fresh ? "voyage.editor.build_new" : "voyage.editor.refit"), b -> refit()).bounds(width - BUILD_W, barY + 3, BUILD_W - 4, 17).primary().tooltip(tip("voyage.editor.refit.tip")).build();
        refitButton.active = canRefit();
        addRenderableWidget(refitButton);
    }

    private void say(String s) {
        note = s;
        noteAt = net.minecraft.Util.getMillis();
    }

    // ---- looking ----------------------------------------------------------------------------------------------

    /** Where the ship is seen from. */
    private enum Angle {
        TOP, SIDE, FRONT, FREE;

        String title() {
            return Tidepool.tr("voyage.editor.view." + name().toLowerCase(Locale.ROOT));
        }
    }

    private void view(Angle a) {
        angle = a;
        turned = true;
        lookAt = null;
        zoomTarget = 1;
        // The way round that has the ship's nose toward the eye.
        float front = 0;
        for (int k = 1; k < 4; k++) if (ShipPreview.nearness(90 * k, 0, 0, 0, 1) > ShipPreview.nearness(front, 0, 0, 0, 1)) front = 90 * k;
        swing = switch (a) {
            case FRONT -> new float[]{front, 0};
            case SIDE -> new float[]{front - 90, 0};
            case TOP -> new float[]{front + 180, 89.9f};
            case FREE -> new float[]{215, 24};
        };
        Tidepool.click();
        rebuildWidgets();
    }

    /** One deck up or down; past the lowest and the highest all of them are shown again. */
    private void deck(int by) {
        int top = 0;
        for (Placed p : design.modules()) top = Math.max(top, p.y());
        if (carried != null) top = Math.min(top + 1, design.shipClass().high - 1);
        deck = deck < 0 ? by > 0 ? 0 : top : deck + by > top || deck + by < 0 ? -1 : deck + by;
        if (selected != null && !onDeck(selected)) selected = null;
        chosen.removeIf(p -> !onDeck(p));
        pointsFor = null;
        Tidepool.click();
        rebuildWidgets();
    }

    private boolean onDeck(Placed p) {
        return deck < 0 || p.y() == deck;
    }

    // ---- editing ----------------------------------------------------------------------------------------------

    private ShipLayout current() {
        return design.withName(nameValue);
    }

    /** What is wrong with the ship as it is now, worked out again only when it changes. */
    private List<Issue> issues() {
        if (checked != design) {
            issues = FlightCheck.of(design, found, from, aboard);
            // The deck comes after what is wrong with the ship and before the warnings.
            String deck = dev.primordia.core.voyage.ship.DeckRules.says(design.shipClass(), deckState());
            if (!deck.isEmpty()) {
                issues = new ArrayList<>(issues);
                int at = (int) issues.stream().filter(Issue::error).count();
                issues.add(at, new Issue(FlightCheck.Code.DECK, deck, null, null));
            }
            checked = design;
        }
        return issues;
    }

    /** How the landing deck at this pad stands for the ship's class; ready where none is needed. */
    private dev.primordia.core.voyage.ship.DeckRules.State deckState() {
        int[] n = yard.getCompound("Deck").getIntArray(dev.primordia.core.voyage.ship.DeckRules.far(design) ? "Far" : design.shipClass().name());
        return n.length < 3 ? dev.primordia.core.voyage.ship.DeckRules.State.READY : new dev.primordia.core.voyage.ship.DeckRules.State(n[0], n[1], n[2]);
    }

    /** The server laid some plates: the flight check is worked out again. */
    void deck(CompoundTag now) {
        yard.put("Deck", now);
        checked = null;
        rebuildWidgets();
    }

    /** The button beside the deck's line: lays the plates there are, or closes the screen and shows what is wanted in the world. */
    private Button deckButton(int x, int y) {
        var stands = deckState();
        boolean lay = stands.blocked() + stands.away() == 0 && yard.getCompound("Deck").getInt("Plates") > 0;
        String key = lay ? "voyage.editor.deck.lay" : "voyage.editor.deck.show";
        return tb(Tidepool.tr(key), b -> {
            act("lay", design.shipClass().name() + (dev.primordia.core.voyage.ship.DeckRules.far(design) ? "+" : ""), lay ? 1 : 0);
            if (!lay) onClose();
        }).bounds(x, y, adviceW(), 14).tooltip(tip(key + ".tip")).build();
    }

    // ---- one plan with those who build in first person (Walks) ------------------------------------------------

    /** The ship on the pad's body, or -1; the number of the plan this layout was made from; and the plan as the server has it. */
    private int bodyId = -1, planRev;
    private ShipLayout synced;
    /** Whether anyone is building this ship in first person now: then this screen's layout is the plan they see, and theirs is this one. */
    private boolean shared;

    /** Whether the ship on the pad is what is being changed here: not a new ship, nor one in the hangar. */
    private boolean onThePad() {
        return !fresh && hangarRow < 0 && bodyId >= 0 && !yard.getBoolean("None");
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

    /** While others build in first person, whatever changed here goes to the plan, with the number of the plan it came from. */
    @Override
    public void tick() {
        super.tick();
        if (!shared || !onThePad() || design.equals(synced)) return;
        PacketDistributor.sendToServer(new dev.primordia.neoforge.voyage.Walks.Act(msg.pos(), yard.getUUID("Owner"), "set",
                design.withName(from.name()).equals(from) ? "" : design.encode(), planRev, 0, 0, 0));
        synced = design;
        planRev++; // what the plan's number will be when the server has taken it
    }

    /** Every change goes through here, so each is one undo step. */
    private void change(ShipLayout next) {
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

    private void undo() {
        step(undo, redo);
    }

    private void redo() {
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

    /** A press on a row: a module or a tool is carried from here, and a ship takes the place of the one on the pad. */
    private void pick(Entry e, double mx, double my) {
        drop();
        hangarRow = -1;
        scrapping = false;
        if (e.own() != null) {
            Tidepool.click();
            selected = null;
            beltSlot = -1;
            focus = null;
            undo.clear();
            redo.clear();
            switch (e.own().kind()) {
                case OUT -> startOut();
                case NEW -> {
                    startNew();
                    say(Tidepool.tr("voyage.hangar.new.note"));
                }
                case PLAN -> {
                    nameValue = e.own().ship().name();
                    change(e.own().ship());
                }
                case HANGAR -> hangarRow = e.own().row();
            }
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
        ShipLayout swapped = goal == null || e.module() == null ? null : ShipGoals.swap(design, e.module()).orElse(null);
        if (swapped != null) { // a ship has one of these: it is offered in the old one's place
            Placed old = design.of(e.variant().kind()).get(0);
            proposal = new ShipFixes.Fix(ShipFixes.How.FIX, e.module(), old, swapped, Tidepool.tr("voyage.goal.swap", e.title(), Entry.of(old.id()).title()));
            Tidepool.click();
            look(old);
            rebuildWidgets();
            return;
        }
        carry(e);
        press(mx, my);
    }

    /** Takes a module or a tool in the hand. */
    private void carry(Entry e) {
        drop();
        carried = e;
        turn = 0;
        flip = false;
        selected = null;
        chosen.clear();
        beltSlot = -1;
        open = 0;
        Tidepool.click();
        rebuildWidgets();
    }

    /** Lets go of what is carried, offered or picked. */
    private void letGo() {
        drop();
        chosen.clear();
        rebuildWidgets();
    }

    /** Takes what the flight check offers. */
    private void accept() {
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
    private void drop() {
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
    private Placed twin(Placed p) {
        if (!mirror) return null;
        Placed there = p.mirrored();
        return p.over(there) ? null : design.at(there.x(), there.y(), there.z()).filter(q -> q.id().equals(p.id()) && q.x() == there.x() && q.z() == there.z()).orElse(null);
    }

    /** The ship without what is being carried off it. */
    private ShipLayout base() {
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

    private static ShipLayout with(ShipLayout l, List<Placed> all) {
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

    private void place(Placed at) {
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

    private void fit(ShipPart t, int at) {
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
    private void remove() {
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

    private void turn() {
        around(1, false);
    }

    private void flip() {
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

    private void toggleMirror() {
        mirror = !mirror;
        rebuildWidgets();
    }

    /** Turns the view to what an issue is about, or opens the list where the missing module is. */
    private void fix(Issue i) {
        drop();
        if (i.where() == null) {
            if (i.kind() != null) open(Group.of(i.kind()));
            else if (i.code() == FlightCheck.Code.LOCKED || i.code() == FlightCheck.Code.BELT) open(Group.TOOLS);
            return;
        }
        show(i.where());
    }

    /** Picks a module and turns the view to it. */
    private void show(Placed p) {
        selected = p;
        beltSlot = -1;
        look(p);
        rebuildWidgets();
    }

    private void look(Placed p) {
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
            double near = ShipPreview.nearness(turn, tip, lookAt[0] - mid[0], lookAt[1] - mid[1], lookAt[2] - mid[2]) + (tip > 0 ? 0.3 : 0);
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
    private boolean canRefit() {
        return !current().equals(from) && FlightCheck.error(issues()).isEmpty() && fits();
    }

    /** What a ship in the hangar has aboard, short enough for its row. */
    private static String loaded(int stacks, int creatures) {
        if (creatures == 0) return Tidepool.tr("voyage.hangar.cargo", stacks);
        return stacks == 0 ? Tidepool.tr("voyage.hangar.creatures", creatures) : Tidepool.tr("voyage.hangar.both");
    }

    /** Whether everyone and everything aboard has a place on the ship as it is now: the server won't throw anything out. */
    private boolean fits() {
        ShipStats s = ShipStats.of(design);
        return aboard.fits(s) && aboard.crew() <= s.seats();
    }

    private void refit() {
        guide.built();
        PacketDistributor.sendToServer(new VoyagePayloads.Refit(msg.pos(), yard.getUUID("Owner"), current().encode(), fresh));
        onClose();
    }

    // ---- Walk mode --------------------------------------------------------------------------------------------

    /** Whether the ship on the pad can be built in first person from here: there is one, and this isn't a new ship. */
    private boolean canWalk() {
        return !fresh && !yard.getBoolean("None") && !yard.getBoolean("Crippled");
    }

    /** Tab: out of the Overview and onto the ship in first person, on the same plan (this design as it stands). */
    private void walk() {
        String start = design.equals(from) ? "" : design.encode();
        PacketDistributor.sendToServer(new dev.primordia.neoforge.voyage.Walks.Act(msg.pos(), yard.getUUID("Owner"), "enter", start, 0, 0, 0, 0));
        onClose();
    }

    // ---- paint ------------------------------------------------------------------------------------------------

    private int speciesPaint() {
        return ShipClient.speciesPaint(Minecraft.getInstance().player);
    }

    /** The three colours a paint slot can be: plates, trim and glow. */
    private static final String[] PAINT_KEYS = {"voyage.editor.paint.plates", "voyage.editor.paint.trim", "voyage.editor.paint.glow"};

    /** What comes with a slot: white plates, trim in your species colour, glow as each module has it. */
    private int stockColour(int slot) {
        return slot == 1 ? speciesPaint() : 0xFFFFFF;
    }

    private static int own(ShipLayout d, int slot) {
        return slot == 0 ? d.hullPaint() : slot == 1 ? d.trimPaint() : d.glowPaint();
    }

    private static int own(ShipLayout.Coat c, int slot) {
        return slot == 0 ? c.plates() : slot == 1 ? c.trim() : c.glow();
    }

    /** The colour a paint slot shows: of the first section being painted, else the design's own, or what it comes with. */
    private int slotColour(ShipLayout d, int slot) {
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
    private ShipLayout painted(ShipLayout d, int slot, int rgb) {
        if (painting.isEmpty())
            return d.withPaint(slot == 0 ? rgb : d.hullPaint(), slot == 1 ? rgb : d.trimPaint(), slot == 2 ? rgb : d.glowPaint());
        List<ShipLayout.Coat> coats = new ArrayList<>();
        for (Placed p : painting) {
            ShipLayout.Coat c = d.coat(p.x(), p.y(), p.z()).orElse(new ShipLayout.Coat(p.x(), p.y(), p.z(), ShipLayout.STOCK, ShipLayout.STOCK, ShipLayout.STOCK));
            coats.add(new ShipLayout.Coat(p.x(), p.y(), p.z(), slot == 0 ? rgb : c.plates(), slot == 1 ? rgb : c.trim(), slot == 2 ? rgb : c.glow()));
        }
        ShipLayout out = d.withCoats(coats);
        if (out == d && !coats.isEmpty() && coats.stream().anyMatch(c -> d.coat(c.x(), c.y(), c.z()).filter(c::equals).isEmpty()))
            say(Tidepool.tr("voyage.editor.paint.too_many"));
        return out;
    }

    private void openPaint(int slot) {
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
    private void closePaint() {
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

    private void rememberColour() {
        if (paintSlot < 0 || paintOpenedWith == null) return;
        int now = slotColour(design, paintSlot);
        if (now != slotColour(paintOpenedWith, paintSlot)) recentColours = PaintColours.remember(recentColours, now);
    }

    private void setColour(int rgb) {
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
    private List<java.util.Optional<ShipPalettes.Palette>> palettes() {
        List<String> lines = new ArrayList<>();
        var list = yard.getCompound("Learn").getList("Palettes", Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) if (!list.getString(i).isEmpty()) lines.add(ShipPalettes.line(i, ShipPalettes.Palette.decode(list.getString(i)).orElse(new ShipPalettes.Palette(-1, -1, -1))));
        return ShipPalettes.read(lines);
    }

    /** Keeps the colours now on the ship (or the section) in a slot, here and on the server. */
    private void keepPalette(int slot) {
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

    private void usePalette(ShipPalettes.Palette pal) {
        rememberColour();
        if (painting.isEmpty()) design = pal.on(design);
        else for (int slot = 0; slot < 3; slot++) {
            int v = slot == 0 ? pal.plates() : slot == 1 ? pal.trim() : pal.glow();
            design = painted(design, slot, v);
        }
        Tidepool.click();
        rebuildWidgets();
    }

    /** Where the strip over the picker starts: the palettes, what is being painted, and Test. */
    private static final int PAINT_STRIP = 40;

    /** The creature editor's picker card, low on the right so the ship stays in view, with the palettes over it. */
    private void buildPaintPicker() {
        int x = Math.max(4, width - PaintPicker.W - 6), y = Math.max(4 + PAINT_STRIP, height - PaintPicker.H - 6);
        int colour = slotColour(design, paintSlot);
        picker = new PaintPicker(x, y, T, PALETTE, () -> recentColours, colour, this::setColour);
        addRenderableWidget(picker);
        for (int i = 0; i < 3; i++) {
            final int slot = i;
            var b = tb(Tidepool.tr(PAINT_KEYS[i]), btn -> { if (slot != paintSlot) openPaint(slot); }).bounds(x + 8 + i * 52, y + 6, 48, 14);
            if (i == paintSlot) b.primary();
            if (i == 2) b.tooltip(Tooltip.create(Component.literal(Tidepool.tr("voyage.editor.paint.glow.tip"))));
            addRenderableWidget(b.build());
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

        int by = y + PaintPicker.H - 22;
        boolean section = !painting.isEmpty();
        addRenderableWidget(tb(Tidepool.tr(section ? "voyage.editor.paint.like_ship" : "voyage.editor.paint.stock"), b -> {
            design = painted(design, paintSlot, ShipLayout.STOCK);
            rebuildWidgets();
        }).bounds(x + 8, by, 102, 16).tooltip(Tooltip.create(Component.literal(Tidepool.tr(section ? "voyage.editor.paint.like_ship.tip" : "voyage.editor.paint.stock.tip")))).build());
        Button revert = tb(Tidepool.tr("voyage.editor.paint.revert"), b -> {
            design = paintOpenedWith;
            rebuildWidgets();
        }).bounds(x + 118, by, 50, 16).build();
        revert.active = paintOpenedWith != null && !paintOpenedWith.equals(design);
        addRenderableWidget(revert);
        paintButton = addRenderableWidget(tb(Tidepool.tr("voyage.editor.paint.done"), b -> closePaint()).bounds(x + 174, by, 50, 16).primary().build());

        // Over the card: the kept palettes, then what is being painted and the Test button.
        int sy = y - PAINT_STRIP;
        var pals = palettes();
        for (int i = 0; i < ShipPalettes.SLOTS; i++) {
            final int slot = i;
            final var pal = pals.get(i);
            addRenderableWidget(new PaletteChip(x + 8 + i * 22, sy + 2, pal.orElse(null), slot, () -> pal.ifPresent(this::usePalette), () -> keepPalette(slot)));
        }
        Button test = tb(Tidepool.tr(testing > 0 ? "voyage.editor.paint.testing" : "voyage.editor.paint.test"), b -> {
            testing = testing > 0 ? 0 : net.minecraft.Util.getMillis();
            rebuildWidgets();
        }).bounds(x + PaintPicker.W - 52, sy + 2, 44, 16).tooltip(Tooltip.create(Component.literal(Tidepool.tr("voyage.editor.paint.test.tip")))).build();
        addRenderableWidget(test);
        if (section) addRenderableWidget(tb(Tidepool.tr("voyage.editor.paint.whole"), b -> {
            rememberColour();
            painting.clear();
            rebuildWidgets();
        }).bounds(x + PaintPicker.W - 62, sy + 21, 54, 14).build());
    }

    /** The line over the picker that says what is being painted. */
    private void renderPaintScope(GuiGraphics g) {
        if (picker == null) return;
        int x = picker.getX(), sy = picker.getY() - PAINT_STRIP;
        glass(g, x, sy, PaintPicker.W, PAINT_STRIP - 2);
        String what = painting.isEmpty() ? Tidepool.tr("voyage.editor.paint.scope.ship")
                : Tidepool.tr("voyage.editor.paint.scope.sections", painting.size());
        g.drawString(font, font.plainSubstrByWidth(what, PaintPicker.W - (painting.isEmpty() ? 16 : 76)), x + 8, sy + 24, T.text(), false);
    }

    /** One kept palette: a click puts it on, a right click (or Shift) keeps what is on the ship there. */
    private final class PaletteChip extends net.minecraft.client.gui.components.AbstractWidget {
        private final ShipPalettes.Palette pal;
        private final Runnable use, keep;

        PaletteChip(int x, int y, ShipPalettes.Palette pal, int slot, Runnable use, Runnable keep) {
            super(x, y, 20, 16, Component.literal(Tidepool.tr("voyage.editor.paint.palette", slot + 1)));
            this.pal = pal;
            this.use = use;
            this.keep = keep;
            setTooltip(Tooltip.create(Component.literal(Tidepool.tr(pal == null ? "voyage.editor.paint.palette.empty" : "voyage.editor.paint.palette.tip", slot + 1))));
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            int x = getX(), y = getY();
            g.fill(x, y, x + width, y + height, isHovered() ? 0xFFFFFFFF : 0xFF2A3A40);
            if (pal == null) {
                g.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0xFF0C1418);
                g.drawCenteredString(font, "+", x + width / 2, y + 4, 0xFF6A8088);
                return;
            }
            int[] c = {pal.plates() >= 0 ? pal.plates() : 0xFFFFFF, pal.trim() >= 0 ? pal.trim() : speciesPaint(), pal.glow() >= 0 ? pal.glow() : 0xFFD070};
            int h = (height - 2) / 3;
            for (int i = 0; i < 3; i++) g.fill(x + 1, y + 1 + i * h, x + width - 1, i == 2 ? y + height - 1 : y + 1 + (i + 1) * h, 0xFF000000 | c[i]);
        }

        @Override
        public boolean mouseClicked(double mx, double my, int button) {
            if (!active || !visible || !isMouseOver(mx, my)) return false;
            if (button == 1 || hasShiftDown()) keep.run();
            else if (button == 0) use.run();
            else return false;
            return true;
        }

        @Override
        protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** The dark yard: nothing but the ship is lit. */
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fillGradient(0, 0, width, height, 0xFF0C2229, 0xFF04080C);
        g.flush();
        com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX); // the ship reaches behind it
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        pendingTip = null;
        int trim = slotColour(design, 1), plates = slotColour(design, 0);
        pictures.frame(g, List.of(trim, plates));
        teach(mouseX, mouseY);
        renderBackground(g, mouseX, mouseY, partialTick);
        if (paintSlot < 0 && carried != null && !devHeld) snap = carried.module() == null ? null : padAt != null ? padAt : snapAt(mouseX, mouseY);
        if (paintSlot < 0 && step != null && !devHeld) step = stepAt(mouseX, mouseY);
        renderPreview(g, partialTick);
        g.flush();
        // The panels are over the ship, however near it comes.
        com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        if (paintSlot >= 0) {
            for (Placed p : painting) cell(g, p, GOLD);
            renderPaintScope(g);
            for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
            guide.draw(g, font, T, 8, 8, Math.min(width - 16, 190));
            light(g, mouseX, mouseY);
            return;
        }
        renderMarks(g, mouseX, mouseY);
        renderBelt(g, mouseX, mouseY);
        if (open != 0) glass(g, rightX, 0, rightW, barY);
        glass(g, 0, barY, width, BAR_H);
        renderNumbers(g, mouseX, mouseY);
        renderPower(g, mouseX, mouseY);
        if (carded()) {
            // As tall as what it said a moment ago.
            glass(g, 4, cardY(), CARD_W, Math.min(cardTall, cardH()) + 2);
            cardTall = renderCard(g, mouseX, mouseY);
        }
        if (checkOpen()) renderCheck(g, mouseX, mouseY);
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
        if (listOpen()) {
            String title = searched.isBlank() ? goal != null ? Tidepool.tr("voyage.goal.title") : group.title() : Tidepool.tr("voyage.editor.found");
            T.heading(g, font, title, rightX + 6, 6, 0);
            if (goal == null) Tidepool.right(g, font, Tidepool.fit(font, Tidepool.money(MoneyClient.balance()), rightW - font.width(title) - 24), width - 6, 6, T.muted(), false);
            int each = (rightW - 12) / GROUPS_ACROSS;
            for (Group gr : Group.values()) if (gr.picture() instanceof Entry e)
                thumb(g, e, rightX + 6 + gr.ordinal() % GROUPS_ACROSS * each + each / 2, 18 + gr.ordinal() / GROUPS_ACROSS * GROUP_H + 8, 13);
        }
        Tidepool.centred(g, font, deck < 0 ? Tidepool.tr("voyage.editor.deck.all") : Tidepool.tr("voyage.editor.deck", deck + 1), deckX + deckW / 2, (rowY - 40) / 2 + 15, deck < 0 ? T.muted() : GOLD, false);
        light(g, mouseX, mouseY);
        if (carried != null && snap == null && !devHeld && padAt == null) thumb(g, carried, mouseX, mouseY, 26);
        if (pendingTip == null && list != null && carried == null) pendingTip = list.hoverTip(mouseX, mouseY);
        if (pendingTip != null && carried == null && step == null && !orbiting && !boxing) {
            List<net.minecraft.util.FormattedCharSequence> lines = new ArrayList<>();
            for (String part : pendingTip.split("\n")) lines.addAll(font.split(Component.literal(part), 180));
            g.renderTooltip(font, lines, mouseX, mouseY);
        }
    }

    // ---- the First ship guide ---------------------------------------------------------------------------------

    /** Shows the guide what the player has done, and lays it out again when that finished a step. */
    private void teach(int mouseX, int mouseY) {
        if (!guide.on()) return;
        boolean broken = issues().stream().anyMatch(i -> i.error() && i.code() != FlightCheck.Code.DECK);
        boolean number = paintSlot < 0 && carried == null && mouseX >= 6 && mouseX < 6 + numbersW() && mouseY >= barY;
        boolean painted = paintSlot < 0 && (design.hullPaint() != from.hullPaint() || design.trimPaint() != from.trimPaint()
                || design.glowPaint() != from.glowPaint() || !design.coats().equals(from.coats()));
        if (guide.see(design.modules().size(), new FirstShip.Sight(goal != null, carried != null && carried.module() != null, false, broken, number, painted, deckState().ready(), false)))
            rebuildWidgets();
    }

    /** Lights what the guide asks the player to press next. */
    private void light(GuiGraphics g, int mouseX, int mouseY) {
        FirstShip.Step step = guide.shown();
        if (step == null) return;
        int[] at = switch (step) {
            case GOAL -> listOpen() ? around(goalButton) : orLetGo(addButton);
            case TAKE -> listOpen() ? list != null ? rowToTake() : null : orLetGo(addButton);
            case NUMBER -> new int[]{4, barY + 2, numbersW(), BAR_H - 4};
            case PAINT -> orLetGo(paintButton);
            case FIX -> fixAt(false);
            case DECK -> fixAt(true);
            case BUILD -> around(refitButton);
            default -> null;
        };
        if (step == FirstShip.Step.BREAK && paintSlot < 0) for (Placed p : design.of(ModuleKind.GEAR)) {
            cell(g, p, GOLD);
            break;
        }
        if (at == null) return;
        int a = 150 + (int) (90 * Math.sin(net.minecraft.Util.getMillis() / 220.0)), c = a << 24 | GOLD & 0xFFFFFF;
        g.renderOutline(at[0] - 1, at[1] - 1, at[2] + 2, at[3] + 2, c);
        g.renderOutline(at[0] - 2, at[1] - 2, at[2] + 4, at[3] + 4, c);
    }

    /** The best thing in the list that goes on beside what is there, in place of nothing. */
    private int[] rowToTake() {
        int i = 0;
        for (Entry e : entries()) {
            ShipGoals.Help h = e.module() == null ? null : helps.get(e.module());
            if (h != null && h.swaps().isEmpty() && usable(e)) return list.rowAt(i);
            i++;
        }
        return null;
    }

    private static int[] around(Button b) {
        return b == null ? null : new int[]{b.getX(), b.getY(), b.getWidth(), b.getHeight()};
    }

    /** A button of the line over the strip, or the one that brings that line back. */
    private int[] orLetGo(Button b) {
        return around(b != null ? b : letGoButton);
    }

    /** The button beside the first line about the ship, or about its deck. */
    private int[] fixAt(boolean deck) {
        if (!checkOpen()) return orLetGo(checkButton);
        for (Row r : rows) if (r.issue.error() && deck == (r.issue.code() == FlightCheck.Code.DECK)) return new int[]{rightX + rightW - 8 - adviceW(), r.y - 3, adviceW(), 14};
        return null;
    }

    /** The middle of a ship in its build space, in cells: what the view turns about. */
    private static float[] middle(ShipLayout l) {
        if (l.modules().isEmpty()) return new float[]{ShipLayout.MIDDLE + 0.5f, 1.5f, 3.5f};
        ShipMesh.Model m = ShipMesh.model(l);
        float[] o = m.origin();
        return new float[]{-o[0] / ShipLayout.WIDE, (float) (-o[1] / ShipLayout.HIGH + m.frame().high() * 8 / ShipLayout.HIGH), -o[2] / ShipLayout.WIDE};
    }

    /** The ship as it would be with what is carried, or offered, in its place. */
    private ShipLayout shown() {
        if (proposal != null) return proposal.ship();
        if (step != null) return Snap.moved(design, chosen, step[0], step[1], step[2]).orElse(design);
        return snap == null ? base() : with(base(), Snap.placed(base(), snap, mirror));
    }

    /** Some of a ship's modules as a ship of their own, in its colours. */
    private static ShipLayout only(ShipLayout l, java.util.function.Predicate<Placed> which, boolean tools) {
        return new ShipLayout(l.name(), l.modules().stream().filter(which).toList(), tools ? l.belt() : List.of(), l.hullPaint(), l.trimPaint(), l.glowPaint(), l.coats());
    }

    private void renderPreview(GuiGraphics g, float partialTick) {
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
        // It turns slowly by itself until you take hold of it.
        if (!turned && carried == null) yaw += partialTick * 0.35f;
        pvX0 = prevX0;
        pvX1 = prevX1;
        pvTop = 2;
        pvBottom = rowY - 2;
        if (paintSlot >= 0) {
            int pickerX = Math.max(4, width - PaintPicker.W - 6), pickerY = Math.max(4 + PAINT_STRIP, height - PaintPicker.H - 6) - PAINT_STRIP;
            pvTop = 4;
            pvBottom = height - 10;
            // Beside the picker when there is room, else above it.
            if (pickerX - 14 >= 90) { pvX0 = 8; pvX1 = pickerX - 6; }
            else { pvX0 = 8; pvX1 = width - 8; pvBottom = Math.max(pvTop + 40, pickerY - 4); }
        }
        // The ship keeps its place while something is carried; then the view eases to its middle again.
        float[] to = lookAt != null ? lookAt : middle(design);
        boolean still = carried != null || step != null || boxing;
        if (focus == null) focus = to.clone();
        else if (!still) for (int k = 0; k < 3; k++) focus[k] += (to[k] - focus[k]) * 0.2f;
        ShipMesh.Frame f = ShipMesh.model(design).frame();
        boolean none = design.modules().isEmpty();
        double hl = none ? 2.5 : f.hl(), hw = none ? 2 : f.hw(), high = none ? 2 : f.high();
        double reach = Math.hypot(hl, hw) + 0.2, rad = Math.toRadians(24);
        float scale = 1.15f * (float) Math.min((pvX1 - pvX0) / (2 * reach), (pvBottom - pvTop - 26) / (high * Math.cos(rad) + 2 * reach * Math.sin(rad)));
        if (fitted <= 0) fitted = scale;
        else if (!still) fitted += (scale - fitted) * 0.2f;

        List<ShipPreview.Layer> layers = new ArrayList<>();
        List<ShipPreview.Plate> plates = new ArrayList<>();
        floor(plates);
        ShipLayout all = shown(), sure = proposal != null || step != null ? design : base();
        Set<Placed> new_ = new HashSet<>(all.modules());
        new_.removeAll(sure.modules());
        boolean ghosts = paintSlot < 0 && !new_.isEmpty();
        java.util.function.Predicate<Placed> stays = p -> !ghosts || !new_.contains(p);
        layers.add(new ShipPreview.Layer(deck < 0 ? ghosts ? only(all, stays, true) : all : only(all, p -> stays.test(p) && onDeck(p), false), 1));
        if (deck >= 0) layers.add(new ShipPreview.Layer(only(all, p -> stays.test(p) && !onDeck(p), false), 0.16f));
        if (ghosts) layers.add(new ShipPreview.Layer(only(all, new_::contains, false), 0.6f));
        if (paintSlot < 0 && carried != null && carried.module() != null) {
            float glow = 0.42f + 0.16f * (float) Math.sin(net.minecraft.Util.getMillis() / 200.0);
            for (Snap.Face p : faces()) if (snap == null || !snap.at(p.x(), p.y(), p.z())) plates.add(face(p, (int) (glow * 255) << 24 | GOLD & 0xFFFFFF));
        }
        // It moves over for a panel, and doesn't jump.
        float mid = (pvX0 + pvX1) / 2f;
        middle = Float.isNaN(middle) || Math.abs(mid - middle) < 0.5f || devHeld ? mid : middle + (mid - middle) * 0.25f;
        float[] motion = testMotion();
        ShipPreview.gear = motion[0];
        ShipPreview.ramp = motion[1];
        ShipClient.ShipRenderer.glowLevel = motion[2];
        view = ShipPreview.build(g, layers, plates, Math.round(middle), (pvTop + pvBottom) / 2 + 4, 0, 0, width, height, yaw, pitch, fitted * zoom, focus, speciesPaint(), pilot(partialTick));
        ShipPreview.gear = ShipPreview.ramp = 0;
        ShipClient.ShipRenderer.glowLevel = 1;
    }

    /**
     * What Test plays, over and over until it is pressed again: the ramp closes, the engines light, the gear folds as if it
     * took off, then it all comes back down. The gear, the ramp (0 down, 1 up) and how bright the engines are.
     */
    private float[] testMotion() {
        if (testing <= 0) return new float[]{0, 0, 1};
        double t = (net.minecraft.Util.getMillis() - testing) / 1000.0 % 6.0;
        float ramp = (float) clamp01(t / 0.8) * (float) (1 - clamp01((t - 4.6) / 0.8));
        float lit = 0.35f + 0.65f * (float) (clamp01((t - 0.6) / 0.6) * (1 - clamp01((t - 4.2) / 0.6)));
        float gear = (float) (clamp01((t - 1.4) / 1.0) * (1 - clamp01((t - 3.4) / 1.0)));
        return new float[]{gear, ramp, lit};
    }

    private static double clamp01(double v) {
        return v < 0 ? 0 : v > 1 ? 1 : v;
    }

    /** The player's own creature in the cockpit, or null when there is none to see it in. */
    private java.util.function.Consumer<com.mojang.blaze3d.vertex.PoseStack> pilot(float partialTick) {
        var me = Minecraft.getInstance().player;
        Placed room = ShipMesh.room(design, 0).orElse(null);
        if (me == null || room == null || !onDeck(room) || room.variant().map(v -> v.kind() != ModuleKind.COCKPIT).orElse(true)) return null;
        return pose -> {
            pose.translate(room.x() + 0.5, room.y() + 0.12, room.z() + 0.5);
            float block = 16f / ShipLayout.WIDE;
            pose.scale(block, 16f / ShipLayout.HIGH, block);
            HelmClient.sitFor(me, pose, partialTick);
        };
    }

    /** The yard's floor under the build space: a faint grid that fades outward. */
    private void floor(List<ShipPreview.Plate> out) {
        ShipClass c = design.shipClass();
        float x0 = c.x0 - 3, x1 = c.x0 + c.wide + 3, z0 = c.z0 - 3, z1 = c.z0 + c.length + 3, y = -0.35f, thin = 0.02f;
        for (float x = x0; x <= x1; x++) out.add(new ShipPreview.Plate(new float[]{x - thin, y, z0, x + thin, y, z0, x + thin, y, z1, x - thin, y, z1}, line(Math.min(x - x0, x1 - x))));
        for (float z = z0; z <= z1; z++) out.add(new ShipPreview.Plate(new float[]{x0, y, z - thin, x1, y, z - thin, x1, y, z + thin, x0, y, z + thin}, line(Math.min(z - z0, z1 - z))));
    }

    private static int line(float in) {
        return (int) Math.min(80, 14 + 22 * in) << 24 | 0x3F8F9E;
    }

    /** A gold plate on the ship's side of a face that joins. */
    private static ShipPreview.Plate face(Snap.Face f, int argb) {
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
    private float[] onScreen(float x, float y, float z) {
        Vector4f v = view.transform(new Vector4f(x, y, z, 1));
        return new float[]{v.x(), v.y(), v.z()};
    }

    /** Where what is carried would go from here: the nearest place, of those close together the one in front. */
    private Placed snapAt(double mx, double my) {
        if (view == null || carried == null || carried.module() == null || !inPreview(mx, my)) return null;
        List<Placed> all = points();
        int i = nearest(all.stream().map(p -> middle(p)).toList(), mx, my);
        return i < 0 ? null : all.get(i);
    }

    /** Of spots on the screen, the nearest to the mouse, or -1 if none is near. */
    private int nearest(List<float[]> spots, double mx, double my) {
        double least = 1e9;
        for (float[] s : spots) least = Math.min(least, Math.hypot(mx - s[0], my - s[1]));
        if (least > Math.max(28, fitted * zoom * 1.3)) return -1;
        int best = -1;
        for (int i = 0; i < spots.size(); i++) {
            float[] s = spots.get(i);
            if (Math.hypot(mx - s[0], my - s[1]) <= least + 5 && (best < 0 || s[2] > spots.get(best)[2])) best = i;
        }
        return best;
    }

    /** Where the group that is carried would go from here, as whole steps; none of them is where it stands. */
    private int[] stepAt(double mx, double my) {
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
    private List<Placed> points() {
        ShipLayout base = base();
        Object key = List.of(base, carried.module(), turn, flip, deck);
        if (!key.equals(pointsFor)) {
            points = Snap.points(base, carried.module(), turn, flip).stream().filter(this::onDeck).toList();
            faces = Snap.faces(base, points);
            pointsFor = key;
        }
        return points;
    }

    private List<Snap.Face> faces() {
        points();
        return faces;
    }

    /** The module under the mouse, or null: the nearest box a line into the screen goes through. */
    private Placed moduleAt(double mx, double my) {
        if (view == null || !inPreview(mx, my)) return null;
        Matrix4f back = new Matrix4f(view).invert();
        Vector4f a = back.transform(new Vector4f((float) mx, (float) my, 2000, 1)), b = back.transform(new Vector4f((float) mx, (float) my, -2000, 1));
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

    /** Over the ship: frames round what is picked, carried or wrong, and one line of what to do next. */
    private void renderMarks(GuiGraphics g, int mouseX, int mouseY) {
        g.enableScissor(0, 0, open != 0 ? rightX : width, barY);
        if (carried != null && carried.module() != null) {
            ShipClass c = design.shipClass();
            frame(g, c.x0, 0, c.z0, c.x0 + c.wide, c.high, c.z0 + c.length, 0x409CC0E4, 6);
            if (snap != null) for (Placed p : Snap.placed(base(), snap, mirror)) cell(g, p, GOLD);
        } else if (proposal != null) {
            for (Placed p : proposal.ship().modules()) if (!design.modules().contains(p)) cell(g, p, GOLD);
            if (proposal.where() != null && proposal.module() == null) cell(g, proposal.where(), Tidepool.BAD_LIGHT);
        } else {
            for (Issue i : issues()) if (i.error() && i.where() != null && !i.where().equals(selected)) cell(g, i.where(), Tidepool.BAD_LIGHT);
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
        if (carried == null && step == null && !orbiting && !boxing && !overWidget(mouseX, mouseY)) {
            Placed hot = moduleAt(mouseX, mouseY);
            if (hot != null) pendingTip = Entry.of(hot.id()).title();
        }
        // What to do next along the top of the ship, what just happened, or else its class and size.
        boolean said = !note.isEmpty() && net.minecraft.Util.getMillis() - noteAt < 4000;
        String key = carried != null ? carried.tool() != null ? "belt" : "carry" : proposal != null ? "fix" : step != null ? "step" : chosen.size() > 1 ? "group" : null;
        ShipMesh.Frame f = ShipMesh.model(design).frame();
        String hint = said ? note : key != null ? key.equals("fix") ? proposal.says() + " " + Tidepool.tr("voyage.editor.hint.fix") : Tidepool.tr("voyage.editor.hint." + key)
                : Tidepool.tr(design.modules().isEmpty() ? "voyage.editor.class" : "voyage.editor.class_size", design.shipClass().toString(), Math.round(f.hw() * 2), Math.round(f.hl() * 2));
        guide.draw(g, font, T, 4, 30, CARD_W);
        if (!said && key == null) {
            g.drawString(font, hint, 6, rowY - 11, T.muted(), true);
            return;
        }
        if (guide.shown() != null && !said && proposal == null) return; // it says what to do
        int from = CARD_W + 8, to = prevX1 - 60, y = 5;
        for (var ln : font.split(Component.literal(hint), to - from - 6)) {
            int w = font.width(ln), x = (from + to - w) / 2;
            if (said || key != null) g.fill(x - 3, y - 1, x + w + 3, y + 9, 0xA0071C22);
            g.drawString(font, ln, x, y, said || key != null ? T.text() : T.muted(), false);
            y += 10;
        }
    }

    private void cell(GuiGraphics g, Placed p, int colour) {
        List<ShipLayout.Cell> all = p.cells();
        ShipLayout.Cell a = all.get(0), b = all.get(all.size() - 1);
        frame(g, Math.min(a.x(), b.x()), a.y(), Math.min(a.z(), b.z()), Math.max(a.x(), b.x()) + 1, b.y() + 1, Math.max(a.z(), b.z()) + 1, colour, 1);
    }

    private float[] middle(Placed p) {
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

    // ---- under the ship ---------------------------------------------------------------------------------------

    /** The slots drawn: what the ship has, and past it whatever is on the belt that no longer fits. */
    private int beltCount() {
        return Math.max(ShipStats.of(design).belt(), design.belt().size());
    }

    private int beltX() {
        return (prevX0 + prevX1 + font.width(Tidepool.tr("voyage.editor.belt")) + 6 - beltCount() * beltSize()) / 2;
    }

    private int beltSize() {
        return Math.min(BELT, (prevX1 - prevX0 - 34) / Math.max(1, beltCount()));
    }

    private int beltAt(double mx, double my) {
        int i = (int) Math.floor((mx - beltX()) / beltSize());
        return paintSlot < 0 && beltShown() && my >= beltY && my < beltY + beltSize() && i >= 0 && i < beltCount() ? i : -1;
    }

    /** The belt is there while it matters: with the tools open, one in hand, or a slot picked. */
    private boolean beltShown() {
        return beltSlot >= 0 || carried != null && carried.tool() != null || listOpen() && goal == null && (group == Group.WEAPONS || group == Group.TOOLS);
    }

    /** The tool belt: a slot for each tool this ship holds, numbered as its keys. */
    private void renderBelt(GuiGraphics g, int mouseX, int mouseY) {
        int size = beltSize(), hot = beltAt(mouseX, mouseY), room = ShipStats.of(design).belt();
        boolean opens = carried != null && carried.tool() != null;
        if (!beltShown() || beltCount() == 0 && !opens) return;
        String label = Tidepool.tr("voyage.editor.belt");
        g.drawString(font, label, beltX() - font.width(label) - 6, beltY + 5, design.belt().size() > room ? Tidepool.BAD_LIGHT : T.muted(), false);
        for (int i = 0; i < beltCount(); i++) {
            int x = beltX() + i * size;
            ShipPart p = i == fromBelt && moved ? null : design.onBelt(i);
            g.fill(x, beltY, x + size - 1, beltY + size - 1, i >= room ? 0xC0501818 : p != null ? 0xFF2C5C94 : 0xC0081C24);
            g.renderOutline(x, beltY, size - 1, size - 1, opens ? i == hot ? 0xFFFFFFFF : GOLD : i == beltSlot ? 0xFFFFFFFF : i == hot ? T.head() : 0xFF4A7AB0);
            if (p != null) thumb(g, Entry.of(p), x + size / 2, beltY + size / 2, size);
            else Tidepool.centred(g, font, String.valueOf(i + 1), x + size / 2, beltY + size / 2 - 4, 0xFF4A7AB0, false);
        }
        if (hot >= 0) {
            ShipPart p = design.onBelt(hot);
            pendingTip = Tidepool.tr("voyage.editor.belt_slot", hot + 1) + ": " + (p == null ? Tidepool.tr("voyage.editor.empty") : p.title);
        }
    }

    private int numbersW() {
        return width - BUILD_W - 10;
    }

    private static String word(ShipReasons.Number n) {
        return Tidepool.tr("voyage.editor.stat." + n.name().toLowerCase(Locale.ROOT));
    }

    private static String value(ShipReasons.Number n, int v) {
        return n == ShipReasons.Number.SHIELD ? v + "%" : String.valueOf(v);
    }

    /** The ship's numbers with a bar each, green or red where they are better or worse than those of the ship you have. */
    private void renderNumbers(GuiGraphics g, int mouseX, int mouseY) {
        ShipLayout shown = shown();
        ShipStats was = ShipStats.of(from), now = ShipStats.of(shown);
        ShipReasons.Number[] all = ShipReasons.Number.values();
        int each = numbersW() / all.length, y = barY + 3;
        for (int i = 0; i < all.length; i++) {
            ShipReasons.Number n = all[i];
            int x = 6 + i * each, a = n.of(was), b = n.of(now), better = n.better(b, a), colour = better > 0 ? Tidepool.GOOD : better < 0 ? Tidepool.BAD_LIGHT : T.text();
            boolean over = n == ShipReasons.Number.MASS && now.mass() > now.carry();
            small(g, word(n), x, y, each - 3, T.muted());
            String v = value(n, b);
            label(g, v, x, y + 7, each - 3, over ? Tidepool.BAD_LIGHT : colour);
            String by = (b > a ? "+" : "\u2212") + Math.abs(b - a);
            if (b != a && font.width(v) + font.width(by) + 5 < each) g.drawString(font, by, x + font.width(v) + 3, y + 7, colour, false);
            int w = each - 4, full = (int) Math.round(w * n.share(now)), had = (int) Math.round(w * n.share(was));
            g.fill(x, y + 17, x + w, y + 18, T.trough());
            g.fill(x, y + 17, x + full, y + 18, over ? Tidepool.BAD_LIGHT : 0xFFB8C4CE);
            if (full > had) g.fill(x + had, y + 17, x + full, y + 18, colour);
            else if (full < had) g.fill(x + full, y + 17, x + had, y + 18, 0x80000000 | colour & 0xFFFFFF);
            if (mouseX >= x && mouseX < x + each && mouseY >= barY) pendingTip = Tidepool.tr("voyage.editor.stat." + n.name().toLowerCase(Locale.ROOT) + ".tip") + "\n" + ShipReasons.why(n, shown)
                    + (a == b ? "" : "\n" + Tidepool.tr("voyage.editor.stat.change", value(n, a), v));
        }
    }

    /** A word over a number, at three quarters of its size. */
    private void small(GuiGraphics g, String text, int x, int y, int room, int colour) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        float k = Math.min(0.75f, room / (float) Math.max(1, font.width(text)));
        g.pose().scale(k, k, 1);
        g.drawString(font, text, 0, 0, colour, false);
        g.pose().popPose();
    }

    /** A word made narrower where it has less room than it needs. */
    private void label(GuiGraphics g, String text, int x, int y, int room, int colour) {
        float k = Math.min(1, room / (float) Math.max(1, font.width(text)));
        g.pose().pushPose();
        g.pose().translate(x, y + 4 * (1 - k), 0);
        g.pose().scale(k, k, 1);
        g.drawString(font, text, 0, 0, colour, false);
        g.pose().popPose();
    }

    /** Under the name, one pip for each power the reactor makes, lit for what the ship wants; over the keys, what the refit costs and gives back. */
    private void renderPower(GuiGraphics g, int mouseX, int mouseY) {
        ShipStats s = ShipStats.of(shown());
        int x0 = 6, y = 18, made = s.powerMade(), wanted = s.powerWanted();
        String power = Tidepool.tr("voyage.editor.power") + " " + Tidepool.tr("voyage.editor.power_used", wanted, made);
        g.drawString(font, power, x0, y, wanted > made ? Tidepool.BAD_LIGHT : T.muted(), true);
        int px = x0 + font.width(power) + 5, room = CARD_W - px;
        int pips = Math.max(made, wanted), step = pips == 0 ? 0 : Math.max(2, Math.min(6, room / pips));
        for (int i = 0; i < pips && i * step < room; i++)
            g.fill(px + i * step, y + 1, px + i * step + step - 1, y + 7, i >= made ? Tidepool.BAD_LIGHT : i < wanted ? GOLD : 0xFF1C4A70);
        if (mouseX >= x0 && mouseX < CARD_W && mouseY >= y && mouseY < y + 9) pendingTip = Tidepool.tr("voyage.editor.power.tip");

        // Over the ship's class and size, and only once there is something to pay.
        y = rowY - 22;
        int right = prevX1 - 30, x = 6;
        ShipCost.Change c = cost();
        var p = Minecraft.getInstance().player;
        boolean free = p != null && p.getAbilities().instabuild;
        List<String> says = new ArrayList<>();
        if (c.pay().isEmpty() && c.back().isEmpty())
            if (!current().equals(from)) g.drawString(font, Tidepool.fit(font, Tidepool.tr(!c.owed().equals(owed) ? "voyage.editor.no_back" : "voyage.editor.free"), right - x), x, y, T.muted(), true);
        for (boolean back : new boolean[]{false, true}) {
            Map<String, Integer> some = back ? c.back() : c.pay();
            if (some.isEmpty()) continue;
            String lead = Tidepool.tr(back ? "voyage.editor.back" : "voyage.editor.cost");
            says.add(lead + " " + items(some));
            if (x + font.width(lead) < right) g.drawString(font, lead, x, y, T.muted(), false);
            x += font.width(lead) + 4;
            for (var e : some.entrySet()) {
                int have = p == null ? 0 : Vehicles.count(p, e.getKey());
                String word = String.valueOf(e.getValue());
                if (x + font.width(word) + 14 > right) {
                    if (x + 6 < right) g.drawString(font, "\u2026", x, y, T.muted(), false);
                    x = right;
                    break;
                }
                g.drawString(font, word, x, y, back || free || have >= e.getValue() ? Tidepool.GOOD : Tidepool.BAD_LIGHT, false);
                x += font.width(word) + 1;
                g.pose().pushPose();
                g.pose().translate(x, y - 1, 0);
                g.pose().scale(0.625f, 0.625f, 1);
                g.renderItem(new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                        net.minecraft.resources.ResourceLocation.parse(e.getKey()))), 0, 0);
                g.pose().popPose();
                x += 13;
            }
        }
        if (!c.owed().equals(owed)) says.add(Tidepool.tr("voyage.editor.owed"));
        if (!says.isEmpty() && mouseX >= 6 && mouseX < right && mouseY >= y && mouseY < y + 10) pendingTip = String.join("\n", says);
    }

    // ---- the card and the flight check -------------------------------------------------------------------------------------

    /** The card of what is carried or picked: what it does, what it adds and what it costs. Or the yard's. */
    private int renderCard(GuiGraphics g, int mouseX, int mouseY) {
        int x = 10, w = CARD_W - 12, y = cardY() + 5, bottom = cardY() + cardH();
        Entry e = carried != null ? carried : selected != null ? Entry.of(selected.id()) : design.onBelt(beltSlot) != null ? Entry.of(design.onBelt(beltSlot)) : null;
        if (yardPanel()) {
            bottom = cardY() + cardH() - 20;
            CompoundTag t = hangarRow >= 0 ? hangar().getCompound(hangarRow) : null;
            ShipLayout l = t == null ? null : ShipLayout.decode(t.getString("Design")).orElse(null);
            if (l == null) {
                T.heading(g, font, Tidepool.tr(fresh ? "voyage.hangar.new" : "voyage.hangar.title"), x, y, w);
                lines(g, Tidepool.tr(fresh ? "voyage.hangar.new.about" : mine() ? "voyage.hangar.about" : "voyage.hangar.friend"), x, y + 12, w, bottom, T.muted());
                return cardH();
            }
            T.heading(g, font, Tidepool.fit(font, l.name(), w), x, y, w);
            ShipStats s = ShipStats.of(l);
            y = lines(g, Tidepool.tr("voyage.hangar.ship", l.shipClass().toString(), s.seats(), s.cargo()), x, y + 12, w, bottom, T.text());
            lines(g, Tidepool.tr(t.getBoolean("Crippled") ? "voyage.hangar.row_crippled" : t.getInt("Stacks") + t.getInt("Creatures") > 0 ? "voyage.hangar.row_loaded" : "voyage.hangar.row_empty"), x, y, w, bottom, T.muted());
            return cardH();
        }
        if (e == null) return 0;
        T.heading(g, font, Tidepool.fit(font, e.title(), w), x, y, w);
        y += 12;
        ModuleVariant v = e.variant();
        if (v == null) {
            ShipPart t = e.tool();
            if (t == null) y = lines(g, Tidepool.tr("voyage.editor.unknown"), x, y, w, bottom, T.muted());
            else y = lines(g, costLine(t.cost).strip(), x, lines(g, t.description, x, y, w, bottom, T.text()), w, bottom, T.muted());
            return y - cardY() + 2;
        }
        if (snap != null && lifted == null) {
            // What the ship's numbers become with it there.
            ShipStats a = ShipStats.of(design), b = ShipStats.of(shown());
            for (ShipReasons.Number n : ShipReasons.Number.values()) if (n.of(a) != n.of(b)) y = change(g, word(n), value(n, n.of(a)), value(n, n.of(b)), n.better(n.of(b), n.of(a)), n.share(a), n.share(b), x, y, w, bottom);
            if (a.powerWanted() != b.powerWanted() || a.powerMade() != b.powerMade()) {
                double most = Math.max(1, b.powerMade());
                y = change(g, Tidepool.tr("voyage.editor.power"), a.powerWanted() + "/" + a.powerMade(), b.powerWanted() + "/" + b.powerMade(), b.powerWanted() > b.powerMade() ? -1 : 1,
                        Math.min(1, a.powerWanted() / most), Math.min(1, b.powerWanted() / most), x, y, w, bottom);
            }
            return y - cardY() + 2;
        }
        List<String> adds = gives(v);
        int good = adds.size();
        adds.add(v.mass() + " " + Tidepool.tr("voyage.editor.gives.mass"));
        if (v.power() > 0) adds.add(Tidepool.tr("voyage.editor.gives.power", v.power()));
        adds.add(Tidepool.tr("voyage.editor.class", String.valueOf(v.shipClass())));
        int cx = x;
        for (int i = 0; i < adds.size(); i++) {
            int aw = font.width(adds.get(i));
            if (cx > x && cx + aw > x + w) {
                cx = x;
                y += 10;
            }
            if (y + 9 > bottom) break;
            g.drawString(font, adds.get(i), cx, y, i >= good ? i == good + 1 && v.power() > 0 ? T.dna() : T.muted() : adds.get(i).startsWith("+") ? Tidepool.GOOD : Tidepool.BAD_LIGHT, false);
            cx += aw + 7;
        }
        y = lines(g, v.description(), x, y + 11, w, bottom, T.text());
        y = lines(g, costLine(v.cost()).strip(), x, y, w, bottom, T.muted());
        if (carried == null && mouseX >= 4 && mouseX < 4 + CARD_W && mouseY >= cardY() && mouseY < y) pendingTip = v.description() + costLine(v.cost());
        return y - cardY() + 2;
    }

    /** One number before and after, and a bar of both. Returns the y under it. */
    private int change(GuiGraphics g, String name, String a, String b, int better, double sa, double sb, int x, int y, int w, int bottom) {
        if (y + 12 > bottom) return y;
        String text = a + " > " + b;
        int colour = better > 0 ? Tidepool.GOOD : better < 0 ? Tidepool.BAD_LIGHT : T.text(), p = (int) Math.round(w * sa), q = (int) Math.round(w * sb);
        g.drawString(font, name, x, y, T.text(), false);
        Tidepool.right(g, font, text, x + w, y, colour, false);
        g.fill(x, y + 9, x + w, y + 11, T.trough());
        g.fill(x, y + 9, x + Math.min(p, q), y + 11, 0xFFB8C4CE);
        g.fill(x + Math.min(p, q), y + 9, x + Math.max(p, q), y + 11, colour);
        return y + 13;
    }

    /** The flight check: what is wrong first, errors before warnings, then what is there. */
    private void renderCheck(GuiGraphics g, int mouseX, int mouseY) {
        int x = rightX + 8, w = rightW - 16, y = checkY() + 21, bottom = barY - 5;
        T.heading(g, font, Tidepool.tr("voyage.editor.check"), x, checkY() + 8, w);
        for (Row r : rows) {
            int colour = r.issue.error() ? Tidepool.BAD_LIGHT : T.head();
            g.drawString(font, r.issue.error() ? "x" : "!", x, r.y, colour, false);
            lines(g, r.issue.text(), x + 9, r.y, w - 9 - adviceW() - 3, bottom, colour);
            if (r.first > 0) lines(g, why(r.issue), x + 9, r.y + r.first, w - 9, bottom, T.muted());
            else if (r.issue == issueAt(mouseX, mouseY) && !overWidget(mouseX, mouseY)) pendingTip = why(r.issue);
            y = r.y + r.h;
        }
        if (rows.size() < issues().size()) {
            g.drawString(font, Tidepool.tr("voyage.editor.check.more", issues().size() - rows.size()), x, bottom - 9, T.muted(), false);
            return;
        }
        if (aboard.crew() > ShipStats.of(design).seats()) y = lines(g, Tidepool.tr("voyage.editor.riders"), x + 9, y, w - 9, bottom, Tidepool.BAD_LIGHT);
        ShipStats s = ShipStats.of(design);
        for (ModuleKind k : ModuleKind.values()) {
            List<Placed> all = design.of(k);
            if (all.isEmpty() || !k.needed && k != ModuleKind.GEAR || issues().stream().anyMatch(i -> i.error() && i.kind() == k)) continue;
            String line = k == ModuleKind.GEAR ? Tidepool.tr("voyage.editor.check.gear", s.carry())
                    : all.size() > 1 ? k.title + " x" + all.size()
                    : k == ModuleKind.REACTOR ? Tidepool.tr("voyage.editor.check.reactor", String.valueOf(all.get(0).variant().map(ModuleVariant::shipClass).orElse(ShipClass.A))) : k.title;
            if (y + 9 > bottom) return;
            g.drawString(font, "+", x, y, Tidepool.GOOD, false);
            g.drawString(font, Tidepool.fit(font, line, w - 9), x + 9, y, T.text(), false);
            y += 10;
        }
    }

    /** The issue whose line is under the mouse, or null. */
    private Issue issueAt(double mx, double my) {
        if (!checkOpen() || mx < rightX || mx >= rightX + rightW) return null;
        for (Row r : rows) if (my >= r.y && my < r.y + r.h) return r.issue;
        return null;
    }

    /** Wrapped text that stops at {@code bottom}; returns the y under it. */
    private int lines(GuiGraphics g, String text, int x, int y, int w, int bottom, int colour) {
        for (var ln : font.split(Component.literal(text), w)) {
            if (y + 9 > bottom) break;
            g.drawString(font, ln, x, y, colour, false);
            y += 10;
        }
        return y;
    }

    // ---- pictures ---------------------------------------------------------------------------------------------

    /** A small 3D picture of a module, a tool or a ship, centred on (cx, cy). */
    /** The lists' pictures, each drawn once in the ship's colours. */
    private final dev.primordia.neoforge.client.ui.Pictures pictures = new dev.primordia.neoforge.client.ui.Pictures();

    @Override
    public void removed() {
        super.removed();
        pictures.close();
    }

    private void thumb(GuiGraphics g, Entry e, int cx, int cy, int size) {
        Object key = e.own() != null ? List.of(e.own().kind(), e.own().row(), e.own().ship().name(), e.own().ship().modules().size()) : e.module() != null ? e.module() : e.tool() != null ? e.tool() : e.ship() != null ? e.ship() : "";
        if (!key.equals("")) pictures.draw(g, key, cx, cy, size, (to, x, y, px) -> paintThumb(to, e, x, y, px));
    }

    private void paintThumb(GuiGraphics g, Entry e, int cx, int cy, int size) {
        int trim = slotColour(design, 1), plates = slotColour(design, 0);
        if (e.tool() != null) {
            BeltClient.thumb(g, e.tool(), cx, cy, size, trim, plates);
            return;
        }
        List<ShipMesh.Face> faces = e.module() != null ? ModuleSkin.current().faces(e.module())
                : e.ship() != null ? ShipMesh.model(ShipLayout.starter(e.ship())).faces() : e.own() != null ? ShipMesh.model(e.own().ship()).faces() : List.of();
        if (!faces.isEmpty()) BeltClient.thumb(g, faces, ShipClient.ShipRenderer.modules(), ModuleSkin.current().sheet(), cx, cy, size, trim, plates);
    }

    // ---- input ------------------------------------------------------------------------------------------------

    /** Over the ship, with no panel in the way. */
    private boolean inPreview(double mx, double my) {
        return mx >= pvX0 && mx < pvX1 && my >= pvTop && my < pvBottom + 1;
    }

    private boolean overWidget(double mx, double my) {
        for (var w : children()) if (w.isMouseOver(mx, my)) return true;
        return false;
    }

    private boolean overList(double mx, double my) {
        return listOpen() && mx >= rightX && my < barY;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        padAt = null;
        if (paintSlot >= 0) {
            if (super.mouseClicked(mx, my, button)) return true;
            if (button == 0 && inPreview(mx, my) && picker != null && !picker.isMouseOver(mx, my)) {
                orbiting = true;
                // A click that doesn't drag picks what to paint.
                paintPress = true;
                pressX = mx;
                pressY = my;
            }
            return orbiting;
        }
        // Offered by the flight check: a click on the ship takes it, one anywhere else does not.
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
        Issue i = issueAt(mx, my);
        if (i != null) {
            Tidepool.click();
            fix(i);
            return true;
        }
        if (!inPreview(mx, my)) return false;
        Placed p = moduleAt(mx, my);
        beltSlot = -1;
        press(mx, my);
        long now = net.minecraft.Util.getMillis();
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
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (down && Math.hypot(mx - pressX, my - pressY) > 4) moved = true;
        if (orbiting || rightDown && moved) {
            orbit((float) dx * 1.2f, (float) dy * 0.8f);
            return true;
        }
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
                if (!chosen.contains(p)) {
                    chosen.clear();
                    selected = p;
                }
                beltSlot = -1;
                remove();
            }
            return true;
        }
        if (button == 0 && down) {
            down = false;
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
        if (super.mouseScrolled(mx, my, sx, sy)) return true;
        if (inPreview(mx, my)) {
            zoomBy(sy > 0 ? 1.12 : 1 / 1.12);
            return true;
        }
        return false;
    }

    private void zoomBy(double k) {
        zoomTarget = (float) Math.max(0.6, Math.min(3.2, zoomTarget * k));
    }

    /** Puts another of the module under the mouse, or of the one picked, in the hand, the same way round. */
    private boolean copyModule() {
        double mx = minecraft.mouseHandler.xpos() * width / minecraft.getWindow().getScreenWidth(), my = minecraft.mouseHandler.ypos() * height / minecraft.getWindow().getScreenHeight();
        Placed p = carried != null ? null : moduleAt(mx, my) instanceof Placed at ? at : selected;
        return p != null && another(p);
    }

    private boolean another(Placed p) {
        carry(Entry.of(p.id()));
        turn = p.turn();
        flip = p.flip();
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (paintSlot >= 0 && key == GLFW.GLFW_KEY_ESCAPE) {
            closePaint();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && (carried != null || proposal != null || step != null || chosen.size() > 1)) {
            letGo();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && paintSlot < 0 && (open != 0 || selected != null)) {
            // The panel and what is picked first, and only then the screen.
            return padBack();
        }
        boolean typing = getFocused() instanceof EditBox box && box.isFocused();
        if (!typing && paintSlot < 0) {
            if (hasControlDown()) {
                if (key == GLFW.GLFW_KEY_Z) {
                    if (hasShiftDown()) redo(); else undo();
                    return true;
                }
                if (key == GLFW.GLFW_KEY_Y) {
                    redo();
                    return true;
                }
                if (key == GLFW.GLFW_KEY_F) {
                    if (!listOpen()) toggle(1);
                    if (search != null) setFocused(search);
                    return true;
                }
            } else switch (key) {
                case GLFW.GLFW_KEY_R -> { turn(); return true; }
                case GLFW.GLFW_KEY_F -> { flip(); return true; }
                case GLFW.GLFW_KEY_G -> { if (!copyModule()) toggle(1); return true; }
                case GLFW.GLFW_KEY_C -> { toggle(2); return true; }
                case GLFW.GLFW_KEY_J -> { openPaint(0); return true; }
                case GLFW.GLFW_KEY_TAB -> { if (canWalk()) walk(); return true; }
                case GLFW.GLFW_KEY_V -> { view(Angle.values()[(angle.ordinal() + 1) % Angle.values().length]); return true; }
                case GLFW.GLFW_KEY_M -> { toggleMirror(); return true; }
                case GLFW.GLFW_KEY_PAGE_UP -> { deck(1); return true; }
                case GLFW.GLFW_KEY_PAGE_DOWN -> { deck(-1); return true; }
                case GLFW.GLFW_KEY_DELETE, GLFW.GLFW_KEY_BACKSPACE -> { remove(); return true; }
                default -> {}
            }
        }
        return super.keyPressed(key, scan, mods);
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

    /** A press: puts down what is carried, or takes what the flight check offers. */
    public void padPlace() {
        if (proposal != null) accept();
        else if (padAt == null) padMove(0, 0);
        else place(padAt);
    }

    public void padLetGo() {
        letGo();
    }

    /** One step back: the open panel, or what is picked. Returns whether there was one. */
    public boolean padBack() {
        if (paintSlot >= 0 || open == 0 && selected == null) return false;
        open = 0;
        unpick();
        return true;
    }

    public void padOrbit(float dx, float dy) {
        orbit(dx, dy);
    }

    public void padZoom(double by) {
        zoomBy(by);
    }

    public void padGroup(int by) {
        if (paintSlot < 0) {
            // The first press only shows the list.
            int on = listOpen() ? by : 0;
            open = 1;
            open(Group.values()[Math.floorMod(group.ordinal() + on, Group.values().length)]);
        }
        if (list != null) setFocused(list);
    }

    public void padDeck(int by) {
        if (paintSlot < 0) deck(by);
    }

    public void padUndo(boolean again) {
        if (paintSlot >= 0) return;
        if (again) redo();
        else undo();
    }

    /** With the list in focus the stick goes from row to row. Returns whether it did. */
    public boolean padRow(int by) {
        return list != null && getFocused() == list && list.step(by);
    }

    /** With the list in focus the stick, pushed sideways, goes along the row's line. Returns whether it did. */
    public boolean padMark(int by) {
        return list != null && getFocused() == list && list.turn(by);
    }

    /** Takes up the row the list is on. Returns whether there was one. */
    public boolean padPick() {
        if (list == null || getFocused() != list || !list.choose()) return false;
        down = false;
        padMove(0, 0);
        return true;
    }
}
