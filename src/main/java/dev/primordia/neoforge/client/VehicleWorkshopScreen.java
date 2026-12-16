package dev.primordia.neoforge.client;

import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The Vehicle Workshop's screen: pick a chassis, fill its slots with parts, then the looks (two paints, crest, trim)
 * and a name. The middle card shows the vehicle as it will be built, turning slowly (drag to turn it). The right card shows the stats the parts give, what it costs against what you carry, and anything
 * stopping the build. Looks never change a stat (research 14.3). Click a button to step forward, right-click to step
 * back.
 */
public class VehicleWorkshopScreen extends Screen {
    private static final Theme T = Theme.CAMP;
    private static final int W = 560, H = 230, LEFT = 188, RIGHT = 194, MIN_PREVIEW = 96;
    private static final int GOOD = 0xFF3E8E4E, BAD = 0xFFB03A3A;
    private static final List<VehiclePart> CHASSIS = List.of(VehiclePart.CART, VehiclePart.WAGON, VehiclePart.SKIFF, VehiclePart.BARGE);

    private WorkshopPayloads.Open msg;
    private VehicleDesign design;
    private final List<Integer> palette = new ArrayList<>();
    private int bookIndex = -1;
    private EditBox name;

    public VehicleWorkshopScreen(WorkshopPayloads.Open msg) {
        super(Component.literal("Vehicle Workshop"));
        this.msg = msg;
        this.design = VehicleDesign.decode(msg.design()).orElse(VehicleDesign.starter(VehicleLooks.DEFAULT));
        palette.add(design.looks().paint());
        palette.add(design.looks().accent());
        for (DyeColor c : DyeColor.values()) palette.add(c.getTextureDiffuseColor() & 0xFFFFFF);
    }

    public BlockPos pos() {
        return msg.pos();
    }

    void refresh(WorkshopPayloads.Open m) {
        msg = m;
        rebuildWidgets();
    }

    /** Wider than other camp screens, to fit the vehicle between the parts and the stats; narrows on small windows. */
    private Tidepool.Rect frame() {
        int w = Math.min(W, width - 4), h = Math.min(H, height - 4);
        return new Tidepool.Rect((width - w) / 2, (height - h) / 2, w, h);
    }

    /** The preview's box, or null when the window is too narrow for it. */
    private int[] previewBox(Tidepool.Rect f) {
        int x0 = f.x() + 8 + LEFT + 6, x1 = f.right() - 8 - RIGHT - 6;
        if (x1 - x0 < MIN_PREVIEW) return null;
        return new int[]{x0, f.y() + 24, x1, f.bottom() - 36};
    }

    private float yaw = 215, pitch = 24;
    private boolean dragging;

