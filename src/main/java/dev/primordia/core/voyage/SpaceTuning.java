package dev.primordia.core.voyage;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * The Space stage's balance numbers that follow Spore's, from {@code data/primordia/space_tuning.json}. Sums of money are
 * written at Spore's size, there and in {@link Deals}, and turned into credits here by two scales: {@code price_scale} for
 * what is bought and given (a star, a gift) and {@code small_scale} for the small sums (peace, a paid strike, what a
 * downed ship drops), because in Spore a star costs over a hundred times what peace does. Built into the mod: a data pack
 * can't change them. Pure.
 */
public final class SpaceTuning {
    private SpaceTuning() {}

    private static final JsonObject FILE = load();
    /** Credits for one of Spore's coins. {@code price_scale} is that of {@link EmpireRules#fromSpore}. */
    private static final double PRICE = FILE.get("price_scale").getAsDouble(), SMALL = FILE.get("small_scale").getAsDouble();

    /** A price or a gift of this many of Spore's coins, in credits. */
    public static int price(double coins) {
        return (int) Math.round(coins * PRICE);
    }

    /** A small sum of this many of Spore's coins, in credits. */
    public static int small(double coins) {
        return (int) Math.round(coins * SMALL);
    }

    private static JsonObject load() {
        try (InputStream in = SpaceTuning.class.getResourceAsStream("/data/primordia/space_tuning.json")) {
            if (in == null) throw new IllegalStateException("No space_tuning.json");
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Spore's six levels of a fight, as an enemy ship's health at each. What grows with level grows by this curve. */
    private static final double[] BY_LEVEL = numbers("by_level");
    /** The last of the levels, which are counted from 0. */
    public static final int TOP_LEVEL = BY_LEVEL.length - 1;

    /** What grows with level is this many times the first level's: 1, 1.5, 2.5, 4, 6, 8. */
    public static double curve(int level) {
        return BY_LEVEL[Math.max(0, Math.min(TOP_LEVEL, level))] / BY_LEVEL[0];
    }

    /** A small sum the file gives for the first and the last level, at this level, in credits. */
    public static int sumAt(String name, int level) {
        double[] ends = numbers(name);
        return small(ends[0] + (ends[1] - ends[0]) * (curve(level) - 1) / (curve(TOP_LEVEL) - 1));
    }

    private static double[] numbers(String name) {
        JsonArray a = FILE.getAsJsonArray(name);
        double[] out = new double[a.size()];
        for (int i = 0; i < out.length; i++) out[i] = a.get(i).getAsDouble();
        return out;
    }

    /** The file's small sum of this name, in credits. */
    static int sum(String name) {
        return small(FILE.get(name).getAsDouble());
    }

    /** The file's small sums of this name, in credits. */
    static int[] sums(String name) {
        return java.util.Arrays.stream(numbers(name)).mapToInt(SpaceTuning::small).toArray();
    }

    /** The file's prices of this name, in credits. */
    static int[] prices(String name) {
        return java.util.Arrays.stream(numbers(name)).mapToInt(SpaceTuning::price).toArray();
    }
}
