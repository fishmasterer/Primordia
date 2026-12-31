package dev.primordia.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** How wide a text of a screen is, from the mod's own font files as the game reads them, for tests with no game running. */
final class UiFont {
    private static final Path ASSETS = Path.of("src/main/resources/assets/primordia");
    private final Map<Character, Integer> wide = new HashMap<>();
    private final Map<String, String> lang = new HashMap<>();

    /** @param name {@code body} or {@code title} */
    UiFont(String name) throws Exception {
        for (JsonElement e : json("font/" + name + ".json").getAsJsonArray("providers")) {
            JsonObject p = e.getAsJsonObject();
            switch (p.get("type").getAsString()) {
                case "space" -> p.getAsJsonObject("advances").entrySet().forEach(a -> wide.putIfAbsent(a.getKey().charAt(0), a.getValue().getAsInt()));
                case "bitmap" -> {
                    BufferedImage art = ImageIO.read(ASSETS.resolve("textures/" + p.get("file").getAsString().replace("primordia:", "")).toFile());
                    var rows = p.getAsJsonArray("chars");
                    int cellW = art.getWidth() / rows.get(0).getAsString().length(), cellH = art.getHeight() / rows.size();
                    double scale = p.get("height").getAsDouble() / cellH;
                    for (int r = 0; r < rows.size(); r++) for (int c = 0; c < rows.get(r).getAsString().length(); c++) {
                        int last = 0;
                        for (int x = 0; x < cellW; x++) for (int y = 0; y < cellH; y++) if (art.getRGB(c * cellW + x, r * cellH + y) >>> 24 != 0) last = x + 1;
                        if (last > 0) wide.putIfAbsent(rows.get(r).getAsString().charAt(c), (int) (0.5 + last * scale) + 1);
                    }
                }
                default -> { }
            }
        }
        json("lang/en_us.json").entrySet().forEach(e -> lang.put(e.getKey(), e.getValue().getAsString()));
    }

    private static JsonObject json(String at) throws Exception {
        return JsonParser.parseString(Files.readString(ASSETS.resolve(at))).getAsJsonObject();
    }

    /** A line of the interface, {@code primordia.ui.} left out, with its arguments in. */
    String tr(String key, Object... args) {
        String s = lang.get("primordia.ui." + key);
        if (s == null) throw new IllegalArgumentException("No text " + key);
        return String.format(s.replace("[money]", lang.get("primordia.ui.money.name")), args);
    }

    /** Pixels, or an error for a letter the font has no picture of. */
    int width(String text) {
        int out = 0;
        for (char c : text.toCharArray()) {
            Integer w = wide.get(c);
            if (w == null) throw new IllegalArgumentException("The font has no '" + c + "' for: " + text);
            out += w;
        }
        return out;
    }
}
