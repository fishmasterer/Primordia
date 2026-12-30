package dev.primordia.core;

import com.google.gson.JsonParser;
import dev.primordia.core.phone.Finger;
import dev.primordia.core.phone.Finger.Slide;
import dev.primordia.core.phone.PhoneWire;
import dev.primordia.core.phone.PhoneWire.Key;
import dev.primordia.core.phone.PhoneWire.Look;
import dev.primordia.core.phone.PhoneWire.Move;
import dev.primordia.core.phone.PhoneWire.Phase;
import dev.primordia.core.phone.PhoneWire.Pointer;
import dev.primordia.core.phone.PhoneWire.Press;
import dev.primordia.core.phone.PhoneWire.Scroll;
import dev.primordia.core.phone.PhoneWire.Text;
import dev.primordia.core.phone.PhoneWire.View;
import dev.primordia.core.phone.TouchWords;
import dev.primordia.core.phone.TouchWords.Scheme;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Dependency-free checks of what a phone may say to the game (docs/phone.md). Run with {@code ./gradlew phoneTests}. */
public final class PhoneTests {
    private static int passed, failed;

    public static void main(String[] args) throws Exception {
        Object m = PhoneWire.read("{\"t\":\"move\",\"x\":0.5,\"y\":-0.25,\"run\":true}").orElse(null);
        check("a move is read", m instanceof Move v && v.x() == 0.5f && v.y() == -0.25f && v.run());
        m = PhoneWire.read("{\"t\":\"move\",\"x\":9,\"y\":9}").orElse(null);
        check("a stick pushed past its rim is no faster than one at its rim", m instanceof Move v && Math.abs(Math.hypot(v.x(), v.y()) - 1) < 1e-4 && !v.run());
        m = PhoneWire.read("{\"t\":\"move\"}").orElse(null);
        check("a move with nothing in it is a thumb lifted", m instanceof Move v && v.still());
        m = PhoneWire.read("{\"t\":\"look\",\"dx\":1e9,\"dy\":-3}").orElse(null);
        check("a look is clamped", m instanceof Look v && v.dx() == PhoneWire.MAX_LOOK && v.dy() == -3);
        m = PhoneWire.read("{\"t\":\"look\",\"dx\":\"NaN\",\"dy\":2}").orElse(null);
        check("a look with a number that is none turns only the other way", m instanceof Look v && v.dx() == 0 && v.dy() == 2);

        m = PhoneWire.read("{\"t\":\"key\",\"id\":\"key.primordia.heavy\",\"down\":true}").orElse(null);
        check("a key is read", m instanceof Key v && v.id().equals("key.primordia.heavy") && v.down());
        check("a key with no name is nothing", PhoneWire.read("{\"t\":\"key\",\"down\":true}").isEmpty());
        check("a key with an odd name is nothing", PhoneWire.read("{\"t\":\"key\",\"id\":\"key.a b\",\"down\":true}").isEmpty()
                && PhoneWire.read("{\"t\":\"key\",\"id\":\"jump\",\"down\":true}").isEmpty() && PhoneWire.read("{\"t\":\"key\",\"id\":\"key.\",\"down\":true}").isEmpty());

        m = PhoneWire.read("{\"t\":\"ptr\",\"p\":\"down\",\"x\":0.25,\"y\":2,\"b\":1}").orElse(null);
        check("a pointer stays on the picture", m instanceof Pointer v && v.phase() == Phase.DOWN && v.x() == 0.25f && v.y() == 1 && v.button() == 1);
        m = PhoneWire.read("{\"t\":\"ptr\",\"p\":\"up\",\"x\":0,\"y\":0,\"b\":7}").orElse(null);
        check("a finger isn't held unless the phone says so", m instanceof Pointer v && !v.held()
                && PhoneWire.read("{\"t\":\"ptr\",\"p\":\"down\",\"x\":0,\"y\":0,\"held\":true}").orElse(null) instanceof Pointer h && h.held()
                && PhoneWire.read("{\"t\":\"ptr\",\"p\":\"up\",\"x\":0,\"y\":0,\"held\":true}").orElse(null) instanceof Pointer u && !u.held());
        check("a pointer has two buttons", m instanceof Pointer v && v.phase() == Phase.UP && v.button() == 0);
        check("a pointer with no phase is nothing", PhoneWire.read("{\"t\":\"ptr\",\"x\":0,\"y\":0}").isEmpty());
        m = PhoneWire.read("{\"t\":\"scroll\",\"dy\":-500}").orElse(null);
        check("a scroll is clamped and falls in the middle", m instanceof Scroll v && v.dy() == -20 && v.x() == 0.5f && v.y() == 0.5f);

        m = PhoneWire.read("{\"t\":\"text\",\"s\":\"Hi\\n\\u0007 there\"}").orElse(null);
        check("typed text loses what is no character", m instanceof Text v && v.text().equals("Hi there"));
        m = PhoneWire.read("{\"t\":\"text\",\"s\":\"" + "x".repeat(1000) + "\"}").orElse(null);
        check("typed text has an end", m instanceof Text v && v.text().length() == PhoneWire.MAX_TEXT);
        check("no text is nothing", PhoneWire.read("{\"t\":\"text\",\"s\":\"\"}").isEmpty());
        m = PhoneWire.read("{\"t\":\"press\",\"code\":256}").orElse(null);
        check("Escape may be pressed", m instanceof Press v && v.code() == 256 && v.mods() == 0);
        check("F3 and F2 may not", PhoneWire.read("{\"t\":\"press\",\"code\":292}").isEmpty() && PhoneWire.read("{\"t\":\"press\",\"code\":291}").isEmpty());

        check("a phone says it is away, and back", PhoneWire.read("{\"t\":\"away\",\"on\":true}").orElse(null) instanceof PhoneWire.Away a && a.on()
                && PhoneWire.read("{\"t\":\"away\"}").orElse(null) instanceof PhoneWire.Away b && !b.on());
        check("a hello carries its token", PhoneWire.read("{\"t\":\"hello\",\"v\":1,\"token\":\"abc\"}").orElse(null) instanceof PhoneWire.Hello h && h.version() == 1 && h.token().equals("abc"));
        check("an unknown message is nothing", PhoneWire.read("{\"t\":\"dance\"}").isEmpty());
        check("what is no JSON is nothing", PhoneWire.read("move 1 2").isEmpty() && PhoneWire.read("[1]").isEmpty() && PhoneWire.read("").isEmpty() && PhoneWire.read(null).isEmpty());
        check("wrong kinds of value are nothing or their defaults", PhoneWire.read("{\"t\":5}").isEmpty() && PhoneWire.read("{\"t\":\"move\",\"x\":\"left\",\"y\":[1]}").orElse(null) instanceof Move v2 && v2.still());
        check("a line too long is dropped", PhoneWire.read("{\"t\":\"text\",\"s\":\"" + "y".repeat(PhoneWire.MAX_LINE) + "\"}").isEmpty());

        m = PhoneWire.read("{\"t\":\"view\",\"gui\":3,\"scheme\":\"tap\"}").orElse(null);
        check("a view says how the world is touched", m instanceof View v && v.gui() == 3 && v.scheme() == Scheme.TAP);
        check("a view may leave both as they are", PhoneWire.read("{\"t\":\"view\"}").orElse(null) instanceof View v3 && v3.gui() == 0 && v3.scheme() == null && !v3.card());
        check("a view says that the phone knows the card", PhoneWire.read("{\"t\":\"view\",\"card\":true}").orElse(null) instanceof View v4 && v4.card());

        fingers();
        words();

        System.out.println("Phone tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** What a finger did, one word a deed. */
    private static List<String> did(Slide slide, double[]... path) {
        List<String> out = new ArrayList<>();
        Finger f = new Finger(new Finger.Screen() {
            public Slide slide(double x, double y, double dx, double dy) { return slide; }
            public void tap(double x, double y) { out.add("tap " + (int) x + "," + (int) y); }
            public void press(double x, double y) { out.add("press " + (int) x + "," + (int) y); }
            public void drag(double x, double y, double dx, double dy) { out.add("drag " + (int) dx + "," + (int) dy); }
            public void release(double x, double y) { out.add("release " + (int) x + "," + (int) y); }
            public void wheel(double x, double y, int by) { out.add("wheel " + by); }
        });
        f.down(path[0][0], path[0][1]);
        for (int i = 1; i < path.length; i++) {
            if (path[i].length == 0) {
                f.cancel();
                return out;
            }
            if (i == path.length - 1) f.up(path[i][0], path[i][1]);
            else f.move(path[i][0], path[i][1]);
        }
        return out;
    }

    private static double[] at(double... xy) {
        return xy;
    }

    private static void fingers() {
        check("a finger that slips a little taps where it came down", did(Slide.DRAG, at(50, 50), at(52, 51), at(53, 52)).equals(List.of("tap 50,50")));
        check("a cancelled finger does nothing", did(Slide.DRAG, at(50, 50), at(51, 50), at()).isEmpty());
        check("a drag begins where the finger came down and loses none of its way", did(Slide.DRAG, at(50, 50), at(60, 50), at(65, 52), at(65, 52)).equals(List.of("press 50,50", "drag 10,0", "drag 5,2", "drag 0,0", "release 65,52")));
        check("a cancelled drag is let go", did(Slide.DRAG, at(50, 50), at(60, 50), at()).getLast().equals("release 60,50"));
        check("a swipe up a list goes on down it, a notch at a time", did(Slide.WHEEL, at(50, 100), at(50, 90), at(50, 72), at(50, 72)).equals(List.of("wheel -1", "wheel -1")));
        check("a swipe to the left along a row goes on along it", did(Slide.WHEEL, at(100, 50), at(80, 53), at(80, 53)).equals(List.of("wheel -1")));
        check("a swipe back goes back", did(Slide.WHEEL, at(50, 50), at(50, 80), at(50, 80)).equals(List.of("wheel 1", "wheel 1")));
        check("what is carried is put down where the finger is lifted", did(Slide.POINT, at(10, 10), at(40, 40), at(70, 80)).equals(List.of("tap 70,80")));
        check("a slide that means nothing does nothing", did(Slide.NONE, at(10, 10), at(40, 40), at(70, 80)).isEmpty());
    }

    /** What nobody with only a phone can do or see. */
    private static final Pattern NO_PHONE = Pattern.compile("(?i:click|\\bmouse\\b|\\bscroll|\\bshift (does|moves|to|for)\\b|\\bctrl\\b|\\benter opens|\\besc\\b|\\bhover (the|over a)|on hover|arrow keys|\\bcursor\\b|keyboard|delete (removes|takes)|\\(delete\\)|press delete|(?-i: \\([A-Z]\\)\\.$)"
            + "|(ability|power|jump|every|which|their|number|side) keys?\\b)|\\b(press|hold) [B-HJ-Z]\\b|\\bPress [B-Z]\\b|\\bPress Tab\\b");
    private static final Pattern FILLED = Pattern.compile("%(?:\\d\\$)?s|\\[money]");

    private static Map<String, String> read(String file) throws Exception {
        Map<String, String> out = new HashMap<>();
        for (var e : JsonParser.parseString(Files.readString(Path.of(file))).getAsJsonObject().entrySet()) if (e.getValue().isJsonPrimitive()) out.put(e.getKey(), e.getValue().getAsString());
        return out;
    }

    private static List<String> filled(String s) {
        List<String> out = new ArrayList<>();
        for (Matcher m = FILLED.matcher(s); m.find(); ) out.add(m.group());
        return out;
    }

    private static void words() throws Exception {
        Map<String, String> game = read("src/main/resources/assets/primordia/lang/en_us.json");
        for (Scheme scheme : Scheme.values()) for (var e : game.entrySet()) {
            // What only a controller or the test menu shows, and the names of the keys themselves.
            if (!e.getKey().contains("primordia") || e.getKey().startsWith("key.") || e.getKey().contains("_pad") || e.getKey().startsWith("primordia.ui.pad.")) continue;
            String says = TouchWords.say(e.getKey(), e.getValue(), scheme);
            Matcher m = NO_PHONE.matcher(says);
            check(e.getKey() + " on a phone (" + scheme + ") names " + (m.find() ? m.group() : "nothing") + ": " + says, !NO_PHONE.matcher(says).find());
        }
        for (String key : TouchWords.keys()) {
            if (key.startsWith("label:")) continue;
            if (key.startsWith("hold:")) {
                String line = game.get(key.substring(5));
                check("touch_words.json: " + key + " is a line about somebody to hold a finger on", line != null && TouchWords.say(key.substring(5), line, Scheme.TAP).toLowerCase().contains("hold a finger on")
                        && !TouchWords.say(key.substring(5), line, Scheme.CROSSHAIR).toLowerCase().contains("hold a finger on"));
                continue;
            }
            String of = key.endsWith("#tap") ? key.substring(0, key.length() - 4) : key;
            check("touch_words.json: " + key + " is a line of the game's", game.containsKey(of));
            if (game.containsKey(of)) check("touch_words.json: " + key + " has the same blanks", filled(game.get(of)).equals(filled(TouchWords.say(of, game.get(of), key.equals(of) ? Scheme.CROSSHAIR : Scheme.TAP))));
        }
        check("with a crosshair a right click is a use", TouchWords.say("primordia.ui.journal.x", "Right-click your Nest.", Scheme.CROSSHAIR).equals("Use your Nest."));
        check("and otherwise a tap", TouchWords.say("primordia.ui.journal.x", "Sneak and right-click it.", Scheme.TAP).equals("Sneak and tap it."));
        check("other mods' words are left alone", TouchWords.say("gui.other", "Click here", Scheme.TAP).equals("Click here"));
        check("a button has a short name", TouchWords.label("key.primordia.evade", "Evade (tap to sidestep, hold to brace)").equals("Evade") && TouchWords.label("key.use", "Use Item/Place Block").equals("Use"));
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}
