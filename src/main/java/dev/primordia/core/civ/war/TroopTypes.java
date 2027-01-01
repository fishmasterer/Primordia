package dev.primordia.core.civ.war;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.companion.Might;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.part.Stats;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Which troops a species makes (docs/squads.md). Its body decides, as the {@link Troop} list says; the player has no say in it.
 * Troops carry no weapons and no shields: their parts are their weapons. Pure.
 */
public final class TroopTypes {
    private TroopTypes() {}

    /** A body this quick, or one that glides, counts as quick. */
    public static final double QUICK = 0.27;

    /**
     * What a body has to say for itself.
     *
     * @param first   the troop it starts as; nothing if no line takes it
     * @param quality how good it is at that, 1 to 3
     * @param can     what its body can do, by {@link Abilities}
     * @param land    the biome its species is from, "" if that isn't known
     */
    public record Fit(Optional<Troop> first, int quality, String land, Set<String> parts, Set<String> can, boolean shoots, boolean quick, Map<String, Double> numbers) {
        /** Whether it can be one of these: every troop on the way there takes its body. */
        public boolean serves(Troop t) {
            return takes(t) && (t.first() || t.from().stream().anyMatch(this::serves));
        }

        /** The troops it could start as. */
        public List<Troop> lines() {
            return Troop.all().stream().filter(t -> t.first() && takes(t)).toList();
        }

        /** What one of these who is this body can be upgraded to. */
        public List<Troop> next(Troop t) {
            return t.next().stream().filter(this::takes).toList();
        }

        private boolean takes(Troop t) {
            return (t.lands().isEmpty() || t.lands().contains(land)) && (t.body().isEmpty() || t.body().stream().anyMatch(this::meets));
        }

        private boolean meets(Troop.Body b) {
            return (b.parts().isEmpty() || b.parts().stream().anyMatch(parts::contains)) && (b.can().isEmpty() || can.contains(b.can())) && (!b.shoots() || shoots) && (!b.quick() || quick)
                    && b.least().entrySet().stream().allMatch(e -> numbers.getOrDefault(e.getKey(), 0.0) >= e.getValue())
                    && b.below().entrySet().stream().allMatch(e -> numbers.getOrDefault(e.getKey(), 0.0) < e.getValue());
        }

        /** How good it is as one of these, 1 to 3; 0 where it can't be one. */
        public int quality(Troop t) {
            return serves(t) ? good(t.role(), numbers) : 0;
        }
    }

    /** @param land the biome the species is from, or "" */
    public static Fit of(Genome body, PartLookup parts, String land) {
        CreatureProfile p = StatCalculator.profile(body, parts);
        Stats s = p.stats();
        Set<String> on = new HashSet<>();
        for (PartPlacement x : body.parts()) on.add(name(x.partId()));
        double takes = Might.staying(s.health(), s.defence(), 0, p.abilities()), deals = Might.striking(s.attack(), 1, s.speed(), p.abilities());
        Map<String, Double> n = new HashMap<>();
        n.put("takes", takes);
        n.put("deals", deals);
        n.put("tough", takes / Math.max(1e-6, deals));
        n.put("speed", s.speed());
        n.put("sight", s.perception());
        Fit f = new Fit(Optional.empty(), 1, land, Set.copyOf(on), Set.copyOf(p.abilities()), Shot.isRanged(p.abilities()), s.speed() >= QUICK || p.abilities().contains(Abilities.GLIDE), Map.copyOf(n));
        Optional<Troop> first = f.lines().stream().findFirst();
        return new Fit(first, first.map(t -> good(t.role(), n)).orElse(1), land, f.parts, f.can, f.shoots, f.quick, f.numbers);
    }

    private static int good(Troop.Role r, Map<String, Double> numbers) {
        double worst = Double.MAX_VALUE;
        for (var e : r.good().entrySet()) worst = Math.min(worst, numbers.getOrDefault(e.getKey(), 0.0) / e.getValue());
        return worst >= 1.15 ? 3 : worst >= 0.9 ? 2 : 1;
    }

    private static String name(String partId) {
        String base = PartTiers.baseOf(partId);
        return base.substring(base.indexOf(':') + 1);
    }

    /** Whether a part is of the sort a role fights with: a better tier of one is what its next tier wears. */
    public static boolean counts(Troop.Role role, PartDefinition d) {
        Troop.Wears w = role.wears();
        Stats s = d.stats();
        if (w.parts().contains(name(d.id())) || w.shoots() && Shot.isRanged(d.abilities())) return true;
        for (var e : w.stats().entrySet()) {
            double has = switch (e.getKey()) {
                case "health" -> s.health();
                case "defence" -> s.defence();
                case "attack" -> s.attack();
                case "speed" -> d.abilities().contains(Abilities.GLIDE) ? Double.MAX_VALUE : s.speed();
                case "sight" -> s.perception();
                default -> 0;
            };
            if (has >= e.getValue()) return true;
        }
        return false;
    }

    /** Whether any of these parts is of a troop's sort, or one its line grows, and of as high a tier as it wears. */
    public static boolean found(Troop troop, Iterable<String> ids, PartLookup parts) {
        for (String id : ids) if (PartTiers.tierOf(id) >= troop.partTier() && parts.get(id).filter(d -> troop.like().contains(name(id)) || counts(troop.role(), d)).isPresent()) return true;
        return false;
    }

    /** The troop most of these start as, or nothing if there is nobody. */
    public static Optional<Troop> commonest(Iterable<Fit> all) {
        Map<Troop, Integer> n = new HashMap<>();
        for (Fit f : all) f.first().ifPresent(t -> n.merge(t, 1, Integer::sum));
        List<Troop> by = new ArrayList<>(n.keySet());
        by.sort(java.util.Comparator.comparingInt((Troop t) -> -n.get(t)).thenComparingInt(Troop::index));
        return by.stream().findFirst();
    }
}
