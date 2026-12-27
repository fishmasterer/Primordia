package dev.primordia.neoforge.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.mojang.logging.LogUtils;
import dev.primordia.core.debug.TestGuides;
import dev.primordia.core.debug.TestGuides.Guide;
import net.minecraft.client.Minecraft;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

/**
 * What a tester marked in the Test menu, step by step: works, or broken. Kept in {@code config/primordia-tests.json}, so it
 * holds across worlds and servers. A step whose words change counts as new, and has to be tried again.
 */
final class TestMarks {
    private TestMarks() {}

    private static final String WORKS = "works", BROKEN = "broken";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Map<String, String> marks;

    private static Path file() { return FMLPaths.CONFIGDIR.get().resolve("primordia-tests.json"); }

    private static Map<String, String> marks() {
        if (marks != null) return marks;
        marks = new TreeMap<>();
        try {
            if (Files.exists(file())) {
                Map<String, String> read = GSON.fromJson(Files.readString(file()), new TypeToken<Map<String, String>>() {}.getType());
                if (read != null) marks.putAll(read);
            }
        } catch (IOException | com.google.gson.JsonParseException e) {
            LogUtils.getLogger().warn("Couldn't read the test marks", e);
        }
        return marks;
    }

    private static void save() {
        try {
            Files.writeString(file(), GSON.toJson(marks()));
        } catch (IOException e) {
            LogUtils.getLogger().warn("Couldn't save the test marks", e);
        }
    }

    static boolean works(Guide g, int step) { return WORKS.equals(marks().get(TestGuides.key(g, g.steps().get(step)))); }

    static boolean broken(Guide g, int step) { return BROKEN.equals(marks().get(TestGuides.key(g, g.steps().get(step)))); }

    static boolean marked(Guide g, int step) { return works(g, step) || broken(g, step); }

    static boolean anyBroken(Guide g) {
        for (int i = 0; i < g.steps().size(); i++) if (broken(g, i)) return true;
        return false;
    }

    /** The step to do now, from 0: the first without a mark. As many as there are steps when all have one. */
    static int now(Guide g) {
        int i = 0;
        while (i < g.steps().size() && marked(g, i)) i++;
        return i;
    }

    static boolean done(Guide g) { return now(g) == g.steps().size(); }

    /** Marks a step and tells the server, which puts broken ones in the bug report. */
    static void mark(Guide g, int step, boolean works) {
        marks().put(TestGuides.key(g, g.steps().get(step)), works ? WORKS : BROKEN);
        save();
        tell(g, step, works);
    }

    static void unmark(Guide g, int step) {
        if (marks().remove(TestGuides.key(g, g.steps().get(step))) == null) return;
        save();
        tell(g, step, true);
    }

    /** Takes all its marks away, to test it again. */
    static void again(Guide g) {
        for (int i = 0; i < g.steps().size(); i++) unmark(g, i);
    }

    /** Before a bug report: the server forgets the marks when the player leaves, so it is told of every broken step again. */
    static void tellAll() {
        for (Guide g : TestGuides.ALL) for (int i = 0; i < g.steps().size(); i++) if (broken(g, i)) tell(g, i, false);
    }

    private static void tell(Guide g, int step, boolean works) {
        var p = Minecraft.getInstance().player;
        if (p != null) p.connection.sendCommand("primordia test mark " + g.id() + " " + (step + 1) + " " + (works ? WORKS : BROKEN));
    }
}
