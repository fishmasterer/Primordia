package dev.primordia.core.civ;

import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.progress.CreatureGoals.Goal;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * The introductions at a player's first city and the next (docs/guidance.md, "The first city" and "The second city"), one at a time and in this order. Each is
 * done once by hand with one line on the tracker, and the next waits for the player and not for a clock. A player who goes ahead has
 * it ticked off all the same. Each player has their own: {@code neoforge.civ.CivLessons} keeps them as marks in the Journal.
 */
public enum CivLesson {
    /** Claim the nearest wellspring and carry a first load home. */
    WELLSPRING("wellsprings"),
    /** A Works beside a House, and the first dawn it pays. */
    TOWN("town_sheet"),
    /** Build a vehicle and drive it. */
    VEHICLE("vehicles"),
    /** A rival city's card, a way picked, and a first bar there with the town's flag on it. */
    CITY("winning"),
    /** The first city won: a building placed there, or a hero to govern it. */
    GOVERN("held_cities"),
    /** The ruler who comes because of it, heard to the end. */
    RULER("ruler_visit"),
    /** What that ruler then tries at the city, answered or not. */
    HOLD("holding_city"),
    /** Goods that a crew brings to a city, or from post to post, with no player along. */
    ROUTE("routes"),
    /** A boat built by the water, and a first landing with it. Passed over while the town has no shore. */
    SAIL("boats"),
    /** Something that flies, at four cities: one flight, landed safely. */
    FLY("what_flies"),
    /** The ways the stage can end, from the sixth city on, seen side by side. It goes ahead of the three before it, and waits for none that never had its moment. */
    ENDINGS("endings");

    /** Blocks a player drives before a vehicle is theirs. */
    public static final int DRIVE = 32;
    /** This near a wellspring the tracker says to place the post. The post itself may stand as far off. */
    public static final int AT_SPRING = 12;
    /** This near the middle of a won city the tracker says what to do there, and further off the way to it. */
    public static final int AT_CITY = 64;

    /** This near the water the tracker says to put the Vehicle Workshop there. */
    public static final int AT_SHORE = 24;
    /** Blocks from where a player went aboard to where they step ashore, for it to be a landing somewhere else. */
    public static final int LANDING = 64;
    /** Blocks flown at one go, for the first flight. */
    public static final int FLIGHT = 200;
    /** Blocks between two loading posts, for a run between them to be a route. */
    public static final int ROUTE_LONG = 64;

    /** Its Journal page. */
    public final String page;

    CivLesson(String page) { this.page = page; }

    public String id() { return name().toLowerCase(java.util.Locale.ROOT); }

    /** The Journal mark set once it is done. */
    public String mark() { return "lesson:" + id(); }

    /** The mark set once the first walk through its screen has been seen. */
    public String walk() { return "walk:" + id(); }

    /** The mark of a player whose town was looked over when these came in, so that what it had then is ticked off quietly. */
    public static final String BEGUN = "lesson:begun";
    /** The same for the lessons after the first city, which came later. */
    public static final String BEGUN_NATION = "lesson:begun_nation";

    /** What there is to do about spice. {@link #CLAIM}, then {@link #LOAD}, then {@link #HOME}. */
    public enum Haul { CLAIM, LOAD, HOME }

    /**
     * @param distance  blocks from the player to where it is done: the wellspring, or the Hall with a load
     * @param cave      its spice lies in a cave that nobody has got into yet
     * @param empty     it holds nothing until dawn
     */
    public record Spring(Haul haul, int distance, String direction, boolean cave, boolean empty) {}

    /** Whether it is one of the four at the first city. */
    public boolean first() { return ordinal() <= CITY.ordinal(); }

    /**
     * The city the town won and should see to.
     *
     * @param governed a building was placed there, or a hero governs it
     * @param builds   it takes a building now. One whose wards lie in ruins doesn't, and a hero can govern it all the same
     */
    public record Won(String name, int distance, String direction, boolean governed, boolean builds) {}

    /** The ruler who came because of the first city won, and whether they were heard. */
    public record Visit(String ruler, int distance, String direction, boolean heard) {}

    /**
     * The first thing a rival does to a city the town holds.
     *
     * @param who       the civilization that does it
     * @param announced it is said to come, and hasn't begun
     * @param over      its flag is off that bar, or the city changed hands
     * @param hero      a hero could be sent, and none is there yet
     */
    public record Move(String who, String city, Bar way, boolean announced, boolean over, boolean hero) {}

