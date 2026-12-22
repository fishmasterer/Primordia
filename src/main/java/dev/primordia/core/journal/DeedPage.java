package dev.primordia.core.journal;

import dev.primordia.core.lineage.Path;

import java.util.List;

/**
 * The journal's Deeds tab (Voyage): the reader's philosophy and its ship power, their rank, and every badge with its
 * count. Sent just before the pages, like {@link PlanetPage}, and whenever a badge or the power changes, for the map.
 *
 * @param philosophy a {@code Philosophy} id, or "" before Voyage
 * @param paths      the four earlier stages' paths, in order, or empty
 * @param ready      whether the ship power can be used today
 * @param counts     each badge's count, in the order of {@code Badges.ALL}
 */
public record DeedPage(String philosophy, List<Path> paths, boolean ready, int points, List<Integer> counts) {
    public static final DeedPage NONE = new DeedPage("", List.of(), false, 0, List.of());

    public DeedPage {
        paths = List.copyOf(paths);
        counts = List.copyOf(counts);
    }

    /** Nothing to show: not in Voyage, and nothing counted. */
    public boolean isEmpty() {
        return philosophy.isEmpty() && counts.stream().allMatch(n -> n == 0);
    }
}
