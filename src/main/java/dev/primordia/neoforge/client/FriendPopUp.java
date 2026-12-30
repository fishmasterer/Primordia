package dev.primordia.neoforge.client;

import dev.primordia.core.moment.Ease;
import dev.primordia.core.nest.FriendCall;
import dev.primordia.neoforge.client.ui.BeastTile;
import dev.primordia.neoforge.client.ui.BodyStills;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.WhoRestsPayload;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * "Juniper wants to come with you", at the right edge while the game goes on (Sky, 30 Dec 2026): a new friend for whom a full party has no place.
 * Swap opens {@link WhoRestsScreen}; Send to box fills up as its time passes, and when it is full the friend goes there. A finger touches the two
 * buttons themselves ({@code card} in docs/phone.md); a keyboard or a controller has the key for orders for Swap, except in a fight.
 */
public final class FriendPopUp {
    private FriendPopUp() {}

    /** Fine pixels. */
    private static final int WIDE = 148, PICTURE = 34, BUTTON = 22, IN = 4;

    @Nullable private static WhoRestsPayload.Ask ask;
    private static String name = "";
    private static FriendCall call = new FriendCall();
    /** The friend whose menu was open last: refused there, it is asked in the menu again. */
    @Nullable private static UUID chosen;
    /** Where the buttons were drawn last, as fractions of the picture, and when. */
    private static double[][] places = {};
    private static long drawnAt;
    /** The button a finger is on, or -1. */
    static int touched = FriendCall.NONE;

    /** The name is given by now. */
    static void show(Minecraft mc, WhoRestsPayload.Ask what, String called) {
        ask = what;
        name = called;
        call = new FriendCall();
        places = new double[0][];
        if (what.friend().id().equals(chosen)) swap(mc);
    }

    /** The menu had to close without an answer. */
    static void again(WhoRestsPayload.Ask what, String called) {
        chosen = null;
        show(Minecraft.getInstance(), what, called);
    }

    static void clear() {
        ask = null;
        places = new double[0][];
        touched = FriendCall.NONE;
    }

    /** Once a client tick: the friend may have gone, and the key for orders is Swap's while this shows. */
    static void tick(Minecraft mc) {
        if (ask == null) return;
        if (mc.level == null || mc.level.getEntity(ask.creature()) == null) {
            clear();
            return;
        }
        if (keyed() && shows()) while (PlayerFormClient.ORDERS.consumeClick()) if (ask != null) swap(mc);
    }

    /** Whether the key for orders means Swap: in a fight or a battle it goes on giving orders. */
    private static boolean keyed() { return !ClientState.packFight.fighting() && !BattleOrdersClient.on(); }

    private static boolean shows() { return ask != null && Util.getMillis() - drawnAt < 500; }

    /** The buttons to touch now, as fractions of the picture: none while they aren't on the screen. */
    static double[][] places() { return shows() ? places : new double[0][]; }

    static void press(Minecraft mc, int button) {
        if (ask == null) return;
        if (button == FriendCall.SWAP) swap(mc);
        else if (button == FriendCall.BOX) box();
    }

    private static void swap(Minecraft mc) {
        WhoRestsPayload.Ask what = ask;
        clear();
        chosen = what.friend().id();
        mc.setScreen(new WhoRestsScreen(what, name));
    }

    private static void box() {
        PacketDistributor.sendToServer(new WhoRestsPayload(ask.friend().id(), Optional.empty()));
        clear();
    }

    /**
     * Draws it with its upper edge at {@code y} in fine pixels, and lets its time run by {@code gone} milliseconds. Returns where the news below it may begin.
     */
    public static double draw(Fine f, GuiGraphics g, double y, long gone) {
        if (ask == null) return y;
        if (call.seen(gone)) {
            box();
            return y;
        }
        double x = f.w - 6 - WIDE + (1 - Ease.out(0, 250, call.shown())) * (WIDE + 12), high = IN + PICTURE + IN + BUTTON + IN;
        f.box(x - 0.5, y - 0.5, WIDE + 1, high + 1, 0xFF140D0B);
        f.box(x, y, WIDE, high, 0xE624190F);
        BodyStills.frame();
        ask.friend().genome().ifPresent(body -> BeastTile.scene(f, g, body, ask.friend().marks().land(), x + IN, y + IN, PICTURE, PICTURE, BeastTile.How.PLAIN));
        double tx = x + IN + PICTURE + 5;
        int room = (int) (x + WIDE - IN - tx);
        List<net.minecraft.network.chat.FormattedText> lines = Tidepool.font().getSplitter().splitLines(Component.literal(Tidepool.tr("who_rests.title", Tidepool.fit(Tidepool.font(), name, room))), room, Style.EMPTY);
        int n = Math.min(3, lines.size());
        for (int i = 0; i < n; i++) f.say(Component.literal(lines.get(i).getString().strip()), tx, y + IN + (PICTURE - n * 11) / 2.0 + i * 11, 0xFFF7EDD6, 0);
        double by = y + IN + PICTURE + IN, half = (WIDE - 2 * IN - 2) / 2.0;
        // Swap is narrower than the other: its word is short.
        double wide = Math.round(half * 0.82), rest = WIDE - 2 * IN - 2 - wide;
        button(f, Tidepool.tr("who_rests.swap"), keyed() && !Touch.on() ? PadKeys.named(PlayerFormClient.ORDERS) : "", x + IN, by, wide, 0, touched == FriendCall.SWAP, true);
        button(f, Tidepool.tr("who_rests.to_box"), "", x + IN + wide + 2, by, rest, call.gone(), touched == FriendCall.BOX, false);
        places = new double[][] {{(x + IN) / f.w, by / f.h, (wide + 1) / f.w, BUTTON / f.h}, {(x + IN + wide + 1) / f.w, by / f.h, (rest + 1) / f.w, BUTTON / f.h}};
        drawnAt = Util.getMillis();
        return y + high + 3;
    }

    private static void button(Fine f, String word, String key, double x, double y, double wide, double full, boolean on, boolean main) {
        f.box(x, y, wide, BUTTON, on ? 0xFFF7EDD6 : main ? 0xFFF0C766 : 0xFF8D765A);
        f.box(x + 1, y + 1, wide - 2, BUTTON - 2, on ? 0xFF6A5236 : main ? 0xFF4A3520 : 0xFF2E2117);
        if (full > 0) f.box(x + 1, y + 1, (wide - 2) * full, BUTTON - 2, 0xFF5A4630);
        int cap = key.isEmpty() ? 0 : Fine.keyWide(key), gap = cap == 0 ? 0 : cap + 4;
        String said = Tidepool.fit(Tidepool.font(), word, (int) wide - 6 - gap);
        double from = x + (wide - gap - Tidepool.font().width(said)) / 2;
        if (cap > 0) f.key(key, from, y + (BUTTON - 11) / 2.0, false);
        f.say(Component.literal(said), from + gap, y + 7, 0xFFF7EDD6, 0);
    }
}
