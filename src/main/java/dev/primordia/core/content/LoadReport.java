package dev.primordia.core.content;

import java.util.List;

/**
 * What one content load did: how many entries are live afterwards and every problem found. Problems never stop
 * a load: a bad entry is skipped (a built-in with the same id stays) and the rest still load.
 */
public record LoadReport(String registry, int live, int loaded, List<String> problems) {
    public LoadReport {
        problems = List.copyOf(problems);
    }

    public boolean ok() { return problems.isEmpty(); }

    public String summary() {
        return registry + ": " + live + " live (" + loaded + " from data)"
                + (problems.isEmpty() ? "" : ", " + problems.size() + " problem" + (problems.size() == 1 ? "" : "s"));
    }
}
