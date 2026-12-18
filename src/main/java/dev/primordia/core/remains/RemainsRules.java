package dev.primordia.core.remains;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * Remains, not drops (creature loot, step 1). A wild creature that falls to you or your pack lies where it fell
 * for a few minutes. You look at the head, middle or rear and take that part: a few vanilla items for the part's
 * family, and for an ordinary creature the old 30% Genetic Sample chance, now for the part you chose.
 *
 * <p>Takes are limited (1 for an ordinary creature, 2 for an alpha, 3 for a giant or apex) and a clean kill (the
 * last hit on a soft side or a staggered body) adds one. Remains you didn't make give one take of vanilla items.
 * Fire burns hide and feathers away, as vanilla burns its drops.
 */
public final class RemainsRules {
    private RemainsRules() {}

    /** How long Remains lie in the world: 3 minutes. */
    public static final int LIFETIME_TICKS = 3 * 60 * 20;
    /** At most this many Remains near a player; the oldest goes first. */
    public static final int MAX_NEAR = 12;
    /** How far "near a player" reaches, in blocks. */
    public static final double NEAR_RANGE = 48;
    /** A meat-eater can feed from one body this many times. */
    public static final int BITES = 4;
    /** Hunger and saturation per bite, about a cooked porkchop's worth. */
    public static final int BITE_FOOD = 6;
    public static final float BITE_SATURATION = 0.6f;
    /** A pack creature that makes the kill feeds first and heals this share of its health. */
    public static final double PACK_FEED_HEAL = 0.25;

    /** A loot family: what kind of piece a part is, which sets its vanilla items. Part files can name one. */
    public enum Family {
        FANG("Fang and tusk"), CLAW("Claw and talon"), HORN("Horn and antler"), PLATE("Plate and shell"),
        HIDE("Hide and fur"), QUILL("Quill and spike"), FEATHER("Feather, fin and sail"), GLAND("Gland and eye");

        public final String title;

        Family(String title) { this.title = title; }

        public String id() { return name().toLowerCase(Locale.ROOT); }

        /** Burned away by fire or lava. */
        public boolean burns() { return this == HIDE || this == FEATHER; }

        public static Optional<Family> parse(String s) {
            if (s == null) return Optional.empty();
            for (Family f : values()) if (f.id().equalsIgnoreCase(s.trim())) return Optional.of(f);
            return Optional.empty();
        }
    }

    /** Where you look on the body. */
    public enum Zone {
        HEAD(5.0 / 6), MIDDLE(0.5), REAR(1.0 / 6);

        /** Middle of the zone along the spine (0 = tail, 1 = head). */
        public final double centre;

        Zone(double centre) { this.centre = centre; }

        public static Zone ofSeg(double seg) {
            return seg >= 2.0 / 3 ? HEAD : seg <= 1.0 / 3 ? REAR : MIDDLE;
        }

        /**
         * The zone under the crosshair. {@code along} is where the look hit along the body's facing, from -1 (the
         * tail end) to 1 (the nose).
         */
        public static Zone ofAlong(double along) {
            return along > 1.0 / 3 ? HEAD : along < -1.0 / 3 ? REAR : MIDDLE;
        }

        /**
         * Where a point lies along a body facing Minecraft yaw {@code yawDeg}: -1 at the tail end to 1 at the nose.
         * {@code dx}, {@code dz} are the point's offset from the body's centre, {@code halfLength} half its length.
         */
        public static double along(float yawDeg, double dx, double dz, double halfLength) {
            double r = Math.toRadians(yawDeg);
            double t = (dx * -Math.sin(r) + dz * Math.cos(r)) / Math.max(0.1, halfLength);
            return Math.max(-1, Math.min(1, t));
        }
    }

    /** How big a creature was, which sets how many takes its body gives. */
    public enum Rank { ORDINARY, ALPHA, GIANT, APEX }

    /**
     * Whether Remains are used up and crumble: no takes left, and fed on at least once. Playtest: a body that had its
     * parts taken and was fed from stayed until its timer ran out, because feeding stops when you are full.
     */
    public static boolean spent(int takesLeft, int bitesLeft) {
        return takesLeft <= 0 && bitesLeft < BITES;
    }

    /** Takes a body gives its maker. */
    public static int takes(Rank rank, boolean clean) {
        int base = switch (rank) {
            case ORDINARY -> 1;
            case ALPHA -> 2;
            case GIANT, APEX -> 3;
        };
        return base + (clean ? 1 : 0);
    }

