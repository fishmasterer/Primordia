package dev.primordia.core.weapon;

import dev.primordia.core.weapon.Piece.Family;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The enchanted books that go onto a weapon at an anvil, and what each does there (docs/weapon-parts.md). It is a short list with a low ceiling, so
 * that Minecraft's enchanting has a use on a creature's body without deciding a fight. {@link #id} is Minecraft's own.
 */
public enum Enchant {
    SHARPNESS(3, true, .02, Family.CLAW, Family.JAW, Family.TAIL),
    POWER(3, true, .02, Family.SHOOTER),
    /** Only against the kind of mob Minecraft has it for. */
    SMITE(3, true, .05, Family.CLAW, Family.JAW, Family.TAIL),
    BANE_OF_ARTHROPODS(3, true, .05, Family.CLAW, Family.JAW, Family.TAIL),
    KNOCKBACK(1, false, 0, Family.CLAW, Family.TAIL),
    FIRE_ASPECT(1, false, 0, Family.CLAW, Family.JAW, Family.TAIL),
    FLAME(1, false, 0, Family.SHOOTER);

    /** How many a weapon holds, and only one of them for damage. */
    public static final int MOST = 2;
    /** Experience levels that each level of a book costs. */
    public static final int LEVELS = 5;
    /** How long it burns what it hits, in seconds. */
    public static final int BURNS = 3;

    /** The highest level that counts. */
    public final int most;
    /** Whether it is one of those that add damage. */
    public final boolean harder;
    private final double each;
    private final Set<Family> on;

    Enchant(int most, boolean harder, double each, Family... on) {
        this.most = most;
        this.harder = harder;
        this.each = each;
        this.on = EnumSet.copyOf(Arrays.asList(on));
    }

    public String id() { return name().toLowerCase(java.util.Locale.ROOT); }

    public static Optional<Enchant> byId(String id) { return Arrays.stream(values()).filter(e -> e.id().equals(id)).findFirst(); }

    public boolean fits(Family f) { return on.contains(f); }

    /** The share of damage this level adds, against what it counts for. */
    public double damage(int level) { return each * Math.max(0, Math.min(most, level)); }

    /** What putting a book of this level on costs, in experience levels: only the levels that count. */
    public int cost(int level) { return LEVELS * Math.min(most, level); }

    /** Those a weapon of this family may have, each within its bounds and no more than fit: a damaged save may hold anything. */
    static Map<Enchant, Integer> clean(Map<Enchant, Integer> has, Family f) {
        Map<Enchant, Integer> out = new EnumMap<>(Enchant.class);
        for (Enchant e : values()) {
            int level = Math.min(e.most, has.getOrDefault(e, 0));
            if (level > 0 && e.room(out, f)) out.put(e, level);
        }
        return out.isEmpty() ? Map.of() : Collections.unmodifiableMap(out);
    }

    /** Whether a weapon with these has a place for this one as well. */
    private boolean room(Map<Enchant, Integer> has, Family f) {
        return fits(f) && (has.containsKey(this) || has.size() < MOST && !(harder && has.keySet().stream().anyMatch(e -> e.harder)));
    }

    /** Why a book does nothing for a weapon, or {@link #NONE}. */
    public enum Bar { NONE, FAMILY, HAS, DAMAGE, FULL }

    public Bar bar(Weapon w, int level) {
        if (!fits(w.family())) return Bar.FAMILY;
        if (w.enchants().getOrDefault(this, 0) >= Math.min(most, level)) return Bar.HAS;
        if (room(w.enchants(), w.family())) return Bar.NONE;
        return harder && w.enchants().keySet().stream().anyMatch(e -> e.harder) ? Bar.DAMAGE : Bar.FULL;
    }
}
