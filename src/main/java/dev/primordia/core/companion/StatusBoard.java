package dev.primordia.core.companion;

import java.util.EnumMap;
import java.util.Map;

/**
 * Why a creature isn't doing its job, as one answer. Every system that can block a pet, tribe member or worker
 * (a builder out of materials, a trip it gave up on, a hungry tribe) sets its reason here, and the creature shows
 * only the most urgent one over its head, so the player reads one icon instead of several systems' own markers.
 *
 * <p>Pattern from colony mods' citizen interactions (MineColonies ranks them from hidden chit-chat up to blocking;
 * written fresh here). No Minecraft imports.
 */
public final class StatusBoard {
    /** How urgent a reason is. Only {@link #PENDING} and {@link #BLOCKING} show over the creature's head. */
    public enum Priority { HIDDEN, PENDING, BLOCKING }

    /** Every reason a creature can give, most urgent first within a priority. */
    public enum Reason {
        /** A builder or worker needs an item brought to its store. Detail: the item id. */
        NEEDS_ITEM(Priority.BLOCKING),
        /** It wanted to go somewhere, tried everything, and gave up for now (see {@link StuckLadder}). */
        CANT_REACH(Priority.BLOCKING),
        /** Its tribe went hungry at the last dusk meal. */
        HUNGRY(Priority.PENDING),
        /**
         * Its job has had nothing it could do for ten seconds and nothing else to help with (job system redesign,
         * "Stuck bubble"). Detail: the job's reason code ({@code dev.primordia.core.job.Reason}).
         */
        STUCK(Priority.PENDING),
        /** Its town makes it unhappy. Detail: what is missing ({@code core.civ.mood.TownMood.Source}). */
        MOOD(Priority.PENDING);

        public final Priority priority;

        Reason(Priority priority) {
            this.priority = priority;
        }

        /** The lang key the HUD and look card read: {@code primordia.status.<reason>}. */
        public String key() {
            return "primordia.status." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** One reason with its detail (empty if it has none). */
    public record Entry(Reason reason, String detail) {
        public static final Entry NONE = new Entry(null, "");

        public boolean isNone() {
            return reason == null;
        }

        /** Compact form for syncing: {@code reason} or {@code reason|detail}; empty for none. */
        public String encode() {
            if (reason == null) return "";
            return detail.isEmpty() ? reason.name() : reason.name() + "|" + detail;
        }

        public static Entry decode(String s) {
            if (s == null || s.isEmpty()) return NONE;
            int bar = s.indexOf('|');
            String name = bar < 0 ? s : s.substring(0, bar);
            try {
                return new Entry(Reason.valueOf(name), bar < 0 ? "" : s.substring(bar + 1));
            } catch (IllegalArgumentException unknown) { // from a newer version: show nothing rather than fail
                return NONE;
            }
        }
    }

    private final Map<Reason, String> active = new EnumMap<>(Reason.class);

    /** Sets {@code reason} (with an empty detail). Returns true if what shows changed. */
    public boolean set(Reason reason) {
        return set(reason, "");
    }

    /** Sets {@code reason} with {@code detail}. Returns true if what shows changed. */
    public boolean set(Reason reason, String detail) {
        Entry before = top();
        active.put(reason, detail == null ? "" : detail);
        return !before.equals(top());
    }

    /** Clears {@code reason}. Returns true if what shows changed. */
    public boolean clear(Reason reason) {
        Entry before = top();
        active.remove(reason);
        return !before.equals(top());
    }

    public boolean has(Reason reason) {
        return active.containsKey(reason);
    }

    /** The detail of {@code reason}, or empty. */
    public String detail(Reason reason) {
        return active.getOrDefault(reason, "");
    }

    /** The most urgent visible reason, or {@link Entry#NONE}. Ties go to the earlier reason in {@link Reason}. */
    public Entry top() {
        Entry best = Entry.NONE;
        for (Map.Entry<Reason, String> e : active.entrySet()) {
            if (e.getKey().priority == Priority.HIDDEN) continue;
            if (best.isNone() || e.getKey().priority.ordinal() > best.reason().priority.ordinal()) best = new Entry(e.getKey(), e.getValue());
        }
        return best;
    }
}
