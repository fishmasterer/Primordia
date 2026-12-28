package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.Colosseum;
import dev.primordia.core.civ.ColosseumDoor;
import dev.primordia.core.civ.ColosseumGate;

import java.util.ArrayList;
import java.util.List;

/**
 * Where the {@link ColosseumGate} of a square city may stand: outside the wall, beside the road to one of the four gates, with its open gate on that
 * road. The city that is already standing has no room for one inside.
 */
public final class ColosseumSite {
    private ColosseumSite() {}

    /** How wide the graded ring round one is, and how far it keeps from the middle of the road, so that the ring never reaches the road. */
    public static final int TAPER = 8, ROAD = 12;
    /** Blocks between the city's own ground and its colosseum's: both their graded rings fit in it. */
    public static final int GAP = RivalCityLayout.TAPER + TAPER + 1;
    /** Ground that rises or falls no more than this is taken as soon as it is seen; ground worse than the second is never taken. */
    public static final int EVEN = 3, WORST = 12;

    /**
     * A piece of ground by its north-west corner.
     *
     * @param front the side its gate is on, as in {@link Colosseum}
     */
    public record Spot(int x, int z, int width, int depth, int front) {
        public int midX() { return x + width / 2; }

        public int midZ() { return z + depth / 2; }

        public ColosseumDoor building() { return whole() ? new Colosseum(width, depth, front) : new ColosseumGate(width, depth, front); }

        /** Whether it has room for a whole colosseum, as those built before the fights moved have. */
        public boolean whole() { return Math.max(width, depth) == Colosseum.LONG; }

        /** How far out from its middle the look at its ground goes. */
        public int look() { return Math.max(width, depth) / 2 + 1; }

        /** How many blocks outside this ground a column is; 0 on it. */
        public int outside(int px, int pz) {
            return Math.max(0, Math.max(Math.max(x - px, px - (x + width - 1)), Math.max(z - pz, pz - (z + depth - 1))));
        }
    }

    /** The eight spots round a city whose ground reaches {@code half} from {@code cx, cz}, in the order this city tries them. */
    public static List<Spot> round(int cx, int cz, int half, long seed) {
        int near = half + GAP, l = ColosseumGate.DEEP, s = ColosseumGate.WIDE;
        List<Spot> all = new ArrayList<>();
        for (int side = 0; side < 4; side++)
            for (int hand = 0; hand < 2; hand++) {
                boolean after = hand == 0; // east or south of the road
                int along = after ? ROAD : -ROAD - l + 1;
                all.add(switch (side) {
                    case 0 -> new Spot(cx + along, cz + near, l, s, after ? 1 : 3);
                    case 1 -> new Spot(cx - near - s + 1, cz + along, s, l, after ? 2 : 0);
                    case 2 -> new Spot(cx + along, cz - near - s + 1, l, s, after ? 1 : 3);
                    default -> new Spot(cx + near, cz + along, s, l, after ? 2 : 0);
                });
            }
        java.util.Collections.rotate(all, (int) Math.floorMod(seed, 8L));
        return List.copyOf(all);
    }

    /** How far the ground rises and falls over a spot, or -1 if it is too wet or too steep to build on. */
    public static int judge(List<RivalCityLayout.Sample> samples) {
        int wet = 0, min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        for (RivalCityLayout.Sample s : samples) {
            if (s.wet()) wet++;
            min = Math.min(min, s.y());
            max = Math.max(max, s.y());
        }
        return samples.isEmpty() || wet * RivalCityLayout.WET_SHARE > samples.size() || max - min > WORST ? -1 : max - min;
    }

    /** The level one is built at: the middle of the heights. */
    public static int level(List<RivalCityLayout.Sample> samples) {
        return samples.stream().map(RivalCityLayout.Sample::y).sorted().skip(samples.size() / 2).findFirst().orElseThrow();
    }
}