    /** The nearest water on the town's land that is deep enough for a boat. */
    public record Shore(int distance, String direction) {}

    /**
     * What the town can reach beyond its own land.
     *
     * @param to    the city to send goods to: one with an open trade route, else one the town won
     * @param open  a trade route to it is open
     * @param boats boats the town has or is building
     * @param sky   it has the cities to build what flies
     * @param craft how many of those it has or is building
     * @param flown blocks this player has flown since they took off
     */
    public record Reach(Optional<String> to, boolean open, Optional<Shore> shore, int boats, boolean sky, int craft, int flown) {
        public static final Reach NONE = new Reach(Optional.empty(), false, Optional.empty(), 0);

        /** Before the sky is open. */
        public Reach(Optional<String> to, boolean open, Optional<Shore> shore, int boats) {
            this(to, open, shore, boats, false, 0, 0);
        }
    }

    /**
     * What there is once a city is won.
     *
     * @param knows the town held a city before any of this came in, so no ruler comes and no first move
     * @param awaited a ruler or their first move can come at a dawn. While none can, the lessons go on without them
     */
    public record Nation(Optional<Won> won, Optional<Visit> visit, Optional<Move> move, boolean knows, boolean awaited, Reach reach) {
        public static final Nation NONE = new Nation(Optional.empty(), Optional.empty(), Optional.empty());

        public Nation(Optional<Won> won, Optional<Visit> visit, Optional<Move> move) {
            this(won, visit, move, false);
        }

        public Nation(Optional<Won> won, Optional<Visit> visit, Optional<Move> move, boolean knows) {
            this(won, visit, move, knows, true, Reach.NONE);
        }
    }

    /**
     * The ways the stage can end, once the town is large enough to see them.
     *
     * @param stone the Unity Spire's stone stands, and shows them too
     * @param seen  the player has looked at them
     */
    public record End(boolean stone, boolean seen) {}

    /** How far a building of the lesson is. {@link #ALONE} is a Works with no House beside it. */
    public enum Site { NONE, RAISING, ALONE, READY }

    /**
     * What the lessons go by.
     *
     * @param spring   the wellspring to work on, or empty where there is none to have
     * @param springs  wellsprings the town holds
     * @param houses   finished Houses
     * @param paid     a dawn has paid since the Works stood beside a House
     * @param yard     the Workshop
     * @param afford   the fund holds a land vehicle's price, and a Workshop's too while none stands or is being raised
     * @param vehicles vehicles the town has or is building
     * @param driven   blocks this player has driven
     * @param city     the met city to work on
     * @param flag     the town leads a bar at some city, or holds one
     * @param held     cities the town holds
     * @param walked   the walk through the rival city's card was seen
     * @param picked   the way the player picked there
     * @param doorstep the nearest of that city's own tribes that the town can still win over, which is the first step to it
     * @param nation   what there is once a city is won
     * @param end      the ways the stage can end
     */
    public record Facts(TownSteps.State town, Optional<Spring> spring, int springs, int houses, Site works, boolean paid, Site yard, boolean afford, int vehicles, int driven,
                        Optional<CivGuide.City> city, boolean flag, int held, boolean walked, Optional<Bar> picked, Optional<String> doorstep, Nation nation, Optional<End> end) {
        /** With the end of the stage still far off. */
        public Facts(TownSteps.State town, Optional<Spring> spring, int springs, int houses, Site works, boolean paid, Site yard, boolean afford, int vehicles, int driven,
                     Optional<CivGuide.City> city, boolean flag, int held, boolean walked, Optional<Bar> picked, Optional<String> doorstep, Nation nation) {
            this(town, spring, springs, houses, works, paid, yard, afford, vehicles, driven, city, flag, held, walked, picked, doorstep, nation, Optional.empty());
        }

        /** With no tribe left to win at the city. */
        public Facts(TownSteps.State town, Optional<Spring> spring, int springs, int houses, Site works, boolean paid, Site yard, boolean afford, int vehicles, int driven,
                     Optional<CivGuide.City> city, boolean flag, int held, boolean walked, Optional<Bar> picked) {
            this(town, spring, springs, houses, works, paid, yard, afford, vehicles, driven, city, flag, held, walked, picked, Optional.empty(), Nation.NONE);
        }
    }

