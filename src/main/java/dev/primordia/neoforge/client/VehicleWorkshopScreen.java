package dev.primordia.neoforge.client;

import dev.primordia.core.civ.vehicle.Mount;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.vehicle.VehicleMesh;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.civ.vehicle.WorkshopPayloads;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The Vehicle Workshop's screen. The Parts tab picks a chassis and what sits on each of its mounts (front, deck,
 * sides, mast, rear, under); the Looks tab the two paints, the crest and up to three trims, each on an anchor. Both
 * can also be picked by clicking the markers on the turning vehicle in the middle. The right card shows what the
 * parts give, what it costs against what you carry, and anything stopping the build; looks never change a stat
 * (research 14.3). A design copies to the clipboard as a share code and pastes back from one. With a town vehicle
 * parked by the Workshop, Refit changes that vehicle instead of building a new one: same chassis, only new parts and
 * trims paid for, half the build time. Click a button to step forward, right-click to step back.
 */
public class VehicleWorkshopScreen extends Screen {
    private static final Theme T = Theme.CAMP;
    private static final int W = 560, H = 230, LEFT = 160, RIGHT = 170, MIN_PREVIEW = 96, ROW = 17;
    private static final int GOOD = 0xFF3E8E4E, BAD = 0xFFB03A3A;
    private static final List<VehiclePart> CHASSIS = List.of(VehiclePart.CART, VehiclePart.WAGON, VehiclePart.SKIFF, VehiclePart.BARGE);

    private WorkshopPayloads.Open msg;
    private VehicleDesign design;
    private final List<Integer> palette = new ArrayList<>();
    private int bookIndex = -1;
    private EditBox name;
    private boolean looksTab;
    private String note = "";
    /** The vehicle parked by the Workshop that could be refitted, and whether the screen is refitting it. */
    private VehicleDesign refitFrom;
    private boolean refitMode;

    public VehicleWorkshopScreen(WorkshopPayloads.Open msg) {
        super(Component.literal("Vehicle Workshop"));
        this.msg = msg;
        this.design = VehicleDesign.decode(msg.design()).orElse(VehicleDesign.starter(VehicleLooks.DEFAULT));
        this.refitFrom = VehicleDesign.decode(msg.refit()).orElse(null);
        palette.add(design.looks().paint());
        palette.add(design.looks().accent());
        for (DyeColor c : DyeColor.values()) palette.add(c.getTextureDiffuseColor() & 0xFFFFFF);
    }

    public BlockPos pos() {
        return msg.pos();
    }

    void refresh(WorkshopPayloads.Open m) {
        msg = m;
        refitFrom = VehicleDesign.decode(m.refit()).orElse(null);
        if (refitFrom == null) refitMode = false;
        rebuildWidgets();
    }

    /** Wider than other camp screens, to fit the vehicle between the parts and the stats; narrows on small windows. */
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

    private float yaw = 215, pitch = 24;
    private boolean dragging;
    /** Markers drawn on the preview this frame: screen x, y and what clicking does. */
    private final List<Marker> markers = new ArrayList<>();

    private record Marker(int x, int y, String letter, String label, java.util.function.IntConsumer step) {}

    // ---- choices ----------------------------------------------------------------------------------------------

    /** Parts that can go on this mount of this chassis, with null for empty. */
    private List<VehiclePart> choices(Mount m) {
        List<VehiclePart> out = new ArrayList<>();
        out.add(null);
        for (VehiclePart p : VehiclePart.values())
            if (!p.chassis() && p.domain.fits(design.chassis().domain) && p.mounts().contains(m)) out.add(p);
        return out;
    }

    private static <T> T step(List<T> list, T now, int by) {
        int i = Math.max(0, list.indexOf(now));
        return list.get(Math.floorMod(i + by, list.size()));
    }

    private void setDesign(VehicleDesign d) {
        String typed = name == null ? d.name() : name.getValue();
        design = d.withName(typed);
        rebuildWidgets();
    }

    private VehiclePart partAt(Mount m, int i) {
        List<VehiclePart> on = design.on(m);
        return i < on.size() ? on.get(i) : null;
    }

    private void stepMount(Mount m, int i, int by) {
        setDesign(design.withMount(m, i, step(choices(m), partAt(m, i), by)));
    }

