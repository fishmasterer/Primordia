package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.BossPhases;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One boss is tougher for each player after the first who has done it real harm ({@link BossPhases#COUNTS}), until that fight is over ({@link BossPhases#toughness}).
 * Its stagger bar goes by its max health, so it grows too. How full both are never changes.
 */
public final class BossCoop {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("primordia", "boss_players");

    private final CreatureEntity boss;
    /** By id, so someone who died and came back is still one player. */
    private final Set<UUID> strikers = new HashSet<>();
    /** The share of its health each player has taken from it. A share, so it stays true as its health grows. */
    private final Map<UUID, Double> taken = new HashMap<>();

    /** How tough an apex in its arena is for the whole of its group from the start, by what it is for one; 0 for one that goes by who strikes it. */
    private double fixed;

    BossCoop(CreatureEntity boss) { this.boss = boss; }

    void fixed(double times) {
        fixed = times;
        fit();
    }

    public void struck(Player p, float dealt) {
        if (taken.merge(p.getUUID(), (double) dealt / boss.getMaxHealth(), Double::sum) >= BossPhases.COUNTS && strikers.add(p.getUUID())) fit();
    }

    /** Nobody is fighting it. The modifier is saved with it, so this also clears one left by a save made in a fight. */
    void over() {
        strikers.clear();
        taken.clear();
        fit();
    }

    /** Whether they count for how tough it is. */
    public boolean fought(Player p) { return strikers.contains(p.getUUID()); }

    /** The share of a hit it takes: all of it, unless its health would pass the game's limit ({@code Voids.MOST_HULL}; vanilla's is 1024), where it is this much harder to hurt instead. */
    double takes() {
        var health = boss.getAttribute(Attributes.MAX_HEALTH);
        var more = health == null ? null : health.getModifier(ID);
        if (more == null) return 1;
        // A chief's health is mostly added to its body's.
        double own = health.getBaseValue() + health.getModifiers().stream().filter(m -> m.operation() == AttributeModifier.Operation.ADD_VALUE).mapToDouble(AttributeModifier::amount).sum();
        return Math.min(1, health.getValue() / (own * (1 + more.amount())));
    }

    private void fit() {
        var health = boss.getAttribute(Attributes.MAX_HEALTH);
        if (health == null) return;
        double add = fixed > 0 ? fixed - 1 : BossPhases.toughness(strikers.size());
        var old = health.getModifier(ID);
        if ((old == null ? 0 : old.amount()) == add) return;
        double before = boss.getMaxHealth();
        float share = boss.getHealth() / (float) before;
        health.removeModifier(ID);
        if (add > 0) health.addPermanentModifier(new AttributeModifier(ID, add, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        boss.setHealth(share * boss.getMaxHealth());
        boss.scaleStagger(boss.getMaxHealth() / before);
    }
}
