package dev.primordia.core.civ.war;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToDoubleFunction;

/**
 * What a player is shown of the list of troops: the troops of a land as a tree, each with who it can become, and whom a troop
 * is good against. Pure.
 *
 * @param land  the land they are of, or "" for those of every land
 * @param rows  where each stands: its row, counted from the top, which for one with two ways on lies between them. Its column is its tier
 * @param depth how many rows there are
 */
public record TroopTree(String land, Map<Troop, Double> rows, int depth) {
    /** Every land that has troops of its own, in the order of the file. */
    public static List<String> lands() {
        Set<String> out = new LinkedHashSet<>();
        for (Troop t : Troop.all()) out.addAll(t.lands());
        return List.copyOf(out);
    }

    /** All the troops of a land: its own people's, then its rare line. */
    public static TroopTree of(String land) {
        List<Troop> first = new ArrayList<>(Troop.all().stream().filter(t -> t.first() && t.lands().contains(land)).toList());
        first.sort(java.util.Comparator.comparing(Troop::elite));
        return of(land, first);
    }

    /** The tree a troop is in: its land's, or, for one that every land has, only its own line. */
    public static TroopTree with(Troop t) {
        return t.lands().isEmpty() ? of("", List.of(t.root())) : of(t.lands().iterator().next());
    }

    private static TroopTree of(String land, List<Troop> first) {
        Map<Troop, Double> rows = new LinkedHashMap<>();
        int[] next = {0};
        for (Troop t : first) place(t, rows, next, land);
        return new TroopTree(land, rows, next[0]);
    }

    private static double place(Troop t, Map<Troop, Double> rows, int[] next, String land) {
        Double there = rows.get(t);
        if (there != null) return there;
        List<Troop> into = t.next().stream().filter(n -> land.isEmpty() || n.lands().contains(land)).toList(); // fliers, diggers and swimmers are of every land, and have a tree of their own
        double row = into.isEmpty() ? next[0]++ : into.stream().mapToDouble(n -> place(n, rows, next, land)).average().orElseThrow();
        rows.put(t, row);
        return row;
    }

    /** The kinds of troop it does more to from the front than another would, and those that do more to it. */
    public static Set<Troop.Group> beats(Troop t) {
        return groups(other -> SquadRules.edge(t.role(), other, true));
    }

    public static Set<Troop.Group> losesTo(Troop t) {
        return groups(other -> SquadRules.edge(other, t.role(), true));
    }

    /** The groups most of whose roles come to more than usual. */
    private static Set<Troop.Group> groups(ToDoubleFunction<Troop.Role> edge) {
        Set<Troop.Group> out = EnumSet.noneOf(Troop.Group.class);
        for (Troop.Group g : Troop.Group.values()) {
            List<Troop.Role> of = Troop.roles().stream().filter(r -> r.group() == g).toList();
            if (!of.isEmpty() && of.stream().filter(r -> edge.applyAsDouble(r) > 1).count() * 2 > of.size()) out.add(g);
        }
        return out;
    }
}