    /** Whether it can begin, the ones before it being done. */
    boolean moment(Facts f) {
        return switch (this) {
            case WELLSPRING -> f.spring.isPresent();
            case TOWN -> true;
            case VEHICLE -> f.yard != Site.NONE || f.vehicles > 0 || f.afford;
            case CITY -> f.city.isPresent();
            case GOVERN -> f.nation.won.isPresent();
            case RULER -> f.nation.visit.isPresent();
            case HOLD -> f.nation.move.isPresent();
            case ROUTE -> f.nation.reach.to.isPresent();
            case SAIL -> f.nation.reach.shore.isPresent() || f.nation.reach.boats > 0;
            case FLY -> f.nation.reach.sky;
            case ENDINGS -> f.end.isPresent();
        };
    }

    /** Whether what the town and the player have done finishes it. A load brought home, a crew's delivery and a landing are told when they happen. */
    public boolean finished(Facts f) {
        return switch (this) {
            case WELLSPRING, ROUTE, SAIL, FLY -> false;
            case TOWN -> f.works == Site.READY && f.paid;
            case VEHICLE -> f.driven >= DRIVE;
            case CITY -> f.flag;
            case GOVERN -> f.nation.won.filter(Won::governed).isPresent();
            case RULER -> f.nation.visit.filter(Visit::heard).isPresent();
            case HOLD -> f.nation.move.filter(Move::over).isPresent();
            case ENDINGS -> f.end.filter(End::seen).isPresent();
        };
    }

    /** Whether a town had it before these came in. One that holds a city has been through the four of the first. */
    public boolean had(Facts f) {
        return first() && f.held > 0 || switch (this) {
            case WELLSPRING -> f.springs > 0;
            case TOWN -> f.works == Site.READY;
            case VEHICLE -> f.vehicles > 0;
            case CITY -> f.flag;
            case GOVERN, ENDINGS -> finished(f);
            case RULER, HOLD -> f.nation.knows || finished(f);
            case ROUTE -> f.nation.knows && f.nation.reach.open;
            case SAIL -> f.nation.reach.boats > 0;
            case FLY -> f.nation.reach.craft > 0;
        };
    }

    /** Whether the next one goes ahead of it: there is no wellspring or shore, or no ruler who could come. It opens as soon as there is. */
    private boolean passed(Facts f) {
        return switch (this) {
            case WELLSPRING, SAIL -> !moment(f);
            case RULER, HOLD -> !moment(f) && !f.nation.awaited;
            default -> false;
        };
    }

    /**
     * The one open now: the first that isn't {@code done} or {@code passed} over, if its moment has come. Seeing how the stage can end takes a glance, so {@link #ENDINGS} waits for nothing but a lesson up to {@link #HOLD} that is open.
     */
    public static Optional<CivLesson> open(Facts f, Predicate<CivLesson> done) {
        Optional<CivLesson> next = Arrays.stream(values()).filter(l -> !done.test(l) && !l.passed(f)).findFirst().filter(l -> l.moment(f));
        return next.filter(l -> l.ordinal() <= HOLD.ordinal()).or(() -> Optional.of(ENDINGS).filter(l -> !done.test(l) && l.moment(f))).or(() -> next);
    }

