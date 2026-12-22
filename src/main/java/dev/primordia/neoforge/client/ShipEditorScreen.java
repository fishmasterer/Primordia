package dev.primordia.neoforge.client;

import dev.primordia.core.genome.PaintColours;
import dev.primordia.core.voyage.BeltRules;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipDesign;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ShipRules;
import dev.primordia.core.voyage.ship.FlightCheck;
import dev.primordia.core.voyage.ship.FlightCheck.Issue;
import dev.primordia.core.voyage.ship.ModuleKind;
import dev.primordia.core.voyage.ship.ModuleSkin;
import dev.primordia.core.voyage.ship.ModuleVariant;
import dev.primordia.core.voyage.ship.Modules;
import dev.primordia.core.voyage.ship.ShipClass;
import dev.primordia.core.voyage.ship.ShipCost;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;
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
 * The Shipyard: a ship built from modules, on blueprint paper. Left: the modules in ten groups. Centre: the ship in 3D (drag
 * to turn, scroll to zoom), its tool belt, its numbers and its power. Right: the name, what is picked, and the flight check.
 *
 * <p>Press a module in the list to carry it. Gold points show where it can go, and it goes on the nearest one: let go there,
 * or click once to pick it up and again to place it, which is how a controller's pointer does it. A module on the ship is
 * moved the same way. R turns what is carried or picked and F flips it, and with the mirror on both sides are built at once.
 *
 * <p>The flight check runs on every change, and Fix it turns the ship to the first thing wrong. Everything edits a local
 * layout; Build sends it to the server, which checks it all again, takes what is new and gives back what came off.
 */
public class ShipEditorScreen extends Screen {
    private static final Theme T = Theme.DRAFT;
    private static final int[] PALETTE = {
            0xF2F4F6, 0xC8CED6, 0x8A929E, 0x3A4048, 0x1E2228, 0xE8D9A8, 0xD8A23A, 0xC8553A,
            0x9A2E2A, 0x7A3E8A, 0x3A5AA8, 0x2E8CA0, 0x3E9A6A, 0x8AB84A, 0xE87A9A, 0x5A3A26};
    private static final int GOLD = 0xFFFFD65A, WATER = 0xFF24606E, WATER_DEEP = 0xFF12363F;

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

    // The view: angles, zoom, the point of the build space it looks at, and the last transform to the screen.
    private float yaw = 215, pitch = 24, zoom = 1, zoomTarget = 1, fitted;
    private float[] focus, lookAt;
    private boolean turned, orbiting, rightDown;
    private Matrix4f view;
    private int pvX0, pvX1, pvTop, pvBottom;
    /** Set by Fix it: the angles to swing to. */
    private float[] swing;

    private ShipLayout checked;
    private List<Issue> issues = List.of();

    // Paint: which colour the picker is on (0 plates, 1 trim), or -1 when it is closed.
    private int paintSlot = -1;
    private ShipLayout paintOpenedWith;
    private static List<Integer> recentColours = List.of();
    private PaintPicker picker;
    private EditBox hexBox;

    // Layout, set in init().
    private int leftW, rightX, rightW, prevX0, prevX1, prevY0, prevY1, beltY, numbersY, checkY;
    private ShipModuleList list;
    private final double[] listScroll = {0};
    private Button refitButton;
    private final List<Button> toolbar = new ArrayList<>();
    private String pendingTip;

