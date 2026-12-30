package dev.primordia.core.phone;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.Optional;

/**
 * What a phone says to the game, one JSON object a line (docs/phone.md). Reading it is kept apart from the game so that it can be
 * tested alone: every number is clamped to what a thumb can mean, and a line that makes no sense is no message at all.
 */
public final class PhoneWire {
    private PhoneWire() {}

    /** The contract's version; a hello names it. */
    public static final int VERSION = 1;
    /** A longer line is dropped unread. */
    public static final int MAX_LINE = 8192;
    /** The most a single look message may turn the view, in degrees, and the most text one message may type. */
    public static final float MAX_LOOK = 90;
    public static final int MAX_TEXT = 256;

    public sealed interface Msg permits Hello, Move, Look, Key, Pointer, Scroll, Text, Press, View, Away {}

    public record Hello(int version, String token) implements Msg {}

    /** The left thumb: {@code x} to the right and {@code y} ahead, each from -1 to 1 and together no longer than 1. */
    public record Move(float x, float y, boolean run) implements Msg {
        public boolean still() {
            return x == 0 && y == 0;
        }
    }

    /** A turn of the view in degrees; {@code dy} above zero looks down. */
    public record Look(float dx, float dy) implements Msg {}

    /** A key binding by its name, such as {@code key.jump} or {@code key.primordia.heavy}. */
    public record Key(String id, boolean down) implements Msg {}

    public enum Phase { DOWN, MOVE, UP, CANCEL }

    /** A finger on a screen, as fractions of the picture; button 0 is the left and 1 the right. {@code held}: the phone has waited already, and this is a finger held still. */
    public record Pointer(Phase phase, float x, float y, int button, boolean held) implements Msg {}

    public record Scroll(float x, float y, float dx, float dy) implements Msg {}

    public record Text(String text) implements Msg {}

    /** A key that is no letter: Enter, Escape, Backspace, Tab and the arrows, by their GLFW codes. */
    public record Press(int code, int mods) implements Msg {}

    /** How the phone plays: the GUI scale it would like, 1 to 6 or 0 to leave it, and how it touches the world, or null to leave that. */
    public record View(int gui, TouchWords.Scheme scheme, boolean card) implements Msg {}

    /** The phone has dropped out, or is back. The app is still there. */
    public record Away(boolean on) implements Msg {}

    public static Optional<Msg> read(String line) {
        if (line == null || line.isEmpty() || line.length() > MAX_LINE) return Optional.empty();
        JsonObject o;
        try {
            JsonElement e = JsonParser.parseString(line);
            if (!e.isJsonObject()) return Optional.empty();
            o = e.getAsJsonObject();
        } catch (RuntimeException e) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(switch (text(o, "t", "")) {
                case "hello" -> new Hello((int) num(o, "v", 0), text(o, "token", ""));
                case "move" -> move(num(o, "x", 0), num(o, "y", 0), flag(o, "run"));
                case "look" -> new Look(clamp(num(o, "dx", 0), -MAX_LOOK, MAX_LOOK), clamp(num(o, "dy", 0), -MAX_LOOK, MAX_LOOK));
                case "key" -> keyName(text(o, "id", "")) ? new Key(text(o, "id", ""), flag(o, "down")) : null;
                case "ptr" -> pointer(o);
                case "scroll" -> new Scroll(clamp(num(o, "x", 0.5f), 0, 1), clamp(num(o, "y", 0.5f), 0, 1), clamp(num(o, "dx", 0), -20, 20), clamp(num(o, "dy", 0), -20, 20));
                case "text" -> typed(text(o, "s", ""));
                case "press" -> press((int) num(o, "code", -1), (int) num(o, "mods", 0));
                case "view" -> new View((int) clamp(num(o, "gui", 0), 0, 6), switch (text(o, "scheme", "")) {
                    case "crosshair" -> TouchWords.Scheme.CROSSHAIR;
                    case "tap", "dpad" -> TouchWords.Scheme.TAP;
                    default -> null;
                }, flag(o, "card"));
                case "away" -> new Away(flag(o, "on"));
                default -> null;
            });
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private static Move move(float x, float y, boolean run) {
        x = clamp(x, -1, 1);
        y = clamp(y, -1, 1);
        float long2 = x * x + y * y;
        if (long2 > 1) {
            float by = (float) (1 / Math.sqrt(long2));
            x *= by;
            y *= by;
        }
        return new Move(x, y, run);
    }

    private static Msg pointer(JsonObject o) {
        Phase p = switch (text(o, "p", "")) {
            case "down" -> Phase.DOWN;
            case "move" -> Phase.MOVE;
            case "up" -> Phase.UP;
            case "cancel" -> Phase.CANCEL;
            default -> null;
        };
        if (p == null) return null;
        int b = (int) num(o, "b", 0);
        return new Pointer(p, clamp(num(o, "x", 0), 0, 1), clamp(num(o, "y", 0), 0, 1), b == 1 ? 1 : 0, p == Phase.DOWN && flag(o, "held"));
    }

    private static Msg typed(String s) {
        if (s.isEmpty()) return null;
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length() && out.length() < MAX_TEXT; i++) {
            char c = s.charAt(i);
            if (c >= ' ' && c != 127) out.append(c);
        }
        return out.isEmpty() ? null : new Text(out.toString());
    }

    /** The keys a phone may press on a screen: no function keys, which take screenshots and open the debug view. */
    private static Msg press(int code, int mods) {
        boolean ok = code == 32 || code >= 256 && code <= 269 || code >= 48 && code <= 57 || code >= 65 && code <= 90;
        return ok ? new Press(code, mods & 0xF) : null;
    }

    /** A binding's name, as Minecraft writes them: {@code key.} and then letters, digits, dots and underscores. */
    static boolean keyName(String id) {
        if (!id.startsWith("key.") || id.length() > 80) return false;
        for (int i = 4; i < id.length(); i++) {
            char c = id.charAt(i);
            if (!(c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '.' || c == '_')) return false;
        }
        return id.length() > 4;
    }

    private static String text(JsonObject o, String key, String or) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString() ? e.getAsString() : or;
    }

    private static float num(JsonObject o, String key, float or) {
        JsonElement e = o.get(key);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) return or;
        float f = e.getAsFloat();
        return Float.isFinite(f) ? f : or;
    }

    private static boolean flag(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean() && e.getAsBoolean();
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