    private boolean trimsFull() {
        return design.looks().trims().size() >= VehicleLooks.MAX_TRIMS;
    }

    private void stepAnchor(VehicleLooks.Anchor a, int by) {
        VehicleLooks l = design.looks();
        VehicleLooks.Trim now = l.at(a);
        List<VehicleLooks.Trim> options = now == VehicleLooks.Trim.NONE && trimsFull() ? List.of(VehicleLooks.Trim.NONE) : VehicleLooks.Trim.fitting(a);
        setDesign(design.withLooks(l.with(a, step(options, now, by))));
    }

    private static String mountLabel(Mount m, int i, int room) {
        return m.title + (room > 1 ? " " + (i + 1) : "");
    }

    // ---- layout -----------------------------------------------------------------------------------------------

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        int[] pv = previewBox(f);
        int x = f.x() + 14, y = f.y() + 29, w = LEFT - 12, half = (w - 4) / 2;

        tab(x, y, half, "Parts", !looksTab, false);
        tab(x + half + 4, y, half, "Looks", looksTab, true);
        y += 20;

        String typed = name != null ? name.getValue() : design.name();
        if (!looksTab) {
            add(x, y, w, "Chassis: " + design.chassis().title + (refitMode ? " (kept)" : ""),
                    by -> setDesign(design.withChassis(step(CHASSIS, design.chassis(), by)))).active = !refitMode;
            y += 19;
            for (Mount m : Mount.values()) {
                int room = m.room(design.chassis());
                for (int i = 0; i < room; i++) {
                    final int idx = i;
                    VehiclePart now = partAt(m, i);
                    add(x, y, w, mountLabel(m, i, room) + ": " + (now == null ? "empty" : now.title), by -> stepMount(m, idx, by));
                    y += ROW;
                }
            }
        } else {
            VehicleLooks l = design.looks();
            int third = (w - 8) / 3;
            add(x, y, third, "Paint", by -> setDesign(design.withLooks(l.withPaint(step(palette, l.paint(), by)))));
            add(x + third + 4, y, third, "Accent", by -> setDesign(design.withLooks(l.withAccent(step(palette, l.accent(), by)))));
            add(x + 2 * (third + 4), y, w - 2 * (third + 4), "Crest " + (l.crest() ? "on" : "off"), by -> setDesign(design.withLooks(l.withCrest(!l.crest()))));
            y += 19;
            for (VehicleLooks.Anchor a : VehicleLooks.Anchor.values()) {
                VehicleLooks.Trim now = l.at(a);
                boolean blocked = now == VehicleLooks.Trim.NONE && trimsFull();
                add(x, y, w, a.title + ": " + (blocked ? "(3 trims at most)" : now == VehicleLooks.Trim.NONE ? "none" : now.title), by -> stepAnchor(a, by))
                        .active = !blocked;
                y += ROW;
            }
            if (pv == null) { // no preview card: the name and codes live here instead
                y += 2;
                name = addRenderableWidget(new EditBox(font, x + 1, y + 1, w - 2, 14, Component.literal("Name")));
                y += ROW;
                codeButtons(x, y, w);
            }
        }
        if (pv != null) {
            int pw = pv[2] - pv[0];
            name = addRenderableWidget(new EditBox(font, pv[0] + 5, pv[1] + 5, pw - 10, 14, Component.literal("Name")));
            codeButtons(pv[0] + 4, pv[3] - 20, pw - 8);
        } else if (!looksTab) name = null;
        if (name != null) {
            name.setMaxLength(VehicleDesign.MAX_NAME);
            name.setValue(typed);
        } else if (!typed.equals(design.name())) design = design.withName(typed);

