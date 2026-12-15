package dev.primordia.core.companion;

import java.util.Optional;

/**
 * One ability in the {@link Abilities#REGISTRY}. Passive abilities are granted by parts (a part file's
 * "abilities" list); an active one is also bound to a key and fires an {@link ActiveAbility#effect() effect}.
 *
 * <p>Datapacks add or retune abilities in {@code data/<namespace>/abilities/*.json}:
 * <pre>{"name": "Pounce", "description": "...",
 *  "active": {"requires": "primordia:bite", "effect": "primordia:lunge", "cooldown": 60, "key": 0}}</pre>
 * Behaviour stays in code: a new ability either reuses a built-in effect or is a passive tag that rules can
 * check by id.
 */
public record AbilityDef(String id, String name, String description, Optional<ActiveAbility> active) {
    public AbilityDef {
        if (active.isPresent() && !active.get().id.equals(id)) active = Optional.of(active.get().withId(id));
    }

    public static AbilityDef passive(String id, String name, String description) {
        return new AbilityDef(id, name, description, Optional.empty());
    }

    public boolean isActive() { return active.isPresent(); }
}
