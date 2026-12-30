package dev.primordia.core.companion;

import dev.primordia.core.civ.crew.CrewShares;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.stage.Stage;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * The one order wheel (cohesion design, step 7): hold the Orders key with a Bone Whistle on you and point. Its wedges
 * follow your stage, so the same key orders the pack, the tribe and the town's guards.
 */
public final class OrderWheel {
    private OrderWheel() {}

    public enum Group { PACK, TEAM, TRIBE, GUARDS, FIGHT, CHIEF, CREW, BONES }

    public enum Entry {
        FOLLOW(Group.PACK), STAY(Group.PACK), HUNT(Group.PACK), CALL_BACK(Group.PACK),
        /** The old Call Horn: teammates hear where you are, you glow, and your side's pack comes running. */
        CALL_TEAM(Group.TEAM),
        WORK(Group.TRIBE),
        /** The town stage's three fighting orders, for a tribe. Its pack takes them too, so the wheel has each of them once. */
        TRIBE_FOLLOW(Group.TRIBE), TRIBE_CHARGE(Group.TRIBE), TRIBE_HOLD(Group.TRIBE),
        /** Work, and tonight skip the fire and work until midnight, then sleep in (core.job.DayRoutine). */
        WORK_LATE(Group.TRIBE),
        MOVE(Group.GUARDS), GUARD_FOLLOW(Group.GUARDS), CHARGE(Group.GUARDS), HOLD(Group.GUARDS), POSTS(Group.GUARDS),
        /** For one group of troops: stand close together, or well apart. */
        CLOSE_UP(Group.GUARDS), SPREAD_OUT(Group.GUARDS),
        /** What the pack does in this fight ({@link PackPlays.Command}): only while there is one, and without a whistle too. */
        FOCUS(Group.FIGHT), ALL_IN(Group.FIGHT), FALL_BACK(Group.FIGHT),
        /** The chief's two powers ({@link dev.primordia.core.tribe.ChiefPower}), once a day each. */
        DIET_POWER(Group.CHIEF), PATH_POWER(Group.CHIEF),
        /** A town's orders to one of its {@link Crew}s: work near a spot first, come with me, stand round me, go home, work late, and all of it over. */
        WORK_HERE(Group.CREW), COME_ALONG(Group.CREW), GATHER_ROUND(Group.CREW), GO_HOME(Group.CREW), CREW_LATE(Group.CREW),
        BACK_TO_WORK(Group.CREW),
        /** A companion fetches what lies in your old bones: only while there are any, and without a whistle too, as that lies in them. */
        FETCH(Group.BONES);

        public final Group group;

        Entry(Group group) { this.group = group; }

        /** The lang key of the wedge's label, under {@code primordia.ui.}. */
        public String key() { return "wheel." + name().toLowerCase(Locale.ROOT); }

        public static Entry byIndex(int i) {
            Entry[] all = values();
            return i >= 0 && i < all.length ? all[i] : null;
        }
    }

    /** Which of a town's people a {@link Crew} is. {@code OTHERS} are nobody of the town: the pack, the team. */
    public enum Who { JOBS, FRIENDS, ALL, OTHERS }

    /**
     * One choice on the inner ring of a town's wheel: who is ordered, and the orders they take, clockwise from the top.
     * {@code icon} is a job, for its medal, or a glyph.
     */
    public record Crew(String id, Who who, Set<String> jobs, String icon, List<Entry> orders) {
        /** The lang key of its name, under {@code primordia.ui.}. */
        public String key() { return troops(id).map(g -> "army.group." + g.name().toLowerCase(Locale.ROOT)).orElse("wheel.crew." + id); }

        /** Whether a citizen with this job belongs to it. */
        public boolean has(String job, boolean friend) {
            return switch (who) {
                case JOBS -> jobs.contains(job);
                case FRIENDS -> friend;
                case ALL -> true;
                case OTHERS -> false;
            };
        }
    }

    private static final List<Entry> WORKERS = List.of(Entry.WORK_HERE, Entry.COME_ALONG, Entry.GATHER_ROUND, Entry.GO_HOME, Entry.CREW_LATE, Entry.BACK_TO_WORK);
    private static final List<Entry> PEOPLE = List.of(Entry.GATHER_ROUND, Entry.COME_ALONG, Entry.GO_HOME, Entry.CREW_LATE, Entry.BACK_TO_WORK);
    private static final Crew FIGHT = new Crew("fight", Who.OTHERS, Set.of(), "wheel_hunt", List.of(Entry.FOCUS, Entry.ALL_IN, Entry.FALL_BACK));

