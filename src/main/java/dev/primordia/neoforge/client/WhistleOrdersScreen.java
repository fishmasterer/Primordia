package dev.primordia.neoforge.client;

import dev.primordia.core.civ.war.WhistleRules;
import dev.primordia.core.companion.OrderWheel;
import dev.primordia.neoforge.form.Forms;
import net.minecraft.client.Minecraft;
import java.util.List;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.WhistleOrderPayload;
import dev.primordia.neoforge.progress.BoneWhistleItem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The order wheel (whistle-orders-design.md; cohesion step 7): held open by the Orders key with the Bone Whistle in
 * hand, the order under the mouse is given when the key is let go (or on a click). Letting go in the middle gives
 * nothing. The game doesn't pause. Its wedges follow the stage ({@link OrderWheel#now}): the pack, then the
 * tribe; a town has a wheel of its own ({@link TownWheelScreen}). In a fight your pack's fight commands come first, no whistle needed, and a tap of the
 * key is Focus.
 */
public class WhistleOrdersScreen extends Screen implements PadWheel {
    static final int RING = 72, DEAD = 18, DISC = RING + 17;
    /** Let go this soon without pointing, in a fight, the key was only tapped: Focus. */
    private static final long TAP_MILLIS = 250;
    private final long opened = net.minecraft.Util.getMillis();
    private int hovered = -1;
    private final PadWheel.Aim aim = new PadWheel.Aim();
    private final List<OrderWheel.Entry> entries;

    public WhistleOrdersScreen() {
        super(Component.translatable("key.primordia.orders"));
        var player = Minecraft.getInstance().player;
        entries = new java.util.ArrayList<>(OrderWheel.now(player == null ? "" : Forms.get(player).stage(), whistle(), ClientState.packFight.fighting(), OldBonesClient.any()));
        if (!ClientState.tribe.powers().held()) entries.removeIf(e -> e.group == OrderWheel.Group.CHIEF); // only a chief has them
    }

    /** Whether a Bone Whistle is in either hand. */
    static boolean whistle() {
        var player = Minecraft.getInstance().player;
        return player != null && (player.getMainHandItem().getItem() instanceof BoneWhistleItem || player.getOffhandItem().getItem() instanceof BoneWhistleItem);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        // No dimming: you still see what you're pointing at.
    }

    @Override
    protected void init() {
        font = Tidepool.font();
    }

    /** The order's glyph: its own wheel icon, or the one the HUD already uses for it. */
    static String glyph(OrderWheel.Entry e) {
        return switch (e) {
            case WORK -> "order_work";
            case BACK_TO_WORK -> "order_work";
            case GATHER_ROUND -> "order_rally";
            case GO_HOME -> "order_defend";
            case WORK_HERE -> "wheel_move";
            case COME_ALONG -> "wheel_guard_follow";
            case CREW_LATE -> "wheel_work_late";
            case TRIBE_FOLLOW -> "wheel_guard_follow";
            case TRIBE_HOLD -> "wheel_hold";
            case CALL_TEAM -> "team";
            case CHARGE, TRIBE_CHARGE -> "stance_combat";
            case DIET_POWER -> "wheel_" + ClientState.tribe.powers().diet();
            case PATH_POWER -> "wheel_" + ClientState.tribe.powers().path();
            case FOCUS -> "wheel_hunt";
            case ALL_IN -> "ability_roar";
            case FALL_BACK -> "wheel_call_back";
            case FETCH -> "wheel_wild_kin";
            default -> "wheel_" + e.name().toLowerCase(java.util.Locale.ROOT);
        };
    }

    /** The wedge's words: one of the chief's powers goes by its own name. */
    static String label(OrderWheel.Entry e) {
        var powers = ClientState.tribe.powers();
        return switch (e) {
            case DIET_POWER -> Tidepool.tr("chief_power." + powers.diet());
            case PATH_POWER -> Tidepool.tr("chief_power." + powers.path());
            default -> Tidepool.tr(e.key());
        };
    }

    /** One of the chief's powers that has been used today. */
    static boolean spent(OrderWheel.Entry e) {
        var powers = ClientState.tribe.powers();
        return e == OrderWheel.Entry.DIET_POWER && !powers.dietReady() || e == OrderWheel.Entry.PATH_POWER && !powers.pathReady();
    }

