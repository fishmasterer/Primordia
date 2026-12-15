package dev.primordia.core.faction;

import dev.primordia.core.social.Reputation;

/**
 * Where two sides stand: one meter from {@link RelationRules#MIN} to {@link RelationRules#MAX} (the same scale as
 * the creature stage's species reputation), the declared {@link Stance}, when that stance was set, and the gift
 * count for the current day (gifts lose effect when repeated the same day).
 *
 * @param stanceSince game time the stance last changed (0 if never)
 * @param giftDay     the day {@code giftsToday} counts, as {@code dayTime / 24000}
 */
public record Relation(int meter, Stance stance, long stanceSince, long giftDay, int giftsToday) {
    public static final Relation NEUTRAL = new Relation(0, Stance.NEUTRAL, 0, 0, 0);

    public Relation {
        meter = RelationRules.clamp(meter);
        if (stance == null) stance = Stance.NEUTRAL;
        giftsToday = Math.max(0, giftsToday);
    }

    /** The five-step band (Hostile to Allied) that creature behaviour and the journal use. */
    public Reputation.Band band() { return Reputation.band(meter); }

    public Relation withMeter(int m) { return new Relation(m, stance, stanceSince, giftDay, giftsToday); }

    public Relation withStance(Stance s, long now) { return new Relation(meter, s, now, giftDay, giftsToday); }

    Relation withGift(long day, int count) { return new Relation(meter, stance, stanceSince, day, count); }

    /** Nothing worth saving: neutral, untouched meter, no gifts today. */
    public boolean isDefault() { return meter == 0 && stance == Stance.NEUTRAL && giftsToday == 0; }
}
