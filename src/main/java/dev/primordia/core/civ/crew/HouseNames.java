package dev.primordia.core.civ.crew;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A name for each of a town's Houses and the family in it, so the People page can say "Fern family". It comes from the
 * House's plot; a family's own name is saved with it ({@code core.civ.family.Family}) and goes before that.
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
        return of(plots, Map.of());
    }

    /** The same where the families on some of the plots have a name of their own ({@code kept}, by plot): their Houses go by it. */
    public static List<Name> of(List<String> plots, Map<String, Name> kept) {
        Set<Name> used = new HashSet<>(kept.values());
        List<Name> out = new ArrayList<>();
        for (String plot : plots) {
            Name n = kept.get(plot);
            if (n == null) used.add(n = free(plot.hashCode() * 31 + 7, used));
            out.add(n);
        }
        return out;
    }

    /** A name nobody has: the word {@code seed} falls on, or the next free one. */
    public static Name free(int seed, Set<Name> used) {
        for (int nth = 1; ; nth++)
            for (int k = 0; k < WORDS.size(); k++) {
                Name n = new Name(WORDS.get(Math.floorMod(seed + k, WORDS.size())), nth);
                if (!used.contains(n)) return n;
            }
    }
}
