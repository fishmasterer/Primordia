package dev.primordia.neoforge.client;

import dev.primordia.core.battle.Shape;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.civ.war.WhistleRules;
import dev.primordia.core.field.FieldCommand;
import dev.primordia.core.field.GroupMood;
import dev.primordia.neoforge.client.ui.Fine;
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
 * The order wheel of a battle (docs/battlefields.md, "Orders"). It asks one thing, what to do, in at most eight outlined slices, with the rarer orders
 * on a second round of it. Who the order is for is the row along the bottom: everyone, one sort of troop, or the captains, whose orders are plans.
 * What is pointed at is given when the button that opened it is let go, or on a click. Orders with a place are given where the player looks.
 */
public class BattleWheelScreen extends Screen implements PadWheel {
    /** Fine pixels from the wheel's middle to where its slices end and begin, to their middles, and to where pointing begins. The first two are the art's (tools/art/make_ui_fine.py). */
    private static final int OUTER = 82, INNER = 38, MIDDLE = 60, DEAD = 32;
    private static final float PUSH = 0.5f;
    /** A shorter press leaves the wheel open for clicks. */
    private static final long TAP_MILLIS = 250;
    /** How high the row of who is told lies over the bottom, and how wide a line of a slice's words may be. */
    private static final int ROW = 27, WORDS = 42;
    private static final int PLAIN = 0xFFFAEA, QUIET = 0xD0BD96;

    /** The two rounds of orders, from the top on clockwise. */
    private static final List<List<FieldCommand.Say>> ORDERS = List.of(
            List.of(FieldCommand.Say.CHARGE, FieldCommand.Say.ATTACK, FieldCommand.Say.ROUND_RIGHT, FieldCommand.Say.HOLD, FieldCommand.Say.FALL_BACK, FieldCommand.Say.FOLLOW, FieldCommand.Say.ROUND_LEFT, FieldCommand.Say.GO),
            List.of(FieldCommand.Say.ADVANCE, FieldCommand.Say.SHOTS, FieldCommand.Say.SHAPE, FieldCommand.Say.RESERVE, FieldCommand.Say.RETREAT, FieldCommand.Say.OWN_CALL));
    /** The same in a siege, where nobody goes round. */
    private static final List<List<FieldCommand.Say>> SIEGE = List.of(
            List.of(FieldCommand.Say.CHARGE, FieldCommand.Say.ATTACK, FieldCommand.Say.HOLD, FieldCommand.Say.FALL_BACK, FieldCommand.Say.FOLLOW, FieldCommand.Say.GO),
            List.of(FieldCommand.Say.OWN_CALL, FieldCommand.Say.SHOTS, FieldCommand.Say.SHAPE, FieldCommand.Say.RETREAT));
    /** What a siege's machines are told, all on one round. */
    private static final List<FieldCommand.Say> MACHINES = List.of(FieldCommand.Say.MACHINES_GO, FieldCommand.Say.MACHINES_UNLOAD, FieldCommand.Say.MACHINES_BACK, FieldCommand.Say.OWN_CALL);
    /** How many of the plans are on the first round, beside leaving it to the captains. */
    private static final int PLANS = 5;

    /** Who is told: {@code bits} sorts of troop, or with 0 the captains. */
    private record Who(int bits, String name) {}

    /** What they are told: a word, or for the captains the number of a plan. {@code sign}: its picture. */
    private record What(FieldCommand.Say say, int plan, String sign, String name) {}

    private final long opened = Util.getMillis();
    private final boolean pad;
    /** The horn has the charge's place until the battle starts. It stays there while the wheel is open, so that nobody who points at the horn gives a charge. */
    private final boolean horn = BattleHud.sounds();
    private final List<Who> who = new ArrayList<>();
    /** Which of them is picked, or -1 for the groups picked by key before. */
    private int at = -1, order = -1;
    private double lastX = Double.NaN, lastY;
    private boolean stick, more;

