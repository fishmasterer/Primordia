package dev.primordia.neoforge.client.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

import java.util.function.BooleanSupplier;

/** Something to press in the thin style ({@link Fine}): the bone button, once on a screen for what it is all for, or a bare outlined word. */
public final class FinePress extends Button {
    private final boolean bone;
    private boolean gold;
    /** The key that does the same, drawn before the word, or "". */
    private String key = "";
    private int colour = 0xFFC9B894;
    private BooleanSupplier on = () -> false;
    /** Where it is, in fine pixels, and how wide. */
    private double fx, fy;
    private int wide;

    private FinePress(Component text, Runnable run, boolean bone) {
        super(0, 0, 0, 0, text, b -> run.run(), DEFAULT_NARRATION);
        this.bone = bone;
        setMessage(text);
    }

    public static FinePress plaque(String text, Runnable run) { return new FinePress(Component.literal(text), run, true); }

    /** The bone button in gold: at most one on a screen that has several. */
    public static FinePress gold(String text, Runnable run) {
        FinePress b = plaque(text, run);
        b.gold = true;
        return b;
    }

    /** A word, with a bone line under it while it is {@link #on}. */
    public static FinePress word(String text, Runnable run) { return new FinePress(Component.literal(text), run, false); }

    /** A word after the key that does the same. */
    public static FinePress key(String key, String text, Runnable run) {
        FinePress p = word(text, run);
        p.key = key;
        p.colour = 0xFFFFFAEA;
        p.setMessage(p.getMessage());
        return p;
    }

    /** The key it shows from now on. */
    public void setKey(String key) {
        if (key.equals(this.key)) return;
        this.key = key;
        setMessage(getMessage());
    }

    public FinePress on(BooleanSupplier on) { this.on = on; return this; }

    /** The colour of a word that is neither chosen nor pointed at. */
    public FinePress colour(int argb) {
        colour = argb;
        return this;
    }

    @Override
    public void setMessage(Component text) {
        super.setMessage(text);
        wide = Tidepool.font().width(text) + (bone ? 15 : before());
    }

    private int before() {
        return key == null || key.isEmpty() ? 0 : Fine.keyWide(key) + 3;
    }

    /** Whether it is the bone button, and not a word. */
    public boolean bone() { return bone; }

    /** How wide it is, in fine pixels. */
    public int wide() { return wide; }

    /** Its left edge, in the fine units it was placed with. */
    public double left() { return fx; }

    public double top() { return fy; }

    /** Moves it to a place in fine pixels. A word can be pressed a little way round it. */
    public FinePress at(double x, double y) {
        fx = x;
        fy = y;
        double unit = 1 / Fine.from(1);
        int pad = bone ? 0 : 3;
        setX((int) Math.floor((x - pad) * unit));
        setY((int) Math.floor((y - pad) * unit));
        setWidth((int) Math.ceil((wide + pad * 2) * unit));
        setHeight((int) Math.ceil((bone ? Fine.PLAQUE_H : 8 + pad * 2) * unit));
        return this;
    }

    @Override
    public void playDownSound(SoundManager sounds) { Tidepool.click(); }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        boolean hot = active && isHoveredOrFocused(), lit = on.getAsBoolean();
        try (Fine f = Fine.open(g)) {
            if (bone) {
                if (gold && active) g.setColor(1, 0.87f, 0.52f, 1);
                f.plaque(!active ? "off" : hot ? "hot" : "", fx, fy, wide);
                g.setColor(1, 1, 1, 1);
                g.pose().pushPose();
                g.pose().translate(Math.round(fx + 8), fy + 3.5, 0);
                g.drawString(Tidepool.font(), getMessage(), 0, 0, active ? 0xFF33200F : 0xFF5A4A38, false);
                g.pose().popPose();
            } else {
                if (before() > 0) f.key(key, fx, fy - 1.5, hot);
                f.say(getMessage(), fx + before(), fy, !active ? 0xFF8A7258 : lit ? 0xFFFFFAEA : hot ? 0xFFF0D08C : colour, 0);
                if (lit) f.rule(fx, fy + 9, wide);
            }
        }
    }
}
