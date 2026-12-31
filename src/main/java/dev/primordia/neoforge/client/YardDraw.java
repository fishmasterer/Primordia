package dev.primordia.neoforge.client;

import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.civ.vehicle.WorkshopPayloads;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/** What the screens over a pad draw alike, the Workshop's two, the dock and the Shipyard: words, a vehicle's three bars, and what something costs. All of it in fine pixels. */
final class YardDraw {
    private YardDraw() {}

    static final int EDGE = 9, WHITE = 0xFFFFFAEA, SOFT = 0xFFC9B894, GOOD = 0xFFA8E090, BAD = 0xFFFF9A80, GOLD = Fine.NEWS;
    /** From one line of words, one bar and one row of items to the next, and how wide an item with its number is. */
    static final int LINE = 12, WORD = 14, ITEMS = 19, ITEM = 30;
    private static final int SHADE = 0x960C0807;

    static Component text(String s) {
        return Component.literal(s);
    }

    /** The shades the words stand on: at the left, the right and the foot of the screen. */
    static void shades(Fine f, double foot) {
        double side = Math.min(150, f.w * 0.36);
        f.shade(0, 0, side, f.h, SHADE, false);
        f.g.pose().pushPose();
        f.g.pose().translate(f.w, f.h, 0);
        f.g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(180));
        f.shade(0, 0, side * 0.7, f.h, SHADE, false);
        f.g.pose().popPose();
        f.shade(0, foot - 24, f.w, f.h - foot + 24, 0xC00C0807, true);
    }

    static void name(Fine f, String name, double x, double y, double room) {
        String s = Tidepool.fit(Tidepool.font(), name, (int) (room * 0.8));
        f.say(Tidepool.title(s), x, y, WHITE, 0);
    }

    /** Words over as many lines as they take. Returns the line after. */
    static double lines(Fine f, String s, double x, double y, double room, int colour) {
        for (String line : split(s, room)) {
            f.say(text(line), x, y, colour, 0);
            y += 11;
        }
        return y;
    }

    /** What just happened, in gold, its last line at {@code foot}. */
    static void note(Fine f, String s, double foot) {
        double room = Math.min(f.w - 2 * EDGE, 330);
        lines(f, s, EDGE, foot - 11 * (split(s, room).size() - 1), room, GOLD);
    }

    private static List<String> split(String s, double room) {
        List<String> out = new java.util.ArrayList<>();
        for (String part : s.split("\n")) for (var l : Tidepool.font().getSplitter().splitLines(part, (int) Math.max(20, room), net.minecraft.network.chat.Style.EMPTY)) out.add(l.getString());
        return out;
    }

    /** The three bars, with what they would be as a gold bit where that is more. */
    static void bars(Fine f, FrameStats s, @Nullable FrameStats then, double x, double y) {
        bar(f, "speed", s.speedBar(), then == null ? 0 : then.speedBar(), Fine.YOU, x, y);
        bar(f, "health", s.healthBar(), then == null ? 0 : then.healthBar(), Fine.US, x, y + LINE);
        bar(f, "power", s.powerBar(), then == null ? 0 : then.powerBar(), Fine.THEM, x, y + 2 * LINE);
    }

    private static void bar(Fine f, String key, double share, double then, String colour, double x, double y) {
        named(f, Tidepool.tr("vehicle.editor.bar." + key), share, then, colour, x, y);
    }

    /** How far from its name a bar begins, and how far on what stands after it. */
    static final int BAR = 36, AFTER = 104;

    /** A bar after its name, with what it would be as a gold bit where that is more. */
    static void named(Fine f, String name, double share, double then, String colour, double x, double y) {
        f.say(text(name), x, y, SOFT, 0);
        f.grown(4, x + BAR, y + 2.5, 62, colour, share, then);
    }

    /** How much of an item there is to pay with: what is carried, in the chests by the pad and in the town's stockpile. */
    static int have(WorkshopPayloads.Open open, String item) {
        var p = Minecraft.getInstance().player;
        return p == null ? 0 : dev.primordia.core.civ.vehicle.VehiclePay.have(item, Map.of(item, Vehicles.count(p, item)), open.pad().chests(), open.pad().stock());
    }

    /** What keeps the player from paying the money for a new vehicle, or "". */
    static String poor(WorkshopPayloads.Open open, dev.primordia.core.civ.vehicle.VehicleDesign d) {
        var p = Minecraft.getInstance().player;
        int price = open.price(d);
        return price <= open.purse() || p != null && p.getAbilities().instabuild ? "" : Tidepool.tr("vehicle.editor.no_money" + (open.own() ? ".own" : ""), dev.primordia.neoforge.money.Money.number(price));
    }

    /** The money a new vehicle costs, in red where there isn't as much. Ends at x with {@code right}. */
    static void price(Fine f, WorkshopPayloads.Open open, dev.primordia.core.civ.vehicle.VehicleDesign d, double x, double y, boolean right) {
        f.say(text(Tidepool.tr("vehicle.editor.price", dev.primordia.neoforge.money.Money.number(open.price(d)))), x, y, poor(open, d).isEmpty() ? WHITE : BAD, right ? 1 : 0);
    }

    /** Whether all of it can be paid. */
    static boolean paid(WorkshopPayloads.Open open, Map<String, Integer> cost) {
        var p = Minecraft.getInstance().player;
        if (p == null) return false;
        if (p.getAbilities().instabuild) return true;
        Map<String, Integer> pockets = new java.util.HashMap<>();
        for (String key : cost.keySet()) pockets.put(key, Vehicles.count(p, key));
        return dev.primordia.core.civ.vehicle.VehiclePay.plan(cost, pockets, open.pad().chests(), open.pad().stock()).paid();
    }

    /**
     * What something costs as pictures of the items, {@code across} to a row: how many of each, and in red how many there are of those that
     * aren't enough. With {@code right} the rows end at x. Returns the item under the mouse, or null.
     */
    @Nullable
    static String cost(Fine f, WorkshopPayloads.Open open, Map<String, Integer> cost, double x, double y, int across, boolean right, double mx, double my) {
        return cost(f, item -> have(open, item), ITEM, cost, x, y, across, right, mx, my);
    }

    /** The same, with {@code have} to say how much there is of an item, and {@code step} from one to the next. */
    @Nullable
    static String cost(Fine f, java.util.function.ToIntFunction<String> have, int step, Map<String, Integer> cost, double x, double y, int across, boolean right, double mx, double my) {
        var p = Minecraft.getInstance().player;
        boolean free = p != null && p.getAbilities().instabuild;
        GuiGraphics g = f.g;
        List<Map.Entry<String, Integer>> all = List.copyOf(cost.entrySet());
        String over = null;
        for (int i = 0; i < all.size(); i++) {
            String item = all.get(i).getKey();
            int need = all.get(i).getValue(), there = free ? need : have.applyAsInt(item), in = i % across, row = i / across, n = Math.min(across, all.size() - row * across);
            double at = right ? x - (n - in) * step : x + in * step, down = y + row * ITEMS;
            g.pose().pushPose();
            g.pose().translate(at, down, 0);
            g.renderItem(ShipEditorScreen.picture(item), 0, 0);
            g.pose().popPose();
            g.pose().pushPose();
            g.pose().translate(0, 0, 200);
            boolean enough = there >= need;
            String word = enough ? String.valueOf(need) : there + "/" + need;
            // Over the item's corner where it is long.
            f.say(text(word), Math.min(at + 17, at + step - Tidepool.font().width(word)), down + 6, enough ? WHITE : BAD, 0);
            g.pose().popPose();
            if (mx >= at && mx < at + step && my >= down && my < down + 16) over = need + " " + Vehicles.itemWords(item);
        }
        return over;
    }
}