    /** The next thing to do for it, in one line. Hungry citizens go ahead of any of them. */
    public Goal line(Facts f) {
        List<Goal> first = TownSteps.firstHour(f.town);
        if (f.town.starving()) return first.get(0);
        return switch (this) {
            case WELLSPRING -> spring(f.spring.orElseThrow());
            case TOWN -> {
                if (f.works == Site.READY) yield goal("Your Works pays at dawn. Use the Hall to see what it earns");
                if (f.works == Site.RAISING) yield goal("Your builders are raising the Works");
                if (!first.isEmpty()) yield first.get(0);
                if (f.works == Site.ALONE) yield goal("Build a House beside your Works: take its Blueprint at the Town Hall");
                yield f.houses == 0 ? goal("Build a House: take its Blueprint at the Town Hall, then use it on a plot")
                        : goal("Put a Works beside a House, or two: take its Blueprint at the Hall");
            }
            case VEHICLE -> f.vehicles > 0 ? new Goal("Drive your vehicle", Math.min(DRIVE, f.driven), DRIVE)
                    : f.yard == Site.READY ? goal(f.afford ? "Build a vehicle at the Workshop" : "Save up for a vehicle: your Works pays at dawn")
                    : f.yard == Site.RAISING ? goal("Your builders are raising the Workshop") : goal("Build a Workshop: take its Blueprint at the Town Hall");
            case CITY -> city(f, f.city.orElseThrow());
            case GOVERN -> {
                Won w = f.nation.won.orElseThrow();
                yield goal(w.distance > AT_CITY ? w.name + " builds nothing by itself. See to it: " + w.distance + " blocks " + w.direction
                        : w.builds ? "Use " + w.name + "'s Hall: place a building, or let a hero govern" : w.name + " can't build yet. Use its Hall to let a hero govern");
            }
            case RULER -> {
                Visit v = f.nation.visit.orElseThrow();
                yield goal("Hear " + v.ruler + " out: " + v.distance + " blocks " + v.direction);
            }
            case HOLD -> goal(hold(f.nation.move.orElseThrow()));
            case ROUTE -> {
                String to = f.nation.reach.to.orElseThrow();
                yield goal(f.nation.reach.open ? "Send a crew to " + to + ": use the Bone Whistle on a loaded Trade cart" : "Open a trade route with " + to + " at its market");
            }
            case FLY -> f.nation.reach.craft == 0 ? goal("Build something that flies at the Workshop")
                    : f.nation.reach.flown >= FLIGHT ? goal("Come down gently") : new Goal("Fly 200 blocks, then land", f.nation.reach.flown, FLIGHT);
            case SAIL -> goal(f.nation.reach.boats > 0 ? "Sail your boat to another shore and step off" : f.nation.reach.shore.map(s -> s.distance <= AT_SHORE
                    ? "Put a Vehicle Workshop here with its pad on the water, and build a boat" : "Build a boat by the water: " + s.distance + " blocks " + s.direction).orElseThrow());
            case ENDINGS -> goal(f.end.orElseThrow().stone ? "Use the Spire Stone to see the ways this stage can end" : "Press How will it end? on the Towns page to see the ways to finish");
        };
    }

    private static Goal goal(String text) { return new Goal(text, 0, 0); }

    /** What a rival is doing to a city, and the answer to it. */
    private static String hold(Move m) {
        if (m.announced) return m.who + " will act against " + m.city + ". Your Atlas shows how";
        String or = m.hero ? ", or send a hero" : "";
        return switch (m.way) {
            case TRADE -> m.who + " is buying " + m.city + ". Deliver to its market" + or;
            case SWAY -> m.who + " is winning " + m.city + " over. Raise its Mood" + or;
            case FORCE -> m.who + " is attacking " + m.city + ". Post soldiers there" + or;
        };
    }

    private static Goal spring(Spring s) {
        String way = ": " + s.distance + " blocks " + s.direction;
        return goal(switch (s.haul) {
            case CLAIM -> s.distance <= AT_SPRING ? "Place your Claim Post here to claim the wellspring" : "Claim the wellspring" + way;
            case LOAD -> s.distance > AT_SPRING ? "Fetch spice from your wellspring" + way : s.empty ? "Your wellspring is empty. It fills again at dawn"
                    : s.cave ? "Dig down: its spice lies in a cave about 40 blocks below" : "Stand still by it to load an armful";
            case HOME -> "Carry your load home" + way;
        });
    }

    private static Goal city(Facts f, CivGuide.City c) {
        if (f.picked.isEmpty()) return c.started() || f.walked ? CivGuide.work(c, true) : goal("See how to win " + c.name() + ": look at its card on your Atlas");
        if (c.started()) return CivGuide.work(c, true);
        if (f.doorstep.isPresent()) return goal(doorstep(f.picked.get(), f.doorstep.get()));
        return goal("Win " + c.name() + " " + CivGuide.firstMove(f.picked.get()));
    }

    /** How to win a tribe over so that its city's bar for that way moves. */
    private static String doorstep(Bar way, String tribe) {
        return switch (way) {
            case SWAY -> "Play for the " + tribe + ", as you did in Tribe";
            case TRADE -> "Bring the " + tribe + " goods they are short of";
            case FORCE -> "Beat the fighters of the " + tribe + " in a raid";
        };
    }
}
