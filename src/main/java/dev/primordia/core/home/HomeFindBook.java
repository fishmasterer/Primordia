package dev.primordia.core.home;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What is kept of the finds on the home world (world data {@code primordia_home_finds}): for each find, each player's
 * and each tribe's bits ({@link HomeFinds}), the day its giant fell and the day its nest went quiet; and where each
 * old camp was put, since those come from land already made and can't be worked out again. Where a grid find is and
 * what kind it is are worked out from the seed and never kept. Immutable.
 *
 * @param finds by key: a grid find's cell ({@link HomeFinds.Spot#key}), or an old camp's {@link OldCamp#key}
 */
public record HomeFindBook(Map<String, Find> finds, List<OldCamp> camps) {
    public static final HomeFindBook EMPTY = new HomeFindBook(Map.of(), List.of());

    public HomeFindBook {
        finds = Map.copyOf(finds);
        camps = List.copyOf(camps);
    }

    /**
     * One find's record.
     *
     * @param fell  the day its giant was felled, or -1
     * @param quiet the day its nest went quiet (a straggler fell), or -1: it is quiet until the next dawn
     */
    public record Find(Map<UUID, Integer> players, Map<UUID, Integer> tribes, long fell, long quiet) {
        public static final Find EMPTY = new Find(Map.of(), Map.of(), -1, -1);

        public Find {
            players = Map.copyOf(players);
            tribes = Map.copyOf(tribes);
        }

        public int player(UUID p) {
            return players.getOrDefault(p, 0);
        }

        public int tribe(UUID t) {
            return tribes.getOrDefault(t, 0);
        }

        public Find withPlayer(UUID p, int bits) {
            Map<UUID, Integer> m = new HashMap<>(players);
            if (bits == 0) m.remove(p);
            else m.put(p, bits);
            return new Find(m, tribes, fell, quiet);
        }

        public Find withTribe(UUID t, int bits) {
            Map<UUID, Integer> m = new HashMap<>(tribes);
            if (bits == 0) m.remove(t);
            else m.put(t, bits);
            return new Find(players, m, fell, quiet);
        }

        public Find felled(long day) {
            return new Find(players, tribes, day, quiet);
        }

        public Find quieted(long day) {
            return new Find(players, tribes, fell, day);
        }

        public boolean blank() {
            return players.isEmpty() && tribes.isEmpty() && fell < 0 && quiet < 0;
        }
    }

    /**
     * An old camp, put near a tribe's Totem when it was founded.
     *
     * @param dim  the level it is in
     * @param y    the first block above the ground at its middle
     * @param turn 0 to 3, a quarter turn each
     */
    public record OldCamp(String key, String dim, int x, int y, int z, HomeFinds.Camp kind, int turn) {
        public static final String PREFIX = "camp:";
        /** The y of a camp chosen but not yet built: its land is not loaded, or no spot round its ring fits yet. */
        public static final int UNPLACED = Integer.MIN_VALUE;

        public boolean placed() {
            return y != UNPLACED;
        }

        public OldCamp at(int nx, int ny, int nz) {
            return new OldCamp(key, dim, nx, ny, nz, kind, turn);
        }
    }

    public Find find(String key) {
        return finds.getOrDefault(key, Find.EMPTY);
    }

    public int player(String key, UUID p) {
        return find(key).player(p);
    }

    public HomeFindBook with(String key, Find f) {
        Map<String, Find> m = new HashMap<>(finds);
        if (f.blank()) m.remove(key);
        else m.put(key, f);
        return new HomeFindBook(m, camps);
    }

    /** Adds bits to a player's record at a find. */
    public HomeFindBook mark(String key, UUID p, int bits) {
        Find f = find(key);
        return with(key, f.withPlayer(p, f.player(p) | bits));
    }

    public HomeFindBook markTribe(String key, UUID t, int bits) {
        Find f = find(key);
        return with(key, f.withTribe(t, f.tribe(t) | bits));
    }

    public HomeFindBook withCamp(OldCamp c) {
        List<OldCamp> l = new ArrayList<>(camps);
        l.add(c);
        return new HomeFindBook(finds, l);
    }

    /** The book with a camp put back changed (moved, or built). */
    public HomeFindBook replacing(OldCamp c) {
        List<OldCamp> l = new ArrayList<>(camps);
        l.replaceAll(o -> o.key().equals(c.key()) ? c : o);
        return new HomeFindBook(finds, l);
    }

    public Optional<OldCamp> camp(String key) {
        return camps.stream().filter(c -> c.key().equals(key)).findFirst();
    }

    /** The key the next old camp is kept under. */
    public String nextCampKey() {
        return OldCamp.PREFIX + camps.size();
    }
}
