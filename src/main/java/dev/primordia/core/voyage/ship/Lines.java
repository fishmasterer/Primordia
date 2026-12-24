package dev.primordia.core.voyage.ship;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Lines of modules: one design in several marks, each a module of its own with its own numbers ("Gourd cell 1" to "4").
 * Lists show a line as one row, on one of its marks, so that hundreds of modules stay easy to look through.
 */
public final class Lines {
    private Lines() {}

    /** The line a module is a mark of, or "" for one on its own. */
    public static String of(String id) {
        return Modules.get(id).map(ModuleVariant::line).orElse("");
    }

    /** Every mark of the line a module belongs to, the first first, but for other marks held back; itself alone when it has no line. */
    public static List<String> marks(String id) {
        String line = of(id);
        if (line.isEmpty()) return List.of(id);
        return Modules.ids().stream().filter(o -> of(o).equals(line)).filter(o -> o.equals(Modules.shortId(id)) || !Modules.get(o).orElseThrow().withheld()).toList();
    }

    /** The mark {@code by} places along the line from this one, stopping at its ends. */
    public static String step(String id, int by) {
        List<String> all = marks(id);
        return all.get(Math.max(0, Math.min(all.size() - 1, all.indexOf(id) + by)));
    }

    /** The mark a line opens on: the last that is usable on a ship of this class, else the last usable, else the first. */
    public static String best(List<String> marks, Predicate<String> usable, ShipClass ship) {
        String fits = null, any = null;
        for (String id : marks) {
            if (!usable.test(id)) continue;
            any = id;
            if (Modules.get(id).filter(v -> v.shipClass().compareTo(ship) <= 0).isPresent()) fits = id;
        }
        return fits != null ? fits : any != null ? any : marks.get(0);
    }

    /**
     * A list with one entry for each line, where the line's first mark stood.
     *
     * @param picked the mark each line was last turned to, by line; one that isn't in the list is passed over
     */
    public static List<String> folded(List<String> ids, Map<String, String> picked, Predicate<String> usable, ShipClass ship) {
        Set<String> out = new LinkedHashSet<>();
        Map<String, List<String>> lines = new java.util.HashMap<>();
        for (String id : ids) if (!of(id).isEmpty()) lines.computeIfAbsent(of(id), l -> new ArrayList<>()).add(id);
        for (String id : ids) {
            List<String> marks = lines.get(of(id));
            if (marks == null) out.add(id);
            else out.add(marks.contains(picked.getOrDefault(of(id), "")) ? picked.get(of(id)) : best(marks, usable, ship));
        }
        return List.copyOf(out);
    }
}
