package dev.primordia.core.voyage.fight;

import dev.primordia.core.voyage.ship.ShipClass;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Adrift, the claim and terms (boarding design 4.4 to 4.6, brief B1 step 4). An AI ship with its Engines out and its
 * shield pool empty, and hull left, is adrift: it stops, stops firing and waits {@link #ADRIFT_SECONDS}, then mends and
 * leaves. While another ship of its party still fights beside it, it is only covered: its engines start again after
 * {@link #RESTART_SECONDS}. Hull hits still count. The team that did the most system damage to it lately holds the claim on it. Hailing
 * an adrift ship, or one that has struck its colours, gets one offer: cargo for passage. A player's ship is never
 * adrift. Pure.
 */
public final class AdriftRules {
    private AdriftRules() {}

    /** How long a ship stays adrift before it mends and leaves. Never saved. */
    public static final int ADRIFT_SECONDS = 180;
    /** The claim looks at system damage done in this many seconds... */
    public static final int CLAIM_WINDOW_SECONDS = 30;
    /** ...and the team with the most holds it this long after it last led (its last hit left the window). */
    public static final int CLAIM_HOLD_SECONDS = 60;
    /** After taking terms a ship can't be hit for this long while it leaves. */
    public static final int PASSAGE_SECONDS = 30;
    /** The share of its cargo a ship hands over for passage (with its whole strongbox). */
    public static final double CARGO_SHARE = 0.5;
    /** The strongbox from terms is split between the claiming team's players this near the ship (design 4.9). */
    public static final double SHARE_RANGE = 128;
    /** Terms are offered to players this near. */
    public static final double TERMS_RANGE = AimRules.MARK_RANGE;

    /**
     * Whether a ship is adrift: its Engines out, its shield pool empty, and hull left. Only a ship that can be disabled
     * (no player's ship, no ship a colony raid owns, no special ship) is ever adrift.
     */
    public static boolean adrift(boolean canDisable, boolean enginesOut, double shieldPool, double hull) {
        return canDisable && enginesOut && shieldPool <= 0 && hull > 0;
    }

    /** How near another ship of its party must be, still fighting, to keep a ship from going adrift. */
    public static final double ESCORT_RANGE = 64;
    /** How long the engines of a ship its escorts cover stay out before they start again. */
    public static final int RESTART_SECONDS = 10;

    /** How many of its engine pips must be out before a ship of this class stops. */
    public static int stopPips(ShipClass size) {
        return switch (size) {
            case A -> 2;
            case B -> 4;
            case C -> 6;
        };
    }

    /** Whether a ship's engines are stopped: enough pips out for its class, or every one it has. */
    public static boolean stopped(ShipClass size, int has, int knocked) {
        return knocked > 0 && knocked >= Math.min(stopPips(size), has);
    }

    /** Whether the engines of a ship its escorts cover start again, in ticks since they stopped. */
    public static boolean restarts(long stoppedTicks) {
        return stoppedTicks >= RESTART_SECONDS * 20L;
    }

    /** Whether a ship has struck its colours: its kind strikes, its hull is under {@link ShipMind#STRIKE_UNDER}, its shield is down. */
    public static boolean struck(boolean strikes, double hullShare, double shieldPool) {
        return strikes && hullShare <= ShipMind.STRIKE_UNDER && shieldPool <= 0;
    }

    /** Whether an adrift ship's time is up, in ticks since it went adrift. */
    public static boolean over(long adriftTicks) {
        return adriftTicks >= ADRIFT_SECONDS * 20L;
    }

    /** The cargo it hands over: half of each stack, rounded down, at least 1 of any it has. */
    public static int handed(int count) {
        return count <= 0 ? 0 : Math.max(1, (int) Math.floor(count * CARGO_SHARE));
    }

    /**
     * A strongbox split evenly between {@code players} (design 4.9), so whoever clicks first doesn't take it all. What
     * doesn't divide goes one each to the first in line (the taker first). Shares sum to the whole.
     */
    public static int[] split(int total, int players) {
        int n = Math.max(1, players);
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = total / n + (i < total % n ? 1 : 0);
        return out;
    }

    /**
     * Who holds the claim on one ship (4.5): system damage by team, in ticks. The team with the most in the last
     * {@link #CLAIM_WINDOW_SECONDS} holds it, and keeps holding it {@link #CLAIM_HOLD_SECONDS} after it last led, even
     * if nobody hits the ship. A team that does more takes it over at once.
     */
    public static final class Claim {
        private record Hit(String team, double amount, long tick) {}

        private final Deque<Hit> hits = new ArrayDeque<>();
        private String holder;
        private long until;

        /** A team did system damage. */
        public void hit(String team, double amount, long tick) {
            if (team == null || amount <= 0) return;
            hits.addLast(new Hit(team, amount, tick));
            holder(tick);
        }

        /** Who holds it at this tick, if anyone. */
        public Optional<String> holder(long tick) {
            while (!hits.isEmpty() && tick - hits.peekFirst().tick() > CLAIM_WINDOW_SECONDS * 20L) hits.removeFirst();
            Map<String, Double> by = new HashMap<>();
            for (Hit h : hits) by.merge(h.team(), h.amount(), Double::sum);
            String lead = null;
            for (var e : by.entrySet())
                if (lead == null || e.getValue() > by.get(lead) || e.getValue().equals(by.get(lead)) && e.getKey().equals(holder)) lead = e.getKey();
            if (lead != null) {
                holder = lead;
                // It led until its last hit left the window, and holds on a while after that.
                until = hits.peekLast().tick() + (CLAIM_WINDOW_SECONDS + CLAIM_HOLD_SECONDS) * 20L;
            } else if (holder != null && tick > until) holder = null;
            return Optional.ofNullable(holder);
        }

        /** Whether a team may take terms: nobody holds the claim, or it does. */
        public boolean mayTake(String team, long tick) {
            return holder(tick).map(h -> h.equals(team)).orElse(true);
        }
    }

    /** One ship's offer: it pays once. */
    public static final class Terms {
        private boolean taken;

        /** Takes the terms; true only the first time. */
        public boolean take() {
            if (taken) return false;
            taken = true;
            return true;
        }

        public boolean taken() {
            return taken;
        }
    }
}