    public BattleWheelScreen(boolean pad) {
        super(Component.translatable("key.primordia.orders"));
        this.pad = pad;
        who.add(new Who(FieldCommand.ALL, Tidepool.tr("battle.wheel.all")));
        for (Troop.Group s : BattleOrdersClient.groups().stream().map(FieldGroupsPayload.Row::sort).distinct().sorted().toList())
            who.add(new Who(1 << s.ordinal(), Tidepool.tr("battle.group." + s.name().toLowerCase(Locale.ROOT))));
        if (BattleHud.siege()) who.add(new Who(FieldCommand.MACHINES, Tidepool.tr("battle.wheel.machines")));
        else who.add(new Who(0, Tidepool.tr("battle.wheel.plans"))); // captains have none for a siege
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

    private boolean machines() {
        return at >= 0 && who.get(at).bits == FieldCommand.MACHINES;
    }

    private int bits() {
        return at >= 0 ? who.get(at).bits : BattleOrdersClient.picked();
    }

    /** The groups the order is for, those that still fight. */
    private List<FieldGroupsPayload.Row> told() {
        return BattleOrdersClient.groups().stream().filter(r -> BattleOrdersClient.has(bits(), r) && !r.broken() && r.count() > 0).toList();
    }

    private List<What> orders() {
        List<What> out = new ArrayList<>();
        if (machines()) {
            for (FieldCommand.Say s : MACHINES) out.add(word(s));
            return out;
        }
        if (!plans()) {
            for (FieldCommand.Say s : (BattleHud.siege() ? SIEGE : ORDERS).get(more ? 1 : 0)) out.add(word(horn && s == FieldCommand.Say.CHARGE ? FieldCommand.Say.HORN : s));
            return out;
        }
        for (int i = more ? PLANS : 0; i < (more ? FieldCommand.PLANS.size() : PLANS); i++) {
            String name = FieldCommand.PLANS.get(i).name().toLowerCase(Locale.ROOT);
            out.add(new What(FieldCommand.Say.PLAN, i, name, Tidepool.tr("battle.plan." + name)));
        }
        if (!more) out.add(new What(FieldCommand.Say.PLAN, -1, "own_call", Tidepool.tr("battle.plan.own")));
        return out;
    }

    private What word(FieldCommand.Say say) {
        String name = say.name().toLowerCase(Locale.ROOT);
        boolean shoot = say == FieldCommand.Say.SHOTS && told().stream().anyMatch(FieldGroupsPayload.Row::holdsShots);
        return new What(say, -1, name, Tidepool.tr("battle.order." + (shoot ? "shoot" : name)));
    }

    // ---- pointing -----------------------------------------------------------------------------------------------------

    /** How far down the wheel's middle is: clear of the bar above and the row below. */
    private static double middle(double high) {
        return high > 300 ? Math.round(high / 2) : 33 + OUTER;
    }

    private void point(double mouseX, double mouseY) {
        boolean first = Double.isNaN(lastX);
        if (!first && Math.abs(mouseX - lastX) <= 2 && Math.abs(mouseY - lastY) <= 2) return;
        lastX = mouseX;
        lastY = mouseY;
        if (first && stick) return;
        stick = false;
        order = rowAt(mouseX, mouseY) >= 0 ? -1 : WhistleRules.wedge(Fine.from(mouseX - width / 2.0), Fine.from(mouseY) - middle(Fine.from(height)), orders().size(), DEAD);
    }

    @Override
    public void padAim(float x, float y) {
        if (x * x + y * y < PUSH * PUSH) return; // sprung back: what was pointed at stays
        stick = true;
        order = WhistleRules.wedge(x * 100, y * 100, orders().size(), DEAD);
    }

    /** Whom the order is for. What is pointed at stays, unless it is no longer there. */
    private void pick(int i) {
        boolean plans = plans(), machines = machines();
        at = i;
        if (plans() != plans || machines() != machines) {
            more = false;
            order = -1;
        }
        Tidepool.click();
    }

    @Override
    public void padStep(int by) {
        pick(at < 0 ? 0 : Math.floorMod(at + by, who.size()));
    }

    @Override
    public void padMore() {
        if (machines()) return; // there are no more of them
        more = !more;
        order = -1;
        Tidepool.click();
    }

    @Override
    public boolean touchPoints() { return order >= 0; }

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

    /** The numbers pick who, as without the wheel. */
    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        int bits = key == GLFW.GLFW_KEY_0 ? FieldCommand.ALL : key > GLFW.GLFW_KEY_0 && key <= GLFW.GLFW_KEY_0 + FieldCommand.GROUPS ? 1 << key - GLFW.GLFW_KEY_1 : 0;
        for (int i = 0; bits != 0 && i < who.size(); i++) if (who.get(i).bits == bits) pick(i);
        return bits != 0 || key == GLFW.GLFW_KEY_TAB || super.keyPressed(key, scan, modifiers); // no widgets to go through
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        return button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE ? letGo() : super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double across, double down) {
        if (down != 0) padStep(down > 0 ? -1 : 1);
        return true;
    }

    /** A click in the row picks who, one on the wheel gives the order, and the right button turns to the other orders. */
    @Override
    public boolean mouseClicked(double x, double y, int button) {
        int i = rowAt(x, y);
        // A finger turns to them with a tap in the middle.
        boolean turn = button == GLFW.GLFW_MOUSE_BUTTON_RIGHT
                || Touch.on() && i < 0 && Math.hypot(Fine.from(x - width / 2.0), Fine.from(y) - middle(Fine.from(height))) < DEAD;
        if (turn) padMore();
        else if (i >= 0) pick(i);
        lastX = x + 100; // points again
        point(x, y);
        if (!turn && order >= 0) give();
        return true;
    }

