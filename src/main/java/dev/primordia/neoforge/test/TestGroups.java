package dev.primordia.neoforge.test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Shares the batches of in-game tests out between groups that run side by side on machines of their own. A batch stays
 * whole, as its tests are made to run together. Every machine works out the same shares by itself: the longest batch
 * first, each to the group with the least to do so far. The times ({@code src/test/resources/game-test-seconds.txt})
 * only balance the groups: whatever they say, each batch is in exactly one.
 */
final class TestGroups {
    private TestGroups() {}

    private static final double UNLISTED_SECONDS = 0.5;

    /** The batches of a group written as "2/6", out of the batch name of every test. */
    static Set<String> of(String group, Collection<String> batchOfEachTest) {
        String[] parts = group.split("/");
        int mine = Integer.parseInt(parts[0]), groups = Integer.parseInt(parts[1]);
        if (mine < 1 || mine > groups) throw new IllegalArgumentException("No such group of tests: " + group);
        return share(groups, batchOfEachTest, seconds()).get(mine - 1);
    }

    static List<Set<String>> share(int groups, Collection<String> batches, Map<String, Double> seconds) {
        List<Set<String>> shares = new java.util.ArrayList<>();
        for (int i = 0; i < groups; i++) shares.add(new HashSet<>());
        double[] load = new double[groups];
        Comparator<String> longest = Comparator.comparingDouble(b -> -seconds.getOrDefault(b, UNLISTED_SECONDS));
        for (String batch : batches.stream().distinct().sorted(longest.thenComparing(Comparator.naturalOrder())).toList()) {
            int least = 0;
            for (int i = 1; i < groups; i++) if (load[i] < load[least]) least = i;
            shares.get(least).add(batch);
            load[least] += seconds.getOrDefault(batch, UNLISTED_SECONDS);
        }
        return shares;
    }

    private static Map<String, Double> seconds() {
        String file = System.getProperty("primordia.gameTestSeconds", "");
        if (file.isEmpty()) return Map.of();
        Map<String, Double> out = new HashMap<>();
        try {
            for (String line : Files.readAllLines(Path.of(file))) {
                if (line.isBlank() || line.startsWith("#")) continue;
                int space = line.lastIndexOf(' ');
                out.put(line.substring(0, space), Double.parseDouble(line.substring(space + 1)));
            }
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return out;
    }
}
