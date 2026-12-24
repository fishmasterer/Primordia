package dev.primordia.core.nest;

import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Chores at the vanilla blocks the player placed (Palworld audit, ideas 1, 2 and 9): what a body's parts let it tend,
 * how much of it, and how fast a Builder works a Crafter. The world side is {@code nest/Chores} for a Nest's residents
 * and {@code tribe/CampChores} for kin.
 *
 * <p>Balance (the audit's notes): a tended furnace cooks at vanilla speed, so tending saves fuel and nothing else;
 * wet farmland grows at vanilla speed, so bone meal keeps its use; nothing here gives DNA. Kin never tend by their
 * parts: every member wears the chief's body, so one heat part would light the whole camp for free. They burn real
 * fuel from the stores.
 */
public final class Tending {
    private Tending() {}

    /** A chore a part can give, from the {@code "chores"} list in its part file. */
    public enum Chore {
        /** A heat or spark part: keeps furnaces, smokers and campfires lit while they hold something to cook. */
        KINDLE,
        /** A water or spit part: keeps farmland wet with no water near it. */
        WATER;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** The chore named in a part file, or null for a name nothing knows. */
        public static Chore parse(String id) {
            for (Chore c : values()) if (c.id().equals(id)) return c;
            return null;
        }
    }

    /** The chores a body can do: every one named by any of its parts' {@code "chores"} lists. */
    public static Set<Chore> chores(Collection<? extends Collection<String>> partChores) {
        Set<Chore> out = EnumSet.noneOf(Chore.class);
        for (Collection<String> list : partChores)
            for (String id : list) {
                Chore c = Chore.parse(id);
                if (c != null) out.add(c);
            }
        return out;
    }

    /** The most blocks of work pips a body can have: three, and a fourth for long service. */
    public static final int MAX_PIPS = 4;

    /** Blocks one tender keeps at once: one for each work pip in its role, the fourth for long service included. */
    public static int keeps(int pips) {
        return Math.max(1, Math.min(MAX_PIPS, pips));
    }

    /**
     * For {@link Chore#WATER}, a "block" is one patch of farmland this many blocks out from its middle in each
     * direction (3 by 3), a ninth of what one block of water keeps wet (9 by 9). A bucket of water stays the better tool.
     */
    public static final int PATCH_REACH = 1;

    /** Farmland moisture a tender leaves; vanilla's wettest. */
    public static final int WET = 7;
    /** A patch is visited again once any of its farmland has dried to this. */
    public static final int DRY_AT = 3;

    /** Items' worth of heat one visit to a furnace gives: what a piece of coal would. The tender comes back for more. */
    public static final int HEAT_ITEMS = 8;

    /** Ticks of heat one visit gives a furnace whose one item takes {@code cookTicks}. */
    public static int heatTicks(int cookTicks) {
        return Math.max(1, cookTicks) * HEAT_ITEMS;
    }

    /** A furnace is visited again once less than this many ticks of heat are left in it. */
    public static final int RELIGHT_BELOW = 20;

    /** Ticks between two crafts at a Crafter, by the Builder's pips: 8 seconds at one, 6 at two, 4 at three or more. */
    public static int craftTicks(int pips) {
        if (pips <= 1) return 160;
        if (pips == 2) return 120;
        return 80;
    }

    /** A Crafter slot holds at least this many of its pattern item before a craft, so the pattern is never used up. */
    public static final int PATTERN_KEEP = 2;

    /** What kin load into a furnace in one trip: a stack's worth of a coal, at most. */
    public static final int KIN_LOAD = 8;

    /** Fuel items for {@code items} to cook, each taking {@code cookTicks}, from a fuel that burns {@code burnTicks}. */
    public static int fuelFor(int items, int cookTicks, int burnTicks) {
        if (items <= 0 || burnTicks <= 0) return 0;
        long need = (long) items * Math.max(1, cookTicks);
        return (int) ((need + burnTicks - 1) / burnTicks);
    }

    /** What a resident or member is doing at a chore, by task id (lang {@code job.task.<id>}). */
    public static final String TASK_KINDLE = "kindle", TASK_WATER = "water", TASK_CRAFT = "craft", TASK_SMELT = "smelt";

    /** The tasks above, for lang checks. */
    public static final List<String> TASKS = List.of(TASK_KINDLE, TASK_WATER, TASK_CRAFT, TASK_SMELT);
}
