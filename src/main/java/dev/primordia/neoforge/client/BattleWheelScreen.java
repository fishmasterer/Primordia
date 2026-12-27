package dev.primordia.neoforge.client;

import dev.primordia.core.battle.Plan;
import dev.primordia.core.battle.Shape;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.civ.war.WhistleRules;
import dev.primordia.core.field.FieldCommand;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.FieldGroupsPayload;
import dev.primordia.neoforge.network.FieldOrderPayload;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The order wheel of a battle (docs/battlefields.md, "Orders"), for the orders that have no key. The inner ring picks who: everyone, one sort of troop,
 * or the captains, whose orders are plans. The outer ring is what to tell them, and is given when the button that opened it is let go, or on a click.
 * A controller has only this, so there it holds the orders with a place too, given where the player looks.
 */
public class BattleWheelScreen extends Screen implements PadWheel {
    private static final int INNER = 36, OUTER = 78, DEAD = 14, SPLIT = 56, DISC = OUTER + 16;
    private static final int DISC_INK = 0x70070D10, LABEL = 0xA0070D10, ON_INK = 0xFF20180A;
    private static final float PUSH = 0.5f;
    /** A shorter press leaves the wheel open for clicks. */
    private static final long TAP_MILLIS = 250;

    /** Who is told: {@code bits} sorts of troop, or with 0 the captains. */
    private record Who(int bits, String name, String mark) {}

    /** What they are told: a word, or for the captains the number of a plan. */
    private record What(FieldCommand.Say say, int plan, String name) {}

    private final long opened = Util.getMillis();
    private final boolean pad;
    private final List<Who> who = new ArrayList<>();
    /** Which of them is picked, or -1 for the groups picked by key before. */
    private int at = -1, order = -1, pushes;
    private double lastX = Double.NaN, lastY;
    private boolean stick, pushed;

