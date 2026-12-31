package dev.primordia.core.text;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Which pop-ups are on the screen, and for how long. News and finds share one side of the screen, at most
 * {@link #most} at a time, and what has no room there is only counted: it can be read in the Journal. Danger and a new
 * level have a place each, one at a time. No Minecraft imports; the client draws what {@link #side}, {@link #danger} and
 * {@link #level} hold.
 */
public final class PopUps<T> {
    /** The most on the side at once, how long one takes to arrive and to leave, and how long the count of the rest stays. */
    public static final int MOST = 3;
    public static final long IN_MS = 900, OUT_MS = 700, MORE_MS = 4000;
    /** A danger has had its turn after this long, if another one waits. */
    public static final long TURN_MS = 4000;

    public static final class Item<T> {
        public final String key;
        public final Notice.Rank rank;
        public T what;
        /** How many of its kind it stands for. */
        public int count = 1;
        /** How long it has been here, how long it has been leaving (-1 while it stays), and how long it stays once it has arrived. */
        public long age, leaving = -1;
        private long until;
        /** The side has no room for it yet: its time starts when it has. */
        public boolean waits;

        private Item(String key, Notice.Rank rank, T what, long stay) {
            this.key = key;
            this.rank = rank;
            this.what = what;
            until = IN_MS + stay;
        }

        public boolean stays() { return leaving < 0; }

        private void leave() {
            waits = false;
            if (leaving < 0) leaving = 0;
        }

        private boolean gone() { return leaving >= OUT_MS; }

        private void pass(long ms) {
            if (waits) return;
            age += ms;
            if (leaving >= 0) leaving += ms;
            else if (age >= until) leave();
        }
    }

    private final List<Item<T>> side = new ArrayList<>(), dangers = new ArrayList<>(), levels = new ArrayList<>();
    private int most = MOST, more;
    private long moreLeft;

    /** How many the side has room for, which a small window lowers. */
    public void room(int fit) { most = Math.clamp(fit, 1, MOST); }

    /** Adds one, or puts it in place of the one with the same key that still shows. True if it is new on the screen or waits for its turn there. */
    public boolean add(String key, Notice.Rank rank, T what, long stay) {
        List<Item<T>> in = switch (rank) {
            case DANGER -> dangers;
            case LEVEL -> levels;
            default -> side;
        };
        for (Item<T> i : in) if (i.stays() && i.key.equals(key)) {
            i.what = what;
            i.count++;
            i.until = Math.max(i.age, IN_MS) + stay;
            return false;
        }
        if (rank == Notice.Rank.LEVEL) levels.forEach(Item::leave);
        if (in == side && side.stream().filter(Item::stays).count() >= most) {
            Item<T> gives = rank == Notice.Rank.FIND ? side.stream().filter(i -> i.stays() && i.rank == Notice.Rank.NEWS).findFirst().orElse(null) : null;
            more++;
            moreLeft = MORE_MS;
            if (gives == null) return false;
            gives.leave();
        }
        in.add(new Item<>(key, rank, what, stay));
        return true;
    }

    /** Time goes by. What is held back, because something covers it, waits as it is. */
    public void pass(long ms, boolean sideHeld, boolean dangerHeld) {
        if (!sideHeld) {
            for (List<Item<T>> l : List.of(side, levels)) {
                l.forEach(i -> i.pass(ms));
                l.removeIf(Item::gone);
            }
            if (moreLeft > 0 && (moreLeft -= ms) <= 0) more = 0;
        }
        if (!dangerHeld && !dangers.isEmpty()) {
            Item<T> now = dangers.getFirst();
            now.pass(ms);
            if (dangers.size() > 1 && now.age >= IN_MS + TURN_MS) now.leave();
            if (now.gone()) dangers.removeFirst();
        }
    }

    public Collection<Item<T>> side() { return List.copyOf(side); }

    public Item<T> danger() { return dangers.isEmpty() ? null : dangers.getFirst(); }

    public Item<T> level() { return levels.isEmpty() ? null : levels.getLast(); }

    /** How many had no room lately. */
    public int more() { return more; }

    public void clear() {
        side.clear();
        dangers.clear();
        levels.clear();
        more = 0;
    }
}
