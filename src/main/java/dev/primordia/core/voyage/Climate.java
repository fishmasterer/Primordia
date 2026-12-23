package dev.primordia.core.voyage;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A planet's climate: three gauges, air, heat and water, each 0 to 100 and best at 50. The nearer all are to the middle,
 * the higher the level it allows. Devices by the colonies move the gauges a little each dawn, ships' climate tools push
 * them ({@link Push}), and fighting over a planet leaves its mark on them ({@link SideEffect}). Without the life to hold a
 * level ({@link FoodWeb}) the gauges slip back towards where they began. Pure.
 *
 * @param air       0 is no air, 100 a crushing sky
 * @param heat      0 is frozen, 100 burning
 * @param water     0 is bone dry, 100 drowned
 * @param airStart  where air began, and where it drifts back to
 * @param heatStart as airStart
 * @param waterStart as airStart
 * @param unfilled  dawns the climate has stood higher than the food web can hold
 * @param rooted    rows of life that count as filled whatever lives there: land brought alive before there were food
 *                  webs keeps its level
 * @param resting   after a slip, the rows that must be filled before the devices work again; 0 when they do work
 */
public record Climate(int air, int heat, int water, int airStart, int heatStart, int waterStart, int unfilled, int rooted, int resting) {
    public static final int BEST = 50;
    /** How far a device moves its gauge each dawn, and how far an unheld climate slips. */
    public static final int STEP = 2, DRIFT = 2;
    /** Working devices that count on one planet. */
    public static final int MAX_DEVICES = 5;
    /** How far one use of a ship's climate tool moves its gauge: two dawns of one device. */
    public static final int PUSH = 2 * STEP;
    /** Dawns a level holds without its row before the climate slips. */
    public static final int GRACE = 3;
    /**
     * For levels 1, 2 and 3, the distance from the middle that air and heat together must stay under, as Spore
     * measures it (SPTerrainTerraform): a straight line from (50, 50), so the levels are circles, not squares. Water is
     * measured by itself against the same limits, and the worse of the two answers is the planet's.
     */
    private static final int[] UNDER = {30, 20, 10};

    public Climate {
        air = clamp(air);
        heat = clamp(heat);
        water = clamp(water);
        airStart = clamp(airStart);
        heatStart = clamp(heatStart);
        waterStart = clamp(waterStart);
        unfilled = Math.max(0, Math.min(GRACE, unfilled));
        rooted = Math.max(0, Math.min(3, rooted));
        resting = Math.max(0, Math.min(3, resting));
    }

    /** A climate whose water is at its best and stays there. */
    public Climate(int air, int heat, int airStart, int heatStart, int unfilled, int rooted, int resting) {
        this(air, heat, BEST, airStart, heatStart, BEST, unfilled, rooted, resting);
    }

    /** One of the three things that are measured. */
    public enum Gauge {
        AIR("air"), HEAT("heat"), WATER("water");

        /** Its name in saves and message keys. */
        public final String id;

        Gauge(String id) {
            this.id = id;
        }
    }