    /** The family a part falls in: the part file's own line if it has one, else its slot's. */
    public static Family familyOf(PartDefinition def) {
        Optional<Family> named = Family.parse(def.family());
        if (named.isPresent()) return named.get();
        return switch (def.slot().kind()) {
            case MOUTH -> Family.FANG;
            case EYES -> Family.GLAND;
            case LEG, ARM -> Family.CLAW;
            case WING, FIN -> Family.FEATHER;
            case BODY, DETAIL -> Family.HIDE;
        };
    }

    /**
     * The part you take from each zone: the most valuable part placed there. A zone with no parts gets the
     * nearest part along the spine, so no look is wasted. Empty only for a body with no known parts.
     */
    public static Map<Zone, String> zoneParts(Genome g, PartLookup parts) {
        Map<Zone, String> out = new EnumMap<>(Zone.class);
        Map<Zone, Integer> best = new EnumMap<>(Zone.class);
        List<PartPlacement> known = new ArrayList<>();
        for (PartPlacement p : g.parts()) {
            Optional<PartDefinition> def = parts.get(p.partId());
            if (def.isEmpty()) continue;
            known.add(p);
            Zone z = Zone.ofSeg(p.seg());
            int cost = def.get().cost();
            if (!best.containsKey(z) || cost > best.get(z)) {
                best.put(z, cost);
                out.put(z, p.partId());
            }
        }
        if (known.isEmpty()) return out;
        for (Zone z : Zone.values()) {
            if (out.containsKey(z)) continue;
            PartPlacement near = known.get(0);
            for (PartPlacement p : known) if (Math.abs(p.seg() - z.centre) < Math.abs(near.seg() - z.centre)) near = p;
            out.put(z, near.partId());
        }
        return out;
    }

    /** One stack of vanilla items, by item id. */
    public record Drop(String item, int count) {}

    /**
     * The vanilla items a take of this part gives. Most families give a small fixed mix with a little luck; a few
     * parts have their own (cinder hide gives magma cream, fins prismarine, glow eyes glow ink). Empty when the
     * part burned away.
     */
    public static List<Drop> drops(PartDefinition def, boolean burned, RandomGenerator rng) {
        Family f = familyOf(def);
        if (burned && f.burns()) return List.of();
        String id = def.id();
        List<Drop> out = new ArrayList<>();
        switch (f) {
            case FANG -> {
                add(out, "minecraft:bone", 1 + rng.nextInt(2));
                add(out, "minecraft:bone_meal", rng.nextInt(3));
            }
            case CLAW -> {
                add(out, "minecraft:bone", 1);
                add(out, "minecraft:flint", 1 + rng.nextInt(2));
            }
            case HORN -> add(out, "minecraft:bone", 1 + rng.nextInt(2));
            case PLATE -> {
                add(out, "minecraft:armadillo_scute", 1);
                if (rng.nextDouble() < 0.3) add(out, "minecraft:turtle_scute", 1);
            }
            case HIDE -> {
                if (id.contains("cinder")) add(out, "minecraft:magma_cream", 1 + rng.nextInt(2));
                else {
                    add(out, "minecraft:leather", 1 + rng.nextInt(2));
                    add(out, "minecraft:rabbit_hide", rng.nextInt(2));
                }
            }
            case QUILL -> {
                add(out, "minecraft:arrow", 1 + rng.nextInt(3));
                if (rng.nextDouble() < 0.3) add(out, "minecraft:pointed_dripstone", 1);
            }
            case FEATHER -> {
                if (def.slot().is(PartSlot.FIN)) add(out, "minecraft:prismarine_shard", 1 + rng.nextInt(2));
                else if (id.contains("membrane")) add(out, "minecraft:phantom_membrane", 1);
                else add(out, "minecraft:feather", 1 + rng.nextInt(3));
            }
            case GLAND -> {
                if (id.contains("glow")) add(out, "minecraft:glow_ink_sac", 1);
                else if (id.contains("spitter")) add(out, "minecraft:slime_ball", 1 + rng.nextInt(2));
                else if (id.contains("fungal")) add(out, rng.nextBoolean() ? "minecraft:red_mushroom" : "minecraft:brown_mushroom", 1 + rng.nextInt(2));
                else add(out, "minecraft:spider_eye", 1);
            }
        }
        return out;
    }

    private static void add(List<Drop> out, String item, int n) {
        if (n > 0) out.add(new Drop(item, n));
    }

    /** What a take gives: a Genetic Sample only for the body's maker, an ordinary creature, the sample chance, and an unburned part. */
    public static boolean sampleFromTake(boolean maker, Rank rank, boolean partBurned, double roll, double chance) {
        return maker && rank == Rank.ORDINARY && !partBurned && roll < chance;
    }
}
