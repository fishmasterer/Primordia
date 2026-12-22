package dev.primordia.neoforge.client;

import dev.primordia.core.genome.PaintColours;
import dev.primordia.core.voyage.BeltRules;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipDesign;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ShipRules;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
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
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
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
 * The Ship Editor, laid out as the creature editor is. Left: the part list, with a tab for the hull and one for each
 * kind of mount. Centre: the ship in 3D (drag to turn, scroll to zoom) with a marker on every mount. Right: the name,
 * what sits on the selected mount, the ship's stats as bars, and Refit.
 *
 * <p>A ship is assembled onto its hull's mounts: click a part to fit it to the selected mount, or drag it out of the
 * list and let go over the ship, and it snaps onto the nearest mount that takes it. The tool belt is the row of slots
 * under the ship, as long as the hull allows: click or drag tools onto it, and right-click takes one off. Paint mode colours the plates and
 * the trim with the creature editor's picker. Everything edits a local design; Refit sends it to the server, which
 * checks it again and takes the cost.
 */
public class ShipEditorScreen extends Screen {
    private static final Theme T = Theme.POOL;
    private static final int[] PALETTE = {
            0xF2F4F6, 0xC8CED6, 0x8A929E, 0x3A4048, 0x1E2228, 0xE8D9A8, 0xD8A23A, 0xC8553A,
            0x9A2E2A, 0x7A3E8A, 0x3A5AA8, 0x2E8CA0, 0x3E9A6A, 0x8AB84A, 0xE87A9A, 0x5A3A26};

    /** Where things go on a ship: the hull itself, its three slots, its two fitting mounts and its belt. */
    private enum Mount {
        HULL(null, 0), DRIVE(ShipPart.Slot.DRIVE, 0), TANK(ShipPart.Slot.TANK, 0), BAY(ShipPart.Slot.BAY, 0),
        TOOL_A(ShipPart.Slot.TOOL, 0), TOOL_B(ShipPart.Slot.TOOL, 1), BELT(ShipPart.Slot.BELT, 0);

        final ShipPart.Slot slot;
        final int index;

        Mount(ShipPart.Slot slot, int index) {
            this.slot = slot;
            this.index = index;
        }

        /** The list tab that holds what fits here. */
        int tab() {
            return ordinal() < TOOL_B.ordinal() ? ordinal() : ordinal() - 1;
        }
    }

    private final VoyagePayloads.ShipEditor msg;
    private final ShipDesign from;
    private final Set<String> found;
    private ShipDesign design;
    private String nameValue;
    private Mount selected = Mount.HULL;
    /** The belt slot selected while {@link Mount#BELT} is. */
    private int beltSlot;

    private final Deque<ShipDesign> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private String note = "";
    private long noteAt;

    // Preview.
    private float yaw = 215, pitch = 20, zoom = 1.5f, zoomTarget = 1.5f;
    /** Where the ship is drawn this frame: the middle pool, or beside the picker while painting. */
    private int pvX0, pvX1, pvTop, pvBottom;
    private boolean turned, orbiting;
    private Matrix4f view;
    private final int[][] spots = new int[Mount.values().length][];

    // The part list.
    private ShipPartList partList;
    private final double[] listScroll = {0};
    private ShipPartList.Entry carried;
    private double carriedX, carriedY;
    private Mount snap;

    // Paint: which colour the picker is on (0 plates, 1 trim), or -1 when it is closed.
    private int paintSlot = -1;
    private ShipDesign paintOpenedWith;
    private static List<Integer> recentColours = List.of();
    private PaintPicker picker;
    private EditBox hexBox;

    // Layout, set in init().
    private int leftW, rightX, rightW, prevX0, prevX1, prevY0, prevY1, footerY, summaryY;
    private Button refitButton, undoButton, redoButton;
    private final List<Button> toolbar = new ArrayList<>();
    private String pendingTip;

    public ShipEditorScreen(VoyagePayloads.ShipEditor msg) {
        super(Component.literal(Tidepool.tr("voyage.editor.title")));
        this.msg = msg;
        this.from = ShipDesign.decode(msg.design()).orElse(ShipDesign.starter(Hull.DART));
        this.design = from;
        this.nameValue = from.name();
        this.found = new HashSet<>(msg.found());
    }

    private static TidepoolButton.Builder tb(String text, Button.OnPress onPress) {
        return TidepoolButton.tide(Component.literal(text), onPress).theme(T);
    }

    /** Development screenshots ({@code DevShots}): select a mount, and open the paint picker on a slot (or close it). */
    public void devShow(int mount, int paint) {
        selected = Mount.values()[mount];
        if (paint >= 0) {
            paintOpenedWith = paintSlot < 0 ? design : paintOpenedWith;
            paintSlot = paint;
            design = design.withPaint(0x2E3440, 0xD8A23A);
        } else paintSlot = -1;
        turned = true;
        yaw = 215;
        rebuildWidgets();
    }

    // ---- layout -----------------------------------------------------------------------------------------------

    private static final int ROW = 17, INSPECT_Y = 26, STAT_ROW = 10, SUMMARY_H = 6 * STAT_ROW;

