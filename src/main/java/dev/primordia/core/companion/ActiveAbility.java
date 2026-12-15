package dev.primordia.core.companion;

import java.util.Optional;
import java.util.Set;

/**
 * Abilities you trigger yourself with a key while playing as your creature. Each needs a part that grants the
 * matching passive ability, and has a cooldown.
 */
public enum ActiveAbility {
    /** Leap forward and bite whatever is in front of you. Needs a biting mouth. */
    LUNGE("Lunge", Abilities.BITE, 60),
    /** Weaken and slow hostile mobs around you. Needs spikes or another intimidating part. */
    ROAR("Roar", Abilities.INTIMIDATE, 400),
    /** A short burst of speed. Needs sprinting legs. */
    DASH("Dash", Abilities.SPRINT, 200);

    public final String displayName;
    public final String requires;
    public final int cooldownTicks;

    ActiveAbility(String displayName, String requires, int cooldownTicks) {
        this.displayName = displayName;
        this.requires = requires;
        this.cooldownTicks = cooldownTicks;
    }

    public boolean availableWith(Set<String> abilities) {
        return abilities.contains(requires);
    }

    /** Key slot 0, 1, 2 → ability. */
    public static Optional<ActiveAbility> slot(int i) {
        return i >= 0 && i < values().length ? Optional.of(values()[i]) : Optional.empty();
    }

    /** Ticks left before it can be used again, given when it was last used (or a very old time). */
    public int cooldownLeft(long lastUsedTick, long nowTick) {
        return (int) Math.max(0, lastUsedTick + cooldownTicks - nowTick);
    }
}
