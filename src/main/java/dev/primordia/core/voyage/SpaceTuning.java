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
 * The Space stage's balance numbers that follow Spore's, from {@code data/primordia/space_tuning.json}: sums of money
 * are kept there at Spore's size, so their ratios can be read and checked, and turned into credits here. Built into the
 * mod: a data pack can't change them. Pure.
 *
 * <p>There are two scales, because Spore's prices lie too far apart for one: a star costs over a hundred times what
 * peace does, and credits are whole. What is bought (a star, as an embassy, a turret or a tool) goes by
 * {@link EmpireRules#fromSpore}; the small sums (peace, a paid strike, what a downed ship drops) go by the file's
 * {@code money_scale}, through {@link #credits}.
 */
public final class SpaceTuning {
    private SpaceTuning() {}

    private static final JsonObject FILE = load();

    /** Credits for one of Spore's coins, for the small sums. */
    public static final double MONEY_SCALE = FILE.get("money_scale").getAsDouble();

    private static JsonObject load() {
        try (InputStream in = SpaceTuning.class.getResourceAsStream("/data/primordia/space_tuning.json")) {
            if (in == null) throw new IllegalStateException("No space_tuning.json");
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A small sum of Spore's in credits. */
    static int credits(double coins) {
        return (int) Math.round(coins * MONEY_SCALE);
    }

    /** The file's sum of this name, in credits by the small sums' scale. */
    static int sum(String name) {
        return credits(FILE.get(name).getAsDouble());
    }

    /** The file's sums of this name, in credits by the small sums' scale. */
    static int[] sums(String name) {
        JsonArray a = FILE.getAsJsonArray(name);
        int[] out = new int[a.size()];
        for (int i = 0; i < out.length; i++) out[i] = credits(a.get(i).getAsDouble());
        return out;
    }

    /** The file's prices of this name, in credits by the scale of everything that is bought. */
    static int[] prices(String name) {
        JsonArray a = FILE.getAsJsonArray(name);
        int[] out = new int[a.size()];
        for (int i = 0; i < out.length; i++) out[i] = EmpireRules.fromSpore(a.get(i).getAsInt());
        return out;
    }
}
