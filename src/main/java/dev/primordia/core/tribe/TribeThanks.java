package dev.primordia.core.tribe;

import java.util.UUID;

/**
 * What a saved tribe does about it (playtest, Dec 2026: "it says they won't forget it, but do they ever act on it?").
 * Each time a town answers an allied tribe's call for help, that tribe remembers. Now and then, rarely, a tribe that
 * remembers sends the town an offer: a gift of goods, or one of its strongest to live in the town. The offer waits
 * at the Town Hall, where the leader or a steward takes it or sends it back with thanks. Pure rules; the world side
 * is {@code TribeOffers}.
 */
public final class TribeThanks {
    private TribeThanks() {}

    /** Days between one offer to a town and the next, from any tribe. */
    public static final int GAP_DAYS = 6;
    /** Past the gap, the chance each day that a tribe sends one. */
    public static final double CHANCE = 0.25;
    /** Offers a town can have waiting; none are sent past this. */
    public static final int MAX_PENDING = 2;
    /** An offer nobody answers goes home after this many days. */
    public static final int EXPIRE_DAYS = 5;
    /** A tribe sends a champion only after this many saves, and then this share of the time. */
    public static final int CHAMPION_SAVES = 2;
    public static final double CHAMPION_SHARE = 0.3;
    /** A champion's health and attack over an ordinary one of its kind. */
    public static final double CHAMPION_BONUS = 0.5;
    /** Saves past this add nothing more to a gift. */
    public static final int SAVES_CAP = 4;

    public enum Kind {
        MATERIALS("materials"), FOOD("food"), WEALTH("wealth"), CHAMPION("champion");

        public final String id;

        Kind(String id) {
            this.id = id;
        }

        public static Kind byId(String id) {
            for (Kind k : values()) if (k.id.equals(id)) return k;
            return MATERIALS;
        }
    }

    /** One offer waiting at a Town Hall: who sent it, what, how much, and the day it came. */
    public record Offer(UUID id, UUID from, String fromName, Kind kind, int amount, long day) {
        public boolean expired(long today) {
            return today - day >= EXPIRE_DAYS;
        }

        public long daysLeft(long today) {
            return Math.max(0, day + EXPIRE_DAYS - today);
        }

        public String title() {
            return kind == Kind.CHAMPION ? "A champion from the " + fromName : amount + " " + kind.id + " from the " + fromName;
        }

        public String detail() {
            return kind == Kind.CHAMPION
                    ? "One of their strongest offers to live in your town: half again the health and attack of its kind. It needs room for one more citizen."
                    : "A gift for the help you gave them. It goes straight into your town's stores.";
        }
    }

    /** Whether a tribe that remembers {@code saves} rescues sends an offer today. */
    public static boolean due(int saves, long lastOfferDay, long today, int pending, double roll) {
        return saves > 0 && pending < MAX_PENDING && today - lastOfferDay >= GAP_DAYS && roll < CHANCE;
    }

    /** What it sends: a champion some of the time once it has been saved twice, otherwise goods; more saves, more goods. */
    public static Kind kind(int saves, double roll) {
        if (saves >= CHAMPION_SAVES && roll < CHAMPION_SHARE) return Kind.CHAMPION;
        Kind[] goods = {Kind.MATERIALS, Kind.FOOD, Kind.WEALTH};
        return goods[Math.min(2, (int) (Math.max(0, roll - (saves >= CHAMPION_SAVES ? CHAMPION_SHARE : 0))
                / (1 - (saves >= CHAMPION_SAVES ? CHAMPION_SHARE : 0)) * 3))];
    }

    public static int amount(Kind kind, int saves) {
        int s = Math.max(1, Math.min(SAVES_CAP, saves));
        return switch (kind) {
            case MATERIALS -> 16 + 8 * s;
            case FOOD -> 12 + 6 * s;
            case WEALTH -> 2 + 2 * s;
            case CHAMPION -> 1;
        };
    }

    public static Offer offer(UUID from, String fromName, int saves, long today, double roll) {
        Kind k = kind(saves, roll);
        return new Offer(UUID.randomUUID(), from, fromName, k, amount(k, saves), today);
    }
}
