package dev.primordia.core.phone;

import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The game's words for somebody who has a phone in their hands and no mouse or keyboard. Most follow by rule: a click is a tap, and a right click in the world is
 * using something. What a rule can't say well stands in {@code touch_words.json}, by the key of the words it replaces. {@code PhoneTests} goes through every
 * line of the game and fails on one that still names a mouse or a key.
 */
public final class TouchWords {
    private TouchWords() {}

    /** How the phone plays in the world: with buttons and a crosshair, or by tapping things themselves. */
    public enum Scheme { CROSSHAIR, TAP }

    private static final Map<String, String> OWN = own();

    private record Rule(Pattern from, String button, String tap) {}

    private static Rule rule(String from, String button, String tap) {
        return new Rule(Pattern.compile(from), button, tap);
    }

    /** In the world. */
    private static final Rule[] WORLD = {
            rule("\\bSneak and right-click\\b", "Sneak and use", "Sneak and tap"), rule("\\bsneak and right-click\\b", "sneak and use", "sneak and tap"),
            rule("\\bRight-click(?=:)", "Use", "Tap"), rule("\\bRight-click\\b", "Use", "Tap"), rule("\\bright-clicking\\b", "using", "tapping"), rule("\\bright-click\\b", "use", "tap"),
            rule("\\bLeft-click\\b", "Attack", "Hold a finger on it: that"), rule("\\bleft-click\\b", "attack", "hold a finger on")};
    /** In the world, about somebody: a tap would hit them. The lines are those with a {@code hold:<key>} in the file. */
    private static final Rule[] SOMEBODY = {
            rule("\\bSneak( and| \\+) right-click\\b", "", "Sneak$1 hold a finger on"), rule("\\bsneak( and| \\+) right-click\\b", "", "sneak$1 hold a finger on"),
            rule("\\bRight-click\\b", "", "Hold a finger on"), rule("\\bright-click\\b", "", "hold a finger on")};
    /** Everywhere. A right click on a screen has no rule: what holding a finger does there differs, so each has words of its own. */
    private static final Rule[] BOTH = {
            rule("\\b(ability|power|jump) key(s?)\\b", "$1 button$2", "$1 button$2"),
            rule("\\bDouble-click\\b", "Double-tap", "Double-tap"), rule("\\bdouble-click\\b", "double-tap", "double-tap"),
            rule("\\bClicks\\b", "Taps", "Taps"), rule("\\bclicks\\b", "taps", "taps"), rule("\\bClicking\\b", "Tapping", "Tapping"), rule("\\bclicking\\b", "tapping", "tapping"),
            rule("\\bClick\\b", "Tap", "Tap"), rule("\\bclick\\b", "tap", "tap")};

    private static Map<String, String> own() {
        Map<String, String> out = new HashMap<>();
        try (InputStream in = TouchWords.class.getResourceAsStream("/assets/primordia/touch_words.json")) {
            if (in != null) for (var e : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().entrySet()) out.put(e.getKey(), e.getValue().getAsString());
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("touch_words.json can't be read", e);
        }
        return Map.copyOf(out);
    }

    /** The keys that have words of their own here. */
    public static Iterable<String> keys() {
        return OWN.keySet();
    }

    /** Whether words are about the world and not about the screen they are read on. */
    static boolean world(String key) {
        return !key.startsWith("primordia.ui.") || key.startsWith("primordia.ui.journal.") || key.startsWith("primordia.ui.team.")
                || key.startsWith("primordia.ui.town.") || key.startsWith("primordia.ui.plans.");
    }

    /**
     * The words of a key as a phone's player reads them. In the file, {@code own#tap} is for tapping things themselves, and {@code hold:own} marks a
     * line whose right click is on somebody.
     */
    public static String say(String key, String words, Scheme scheme) {
        String own = scheme == Scheme.TAP ? OWN.getOrDefault(key + "#tap", OWN.get(key)) : OWN.get(key);
        if (own != null) return own;
        // Many a tip ends with its key.
        if (key.contains("primordia")) words = words.replaceAll(" \\([A-Z]\\)(?=\\.$)", "");
        if (!key.contains("primordia") || !words.contains("lick") && !words.contains(" key")) return words;
        if (scheme == Scheme.TAP && OWN.containsKey("hold:" + key)) for (Rule r : SOMEBODY) words = r.from.matcher(words).replaceAll(r.tap);
        for (Rule[] rules : world(key) ? new Rule[][] {WORLD, BOTH} : new Rule[][] {BOTH})
            for (Rule r : rules) words = r.from.matcher(words).replaceAll(scheme == Scheme.TAP ? r.tap : r.button);
        return words;
    }

    /** A key binding's name as a button's: a short one of its own, or without what is in brackets or after a stroke. */
    public static String label(String key, String name) {
        String own = OWN.get("label:" + key);
        if (own != null) return own;
        int end = name.length();
        for (String from : new String[] {" (", " / ", "/"}) {
            int at = name.indexOf(from);
            if (at > 0) end = Math.min(end, at);
        }
        return name.substring(0, end).strip();
    }
}
