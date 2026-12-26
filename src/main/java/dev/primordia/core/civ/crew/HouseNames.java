package dev.primordia.core.civ.crew;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A name for each of a town's Houses and the family in it, so the People page can say "Fern family". It comes from the
 * House's plot, so nothing is saved and a House keeps its name while no House placed before it is taken down.
 */
public final class HouseNames {
    private HouseNames() {}

    /** The words, each with a lang line at {@code primordia.ui.people.house.<word>}. */
    public static final List<String> WORDS = List.of("fern", "reed", "ash", "moss", "clay", "thorn", "willow", "pebble", "briar", "sorrel", "alder",
            "flint", "marsh", "hazel", "ember", "rowan", "sedge", "amber", "birch", "heather", "cobble", "dune", "juniper", "tansy", "umber", "wren",
            "yarrow", "bramble", "lichen", "otter", "maple", "quartz");

    /** A House's word; {@code nth} is 1, and counts up once a town has more Houses than words. */
    public record Name(String word, int nth) {}

    /** The names of the Houses on these plots, in the order the Houses were placed. No two are alike. */
    public static List<Name> of(List<String> plots) {
        List<Name> out = new ArrayList<>();
        Set<Integer> used = new HashSet<>();
        for (String plot : plots) {
            if (used.size() == WORDS.size()) used.clear();
            int i = Math.floorMod(plot.hashCode() * 31 + 7, WORDS.size());
            while (!used.add(i)) i = (i + 1) % WORDS.size();
            out.add(new Name(WORDS.get(i), out.size() / WORDS.size() + 1));
        }
        return out;
    }
}
