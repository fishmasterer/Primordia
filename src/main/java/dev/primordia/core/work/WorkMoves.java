package dev.primordia.core.work;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.work.BodyWork.Kind;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * What a part's move does to the block a player looks at (docs/body-work.md): jaws fell a tree, a club or horns crack stone round the blow,
 * and a blade mows a row of ripe crops. Only which blocks go, counted from the one that is hit; breaking them is {@code neoforge/form/WorkStrikes}.
 */
public enum WorkMoves {
    /** Jaws on a log: it and the logs of its tree above it. */
    FELL(Kind.WOOD, 4, 8, 16),
    /** A hard blow on stone: how many more of the same block go with it. */
    CRACK(Kind.STONE, 2, 4, 6),
    /** A blade on a ripe crop: how wide a row it takes. */
    SWEEP(Kind.PLANTS, 3, 5, 7);

    /** What a part must do for its move to do this. */
    public final Kind kind;
    private final int[] many;

    WorkMoves(Kind kind, int... many) {
        this.kind = kind;
        this.many = many;
    }

    /** By the part's tier: how many logs, more stones, or crops in a row. Tier IV does what tier III does. */
    public int many(int tier) { return many[Math.max(1, Math.min(BodyWork.BEST, tier)) - 1]; }

    public static Optional<WorkMoves> of(Kind kind) { return Arrays.stream(values()).filter(m -> m.kind == kind).findFirst(); }

    /** The best tier, 1 to {@link BodyWork#BEST}, among a body's parts that give a move and do this work too; 0 with none. */
    public static int tier(Genome g, PartLookup parts, Predicate<PartDefinition> gives, Kind kind) {
        return g.parts().stream().flatMap(p -> parts.get(p.partId()).stream()).filter(d -> gives.test(d) && d.work().contains(kind))
                .mapToInt(d -> BodyWork.material(d, kind)).max().orElse(0);
    }

    /** A block, by its way from the one that is hit. */
    public record At(int x, int y, int z) {
        public static final At HIT = new At(0, 0, 0);

        At plus(At by) { return new At(x + by.x, y + by.y, z + by.z); }
    }

    /** The six blocks that touch one, below and above first: a cracked tunnel is one to walk in. */
    private static final List<At> SIDES = List.of(new At(0, -1, 0), new At(0, 1, 0), new At(0, 0, -1), new At(0, 0, 1), new At(-1, 0, 0), new At(1, 0, 0));

    /** How far to the side a tree is followed, and how many logs are looked at. */
    static final int REACH = 6, LOOKS = 256;

    /**
     * The logs that fall, the one that is hit first and then the nearest above it. Only that one goes if it is no tree: a tree has leaves of its
     * own at its top, and nothing built by it.
     *
     * @param log   a log of the same wood
     * @param leaf  leaves that grew there
     * @param built planks and the like, of a house the logs are part of
     */
    public static List<At> fell(int tier, Predicate<At> log, Predicate<At> leaf, Predicate<At> built) {
        Set<At> tree = new LinkedHashSet<>(List.of(At.HIT));
        Deque<At> next = new ArrayDeque<>(tree);
        while (!next.isEmpty() && tree.size() < LOOKS) {
            At from = next.poll();
            for (int y = 1; y >= -1; y--) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                At at = from.plus(new At(x, y, z));
                if (at.y < 1 || Math.abs(at.x) > REACH || Math.abs(at.z) > REACH || tree.contains(at) || !log.test(at)) continue;
                tree.add(at);
                next.add(at);
            }
        }
        int top = tree.stream().mapToInt(At::y).max().orElse(0);
        boolean grown = tree.stream().anyMatch(a -> a.y == top && touches(a, leaf)) && tree.stream().noneMatch(a -> touches(a, built));
        // From the foot up, so that what is left of a tall one still hangs together.
        return grown ? tree.stream().sorted(Comparator.comparingInt(At::y)).limit(FELL.many(tier)).toList() : List.of(At.HIT);
    }

    private static boolean touches(At a, Predicate<At> what) { return SIDES.stream().anyMatch(s -> what.test(a.plus(s))); }

    /** The stones that go, the one that is hit first. {@code same} is the very same block, so ore beside plain stone stays, and so does stone beside ore. */
    public static List<At> crack(int tier, Predicate<At> same) {
        List<At> out = new ArrayList<>(List.of(At.HIT));
        SIDES.stream().filter(same).limit(CRACK.many(tier)).forEach(out::add);
        return out;
    }

    /**
     * The ripe crops of a row, the one that is hit in its middle.
     *
     * @param x    the way to the player's right, with {@code z}: one of them is 0 and the other 1 or -1
     * @param ripe a ripe crop of the same kind
     */
    public static List<At> sweep(int tier, int x, int z, Predicate<At> ripe) {
        List<At> out = new ArrayList<>();
        for (int i = 0, half = SWEEP.many(tier) / 2; i <= half; i++)
            for (int side : i == 0 ? new int[]{0} : new int[]{-i, i}) {
                At at = new At(x * side, 0, z * side);
                if (ripe.test(at)) out.add(at);
            }
        return out;
    }
}
