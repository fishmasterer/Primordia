package dev.primordia.neoforge.test;

import dev.primordia.neoforge.Primordia;
import net.minecraft.gametest.framework.GameTestRegistry;
import net.minecraft.gametest.framework.TestFunction;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

import java.util.List;
import java.util.regex.Pattern;

/**
 * {@code ./gradlew runGameTestServer -PgameTests=<regex>}: only the in-game tests whose name matches, to re-run failures.
 * {@code -PgameTestRepeat=<n>} runs each of them n times, each time in a batch and an arena of its own, to look for
 * flaky ones: every copy lands on other chunk borders and gets other entity ids and random numbers. Every test is
 * wrapped by {@link ArenaIsolation}, so none inherits what an earlier one left beside it.
 *
 * <p>{@code -PgameTestGroup=2/6} runs the second of six groups, which CI runs side by side ({@link TestGroups}), and
 * {@code -PgameTestReport=<file>} writes what was to run and what passed ({@link TestReport}).
 */
@EventBusSubscriber(modid = Primordia.MODID)
public final class OnlyTests {
    private OnlyTests() {}

    // The test server copies the list just after its data packs load, so this is the last moment to trim it.
    @SubscribeEvent
    static void pick(AddReloadListenerEvent e) {
        String only = System.getProperty("primordia.gameTests", "");
        var tests = GameTestRegistry.getAllTestFunctions();
        if (!only.isEmpty()) {
            Pattern p = Pattern.compile(only, Pattern.CASE_INSENSITIVE);
            tests.removeIf(t -> !p.matcher(t.testName()).find());
        }
        var picked = List.copyOf(tests);
        String group = System.getProperty("primordia.gameTestGroup", "");
        if (!group.isEmpty()) {
            var mine = TestGroups.of(group, picked.stream().map(TestFunction::batchName).toList());
            tests.removeIf(t -> !mine.contains(t.batchName()));
        }
        String report = System.getProperty("primordia.gameTestReport", "");
        // These classes are in the mod's jar too. Only the test server's own run sets this, so nobody's game gets a reporter that can end it.
        if (Boolean.getBoolean("primordia.gameTestServer")) TestReport.start(report.isEmpty() ? null : java.nio.file.Path.of(report), only, group, picked);
        // Each test first clears what earlier tests left beside its arena (ArenaIsolation).
        var wrapped = tests.stream().map(t -> new TestFunction(t.batchName(), t.testName(), t.structureName(), t.rotation(), t.maxTicks(), t.setupTicks(),
                t.required(), t.manualOnly(), t.maxAttempts(), t.requiredSuccesses(), t.skyAccess(), ArenaIsolation.wrap(t.function(), t.batchName()))).toList();
        tests.clear();
        tests.addAll(wrapped);
        int repeat = Integer.getInteger("primordia.gameTestRepeat", 1);
        var once = List.copyOf(tests);
        for (int i = 2; i <= repeat; i++) for (TestFunction t : once)
            tests.add(new TestFunction(t.batchName() + "_run" + i, t.testName(), t.structureName(), t.rotation(), t.maxTicks(), t.setupTicks(),
                    t.required(), t.manualOnly(), t.maxAttempts(), t.requiredSuccesses(), t.skyAccess(), t.function()));
    }
}
