package dev.primordia.neoforge.test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.primordia.core.voice.Voice;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.voice.Voices;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Primordia's own sound events: all registered, all defined in sounds.json, all with a subtitle. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class SoundGameTests {
    private SoundGameTests() {}

    private static JsonObject json(String path) {
        try (InputStream in = SoundGameTests.class.getResourceAsStream(path)) {
            if (in == null) throw new IllegalStateException("missing " + path);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @GameTest(template = "floor", batch = "sound")
    public static void everyEventIsDefinedWithSubtitle(GameTestHelper helper) {
        JsonObject sounds = json("/assets/primordia/sounds.json");
        JsonObject lang = json("/assets/primordia/lang/en_us.json");
        int n = 0;
        for (var holder : PrimordiaSounds.SOUNDS.getEntries()) {
            helper.assertTrue(holder.isBound(), "Sound not registered: " + holder.getId());
            String path = holder.getId().getPath();
            helper.assertTrue(sounds.has(path), "No sounds.json entry for " + path);
            JsonObject def = sounds.getAsJsonObject(path);
            helper.assertTrue(def.getAsJsonArray("sounds").size() > 0, "No sounds for " + path);
            String subtitle = def.get("subtitle").getAsString();
            helper.assertTrue(lang.has(subtitle), "No subtitle text for " + subtitle);
            for (var s : def.getAsJsonArray("sounds")) {
                String name = s.getAsJsonObject().get("name").getAsString();
                if (name.startsWith("primordia:")) {
                    String file = "/assets/primordia/sounds/" + name.substring("primordia:".length()) + ".ogg";
                    helper.assertTrue(SoundGameTests.class.getResource(file) != null, "Missing sound file " + file);
                }
            }
            n++;
        }
        helper.assertTrue(n == sounds.size(), "sounds.json has " + sounds.size() + " entries for " + n + " events");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "sound")
    public static void voicesPlayThroughOwnEvents(GameTestHelper helper) {
        for (String id : Voice.allSounds()) {
            var sound = Voices.sound(id);
            helper.assertTrue(sound != null && sound.getLocation().getNamespace().equals(Primordia.MODID),
                    "Voice sound " + id + " does not play through a Primordia event");
        }
        helper.succeed();
    }

    /** The client plays these by name, so a name with no event would only be noticed by ear. */
    @GameTest(template = "floor", batch = "sound")
    public static void everyPlaceSoundIsAnEvent(GameTestHelper helper) {
        JsonObject sounds = json("/assets/primordia/sounds.json");
        for (var bed : dev.primordia.core.voice.Places.Bed.values()) helper.assertTrue(sounds.has(bed.sound()), "No sound " + bed.sound());
        for (var life : dev.primordia.core.voice.Places.Life.values()) helper.assertTrue(sounds.has(life.sound()), "No sound " + life.sound());
        helper.succeed();
    }
}
