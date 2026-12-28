package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Theme;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * A place with something to decide in it: a talk, a siege camp, a taken city. What can be done is a row of words along the bottom, in as many
 * rows as it takes. Under them is what the chosen one does, with nothing cut off, and the gold button that does it.
 */
abstract class WordsScreen extends PlaceScreen {
    static final int LINE = 12, WORDS = 14;

    record Said(String text, int colour) {}

    /** What the chosen word does, in lines that fit. */
    private List<Said> does = List.of();
    private int rows = 1;

    WordsScreen(Component title) { super(title); }

    @Override
    int tiles() { return 0; }

    @Override
    Theme theme() { return Theme.CIV; }

    @Override
    double factsY() { return h - 13 - LINE * Math.max(2, does.size()); }

    @Override
    double wordsY() { return factsY() - 17 - WORDS * (rows - 1); }

    @Override
    double shadeY() { return wordsY() - 18; }

    List<String> lines(String text, double room) {
        return text.isEmpty() ? List.of() : font.getSplitter().splitLines(text, (int) Math.max(60, room), Style.EMPTY).stream().map(q -> q.getString().strip()).toList();
    }

    /**
     * Lays out the bottom of the screen.
     *
     * @param words what can be done, and {@code right} what stands at the end of the first row, the last furthest right
     * @param gold  the button that does it, or null
     * @param says  what the chosen one does, a text for each colour
     */
    void lay(List<FinePress> words, List<FinePress> right, @Nullable FinePress gold, List<Said> says) {
        List<Said> all = new ArrayList<>();
        for (Said s : says) for (String l : lines(s.text(), w - 2 * EDGE - (gold == null ? 0 : gold.wide() + 14))) all.add(new Said(l, s.colour()));
        does = all;
        double until = w - EDGE, x = EDGE;
        for (FinePress b : right) until -= b.wide() + 13;
        List<double[]> at = new ArrayList<>();
        rows = 1;
        for (FinePress b : words) {
            if (x > EDGE && x + b.wide() > until) {
                x = EDGE;
                rows++;
            }
            at.add(new double[]{x, rows - 1});
            x += b.wide() + 13;
        }
        for (int i = 0; i < words.size(); i++) addRenderableWidget(words.get(i)).at(at.get(i)[0], wordsY() + WORDS * at.get(i)[1]);
        double end = w - EDGE;
        for (FinePress b : right.reversed()) {
            end -= b.wide();
            addRenderableWidget(b).at(end, wordsY());
            end -= 13;
        }
        if (gold != null) addRenderableWidget(gold).at(w - EDGE - gold.wide(), h - 26);
    }

    void does(Fine f) { for (int i = 0; i < does.size(); i++) f.say(Component.literal(does.get(i).text()), EDGE, factsY() + i * LINE, does.get(i).colour(), 0); }

    /** Something said, on a shade in the middle over the words: {@code n} of its lines, from {@code first}. */
    void aloud(Fine f, List<Said> said, int first, int n) {
        double wide = said.stream().mapToInt(s -> font.width(s.text())).max().orElse(0) + 12, x = (w - wide) / 2, y = wordsY() - 10 - 11 * n;
        f.box(x, y - 3, wide, 11 * n + 5, 0x96160F0B);
        for (int i = 0; i < n; i++) f.say(Component.literal(said.get(first + i).text()), x + 6, y + 11 * i, said.get(first + i).colour(), 0);
        if (n == said.size()) return;
        double high = 11 * n + 5, part = high * n / said.size(); // how far it has been read, at the side
        f.box(x + wide - 2, y - 3 + (high - part) * first / (said.size() - n), 2, part, SOFT);
    }

    /** Names keep off the lines at the top. */
    @Override
    boolean words(double x, double y, double wide) { return corners(x, y, wide); }
}
