package dev.primordia.neoforge.entity;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.Event;

/**
 * Server: a troop of a battle ({@link CreatureEntity#enterBattle}) has fallen, dead or knocked out. Posted once for each, at the
 * blow, on the game's own bus: whoever runs the battle listens to keep its records.
 */
public final class BattleFallEvent extends Event {
    private final CreatureEntity troop;
    private final boolean killed;
    private final DamageSource blow;

    BattleFallEvent(CreatureEntity troop, boolean killed, DamageSource blow) {
        this.troop = troop;
        this.killed = killed;
        this.blow = blow;
    }

    public CreatureEntity troop() { return troop; }

    /** Dead, or else knocked out. */
    public boolean killed() { return killed; }

    /** What felled it; whoever struck is its {@code getEntity()}. */
    public DamageSource blow() { return blow; }

    /** Who struck the last blow. */
    public By by() {
        if (blow.getEntity() instanceof Player) return By.PLAYER;
        if (!(blow.getEntity() instanceof CreatureEntity c)) return By.OTHER;
        return c.isBattling() ? By.TROOP : c.ownCompanion() ? By.COMPANION : By.OTHER;
    }

    /** {@code COMPANION} is a player's own named creature; {@code OTHER} is a fall, fire, or a creature outside the battle. */
    public enum By { PLAYER, COMPANION, TROOP, OTHER }
}
