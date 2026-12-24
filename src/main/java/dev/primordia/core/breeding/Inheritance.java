package dev.primordia.core.breeding;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.wild.WildDesigns;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.random.RandomGenerator;

/**
 * How two parents make one offspring, modelled on ARK's breeding:
 * <ul>
 *   <li>Only the same species can breed (same genome id), as in ARK and Spore.</li>
 *   <li>Each body slot (legs, mouth, eyes...) comes whole from one parent, with a 55% chance of the parent whose
 *       parts in that slot are bigger (ARK: each stat has a 55% chance of coming from the higher parent).</li>
 *   <li>Up to three mutation rolls of 2.5% each (ARK's numbers, about 7.3% for at least one). A mutation either
 *       makes one part bigger (ARK: +2 levels in one stat) or changes one colour (ARK: one colour region).</li>
 *   <li>Colours are inherited per channel from one parent or the other, never invented.</li>
 * </ul>
 * The result always passes the same checks as a wild design; if a mix fails, extra parts are dropped, and if it
 * still fails the child is a copy of one parent.
 */
public final class Inheritance {
    private Inheritance() {}

    /** ARK: each stat has this chance of coming from the stronger parent. */
    public static final double STRONGER_PARENT = 0.55;
    /** ARK: three mutation rolls per offspring... */
    public static final int MUTATION_ROLLS = 3;
    /** ...each with this chance. */
    public static final double MUTATION_CHANCE = 0.025;
    /**
     * Each roll's chance when both parents were courted with a golden carrot (Palworld audit, idea 5): 5%, about 14% for
     * at least one. A mutation is still one bigger part inside the validator's limit, or one colour.
     */
    public static final double MUTATION_CHANCE_COURTED = 0.05;
    /** A size mutation makes one part this much bigger (capped by the validator's limit). */
    public static final double MUTATION_GROWTH = 0.15;

    /** The child and what mutated, in words for the owner (empty when nothing did). */
    public record Offspring(Genome genome, List<String> mutations) {
        public Offspring {
            mutations = List.copyOf(mutations);
        }
    }

    /** Only the same species can breed: the same genome id. */
    public static boolean compatible(Genome a, Genome b) {
        return a.id().equals(b.id());
    }

    /** Mixes two parents into a child. Same seed, same child. */
    public static Offspring breed(Genome a, Genome b, PartLookup parts, RandomGenerator rng) {
        return breed(a, b, parts, rng, MUTATION_CHANCE);
    }

