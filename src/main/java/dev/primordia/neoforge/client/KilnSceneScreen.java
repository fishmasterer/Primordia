package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

/**
 * The Kiln's forge speaks (Spore parity C1), laid out like a call: on the left the speaker, a being of the forge's own
 * fire drawn as a living flame; on the right what it says, written out as it is said, one line at a time. Next moves
 * on; the last line closes it. It can be heard again at the hearth.
 */
public class KilnSceneScreen extends Screen {
    private static final Theme T = Theme.VOYAGE;
    private static final int W = 360, H = 200;

    private final List<String> lines = new ArrayList<>();
    private final int left;
    private int at;
    private long began;
    private TidepoolButton next;

    public KilnSceneScreen(CompoundTag scene) {
        super(Component.translatable("primordia.ui.kiln.title"));
        for (Tag t : scene.getList("Lines", Tag.TAG_COMPOUND)) {
            CompoundTag x = (CompoundTag) t;
            Object[] args = x.getList("Args", Tag.TAG_STRING).stream().map(Tag::getAsString).toArray();
            lines.add(Component.translatable("primordia.kiln.voice." + x.getString("Key"), args).getString());
        }
        left = scene.getInt("Left");
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = Tidepool.frame(width, height, W, H);
        next = addRenderableWidget(TidepoolButton.tide(Component.literal(label()), b -> advance()).theme(T).primary()
                .bounds(f.x() + f.w() - 90, f.y() + f.h() - 26, 80, Tidepool.BUTTON_H).build());
        began = System.currentTimeMillis();
    }

    private String label() {
        return Tidepool.tr(at + 1 >= lines.size() ? "kiln.close" : "kiln.next");
    }

    private void advance() {
        if (shown() < current().length()) { // a press while it speaks finishes the line first
            began = 0;
            return;
        }
        if (at + 1 >= lines.size()) {
            onClose();
            return;
        }
        at++;
        began = System.currentTimeMillis();
        next.setMessage(Component.literal(label()));
    }

    private String current() {
        return lines.isEmpty() ? "" : lines.get(at);
    }

    /** Letters of the current line written so far: about forty a second. */
    private int shown() {
        return began == 0 ? Integer.MAX_VALUE : (int) ((System.currentTimeMillis() - began) / 25);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        Tidepool.Rect f = Tidepool.frame(width, height, W, H);
        T.panel(g, f);
        T.titlePlate(g, font, Tidepool.tr("kiln.title"), f.cx(), f.y() - 6);
        int lw = 120, sx = f.x() + 10, sy = f.y() + 18, sh = f.h() - 50;
        T.card(g, sx, sy, lw, sh);
        flame(g, sx + 4, sy + 4, sx + lw - 4, sy + sh - 4);
        Tidepool.centred(g, font, Tidepool.tr("kiln.speaker"), sx + lw / 2, sy + sh + 4, T.head(), false);
        int tx = sx + lw + 12, tw = f.x() + f.w() - 10 - tx;
        String said = current();
        said = said.substring(0, Math.min(said.length(), shown()));
        int y = sy + 4;
        for (var l : font.split(Component.literal(said), tw)) {
            g.drawString(font, l, tx, y, T.text(), false);
            y += 11;
        }
        g.drawString(font, Tidepool.tr("kiln.progress", at + 1, lines.size()), tx, f.y() + f.h() - 20, T.muted(), false);
        if (at + 1 >= lines.size()) g.drawString(font, Tidepool.tr("kiln.left", left), tx, f.y() + f.h() - 32, T.head(), false);
        for (var r : renderables) r.render(g, mx, my, pt);
    }

    /** The speaker: tongues of fire that rise and lick, hotter at the heart, with two embers for eyes. */
    private void flame(GuiGraphics g, int x0, int y0, int x1, int y1) {
        g.fill(x0, y0, x1, y1, 0xFF1A0E08);
        double t = System.currentTimeMillis() / 1000.0;
        int cx = (x0 + x1) / 2, base = y1 - 6, w = x1 - x0, h = y1 - y0;
        for (int i = 0; i < 28; i++) {
            double phase = i * 1.7;
            double rise = ((t * 0.6 + i / 28.0) % 1.0);
            int r = (int) Mth.lerp(rise, w * 0.32, 2);
            int fx = cx + (int) (Math.sin(t * 2 + phase) * w * 0.12 * (1 - rise));
            int fy = base - (int) (rise * h * 0.8);
            int c = Tidepool.mix(rise < 0.3 ? 0xFFFFF0B0 : 0xFFFFB040, 0xFFB02A10, rise);
            g.fill(fx - r, fy - r / 2, fx + r, fy + r / 2, c);
        }
        int ey = base - (int) (h * 0.45);
        double blink = (t % 4) < 0.15 ? 0.2 : 1;
        g.fill(cx - 9, ey, cx - 5, ey + (int) Math.max(1, 3 * blink), 0xFFFFFFFF);
        g.fill(cx + 5, ey, cx + 9, ey + (int) Math.max(1, 3 * blink), 0xFFFFFFFF);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