    /** Who a town's wheel can order. Add a group here with orders of its own and the wheel shows it. */
    public static final List<Crew> CREWS = List.of(
            new Crew("guards", Who.JOBS, Set.of(Roles.GUARD), Roles.GUARD, List.of(Entry.MOVE, Entry.GUARD_FOLLOW, Entry.CHARGE, Entry.HOLD, Entry.POSTS)),
            new Crew("builders", Who.JOBS, Set.of(Roles.BUILDER, Roles.EARTHWORKS), Roles.BUILDER, WORKERS),
            new Crew("food", Who.JOBS, CrewShares.FOOD, Roles.GATHERER, WORKERS),
            new Crew("all", Who.ALL, Set.of(), "team", PEOPLE),
            new Crew("friends", Who.FRIENDS, Set.of(), "heart", PEOPLE),
            new Crew("pack", Who.OTHERS, Set.of(), "wheel_call_back", List.of(Entry.CALL_BACK, Entry.CALL_TEAM)));

    /** Groups of troops the inner ring has room for. */
    public static final int MOST_TROOPS = 5;
    private static final String TROOPS = "troops/";

    /** A town's troops of a group on the wheel, however many squads they are. */
    public static Crew troops(Troop.Group group) {
        String icon = switch (group) {
            case LINE -> "order_defend";
            case SHOCK -> "stance_combat";
            case SKIRMISHERS, SHOTS -> "wheel_hunt";
            case RIDERS, HEAVY_RIDERS, RUNNING_SHOTS -> "wheel_call_back";
        };
        return new Crew(TROOPS + group.name().toLowerCase(Locale.ROOT), Who.OTHERS, Set.of(), icon, List.of(Entry.MOVE, Entry.CHARGE, Entry.HOLD, Entry.GUARD_FOLLOW, Entry.CLOSE_UP, Entry.SPREAD_OUT, Entry.POSTS));
    }

    /** The group of troops a crew's id names; nothing for any other crew. */
    public static Optional<Troop.Group> troops(String id) {
        for (Troop.Group g : Troop.Group.values()) if (id.equals(TROOPS + g.name().toLowerCase(Locale.ROOT))) return Optional.of(g);
        return Optional.empty();
    }

    /** The inner ring now: in a fight its commands come first. {@code ids} are the crews the server counted, the groups of the town's troops among them. */
    public static List<Crew> crews(boolean fighting, java.util.Collection<String> ids) {
        List<Crew> out = new ArrayList<>();
        if (fighting) out.add(FIGHT);
        out.addAll(CREWS);
        List<Crew> troops = ids.stream().flatMap(id -> troops(id).stream()).sorted().map(OrderWheel::troops).toList();
        out.addAll(fighting ? 2 : 1, troops); // beside all the guards
        return out;
    }

    /** The same, and while you have old bones the pack can be sent to them. */
    public static List<Crew> crews(boolean fighting, java.util.Collection<String> ids, boolean bones) {
        List<Crew> out = crews(fighting, ids);
        if (bones) out.replaceAll(c -> {
            if (!c.id().equals("pack")) return c;
            List<Entry> orders = new ArrayList<>(c.orders());
            orders.add(Entry.FETCH);
            return new Crew(c.id(), c.who(), c.jobs(), c.icon(), List.copyOf(orders));
        });
        return out;
    }

    public static Optional<Crew> crew(String id) {
        return CREWS.stream().filter(c -> c.id().equals(id)).findFirst();
    }

    /** The wedges for a stage, clockwise from the top. */
    public static List<Entry> forStage(String stage) {
        List<Entry> out = new ArrayList<>();
        if (Stage.CIVILIZATION.equals(stage)) {
            for (Entry e : Entry.values()) if (e.group == Group.GUARDS && e != Entry.CLOSE_UP && e != Entry.SPREAD_OUT) out.add(e);
            out.add(Entry.CALL_BACK);
            out.add(Entry.CALL_TEAM);
            return out;
        }
        if (Stage.TRIBE.equals(stage)) {
            for (Entry e : Entry.values()) if (e.group == Group.TRIBE || e.group == Group.CHIEF) out.add(e);
            out.add(Entry.CALL_BACK);
            out.add(Entry.CALL_TEAM);
            return out;
        }
        for (Entry e : Entry.values()) if (e.group == Group.PACK) out.add(e);
        out.add(Entry.CALL_TEAM);
        return out;
    }

    /** The wedges now: in a fight its commands come first, and without a whistle in hand they are the only ones. */
    public static List<Entry> now(String stage, boolean whistle, boolean fighting) {
        List<Entry> out = new ArrayList<>();
        if (fighting) for (Entry e : Entry.values()) if (e.group == Group.FIGHT) out.add(e);
        if (whistle) out.addAll(forStage(stage));
        return out;
    }

    /** The same, and with old bones of yours lying somewhere, sending for them too. */
    public static List<Entry> now(String stage, boolean whistle, boolean fighting, boolean bones) {
        List<Entry> out = now(stage, whistle, fighting);
        if (bones) out.add(Entry.FETCH);
        return out;
    }

    /** Whether a wedge belongs on a stage's wheel (the server checks what the client sent). */
    public static boolean offered(String stage, Entry e) {
        if (e == null) return false;
        return forStage(stage).contains(e) || Stage.CIVILIZATION.equals(stage) && (e.group == Group.GUARDS || CREWS.stream().anyMatch(c -> c.orders().contains(e)));
    }
}