    /** Parts that can go in a slot of this chassis, with null for an empty slot. */
    private List<VehiclePart> choices() {
        List<VehiclePart> out = new ArrayList<>();
        out.add(null);
        for (VehiclePart p : VehiclePart.values()) if (!p.chassis() && p.domain.fits(design.chassis().domain)) out.add(p);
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

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        int x = f.x() + 16, y = f.y() + 30, w = 172, rowH = 18;

        add(x, y, w, "Chassis: " + design.chassis().title, by -> setDesign(design.withChassis(step(CHASSIS, design.chassis(), by))));
        y += rowH + 2;
        int slots = VehicleRules.slots(design.chassis());
        for (int i = 0; i < slots; i++) {
            final int slot = i;
            VehiclePart now = i < design.parts().size() ? design.parts().get(i) : null;
            add(x, y, w, "Slot " + (i + 1) + ": " + (now == null ? "empty" : now.title), by -> {
                List<VehiclePart> parts = new ArrayList<>(design.parts());
                VehiclePart next = step(choices(), now, by);
                if (slot < parts.size()) {
                    if (next == null) parts.remove(slot);
                    else parts.set(slot, next);
                } else if (next != null) parts.add(next);
                setDesign(design.withParts(parts));
            });
            y += rowH;
        }
        y += 4;
        VehicleLooks l = design.looks();
        int half = (w - 4) / 2;
        add(x, y, half, "Paint", by -> setDesign(design.withLooks(new VehicleLooks(step(palette, l.paint(), by), l.accent(), l.crest(), l.trim()))));
        add(x + half + 4, y, half, "Accent", by -> setDesign(design.withLooks(new VehicleLooks(l.paint(), step(palette, l.accent(), by), l.crest(), l.trim()))));
        y += rowH;
        add(x, y, half, "Crest: " + (l.crest() ? "on" : "off"), by -> setDesign(design.withLooks(new VehicleLooks(l.paint(), l.accent(), !l.crest(), l.trim()))));
        add(x + half + 4, y, half, "Trim: " + l.trim().title, by -> setDesign(design.withLooks(new VehicleLooks(l.paint(), l.accent(), l.crest(),
                step(List.of(VehicleLooks.Trim.values()), l.trim(), by)))));
        y += rowH + 4;
        String typed = name != null ? name.getValue() : design.name();
        name = addRenderableWidget(new EditBox(font, x + 1, y + 1, w - 2, 14, Component.literal("Name")));
        name.setMaxLength(VehicleDesign.MAX_NAME);
        name.setValue(typed);

        int by = f.bottom() - 28;
        if (!msg.book().isEmpty()) {
            add(f.x() + 16, by, 110, bookIndex < 0 ? "From book (" + msg.book().size() + ")" : "Book " + (bookIndex + 1) + "/" + msg.book().size(), d -> {
                bookIndex = Math.floorMod(bookIndex + d, msg.book().size());
                VehicleDesign.decode(msg.book().get(bookIndex)).ifPresent(v -> {
                    name.setValue(v.name());
                    design = v;
                    rebuildWidgets();
                });
            });
        }
        addRenderableWidget(TidepoolButton.of("Save design", b -> send(WorkshopPayloads.Action.SAVE), f.right() - 12 - 90 - 6 - 80, by, 80).theme(T));
        var build = addRenderableWidget(TidepoolButton.tide(Component.literal("Build"), b -> {
            send(WorkshopPayloads.Action.BUILD);
            onClose();
        }).bounds(f.right() - 12 - 90, by, 90, Tidepool.BUTTON_H).theme(T).primary().build());
        build.active = VehicleRules.valid(current()) && msg.building().isEmpty() && affordable();
    }

