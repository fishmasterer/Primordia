package dev.primordia.neoforge.client;

import dev.primordia.core.civ.war.WhistleRules;
import dev.primordia.core.companion.OrderWheel;
import dev.primordia.core.companion.OrderWheel.Crew;
import dev.primordia.core.companion.OrderWheel.Entry;
import dev.primordia.core.tribe.RoleSkills;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.WhistleOrderPayload;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * A town's order wheel (town people design, Dec 2026, picture 4), held open by the Orders key like
 * {@link WhistleOrdersScreen}. The inner ring picks who: the last of its crews the mouse passed over stays picked. The
 * outer ring is that crew's orders, and the one pointed at is given when the key is let go. On a controller the first
 * push of the stick picks who and the next ones the order.
 */
public class TownWheelScreen extends Screen implements PadWheel {
    private static final int INNER = 33, OUTER = 65, DEAD = 13, SPLIT = 48, DISC = OUTER + 16;
    private static final int DISC_INK = 0x58070D10, LABEL = 0x90070D10;
    private static final float PUSH = 0.5f;
    private static final long TAP_MILLIS = 250;

    /** Who was ordered last, picked again next time. */
    private static String last = "guards";

    private final long opened = Util.getMillis();
    private final List<Crew> crews;
    private final boolean fighting;
    private int crew, order = -1;
    private double lastX = Double.NaN, lastY;
    private boolean pad, pushed;
    private int pushes;

    public TownWheelScreen() {
        super(Component.translatable("key.primordia.orders"));
        fighting = ClientState.packFight.fighting();
        crews = OrderWheel.crews(fighting, ClientState.townPeople.crews().keySet(), OldBonesClient.any());
        if (!fighting) for (int i = 0; i < crews.size(); i++) if (crews.get(i).id().equals(last)) crew = i;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {} // you still see what you point at

    @Override
    protected void init() {
        font = Tidepool.font();
    }

    // ---- pointing -----------------------------------------------------------------------------------------------------

    private void point(double mouseX, double mouseY) {
        boolean first = Double.isNaN(lastX);
        if (!first && Math.abs(mouseX - lastX) <= 2 && Math.abs(mouseY - lastY) <= 2) return;
        lastX = mouseX;
        lastY = mouseY;
        if (first && pad) return;
        pad = false;
        double dx = mouseX - width / 2, dy = mouseY - height / 2, far = Math.sqrt(dx * dx + dy * dy);
        order = -1;
        if (far >= SPLIT) order = WhistleRules.wedge(dx, dy, crews.get(crew).orders().size(), DEAD);
        else if (far >= DEAD) crew = WhistleRules.wedge(dx, dy, crews.size(), DEAD);
    }

    @Override
    public void padAim(float x, float y) {
        if (x * x + y * y < PUSH * PUSH) {
            pushed = false; // sprung back: what was pointed at stays
            return;
        }
        if (!pushed) pushes++;
        pushed = true;
        pad = true;
        if (pushes == 1) crew = WhistleRules.wedge(x * 100, y * 100, crews.size(), DEAD);
        else order = WhistleRules.wedge(x * 100, y * 100, crews.get(crew).orders().size(), DEAD);
    }

    @Override
    public boolean touchPoints() { return order >= 0; }

    @Override
    public void padConfirm() {
        give();
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (!PlayerFormClient.ORDERS.matches(keyCode, scanCode)) return super.keyReleased(keyCode, scanCode, modifiers);
        give();
        return true;
    }

    /** A click on the inner ring only picks who; on the outer one it gives the order. */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        lastX = mouseX + 100;
        point(mouseX, mouseY);
        if (order >= 0) give();
        return true;
    }

    private void give() {
        Crew who = crews.get(crew);
        if (order >= 0 && order < who.orders().size()) {
            if (!who.id().equals("fight")) last = who.id();
            PacketDistributor.sendToServer(new WhistleOrderPayload(who.orders().get(order).ordinal(), who.id()));
        } else if (fighting && Util.getMillis() - opened <= TAP_MILLIS)
            PacketDistributor.sendToServer(new WhistleOrderPayload(Entry.FOCUS.ordinal()));
        onClose();
    }

    // ---- drawing ------------------------------------------------------------------------------------------------------