    static int tint(OrderWheel.Group group) {
        return switch (group) {
            case PACK -> Tidepool.DNA_LIGHT;
            case TEAM -> Tidepool.SAND;
            case TRIBE -> Tidepool.GOOD;
            case CHIEF -> Tidepool.GILT;
            case GUARDS, CREW -> 0xFFC9D4E6;
            case BONES -> Tidepool.SAND;
            case FIGHT -> Tidepool.COMBAT;
        };
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        int cx = width / 2, cy = height / 2, n = entries.size();
        hovered = aim.wedge(mouseX, mouseY, cx, cy, n, DEAD);
        // A soft dark disc, so the ring reads over sky and grass alike.
        for (int dy = -DISC; dy <= DISC; dy++) {
            int half = (int) Math.sqrt(DISC * DISC - dy * dy);
            g.fill(cx - half, cy + dy, cx + half, cy + dy + 1, 0x58070D10);
        }
        for (int i = 0; i < n; i++) {
            OrderWheel.Entry e = entries.get(i);
            double sin = Math.sin(Math.toRadians(i * 360.0 / n)), cos = Math.cos(Math.toRadians(i * 360.0 / n));
            int x = cx + (int) Math.round(sin * RING), y = cy - (int) Math.round(cos * RING);
            boolean on = i == hovered;
            if (on) {
                // A dotted pointer from the middle, and a glow behind the chosen slot.
                for (int r = 40; r < RING - 14; r += 5) {
                    int px = cx + (int) Math.round(sin * r), py = cy - (int) Math.round(cos * r);
                    g.fill(px - 1, py - 1, px + 1, py + 1, Tidepool.GILT);
                }
                g.blitSprite(Tidepool.sprite("slot_glow"), x - 17, y - 17, 34, 34);
            }
            Tidepool.medallion(g, x - 12, y - 12, false);
            boolean spent = spent(e);
            if (spent) g.setColor(0.4f, 0.4f, 0.4f, 1);
            Tidepool.glyph(g, glyph(e), x - 8, y - 8);
            g.setColor(1, 1, 1, 1);
            Tidepool.medallionRim(g, x - 12, y - 12, false);
            String label = label(e);
            int w = font.width(label);
            // Side slots carry their label outward beside them; the top and bottom ones above and below.
            int lx = Math.abs(sin) < 0.3 ? x - w / 2 : sin > 0 ? x + 17 : x - 17 - w;
            int ly = Math.abs(sin) < 0.3 ? (cos > 0 ? y - 25 : y + 17) : y - 4;
            lx = Math.max(4, Math.min(width - w - 4, lx));
            g.fill(lx - 3, ly - 2, lx + w + 3, ly + 10, on ? 0xD0070D10 : 0x90070D10);
            if (on) g.renderOutline(lx - 4, ly - 3, w + 8, 14, Tidepool.SAND);
            g.drawString(font, label, lx, ly, spent ? Tidepool.MUTED : on ? Tidepool.GILT : tint(e.group), false);
        }
        if (hovered >= 0 && hovered < n) {
            OrderWheel.Entry e = entries.get(hovered);
            String group = spent(e) ? Tidepool.tr("chief_power.used") : Tidepool.tr("wheel.group." + e.group.name().toLowerCase(java.util.Locale.ROOT));
            Tidepool.centred(g, font, group, cx, cy - 10, tint(e.group), true);
            String name = Tidepool.fit(font, label(e), 2 * (RING - 16));
            Tidepool.glowText(g, font, name, cx - font.width(name) / 2, cy + 1, Tidepool.GILT, Tidepool.GILT_SHADOW);
        } else {
            g.fill(cx - 2, cy - 2, cx + 2, cy + 2, Tidepool.MUTED);
        }
        Tidepool.centred(g, font, Tidepool.tr(entries.contains(OrderWheel.Entry.FOCUS) ? "whistle.hint_fight" : "whistle.hint"), cx, Math.min(height - 12, cy + DISC + 14), Tidepool.TEXT, true);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (PlayerFormClient.ORDERS.matches(keyCode, scanCode)) {
            give();
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        hovered = WhistleRules.wedge(mouseX - width / 2.0, mouseY - height / 2.0, entries.size(), DEAD);
        give();
        return true;
    }

    @Override
    public void padAim(float x, float y) {
        aim.stick(x, y);
    }

    @Override
    public boolean touchPoints() { return hovered >= 0; }

    @Override
    public void padConfirm() {
        give();
    }

    private void give() {
        if (hovered >= 0 && hovered < entries.size())
            PacketDistributor.sendToServer(new WhistleOrderPayload(entries.get(hovered).ordinal()));
        else if (entries.contains(OrderWheel.Entry.FOCUS) && net.minecraft.Util.getMillis() - opened <= TAP_MILLIS)
            PacketDistributor.sendToServer(new WhistleOrderPayload(OrderWheel.Entry.FOCUS.ordinal()));
        onClose();
    }
}