    public ShipEditorScreen(VoyagePayloads.ShipEditor msg) {
        super(Component.literal(Tidepool.tr("voyage.editor.title")));
        this.msg = msg;
        this.yard = msg.yard();
        this.found = new HashSet<>(msg.found());
        if (yard.getBoolean("None")) startNew();
        else startOut();
        ShipLayout.decode(yard.getString("Plan")).filter(l -> !yard.getString("Plan").isEmpty()).ifPresent(l -> {
            design = l;
            nameValue = l.name();
        });
        if (yard.getBoolean("Wrecked") || !yard.getList("Hangar", Tag.TAG_COMPOUND).isEmpty()) group = Group.SHIPS;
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

    /** What Build takes and gives back. A wreck is made again as it was, for half. */
    private ShipCost.Change cost() {
        if (yard.getBoolean("Wrecked") && !fresh) return new ShipCost.Change(ShipCost.rebuild(from), Map.of(), owed);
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
        drop();
        if (carry != null) {
            carried = Entry.of(carry);
            snap = Snap.at(l, carry, x, y, z, 0, false).orElse(null);
        }
        devHeld = carry != null;
        rebuildWidgets();
    }

    /** Development screenshots: a press on Fix it, or the paint picker opened on a slot (or closed). */
    public void devPress(boolean fix, int paint) {
        if (fix) fix(issues().get(0));
        if (paint >= 0) {
            paintOpenedWith = design;
            design = design.withPaint(0x2E3440, 0xD8A23A);
        }
        paintSlot = paint;
        rebuildWidgets();
    }

    /** Holds what {@link #devShow} carries in place, with no mouse to follow. */
    private boolean devHeld;

    // ---- layout -----------------------------------------------------------------------------------------------

    private static final int TAB_H = 14, BELT = 18, NUMBER_W = 33;

    private int groupRows() {
        return (Group.values().length + 1) / 2;
    }

    /** How many numbers go on one line under the ship. */
    private int numbersAcross() {
        return (prevX1 - prevX0) / NUMBER_W >= NUMBERS.length ? NUMBERS.length : (NUMBERS.length + 1) / 2;
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        leftW = Math.min(150, width / 4 + 8);
        rightW = Math.min(170, width / 3 - 12);
        rightX = width - rightW - 8;
        prevX0 = leftW + 24;
        prevX1 = rightX - 16;
        prevY0 = 20;
        prevY1 = height - 8;
        int numbers = numbersAcross() == NUMBERS.length ? 21 : 42;
        numbersY = prevY1 - 22 - numbers;
        beltY = numbersY - BELT - 3;
        checkY = Math.max(98, Math.min(height - 150, height / 2 - 14));
        toolbar.clear();
        list = null;
        picker = null;
        hexBox = null;
        if (paintSlot >= 0) {
            buildPaintPicker();
            buildModeTabs();
            return;
        }
        buildList();
        buildInspector();
        buildToolbar();
    }

    private List<Entry> entries() {
        List<Entry> out = new ArrayList<>();
        if (group == Group.SHIPS) {
            if (mine() && !yard.getBoolean("None")) {
                out.add(Entry.of(new Own(Own.Kind.OUT, ShipLayout.decode(msg.design()).orElse(from), -1, Tidepool.tr(yard.getBoolean("Wrecked") ? "voyage.hangar.wreck" : "voyage.hangar.on_pad"))));
                for (int i = 0; i < hangar().size(); i++) {
                    CompoundTag t = hangar().getCompound(i);
                    String about = t.getBoolean("Wrecked") ? Tidepool.tr("voyage.hangar.wreck") : t.getInt("Stacks") + t.getInt("Creatures") > 0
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
        for (String id : Modules.ids()) if (Modules.get(id).map(v -> group.kinds.contains(v.kind()) && shown(id, v)).orElse(false)) out.add(Entry.of(id));
        if (group == Group.WEAPONS || group == Group.TOOLS)
            for (ShipPart t : ShipPart.of(ShipPart.Slot.BELT))
                if (t != ShipPart.WARD_SHIELD && BeltRules.tool(t).weapon() == (group == Group.WEAPONS)) out.add(Entry.of(t));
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
        if (e.variant() != null) return FlightCheck.available(e.variant(), found) || from.count(e.module()) > 0 ? "" : e.variant().unlock();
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

    private void buildList() {
        int half = (leftW - 2) / 2, y0 = 20;
        for (Group gr : Group.values()) {
            int i = gr.ordinal();
            var b = tb(Tidepool.fit(font, gr.title(), half - 6), btn -> open(gr)).bounds(8 + (i % 2) * (half + 2), y0 + i / 2 * TAB_H, half, TAB_H - 1);
            if (gr == group) b.primary();
            addRenderableWidget(b.build());
        }
        int top = y0 + groupRows() * TAB_H + 4;
        list = new ShipModuleList(8, top, leftW, height - 28 - top, T, entries(), listScroll, new ShipModuleList.Host() {
            @Override public void press(Entry e, double mx, double my) { pick(e, mx, my); }
            @Override public boolean usable(Entry e) { return ShipEditorScreen.this.usable(e); }
            @Override public int aboard(Entry e) {
                return e.module() != null ? design.count(e.module()) : e.tool() != null && design.belt().contains(e.tool()) ? 1 : 0;
            }
            @Override public String line(Entry e) { return lineFor(e); }
            @Override public String tip(Entry e) { return tipFor(e); }
            @Override public void thumb(GuiGraphics g, Entry e, int cx, int cy, int size) { ShipEditorScreen.this.thumb(g, e, cx, cy, size); }
        });
        addRenderableWidget(list);
        addRenderableWidget(tb(Tidepool.tr("voyage.editor.copy"), b -> {
            Minecraft.getInstance().keyboardHandler.setClipboard(current().encode());
            say(Tidepool.tr("voyage.editor.copied"));
        }).bounds(8, height - 22, half, 14).tooltip(tip("voyage.editor.copy.tip")).build());
        addRenderableWidget(tb(Tidepool.tr("voyage.editor.paste"), b -> paste()).bounds(10 + half, height - 22, half, 14)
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

    private void open(Group gr) {
        if (gr != group) listScroll[0] = 0;
        group = gr;
        rebuildWidgets();
    }

    private String lineFor(Entry e) {
        if (e.variant() != null) return Tidepool.tr("voyage.editor.class", String.valueOf(e.variant().shipClass()));
        if (e.tool() != null) return Tidepool.tr("voyage.editor.on_belt");
        if (e.own() != null) return e.own().about();
        return e.ship() == null ? Tidepool.tr("voyage.editor.empty_ship.line")
                : Tidepool.tr("voyage.editor.ship_line", e.ship().seats, e.ship().cargo);
    }

    private String tipFor(Entry e) {
        String u = unlock(e), about;
        if (e.variant() != null) about = e.variant().description() + costLine(e.variant().cost());
        else if (e.tool() != null) about = e.tool().description + costLine(e.tool().cost);
        else if (e.own() != null) about = Tidepool.tr(usable(e) ? "voyage.hangar.tip." + e.own().kind().name().toLowerCase(Locale.ROOT) : "voyage.hangar.tip.full");
        else if (e.ship() != null) about = e.ship().description + "\n" + Tidepool.tr("voyage.editor.ship.tip");
        else about = Tidepool.tr("voyage.editor.empty_ship.tip");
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

    /** The right column's widgets: the ship's name, Fix it beside the flight check, and Refit, Board and Cancel. */
    private void buildInspector() {
        int x = rightX, w = rightW, third = (w - 8) / 3, half = (w - 4) / 2;
        EditBox name = new EditBox(font, x, 6, w, 14, Component.literal(Tidepool.tr("voyage.editor.name")));
        name.setMaxLength(ShipDesign.MAX_NAME);
        name.setValue(nameValue);
        name.setResponder(v -> {
            nameValue = v;
            if (refitButton != null) refitButton.active = canRefit();
        });
        addRenderableWidget(name);
        if (!issues().isEmpty()) {
            int fw = font.width(Tidepool.tr("voyage.editor.fix")) + 10;
            addRenderableWidget(tb(Tidepool.tr("voyage.editor.fix"), b -> {
                if (!issues().isEmpty()) fix(issues().get(0));
            }).bounds(x + w - fw, checkY - 3, fw, 13).tooltip(tip("voyage.editor.fix.tip")).build());
        }
        if (yardPanel()) {
            boolean row = hangarRow >= 0;
            var a = row ? tb(Tidepool.tr("voyage.hangar.take_out"), b -> act("swap", hangar().getCompound(hangarRow).getString("Design"), hangarRow)).primary()
                    : tb(Tidepool.tr("voyage.hangar.write_plan"), b -> writePlan()).tooltip(tip("voyage.hangar.write_plan.tip"));
            var c = row ? tb(Tidepool.tr(scrapping ? "voyage.hangar.scrap_sure" : "voyage.hangar.scrap"), b -> scrap()).tooltip(tip("voyage.hangar.scrap.tip"))
                    : tb(Tidepool.tr("voyage.crew.title"), b -> minecraft.setScreen(new ShipCrewScreen(this, new VoyagePayloads.ShipEditor(msg.pos(), msg.design(), msg.found(), msg.fuel(), msg.aboard(), yard))))
                    .tooltip(tip("voyage.crew.tip"));
            addRenderableWidget(a.bounds(x, checkY - 20, half, 15).build());
            Button second = c.bounds(x + half + 4, checkY - 20, half, 15).build();
            second.active = row || mine() && !yard.getBoolean("None");
            addRenderableWidget(second);
        }
        refitButton = tb(Tidepool.tr(fresh ? "voyage.editor.build_new" : yard.getBoolean("Wrecked") ? "voyage.editor.rebuild" : "voyage.editor.refit"), b -> refit()).bounds(x, height - 26, third, 18).primary().tooltip(tip("voyage.editor.refit.tip")).build();
        refitButton.active = canRefit();
        addRenderableWidget(refitButton);
        Button board = tb(Tidepool.tr("voyage.editor.board"), b -> {
            PacketDistributor.sendToServer(new VoyagePayloads.Board(msg.pos()));
            onClose();
        }).bounds(x + third + 4, height - 26, third, 18).tooltip(tip("voyage.editor.board.tip")).build();
        board.active = mine() && !yard.getBoolean("None") && !yard.getBoolean("Wrecked");
        addRenderableWidget(board);
        addRenderableWidget(tb(Tidepool.tr("voyage.editor.cancel"), b -> onClose()).bounds(x + w - third, height - 26, third, 18).build());
    }

    /** Whether the right column has the hangar's buttons: the list of ships is open and nothing is picked on the ship. */
    private boolean yardPanel() {
        return group == Group.SHIPS && carried == null && selected == null && design.onBelt(beltSlot) == null;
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

    /** Build and Paint, as tabs along the top-left of the preview. */
    private int buildModeTabs() {
        int x = paintSlot >= 0 ? 8 : prevX0 + 2, y = paintSlot >= 0 ? 8 : prevY0 + 2;
        String[] keys = {"voyage.editor.mode.build", "voyage.editor.mode.paint"};
        for (int i = 0; i < 2; i++) {
            final boolean paint = i == 1;
            int w = font.width(Tidepool.tr(keys[i])) + 10;
            var b = tb(Tidepool.tr(keys[i]), btn -> {
                if (paint && paintSlot < 0) openPaint(0);
                else if (!paint && paintSlot >= 0) closePaint();
            }).bounds(x, y, w, 14).tooltip(tip(keys[i] + ".tip"));
            if (paint == (paintSlot >= 0)) b.primary();
            Button built = b.build();
            addRenderableWidget(built);
            if (paintSlot < 0) toolbar.add(built);
            x += w + 2;
        }
        return x;
    }

    /** Undo and Redo at the preview's top right, and along its bottom what can be done to the module carried or picked. */
    private void buildToolbar() {
        buildModeTabs();
        int y = prevY0 + 2, x = prevX1 - 2;
        Button redoButton = tool("redo", b -> redo(), !redo.isEmpty(), false);
        redoButton.setPosition(x -= redoButton.getWidth(), y);
        Button undoButton = tool("undo", b -> undo(), !undo.isEmpty(), false);
        undoButton.setPosition(x - 2 - undoButton.getWidth(), y);
        boolean any = selected != null || carried != null && carried.module() != null, taken = selected != null || beltSlot >= 0 && design.onBelt(beltSlot) != null;
        List<Button> row = List.of(tool("mirror", b -> toggleMirror(), true, mirror), tool("turn", b -> turn(), any, false),
                tool("flip", b -> flip(), any, false), tool("remove", b -> remove(), taken, false));
        int w = row.stream().mapToInt(Button::getWidth).sum() + 2 * (row.size() - 1);
        x = (prevX0 + prevX1 - w) / 2;
        for (Button b : row) {
            b.setPosition(x, beltY - 17);
            x += b.getWidth() + 2;
        }
    }

    private Button tool(String key, Button.OnPress press, boolean active, boolean on) {
        String text = Tidepool.tr("voyage.editor." + key);
        var b = tb(text, press).bounds(0, 0, font.width(text) + 8, 14).tooltip(tip("voyage.editor." + key + ".tip"));
        if (on) b.primary();
        Button built = b.build();
        built.active = active;
        addRenderableWidget(built);
        toolbar.add(built);
        return built;
    }

    private void say(String s) {
        note = s;
        noteAt = net.minecraft.Util.getMillis();
    }

    // ---- editing ----------------------------------------------------------------------------------------------

    private ShipLayout current() {
        return design.withName(nameValue);
    }

    /** What is wrong with the ship as it is now, worked out again only when it changes. */
    private List<Issue> issues() {
        if (checked != design) {
            issues = FlightCheck.of(design, found, from, aboard);
            checked = design;
        }
        return issues;
    }

    /** Every change goes through here, so each is one undo step. */
    private void change(ShipLayout next) {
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
            change(new ShipLayout(nameValue, s.modules(), design.belt(), design.hullPaint(), design.trimPaint()));
            return;
        }
        carried = e;
        turn = 0;
        flip = false;
        selected = null;
        beltSlot = -1;
        press(mx, my);
        Tidepool.click();
        rebuildWidgets();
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
        pressed = null;
        down = false;
        devHeld = false;
    }

    /** The module on the other side of {@code p}, when the mirror is on and there is one just like it. */
    private Placed twin(Placed p) {
        if (!mirror || p.x() == ShipLayout.MIDDLE) return null;
        return design.at(2 * ShipLayout.MIDDLE - p.x(), p.y(), p.z()).filter(q -> q.id().equals(p.id())).orElse(null);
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

    private static ShipLayout with(ShipLayout l, List<Placed> all) {
        for (Placed p : all) l = l.place(p);
        return l;
    }

    /** Puts down what is carried here. Returns whether that did something. */
    private boolean put(double mx, double my) {
        if (carried.tool() != null) return putTool(mx, my);
        Placed at = devHeld ? snap : snapAt(mx, my);
        if (at == null) return false;
        ShipLayout next = with(base(), Snap.placed(base(), at, mirror));
        boolean more = hasShiftDown() && lifted == null;
        Entry again = carried;
        drop();
        if (more) carried = again;
        else selected = at;
        play(net.minecraft.sounds.SoundEvents.ANVIL_PLACE, 1.6f, 0.25f);
        change(next);
        return true;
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
        Placed p = lifted != null ? lifted : selected;
        int slot = fromBelt >= 0 ? fromBelt : beltSlot;
        // The Ward shield is a module as well as a tool: it leaves the belt when the module comes off.
        if (p == null && design.onBelt(slot) == ShipPart.WARD_SHIELD) p = design.of(ModuleKind.SHIELD).get(0);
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
        ShipLayout l = without(p).place(next);
        if (pair) l = l.place(next.mirrored());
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
        selected = i.where();
        beltSlot = -1;
        Placed p = i.where();
        lookAt = new float[]{p.x() + 0.5f, p.y() + 0.5f, p.z() + 0.5f};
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
        rebuildWidgets();
    }

    private static void play(net.minecraft.sounds.SoundEvent sound, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    /** What it costs doesn't matter here: the dry dock takes it from the chests by the pad, and waits for what is missing. */
    private boolean canRefit() {
        if (yard.getBoolean("Wrecked") && !fresh) return mine();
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
        PacketDistributor.sendToServer(new VoyagePayloads.Refit(msg.pos(), yard.getUUID("Owner"), current().encode(), fresh));
        onClose();
    }

    // ---- paint ------------------------------------------------------------------------------------------------

    private int speciesPaint() {
        return ShipClient.speciesPaint(Minecraft.getInstance().player);
    }

    /** The colour a paint slot shows: the design's own, or what it comes with. */
    private int slotColour(ShipLayout d, int slot) {
        int own = slot == 0 ? d.hullPaint() : d.trimPaint();
        return own >= 0 ? own : slot == 0 ? 0xFFFFFF : speciesPaint();
    }

    private void openPaint(int slot) {
        if (paintSlot < 0) paintOpenedWith = design;
        else rememberColour();
        paintSlot = slot;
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
        rebuildWidgets();
    }

    private void rememberColour() {
        if (paintSlot < 0 || paintOpenedWith == null) return;
        int now = slotColour(design, paintSlot);
        if (now != slotColour(paintOpenedWith, paintSlot)) recentColours = PaintColours.remember(recentColours, now);
    }

    private void setColour(int rgb) {
        design = paintSlot == 0 ? design.withPaint(rgb, design.trimPaint()) : design.withPaint(design.hullPaint(), rgb);
        String hex = String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF);
        if (hexBox != null && !hexBox.getValue().equalsIgnoreCase(hex)) hexBox.setValue(hex);
    }

    /** The creature editor's picker card, low on the right so the ship stays in view. */
    private void buildPaintPicker() {
        int x = Math.max(4, width - PaintPicker.W - 6), y = Math.max(4, height - PaintPicker.H - 6);
        int colour = slotColour(design, paintSlot);
        picker = new PaintPicker(x, y, T, PALETTE, () -> recentColours, colour, this::setColour);
        addRenderableWidget(picker);
        String[] keys = {"voyage.editor.paint.plates", "voyage.editor.paint.trim"};
        for (int i = 0; i < 2; i++) {
            final int slot = i;
            var b = tb(Tidepool.tr(keys[i]), btn -> { if (slot != paintSlot) openPaint(slot); }).bounds(x + 8 + i * 54, y + 6, 50, 14);
            if (i == paintSlot) b.primary();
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
        addRenderableWidget(tb(Tidepool.tr("voyage.editor.paint.stock"), b -> {
            design = paintSlot == 0 ? design.withPaint(ShipLayout.STOCK, design.trimPaint()) : design.withPaint(design.hullPaint(), ShipLayout.STOCK);
            rebuildWidgets();
        }).bounds(x + 8, by, 102, 16).tooltip(Tooltip.create(Component.literal(Tidepool.tr("voyage.editor.paint.stock.tip")))).build());
        Button revert = tb(Tidepool.tr("voyage.editor.paint.revert"), b -> {
            design = paintOpenedWith;
            rebuildWidgets();
        }).bounds(x + 118, by, 50, 16).build();
        revert.active = paintOpenedWith != null && !paintOpenedWith.equals(design);
        addRenderableWidget(revert);
        addRenderableWidget(tb(Tidepool.tr("voyage.editor.paint.done"), b -> closePaint()).bounds(x + 174, by, 50, 16).primary().build());
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** Three sheets of blueprint side by side, and the ship on dark water in the middle one. */
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
        if (paintSlot >= 0) {
            // Painting: one sheet, the ship on the left of it and the picker card on the right.
            T.panel(g, -4, -4, width + 8, height + 8);
            return;
        }
        T.panel(g, 0, 0, leftW + 16, height);
        T.panel(g, leftW + 17, 0, rightX - 9 - (leftW + 17), height);
        T.panel(g, rightX - 8, 0, width - rightX + 8, height);
        g.fillGradient(prevX0 - 2, prevY0, prevX1 + 2, prevY1 - 20, WATER, WATER_DEEP);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        pendingTip = null;
        if (paintSlot >= 0) {
            renderBackground(g, mouseX, mouseY, partialTick);
            renderPreview(g, partialTick);
            g.pose().pushPose();
            g.pose().translate(0, 0, 500);
            for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
            g.pose().popPose();
            return;
        }
        if (carried != null && !devHeld) snap = carried.module() != null ? snapAt(mouseX, mouseY) : null;
        super.render(g, mouseX, mouseY, partialTick);
        String modules = Tidepool.tr("voyage.editor.modules");
        T.heading(g, font, modules, 8, 8, 0);
        Tidepool.right(g, font, Tidepool.fit(font, Tidepool.money(MoneyClient.balance()), leftW - font.width(modules) - 8), 8 + leftW, 8, T.muted(), false);
        T.titlePlate(g, font, Tidepool.fit(font, current().name(), prevX1 - prevX0 - 40), (prevX0 + prevX1) / 2, 6);
        renderPreview(g, partialTick);
        g.pose().pushPose();
        g.pose().translate(0, 0, 420);
        renderMarks(g, mouseX, mouseY);
        renderBelt(g, mouseX, mouseY);
        renderNumbers(g, mouseX, mouseY);
        renderClass(g);
        renderPower(g, mouseX, mouseY);
        renderInspector(g, mouseX, mouseY);
        renderCheck(g, mouseX, mouseY);
        for (Button b : toolbar) b.render(g, mouseX, mouseY, partialTick);
        if (carried != null && snap == null && !devHeld) thumb(g, carried, mouseX, mouseY, 26);
        if (pendingTip == null && list != null && carried == null) pendingTip = list.hoverTip(mouseX, mouseY);
        if (pendingTip != null && carried == null && !orbiting) {
            List<net.minecraft.util.FormattedCharSequence> lines = new ArrayList<>();
            for (String part : pendingTip.split("\n")) lines.addAll(font.split(Component.literal(part), 180));
            g.renderTooltip(font, lines, mouseX, mouseY);
        }
        g.pose().popPose();
    }

    /** The middle of a ship in its build space, in cells: what the view turns about. */
    private static float[] middle(ShipLayout l) {
        if (l.modules().isEmpty()) return new float[]{ShipLayout.MIDDLE + 0.5f, 1.5f, 3.5f};
        ShipMesh.Model m = ShipMesh.model(l);
        float[] o = m.origin();
        return new float[]{-o[0] / ShipLayout.PIXELS, (float) (-o[1] / ShipLayout.PIXELS + m.frame().high() * 8 / ShipLayout.PIXELS), -o[2] / ShipLayout.PIXELS};
    }

    private void renderPreview(GuiGraphics g, float partialTick) {
        zoom += (zoomTarget - zoom) * 0.3f;
        if (swing != null) {
            float by = net.minecraft.util.Mth.wrapDegrees(swing[0] - yaw);
            yaw += by * 0.25f;
            pitch += (swing[1] - pitch) * 0.25f;
            if (Math.abs(by) < 0.5f && Math.abs(swing[1] - pitch) < 0.5f) swing = null;
        }
        // It turns slowly by itself until you take hold of it.
        if (!turned && carried == null) yaw += partialTick * 0.35f;
        pvX0 = prevX0;
        pvX1 = prevX1;
        pvTop = prevY0 + 18;
        pvBottom = beltY - 18;
        if (paintSlot >= 0) {
            int pickerX = Math.max(4, width - PaintPicker.W - 6), pickerY = Math.max(4, height - PaintPicker.H - 6);
            pvBottom = height - 10;
            // Beside the picker when there is room, else above it.
            if (pickerX - 14 >= 90) { pvX0 = 8; pvX1 = pickerX - 6; }
            else { pvX0 = 8; pvX1 = width - 8; pvBottom = Math.max(pvTop + 40, pickerY - 4); }
        }
        // The ship keeps its place while something is carried; then the view eases to its middle again.
        ShipLayout shown = snap == null ? base() : with(base(), Snap.placed(base(), snap, mirror));
        float[] to = lookAt != null ? lookAt : middle(design);
        if (focus == null) focus = to.clone();
        else if (carried == null) for (int k = 0; k < 3; k++) focus[k] += (to[k] - focus[k]) * 0.2f;
        ShipMesh.Frame f = ShipMesh.model(design).frame();
        double hl = design.modules().isEmpty() ? 2.5 : f.hl(), hw = design.modules().isEmpty() ? 2 : f.hw(), high = design.modules().isEmpty() ? 2 : f.high();
        double reach = Math.hypot(hl, hw) + 0.2, rad = Math.toRadians(24);
        float scale = 1.2f * (float) Math.min((pvX1 - pvX0) / (2 * reach), (pvBottom - pvTop) / (high * Math.cos(rad) + 2 * reach * Math.sin(rad)));
        if (fitted <= 0) fitted = scale;
        else if (carried == null) fitted += (scale - fitted) * 0.2f;
        view = ShipPreview.build(g, shown, pvX0, pvTop, pvX1, pvBottom, yaw, pitch, fitted * zoom, focus, speciesPaint());
    }

    /** A point of the build space on the screen: x, y, and how near it is. */
    private float[] onScreen(float x, float y, float z) {
        Vector4f v = view.transform(new Vector4f(x, y, z, 1));
        return new float[]{v.x(), v.y(), v.z()};
    }

    /** Where what is carried would go from here: the nearest gold point, of those close together the one in front. */
    private Placed snapAt(double mx, double my) {
        if (view == null || carried == null || carried.module() == null || !inPreview(mx, my)) return null;
        List<Placed> all = points();
        double[] d = new double[all.size()];
        float[] z = new float[all.size()];
        double least = 1e9;
        for (int i = 0; i < d.length; i++) {
            Placed p = all.get(i);
            float[] s = onScreen(p.x() + 0.5f, p.y() + 0.5f, p.z() + 0.5f);
            d[i] = Math.hypot(mx - s[0], my - s[1]);
            z[i] = s[2];
            least = Math.min(least, d[i]);
        }
        if (least > Math.max(28, fitted * zoom * 1.3)) return null;
        Placed best = null;
        float near = -1e9f;
        for (int i = 0; i < d.length; i++) if (d[i] <= least + 5 && z[i] > near) {
            near = z[i];
            best = all.get(i);
        }
        return best;
    }

    /** Every cell the carried module could go in. */
    private List<Placed> points() {
        ShipLayout base = base();
        Object key = List.of(base, carried.module(), turn, flip);
        if (!key.equals(pointsFor)) {
            points = Snap.points(base, carried.module(), turn, flip);
            pointsFor = key;
        }
        return points;
    }

    /** The module under the mouse, or null: the nearest box a line into the screen goes through. */
    private Placed moduleAt(double mx, double my) {
        if (view == null || !inPreview(mx, my)) return null;
        Matrix4f back = new Matrix4f(view).invert();
        Vector4f a = back.transform(new Vector4f((float) mx, (float) my, 2000, 1)), b = back.transform(new Vector4f((float) mx, (float) my, -2000, 1));
        float[] from = {a.x(), a.y(), a.z()}, way = {b.x() - a.x(), b.y() - a.y(), b.z() - a.z()};
        Placed best = null;
        float first = 2;
        for (Placed p : design.modules()) for (float[] box : ShipMesh.cells(p)) {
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

    /** The ship's class, and the ground it covers: what a pad has to have room for. */
    private void renderClass(GuiGraphics g) {
        if (carried != null || net.minecraft.Util.getMillis() - noteAt < 3500 && !note.isEmpty()) return; // the hint and the note go there
        ShipMesh.Frame f = ShipMesh.model(design).frame();
        g.drawString(font, Tidepool.fit(font, Tidepool.tr(design.modules().isEmpty() ? "voyage.editor.class" : "voyage.editor.class_size", design.shipClass().toString(),
                Math.round(f.hw() * 2), Math.round(f.hl() * 2)), pvX1 - pvX0 - 4), pvX0 + 2, pvTop + 1, T.muted(), false);
    }

    /** Over the ship: the build space and the gold points while something is carried, and a frame round what is picked or wrong. */
    private void renderMarks(GuiGraphics g, int mouseX, int mouseY) {
        g.enableScissor(pvX0, pvTop, pvX1, pvBottom);
        if (carried != null && carried.module() != null) {
            ShipClass c = design.shipClass();
            frame(g, c.x0, 0, c.z0, c.x0 + c.wide, c.high, c.z0 + c.length, 0x509CC0E4, 6);
            double pulse = 0.5 + 0.5 * Math.sin(net.minecraft.Util.getMillis() / 160.0);
            for (Placed p : points()) {
                if (snap != null && p.at(snap.x(), snap.y(), snap.z())) continue;
                float[] s = onScreen(p.x() + 0.5f, p.y() + 0.5f, p.z() + 0.5f);
                diamond(g, Math.round(s[0]), Math.round(s[1]), 3, 0xFF2A1E04);
                diamond(g, Math.round(s[0]), Math.round(s[1]), 2, Tidepool.mix(GOLD, 0xFFFFFFFF, pulse * 0.5));
            }
            if (snap != null) for (Placed p : Snap.placed(base(), snap, mirror)) cell(g, p, GOLD);
        } else {
            for (Issue i : issues()) if (i.error() && i.where() != null && !i.where().equals(selected)) cell(g, i.where(), Tidepool.BAD_LIGHT);
            if (selected != null) {
                cell(g, selected, 0xFFFFFFFF);
                Placed t = twin(selected);
                if (t != null) cell(g, t, 0x90FFFFFF);
            }
        }
        g.disableScissor();
        if (carried == null && !orbiting && !overButton(mouseX, mouseY)) {
            Placed hot = moduleAt(mouseX, mouseY);
            if (hot != null) pendingTip = Entry.of(hot.id()).title();
        }
        // What to do next along the top of the preview, or what just happened.
        boolean fresh = !note.isEmpty() && net.minecraft.Util.getMillis() - noteAt < 4000;
        if (!fresh && carried == null) return;
        String hint = fresh ? note : Tidepool.tr(carried.tool() != null ? "voyage.editor.hint.belt" : "voyage.editor.hint.carry");
        int y = pvTop + 1;
        for (var ln : font.split(Component.literal(hint), prevX1 - prevX0 - 6)) {
            int w = font.width(ln), x = (prevX0 + prevX1 - w) / 2;
            g.fill(x - 3, y - 1, x + w + 3, y + 9, 0xA0071C22);
            g.drawString(font, ln, x, y, fresh ? T.text() : T.muted(), false);
            y += 10;
        }
    }

    private void cell(GuiGraphics g, Placed p, int colour) {
        frame(g, p.x(), p.y(), p.z(), p.x() + 1, p.y() + 1, p.z() + 1, colour, 1);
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

    private static void diamond(GuiGraphics g, int cx, int cy, int r, int colour) {
        for (int dy = -r; dy <= r; dy++) {
            int half = r - Math.abs(dy);
            g.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, colour);
        }
    }

    // ---- under the ship ---------------------------------------------------------------------------------------

    /** The slots drawn: what the ship has, and past it whatever is on the belt that no longer fits. */
    private int beltCount() {
        return Math.max(ShipStats.of(design).belt(), design.belt().size());
    }

    private int beltX() {
        return prevX1 - beltCount() * beltSize();
    }

    private int beltSize() {
        return Math.min(BELT, (prevX1 - prevX0 - 34) / Math.max(1, beltCount()));
    }

    private int beltAt(double mx, double my) {
        int i = (int) Math.floor((mx - beltX()) / beltSize());
        return paintSlot < 0 && my >= beltY && my < beltY + beltSize() && i >= 0 && i < beltCount() ? i : -1;
    }

    /** The tool belt: a slot for each tool this ship holds, numbered as its keys. */
    private void renderBelt(GuiGraphics g, int mouseX, int mouseY) {
        int size = beltSize(), hot = beltAt(mouseX, mouseY), room = ShipStats.of(design).belt();
        boolean open = carried != null && carried.tool() != null;
        String label = Tidepool.tr("voyage.editor.belt");
        g.drawString(font, label, prevX0 + 2, beltY + 5, design.belt().size() > room ? Tidepool.BAD_LIGHT : T.muted(), false);
        for (int i = 0; i < beltCount(); i++) {
            int x = beltX() + i * size;
            ShipPart p = i == fromBelt && moved ? null : design.onBelt(i);
            g.fill(x, beltY, x + size - 1, beltY + size - 1, i >= room ? 0xC0501818 : p != null ? 0xFF2C5C94 : 0xC0081C24);
            g.renderOutline(x, beltY, size - 1, size - 1, open ? i == hot ? 0xFFFFFFFF : GOLD : i == beltSlot ? 0xFFFFFFFF : i == hot ? T.head() : 0xFF4A7AB0);
            if (p != null) thumb(g, Entry.of(p), x + size / 2, beltY + size / 2, size);
            else Tidepool.centred(g, font, String.valueOf(i + 1), x + size / 2, beltY + size / 2 - 4, 0xFF4A7AB0, false);
        }
        if (hot >= 0) {
            ShipPart p = design.onBelt(hot);
            pendingTip = Tidepool.tr("voyage.editor.belt_slot", hot + 1) + ": " + (p == null ? Tidepool.tr("voyage.editor.empty") : p.title);
        }
    }

    private static final String[] NUMBERS = {"mass", "hull", "shield", "cargo", "seats", "tank", "reach", "speed", "turn"};

    private static int[] numbers(ShipStats s) {
        return new int[]{s.mass(), s.hull(), s.shield(), s.cargo(), s.seats(), s.tank(), s.reach(), s.speed(), s.turn()};
    }

    /** The ship's numbers, green or red where they are better or worse than those of the ship you have. */
    private void renderNumbers(GuiGraphics g, int mouseX, int mouseY) {
        ShipLayout shown = snap == null ? base() : with(base(), Snap.placed(base(), snap, mirror));
        int[] was = numbers(ShipStats.of(from)), now = numbers(ShipStats.of(shown));
        int across = numbersAcross();
        for (int i = 0; i < NUMBERS.length; i++) {
            int in = i / across == 0 ? across : NUMBERS.length - across, w = (prevX1 - prevX0) / in, x = (prevX0 + prevX1 - in * w) / 2 + i % across * w, y = numbersY + 1 + i / across * 21;
            String value = i == 2 ? now[i] + "%" : String.valueOf(now[i]);
            int better = Integer.compare(now[i], was[i]) * (i == 0 ? -1 : 1);
            Tidepool.centred(g, font, Tidepool.fit(font, Tidepool.tr("voyage.editor.stat." + NUMBERS[i]), w - 1), x + w / 2, y, T.muted(), false);
            Tidepool.centred(g, font, value, x + w / 2, y + 9, better > 0 ? Tidepool.GOOD : better < 0 ? Tidepool.BAD_LIGHT : T.text(), false);
            if (mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 20)
                pendingTip = Tidepool.tr("voyage.editor.stat." + NUMBERS[i] + ".tip") + "\n" + Tidepool.tr("voyage.editor.stat.change", was[i], now[i]);
        }
    }

    /** One pip for each power the reactor makes, lit for what the ship wants; under it, what the refit costs and gives back. */
    private void renderPower(GuiGraphics g, int mouseX, int mouseY) {
        ShipStats s = ShipStats.of(design);
        int y = prevY1 - 18, w = prevX1 - prevX0, made = s.powerMade(), wanted = s.powerWanted();
        String label = Tidepool.tr("voyage.editor.power"), used = Tidepool.tr("voyage.editor.power_used", wanted, made);
        g.drawString(font, label, prevX0, y, T.muted(), false);
        g.drawString(font, used, prevX1 - font.width(used), y, wanted > made ? Tidepool.BAD_LIGHT : T.text(), false);
        int x0 = prevX0 + font.width(label) + 4, x1 = prevX1 - font.width(used) - 4, pips = Math.max(made, wanted);
        int step = pips == 0 ? 0 : Math.min(8, (x1 - x0) / pips);
        for (int i = 0; i < pips && step >= 2; i++)
            g.fill(x0 + i * step, y, x0 + i * step + step - 1, y + 7, i >= made ? Tidepool.BAD_LIGHT : i < wanted ? GOLD : 0xFF1C4A50);
        if (mouseX >= prevX0 && mouseX < prevX1 && mouseY >= y - 1 && mouseY < y + 9) pendingTip = Tidepool.tr("voyage.editor.power.tip");

        y += 10;
        ShipCost.Change c = cost();
        var p = Minecraft.getInstance().player;
        boolean free = p != null && p.getAbilities().instabuild;
        List<String> says = new ArrayList<>();
        int x = prevX0;
        if (c.pay().isEmpty() && c.back().isEmpty())
            g.drawString(font, Tidepool.fit(font, Tidepool.tr(current().equals(from) ? "voyage.editor.unchanged" : !c.owed().equals(owed) ? "voyage.editor.no_back" : "voyage.editor.free"), w), x, y, T.muted(), false);
        for (boolean back : new boolean[]{false, true}) {
            Map<String, Integer> some = back ? c.back() : c.pay();
            if (some.isEmpty()) continue;
            String lead = Tidepool.tr(back ? "voyage.editor.back" : "voyage.editor.cost");
            says.add(lead + " " + items(some));
            if (x + font.width(lead) < prevX1) g.drawString(font, lead, x, y, T.muted(), false);
            x += font.width(lead) + 4;
            for (var e : some.entrySet()) {
                int have = p == null ? 0 : Vehicles.count(p, e.getKey());
                String word = String.valueOf(e.getValue());
                if (x + font.width(word) + 14 > prevX1) {
                    if (x + 6 < prevX1) g.drawString(font, "\u2026", x, y, T.muted(), false);
                    x = prevX1;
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
        if (!says.isEmpty() && mouseX >= prevX0 && mouseX < prevX1 && mouseY >= y && mouseY < y + 10) pendingTip = String.join("\n", says);
    }

    // ---- the right column -------------------------------------------------------------------------------------

    /** What is carried or picked: what it does, what it adds and what it costs. */
    private void renderInspector(GuiGraphics g, int mouseX, int mouseY) {
        int x = rightX, w = rightW, y = 25, bottom = checkY - 6;
        Entry e = carried != null ? carried : selected != null ? Entry.of(selected.id()) : design.onBelt(beltSlot) != null ? Entry.of(design.onBelt(beltSlot)) : null;
        if (yardPanel()) {
            bottom = checkY - 22;
            CompoundTag t = hangarRow >= 0 ? hangar().getCompound(hangarRow) : null;
            ShipLayout l = t == null ? null : ShipLayout.decode(t.getString("Design")).orElse(null);
            if (l == null) {
                T.heading(g, font, Tidepool.tr(fresh ? "voyage.hangar.new" : "voyage.hangar.title"), x, y, w);
                lines(g, Tidepool.tr(fresh ? "voyage.hangar.new.about" : mine() ? "voyage.hangar.about" : "voyage.hangar.friend"), x, y + 13, w, bottom, T.muted());
                return;
            }
            T.heading(g, font, Tidepool.fit(font, l.name(), w), x, y, w);
            ShipStats s = ShipStats.of(l);
            y = lines(g, Tidepool.tr("voyage.hangar.ship", l.shipClass().toString(), s.seats(), s.cargo()), x, y + 13, w, bottom, T.text());
            lines(g, Tidepool.tr(t.getBoolean("Wrecked") ? "voyage.hangar.row_wreck" : t.getInt("Stacks") + t.getInt("Creatures") > 0 ? "voyage.hangar.row_loaded" : "voyage.hangar.row_empty"), x, y, w, bottom, T.muted());
            return;
        }
        if (e == null) {
            T.heading(g, font, Tidepool.tr("voyage.editor.none"), x, y, w);
            lines(g, Tidepool.tr("voyage.editor.none.tip"), x, y + 13, w, bottom, T.muted());
            return;
        }
        T.heading(g, font, Tidepool.fit(font, e.title(), w), x, y, w);
        y += 13;
        ModuleVariant v = e.variant();
        if (v == null) {
            ShipPart t = e.tool();
            if (t == null) lines(g, Tidepool.tr("voyage.editor.unknown"), x, y, w, bottom, T.muted());
            else lines(g, costLine(t.cost).strip(), x, lines(g, t.description, x, y, w, bottom, T.text()), w, bottom, T.muted());
            return;
        }
        // The numbers first, two on a line, since a small window has no room for everything; the words have a tooltip too.
        List<String> adds = new ArrayList<>();
        List<Integer> colours = new ArrayList<>();
        int[] n = v.gives().values();
        for (int i = 0; i < n.length; i++) if (n[i] != 0) {
            adds.add((n[i] > 0 ? "+" : "\u2212") + Math.abs(n[i]) + " " + Tidepool.tr("voyage.editor.gives." + ModuleVariant.Gives.KEYS.get(i)));
            colours.add(n[i] > 0 ? Tidepool.GOOD : Tidepool.BAD_LIGHT);
        }
        adds.add(v.mass() + " " + Tidepool.tr("voyage.editor.gives.mass"));
        colours.add(T.muted());
        if (v.power() > 0) {
            adds.add(Tidepool.tr("voyage.editor.gives.power", v.power()));
            colours.add(T.dna());
        }
        int cx = x;
        for (int i = 0; i < adds.size(); i++) {
            int aw = font.width(adds.get(i));
            if (cx > x && cx + aw > x + w) {
                cx = x;
                y += 10;
            }
            if (y + 9 > bottom) break;
            g.drawString(font, adds.get(i), cx, y, colours.get(i), false);
            cx += aw + 7;
        }
        y = lines(g, v.description(), x, y + 11, w, bottom, T.text());
        lines(g, costLine(v.cost()).strip(), x, y, w, bottom, T.muted());
        if (carried == null && mouseX >= x && mouseY >= 22 && mouseY < bottom) pendingTip = v.description() + costLine(v.cost());
    }

    /** The flight check: what is wrong first, errors before warnings, then what is there. A click on a line goes to it. */
    private void renderCheck(GuiGraphics g, int mouseX, int mouseY) {
        T.heading(g, font, Tidepool.tr("voyage.editor.check"), rightX, checkY, rightW - (issues().isEmpty() ? 0 : font.width(Tidepool.tr("voyage.editor.fix")) + 14));
        int y = checkY + 13, bottom = height - 30;
        for (Issue i : issues()) {
            int top = y;
            int colour = i.error() ? Tidepool.BAD_LIGHT : T.head();
            if (y + 9 > bottom) return;
            g.drawString(font, i.error() ? "x" : "!", rightX, y, colour, false);
            y = lines(g, i.text(), rightX + 9, y, rightW - 9, bottom, colour);
            if (mouseX >= rightX && mouseY >= top && mouseY < y) pendingTip = Tidepool.tr(i.where() != null ? "voyage.editor.check.show" : "voyage.editor.check.open");
        }
        if (aboard.crew() > ShipStats.of(design).seats()) y = lines(g, Tidepool.tr("voyage.editor.riders"), rightX + 9, y, rightW - 9, bottom, Tidepool.BAD_LIGHT);
        ShipStats s = ShipStats.of(design);
        for (ModuleKind k : ModuleKind.values()) {
            List<Placed> all = design.of(k);
            if (all.isEmpty() || !k.needed && k != ModuleKind.GEAR || issues().stream().anyMatch(i -> i.error() && i.kind() == k)) continue;
            String line = k == ModuleKind.GEAR ? Tidepool.tr("voyage.editor.check.gear", s.carry())
                    : all.size() > 1 ? k.title + " x" + all.size()
                    : k == ModuleKind.REACTOR ? Tidepool.tr("voyage.editor.check.reactor", String.valueOf(all.get(0).variant().map(ModuleVariant::shipClass).orElse(ShipClass.A))) : k.title;
            if (y + 9 > bottom) return;
            g.drawString(font, "+", rightX, y, Tidepool.GOOD, false);
            g.drawString(font, Tidepool.fit(font, line, rightW - 9), rightX + 9, y, T.text(), false);
            y += 10;
        }
    }

    /** The issue whose line is under the mouse, or null. */
    private Issue issueAt(double mx, double my) {
        if (mx < rightX || mx >= rightX + rightW) return null;
        int y = checkY + 13;
        for (Issue i : issues()) {
            int h = 10 * font.split(Component.literal(i.text()), rightW - 9).size();
            if (my >= y && my < y + h && my < height - 30) return i;
            y += h;
        }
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
    private void thumb(GuiGraphics g, Entry e, int cx, int cy, int size) {
        int trim = slotColour(design, 1), plates = slotColour(design, 0);
        if (e.tool() != null) {
            BeltClient.thumb(g, e.tool(), cx, cy, size, trim, plates);
            return;
        }
        List<ShipMesh.Face> faces = e.module() != null ? ModuleSkin.current().faces(e.module())
                : e.ship() != null ? ShipMesh.model(ShipLayout.starter(e.ship())).faces() : e.own() != null ? ShipMesh.model(e.own().ship()).faces() : List.of();
        if (!faces.isEmpty()) BeltClient.thumb(g, faces, ShipClient.ShipRenderer.modules(), ModuleSkin.current().height, cx, cy, size, trim, plates);
    }

    // ---- input ------------------------------------------------------------------------------------------------

    private boolean inPreview(double mx, double my) {
        return mx >= pvX0 && mx < pvX1 && my >= pvTop - 2 && my < pvBottom + 1;
    }

    private boolean overButton(double mx, double my) {
        for (Button b : toolbar) if (b.isMouseOver(mx, my)) return true;
        return false;
    }

    private boolean overList(double mx, double my) {
        return mx < leftW + 16;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (paintSlot >= 0) {
            if (super.mouseClicked(mx, my, button)) return true;
            if (button == 0 && inPreview(mx, my) && picker != null && !picker.isMouseOver(mx, my)) orbiting = true;
            return orbiting;
        }
        // Carried from a click before: this one puts it down.
        if (carried != null && button == 0 && !overButton(mx, my)) {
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
        if (button == 1 && inPreview(mx, my)) {
            // A right drag turns the ship, whatever is carried; a right click lets go, or takes off what it is on.
            rightDown = true;
            press(mx, my);
            return true;
        }
        if (super.mouseClicked(mx, my, button)) return true;
        setFocused(null);
        int slot = beltAt(mx, my);
        if (slot >= 0 && button <= 1) {
            selected = null;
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
        lookAt = null;
        if (p == null) orbiting = true;
        else {
            pressed = p;
            press(mx, my);
            Tidepool.click();
        }
        selected = p;
        rebuildWidgets();
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (down && Math.hypot(mx - pressX, my - pressY) > 4) moved = true;
        if (orbiting || rightDown && moved) {
            turned = true;
            swing = null;
            yaw += (float) dx * 1.2f;
            pitch = Math.max(-40, Math.min(80, pitch + (float) dy * 0.8f));
            return true;
        }
        if (down && moved && carried == null && button == 0) {
            if (pressed != null) {
                carried = Entry.of(pressed.id());
                lifted = pressed;
                turn = pressed.turn();
                flip = pressed.flip();
                rebuildWidgets();
            } else if (fromBelt >= 0) carried = Entry.of(design.onBelt(fromBelt));
        }
        if (carried != null) return true;
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        orbiting = false;
        if (button == 1 && rightDown) {
            boolean click = !moved;
            rightDown = false;
            down = false;
            if (click && carried != null) {
                drop();
                rebuildWidgets();
            } else if (click) {
                selected = moduleAt(mx, my);
                beltSlot = -1;
                remove();
            }
            return true;
        }
        if (button == 0 && down) {
            down = false;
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
            zoomTarget = (float) Math.max(0.6, Math.min(3.2, zoomTarget * (sy > 0 ? 1.12 : 1 / 1.12)));
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (paintSlot >= 0 && key == GLFW.GLFW_KEY_ESCAPE) {
            closePaint();
            return true;
        }
        if (carried != null && key == GLFW.GLFW_KEY_ESCAPE) {
            drop();
            rebuildWidgets();
            return true;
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
            } else switch (key) {
                case GLFW.GLFW_KEY_R -> { turn(); return true; }
                case GLFW.GLFW_KEY_F -> { flip(); return true; }
                case GLFW.GLFW_KEY_M -> { toggleMirror(); return true; }
                case GLFW.GLFW_KEY_DELETE, GLFW.GLFW_KEY_BACKSPACE -> { remove(); return true; }
                default -> {}
            }
        }
        return super.keyPressed(key, scan, mods);
    }
}
