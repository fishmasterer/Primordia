package dev.primordia.neoforge.test;

import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GlobalTestReporter;
import net.minecraft.gametest.framework.LogTestReporter;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.gametest.framework.TestReporter;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Writes down which tests there were for all groups together and which passed here, so that CI can check that the groups
 * between them ran every one ({@code .github/ci/check_game_tests.py}). The file is only written once the last test is
 * done: a run that crashed or was stopped leaves none, and that counts as a failure.
 */
final class TestReport implements TestReporter {
    private final TestReporter log = new LogTestReporter();
    private final Path file;
    private final List<String> lines = new ArrayList<>();
    private long last = System.nanoTime();

    private TestReport(Path file) {
        this.file = file;
    }

    static void start(Path file, String only, String group, List<TestFunction> all) {
        TestReport report = new TestReport(file);
        report.lines.add("only " + only);
        report.lines.add("group " + group);
        for (TestFunction t : all) report.lines.add("listed " + t.batchName() + " " + t.testName());
        GlobalTestReporter.replaceWith(report);
    }

    @Override
    public void onTestSuccess(GameTestInfo test) {
        log.onTestSuccess(test);
        done("passed", test);
    }

    @Override
    public void onTestFailed(GameTestInfo test) {
        log.onTestFailed(test);
        done("failed", test);
    }

    /** The time is since the test before, so a batch's times add up to how long the batch took. */
    private void done(String how, GameTestInfo test) {
        long now = System.nanoTime();
        lines.add(how + " " + test.getTestFunction().batchName() + " " + test.getTestName() + " " + (now - last) / 1_000_000);
        last = now;
    }

    @Override
    public void finish() {
        log.finish();
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.write(file, lines);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