    public int gauge(Gauge g) {
        return switch (g) {
            case AIR -> air;
            case HEAT -> heat;
            case WATER -> water;
        };
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(100, v));
    }

    /** What moves a gauge. The old Emitter helps whichever gauge is further out. */
    public enum Device {
        AIR_PUMP("air_pump", Gauge.AIR, 1), AIR_VENT("air_vent", Gauge.AIR, -1), HEATER("heater", Gauge.HEAT, 1), COOLER("cooler", Gauge.HEAT, -1),
        EMITTER("emitter", null, 0), WATER_PUMP("water_pump", Gauge.WATER, 1), DRAIN("drain", Gauge.WATER, -1);

        public final String id;
        /** Null for the Emitter, which picks for itself. */
        final Gauge gauge;
        final int way;

        Device(String id, Gauge gauge, int way) {
            this.id = id;
            this.gauge = gauge;
            this.way = way;
        }

        public static Optional<Device> byId(String id) {
            for (Device d : values()) if (d.id.equals(id)) return Optional.of(d);
            return Optional.empty();
        }
    }

    /** A ship's climate tools, each of which pushes one gauge one way. */
    public enum Push {
        CLOUD_SEEDER(ShipPart.CLOUD_SEEDER, Gauge.AIR, 1), VAPORISER(ShipPart.VAPORISER, Gauge.AIR, -1),
        EMBER_STRIKE(ShipPart.EMBER_STRIKE, Gauge.HEAT, 1), FROST_COMET(ShipPart.FROST_COMET, Gauge.HEAT, -1),
        RAIN_BRINGER(ShipPart.RAIN_BRINGER, Gauge.WATER, 1), DRY_WIND(ShipPart.DRY_WIND, Gauge.WATER, -1);

        public final ShipPart tool;
        public final Gauge gauge;
        final int way;

        Push(ShipPart tool, Gauge gauge, int way) {
            this.tool = tool;
            this.gauge = gauge;
            this.way = way;
        }

        public static Optional<Push> of(ShipPart tool) {
            for (Push p : values()) if (p.tool == tool) return Optional.of(p);
            return Optional.empty();
        }
    }

    /** Why a push does nothing. */
    public enum PushRefusal {
        /** This team has pushed this gauge of this planet today. */
        TODAY,
        /** The gauge is at its end. */
        END,
        /** It would undo the work of another team that lives there. */
        THEIRS
    }

    /** A planet as it begins, with its water at its best. */
    public static Climate start(int air, int heat) {
        return start(air, heat, BEST);
    }

    public static Climate start(int air, int heat, int water) {
        return new Climate(air, heat, water, air, heat, water, 0, 0, 0);
    }

    /** The story planets' climates, by id without its namespace. Brumal's water is ice, and Scald's sea is no water at all. */
    private static final Map<String, Climate> STORY = Map.of(
            "hush", start(4, 32, 8), "selke", start(84, 40, 85), "scald", start(42, 96, 12), "brumal", start(44, 4, 30), "verdance", start(82, 66, 47),
            "loft", start(18, 38, 42), "fallow", start(10, 24, 44), "kiln", start(0, 98, 2), "the_end", start(14, 18, 43));
    /** Where the water of a made planet with no sea begins, and how much more one that is all sea has. */
    private static final int DRY = 32, SEA = 40;

    /**
     * Where a planet's climate begins. A story planet's is fixed; any other's follows from its hazards and how much of
     * it is sea, and its id nudges it a little so that no two are quite alike. A planet with no hazards begins one step
     * short of Settled.
     *
     * @param sea how much of the planet lies under water or ice, 0 to 1
     */
    public static Climate begin(String planetId, List<String> hazards, double sea) {
        Climate story = STORY.get(Spice.bare(planetId));
        if (story != null) return story;
        long h = SpiceRules.mix(planetId.hashCode());
        int air = 31 + (int) Math.floorMod(h, 5L), heat = 31 + (int) Math.floorMod(h >> 8, 5L);
        int nudge = (int) Math.floorMod(h >> 16, 9L);
        int water = DRY + (int) Math.round(SEA * Math.max(0, Math.min(1, sea))) + (int) Math.floorMod(h >> 24, 5L);
        for (String id : hazards) {
            switch (Hazard.byId(id).orElse(Hazard.DARK)) {
                case NO_AIR -> {
                    air = nudge;
                    water -= 14;
                }
                case PRESSURE -> air = 100 - nudge;
                case HEAT -> {
                    heat = 100 - nudge;
                    water -= 10;
                }
                case COLD -> heat = nudge;
                case DARK -> { }
            }
        }
        return start(air, heat, water);
    }

    /** The same, on a world that is hot by nature: it has as far to go, and wants cooling where another wants warming. */
    public static Climate beginHot(String planetId, List<String> hazards, double sea) {
        Climate c = begin(planetId, hazards, sea);
        return c.heat < BEST ? start(c.air, 100 - c.heat, c.water) : c;
    }

    /** The level this climate allows, 0 to 3. */
    public int level() {
        return Math.min(levelAt(air, heat), levelOf(water));
    }

    private static int levelAt(int air, int heat) {
        int a = air - BEST, h = heat - BEST, off = a * a + h * h;
        for (int level = UNDER.length; level > 0; level--) if (off < UNDER[level - 1] * UNDER[level - 1]) return level;
        return 0;
    }

    /** What water by itself allows. */
    private static int levelOf(int water) {
        return levelAt(water, BEST);
    }

    /**
     * Water given to a climate kept before water was measured: as near the planet's own as it can be without taking a
     * level from the planet, now or from where it began.
     */
    public Climate watered(int natural) {
        return new Climate(air, heat, near(natural, levelAt(air, heat)), airStart, heatStart, near(natural, levelAt(airStart, heatStart)), unfilled, rooted, resting);
    }

    private static int near(int natural, int level) {
        int most = level == 0 ? BEST : UNDER[level - 1] - 1;
        return Math.max(BEST - most, Math.min(BEST + most, natural));
    }

    /** What a device does here now, as {air, heat, water}. It rests ({0, 0, 0}) once its gauge is at the middle or past it. */
    public int[] push(Device d) {
        Gauge g = d == Device.EMITTER ? furthest() : d.gauge;
        int[] out = new int[Gauge.values().length];
        out[g.ordinal()] = toward(gauge(g), d == Device.EMITTER ? Integer.signum(BEST - gauge(g)) : d.way);
        return out;
    }

    private Gauge furthest() {
        Gauge far = Gauge.AIR;
        for (Gauge g : Gauge.values()) if (Math.abs(gauge(g) - BEST) > Math.abs(gauge(far) - BEST)) far = g;
        return far;
    }

    private static int toward(int gauge, int way) {
        int left = BEST - gauge;
        return way == 0 || Integer.signum(left) != way ? 0 : way * Math.min(STEP, Math.abs(left));
    }

    /** Which of these devices work today, in the order they were stood: a resting one takes no one's place. */
    public List<Integer> working(List<Device> devices) {
        List<Integer> out = new ArrayList<>();
        if (resting > 0) return out;
        Climate now = this;
        for (int i = 0; i < devices.size() && out.size() < MAX_DEVICES; i++) {
            int[] by = now.push(devices.get(i));
            if (by[0] == 0 && by[1] == 0 && by[2] == 0) continue;
            now = now.moved(by);
            out.add(i);
        }
        return out;
    }

    /** The gauges moved by {air, heat, water}, and nothing else changed. */
    public Climate moved(int[] by) {
        return new Climate(air + by[0], heat + by[1], water + by[2], airStart, heatStart, waterStart, unfilled, rooted, resting);
    }

    /**
     * The climate after a ship's push. On its way to the middle a push stops there, so nobody overshoots; from the
     * middle on it goes the whole way. What it does to the days counted and the devices' rest is nothing: life still
     * has to hold what a tool pushed.
     */
    public Climate pushed(Push p) {
        int left = (BEST - gauge(p.gauge)) * p.way;
        int[] by = new int[Gauge.values().length];
        by[p.gauge.ordinal()] = p.way * (left > 0 ? Math.min(PUSH, left) : PUSH);
        return moved(by);
    }

    /**
     * Whether a ship may push here now.
     *
     * @param lastDay the day this team last pushed this gauge here, or -1
     * @param theirs  whether a team lives here whose work this one may not undo ({@link #spares})
     * @param shared  whether another team lives here at all: nobody pushes its water past {@link WaterRules#FLOOD}
     */
    public Optional<PushRefusal> refusal(Push p, long lastDay, long today, boolean theirs, boolean shared) {
        if (lastDay == today) return Optional.of(PushRefusal.TODAY);
        Climate next = pushed(p);
        if (next.equals(this)) return Optional.of(PushRefusal.END);
        int before = Math.abs(gauge(p.gauge) - BEST), after = Math.abs(next.gauge(p.gauge) - BEST);
        boolean floods = shared && p.gauge == Gauge.WATER && next.water() > water && next.water() > WaterRules.FLOOD;
        return floods || theirs && after > before ? Optional.of(PushRefusal.THEIRS) : Optional.empty();
    }

    /** Whether a team's work on a planet is safe from another's ship: always, but in a war while someone of theirs is online. */
    public static boolean spares(boolean atWar, boolean anyOnline) {
        return !atWar || !anyOnline;
    }

    /** One dawn of the devices alone. */
    Climate pushed(List<Device> devices) {
        Climate now = this;
        for (int i : working(devices)) {
            int[] by = now.push(devices.get(i));
            now = now.moved(by);
        }
        return now;
    }

    /** One dawn of slipping back. */
    Climate drifted() {
        return new Climate(slip(air, airStart), slip(heat, heatStart), slip(water, waterStart), airStart, heatStart, waterStart, unfilled, rooted, resting);
    }

    private static int slip(int gauge, int start) {
        int left = start - gauge;
        return gauge + Integer.signum(left) * Math.min(DRIFT, Math.abs(left));
    }

    /**
     * The climate after {@code days} dawns. The devices work through all of them. If the climate then stands higher
     * than the rows of life hold, the day is counted, and after {@link #GRACE} of those the devices give way and the
     * gauges slip back until the life that is there holds them again. Then the devices rest until another row is filled.
     *
     * @param rows     rows of the food web filled today
     * @param attended whether anyone of the teams with a colony here is online. Nothing slips while they are all away
     */
    public Climate dawn(List<Device> devices, int rows, long days, boolean attended) {
        if (days <= 0) return this;
        int held = held(rows);
        if (level() > held && unfilled >= GRACE) {
            if (!attended) return this;
            Climate back = drifted();
            // Down to what the life there holds, the devices stop until there is more of it: else it would climb and slip for ever.
            return back.level() <= held ? back.counted(0).rested(held + 1) : back;
        }
        Climate now = resting > 0 && held >= resting ? rested(0) : this;
        for (long i = 0; i < Math.min(days, 100); i++) now = now.pushed(devices);
        if (now.level() <= held) return now.counted(0);
        return attended ? now.counted(unfilled + 1) : now;
    }

    /** The level that stands without slipping: what the life there holds, and never less than the planet began with. */
    private int held(int rows) {
        return Math.max(Math.max(rows, rooted), start(airStart, heatStart, waterStart).level());
    }

    private Climate rested(int rows) {
        return new Climate(air, heat, water, airStart, heatStart, waterStart, unfilled, rooted, rows);
    }

    private Climate counted(int n) {
        return new Climate(air, heat, water, airStart, heatStart, waterStart, n, rooted, resting);
    }

    /** Whether the climate is slipping back for want of life. */
    public boolean slipping(int rows) {
        return level() > held(rows) && unfilled >= GRACE;
    }

    /**
     * This climate brought straight to a level, for old saves and debug: air and heat step towards the middle together,
     * the further one first, and water by itself, only as far as they must.
     */
    public Climate raisedTo(int level) {
        int want = Math.min(level, 3), a = air, h = heat, w = water;
        while (levelAt(a, h) < want) {
            if (Math.abs(a - BEST) >= Math.abs(h - BEST)) a += Integer.signum(BEST - a);
            else h += Integer.signum(BEST - h);
        }
        while (levelOf(w) < want) w += Integer.signum(BEST - w);
        return a == air && h == heat && w == water ? this : new Climate(a, h, w, airStart, heatStart, waterStart, unfilled, rooted, resting);
    }

    /**
     * This climate fallen to a lower level, as when a sick planet's species is lost (Sickness): the air gauge goes back
     * toward where it began, just far enough. The devices can bring it up again.
     */
    public Climate fellTo(int level) {
        if (level < 0 || level >= level()) return this;
        int a = air, h = heat, way = airStart < BEST ? -1 : 1, hway = heatStart < BEST ? -1 : 1;
        while (levelAt(a, h) > level) { // a step at a time outward, so it stops at the level asked and no lower
            if (a + way >= 0 && a + way <= 100) a += way;
            else h += hway;
        }
        return new Climate(a, h, water, airStart, heatStart, waterStart, 0, rooted, resting);
    }

    public Climate withRooted(int rows) {
        return new Climate(air, heat, water, airStart, heatStart, waterStart, unfilled, rows, resting);
    }

    /** The same gauges, with air and heat drifting back to new starts. */
    public Climate withStarts(int a, int h) {
        return new Climate(air, heat, water, a, h, waterStart, unfilled, rooted, resting);
    }

    public Climate withGauges(int a, int h, int w) {
        return new Climate(a, h, w, airStart, heatStart, waterStart, 0, rooted, 0);
    }
}