    @Override
    protected void init() {
        this.font = Tidepool.font();
        // The creature editor's three pools: list, preview, inspector.
        leftW = Math.min(124, width / 4 - 6);
        rightW = Math.min(144, width / 3 - 8);
        rightX = width - rightW - 8;
        prevX0 = leftW + 26;
        prevX1 = rightX - 18;
        prevY0 = 20;
        footerY = height - 24;
        prevY1 = footerY - 4;
        summaryY = height - 22 - 6 - SUMMARY_H;
        toolbar.clear();
        partList = null;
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

    private List<ShipPartList.Entry> entries(int tab) {
        List<ShipPartList.Entry> out = new ArrayList<>();
        if (tab == 0) for (Hull h : Hull.values()) out.add(new ShipPartList.Entry(h, null));
        else for (ShipPart p : ShipPart.of(ShipPart.Slot.values()[tab - 1])) out.add(new ShipPartList.Entry(null, p));
        return out;
    }

    private boolean usable(ShipPartList.Entry e) {
        return e.hull() != null ? ShipRules.available(e.hull(), found) : ShipRules.available(e.part(), found);
    }

    private boolean fitted(ShipPartList.Entry e) {
        return e.hull() != null ? design.hull() == e.hull() : design.has(e.part());
    }

    private void buildList() {
        List<ShipPartList.Entry> rows = entries(selected.tab());
        // What you can fit first; what you haven't found yet waits at the bottom.
        rows.sort(Comparator.comparing((ShipPartList.Entry e) -> !usable(e)));
        List<ShipPartList.Entry> tabs = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (int t = 0; t <= ShipPart.Slot.values().length; t++) {
            // A tab shows a part of its kind that has a shape of its own.
            List<ShipPartList.Entry> in = entries(t);
            tabs.add(in.stream().filter(e -> e.hull() != null || !ShipMesh.partFaces(e.part()).isEmpty()).findFirst().orElse(in.get(0)));
            names.add(tabName(t));
        }
        partList = new ShipPartList(8, 20, leftW, height - 28, T, rows, tabs, names, selected.tab(), listScroll, new ShipPartList.Host() {
            @Override public void fit(ShipPartList.Entry e) { fitFromList(e); }
            @Override public void carry(ShipPartList.Entry e, double mx, double my) {
                carried = e;
                carriedX = mx;
                carriedY = my;
                snap = snapFor(e, mx, my);
            }
            @Override public void drop() {
                ShipPartList.Entry e = carried;
                Mount to = snap;
                carried = null;
                snap = null;
                if (e != null && to != null) ShipEditorScreen.this.fit(e, to);
            }
            @Override public void tab(int tab) {
                selected = mountFor(tab == 0 ? null : ShipPart.Slot.values()[tab - 1]);
                if (selected == Mount.BELT) beltSlot = nextBeltSlot();
                listScroll[0] = 0;
                rebuildWidgets();
            }
            @Override public boolean usable(ShipPartList.Entry e) { return ShipEditorScreen.this.usable(e); }
            @Override public boolean fitted(ShipPartList.Entry e) { return ShipEditorScreen.this.fitted(e); }
            @Override public String tip(ShipPartList.Entry e) { return tipFor(e); }
            @Override public void thumb(GuiGraphics g, ShipPartList.Entry e, int cx, int cy, int size) { ShipEditorScreen.this.thumb(g, e, cx, cy, size); }
        });
        addRenderableWidget(partList);
    }

    private static String tabName(int tab) {
        return tab == 0 ? Tidepool.tr("voyage.editor.hull") : ShipPart.Slot.values()[tab - 1].title;
    }

    /** Where a part of this kind goes when no mount was picked (null: a hull). */
    private Mount mountFor(ShipPart.Slot slot) {
        return slot == null ? Mount.HULL : switch (slot) {
            case DRIVE -> Mount.DRIVE;
            case TANK -> Mount.TANK;
            case BAY -> Mount.BAY;
            case TOOL -> firstToolMount();
            case BELT -> Mount.BELT;
        };
    }

    /** The belt slot a new tool would go in: the first free one, else the last. */
    private int nextBeltSlot() {
        return Math.min(design.belt().size(), BeltRules.slots(design.hull()) - 1);
    }

    /** The mount number {@link ShipDesign#in} takes for the selected mount. */
    private int index(Mount m) {
        return m == Mount.BELT ? beltSlot : m.index;
    }

    private boolean removable() {
        return (selected.slot == ShipPart.Slot.TOOL || selected == Mount.BELT) && design.in(selected.slot, index(selected)) != null;
    }

    private void remove() {
        if (selected == Mount.BELT) removeBelt(beltSlot);
        else removeTool(selected.index);
    }

    /** The fitting mount a new fitting would go on: the first free one, else the first. */
    private Mount firstToolMount() {
        return design.tools().size() == 1 ? Mount.TOOL_B : Mount.TOOL_A;
    }

    private String tipFor(ShipPartList.Entry e) {
        if (e.hull() != null) {
            Hull h = e.hull();
            String s = h.description + "\n" + Tidepool.tr("voyage.editor.hull_line", h.speed, h.seats, h.cargo, h.hull, h.tank);
            return ShipRules.available(h, found) ? s + costLine(h.cost) : s + "\n" + ShipRules.howFound(ShipRules.unlock(h));
        }
        ShipPart p = e.part();
        return ShipRules.available(p, found) ? p.description + costLine(p.cost) : p.description + "\n" + ShipRules.howFound(p.unlock);
    }

    private static String costLine(Map<String, Integer> cost) {
        if (cost.isEmpty()) return "";
        List<String> items = new ArrayList<>();
        cost.forEach((k, v) -> items.add(v + " " + Vehicles.itemWords(k)));
        return "\n" + Tidepool.tr("voyage.editor.costs", String.join(", ", items));
    }

    /** The right column: the ship's name, the selected mount, the stats, and Refit and Cancel. */
    private void buildInspector() {
        int x = rightX, w = rightW;
        EditBox name = new EditBox(font, x, 6, w, 14, Component.literal(Tidepool.tr("voyage.editor.name")));
        name.setMaxLength(ShipDesign.MAX_NAME);
        name.setValue(nameValue);
        name.setResponder(v -> {
            nameValue = v;
            if (refitButton != null) refitButton.active = canRefit();
        });
        addRenderableWidget(name);

        int half = (w - 4) / 2, by = height - 22;
        refitButton = tb(Tidepool.tr("voyage.editor.refit"), b -> refit()).bounds(x, by, half, 18).primary().build();
        refitButton.active = canRefit();
        addRenderableWidget(refitButton);
        addRenderableWidget(tb(Tidepool.tr("voyage.editor.cancel"), b -> onClose()).bounds(x + half + 4, by, half, 18).build());

        addRenderableWidget(tb("<", b -> step(-1)).bounds(x, INSPECT_Y, 14, 14).build());
        addRenderableWidget(tb(">", b -> step(1)).bounds(x + w - 14, INSPECT_Y, 14, 14).build());
        if (removable()) {
            addRenderableWidget(tb(Tidepool.tr("voyage.editor.remove"), b -> remove())
                    .bounds(x, summaryY - 8 - ROW, w, 15).tooltip(Tooltip.create(Component.literal(Tidepool.tr("voyage.editor.remove.tip")))).build());
        }
    }

    private void step(int by) {
        Mount[] all = Mount.values();
        select(all[Math.floorMod(selected.ordinal() + by, all.length)]);
    }

    private void select(Mount m) {
        if (m == selected) return;
        boolean sameTab = m.tab() == selected.tab();
        selected = m;
        if (!sameTab) listScroll[0] = 0;
        Tidepool.click();
        rebuildWidgets();
    }

    /** Build and Paint, as tabs along the top-left of the preview. */
    private int buildModeTabs() {
        int x = paintSlot >= 0 ? 8 : prevX0 + 4, y = paintSlot >= 0 ? 8 : prevY0 + 2;
        String[] keys = {"voyage.editor.mode.build", "voyage.editor.mode.paint"};
        for (int i = 0; i < 2; i++) {
            final boolean paint = i == 1;
            int w = Math.max(30, font.width(Tidepool.tr(keys[i])) + 10);
            var b = tb(Tidepool.tr(keys[i]), btn -> {
                if (paint && paintSlot < 0) openPaint(0);
                else if (!paint && paintSlot >= 0) closePaint();
            }).bounds(x, y, w, 14).tooltip(Tooltip.create(Component.literal(Tidepool.tr(keys[i] + ".tip"))));
            if (paint == (paintSlot >= 0)) b.primary();
            Button built = b.build();
            addRenderableWidget(built);
            if (paintSlot < 0) toolbar.add(built);
            x += w + 2;
        }
        return x;
    }

    /** Undo and redo beside the tabs; the share code at the preview's top right. */
    private void buildToolbar() {
        int x = buildModeTabs() + 4, y = prevY0 + 2;
        undoButton = tb(Tidepool.tr("voyage.editor.undo"), b -> undo()).bounds(x, y, 30, 14)
                .tooltip(Tooltip.create(Component.literal(Tidepool.tr("voyage.editor.undo.tip")))).build();
        redoButton = tb(Tidepool.tr("voyage.editor.redo"), b -> redo()).bounds(x + 32, y, 30, 14)
                .tooltip(Tooltip.create(Component.literal(Tidepool.tr("voyage.editor.redo.tip")))).build();
        undoButton.active = !undo.isEmpty();
        redoButton.active = !redo.isEmpty();
        // On a narrow preview the share buttons drop to a second row.
        boolean low = prevX1 - (x + 64) < 76;
        int cy = low ? y + 16 : y, cx = prevX1 - 4 - 70;
        Button copy = tb(Tidepool.tr("voyage.editor.copy"), b -> {
            Minecraft.getInstance().keyboardHandler.setClipboard(current().encode());
            say(Tidepool.tr("voyage.editor.copied"));
        }).bounds(cx, cy, 34, 14).tooltip(Tooltip.create(Component.literal(Tidepool.tr("voyage.editor.copy.tip")))).build();
        Button paste = tb(Tidepool.tr("voyage.editor.paste"), b -> {
            var pasted = ShipDesign.decode(Minecraft.getInstance().keyboardHandler.getClipboard());
            if (pasted.isEmpty()) say(Tidepool.tr("voyage.editor.no_code"));
            else {
                nameValue = pasted.get().name();
                change(pasted.get());
                say(Tidepool.tr("voyage.editor.pasted", pasted.get().name()));
            }
        }).bounds(cx + 36, cy, 34, 14).tooltip(Tooltip.create(Component.literal(Tidepool.tr("voyage.editor.paste.tip")))).build();
        for (Button b : List.of(undoButton, redoButton, copy, paste)) {
            addRenderableWidget(b);
            toolbar.add(b);
        }
    }

    private void say(String s) {
        note = s;
        noteAt = net.minecraft.Util.getMillis();
    }

    // ---- editing ----------------------------------------------------------------------------------------------

    private ShipDesign current() {
        return design.withName(nameValue);
    }

    /** Every change goes through here, so each is one undo step. */
    private void change(ShipDesign next) {
        if (next.equals(design)) return;
        undo.push(design);
        redo.clear();
        // A name still the old hull's follows the hull; one the player typed stays.
        if (nameValue.equals(design.hull().title) || nameValue.isBlank()) nameValue = next.hull().title;
        design = next;
        note = "";
        rebuildWidgets();
    }

    private void undo() {
        if (undo.isEmpty()) return;
        redo.push(design);
        design = undo.pop();
        Tidepool.click();
        rebuildWidgets();
    }

    private void redo() {
        if (redo.isEmpty()) return;
        undo.push(design);
        design = redo.pop();
        Tidepool.click();
        rebuildWidgets();
    }

    /** A click on a row: it goes on the selected mount if it fits there, else where it belongs. */
    private void fitFromList(ShipPartList.Entry e) {
        if (e.hull() != null) fit(e, Mount.HULL);
        else if (e.part().slot == ShipPart.Slot.BELT) {
            if (selected != Mount.BELT) beltSlot = nextBeltSlot();
            fit(e, Mount.BELT);
        } else fit(e, selected.slot == e.part().slot ? selected : mountFor(e.part().slot));
    }

    private void fit(ShipPartList.Entry e, Mount to) {
        ShipDesign next;
        if (e.hull() != null) next = design.withHull(e.hull());
        else if (to == Mount.BELT) {
            // One of each: a tool already on the belt moves to the slot it was dropped on.
            ShipPart p = e.part();
            ShipDesign d = design;
            int had = d.belt().indexOf(p);
            if (had >= 0) d = d.withBelt(had, null);
            next = d.withBelt(Math.min(beltSlot, d.belt().size()), p);
            // The next tool clicked goes in the next free slot.
            beltSlot = had < 0 && next.belt().size() < BeltRules.slots(next.hull()) ? next.belt().size() : next.belt().indexOf(p);
        } else if (e.part().slot != ShipPart.Slot.TOOL) next = design.with(e.part());
        else {
            // One of each tool: a tool already aboard moves to the mount it was dropped on.
            ShipPart p = e.part();
            ShipDesign d = design;
            int had = d.tools().indexOf(p);
            if (had >= 0) d = d.withTool(had, null);
            next = d.withTool(Math.min(to.index, d.tools().size()), p);
            to = next.tools().indexOf(p) == 1 ? Mount.TOOL_B : Mount.TOOL_A;
        }
        selected = to;
        play(net.minecraft.sounds.SoundEvents.ANVIL_PLACE, 1.6f, 0.25f);
        if (next.equals(design)) rebuildWidgets();
        else change(next);
    }

    private void removeTool(int index) {
        if (design.tool(index) == null) return;
        play(net.minecraft.sounds.SoundEvents.ITEM_FRAME_REMOVE_ITEM, 1f, 0.6f);
        ShipDesign next = design.withTool(index, null);
        selected = next.tools().isEmpty() ? Mount.TOOL_A : selected;
        change(next);
    }

    private void removeBelt(int index) {
        if (design.onBelt(index) == null) return;
        play(net.minecraft.sounds.SoundEvents.ITEM_FRAME_REMOVE_ITEM, 1f, 0.6f);
        change(design.withBelt(index, null));
    }

    private static void play(net.minecraft.sounds.SoundEvent sound, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    private Map<String, Integer> cost() {
        return ShipRules.refitCost(from, current());
    }

    private boolean affordable() {
        var p = Minecraft.getInstance().player;
        if (p == null) return false;
        if (p.getAbilities().instabuild) return true;
        for (var e : cost().entrySet()) if (Vehicles.count(p, e.getKey()) < e.getValue()) return false;
        return true;
    }

    private boolean canRefit() {
        return !current().equals(from) && ShipRules.valid(current(), found) && affordable();
    }

    private void refit() {
        PacketDistributor.sendToServer(new VoyagePayloads.Refit(msg.pos(), current().encode()));
        onClose();
    }

    // ---- paint ------------------------------------------------------------------------------------------------

    private int speciesPaint() {
        return ShipClient.speciesPaint(Minecraft.getInstance().player);
    }

    /** The colour a paint slot shows: the design's own, or what it comes with. */
    private int slotColour(ShipDesign d, int slot) {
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
            design = paintSlot == 0 ? design.withPaint(ShipDesign.STOCK, design.trimPaint()) : design.withPaint(design.hullPaint(), ShipDesign.STOCK);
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

    /** The creature editor's chrome: a scrim and three pools side by side. */
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
        if (paintSlot >= 0) {
            // Painting: one pool, the ship on the left of it and the picker card on the right.
            T.panel(g, -4, -4, width + 8, height + 8);
            return;
        }
        T.panel(g, -4, -4, leftW + 20, height + 8);
        T.panel(g, leftW + 17, -4, rightX - 9 - (leftW + 17), height + 8);
        T.panel(g, rightX - 9, -4, width - rightX + 13, height + 8);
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
        super.render(g, mouseX, mouseY, partialTick);
        T.heading(g, font, Tidepool.fit(font, tabName(selected.tab()), leftW), 8, 8, 0);
        T.titlePlate(g, font, Tidepool.fit(font, current().name(), prevX1 - prevX0 - 40), (prevX0 + prevX1) / 2, 7);
        renderPreview(g, partialTick);
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        renderMounts(g, mouseX, mouseY);
        renderBelt(g, mouseX, mouseY);
        g.pose().popPose();
        renderInspector(g);
        renderSummary(g, mouseX, mouseY);
        renderFooter(g);
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        for (Button b : toolbar) b.render(g, mouseX, mouseY, partialTick);
        if (carried != null) thumb(g, carried, (int) carriedX, (int) carriedY, 24);
        if (pendingTip == null && partList != null && carried == null) pendingTip = partList.hoverTip(mouseX, mouseY);
        if (pendingTip != null) {
            List<net.minecraft.util.FormattedCharSequence> lines = new ArrayList<>();
            for (String part : pendingTip.split("\n")) lines.addAll(font.split(Component.literal(part), 180));
            g.renderTooltip(font, lines, mouseX, mouseY);
        }
        g.pose().popPose();
    }

    private void renderPreview(GuiGraphics g, float partialTick) {
        zoom += (zoomTarget - zoom) * 0.3f;
        // It turns slowly by itself until you take hold of it.
        if (!turned && carried == null) yaw += partialTick * 0.35f;
        pvX0 = prevX0;
        pvX1 = prevX1;
        pvTop = prevY0 + 20;
        pvBottom = beltY() - 14;
        if (paintSlot >= 0) {
            int pickerX = Math.max(4, width - PaintPicker.W - 6), pickerY = Math.max(4, height - PaintPicker.H - 6);
            pvBottom = height - 10;
            // Beside the picker when there is room, else above it.
            if (pickerX - 14 >= 90) { pvX0 = 8; pvX1 = pickerX - 6; }
            else { pvX0 = 8; pvX1 = width - 8; pvBottom = Math.max(pvTop + 40, pickerY - 4); }
        }
        int top = pvTop, bottom = pvBottom;
        view = ShipPreview.draw(g, design, pvX0, top, pvX1, bottom, yaw, pitch, speciesPaint(), zoom);
        for (Mount m : Mount.values()) {
            if (m == Mount.BELT) continue; // a row under the ship, not a marker on it
            double[] at = m == Mount.HULL ? new double[]{0, ShipMesh.frame(design.hull()).deck() + 0.75, 0} : ShipMesh.slotPoint(design.hull(), m.slot, m.index);
            Vector4f v = view.transform(new Vector4f((float) at[0], (float) at[1], (float) at[2], 1));
            int sx = Math.round(v.x()), sy = Math.round(v.y());
            spots[m.ordinal()] = sx < pvX0 + 6 || sx > pvX1 - 6 || sy < top || sy > bottom ? null : new int[]{sx, sy};
        }
    }

    private String mountName(Mount m) {
        return m == Mount.HULL ? Tidepool.tr("voyage.editor.hull") : m.slot == ShipPart.Slot.TOOL ? Tidepool.tr("voyage.editor.tool", m.index + 1) : m == Mount.BELT ? Tidepool.tr("voyage.editor.belt_slot", beltSlot + 1) : m.slot.title;
    }

    private String fittedName(Mount m) {
        if (m == Mount.HULL) return design.hull().title;
        ShipPart p = design.in(m.slot, index(m));
        return p == null ? Tidepool.tr("voyage.editor.empty") : p.title;
    }

    private Mount mountAt(double mx, double my) {
        Mount best = null;
        double near = 7 * 7;
        for (Mount m : Mount.values()) {
            int[] s = spots[m.ordinal()];
            if (s == null) continue;
            double d = (mx - s[0]) * (mx - s[0]) + (my - s[1]) * (my - s[1]);
            if (d <= near) {
                near = d;
                best = m;
            }
        }
        return best;
    }

    // ---- the belt row -----------------------------------------------------------------------------------------

    private int beltSize() {
        return Math.min(20, (prevX1 - prevX0 - 8) / Math.max(BeltRules.slots(design.hull()), design.belt().size()));
    }

    /** The slots drawn: what the hull holds, and past it whatever is on the belt that no longer fits. */
    private int beltCount() {
        return Math.max(BeltRules.slots(design.hull()), design.belt().size());
    }

    private int beltX() {
        return (prevX0 + prevX1 - beltCount() * beltSize()) / 2;
    }

    private int beltY() {
        return prevY1 - 25 - beltSize();
    }

    private int beltAt(double mx, double my) {
        int i = (int) Math.floor((mx - beltX()) / beltSize());
        return paintSlot < 0 && my >= beltY() && my < beltY() + beltSize() && i >= 0 && i < beltCount() ? i : -1;
    }

    /** The tool belt under the ship: a slot for each tool this hull holds, numbered as its keys. */
    private void renderBelt(GuiGraphics g, int mouseX, int mouseY) {
        int size = beltSize(), y = beltY(), hot = beltAt(mouseX, mouseY), room = BeltRules.slots(design.hull());
        boolean open = carried != null && takes(Mount.BELT, carried);
        String label = Tidepool.tr("voyage.editor.belt_count", design.belt().size(), room);
        g.drawString(font, Tidepool.fit(font, label, prevX1 - prevX0 - 8), beltX(), y - 10, design.belt().size() > room ? Tidepool.BAD_LIGHT : T.muted(), false);
        for (int i = 0; i < beltCount(); i++) {
            int x = beltX() + i * size;
            boolean picked = open ? snap == Mount.BELT && beltSlot == i : selected == Mount.BELT && beltSlot == i;
            g.fill(x, y, x + size - 1, y + size - 1, i >= room ? 0xC0501818 : design.onBelt(i) != null ? 0xFF45707C : 0xC0081C24);
            g.renderOutline(x, y, size - 1, size - 1, picked ? 0xFFFFFFFF : open ? T.dna() : i == hot ? T.head() : 0xFF2E6A74);
            ShipPart p = design.onBelt(i);
            if (p != null) thumb(g, new ShipPartList.Entry(null, p), x + size / 2, y + size / 2, size);
            else Tidepool.centred(g, font, String.valueOf(i + 1), x + size / 2, y + size / 2 - 4, 0xFF3C5A5E, false);
        }
        if (hot >= 0 && carried == null) {
            ShipPart p = design.onBelt(hot);
            pendingTip = Tidepool.tr("voyage.editor.belt_slot", hot + 1) + ": " + (p == null ? Tidepool.tr("voyage.editor.empty") : p.title);
        }
    }

    private boolean takes(Mount m, ShipPartList.Entry e) {
        return e.hull() != null ? m == Mount.HULL : m.slot == e.part().slot;
    }

    /** The mount a carried part would snap onto: the nearest one that takes it, anywhere over the ship. */
    private Mount snapFor(ShipPartList.Entry e, double mx, double my) {
        if (e.part() != null && e.part().slot == ShipPart.Slot.BELT) {
            // The slot under the mouse, or the next free one from anywhere over the ship.
            int at = beltAt(mx, my);
            if (at < 0 && !inPreview(mx, my)) return null;
            beltSlot = at >= 0 && at < BeltRules.slots(design.hull()) ? at : nextBeltSlot();
            return Mount.BELT;
        }
        if (!inPreview(mx, my)) return null;
        Mount best = null;
        double near = Double.MAX_VALUE;
        for (Mount m : Mount.values()) {
            if (!takes(m, e)) continue;
            int[] s = spots[m.ordinal()];
            double d = s == null ? 1e9 : (mx - s[0]) * (mx - s[0]) + (my - s[1]) * (my - s[1]);
            if (d < near) {
                near = d;
                best = m;
            }
        }
        return best;
    }

    /** A marker on every mount: lit when selected, pulsing when what you carry fits it, with a line to the one it will snap to. */
    private void renderMounts(GuiGraphics g, int mouseX, int mouseY) {
        Mount hot = carried == null && !orbiting ? mountAt(mouseX, mouseY) : null;
        double pulse = 0.5 + 0.5 * Math.sin(net.minecraft.Util.getMillis() / 140.0);
        for (Mount m : Mount.values()) {
            int[] s = spots[m.ordinal()];
            if (s == null) continue;
            boolean open = carried != null && takes(m, carried), empty = m.slot == ShipPart.Slot.TOOL && design.tool(m.index) == null;
            int fill = m == snap ? 0xFFFFFFFF : open ? Tidepool.mix(T.dna(), 0xFFFFFFFF, pulse * 0.6) : m == selected ? T.head()
                    : m == hot ? 0xFFFFFFFF : empty ? 0xFF3C5A5E : T.muted();
            int r = m == selected || m == snap || open ? 4 : 3;
            diamond(g, s[0], s[1], r + 1, 0xFF06181C);
            diamond(g, s[0], s[1], r, fill);
            if (empty && m != snap && !open) diamond(g, s[0], s[1], r - 2, 0xFF06181C);
        }
        if (carried != null && snap != null && spots[snap.ordinal()] != null) {
            int[] s = spots[snap.ordinal()];
            dotted(g, (int) carriedX, (int) carriedY, s[0], s[1], 0xFFFFFFFF);
            String label = Tidepool.tr("voyage.editor.snap", mountName(snap));
            int lw = font.width(label) + 8, lx = Math.max(prevX0 + 2, Math.min(prevX1 - lw - 2, s[0] - lw / 2)), ly = s[1] - 20;
            T.card(g, lx, ly, lw, 13);
            g.drawString(font, label, lx + 4, ly + 3, T.text(), false);
        } else if (hot != null) {
            pendingTip = mountName(hot) + ": " + fittedName(hot);
        }
        // Two lines of how-to along the bottom of the preview.
        var hint = font.split(Component.literal(Tidepool.tr(carried != null ? "voyage.editor.hint.carry" : "voyage.editor.hint")), prevX1 - prevX0 - 8);
        int hy = prevY1 - 2 - Math.min(2, hint.size()) * 10;
        for (int i = 0; i < Math.min(2, hint.size()); i++)
            g.drawString(font, hint.get(i), (prevX0 + prevX1) / 2 - font.width(hint.get(i)) / 2, hy + i * 10, 0xAAE6F4EF, false);
    }

    private static void diamond(GuiGraphics g, int cx, int cy, int r, int colour) {
        for (int dy = -r; dy <= r; dy++) {
            int half = r - Math.abs(dy);
            g.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, colour);
        }
    }

    private static void dotted(GuiGraphics g, int x0, int y0, int x1, int y1, int colour) {
        double len = Math.hypot(x1 - x0, y1 - y0);
        for (double t = 6; t < len - 5; t += 5) {
            int x = (int) Math.round(x0 + (x1 - x0) * t / len), y = (int) Math.round(y0 + (y1 - y0) * t / len);
            g.fill(x, y, x + 2, y + 2, colour);
        }
    }

    /** The selected mount: its name between the arrows, what sits on it, what that does and what it costs. */
    private void renderInspector(GuiGraphics g) {
        int x = rightX, w = rightW, y = INSPECT_Y + 3;
        Tidepool.centred(g, font, Tidepool.fit(font, mountName(selected) + "  " + (selected.ordinal() + 1) + "/" + Mount.values().length, w - 32),
                x + w / 2, y, T.head(), false);
        y = INSPECT_Y + 20;
        int bottom = summaryY - 8 - (removable() ? ROW + 2 : 0);
        ShipPart part = selected == Mount.HULL ? null : design.in(selected.slot, index(selected));
        if (selected != Mount.HULL && part == null) {
            T.heading(g, font, Tidepool.tr("voyage.editor.empty_mount"), x, y, w);
            lines(g, Tidepool.tr("voyage.editor.empty_mount.tip"), x, y + 14, w, bottom, T.muted());
            return;
        }
        T.heading(g, font, Tidepool.fit(font, selected == Mount.HULL ? design.hull().title : part.title, w), x, y, w);
        y += 14;
        y = lines(g, selected == Mount.HULL ? design.hull().description : part.description, x, y, w, bottom, T.text());
        y += 3;
        if (selected == Mount.HULL) {
            Hull h = design.hull();
            y = lines(g, Tidepool.tr("voyage.editor.hull_line", h.speed, h.seats, h.cargo, h.hull, h.tank), x, y, w, bottom, T.muted());
        } else {
            int[] gives = {part.speed, part.seats, part.cargo, part.hull, part.tank};
            String[] names = {"speed", "seats", "cargo", "hull", "tank"};
            for (int i = 0; i < gives.length; i++) {
                if (gives[i] == 0 || y + 9 > bottom) continue;
                String s = (gives[i] > 0 ? "+" : "\u2212") + Math.abs(gives[i]) + " " + Tidepool.tr("voyage.editor.stat." + names[i]);
                g.drawString(font, s, x, y, gives[i] > 0 ? Tidepool.GOOD : Tidepool.BAD_LIGHT, false);
                y += 10;
            }
            if (part.ring > 0 && y + 9 <= bottom) {
                g.drawString(font, Tidepool.tr("voyage.editor.ring", part.ring), x, y, T.dna(), false);
                y += 10;
            }
        }
        Map<String, Integer> cost = selected == Mount.HULL ? design.hull().cost : part.cost;
        boolean mine = selected == Mount.HULL ? from.hull() == design.hull() : from.has(part);
        String c = mine ? Tidepool.tr("voyage.editor.aboard") : cost.isEmpty() ? Tidepool.tr("voyage.editor.free_part") : costLine(cost).strip();
        lines(g, c, x, y + 2, w, bottom, T.muted());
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

    private static final String[] STAT_KEYS = {"speed", "seats", "cargo", "hull", "tank", "reach"};
    private static final double[] STAT_MAX = {24, 8, 54, 160, 7, 3};
    private static final int[] STAT_COLOURS = {Tidepool.SPEED, Tidepool.SOCIAL, Tidepool.SAND, Tidepool.ARMOUR, Tidepool.JUMP, Tidepool.SENSES};

    private static int[] values(ShipRules.Stats s) {
        return new int[]{s.speed(), s.seats(), s.cargo(), s.hull(), s.tank(), s.ring()};
    }

    /** The ship at a glance, above Refit: a bar for each stat, the change from the ship you have in green or red. */
    private void renderSummary(GuiGraphics g, int mouseX, int mouseY) {
        int x = rightX, w = rightW, y = summaryY;
        g.fill(x, y - 4, x + w, y - 3, 0x605FA9A6);
        int[] was = values(ShipRules.stats(from)), now = values(ShipRules.stats(design));
        int label = 0;
        for (String k : STAT_KEYS) label = Math.max(label, font.width(Tidepool.tr("voyage.editor.stat." + k)));
        label = Math.min(label + 4, w / 3);
        for (int i = 0; i < 6; i++) {
            int ry = y + i * STAT_ROW;
            String name = Tidepool.tr("voyage.editor.stat." + STAT_KEYS[i]), value = String.valueOf(now[i]);
            g.drawString(font, Tidepool.fit(font, name, label), x, ry, T.muted(), false);
            int vw = 18, bw = w - label - vw - 2;
            double a = Math.min(1, was[i] / STAT_MAX[i]), b = Math.min(1, now[i] / STAT_MAX[i]);
            T.bar(g, x + label, ry + 1, bw, a, STAT_COLOURS[i], b - a);
            g.drawString(font, value, x + w - font.width(value), ry, now[i] > was[i] ? Tidepool.GOOD : now[i] < was[i] ? Tidepool.BAD_LIGHT : T.text(), false);
            if (mouseX >= x && mouseX < x + w && mouseY >= ry - 1 && mouseY < ry - 1 + STAT_ROW)
                pendingTip = Tidepool.tr("voyage.editor.stat." + STAT_KEYS[i] + ".tip") + "\n" + Tidepool.tr("voyage.editor.stat.change", was[i], now[i]);
        }
    }

    /** Under the preview: what the refit costs against what you carry, then anything stopping it. */
    private void renderFooter(GuiGraphics g) {
        int x = prevX0, y = footerY, w = prevX1 - prevX0;
        var p = Minecraft.getInstance().player;
        Map<String, Integer> cost = cost();
        if (current().equals(from)) g.drawString(font, Tidepool.fit(font, Tidepool.tr("voyage.editor.unchanged"), w), x, y, T.muted(), false);
        else if (cost.isEmpty()) g.drawString(font, Tidepool.fit(font, Tidepool.tr("voyage.editor.free"), w), x, y, T.dna(), false);
        else {
            int cx = x;
            String lead = Tidepool.tr("voyage.editor.cost") + " ";
            g.drawString(font, lead, cx, y, T.muted(), false);
            cx += font.width(lead);
            for (Map.Entry<String, Integer> e : cost.entrySet()) {
                int have = p == null ? 0 : Vehicles.count(p, e.getKey());
                boolean ok = (p != null && p.getAbilities().instabuild) || have >= e.getValue();
                String s = e.getValue() + " " + Vehicles.itemWords(e.getKey()) + " (" + have + ")  ";
                if (cx + font.width(s) > x + w) {
                    g.drawString(font, "\u2026", cx, y, T.muted(), false);
                    break;
                }
                g.drawString(font, s, cx, y, ok ? Tidepool.GOOD : Tidepool.BAD_LIGHT, false);
                cx += font.width(s);
            }
        }
        List<String> problems = ShipRules.problems(design, found);
        boolean fresh = !note.isEmpty() && net.minecraft.Util.getMillis() - noteAt < 4000;
        String line = fresh ? note : problems.isEmpty() ? "" : problems.get(0) + (problems.size() > 1 ? "  (+" + (problems.size() - 1) + ")" : "");
        if (!line.isEmpty()) g.drawString(font, Tidepool.fit(font, line, w), x, y + 11, fresh ? T.text() : Tidepool.BAD_LIGHT, false);
    }

    // ---- pictures ---------------------------------------------------------------------------------------------

    /** A small 3D picture of a hull or a part, centred on (cx, cy); a part with no shape of its own shows its mount's letter. */
    private void thumb(GuiGraphics g, ShipPartList.Entry e, int cx, int cy, int size) {
        List<ShipMesh.Face> faces = e.hull() != null ? ShipClient.ShipRenderer.faces(e.hull()) : ShipMesh.partFaces(e.part());
        if (faces.isEmpty()) {
            String letter = e.part().slot.title.substring(0, 1);
            Tidepool.centred(g, font, letter, cx, cy - 4, T.muted(), false);
            return;
        }
        ResourceLocation tex = e.hull() != null ? ShipClient.ShipRenderer.texture(e.hull()) : ShipClient.ShipRenderer.PARTS;
        float ah = e.hull() != null ? ShipMesh.atlasHeight(e.hull()) : ShipMesh.partsHeight();
        BeltClient.thumb(g, faces, tex, ah, cx, cy, size, slotColour(design, 1), slotColour(design, 0));
    }

    // ---- input ------------------------------------------------------------------------------------------------

    private boolean inPreview(double mx, double my) {
        return mx >= pvX0 && mx < pvX1 && my >= pvTop - 2 && my < pvBottom + 4;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (paintSlot >= 0) {
            if (button == 0 && inPreview(mx, my) && picker != null && !picker.isMouseOver(mx, my)) orbiting = true;
            return orbiting;
        }
        int onBelt = beltAt(mx, my);
        if (onBelt >= 0 && button <= 1) {
            beltSlot = onBelt;
            if (button == 1) removeBelt(onBelt);
            else if (selected == Mount.BELT) {
                Tidepool.click();
                rebuildWidgets();
            } else select(Mount.BELT);
            return true;
        }
        if (!inPreview(mx, my)) return false;
        Mount m = mountAt(mx, my);
        if (m != null && button == 1 && m.slot == ShipPart.Slot.TOOL) {
            selected = m;
            removeTool(m.index);
            return true;
        }
        if (m != null && button == 0) {
            select(m);
            return true;
        }
        if (button == 0) {
            orbiting = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (orbiting) {
            turned = true;
            yaw += (float) dx * 1.2f;
            pitch = Math.max(-10, Math.min(70, pitch + (float) dy * 0.8f));
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        orbiting = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (super.mouseScrolled(mx, my, sx, sy)) return true;
        if (inPreview(mx, my)) {
            zoomTarget = (float) Math.max(0.8, Math.min(3.2, zoomTarget * (sy > 0 ? 1.12 : 1 / 1.12)));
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
        boolean typing = getFocused() instanceof EditBox box && box.isFocused();
        if (!typing && paintSlot < 0) {
            if (hasControlDown() && key == GLFW.GLFW_KEY_Z) {
                if (hasShiftDown()) redo(); else undo();
                return true;
            }
            if (hasControlDown() && key == GLFW.GLFW_KEY_Y) {
                redo();
                return true;
            }
            if ((key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE) && removable()) {
                remove();
                return true;
            }
            if (key == GLFW.GLFW_KEY_TAB) {
                step(hasShiftDown() ? -1 : 1);
                return true;
            }
        }
        return super.keyPressed(key, scan, mods);
    }
}
