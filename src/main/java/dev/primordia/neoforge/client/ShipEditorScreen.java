package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipDesign;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ShipRules;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Ship Editor: the Vehicle Workshop's screen for ships ({@link EditorKit} is what the two share). The left card
 * picks the hull and what sits in the drive, tank and bay slots and on the two tool mounts; each can also be picked
 * by clicking its marker on the turning ship in the middle. The right card shows what the parts give, what the refit
 * costs against what you carry (only what is new is paid for), and anything stopping it. Hulls and parts you haven't
 * found yet are shown too, with how they are found. A design copies to the clipboard as a share code and pastes back
 * from one. Click a button to step forward, right-click to step back.
 */
public class ShipEditorScreen extends Screen {
    private static final Theme T = Theme.DRAFT;
    private static final int W = 560, H = 230, LEFT = 160, RIGHT = 170, MIN_PREVIEW = 96, ROW = 19;
    private static final int GOOD = 0xFF7FE3A0, BAD = 0xFFFF8A7A;

    private final VoyagePayloads.ShipEditor msg;
    private final ShipDesign from;
    private final Set<String> found;
    private ShipDesign design;
    private EditBox name;
    private String note = "";
    private float yaw = 215, pitch = 22;
    private boolean dragging;
    private final List<EditorKit.Marker> markers = new ArrayList<>();

    public ShipEditorScreen(VoyagePayloads.ShipEditor msg) {
        super(Component.literal(Tidepool.tr("voyage.editor.title")));
        this.msg = msg;
        this.from = ShipDesign.decode(msg.design()).orElse(ShipDesign.starter(Hull.DART));
        this.design = from;
        this.found = new HashSet<>(msg.found());
    }

    private Tidepool.Rect frame() {
        int w = Math.min(W, width - 4), h = Math.min(H, height - 4);
        return new Tidepool.Rect((width - w) / 2, (height - h) / 2, w, h);
    }

    /** The preview card, or null when the window is too narrow for it. */
    private int[] previewBox(Tidepool.Rect f) {
        int x0 = f.x() + 8 + LEFT + 6, x1 = f.right() - 8 - RIGHT - 6;
        if (x1 - x0 < MIN_PREVIEW) return null;
        return new int[]{x0, f.y() + 24, x1, f.bottom() - 36};
    }

    // ---- choices ----------------------------------------------------------------------------------------------

    private void setDesign(ShipDesign d) {
        String typed = name == null ? d.name() : name.getValue();
        // A name still the old hull's follows the hull; one the player typed stays.
        design = typed.equals(design.hull().title) ? d.withName(d.hull().title) : d.withName(typed);
        if (name != null) name.setValue(design.name());
        note = "";
        rebuildWidgets();
    }

    private void stepSlot(ShipPart.Slot slot, int by) {
        ShipPart now = switch (slot) {
            case DRIVE -> design.drive();
            case TANK -> design.tank();
            default -> design.bay();
        };
        setDesign(design.with(EditorKit.step(ShipPart.of(slot), now, by)));
    }

    /** A tool mount steps through empty and every tool the other mount doesn't hold. */
    private void stepTool(int mount, int by) {
        List<ShipPart> options = new ArrayList<>();
        options.add(null);
        ShipPart other = design.tool(1 - mount);
        for (ShipPart p : ShipPart.of(ShipPart.Slot.TOOL)) if (p != other) options.add(p);
        ShipPart next = EditorKit.step(options, design.tool(mount), by);
        setDesign(design.withTool(mount, next)); // emptying the first mount slides the second tool into it
    }

    private String locked(String unlock) {
        return unlock.isEmpty() || found.contains(unlock) ? "" : " " + Tidepool.tr("voyage.editor.locked");
    }

    private String toolLabel(int mount) {
        ShipPart t = design.tool(mount);
        return Tidepool.tr("voyage.editor.tool", mount + 1) + ": " + (t == null ? Tidepool.tr("voyage.editor.empty") : t.title + locked(t.unlock));
    }

    // ---- layout -----------------------------------------------------------------------------------------------

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        int[] pv = previewBox(f);
        int x = f.x() + 14, y = f.y() + 30, w = LEFT - 12;
        String typed = name != null ? name.getValue() : design.name();

