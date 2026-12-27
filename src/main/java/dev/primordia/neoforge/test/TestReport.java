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
 *
 * <p>With the last test done, the server only has to close, and now and then it gets stuck at that in Minecraft's chunk
 * unloading. So after {@link #CLOSING_SECONDS} the run is ended from here, with the result the tests gave, and what every
 * thread was doing goes to the log and {@code <file>.stuck}. A server stuck before the last test is done never gets here.
 */
final class TestReport implements TestReporter {
    /** Closing takes a second or two. */
    private static final long CLOSING_SECONDS = 60;
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private final TestReporter log = new LogTestReporter();
    /** Null if no report was asked for. */
    private final Path file;
    private final List<String> lines = new ArrayList<>();
    private boolean failed;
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
        failed = true;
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
        write("", lines);
        Thread end = new Thread(this::endIfStuck, "Game test end");
        end.setDaemon(true); // a server that closes by itself doesn't wait for this
        end.start();
    }

    private void endIfStuck() {
        try {
            Thread.sleep(CLOSING_SECONDS * 1000);
        } catch (InterruptedException e) {
            return;
        }
        int result = failed || exiting() ? 1 : 0;
        try {
            String threads = SteadyTests.threads();
            LOG.error("Game tests: all done, but the server is still closing after {} seconds, so it is ended here with {}. Every thread: {}", CLOSING_SECONDS, result, threads);
            write(".stuck", List.of(threads));
        } finally {
            Runtime.getRuntime().halt(result); // System.exit could get stuck as well
        }
    }

    /** Whether something already called System.exit: a crash while closing does, and its result can't be known here. */
    private static boolean exiting() {
        try {
            Thread hook = new Thread(() -> {});
            Runtime.getRuntime().addShutdownHook(hook);
            Runtime.getRuntime().removeShutdownHook(hook);
            return false;
        } catch (IllegalStateException e) {
            return true;
        }
    }

    private void write(String ending, List<String> what) {
        if (file == null) return;
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.write(Path.of(file + ending), what);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
