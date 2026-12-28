package dev.primordia.core.civ.war;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What came up in a player's party so far ({@link MarchEvent}). Immutable.
 *
 * @param next  the first day something may come up again
 * @param last  when each last did
 * @param asks  what waits for an answer now, since the day {@code since}
 * @param city  the city it is about, if it is about one
 */
public record MarchLog(long next, Map<MarchEvent, Long> last, Optional<MarchEvent> asks, long since, Optional<UUID> city) {
    public static final MarchLog NONE = new MarchLog(0, Map.of(), Optional.empty(), 0, Optional.empty());

    public MarchLog {
        last = Map.copyOf(last);
    }

    /** Whether this one may come up on a day. Days are a town's own, so those of another town the player was in may lie ahead: they count for nothing. */
    public boolean may(MarchEvent e, long day) {
        long was = last.getOrDefault(e, day + 1);
        return asks.isEmpty() && (day >= next || next > day + MarchEvent.REST + MarchEvent.MORE) && (was > day || day >= was + MarchEvent.AGAIN);
    }

    /** It came up; {@code more} days on top of the least there are until the next. */
    public MarchLog asked(MarchEvent e, long day, int more, Optional<UUID> of) {
        Map<MarchEvent, Long> l = new EnumMap<>(MarchEvent.class);
        l.putAll(last);
        l.put(e, day);
        return new MarchLog(day + MarchEvent.REST + more, l, Optional.of(e), day, of);
    }

    public MarchLog answered() {
        return new MarchLog(next, last, Optional.empty(), since, Optional.empty());
    }

    /** Nobody has answered, and they won't wait any longer. */
    public boolean late(long day) {
        return asks.isPresent() && (day > since + MarchEvent.WAITS || day < since);
    }
}
