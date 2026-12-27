package dev.primordia.neoforge.client.ui;

import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/**
 * A slider over a real range [min, max] that reports changes and shows "Label: value". The scroll wheel and the
 * arrow keys nudge it a twentieth of its range (Shift: a hundredth), and double-clicking puts it back to its
 * default when it has one ({@link #resetTo}).
 */
public class ValueSlider extends AbstractSliderButton {
    /** A nudge: a twentieth of the range, or a hundredth with Shift. */
    static final double STEP = 0.05, FINE_STEP = 0.01;
    private static final long DOUBLE_CLICK_MS = 350;

    private final String label;
    private final double min, max;
    private final DoubleConsumer onChange;
    private final DoubleFunction<String> format;
    private double defaultValue = Double.NaN;
    /** The last click on any slider: a click may rebuild the screen, and its second half then lands on the slider's successor. */
    private static long lastClick;
    private static String lastClicked = "";

    public ValueSlider(int x, int y, int w, int h, String label, double min, double max, double initial,
                       DoubleFunction<String> format, DoubleConsumer onChange) {
        super(x, y, w, h, Component.empty(), (initial - min) / (max - min));
        this.label = label;
        this.min = min;
        this.max = max;
        this.format = format;
        this.onChange = onChange;
        this.value = Math.max(0, Math.min(1, this.value));
        updateMessage();
    }

    /** Double-clicking the slider sets it back to {@code value}. */
    public ValueSlider resetTo(double value) {
        this.defaultValue = value;
        setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                dev.primordia.neoforge.client.ui.Tidepool.tr("editor.slider.tip"))));
        setTooltipDelay(java.time.Duration.ofMillis(700));
        return this;
    }

    String label() { return label; }

    /** The value as it is written beside the label. */
    String shown() { return format.apply(real()); }

    public double real() {
        return min + value * (max - min);
    }

    @Override
    protected void updateMessage() {
        setMessage(Component.literal(label + ": " + format.apply(real())));
    }

    /** Tidepool look: a sunken track, a stone handle with a gilt edge on hover, the label centred. */
    @Override
    public void renderWidget(net.minecraft.client.gui.GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.blitSprite(dev.primordia.neoforge.client.ui.Tidepool.sprite("slider_track"), getX(), getY() + getHeight() / 2 - 3, getWidth(), 6);
        int hx = getX() + (int) (value * (getWidth() - 6));
        g.blitSprite(dev.primordia.neoforge.client.ui.Tidepool.sprite(isHoveredOrFocused() ? "slider_handle_hover" : "slider_handle"),
                hx, getY() + getHeight() / 2 - 6, 6, 12);
        var font = dev.primordia.neoforge.client.ui.Tidepool.font();
        String text = getMessage().getString();
        if (font.width(text) > getWidth()) { // two to a row on a small screen: never run into the slider beside it
            String shown = " " + format.apply(real());
            text = dev.primordia.neoforge.client.ui.Tidepool.fit(font, label, getWidth() - font.width(shown)) + shown;
        }
        g.drawString(font, text, getX() + (getWidth() - font.width(text)) / 2, getY() + (getHeight() - 8) / 2,
                active ? dev.primordia.neoforge.client.ui.Tidepool.TEXT : dev.primordia.neoforge.client.ui.Tidepool.FAINT, true);
    }

    /** Moves the handle by {@code delta} of the whole track, as a drag would. */
    void nudge(double delta) {
        double v = Math.max(0, Math.min(1, value + delta));
        if (v == value) return;
        value = v;
        updateMessage();
        applyValue();
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        long now = net.minecraft.Util.getMillis();
        String me = label + "@" + getX() + "," + getY();
        boolean twice = me.equals(lastClicked) && now - lastClick < DOUBLE_CLICK_MS;
        lastClick = twice ? 0 : now;
        lastClicked = me;
        if (twice && !Double.isNaN(defaultValue)) {
            nudge((defaultValue - min) / (max - min) - value);
            return;
        }
        super.onClick(mouseX, mouseY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!active || !visible || scrollY == 0) return false;
        nudge(Math.signum(scrollY) * (net.minecraft.client.gui.screens.Screen.hasShiftDown() ? FINE_STEP : STEP));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        boolean arrow = key == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT || key == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT;
        double was = value;
        // Vanilla decides whether the arrows change the value (focused by mouse or Tab) or move focus (controller);
        // when they change it, step a useful amount instead of one pixel.
        if (!super.keyPressed(key, scan, mods)) return false;
        if (arrow) {
            double step = (mods & org.lwjgl.glfw.GLFW.GLFW_MOD_SHIFT) != 0 ? FINE_STEP : STEP;
            value = was;
            nudge(key == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT ? -step : step);
        }
        return true;
    }

    @Override
    protected void applyValue() {
        onChange.accept(real());
    }
}
