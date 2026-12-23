package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ShipPart;
import dev.primordia.neoforge.entity.BossWeakness;
import net.minecraft.world.damagesource.DamageSource;

/**
 * A hit from a ship's belt weapon, carrying which weapon it was: a ship hit by it takes it on its shield and hull by that
 * weapon's kind ({@link dev.primordia.core.voyage.ship.Combat.Kind}). Anything else hit by it takes it as a ranged hit.
 */
public final class ShipShot extends BossWeakness.Ranged {
    public final ShipPart weapon;

    public ShipShot(DamageSource s, ShipPart weapon) {
        super(s);
        this.weapon = weapon;
    }
}
