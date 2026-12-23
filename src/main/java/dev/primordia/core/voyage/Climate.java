package dev.primordia.core.voyage;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A planet's climate: two gauges, air and heat, each 0 to 100 and best at 50. The nearer both are to the middle, the
 * higher the level it allows. Devices by the colonies move the gauges a little each dawn. Without the life to hold a
 * level ({@link FoodWeb}) the gauges slip back towards where they began. Pure.
 *
 * @param air       0 is no air, 100 a crushing sky
 * @param heat      0 is frozen, 100 burning
 * @param airStart  where air began, and where it drifts back to
 * @param heatStart as airStart
 * @param unfilled  dawns the climate has stood higher than the food web can hold
 * @param rooted    rows of life that count as filled whatever lives there: land brought alive before there were food
 *                  webs keeps its level
 * @param resting   after a slip, the rows that must be filled before the devices work again; 0 when they do work
 */
public record Climate(int air, int heat, int airStart, int heatStart, int unfilled, int rooted, int resting) {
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
     * For levels 1, 2 and 3, the distance from the middle that the two gauges together must stay under, as Spore
     * measures it (SPTerrainTerraform): a straight line from (50, 50), so the levels are circles, not squares.
     */
    private static final int[] UNDER = {30, 20, 10};

    public Climate {
        air = clamp(air);
        heat = clamp(heat);
        airStart = clamp(airStart);
        heatStart = clamp(heatStart);
        unfilled = Math.max(0, Math.min(GRACE, unfilled));
        rooted = Math.max(0, Math.min(3, rooted));
        resting = Math.max(0, Math.min(3, resting));
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(100, v));
    }

    /** What moves a gauge. The old Emitter helps whichever gauge is further out. */
    public enum Device {
        AIR_PUMP("air_pump", 1, 0), AIR_VENT("air_vent", -1, 0), HEATER("heater", 0, 1), COOLER("cooler", 0, -1), EMITTER("emitter", 0, 0);

        public final String id;
        final int air, heat;

        Device(String id, int air, int heat) {
            this.id = id;
            this.air = air;
            this.heat = heat;
        }

        public static Optional<Device> byId(String id) {
            for (Device d : values()) if (d.id.equals(id)) return Optional.of(d);
            return Optional.empty();
        }
    }

    /** A ship's climate tools, each of which pushes one gauge one way. */
    public enum Push {
        CLOUD_SEEDER(ShipPart.CLOUD_SEEDER, true, 1), VAPORISER(ShipPart.VAPORISER, true, -1),
        EMBER_STRIKE(ShipPart.EMBER_STRIKE, false, 1), FROST_COMET(ShipPart.FROST_COMET, false, -1);

        public final ShipPart tool;
        /** Whether it moves air; heat if not. */
        public final boolean air;
        final int way;

        Push(ShipPart tool, boolean air, int way) {
            this.tool = tool;
            this.air = air;
            this.way = way;
        }

        /** The gauge's name in saves. */
        public String gauge() {
            return air ? "air" : "heat";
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

    public static Climate start(int air, int heat) {
        return new Climate(air, heat, air, heat, 0, 0, 0);
    }

    /** The story planets' climates, by id without its namespace. */
    private static final Map<String, Climate> STORY = Map.of(
            "hush", start(4, 32), "selke", start(84, 40), "scald", start(42, 96), "brumal", start(44, 4), "verdance", start(82, 66),
            "loft", start(18, 38), "fallow", start(10, 24), "kiln", start(0, 98), "the_end", start(14, 18));

    /**
     * Where a planet's climate begins. A story planet's is fixed; any other's follows from its hazards, and its id
     * nudges it a little so that no two are quite alike. A planet with no hazards begins one step short of Settled.
     */
    public static Climate begin(String planetId, List<String> hazards) {
        Climate story = STORY.get(Spice.bare(planetId));
        if (story != null) return story;
        long h = SpiceRules.mix(planetId.hashCode());
        int air = 31 + (int) Math.floorMod(h, 5L), heat = 31 + (int) Math.floorMod(h >> 8, 5L);
        int nudge = (int) Math.floorMod(h >> 16, 9L);
        for (String id : hazards) {
            switch (Hazard.byId(id).orElse(Hazard.DARK)) {
                case NO_AIR -> air = nudge;
                case PRESSURE -> air = 100 - nudge;
                case HEAT -> heat = 100 - nudge;
                case COLD -> heat = nudge;
                case DARK -> { }
            }
        }
        return start(air, heat);
    }

    /** The same, on a world that is hot by nature: it has as far to go, and wants cooling where another wants warming. */
    public static Climate beginHot(String planetId, List<String> hazards) {
        Climate c = begin(planetId, hazards);
        return c.heat < BEST ? start(c.air, 100 - c.heat) : c;
    }

    /** The level this climate allows, 0 to 3. */
    public int level() {
        return levelAt(air, heat);
    }

    private static int levelAt(int air, int heat) {
        int a = air - BEST, h = heat - BEST, off = a * a + h * h;
        for (int level = UNDER.length; level > 0; level--) if (off < UNDER[level - 1] * UNDER[level - 1]) return level;
        return 0;
    }

    /** What a device does here now, as {air, heat}. It rests ({0, 0}) once its gauge is at the middle or past it. */
    public int[] push(Device d) {
        int a = d.air, h = d.heat;
        if (d == Device.EMITTER) {
            if (Math.abs(air - BEST) >= Math.abs(heat - BEST)) a = Integer.signum(BEST - air);
            else h = Integer.signum(BEST - heat);
        }
        return new int[]{toward(air, a), toward(heat, h)};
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
            if (by[0] == 0 && by[1] == 0) continue;
            now = now.moved(by[0], by[1]);
            out.add(i);
        }
        return out;
    }

    private Climate moved(int a, int h) {
        return new Climate(air + a, heat + h, airStart, heatStart, unfilled, rooted, resting);
    }

    /**
     * The climate after a ship's push. On its way to the middle a push stops there, so nobody overshoots; from the
     * middle on it goes the whole way. What it does to the days counted and the devices' rest is nothing: life still
     * has to hold what a tool pushed.
     */
    public Climate pushed(Push p) {
        int gauge = p.air ? air : heat, left = (BEST - gauge) * p.way, by = p.way * (left > 0 ? Math.min(PUSH, left) : PUSH);
        return moved(p.air ? by : 0, p.air ? 0 : by);
    }

    /**
     * Whether a ship may push here now.
     *
     * @param lastDay the day this team last pushed this gauge here, or -1
     * @param theirs  whether a team lives here whose work this one may not undo ({@link #spares})
     */
    public Optional<PushRefusal> refusal(Push p, long lastDay, long today, boolean theirs) {
        if (lastDay == today) return Optional.of(PushRefusal.TODAY);
        Climate next = pushed(p);
        if (next.equals(this)) return Optional.of(PushRefusal.END);
        int before = Math.abs((p.air ? air : heat) - BEST), after = Math.abs((p.air ? next.air : next.heat) - BEST);
        return theirs && after > before ? Optional.of(PushRefusal.THEIRS) : Optional.empty();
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
            now = now.moved(by[0], by[1]);
        }
        return now;
    }

    /** One dawn of slipping back. */
    Climate drifted() {
        return new Climate(slip(air, airStart), slip(heat, heatStart), airStart, heatStart, unfilled, rooted, resting);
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
    public int held(int rows) {
        return Math.max(Math.max(rows, rooted), start(airStart, heatStart).level());
    }

    private Climate rested(int rows) {
        return new Climate(air, heat, airStart, heatStart, unfilled, rooted, rows);
    }

    /** With no days counted against it: a climate that is held whatever lives there, and doesn't slip. */
    public Climate steady() {
        return unfilled == 0 ? this : counted(0);
    }

    private Climate counted(int n) {
        return new Climate(air, heat, airStart, heatStart, n, rooted, resting);
    }

    /** Whether the climate is slipping back for want of life. */
    public boolean slipping(int rows) {
        return level() > held(rows) && unfilled >= GRACE;
    }

    /**
     * This climate brought straight to a level, for old saves and debug: the gauges step towards the middle together,
     * the further one first, only as far as they must.
     */
    public Climate raisedTo(int level) {
        int want = Math.min(level, 3), a = air, h = heat;
        while (levelAt(a, h) < want) {
            if (Math.abs(a - BEST) >= Math.abs(h - BEST)) a += Integer.signum(BEST - a);
            else h += Integer.signum(BEST - h);
        }
        return a == air && h == heat ? this : new Climate(a, h, airStart, heatStart, unfilled, rooted, resting);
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
        return new Climate(a, h, airStart, heatStart, 0, rooted, resting);
    }

    public Climate withRooted(int rows) {
        return new Climate(air, heat, airStart, heatStart, unfilled, rows, resting);
    }

    /** The same gauges, drifting back to new starts. */
    public Climate withStarts(int a, int h) {
        return new Climate(air, heat, a, h, unfilled, rooted, resting);
    }

    public Climate withGauges(int a, int h) {
        return new Climate(a, h, airStart, heatStart, 0, rooted, 0);
    }
}
