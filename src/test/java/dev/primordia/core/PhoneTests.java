package dev.primordia.core;

import dev.primordia.core.phone.PhoneWire;
import dev.primordia.core.phone.PhoneWire.Key;
import dev.primordia.core.phone.PhoneWire.Look;
import dev.primordia.core.phone.PhoneWire.Move;
import dev.primordia.core.phone.PhoneWire.Phase;
import dev.primordia.core.phone.PhoneWire.Pointer;
import dev.primordia.core.phone.PhoneWire.Press;
import dev.primordia.core.phone.PhoneWire.Scroll;
import dev.primordia.core.phone.PhoneWire.Text;

/** Dependency-free checks of what a phone may say to the game (docs/phone.md). Run with {@code ./gradlew phoneTests}. */
public final class PhoneTests {
    private static int passed, failed;

    public static void main(String[] args) {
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

        check("a hello carries its token", PhoneWire.read("{\"t\":\"hello\",\"v\":1,\"token\":\"abc\"}").orElse(null) instanceof PhoneWire.Hello h && h.version() == 1 && h.token().equals("abc"));
        check("an unknown message is nothing", PhoneWire.read("{\"t\":\"dance\"}").isEmpty());
        check("what is no JSON is nothing", PhoneWire.read("move 1 2").isEmpty() && PhoneWire.read("[1]").isEmpty() && PhoneWire.read("").isEmpty() && PhoneWire.read(null).isEmpty());
        check("wrong kinds of value are nothing or their defaults", PhoneWire.read("{\"t\":5}").isEmpty() && PhoneWire.read("{\"t\":\"move\",\"x\":\"left\",\"y\":[1]}").orElse(null) instanceof Move v2 && v2.still());
        check("a line too long is dropped", PhoneWire.read("{\"t\":\"text\",\"s\":\"" + "y".repeat(PhoneWire.MAX_LINE) + "\"}").isEmpty());

        System.out.println("Phone tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}
