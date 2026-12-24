package dev.primordia.core.companion;

import java.util.Optional;
import java.util.Set;

/**
 * An ability you trigger yourself with a key while playing as your creature. Each needs a part that grants a
 * passive ability, and has a cooldown. The four built-ins are below; the live set (possibly retuned or extended
 * by a datapack) is in {@link Abilities#REGISTRY}, so look abilities up with {@link #slot} or {@link #byId}.
 */
public final class ActiveAbility {
    /** Leap forward and bite the first thing you touch in flight. Needs a biting mouth. */
    public static final ActiveAbility LUNGE = new ActiveAbility("primordia:lunge", "Lunge", Abilities.BITE, "primordia:lunge", 80, 0);
    /** Push back, weaken and slow hostile mobs around you. Needs spikes or another intimidating part. */
    public static final ActiveAbility ROAR = new ActiveAbility("primordia:roar", "Roar", Abilities.INTIMIDATE, "primordia:roar", 300, 1);
    /** A quick burst forward that also dodges hits for a moment. Needs sprinting legs. */
    public static final ActiveAbility DASH = new ActiveAbility("primordia:dash", "Dash", Abilities.SPRINT, "primordia:dash", 120, 2);
    /** Spit a venom glob that poisons and slows what it hits. Needs a spitting mouth. 4 s recharge, as in Spore. */
    public static final ActiveAbility SPIT = new ActiveAbility("primordia:spit", "Spit", Abilities.SPIT_GLAND, "primordia:spit", 80, 3);

    public final String id;
    public final String displayName;
    /** The passive ability a part must grant. */
    public final String requires;
    /** Which coded behaviour runs: one of {@link Abilities#effects()}. */
    public final String effect;
    public final int cooldownTicks;
    /** Key slot: 0 to {@link Abilities#KEYS} - 1. */
    public final int key;

    public ActiveAbility(String id, String displayName, String requires, String effect, int cooldownTicks, int key) {
        this.id = id;
        this.displayName = displayName;
        this.requires = requires;
        this.effect = effect;
        this.cooldownTicks = cooldownTicks;
        this.key = key;
    }

    /** What this ability is on one body: the Spit key carries whichever {@link Shot} the body has. */
    public ActiveAbility on(Set<String> abilities) {
        if (!effect.equals("primordia:spit")) return this;
        if (EarthThrow.live(abilities)) return new ActiveAbility(id, EarthThrow.DISPLAY_NAME, EarthThrow.ABILITY, effect, EarthThrow.RULE.every(), key);
        Shot s = Shot.of(abilities).orElse(Shot.SPIT);
        return s == Shot.SPIT ? this : new ActiveAbility(id, s.displayName, s.ability, effect, s.cooldownTicks, key);
    }

    ActiveAbility withId(String newId) {
        return new ActiveAbility(newId, displayName, requires, effect, cooldownTicks, key);
    }

    public ActiveAbility withName(String name) {
        return new ActiveAbility(id, name, requires, effect, cooldownTicks, key);
    }

    public boolean availableWith(Set<String> abilities) {
        // A Warp Gland turns Dash into Blink, and gives it to a body without sprinting legs too.
        if (effect.equals(DASH.effect) && abilities.contains(Abilities.BLINK)) return true;
        if (effect.equals("primordia:spit") && (Shot.isRanged(abilities) || EarthThrow.live(abilities))) return true;
        return abilities.contains(requires);
    }

    /** The key slot, kept under its old enum name for callers that index arrays by it. */
    public int ordinal() { return key; }

    /** Key slot → the live ability on that key. */
    public static Optional<ActiveAbility> slot(int i) {
        for (ActiveAbility a : Abilities.active()) if (a.key == i) return Optional.of(a);
        return Optional.empty();
    }

    public static Optional<ActiveAbility> byId(String id) {
        return Abilities.get(id).flatMap(AbilityDef::active);
    }

    /** The live ability on a key for a body with these passive abilities. */
    public static Optional<ActiveAbility> slot(int i, Set<String> abilities) { return slot(i).map(a -> a.on(abilities)); }

    /** The live version of a built-in (a datapack may have changed its cooldown). */
    public ActiveAbility live() { return byId(id).orElse(this); }

    /** Ticks left before it can be used again, given when it was last used (or a very old time). */
    public int cooldownLeft(long lastUsedTick, long nowTick) {
        return (int) Math.max(0, lastUsedTick + cooldownTicks - nowTick);
    }

    @Override public String toString() { return id; }
}
