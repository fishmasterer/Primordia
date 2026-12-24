package dev.primordia.core.companion;

import dev.primordia.core.stage.Stage;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The one order wheel (cohesion design, step 7): hold the Orders key with a Bone Whistle on you and point. Its wedges
 * follow your stage, so the same key orders the pack, the tribe and the town's guards.
 */
public final class OrderWheel {
    private OrderWheel() {}

    public enum Group { PACK, TEAM, TRIBE, GUARDS, FIGHT, CHIEF }

    public enum Entry {
        FOLLOW(Group.PACK), STAY(Group.PACK), HUNT(Group.PACK), CALL_BACK(Group.PACK),
        /** The old Call Horn: teammates hear where you are, you glow, and your side's pack comes running. */
        CALL_TEAM(Group.TEAM),
        WORK(Group.TRIBE), RALLY(Group.TRIBE), DEFEND(Group.TRIBE),
        /** Work, and tonight skip the fire and work until midnight, then sleep in (core.job.DayRoutine). */
        WORK_LATE(Group.TRIBE),
        MOVE(Group.GUARDS), GUARD_FOLLOW(Group.GUARDS), CHARGE(Group.GUARDS), HOLD(Group.GUARDS), POSTS(Group.GUARDS),
        /** What the pack does in this fight ({@link PackPlays.Command}): only while there is one, and without a whistle too. */
        FOCUS(Group.FIGHT), ALL_IN(Group.FIGHT), FALL_BACK(Group.FIGHT),
        /** The chief's two powers ({@link dev.primordia.core.tribe.ChiefPower}), once a day each. */
        DIET_POWER(Group.CHIEF), PATH_POWER(Group.CHIEF);

        public final Group group;

        Entry(Group group) { this.group = group; }

        /** The lang key of the wedge's label, under {@code primordia.ui.}. */
        public String key() { return "wheel." + name().toLowerCase(Locale.ROOT); }

        public static Entry byIndex(int i) {
            Entry[] all = values();
            return i >= 0 && i < all.length ? all[i] : null;
        }
    }

    /** The wedges for a stage, clockwise from the top. */
    public static List<Entry> forStage(String stage) {
        List<Entry> out = new ArrayList<>();
        if (Stage.CIVILIZATION.equals(stage)) {
            for (Entry e : Entry.values()) if (e.group == Group.GUARDS) out.add(e);
            out.add(Entry.CALL_BACK);
            out.add(Entry.CALL_TEAM);
            return out;
        }
        for (Entry e : Entry.values()) if (e.group == Group.PACK) out.add(e);
        out.add(Entry.CALL_TEAM);
        if (Stage.TRIBE.equals(stage)) for (Entry e : Entry.values()) if (e.group == Group.TRIBE || e.group == Group.CHIEF) out.add(e);
        return out;
    }

    /** The wedges now: in a fight its commands come first, and without a whistle in hand they are the only ones. */
    public static List<Entry> now(String stage, boolean whistle, boolean fighting) {
        List<Entry> out = new ArrayList<>();
        if (fighting) for (Entry e : Entry.values()) if (e.group == Group.FIGHT) out.add(e);
        if (whistle) out.addAll(forStage(stage));
        return out;
    }

    /** Whether a wedge belongs on a stage's wheel (the server checks what the client sent). */
    public static boolean offered(String stage, Entry e) {
        return e != null && forStage(stage).contains(e);
    }
}