    private void give() {
        if (at >= 0 && !plans() && !machines()) BattleOrdersClient.pickOnly(who.get(at).bits);
        List<What> orders = orders();
        if (order >= 0 && order < orders.size()) {
            What w = orders.get(order);
            if (machines()) BattleOrdersClient.send(FieldOrderPayload.of(w.say, FieldCommand.MACHINES));
            else switch (w.say) {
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
        try (Fine f = Fine.open(g)) {
            double cx = Math.round(f.w / 2), cy = middle(f.h);
            List<What> orders = orders();
            int n = orders.size(), wide = 2 * OUTER + 12;
            f.sprite("wheel_" + n, cx - wide / 2.0, cy - wide / 2.0, wide * 2, wide * 2);
            if (order >= 0 && order < n) {
                double a = 2 * Math.PI * order / n;
                int half = n == 4 ? 134 : n == 6 ? 100 : 82; // dots, the art's HALF
                f.sprite("wheel_" + n + "_" + order, cx + Math.round(Math.sin(a) * 2 * MIDDLE) / 2.0 - half / 2.0, cy - Math.round(Math.cos(a) * 2 * MIDDLE) / 2.0 - half / 2.0, half * 2, half * 2);
            }
            for (int i = 0; i < n; i++) slice(f, orders.get(i), i, n, cx, cy, i == order);
            hub(f, cx, cy);
            if (plans() && f.h - ROW - cy - OUTER > 24) f.say(Component.literal(Tidepool.tr("battle.wheel.hint_plans")), cx, Math.min(f.h - ROW - 16, cy + OUTER + 14), QUIET, 0.5);
            row(f);
        }
    }

    /** An order's picture with its words under it. The plan being followed is gold. */
    private void slice(Fine f, What what, int i, int n, double cx, double cy, boolean on) {
        double sin = Math.sin(2 * Math.PI * i / n), cos = Math.cos(2 * Math.PI * i / n), out = MIDDLE + (on ? 1 : 0), x = cx + sin * out, y = cy - cos * out;
        // Words are widest under the picture: at the upper sides they keep clear of the middle, and at the lower ones of the edge.
        if (Math.abs(sin) > 0.1 && Math.abs(cos) > 0.1) {
            if (cos > 0) x += Math.signum(sin) * 2;
            else {
                x -= n == 8 ? 0 : Math.signum(sin) * 2;
                y -= n == 8 ? 6 : 3;
            }
        }
        List<String> lines = lines(what.name);
        double top = Math.round(y - 6 - lines.size() * 4.5);
        f.sprite("sign_" + what.sign + (on ? "_on" : ""), Math.round(x) - 6, top - 1, 24, 26);
        boolean now = what.say == FieldCommand.Say.PLAN && what.plan == BattleOrdersClient.plan();
        for (int k = 0; k < lines.size(); k++) {
            Component text = Component.literal(lines.get(k));
            if (on) f.ink(text, x, top + 12 + k * 9, 0.5);
            else f.say(text, x, top + 12 + k * 9, now ? Fine.NEWS : PLAIN, 0.5);
        }
    }

    /** A name on as many lines as it takes to fit a slice. */
    private List<String> lines(String name) {
        List<String> out = new ArrayList<>();
        for (String word : name.split(" ")) {
            String longer = out.isEmpty() ? word : out.getLast() + " " + word;
            if (!out.isEmpty() && font.width(longer) <= WORDS) out.set(out.size() - 1, longer);
            else out.add(word);
        }
        return out;
    }

    /** In the middle: who is told, what they are doing now, and the button for the other orders. */
    private void hub(Fine f, double cx, double cy) {
        int bits = bits();
        if (at < 0) f.sprite("sign_shape", cx - 6, cy - 26, 24, 26);
        else mark(f, bits, cx, cy - (bits == FieldCommand.ALL ? 23 : 20));
        f.say(Component.literal(Tidepool.fit(font, at >= 0 ? who.get(at).name : Tidepool.tr("battle.wheel.picked"), 2 * INNER - 12)), cx, cy - 11, Fine.NEWS, 0.5);
        List<String> does = plans() ? List.of() : told().stream().map(r -> r.told().map(k -> Tidepool.tr("battle.does." + k.name().toLowerCase(Locale.ROOT))).orElseGet(() -> Tidepool.tr("battle.does.captain"))).distinct().toList();
        if (does.size() == 1) f.say(Component.literal(Tidepool.fit(font, does.get(0), 2 * INNER - 10)), cx, cy - 1, QUIET, 0.5);
        String says = Tidepool.tr(more ? "battle.wheel.back" : "battle.wheel.more"), key = PadKeys.sign(PadKeys.more.get().orElse("Y"));
        if (machines()) return;
        boolean touch = Touch.on();
        int wide = touch ? -4 : pad ? Fine.keyWide(key) : 9;
        double x = Math.round(cx - (wide + 4 + font.width(says)) / 2.0);
        if (pad) f.key(key, x, cy + 12, false);
        else if (!touch) f.sprite("mouse_right", x, cy + 11, 18, 26);
        f.say(Component.literal(says), x + wide + 4, cy + 13, PLAIN, 0);
    }

    /** From one in the row to the next. */
    private double step(double wide) {
        return Math.floor(Math.min(48, (wide - 56) / who.size()));
    }

    /** Who is under the mouse in the row, or -1. */
    private int rowAt(double mouseX, double mouseY) {
        double wide = Fine.from(width);
        if (Fine.from(mouseY) < Fine.from(height) - ROW - 4) return -1;
        int i = (int) Math.floor((Fine.from(mouseX) - Math.round(wide / 2)) / step(wide) + who.size() / 2.0);
        return i >= 0 && i < who.size() ? i : -1;
    }

    /** Along the bottom, whom the order is for, with how many of them stand. */
    private void row(Fine f) {
        double step = step(f.w), first = Math.round(f.w / 2) - step * (who.size() - 1) / 2, y = f.h - ROW;
        for (int i = 0; i < who.size(); i++) {
            int bits = who.get(i).bits, count = BattleOrdersClient.groups().stream().filter(r -> BattleOrdersClient.has(bits, r)).mapToInt(FieldGroupsPayload.Row::count).sum();
            boolean on = i == at || at < 0 && bits != FieldCommand.ALL && (bits & BattleOrdersClient.picked()) != 0, sort = bits != 0 && bits != FieldCommand.ALL && bits != FieldCommand.MACHINES;
            Component text = bits == 0 || bits == FieldCommand.MACHINES ? Component.literal(who.get(i).name) : Tidepool.title(String.valueOf(count));
            double x = first + i * step, icon = bits == 0 ? 15 : bits == FieldCommand.MACHINES ? 12 : sort ? 9.5 : Fine.MEDAL, all = icon + 3 + font.width(text);
            boolean words = sort || all <= step - 5; // where it is narrow, everyone and the plans are known by their pictures
            if (on) lit(f, x - step / 2 + 1, y - 2, step - 2, 19);
            double left = Math.round(x - (words ? all : icon) / 2);
            mark(f, bits, left + icon / 2, y + 7.5);
            if (words) f.say(text, left + icon + 3, y + 4, on ? Fine.NEWS : count == 0 && sort ? QUIET : PLAIN, 0);
        }
        double left = first - step / 2 - 4, right = first + (who.size() - 0.5) * step + 4;
        if (Touch.on()) return;
        if (!pad) {
            f.sprite("mouse_wheel", left - 9, y + 1, 18, 26);
            return;
        }
        String before = PadKeys.sign(PadKeys.before.get().orElse("LB")), next = PadKeys.sign(PadKeys.next.get().orElse("RB"));
        f.key(before, left - Fine.keyWide(before), y + 2, false);
        f.key(next, right, y + 2, false);
    }

    /** A gold frame with a warm middle round the one picked. */
    private static void lit(Fine f, double x, double y, double wide, double high) {
        f.box(x - 0.5, y - 0.5, wide + 1, high + 1, 0xFF140D0B);
        f.box(x, y, wide, high / 2, 0xFFF3C968);
        f.box(x, y + high / 2, wide, high / 2, 0xFFD79A3A);
        f.box(x + 1, y + 1, wide - 2, high - 2, 0xFF140D0B);
        f.box(x + 1.5, y + 1.5, wide - 3, high - 3, 0xFF5C3C12);
    }

    /** Who can be told, round a middle: everyone is your side's own face, a sort of troop its pennant, and the captains a plan. */
    private static void mark(Fine f, int bits, double x, double y) {
        if (bits == 0) f.sprite("plans", x - 7.5, y - 6.5, 30, 28);
        else if (bits == FieldCommand.MACHINES) f.sprite("sign_machines_go", x - 6, y - 6.5, 24, 26);
        else if (bits != FieldCommand.ALL) f.sprite(BattleHud.pennant(true, Troop.Group.values()[Integer.numberOfTrailingZeros(bits)], GroupMood.STEADY), x - 4.75, y - 7.5, 19, 31);
        else if (BattleHud.face() != null) f.medal(BattleHud.face(), x - Fine.MEDAL / 2.0 - 1, y - Fine.MEDAL / 2.0 - 1, false);
    }
}