    /** {@link #breed(Genome, Genome, PartLookup, RandomGenerator)} with each mutation roll at {@code mutationChance}. */
    public static Offspring breed(Genome a, Genome b, PartLookup parts, RandomGenerator rng, double mutationChance) {
        List<String> mutations = new ArrayList<>();

        // Body slots: each whole slot from one parent, the bigger one 55% of the time.
        Map<String, List<PartPlacement>> sa = bySlot(a, parts), sb = bySlot(b, parts);
        Set<String> slots = new LinkedHashSet<>(sa.keySet());
        slots.addAll(sb.keySet());
        List<PartPlacement> childParts = new ArrayList<>();
        for (String slot : slots) {
            List<PartPlacement> fromA = sa.get(slot), fromB = sb.get(slot);
            List<PartPlacement> pick;
            if (fromA != null && fromB != null) {
                boolean aStronger = size(fromA) >= size(fromB);
                boolean takeStronger = rng.nextDouble() < STRONGER_PARENT;
                pick = aStronger == takeStronger ? fromA : fromB;
            } else {
                // Same species normally share every slot; an evolved parent may have one the other lacks.
                pick = rng.nextBoolean() ? (fromA != null ? fromA : fromB) : List.of();
            }
            childParts.addAll(pick);
        }

        // Spine: one parent's, the same way (bigger body 55% of the time).
        boolean aBigger = a.spineLength() * a.maxRadius() >= b.spineLength() * b.maxRadius();
        Genome spine = (aBigger == rng.nextDouble() < STRONGER_PARENT) ? a : b;

        Paint paint = new Paint(pickOf(a.paint().base(), b.paint().base(), rng), pickOf(a.paint().accent(), b.paint().accent(), rng),
                pickOf(a.paint().detail(), b.paint().detail(), rng), rng.nextBoolean() ? a.paint().pattern() : b.paint().pattern());

        for (int roll = 0; roll < MUTATION_ROLLS; roll++) {
            if (rng.nextDouble() >= mutationChance) continue;
            if (rng.nextBoolean() && !childParts.isEmpty()) {
                int i = rng.nextInt(childParts.size());
                PartPlacement p = childParts.get(i);
                childParts.set(i, GenomeEdits.withScale(p, p.scale() * (1 + MUTATION_GROWTH)));
                mutations.add("a bigger " + shortName(p.partId()));
            } else {
                int newColour = WildColours.random(rng);
                switch (rng.nextInt(3)) {
                    case 0 -> paint = new Paint(newColour, paint.accent(), paint.detail(), paint.pattern());
                    case 1 -> paint = new Paint(paint.base(), newColour, paint.detail(), paint.pattern());
                    default -> paint = new Paint(paint.base(), paint.accent(), newColour, paint.pattern());
                }
                mutations.add("a new colour");
            }
        }

        Genome child = new Genome(Genome.CURRENT_FORMAT, a.id(), a.name(), a.author(), spine.segments(), spine.spineLength(),
                childParts, paint, Math.max(a.generation(), b.generation()), 0, blend(a.build(), b.build(), rng));

        Genome valid = child;
        while (!WildDesigns.valid(valid, parts) && valid.parts().size() > 1) {
            valid = valid.withParts(valid.parts().subList(0, valid.parts().size() - 1));
        }
        if (!WildDesigns.valid(valid, parts)) {
            Genome parent = rng.nextBoolean() ? a : b;
            valid = new Genome(Genome.CURRENT_FORMAT, a.id(), a.name(), a.author(), parent.segments(), parent.spineLength(),
                    parent.parts(), parent.paint(), child.generation(), 0, parent.build());
            mutations.clear();
        }
        return new Offspring(valid, mutations);
    }

    /** A child's build lies somewhere between its parents', each number on its own. */
    static dev.primordia.core.genome.BodyBuild blend(dev.primordia.core.genome.BodyBuild a, dev.primordia.core.genome.BodyBuild b, RandomGenerator rng) {
        return new dev.primordia.core.genome.BodyBuild(mix(a.depth(), b.depth(), rng), mix(a.headWide(), b.headWide(), rng),
                mix(a.headTall(), b.headTall(), rng));
    }

    private static double mix(double x, double y, RandomGenerator rng) {
        return x == y ? x : x + (y - x) * rng.nextDouble();
    }

    private static int pickOf(int x, int y, RandomGenerator rng) {
        return rng.nextBoolean() ? x : y;
    }

    /** Total size of a slot's parts, counting mirrored copies. */
    private static double size(List<PartPlacement> ps) {
        double s = 0;
        for (PartPlacement p : ps) s += p.scale() * p.instances();
        return s;
    }

    /** Natural colours for a colour mutation, the same family wild creatures use. */
    static final class WildColours {
        static int random(RandomGenerator rng) {
            Paint p = WildDesigns.randomPaint(rng);
            return switch (rng.nextInt(3)) {
                case 0 -> p.base();
                case 1 -> p.accent();
                default -> p.detail();
            };
        }
    }




    private static Map<String, List<PartPlacement>> bySlot(Genome g, PartLookup parts) {
        Map<String, List<PartPlacement>> out = new LinkedHashMap<>();
        for (PartPlacement p : g.parts()) {
            String slot = parts.get(p.partId()).map(d -> d.slot().id()).orElse("?" + p.partId());
            out.computeIfAbsent(slot, k -> new ArrayList<>()).add(p);
        }
        return out;
    }


    private static String shortName(String partId) {
        String s = partId.substring(partId.indexOf(':') + 1);
        int u = s.indexOf('_');
        return u > 0 ? s.substring(0, u) : s;
    }


}
