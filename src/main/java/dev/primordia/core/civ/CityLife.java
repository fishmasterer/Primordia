package dev.primordia.core.civ;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.civ.rival.CityRoutine;
import dev.primordia.core.crowd.CrowdRules;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * What the citizens of a city on the {@link CityGrid} plan do all day and where (playtest 26 Dec: "they all should not
 * just be standing around in the square, they should be spread out in the city living their lives"). The city offers
 * {@link Place}s, each saying what is done there; a citizen's number gives it a {@link Life}, and the hour which place
 * it is at. Nothing is saved: the same number at the same hour is always at the same place. {@link CityRoutine} still
 * says when a citizen is out at all.
 */
public final class CityLife {
    private CityLife() {}

    /** What a place is for: what somebody there does with their hands, and holds. */
    public enum Use {
        SQUARE(Activity.NONE, ""), MARKET(Activity.NONE, "tribe_basket"), SHOP(Activity.NONE, "tribe_basket"),
        CRAFT(Activity.HAMMER, "tribe_mallet"), STORE(Activity.LIFT, "tribe_pack"), GARDEN(Activity.HARVEST, "tribe_basket"),
        SHRINE(Activity.REST, ""), DRILL(Activity.DRILL, "tribe_spear"), HOMES(Activity.NONE, ""), GROVE(Activity.REST, ""),
        HALL(Activity.NONE, ""), STREET(Activity.NONE, ""), GATE(Activity.NONE, "");

        public final Activity does;
        /** The tool shown while somebody works here. */
        public final String holds;

        Use(Activity does, String holds) { this.does = does; this.holds = holds; }

        /** Whether citizens have a trade here. */
        public boolean work() { return this == MARKET || this == SHOP || this == CRAFT || this == STORE || this == GARDEN || this == SHRINE || this == DRILL; }
    }

    /** A spot in a city, and what one looks at there: offsets from its middle. */
    public record Place(Use use, int x, int z, int lookX, int lookZ) {}

    /** How a citizen spends its days. */
    public enum Life {
        /** At one workplace, but for a midday at the market and an evening out. */
        WORKER(1200),
        /** From market to shop to a neighbour's door. */
        SHOPPER(700),
        /** Always on the way somewhere. */
        STROLLER(420),
        /** About its own street. */
        NEIGHBOUR(1100),
        /** A young one, off with the others. */
        CHILD(320),
        /** Walks the streets and gates by day and by night. */
        WATCH(600);

        /** How long it stays with one thing, ticks, the walk there included. */
        public final int stay;

        Life(int stay) { this.stay = stay; }
    }

    private static final Life[] LIVES = {Life.WATCH, Life.WORKER, Life.STROLLER, Life.WORKER, Life.CHILD, Life.SHOPPER, Life.WORKER,
            Life.STROLLER, Life.NEIGHBOUR, Life.WORKER, Life.STROLLER, Life.SHOPPER};

    public static Life life(int index) {
        return LIVES[Math.floorMod(index, LIVES.length)];
    }

    /** From when work is over and the evening begins, and the middle of the day. */
    public static final int EVENING = 9_000, NOON = 5_300, AFTERNOON = 6_800;

    // ---- the places -------------------------------------------------------------------------------------------------

    static Use use(CityWards.Kind k) {
        return switch (k) {
            case MARKET_HALL, MARKET_YARD -> Use.MARKET;
            case SHOPS -> Use.SHOP;
            case WORKSHOP, SITE, WORKS -> Use.CRAFT;
            case WAREHOUSES, GRANARY -> Use.STORE;
            case GARDENS, HOMES_GARDEN -> Use.GARDEN;
            case CHAPEL, GRAVES, TEMPLE, CLOISTER -> Use.SHRINE;
            case BARRACKS, DRILL, JAIL -> Use.DRILL;
            case GROVE -> Use.GROVE;
            case HOMES, BACK_STREET -> Use.HOMES;
            case PLAYHOUSE, TAVERN -> Use.SQUARE;
        };
    }

    /**
     * Every place a city of this size has, given what stands in each ward. They are where things should be on the plan;
     * whoever sends citizens there moves each to the nearest ground they can reach, and leaves out those with none.
     */
    public static List<Place> places(CitySize size, Function<CityGrid.Ward, CityWards.Kind> ward) {
        return places(dev.primordia.core.civ.rival.CityGround.SQUARE, size, ward);
    }

    /** How far from its bell people of a big city go about: beyond it they would be nowhere near whoever sees them, and its streets would have to be read. */
    public static final int ABOUT = 70;
    private static final int STREET_EVERY = 14;

    /** How far round its bell a city's people live and walk. */
    public static int about(dev.primordia.core.civ.rival.CityGround ground, CitySize size) {
        return ground.planned() ? Math.min(ABOUT, ground.reach(size)) : dev.primordia.core.civ.rival.RivalCityLayout.footprint(size);
    }

    /** The same for a city on any ground: a big one has its old town's places, and the streets and open places of its plan round that. */
    public static List<Place> places(dev.primordia.core.civ.rival.CityGround ground, CitySize size, Function<CityGrid.Ward, CityWards.Kind> ward) {
        List<Place> old = square(size, ward);
        if (!ground.planned()) return old;
        List<Place> out = new ArrayList<>(old);
        CityShape shape = ground.shape().orElseThrow();
        int far = about(ground, size) - 4;
        for (CityShape.Spot s : shape.places()) {
            CityShape.Rect g = s.ground();
            int mx = (g.x0() + g.x1()) / 2, mz = (g.z0() + g.z1()) / 2;
            Use use = switch (s.kind()) {
                case MARKET -> Use.MARKET;
                case TEMPLE -> Use.SHRINE;
                case GREEN -> Use.GROVE;
                case PARADE -> Use.DRILL;
                case ARENA -> Use.STREET;
            };
            for (int[] at : new int[][] {{g.x0() + 3, mz}, {g.x1() - 3, mz}, {mx, g.z0() + 3}, {mx, g.z1() - 3}}) add(out, ground, use, at[0], at[1], mx, mz, far);
        }
        for (CityShape.Rect s : shape.streets()) {
            boolean across = s.x1() - s.x0() > s.z1() - s.z0();
            for (int i = across ? s.x0() : s.z0(); i <= (across ? s.x1() : s.z1()); i += STREET_EVERY)
                add(out, ground, Use.STREET, across ? i : s.x0() + 2, across ? s.z0() + 2 : i, across ? i : s.x0() - 2, across ? s.z0() - 2 : i, far);
        }
        return List.copyOf(out);
    }

    private static void add(List<Place> to, dev.primordia.core.civ.rival.CityGround ground, Use use, int x, int z, int lookX, int lookZ, int far) {
        if (Math.max(Math.abs(x), Math.abs(z)) > far) return;
        int[] at = dev.primordia.core.civ.rival.CityGround.turned(x, z, ground.turn()), look = dev.primordia.core.civ.rival.CityGround.turned(lookX, lookZ, ground.turn());
        to.add(new Place(use, at[0], at[1], look[0], look[1]));
    }

    private static List<Place> square(CitySize size, Function<CityGrid.Ward, CityWards.Kind> ward) {
        List<Place> out = new ArrayList<>();
        // The square: its corners and sides, not the bell in the middle.
        for (int[] s : new int[][] {{-7, -5}, {7, -5}, {-7, 6}, {7, 3}, {0, 7}, {-4, 0}})
            out.add(new Place(Use.SQUARE, s[0], s[1], 0, 0));
        out.add(new Place(Use.MARKET, 2, 7, 4, 9));
        out.add(new Place(Use.MARKET, 6, 7, 4, 9));
        out.add(new Place(Use.HALL, -5, -8, -5, -12));
        out.add(new Place(Use.HALL, 5, -8, 5, -12));
        for (CityGrid.Lot l : CityGrid.LOTS) {
            int[] d = CityBuilder.doorOf(l);
            out.add(new Place(Use.HOMES, d[0], d[1], l.x0() + CityGrid.LOT / 2, l.z0() + CityGrid.LOT / 2));
        }
        int in = CityGrid.INNER_STREET + 1;
        if (size == CitySize.CASTLE) { // the garrison at drill, at the stores, and by the gate
            for (int s : new int[] {-1, 1}) {
                out.add(new Place(Use.DRILL, s * 7, 15, s * 7, 17));
                out.add(new Place(Use.STORE, s * 14, -10, s * 14, -14));
                out.add(new Place(Use.GATE, s * 2, 18, 0, 30));
            }
            return List.copyOf(out);
        }
        if (size == CitySize.VILLAGE) {
            for (int[] o : AXES) out.add(new Place(Use.STREET, o[0] * 14 + o[1], o[1] * 14 + o[0], o[0] * 14 - o[1], o[1] * 14 - o[0]));
            for (int[] o : AXES) out.add(new Place(Use.GATE, o[0] * in, o[1] * in, o[0] * 30, o[1] * 30));
            for (int[] c : CORNERS) {
                out.add(new Place(Use.STREET, c[0] * in, c[1] * in, 0, 0));
                // No wards yet: a village's work is out on the grass between its lots and its fence.
                out.add(new Place(Use.GARDEN, c[0] * in, c[1] * 7, c[0] * 21, c[1] * 7));
                out.add(new Place(Use.CRAFT, c[0] * 7, c[1] * in, c[0] * 7, c[1] * 21));
            }
            return List.copyOf(out);
        }
        for (int[] o : AXES) {
            for (int d : new int[] {15, 28}) out.add(new Place(Use.STREET, o[0] * d + o[1] * 2, o[1] * d + o[0] * 2, o[0] * d - o[1] * 2, o[1] * d - o[0] * 2));
            int g = CityGrid.WALL_STREET + 1;
            out.add(new Place(Use.GATE, o[0] * g + o[1] * 2, o[1] * g + o[0] * 2, o[0] * 45, o[1] * 45));
        }
        for (int[] c : CORNERS) {
            out.add(new Place(Use.STREET, c[0] * in, c[1] * in, c[0] * 25, c[1] * 25));
            int w = CityGrid.WALL_STREET + 1;
            out.add(new Place(Use.STREET, c[0] * w, c[1] * w, c[0] * 25, c[1] * 25));
            out.add(new Place(Use.STREET, c[0] * w, c[1] * 12, c[0] * 25, c[1] * 12));
            out.add(new Place(Use.STREET, c[0] * 12, c[1] * w, c[0] * 12, c[1] * 25));
        }
        for (CityGrid.Ward w : CityGrid.WARDS) {
            Use use = use(ward.apply(w));
            int mx = w.x0() + CityGrid.WARD / 2, mz = w.z0() + CityGrid.WARD / 2;
            int[] front = switch (w.turn() & 3) {
                case 0 -> new int[] {0, 1};
                case 1 -> new int[] {-1, 0};
                case 2 -> new int[] {0, -1};
                default -> new int[] {1, 0};
            };
            // Before its front, and inside it, if there is a way in.
            for (int along : new int[] {-5, 0, 5}) {
                int x = mx + front[0] * 8 + front[1] * along, z = mz + front[1] * 8 + front[0] * along;
                out.add(new Place(use, x, z, x - front[0] * 3, z - front[1] * 3));
            }
            for (int[] c : CORNERS) out.add(new Place(use, mx + c[0] * 3, mz + c[1] * 3, mx, mz));
        }
        return List.copyOf(out);
    }

    private static final int[][] AXES = {{0, 1}, {1, 0}, {0, -1}, {-1, 0}}, CORNERS = {{1, 1}, {-1, 1}, {-1, -1}, {1, -1}};

    // ---- the day ----------------------------------------------------------------------------------------------------

    /** A city's places by what they are for, ready to choose from. */
    public static final class Town {
        public final List<Place> places;
        private final Map<Use, int[]> by = new EnumMap<>(Use.class);
        private final int[] work;

        public Town(List<Place> places) {
            this.places = List.copyOf(places);
            for (Use u : Use.values()) by.put(u, pick(p -> p.use() == u));
            work = pick(p -> p.use().work());
        }

        private int[] pick(java.util.function.Predicate<Place> which) {
            return java.util.stream.IntStream.range(0, places.size()).filter(i -> which.test(places.get(i))).toArray();
        }

        /** One of the places for any of these uses, by a steady number; any place at all where the city has none of them. */
        private int one(int pick, Use... uses) {
            int n = 0;
            for (Use u : uses) n += by.get(u).length;
            if (n == 0) return places.isEmpty() ? -1 : Math.floorMod(pick, places.size());
            int k = Math.floorMod(pick, n);
            for (Use u : uses) {
                int[] of = by.get(u);
                if (k < of.length) return of[k];
                k -= of.length;
            }
            return -1;
        }

        /** The place nearest a spot for one of these uses, among the few nearest, by a steady number. */
        private int near(int x, int z, int pick, Use... uses) {
            List<Integer> all = new ArrayList<>();
            for (Use u : uses) for (int i : by.get(u)) all.add(i);
            if (all.isEmpty()) return one(pick, uses);
            all.sort(java.util.Comparator.comparingDouble(i -> Math.hypot(places.get(i).x() - x, places.get(i).z() - z)));
            return all.get(Math.floorMod(pick, Math.min(4, all.size())));
        }

        /**
         * Where a citizen is at a time of day, as a place of {@link #places}; -1 in a city with none.
         *
         * @param dayTime the world's running time, so one day is not the last one over again
         * @param home    where it lives
         */
        public int at(int index, long dayTime, int[] home) {
            Life life = life(index);
            long now = dayTime + CrowdRules.mix(index, 11) % life.stay; // not everybody at once
            int t = (int) Math.floorMod(dayTime, 24_000L), stay = (int) Math.floorMod(now / life.stay, 1L << 30);
            int pick = CrowdRules.mix(index, stay);
            boolean evening = t >= EVENING;
            return switch (life) {
                case WORKER -> {
                    if (evening) yield one(pick, Use.HOMES, Use.STREET, Use.SQUARE, Use.SHRINE, Use.GROVE);
                    if (t >= NOON && t < AFTERNOON) yield one(pick, Use.MARKET, Use.SHOP, Use.GROVE, Use.STREET);
                    if (work.length == 0) yield one(pick, Use.HOMES, Use.STREET);
                    if (pick % 5 == 0) yield one(pick / 5, Use.STORE, Use.STREET); // an errand
                    yield work[Math.floorMod(index * 7 + index / LIVES.length, work.length)];
                }
                case SHOPPER -> evening ? one(pick, Use.HOMES, Use.STREET) : one(pick, Use.MARKET, Use.SHOP, Use.HOMES, Use.STORE);
                case STROLLER -> pick % 7 == 0 ? one(pick / 7, Use.SQUARE) : one(pick, Use.STREET, Use.GATE, Use.GROVE, Use.SHRINE, Use.HOMES);
                case NEIGHBOUR -> pick % 5 == 0 ? one(pick / 5, Use.HALL, Use.MARKET) : near(home[0], home[1], pick, Use.HOMES, Use.STREET, Use.GARDEN);
                // Children choose by the hour alone, a few together, so they turn up in the same place.
                case CHILD -> one(CrowdRules.mix(index / LIVES.length % 3, (int) Math.floorMod(dayTime / life.stay, 1L << 30)), Use.STREET, Use.SQUARE, Use.GROVE);
                case WATCH -> one(pick, Use.GATE, Use.STREET);
            };
        }
    }
}
