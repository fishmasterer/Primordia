package dev.primordia.neoforge.test;

import java.util.Arrays;
import java.util.stream.Collectors;

/** Short call stacks for game test failure messages: only the mod's own frames, outside the tests. */
final class TestTraces {
    private TestTraces() {}

    /** The first few frames of {@code t} in the mod's own code, as "Class.method:line < ...". */
    static String ours(Throwable t) {
        return Arrays.stream(t.getStackTrace())
                .filter(f -> f.getClassName().startsWith("dev.primordia.") && !f.getClassName().startsWith("dev.primordia.neoforge.test."))
                .limit(5)
                .map(f -> f.getClassName().substring(f.getClassName().lastIndexOf('.') + 1) + "." + f.getMethodName() + ":" + f.getLineNumber())
                .collect(Collectors.joining(" < "));
    }
}
