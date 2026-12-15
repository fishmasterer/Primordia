package dev.primordia.neoforge.client.editor;

import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/** A slider over a real range [min, max] that reports changes and shows "Label: value". */
public class ValueSlider extends AbstractSliderButton {
    private final String label;
    private final double min, max;
    private final DoubleConsumer onChange;
    private final DoubleFunction<String> format;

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

    public double real() {
        return min + value * (max - min);
    }

    @Override
    protected void updateMessage() {
        setMessage(Component.literal(label + ": " + format.apply(real())));
    }

    /** Tidepool look: a sunken track, a stone handle with a gilt edge on hover, the label centred. */
    @Override
    protected void renderWidget(net.minecraft.client.gui.GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.blitSprite(dev.primordia.neoforge.client.ui.Tidepool.sprite("slider_track"), getX(), getY() + getHeight() / 2 - 3, getWidth(), 6);
        int hx = getX() + (int) (value * (getWidth() - 6));
        g.blitSprite(dev.primordia.neoforge.client.ui.Tidepool.sprite(isHoveredOrFocused() ? "slider_handle_hover" : "slider_handle"),
                hx, getY() + getHeight() / 2 - 6, 6, 12);
        var font = net.minecraft.client.Minecraft.getInstance().font;
        String text = getMessage().getString();
        g.drawString(font, text, getX() + (getWidth() - font.width(text)) / 2, getY() + (getHeight() - 8) / 2,
                active ? dev.primordia.neoforge.client.ui.Tidepool.TEXT : dev.primordia.neoforge.client.ui.Tidepool.FAINT, true);
    }

    @Override
    protected void applyValue() {
        onChange.accept(real());
    }
}