    /** A button that steps forward on left click and back on right click. */
    private void add(int x, int y, int w, String label, java.util.function.IntConsumer step) {
        addRenderableWidget(new TidepoolButton(x, y, w, 16, Component.literal(Tidepool.fit(font, label, w - 8)), b -> step.accept(1)) {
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

    private boolean affordable() {
        var p = Minecraft.getInstance().player;
        if (p == null) return false;
        if (p.getAbilities().instabuild) return true;
        for (var e : VehicleRules.cost(current()).entrySet()) if (Vehicles.count(p, e.getKey()) < e.getValue()) return false;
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

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, "Vehicle Workshop", f.cx(), f.y() + 4);
        int top = f.y() + 24;
        T.card(g, f.x() + 8, top, LEFT, f.h() - 24 - 36);
        int[] pv = previewBox(f);
        int rx = pv == null ? f.x() + 8 + LEFT + 6 : f.right() - 8 - RIGHT, rw = f.right() - 8 - rx;
        T.card(g, rx, top, rw, f.h() - 24 - 36);
        if (pv != null) {
            T.card(g, pv[0], pv[1], pv[2] - pv[0], pv[3] - pv[1]);
            if (!dragging) yaw += partialTick * 0.6f;
            VehiclePreview.draw(g, current(), pv[0] + 3, pv[1] + 3, pv[2] - 3, pv[3] - 3, yaw, pitch);
            g.drawCenteredString(font, Component.literal("Drag to turn"), (pv[0] + pv[2]) / 2, pv[3] - 12, T.cardMuted());
        }

        // Paint swatches beside their buttons.
        VehicleLooks l = design.looks();
        int slots = VehicleRules.slots(design.chassis());
        int sy = f.y() + 30 + 20 + slots * 18 + 4;
        int half = (172 - 4) / 2;
        g.fill(f.x() + 16 + half - 12, sy + 4, f.x() + 16 + half - 4, sy + 12, 0xFF000000 | l.paint());
        g.fill(f.x() + 16 + 2 * half - 8, sy + 4, f.x() + 16 + 2 * half, sy + 12, 0xFF000000 | l.accent());

        VehicleDesign d = current();
        VehicleRules.Stats s = VehicleRules.stats(d);
        int x = rx + 6, y = top + 4, tw = rw - 12;
        T.heading(g, font, "What the parts give", x, y, tw);
        y += 14;
        boolean sea = d.chassis().domain == VehiclePart.Domain.SEA;
        String speed = sea ? String.format("Speed %.0f at sea, %.0f on rivers", s.seaSpeed(), s.speed())
                : d.has(VehiclePart.LEGS) ? String.format("Speed %.1f on any ground", s.speed())
                : String.format("Speed %.0f on roads, %.0f off them", s.speed(), s.speed() / 2);
        y = line(g, speed, x, y, tw, T.cardText());
        y = line(g, "Cargo " + s.cargo() + " (" + VehicleRules.holdSlots(s.cargo()) + " slots)   Hull " + s.hull() + "   Seats " + s.seats(), x, y, tw, T.cardText());
        List<String> jobs = new ArrayList<>();
        if (s.ram()) jobs.add("opens gates");
        if (s.catapult()) jobs.add("ducks wall guards");
        if (s.bannerMast()) jobs.add("+3 loyalty a day nearby");
        if (s.needsPull()) jobs.add("needs a large body to pull");
        if (!jobs.isEmpty()) y = line(g, String.join(", ", jobs), x, y, tw, T.cardMuted());
        y = line(g, "Builds in " + s.buildTicks() / 1200 + " minutes. Upkeep 1 wealth a day.", x, y, tw, T.cardMuted());
        y += 4;

        T.heading(g, font, "Cost (carry it here)", x, y, tw);
        y += 14;
        var p = Minecraft.getInstance().player;
        for (Map.Entry<String, Integer> e : VehicleRules.cost(d).entrySet()) {
            int have = p == null ? 0 : Vehicles.count(p, e.getKey());
            boolean ok = (p != null && p.getAbilities().instabuild) || have >= e.getValue();
            String text = e.getValue() + " " + Vehicles.itemWords(e.getKey()) + "  (" + have + ")";
            g.drawString(font, Tidepool.fit(font, text, tw), x, y, ok ? GOOD : BAD, false);
            y += 10;
        }
        y += 4;
        List<String> problems = VehicleRules.problems(d);
        for (String pr : problems) y = line(g, pr, x, y, tw, BAD);

        int fy = f.bottom() - 26;
        String foot = !msg.building().isEmpty()
                ? "Building \"" + msg.building() + "\": " + Math.max(1, (msg.ticksLeft() + 1199) / 1200) + " min left."
                : msg.status();
        if (!foot.isEmpty()) {
            int fx = f.x() + 16 + (msg.book().isEmpty() ? 0 : 116);
            line(g, foot, fx, fy - 2, f.right() - 12 - 90 - 6 - 80 - 6 - fx, msg.building().isEmpty() ? BAD : T.text());
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int[] pv = previewBox(frame());
        if (button == 0 && pv != null && mx >= pv[0] && mx < pv[2] && my >= pv[1] && my < pv[3]) {
            dragging = true;
            return true;
        }
        return super.mouseClicked(mx, my, button);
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
