package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** A button that takes hardly any room over a picture: its key in a small cap, then what it does. A screen's keys are learnt from it. */
final class KeyHint extends Button {
    static final int HIGH = 12;
    private static final int GOLD = 0xFFFFD65A;

    private final String cap, says, more;
    private final int moreColour;
    private final boolean on, wood;

    /**
     * @param cap  the key, or "" for one that has none
     * @param more a word after it in its own colour, or ""
     * @param on   whether what it does is on now
     * @param wood in the Vehicle Workshop's colours, not the Shipyard's
     */
    KeyHint(String cap, String says, String more, int moreColour, boolean on, boolean wood, OnPress press) {
        super(0, 0, wide(cap, says, more), HIGH, Component.literal(more.isEmpty() ? says : says + ", " + more), press, DEFAULT_NARRATION);
        this.cap = cap;
        this.says = says;
        this.more = more;
        this.moreColour = moreColour;
        this.on = on;
        this.wood = wood;
    }

    private static int wide(String cap, String says, String more) {
        Font f = Tidepool.font();
        return (cap.isEmpty() ? 0 : f.width(cap) + 7) + f.width(says) + (more.isEmpty() ? 0 : f.width(more) + 4) + 4;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Font f = Tidepool.font();
        boolean lit = active && isHoveredOrFocused();
        int x = getX() + 2, y = getY() + 2;
        g.fill(getX(), getY(), getX() + width, getY() + height, wood ? lit ? 0xE07A5230 : 0xC0241509 : lit ? 0xD0245A78 : 0x70061016);
        if (on) g.fill(getX(), getY() + height - 1, getX() + width, getY() + height, GOLD);
        if (!cap.isEmpty()) {
            int w = f.width(cap) + 4;
            g.fill(x - 1, y - 1, x - 1 + w, y + 9, wood ? active ? 0xFFE6D2A4 : 0xFF7A6648 : active ? 0xFFDCE8F0 : 0xFF5A6A74);
            g.drawString(f, cap, x + 1, y, wood ? 0xFF2E1D11 : 0xFF0A1A22, false);
            x += w + 3;
        }
        g.drawString(f, says, x, y, !active ? wood ? 0xFF97805F : 0xFF7A8A94 : lit || on ? 0xFFFFFFFF : wood ? 0xFFF3E2C2 : 0xFFDCE8F0, true);
        if (!more.isEmpty()) g.drawString(f, more, x + f.width(says) + 4, y, moreColour, true);
    }

    @Override
    public void playDownSound(net.minecraft.client.sounds.SoundManager sounds) {
        Tidepool.click();
    }
}
