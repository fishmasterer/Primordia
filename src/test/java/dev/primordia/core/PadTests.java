package dev.primordia.core;

import dev.primordia.core.pad.PadSeats;
import dev.primordia.core.pad.PadShare;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

/** Dependency-free checks for controllers: one for each splitscreen window, and that every screen works on one. Run with {@code ./gradlew padTests}. */
public final class PadTests {
    private static int passed, failed;

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0) { // another window: holds a controller until it is stopped
            PadSeats seats = new PadSeats(Path.of(args[0]));
            System.out.println(seats.claim(args[1]) ? "held" : "taken");
            System.in.read();
            return;
        }
        oneWindow();
        twoWindows();
        anotherGame();
        screens();
        defaults();
        System.out.println("Pad tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void oneWindow() throws Exception {
        Path dir = Files.createTempDirectory("pads");
        try (PadSeats a = new PadSeats(dir)) {
            PadShare one = new PadShare(a);
            check("alone, any controller will do", !one.split() && one.mayUse("x", false, false, true) && one.tick("x") && one.mayUse("y", true, true, true));
            check("and the window keeps the last one used", one.tick("y") && "y".equals(one.mine()));
            check("keyboard and mouse use none", one.tick(null) && "y".equals(one.mine()));
        }
    }

    private static void twoWindows() throws Exception {
        Path dir = Files.createTempDirectory("pads");
        try (PadSeats a = new PadSeats(dir)) {
            PadShare one = new PadShare(a);
            one.tick("x");
            try (PadSeats b = new PadSeats(dir)) {
                PadShare two = new PadShare(b);
                for (int i = 0; i < PadShare.LOOK; i++) one.tick("x");
                check("both windows know of the other", one.split() && two.split());
                check("a window never takes another's", !two.mayUse("x", true, false, true) && !two.tick("x"));
                check("nor one that only happens to be plugged in", !two.mayUse("y", false, false, true));
                check("it takes a free one that is pressed", two.mayUse("y", true, false, true) && two.tick("y") && "y".equals(two.mine()));
                check("each keeps its own while the other is pressed", !one.mayUse("y", true, true, true) && !two.mayUse("x", true, true, true) && !two.mayUse("z", true, true, true));
                check("its own is always its own", one.mayUse("x", false, true, false) && one.tick("x"));
                check("unplugged, it doesn't fall back on another's", !one.mayUse("y", true, false, true));
                check("in front, both sticks let nothing go", !holds(one, true) && "x".equals(one.mine()));
                check("behind, they do", holds(one, false) && one.mine() == null);
                check("then the window in front can't have a second", !two.mayUse("x", true, true, true));
                boolean soon = false;
                for (int i = 0; i < PadShare.WAIT; i++) {
                    one.tick(null);
                    soon |= one.mayUse("x", true, false, false);
                }
                one.tick(null);
                check("a window behind takes a free one only after a moment", !soon && one.mayUse("x", true, false, false));
            }
            for (int i = 0; i < PadShare.LOOK; i++) one.tick("x");
            check("alone again, any will do", !one.split() && one.mayUse("y", true, true, true));
        }
    }

    private static boolean holds(PadShare s, boolean front) {
        for (int i = 0; i < PadShare.LET_GO; i++) if (s.letGo(true, front)) return true;
        return false;
    }

    /** The windows are games of their own, so the locks have to hold between them, and go when one is killed. */
    private static void anotherGame() throws Exception {
        Path dir = Files.createTempDirectory("pads");
        Process p = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp", System.getProperty("java.class.path"),
                PadTests.class.getName(), dir.toString(), "x").redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try (PadSeats a = new PadSeats(dir)) {
            check("another game holds its controller", "held".equals(new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream())).readLine()));
            check("and it is seen from here", a.others() && !a.claim("x") && a.claim("y"));
            a.others();
            check("looking doesn't drop what we hold", "y".equals(a.mine()));
            p.destroyForcibly().waitFor();
            check("a game that is killed leaves nothing", !a.others() && a.claim("x"));
        } finally {
            p.destroyForcibly();
        }
    }

    /** A screen that is clicked or scrolled outside its widgets has to say how a controller works it. */
    /** A default for a button that no binding has does nothing, and says nothing. */
    private static void defaults() throws Exception {
        String bridge = Files.readString(Path.of("src/main/java/dev/primordia/neoforge/compat/controlify/PrimordiaControlify.java"));
        var ids = Pattern.compile("\"primordia:(\\w+)\"").matcher(Files.readString(Path.of("src/main/resources/assets/controlify/controllers/default_bind/default.json")));
        while (ids.find()) check("the button for " + ids.group(1) + " is bound", bridge.contains('"' + ids.group(1) + '"'));
    }

    private static void screens() throws Exception {
        String bridge = Files.readString(Path.of("src/main/java/dev/primordia/neoforge/compat/controlify/PrimordiaControlify.java"));
        Pattern plain = Pattern.compile("(?<!abstract )class (\\w+) extends (Screen|SceneScreen)\\b"), clicked = Pattern.compile("boolean mouse(Clicked|Scrolled)\\(");
        List<String> missing;
        try (var files = Files.walk(Path.of("src/main/java/dev/primordia/neoforge"))) {
            missing = files.filter(f -> f.toString().endsWith("Screen.java")).map(f -> {
                try {
                    String s = Files.readString(f);
                    var m = plain.matcher(s);
                    return m.find() && (m.group(2).equals("SceneScreen") || clicked.matcher(s).find()) && !bridge.contains(m.group(1) + ".class") ? m.group(1) : null;
                } catch (java.io.IOException e) {
                    return f + ": " + e;
                }
            }).filter(java.util.Objects::nonNull).toList();
        }
        check("every clicked screen is in PrimordiaControlify (pointer(X.class) if nothing else fits): " + missing, missing.isEmpty());
    }
}
