package dev.primordia.core;

import dev.primordia.core.debug.TestGuides;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

/**
 * The systems on the Test menu's first page: run with {@code ./gradlew testGuideTests}. With the argument {@code write}
 * ({@code ./gradlew testChecklist}) it writes the release checklist from them instead.
 */
public final class TestGuideTests {
    private static final Path CHECKLIST = Path.of("docs/test-checklist.md");
    private static int passed, failed;

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }

    public static void main(String[] args) throws IOException {
        if (args.length > 0 && args[0].equals("write")) {
            Files.writeString(CHECKLIST, TestGuides.checklist());
            System.out.println("Wrote " + CHECKLIST);
            return;
        }
        Set<String> ids = new HashSet<>(), titles = new HashSet<>(), groups = new HashSet<>();
        String group = "";
        for (TestGuides.Guide g : TestGuides.ALL) {
            check(g.id() + " is one word, once", g.id().matches("[a-z_]+") && ids.add(g.id()) && titles.add(g.title()));
            if (!g.group().equals(group)) check(g.group() + " is one run in the list", groups.add(g.group()));
            group = g.group();
            check(g.id() + " has three to five steps", g.steps().size() >= 3 && g.steps().size() <= 5);
            check(g.id() + " has at most six shortcuts", g.shortcuts().size() <= 6);
            check(g.id() + " says its release", g.since().matches("\\d+\\.\\d+\\.\\d+"));
            for (TestGuides.Step s : g.steps())
                check(g.id() + " is short enough to read while playing: " + s.action(), !s.action().isBlank() && !s.expect().isBlank() && s.action().length() <= 130 && s.expect().length() <= 130);
        }
        check("docs/test-checklist.md is out of date: run ./gradlew testChecklist", Files.exists(CHECKLIST) && Files.readString(CHECKLIST).replace("\r", "").equals(TestGuides.checklist()));
        System.out.println("Test guide tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