        int by = f.bottom() - 28;
        if (!msg.book().isEmpty()) {
            add(f.x() + 16, by, 104, bookIndex < 0 ? "From book (" + msg.book().size() + ")" : "Book " + (bookIndex + 1) + "/" + msg.book().size(), d -> {
                bookIndex = Math.floorMod(bookIndex + d, msg.book().size());
                VehicleDesign.decode(msg.book().get(bookIndex)).ifPresent(v -> {
                    if (name != null) name.setValue(v.name());
                    design = v;
                    rebuildWidgets();
                });
            });
        }
        if (refitFrom != null) {
            var toggle = addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.fit(font, refitMode ? "New build instead" : "Refit " + refitFrom.name(), 84)), b -> {
                refitMode = !refitMode;
                design = refitMode ? refitFrom : VehicleDesign.decode(msg.design()).orElse(design);
                if (name != null) name.setValue(design.name());
                rebuildWidgets();
            }, refitX(f), by, 92, Tidepool.BUTTON_H).theme(T));
            toggle.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                    "Change the vehicle parked by the Workshop: pay only for new parts and trims, and it's back in half a build time.")));
        }
        addRenderableWidget(TidepoolButton.of("Save design", b -> send(WorkshopPayloads.Action.SAVE), f.right() - 12 - 90 - 6 - 80, by, 80).theme(T));
        var build = addRenderableWidget(TidepoolButton.tide(Component.literal(refitMode ? "Refit" : "Build"), b -> {
            send(refitMode ? WorkshopPayloads.Action.REFIT : WorkshopPayloads.Action.BUILD);
            onClose();
        }).bounds(f.right() - 12 - 90, by, 90, Tidepool.BUTTON_H).theme(T).primary().build());
        build.active = refitMode ? VehicleRules.refitProblems(refitFrom, current()).isEmpty() && affordable()
                : VehicleRules.valid(current()) && msg.building().isEmpty() && affordable();
    }

    private void tab(int x, int y, int w, String label, boolean on, boolean looks) {
        var b = addRenderableWidget(TidepoolButton.of(Component.literal(label), btn -> {
            looksTab = looks;
            rebuildWidgets();
        }, x, y, w, 16).theme(T));
        if (on) b.primary();
    }

    private void codeButtons(int x, int y, int w) {
        int half = (w - 4) / 2;
        addRenderableWidget(TidepoolButton.of(Component.literal("Copy code"), b -> {
            Minecraft.getInstance().keyboardHandler.setClipboard(current().encode());
            note = "Copied. Paste it in chat or send it to a friend.";
        }, x, y, half, 16).theme(T));
        addRenderableWidget(TidepoolButton.of(Component.literal("Paste code"), b -> {
            var pasted = VehicleDesign.decode(Minecraft.getInstance().keyboardHandler.getClipboard());
            if (pasted.isEmpty()) note = "The clipboard holds no vehicle code.";
            else {
                design = pasted.get();
                if (name != null) name.setValue(design.name());
                note = "Pasted \"" + design.name() + "\".";
                rebuildWidgets();
            }
        }, x + half + 4, y, w - half - 4, 16).theme(T));
    }

    /** A button that steps forward on left click and back on right click. */
    private TidepoolButton add(int x, int y, int w, String label, java.util.function.IntConsumer step) {
        return addRenderableWidget(new TidepoolButton(x, y, w, 15, Component.literal(Tidepool.fit(font, label, w - 8)), b -> step.accept(1)) {
            @Override
            public boolean mouseClicked(double mx, double my, int button) {
                if (button == 1 && active && visible && isMouseOver(mx, my)) {
                    playDownSound(Minecraft.getInstance().getSoundManager());
                    step.accept(-1);
                    return true;
                }
                return super.mouseClicked(mx, my, button);
            }
        }.theme(T));
    }

    private VehicleDesign current() {
        return name == null ? design : design.withName(name.getValue());
    }

    private int refitX(Tidepool.Rect f) {
        return f.right() - 12 - 90 - 6 - 80 - 6 - 92;
    }

    /** What pressing Build (or Refit) takes. */
    private Map<String, Integer> cost() {
        return refitMode ? VehicleRules.refitCost(refitFrom, current()) : VehicleRules.cost(current());
    }

    private boolean affordable() {
        var p = Minecraft.getInstance().player;
        if (p == null) return false;
        if (p.getAbilities().instabuild) return true;
        for (var e : cost().entrySet()) if (Vehicles.count(p, e.getKey()) < e.getValue()) return false;
        return true;
    }

    private void send(int action) {
        PacketDistributor.sendToServer(new WorkshopPayloads.Action(msg.pos(), action, current().encode()));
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
        T.titlePlate(g, font, "Vehicle Workshop", f.cx(), f.y() + 4);
        int top = f.y() + 24, ch = f.h() - 24 - 36;
        T.card(g, f.x() + 8, top, LEFT, ch);
        int[] pv = previewBox(f);
        int rx = pv == null ? f.x() + 8 + LEFT + 6 : f.right() - 8 - RIGHT, rw = f.right() - 8 - rx;
        T.card(g, rx, top, rw, ch);
        markers.clear();
        if (pv != null) {
            T.card(g, pv[0], pv[1], pv[2] - pv[0], pv[3] - pv[1]);
            if (!dragging) yaw += partialTick * 0.6f;
            VehicleDesign d = current();
            Matrix4f m = VehiclePreview.draw(g, d, pv[0] + 3, pv[1] + 22, pv[2] - 3, pv[3] - 24, yaw, pitch);
            placeMarkers(d, m, pv);
            drawMarkers(g, mouseX, mouseY);
        }

        // Paint swatches beside their buttons.
        if (looksTab) {
            VehicleLooks l = design.looks();
            int x = f.x() + 14, y = f.y() + 29 + 20, third = (LEFT - 12 - 8) / 3;
            g.fill(x + third - 7, y + 4, x + third - 2, y + 11, 0xFF000000 | l.paint());
            g.fill(x + 2 * third + 4 - 7, y + 4, x + 2 * third + 4 - 2, y + 11, 0xFF000000 | l.accent());
        }

        VehicleDesign d = current();
        VehicleRules.Stats s = VehicleRules.stats(d);
        int x = rx + 6, y = top + 4, tw = rw - 12;
        T.heading(g, font, looksTab ? "Looks are free" : "What the parts give", x, y, tw);
        y += 14;
        if (looksTab) {
            y = line(g, "Paint, crest and trims never change a stat. Up to three trims, each on its own anchor.", x, y, tw, T.cardMuted());
            y += 2;
        }
        boolean sea = d.chassis().domain == VehiclePart.Domain.SEA;
        String speed = sea ? String.format("Speed %.0f at sea, %.0f on rivers", s.seaSpeed(), s.speed())
                : d.has(VehiclePart.LEGS) ? String.format("Speed %.1f on any ground", s.speed())
                : String.format("Speed %.0f on roads, %.0f off them", s.speed(), s.speed() / 2);
        y = line(g, speed, x, y, tw, T.cardText());
        y = line(g, "Cargo " + s.cargo() + " (" + VehicleRules.holdSlots(s.cargo()) + " slots)  Hull " + s.hull() + "  Seats " + s.seats(), x, y, tw, T.cardText());
        List<String> jobs = new ArrayList<>();
        if (s.ram()) jobs.add("opens gates");
        if (s.catapult()) jobs.add("ducks wall guards");
        if (s.bannerMast()) jobs.add("+3 loyalty a day nearby");
        for (Mount m : List.of(Mount.FRONT, Mount.SIDES))
            for (VehiclePart p : d.on(m)) if (p.plating()) jobs.add((m == Mount.FRONT ? "front" : "sides") + " armoured");
        if (s.needsPull()) jobs.add("needs a large body to pull");
        if (!jobs.isEmpty()) y = line(g, String.join(", ", jobs), x, y, tw, T.cardMuted());
        y = line(g, "Parts " + d.parts().size() + "/" + VehicleRules.slots(d.chassis()) + (refitMode
                ? ". Refit takes " + Math.max(1, VehicleRules.refitTicks(d) / 1200) + " min." : ". Builds in " + s.buildTicks() / 1200
                + " min. Upkeep 1 wealth a day."), x, y, tw, T.cardMuted());
        y += 4;

        T.heading(g, font, refitMode ? "Refit cost (new parts)" : "Cost (carry it here)", x, y, tw);
        y += 14;
        var p = Minecraft.getInstance().player;
        if (refitMode && cost().isEmpty()) y = line(g, "Nothing new to pay for.", x, y, tw, T.cardMuted());
        for (Map.Entry<String, Integer> e : cost().entrySet()) {
            int have = p == null ? 0 : Vehicles.count(p, e.getKey());
            boolean ok = (p != null && p.getAbilities().instabuild) || have >= e.getValue();
            String text = e.getValue() + " " + Vehicles.itemWords(e.getKey()) + "  (" + have + ")";
            g.drawString(font, Tidepool.fit(font, text, tw), x, y, ok ? GOOD : BAD, false);
            y += 10;
        }
        y += 4;
        for (String pr : refitMode ? VehicleRules.refitProblems(refitFrom, d) : VehicleRules.problems(d)) y = line(g, pr, x, y, tw, BAD);

        int fy = f.bottom() - 26;
        String foot = !msg.building().isEmpty()
                ? "Building \"" + msg.building() + "\": " + Math.max(1, (msg.ticksLeft() + 1199) / 1200) + " min left."
                : !note.isEmpty() ? note : msg.status();
        if (!foot.isEmpty()) {
            int fx = f.x() + 16 + (msg.book().isEmpty() ? 0 : 110);
            int fr = refitFrom != null ? refitX(f) - 6 : f.right() - 12 - 90 - 6 - 80 - 6;
            line(g, foot, fx, fy - 2, fr - fx, msg.building().isEmpty() && note.isEmpty() ? BAD : T.text());
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
        for (Marker mk : markers)
            if (Math.abs(mouseX - mk.x()) <= 5 && Math.abs(mouseY - mk.y()) <= 5)
                g.renderTooltip(font, Component.literal(mk.label()), mouseX, mouseY);
    }

    /** Puts a clickable marker on each mount (Parts) or anchor (Looks) of the turning vehicle. */
    private void placeMarkers(VehicleDesign d, Matrix4f m, int[] pv) {
        if (!looksTab) {
            for (Mount mount : Mount.values()) {
                int room = mount.room(d.chassis());
                for (int i = 0; i < room; i++) {
                    final int idx = i;
                    VehiclePart now = partAt(mount, i);
                    double[] at = VehicleMesh.mountPoint(d, mount, i);
                    mark(m, pv, at, mount.title.substring(0, 1), mountLabel(mount, i, room) + ": " + (now == null ? "empty" : now.title)
                            + " (click to change)", by -> stepMount(mount, idx, by));
                }
            }
        } else {
            for (VehicleLooks.Anchor a : VehicleLooks.Anchor.values()) {
                VehicleLooks.Trim now = d.looks().at(a);
                mark(m, pv, VehicleMesh.anchorPoint(d, a), a.title.substring(0, 1), a.title + ": " + (now == VehicleLooks.Trim.NONE ? "none" : now.title)
                        + " (click to change)", by -> stepAnchor(a, by));
            }
        }
    }

    private void mark(Matrix4f m, int[] pv, double[] at, String letter, String label, java.util.function.IntConsumer step) {
        Vector4f v = m.transform(new Vector4f((float) at[0], (float) at[1], (float) at[2], 1));
        int sx = Math.round(v.x()), sy = Math.round(v.y());
        if (sx < pv[0] + 6 || sx > pv[2] - 6 || sy < pv[1] + 22 || sy > pv[3] - 24) return;
        markers.add(new Marker(sx, sy, letter, label, step));
    }

    private void drawMarkers(GuiGraphics g, int mouseX, int mouseY) {
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        for (Marker mk : markers) {
            boolean hot = Math.abs(mouseX - mk.x()) <= 5 && Math.abs(mouseY - mk.y()) <= 5;
            int x = mk.x(), y = mk.y();
            g.fill(x - 5, y - 5, x + 6, y + 6, 0xFF2E1C10);
            g.fill(x - 4, y - 4, x + 5, y + 5, hot ? 0xFFF6E2B8 : 0xFFD9A441);
            g.drawCenteredString(font, mk.letter(), x + 1, y - 3, 0xFF2E1C10);
        }
        g.pose().popPose();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        for (Marker mk : markers)
            if (Math.abs(mx - mk.x()) <= 5 && Math.abs(my - mk.y()) <= 5 && (button == 0 || button == 1)) {
                playClick();
                mk.step().accept(button == 0 ? 1 : -1);
                return true;
            }
        if (super.mouseClicked(mx, my, button)) return true;
        int[] pv = previewBox(frame());
        if (button == 0 && pv != null && mx >= pv[0] && mx < pv[2] && my >= pv[1] + 22 && my < pv[3] - 24) {
            dragging = true;
            return true;
        }
        return false;
    }

    private void playClick() {
        Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0f));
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

    private int line(GuiGraphics g, String text, int x, int y, int w, int colour) {
        for (var ln : font.split(Component.literal(text), w)) {
            g.drawString(font, ln, x, y, colour, false);
            y += 10;
        }
        return y;
    }
}