    public BattleWheelScreen(boolean pad) {
        super(Component.translatable("key.primordia.orders"));
        this.pad = pad;
        who.add(new Who(FieldCommand.ALL, Tidepool.tr("battle.wheel.all"), "0"));
        for (Troop.Group s : BattleOrdersClient.groups().stream().map(FieldGroupsPayload.Row::sort).distinct().sorted().toList())
            who.add(new Who(1 << s.ordinal(), Tidepool.tr("battle.group." + s.name().toLowerCase(Locale.ROOT)), String.valueOf(s.ordinal() + 1)));
        who.add(new Who(0, Tidepool.tr("battle.wheel.plans"), ""));
        for (int i = 0; i < who.size(); i++) if (who.get(i).bits == BattleOrdersClient.picked()) at = i;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {} // you still see the field

    @Override
    protected void init() {
        font = Tidepool.font();
    }

    @Override
    public void tick() {
        if (!BattleOrdersClient.on()) onClose();
    }

    private boolean plans() {
        return at >= 0 && who.get(at).bits == 0;
    }

    private List<What> orders() {
        List<What> out = new ArrayList<>();
        if (plans()) {
            for (int i = 0; i < FieldCommand.PLANS.size(); i++) out.add(new What(FieldCommand.Say.PLAN, i, name(FieldCommand.PLANS.get(i))));
            out.add(new What(FieldCommand.Say.PLAN, -1, Tidepool.tr("battle.plan.own")));
            return out;
        }
        if (pad) {
            out.add(word(FieldCommand.Say.GO));
            out.add(word(FieldCommand.Say.ATTACK));
        }
        if (BattleHud.forming()) out.add(word(FieldCommand.Say.HORN));
        for (FieldCommand.Say s : List.of(FieldCommand.Say.ADVANCE, FieldCommand.Say.CHARGE, FieldCommand.Say.ROUND_RIGHT, FieldCommand.Say.RESERVE, FieldCommand.Say.HOLD, FieldCommand.Say.FALL_BACK,
                FieldCommand.Say.FOLLOW, FieldCommand.Say.SHOTS, FieldCommand.Say.OWN_CALL, FieldCommand.Say.ROUND_LEFT)) out.add(word(s));
        if (pad) {
            out.add(word(FieldCommand.Say.SHAPE));
            out.add(word(FieldCommand.Say.RETREAT));
        }
        return out;
    }

    private static What word(FieldCommand.Say say) {
        return new What(say, -1, Tidepool.tr("battle.order." + say.name().toLowerCase(Locale.ROOT)));
    }

    private static String name(Plan p) {
        return Tidepool.tr("battle.plan." + p.name().toLowerCase(Locale.ROOT));
    }

    // ---- pointing -----------------------------------------------------------------------------------------------------

    private void point(double mouseX, double mouseY) {
        boolean first = Double.isNaN(lastX);
        if (!first && Math.abs(mouseX - lastX) <= 2 && Math.abs(mouseY - lastY) <= 2) return;
        lastX = mouseX;
        lastY = mouseY;
        if (first && stick) return;
        stick = false;
        double dx = mouseX - width / 2.0, dy = mouseY - height / 2.0, far = Math.hypot(dx, dy);
        order = -1;
        if (far >= SPLIT) order = WhistleRules.wedge(dx, dy, orders().size(), DEAD);
        else if (far >= DEAD) at = WhistleRules.wedge(dx, dy, who.size(), DEAD);
    }

    @Override
    public void padAim(float x, float y) {
        if (x * x + y * y < PUSH * PUSH) {
            pushed = false; // sprung back: what was pointed at stays
            return;
        }
        if (!pushed) pushes++;
        pushed = stick = true;
        if (pushes == 1) at = WhistleRules.wedge(x * 100, y * 100, who.size(), DEAD);
        else order = WhistleRules.wedge(x * 100, y * 100, orders().size(), DEAD);
    }

    /** For pictures: shows the plans. */
    void padPlans() {
        at = who.size() - 1;
        order = -1;
    }

    @Override
    public void padConfirm() {
        give();
    }

    /** Nothing pointed at and let go at once: it stays open, to be clicked. */
    private boolean letGo() {
        if (order < 0 && Util.getMillis() - opened <= TAP_MILLIS) return true;
        give();
        return true;
    }

    @Override
    public boolean keyReleased(int key, int scan, int modifiers) {
        return key == GLFW.GLFW_KEY_TAB ? letGo() : super.keyReleased(key, scan, modifiers);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        return key == GLFW.GLFW_KEY_TAB || super.keyPressed(key, scan, modifiers); // no widgets to go through
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        return button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE ? letGo() : super.mouseReleased(x, y, button);
    }

    /** A click on the inner ring only picks who; on the outer one it gives the order. */
    @Override
    public boolean mouseClicked(double x, double y, int button) {
        lastX = x + 100;
        point(x, y);
        if (order >= 0) give();
        return true;
    }

    private void give() {
        if (at >= 0 && !plans()) BattleOrdersClient.pickOnly(who.get(at).bits);
        List<What> orders = orders();
        if (order >= 0 && order < orders.size()) {
            What w = orders.get(order);
            switch (w.say) {
                case PLAN -> BattleOrdersClient.send(new FieldOrderPayload(FieldCommand.Say.PLAN, FieldCommand.ALL, 0, 0, 0, 0, 0, Shape.LINE, w.plan));
                case GO -> BattleOrdersClient.go(minecraft);
                case ATTACK -> BattleOrdersClient.at(minecraft);
                case SHAPE -> BattleOrdersClient.turn(-1);
                default -> BattleOrdersClient.give(w.say);
            }
        }
        onClose();
    }

    // ---- drawing ------------------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        point(mouseX, mouseY);
        int cx = width / 2, cy = height / 2;
        disc(g, cx, cy, DISC, DISC_INK);
        for (int i = 0; i < who.size(); i++) {
            double a = 2 * Math.PI * i / who.size();
            int x = cx + (int) Math.round(Math.sin(a) * INNER), y = cy - (int) Math.round(Math.cos(a) * INNER);
            boolean on = i == at || at < 0 && (who.get(i).bits & BattleOrdersClient.picked()) != 0 && who.get(i).bits != FieldCommand.ALL;
            disc(g, x, y, 9, on ? Tidepool.GILT : 0xFF0B1A1E);
            if (who.get(i).bits == 0) Tidepool.glyph(g, "wheel_posts", x - 8, y - 8);
            else Tidepool.centred(g, font, who.get(i).mark, x, y - 4, on ? ON_INK : Tidepool.TEXT, false);
        }
        List<What> orders = orders();
        for (int i = 0; i < orders.size(); i++) label(g, orders.get(i), 2 * Math.PI * i / orders.size(), cx, cy, i == order);
        String name = at >= 0 ? who.get(at).name : Tidepool.tr("battle.wheel.picked");
        Tidepool.centred(g, font, Tidepool.fit(font, name, 2 * INNER - 20), cx, cy - 4, Tidepool.GILT, true);
        String hint = Tidepool.tr(plans() ? "battle.wheel.hint_plans" : "battle.wheel.hint");
        int hy = Math.min(height - 12, cy + DISC + 22), hw = font.width(hint) / 2 + 4;
        g.fill(cx - hw, hy - 3, cx + hw, hy + 10, 0xD0070D10);
        Tidepool.centred(g, font, hint, cx, hy, Tidepool.TEXT, true);
    }

    private static void disc(GuiGraphics g, int x, int y, int r, int colour) {
        for (int dy = -r; dy <= r; dy++) {
            int half = (int) Math.round(Math.sqrt(r * r - dy * dy));
            g.fill(x - half, y + dy, x + half, y + dy + 1, colour);
        }
    }

    /** An order's words on a plate: beside the ring at the sides, on it above and below. The plan being followed is marked. */
    private void label(GuiGraphics g, What what, double a, int cx, int cy, boolean on) {
        double sin = Math.sin(a), cos = Math.cos(a);
        int x = cx + (int) Math.round(sin * OUTER), y = cy - (int) Math.round(cos * OUTER), w = font.width(what.name);
        int lx = Math.max(4, Math.min(width - w - 4, Math.abs(sin) < 0.2 ? x - w / 2 : sin > 0 ? x - 10 : x + 10 - w));
        g.fill(lx - 4, y - 7, lx + w + 4, y + 7, on ? Tidepool.GILT : LABEL);
        boolean now = what.say == FieldCommand.Say.PLAN && what.plan == BattleOrdersClient.plan();
        if (now && !on) g.renderOutline(lx - 5, y - 8, w + 10, 16, Tidepool.GILT);
        g.drawString(font, what.name, lx, y - 4, on ? ON_INK : Tidepool.TEXT, false);
    }
}
