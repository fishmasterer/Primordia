package dev.primordia.neoforge.client.editor;

import dev.primordia.core.genome.Paint;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/**
 * One ready colour scheme on the paint card, drawn as the creature would wear it: the body colour over a pale
 * belly band, with two marks in the pattern colour. A click puts the whole scheme on.
 */
final class HideChip extends AbstractWidget {
    private final Paint paint;
    private final java.util.function.BooleanSupplier worn;
    private final Runnable onPick;

    HideChip(int x, int y, int w, int h, Component name, Paint paint, java.util.function.BooleanSupplier worn, Runnable onPick) {
        super(x, y, w, h, name);
        this.paint = paint;
        this.worn = worn;
        this.onPick = onPick;
    }

    Paint paint() {
        return paint;
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        onPick.run();
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, worn.getAsBoolean() ? 0xFFFFFFFF : isHovered() ? 0xFFF0D58C : 0xFF000000);
        int belly = y + h * 2 / 3;
        g.fill(x, y, x + w, belly, 0xFF000000 | paint.base());
        g.fill(x, belly, x + w, y + h, 0xFF000000 | paint.accent());
        int mark = 0xFF000000 | paint.detail(), my = y + 2, mh = Math.max(2, belly - y - 4);
        g.fill(x + w / 4 - 1, my, x + w / 4 + 2, my + mh, mark);
        g.fill(x + w * 3 / 4 - 2, my, x + w * 3 / 4 + 1, my + mh, mark);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        defaultButtonNarrationText(out);
    }
}
