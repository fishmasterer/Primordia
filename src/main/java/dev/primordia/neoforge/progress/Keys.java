package dev.primordia.neoforge.progress;

import net.minecraft.network.chat.Component;

/**
 * Key names for server chat lines. Each is a keybind component, so the player's client prints whatever key they
 * have bound instead of a fixed letter that is wrong for anyone who rebinds (onboarding review, step 1).
 */
public final class Keys {
    private Keys() {}

    public static Component stance() { return Component.keybind("key.primordia.stance"); }
    public static Component status() { return Component.keybind("key.primordia.status"); }
    public static Component style() { return Component.keybind("key.primordia.style_ability"); }
    public static Component orders() { return Component.keybind("key.primordia.orders"); }
    public static Component sneak() { return Component.keybind("key.sneak"); }
    public static Component use() { return Component.keybind("key.use"); }
    /** Ability or display key {@code i} (0 to 3): Z, X, C and G by default. */
    public static Component ability(int i) {
        return Component.keybind(i == 3 ? "key.primordia.display4" : "key.primordia.ability" + (i + 1));
    }
}
