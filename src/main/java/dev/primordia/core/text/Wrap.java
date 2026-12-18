package dev.primordia.core.text;

import java.util.ArrayList;
import java.util.List;

/** Word wrapping for tooltips and cards, by character count. No Minecraft imports. */
public final class Wrap {
    private Wrap() {}

    /**
     * Splits {@code text} into lines of at most {@code width} characters, breaking at spaces. A single word longer
     * than the width gets a line of its own rather than being cut. Never returns an empty list.
     */
    public static List<String> lines(String text, int width) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.trim().split("\\s+")) {
            if (line.length() > 0 && line.length() + 1 + word.length() > width) {
                out.add(line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) line.append(' ');
            line.append(word);
        }
        out.add(line.toString());
        return out;
    }
}
