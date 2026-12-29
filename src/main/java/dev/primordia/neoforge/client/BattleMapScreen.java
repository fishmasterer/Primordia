package dev.primordia.neoforge.client;

import dev.primordia.core.battle.Shape;
import dev.primordia.core.field.FieldCommand;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.FieldGroupsPayload;
import dev.primordia.neoforge.network.FieldOrderPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;

/**
 * The battlefield from above (docs/battlefields.md, "The map"). The same clicks, numbers and letters as with the orders key held, at any
 * distance. The battle goes on meanwhile.
 */
public class BattleMapScreen extends Screen implements Slides {
    /** GUI pixels a drag has to be before it draws a line. */
    private static final double DRAWN = 5;

    private int size, left, top;
    /** Where a drag began, on the map. */
    @Nullable private double[] from;

    public BattleMapScreen() {
        super(Component.translatable("primordia.ui.battle.map.title"));
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        g.fill(0, 0, width, height, 0x60070D10);
    }

    @Override
    protected void init() {
        font = Tidepool.font();
        double unit = width / Fine.from(width);
        size = Math.min(height - 42 - (int) Math.ceil((BattleOrdersClient.BRIEF + 14) * unit), width - 20);
        left = (width - size) / 2;
        top = 42; // under the bars of the two armies
    }

    @Override
    public void tick() {
        if (!BattleOrdersClient.on()) onClose();
    }

    private boolean on(double x, double y) {
        return FieldMapView.known() && x >= left && y >= top && x < left + size && y < top + size;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (BattleOrdersClient.pickAt(width, height, x, y)) return true;
        if (!on(x, y)) return super.mouseClicked(x, y, button);
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) from = new double[]{x, y};
        else if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            FieldGroupsPayload.Foe foe = FieldMapView.foe(x - left, y - top, size);
            double[] at = FieldMapView.world(x - left, y - top, size);
            BattleOrdersClient.send(new FieldOrderPayload(foe == null ? FieldCommand.Say.FACE : FieldCommand.Say.ATTACK_GROUP, BattleOrdersClient.picked(), at[0], at[1], 0, 0, 0, Shape.LINE, foe == null ? -1 : foe.id()));
        }
        return true;
    }

    @Override
    public dev.primordia.core.phone.Finger.Slide slide(double x, double y, double dx, double dy) {
        return on(x, y) ? dev.primordia.core.phone.Finger.Slide.DRAG : dev.primordia.core.phone.Finger.Slide.NONE;
    }


    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT || from == null) return super.mouseReleased(x, y, button);
        double[] a = FieldMapView.world(from[0] - left, from[1] - top, size), b = FieldMapView.world(Mth.clamp(x, left, left + size - 1) - left, Mth.clamp(y, top, top + size - 1) - top, size);
        double[] face = face(a, b);
        boolean drawn = Math.hypot(x - from[0], y - from[1]) >= DRAWN;
        double wide = drawn ? Mth.clamp(Math.hypot(b[0] - a[0], b[1] - a[1]), FieldCommand.NARROW, FieldCommand.WIDEST) : 0;
        BattleOrdersClient.send(new FieldOrderPayload(FieldCommand.Say.GO, BattleOrdersClient.picked(), drawn ? (a[0] + b[0]) / 2 : a[0], drawn ? (a[1] + b[1]) / 2 : a[1], (float) face[0], (float) face[1], (float) wide, Shape.LINE, -1));
        from = null;
        return true;
    }

    /** Which way those sent there face: across a drawn line, or on the way they come, and in both cases away from where they are now. */
    private static double[] face(double[] a, double[] b) {
        double gx = 0, gz = 0, n = 0;
        for (FieldGroupsPayload.Row r : BattleOrdersClient.chosen()) {
            double[] at = FieldMapView.place(r);
            gx += at[0] * r.count();
            gz += at[1] * r.count();
            n += r.count();
        }
        double mx = (a[0] + b[0]) / 2, mz = (a[1] + b[1]) / 2, ox = n == 0 ? 0 : mx - gx / n, oz = n == 0 ? 1 : mz - gz / n, d = Math.hypot(b[0] - a[0], b[1] - a[1]);
        double fx = d < 1 ? ox : -(b[1] - a[1]), fz = d < 1 ? oz : b[0] - a[0], l = Math.hypot(fx, fz);
        if (l < 0.01) return new double[]{0, 1};
        int turn = fx * ox + fz * oz < 0 ? -1 : 1;
        return new double[]{turn * fx / l, turn * fz / l};
    }

    @Override
    public boolean mouseScrolled(double x, double y, double across, double down) {
        if (down != 0) BattleOrdersClient.turn(down);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (DeepClient.MAP.matches(key, scan)) {
            onClose();
            return true;
        }
        if (key == GLFW.GLFW_KEY_F) {
            BattleOrdersClient.give(FieldCommand.Say.FALL_BACK);
            return true;
        }
        return key != GLFW.GLFW_KEY_ESCAPE && BattleOrdersClient.press(key) || super.keyPressed(key, scan, modifiers);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        FieldMapView.large(g, left, top, size);
        if (!FieldMapView.known()) Tidepool.centred(g, font, Tidepool.tr("battle.map.none"), width / 2, height / 2, Tidepool.MUTED, true);
        if (from != null) line(g, from[0], from[1], mouseX, mouseY);
        try (Fine f = Fine.open(g)) {
            f.say(Component.translatable("primordia.ui.battle.map.hint"), f.w / 2, Fine.from(top + size) + 3, 0xFFFAEA, 0.5);
            BattleOrdersClient.brief(f);
        }
    }

    private static void line(GuiGraphics g, double x, double y, double tx, double ty) {
        int n = (int) Math.max(1, Math.max(Math.abs(tx - x), Math.abs(ty - y)));
        for (int i = 0; i <= n; i++) {
            int px = (int) Math.round(x + (tx - x) * i / n), py = (int) Math.round(y + (ty - y) * i / n);
            g.fill(px, py, px + 2, py + 2, 0xFFFFD65A);
        }
    }
}