        add(x, y, w, Tidepool.tr("voyage.editor.hull") + ": " + design.hull().title + locked(ShipRules.unlock(design.hull())),
                by -> setDesign(design.withHull(EditorKit.step(Arrays.asList(Hull.values()), design.hull(), by))));
        y += ROW;
        for (ShipPart.Slot slot : List.of(ShipPart.Slot.DRIVE, ShipPart.Slot.TANK, ShipPart.Slot.BAY)) {
            ShipPart now = slot == ShipPart.Slot.DRIVE ? design.drive() : slot == ShipPart.Slot.TANK ? design.tank() : design.bay();
            add(x, y, w, slot.title + ": " + now.title + locked(now.unlock), by -> stepSlot(slot, by))
                    .setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(now.description)));
            y += ROW;
        }
        for (int i = 0; i < ShipPart.TOOL_MOUNTS; i++) {
            final int mount = i;
            var b = add(x, y, w, toolLabel(i), by -> stepTool(mount, by));
            if (design.tool(i) != null) b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(design.tool(i).description)));
            y += ROW;
        }
        if (pv != null) {
            int pw = pv[2] - pv[0];
            name = addRenderableWidget(new EditBox(font, pv[0] + 5, pv[1] + 5, pw - 10, 14, Component.literal(Tidepool.tr("voyage.editor.name"))));
            codeButtons(pv[0] + 4, pv[3] - 20, pw - 8);
        } else {
            y += 2;
            name = addRenderableWidget(new EditBox(font, x + 1, y + 1, w - 2, 14, Component.literal(Tidepool.tr("voyage.editor.name"))));
            codeButtons(x, y + ROW, w);
        }
        name.setMaxLength(ShipDesign.MAX_NAME);
        name.setValue(typed);

        int by = f.bottom() - 28;
        addRenderableWidget(TidepoolButton.of(Tidepool.tr("voyage.editor.close"), b -> onClose(), f.right() - 12 - 90 - 6 - 80, by, 80).theme(T));
        var refit = addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("voyage.editor.refit")), b -> {
            PacketDistributor.sendToServer(new VoyagePayloads.Refit(msg.pos(), current().encode()));
            onClose();
        }).bounds(f.right() - 12 - 90, by, 90, Tidepool.BUTTON_H).theme(T).primary().build());
        refit.active = !current().equals(from) && ShipRules.valid(current(), found) && affordable();
    }

    private void codeButtons(int x, int y, int w) {
        int half = (w - 4) / 2;
        addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("voyage.editor.copy")), b -> {
            Minecraft.getInstance().keyboardHandler.setClipboard(current().encode());
            note = Tidepool.tr("voyage.editor.copied");
        }, x, y, half, 16).theme(T));
        addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("voyage.editor.paste")), b -> {
            var pasted = ShipDesign.decode(Minecraft.getInstance().keyboardHandler.getClipboard());
            if (pasted.isEmpty()) note = Tidepool.tr("voyage.editor.no_code");
            else {
                design = pasted.get();
                if (name != null) name.setValue(design.name());
                rebuildWidgets();
                note = Tidepool.tr("voyage.editor.pasted", design.name());
            }
        }, x + half + 4, y, w - half - 4, 16).theme(T));
    }

    private TidepoolButton add(int x, int y, int w, String label, java.util.function.IntConsumer step) {
        return addRenderableWidget(EditorKit.stepButton(font, T, x, y, w, label, step));
    }

    private ShipDesign current() {
        return name == null ? design : design.withName(name.getValue());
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

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, Tidepool.tr("voyage.editor.title"), f.cx(), f.y() + 4);
        int top = f.y() + 24, ch = f.h() - 24 - 36;
        T.card(g, f.x() + 8, top, LEFT, ch);
        int[] pv = previewBox(f);
        int rx = pv == null ? f.x() + 8 + LEFT + 6 : f.right() - 8 - RIGHT, rw = f.right() - 8 - rx;
        T.card(g, rx, top, rw, ch);
        ShipDesign d = current();
        markers.clear();
        if (pv != null) {
            T.card(g, pv[0], pv[1], pv[2] - pv[0], pv[3] - pv[1]);
            if (!dragging) yaw += partialTick * 0.6f;
            Matrix4f m = ShipPreview.draw(g, d, pv[0] + 3, pv[1] + 22, pv[2] - 3, pv[3] - 24, yaw, pitch,
                    ShipClient.speciesPaint(Minecraft.getInstance().player));
            placeMarkers(d, m, pv);
            EditorKit.drawMarkers(g, font, markers, mouseX, mouseY);
        }

        ShipRules.Stats s = ShipRules.stats(d), was = ShipRules.stats(from);
        int x = rx + 6, y = top + 4, tw = rw - 12;
        T.heading(g, font, Tidepool.tr("voyage.editor.gives"), x, y, tw);
        y += 14;
        y = stat(g, Tidepool.tr("voyage.editor.speed", s.speed()), s.speed() - was.speed(), x, y, tw);
        y = stat(g, Tidepool.tr("voyage.editor.seats", s.seats()), s.seats() - was.seats(), x, y, tw);
        y = stat(g, s.cargo() == 0 ? Tidepool.tr("voyage.editor.no_cargo") : Tidepool.tr("voyage.editor.cargo", s.rows() * 9), s.cargo() - was.cargo(), x, y, tw);
        y = stat(g, Tidepool.tr("voyage.editor.hull_points", s.hull()), s.hull() - was.hull(), x, y, tw);
        y = stat(g, Tidepool.tr("voyage.editor.tank", s.tank(), Math.min(msg.fuel(), s.tank())), s.tank() - was.tank(), x, y, tw);
        y = stat(g, Tidepool.tr("voyage.editor.ring", s.ring()), s.ring() - was.ring(), x, y, tw);
        for (ShipPart t : d.tools()) y = EditorKit.line(g, font, t.title + ": " + t.description, x, y, tw, T.cardMuted());
        y += 4;

        T.heading(g, font, Tidepool.tr("voyage.editor.cost"), x, y, tw);
        y += 14;
        var p = Minecraft.getInstance().player;
        if (cost().isEmpty()) y = EditorKit.line(g, font, Tidepool.tr(d.equals(from) ? "voyage.editor.unchanged" : "voyage.editor.free"), x, y, tw, T.cardMuted());
        for (Map.Entry<String, Integer> e : cost().entrySet()) {
            int have = p == null ? 0 : Vehicles.count(p, e.getKey());
            boolean ok = (p != null && p.getAbilities().instabuild) || have >= e.getValue();
            g.drawString(font, Tidepool.fit(font, e.getValue() + " " + Vehicles.itemWords(e.getKey()) + "  (" + have + ")", tw), x, y, ok ? GOOD : BAD, false);
            y += 10;
        }
        y += 4;
        for (String pr : ShipRules.problems(d, found)) y = EditorKit.line(g, font, pr, x, y, tw, BAD);

        if (!note.isEmpty()) EditorKit.line(g, font, note, f.x() + 16, f.bottom() - 28, f.right() - 12 - 90 - 6 - 80 - 6 - f.x() - 16, T.text());
        else EditorKit.line(g, font, Tidepool.tr("voyage.editor.foot"), f.x() + 16, f.bottom() - 28, f.right() - 12 - 90 - 6 - 80 - 6 - f.x() - 16, T.muted());
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
        for (EditorKit.Marker mk : markers) if (mk.under(mouseX, mouseY)) g.renderTooltip(font, Component.literal(mk.label()), mouseX, mouseY);
    }

    /** A stat line, with how it differs from the ship as it is now. */
    private int stat(GuiGraphics g, String text, int change, int x, int y, int tw) {
        g.drawString(font, Tidepool.fit(font, text, tw - 26), x, y, T.cardText(), false);
        if (change != 0) {
            String c = (change > 0 ? "+" : "") + change;
            g.drawString(font, c, x + tw - font.width(c), y, change > 0 ? GOOD : BAD, false);
        }
        return y + 10;
    }

    /** Puts a clickable marker on the hull for each slot and tool mount. */
    private void placeMarkers(ShipDesign d, Matrix4f m, int[] pv) {
        String click = " " + Tidepool.tr("voyage.editor.click");
        mark(m, pv, ShipMesh.slotPoint(d.hull(), ShipPart.Slot.DRIVE, 0), "D", "Drive: " + d.drive().title + click, by -> stepSlot(ShipPart.Slot.DRIVE, by));
        mark(m, pv, ShipMesh.slotPoint(d.hull(), ShipPart.Slot.TANK, 0), "T", "Tank: " + d.tank().title + click, by -> stepSlot(ShipPart.Slot.TANK, by));
        mark(m, pv, ShipMesh.slotPoint(d.hull(), ShipPart.Slot.BAY, 0), "B", "Bay: " + d.bay().title + click, by -> stepSlot(ShipPart.Slot.BAY, by));
        for (int i = 0; i < ShipPart.TOOL_MOUNTS; i++) {
            final int mount = i;
            mark(m, pv, ShipMesh.slotPoint(d.hull(), ShipPart.Slot.TOOL, i), String.valueOf(i + 1), toolLabel(i) + click, by -> stepTool(mount, by));
        }
    }

    private void mark(Matrix4f m, int[] pv, double[] at, String letter, String label, java.util.function.IntConsumer step) {
        Vector4f v = m.transform(new Vector4f((float) at[0], (float) at[1], (float) at[2], 1));
        int sx = Math.round(v.x()), sy = Math.round(v.y());
        if (sx < pv[0] + 6 || sx > pv[2] - 6 || sy < pv[1] + 22 || sy > pv[3] - 24) return;
        markers.add(new EditorKit.Marker(sx, sy, letter, label, step));
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (EditorKit.clickMarker(markers, mx, my, button)) return true;
        if (super.mouseClicked(mx, my, button)) return true;
        int[] pv = previewBox(frame());
        if (button == 0 && pv != null && mx >= pv[0] && mx < pv[2] && my >= pv[1] + 22 && my < pv[3] - 24) {
            dragging = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging) {
            yaw += (float) dx * 1.5f;
            pitch = Math.max(0, Math.min(60, pitch + (float) dy));
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = false;
        return super.mouseReleased(mx, my, button);
    }
}
