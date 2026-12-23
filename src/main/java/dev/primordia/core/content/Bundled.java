package dev.primordia.core.content;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** The mod's own files, read straight from it: what they say is known before any world is open. */
public final class Bundled {
    private Bundled() {}

    public static JsonElement json(String path) {
        try (InputStream in = open(path)) {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A list, one entry a line, without its empty lines and the ones that start with {@code #}. */
    public static List<String> lines(String path) {
        try (InputStream in = open(path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().map(String::strip).filter(s -> !s.isEmpty() && !s.startsWith("#")).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static InputStream open(String path) {
        InputStream in = Bundled.class.getResourceAsStream(path);
        if (in == null) throw new IllegalStateException("The mod has no " + path);
        return in;
    }
}
