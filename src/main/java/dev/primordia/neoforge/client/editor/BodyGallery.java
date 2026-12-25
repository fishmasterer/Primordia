package dev.primordia.neoforge.client.editor;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Every body a creature can wear, as pictures side by side under a heading for each kind. A creature always wears exactly
 * one, so a click swaps it; the one worn is lit. The editor shows the body under the mouse on the creature itself.
 */
final class BodyGallery extends AbstractWidget {
    private static final int TILE_MIN = 32, HEAD_H = 11;

    /**
     * @param id     the body's part, or null for the classic one built from the spine
     * @param group  the heading it is under
     * @param tip    its name, and what it does if it does anything
     * @param locked not found yet
     */
    record Body(String id, String group, String tip, boolean locked) {}

    /** Where a body or a heading (body null) sits, from the top of the unscrolled list. */
    private record Spot(Body body, String heading, int x, int y) {}

    private final Theme theme;
    private final List<Spot> spots = new ArrayList<>();
    private final String worn;
    private final Supplier<Genome> creature;
    private final PartThumbs thumbs;
    private final double[] scroll;
    private final Consumer<Body> wear;
    private final int tile, tall;

    /** @param scroll one-element holder for the scroll offset in pixels, kept by the editor across rebuilds */
    BodyGallery(int x, int y, int w, int h, Theme theme, List<Body> bodies, String worn, Supplier<Genome> creature, PartThumbs thumbs,
                double[] scroll, Consumer<Body> wear) {
        super(x, y, w, h, Component.literal(Tidepool.tr("editor.bodies")));
        this.theme = theme;
        this.worn = worn;
        this.creature = creature;
        this.thumbs = thumbs;
        this.scroll = scroll;
        this.wear = wear;
        int room = w - 4, cols = Math.max(2, room / TILE_MIN);
        tile = room / cols;
        int at = 0, col = 0;
        String group = null;
        for (Body b : bodies) {
            if (!b.group().equals(group)) {
                if (col > 0) at += tile;
                group = b.group();
                spots.add(new Spot(null, group, 0, at));
                at += HEAD_H;
                col = 0;
            } else if (col == cols) {
                at += tile;
                col = 0;
            }
            spots.add(new Spot(b, null, col++ * tile, at));
        }
        tall = at + tile;
        clampScroll();
    }

    private int maxScroll() { return Math.max(0, tall - height); }

    private void clampScroll() { scroll[0] = Math.max(0, Math.min(maxScroll(), scroll[0])); }

    /** The body under the mouse, or null. */
    Body at(double mx, double my) {
        if (!isMouseOver(mx, my)) return null;
        double x = mx - getX(), y = my - getY() + scroll[0];
        for (Spot s : spots) if (s.body() != null && x >= s.x() && x < s.x() + tile && y >= s.y() && y < s.y() + tile) return s.body();
        return null;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        var font = Tidepool.font();
        Body hot = at(mouseX, mouseY);
        g.enableScissor(getX(), getY(), getX() + width, getY() + height);
        for (Spot s : spots) {
            int x = getX() + s.x(), y = getY() + s.y() - (int) scroll[0];
            if (y >= getY() + height || y + tile <= getY()) continue;
            if (s.body() == null) {
                g.drawString(font, Tidepool.fit(font, s.heading(), width - 4), x, y + 2, theme.head(), false);
                continue;
            }
            Body b = s.body();
            boolean on = java.util.Objects.equals(b.id(), worn);
            theme.button(g, x, y, tile - 2, tile - 2, b.locked() ? 3 : b == hot ? 1 : 0, on);
            thumbs.drawBody(g, b.id(), creature.get(), x + (tile - 2) / 2, y + (tile - 2) / 2, tile + 6); // measured corner to corner, so it fills the tile
            if (b.locked()) {
                g.pose().pushPose();
                g.pose().translate(0, 0, 200);
                Tidepool.icon(g, "lock", x + tile - 12, y + tile - 12);
                g.pose().popPose();
            }
        }
        g.disableScissor();
        if (maxScroll() > 0) {
            int knob = Math.max(10, height * height / tall), ky = getY() + (int) ((height - knob) * scroll[0] / maxScroll());
            g.fill(getX() + width - 2, getY(), getX() + width, getY() + height, 0x30000000);
            g.fill(getX() + width - 2, ky, getX() + width, ky + knob, theme.muted());
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        Body b = active && visible && button == 0 ? at(mx, my) : null;
        if (b == null) return false;
        if (!b.locked()) wear.accept(b);
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (!isMouseOver(mx, my) || maxScroll() == 0) return false;
        scroll[0] -= sy * tile;
        clampScroll();
        return true;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        out.add(NarratedElementType.TITLE, getMessage());
    }
}