    private static double angle(int i, int n) {
        return 2 * Math.PI * i / n;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        point(mouseX, mouseY);
        int cx = width / 2, cy = height / 2;
        for (int dy = -DISC; dy <= DISC; dy++) {
            int half = (int) Math.sqrt(DISC * DISC - dy * dy);
            g.fill(cx - half, cy + dy, cx + half, cy + dy + 1, DISC_INK);
        }
        Crew who = crews.get(crew);
        for (int i = 0; i < crews.size(); i++) {
            double a = angle(i, crews.size());
            icon(g, crews.get(i), cx + (int) Math.round(Math.sin(a) * INNER), cy - (int) Math.round(Math.cos(a) * INNER), i == crew);
        }
        List<Entry> orders = who.orders();
        for (int i = 0; i < orders.size(); i++) order(g, orders.get(i), angle(i, orders.size()), cx, cy, i == order);

        Integer count = who.who() == OrderWheel.Who.OTHERS && OrderWheel.troops(who.id()).isEmpty() ? null : ClientState.townPeople.crews().getOrDefault(who.id(), 0);
        String name = Tidepool.fit(font, Tidepool.tr(who.key()), 2 * INNER - 20);
        Tidepool.centred(g, font, name, cx, cy - (count == null ? 4 : 7), Tidepool.GILT, true);
        if (count != null) Tidepool.centred(g, font, String.valueOf(count), cx, cy + 3, count == 0 ? Tidepool.MUTED : Tidepool.TEXT, true);
        // Under the wheel where there is room, else over the hotbar, so on a plate of its own.
        String hint = Tidepool.tr(fighting ? "wheel.town_hint_fight" : "wheel.town_hint");
        int hy = Math.min(height - 12, cy + DISC + 24), hw = font.width(hint) / 2 + 4;
        g.fill(cx - hw, hy - 3, cx + hw, hy + 10, 0xD0070D10);
        Tidepool.centred(g, font, hint, cx, hy, Tidepool.TEXT, true);
    }

    private void icon(GuiGraphics g, Crew c, int x, int y, boolean on) {
        if (on) disc(g, x, y, 10, Tidepool.GILT);
        if (RoleSkills.JOBS.contains(c.icon())) {
            NestFrame.medal(g, c.icon(), x - 7, y - 7, false);
            return;
        }
        disc(g, x, y, 8, 0xFF0B1A1E);
        if (c.who() == OrderWheel.Who.FRIENDS) g.blitSprite(FriendTags.HEART_SPRITE, x - 4, y - 4, 9, 9);
        else Tidepool.glyph(g, c.icon(), x - 8, y - 8);
    }

    private static void disc(GuiGraphics g, int x, int y, int r, int colour) {
        for (int dy = -r; dy <= r; dy++) {
            int half = (int) Math.round(Math.sqrt(r * r - dy * dy));
            g.fill(x - half, y + dy, x + half, y + dy + 1, colour);
        }
    }

    private void order(GuiGraphics g, Entry e, double a, int cx, int cy, boolean on) {
        double sin = Math.sin(a), cos = Math.cos(a);
        int x = cx + (int) Math.round(sin * OUTER), y = cy - (int) Math.round(cos * OUTER);
        if (on) disc(g, x, y, 15, Tidepool.GILT);
        Tidepool.medallion(g, x - 12, y - 12, false);
        Tidepool.glyph(g, WhistleOrdersScreen.glyph(e), x - 8, y - 8);
        Tidepool.medallionRim(g, x - 12, y - 12, false);
        String label = WhistleOrdersScreen.label(e);
        int w = font.width(label);
        // Side orders carry their words outward beside them; the top and bottom ones above and below.
        boolean end = Math.abs(sin) < 0.3;
        int lx = Math.max(4, Math.min(width - w - 4, end ? x - w / 2 : sin > 0 ? x + 17 : x - 17 - w));
        int ly = !end ? y - 4 : cos > 0 ? y - 25 : y + 17;
        g.fill(lx - 3, ly - 2, lx + w + 3, ly + 10, on ? Tidepool.GILT : LABEL);
        g.drawString(font, label, lx, ly, on ? 0xFF20180A : Tidepool.TEXT, false);
    }
}
