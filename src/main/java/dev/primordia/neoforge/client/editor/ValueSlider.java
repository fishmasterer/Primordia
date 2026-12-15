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

    @Override
    protected void applyValue() {
        onChange.accept(real());
    }
}
