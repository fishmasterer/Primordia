package dev.primordia.core.companion;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToDoubleBiFunction;

/**
 * Champions: the chief of a rival tribe or city that isn't won yet. It is an ordinary chief to whoever talks, plays,
 * trades or brings gifts, and fights as a boss from the first blow it exchanges with a player's side until that fight
 * is over. It has no tough hide. Its guards fight the player's kin one to one while a few of the kin are on the champion
 * itself. Pure rules; {@code neoforge.entity.Champion} runs them.
 */
public final class ChampionRules {
    private ChampionRules() {}

    public enum Kind {
        NONE,
        /** A rival tribe's: one phase, and a rally at half health. */
        TRIBE,
        /** A city's, by its bell in a siege: two phases, and it yields at a quarter. */
        CITY,
        /** A ship's that is boarded, at its helm: one phase, a call to its crew at half health, and it yields at a quarter. */
        CAPTAIN,
        /** The same aboard the biggest ships: two phases, as a city's chief. */
        BIG_CAPTAIN;

        /** Whether it fights in two phases. */
        public boolean twoPhases() { return this == CITY || this == BIG_CAPTAIN; }
    }

    // ---- the fight --------------------------------------------------------------------------------------------

    /** Health at which a tribe's chief calls the guards who aren't fighting, and how far off they hear it. */
    public static final double RALLY_AT = 0.5, RALLY_RANGE = 16;
    /** Health at which a city's chief starts its second phase, in which it chains two moves. */
    public static final double CITY_SECOND = 0.6;
    /**
     * A city's chief has at least this much health and armour while it makes its last stand: 45 to 75 seconds until it
     * yields for a level-4 player with a diamond weapon and three companions, by {@code FightModel}, and about 35 for one with
     * everything learnt. A tribe's chief always has
     * its own floor ({@code RivalRules}).
     */
    public static final double CITY_HEALTH = 950, CITY_ARMOUR = 14;
    /** And at least this attack: one heavy hit takes 25 to 30% of the health of that same player. An apex's takes about 32%. */
    public static final double CITY_ATTACK = 14;
    /** The camp it fights in, blocks round its Totem. The city's is the square round its bell. Both reach {@link ArenaRules#PAST_RING} further. */
    public static final int CAMP_RING = 10;
    /** Once a champion has fallen or yielded, its guards run for this long (30 s) and start no fight. */
    public static final int ROUT_TICKS = 600;

    // ---- a war party -----------------------------------------------------------------------------------------

    /** At most this many of the player's kin and pack are in melee with it at once. Players are never counted. */
    public static final int KIN_PLACES = 3;
    /** The others wait this far off, blocks between the bodies... */
    public static final double WAIT_MIN = 6, WAIT_MAX = 8;
    /** ...or go for one of its guards this near. */
    public static final double HELP_RANGE = 16;
    /** A place nobody has used for this long is free again. */
    public static final int PLACE_HOLDS_TICKS = 20;
    /** This share of the kin's damage counts as their leader's threat, twice what an ordinary boss gives an owner. */
    public static final double LEADER_SHARE = 0.5;

    /**
     * Sets each guard on one of the kin that no other guard has. Pairs that still stand are kept; then each free guard,
     * in order, takes the nearest of the kin left over. Guards beyond the number of kin get nobody.
     */
    public static <G, K> Map<G, K> pair(Map<G, K> now, List<G> guards, List<K> kin, ToDoubleBiFunction<G, K> distance) {
        Map<G, K> out = new LinkedHashMap<>();
        Set<K> taken = new HashSet<>();
        for (G g : guards) {
            K k = now.get(g);
            if (k != null && kin.contains(k) && taken.add(k)) out.put(g, k);
        }
        for (G g : guards) {
            if (out.containsKey(g)) continue;
            List<K> free = new ArrayList<>(kin);
            free.removeAll(taken);
            free.stream().min(Comparator.comparingDouble(k -> distance.applyAsDouble(g, k))).ifPresent(k -> {
                taken.add(k);
                out.put(g, k);
            });
        }
        return out;
    }

    // ---- vehicles --------------------------------------------------------------------------------------------

    /** A catapult's lob this near a champion fills this share of its stagger bar. No vehicle ever takes its health. */
    public static final double LOB_RANGE = 3, LOB_STAGGER = 0.10;
    /** A ram driven into it fills this share, at most this often (6 s), and only at this speed or more, blocks a tick. */
    public static final double RAM_STAGGER = 0.25, RAM_SPEED = 0.05;
    public static final int RAM_EVERY_TICKS = 120;
}
