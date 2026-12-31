package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.fight.AimRules;
import dev.primordia.core.voyage.fight.FoeState;
import dev.primordia.core.voyage.fight.ShipMind;
import dev.primordia.core.voyage.ship.PowerSystem;
import dev.primordia.neoforge.network.Net;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * A ship's weapon hitting something. A hit on another ship is marked and told to the whole crew
 * ({@link VoyagePayloads.Foe}): a shield takes hits without the ship flinching, so nothing else would say that they count.
 */
public final class Strikes {
    private Strikes() {}

    /** Hits something with a ship's weapon. Whether it was hurt. */
    static boolean hit(ServerPlayer by, ShipEntity from, LivingEntity t, ShipPart weapon, float damage) {
        return hit(by, from, t, weapon, damage, false);
    }

    static boolean hit(ServerPlayer by, ShipEntity from, LivingEntity t, ShipPart weapon, float damage, boolean turret) {
        ShipShot shot = new ShipShot(by.damageSources().playerAttack(by), weapon, turret);
        if (!(t instanceof ShipEntity foe) || !(t.level() instanceof ServerLevel level)) return t.hurt(shot, damage);
        float hull = foe.getHealth(), pool = foe.shieldPool();
        int knocked = knocked(foe);
        boolean hurt = foe.hurt(shot, damage);
        boolean down = foe.isDeadOrDying() || foe.crippled();
        int event = !hurt ? VoyagePayloads.Foe.NOTHING : down ? VoyagePayloads.Foe.DOWN : knocked(foe) > knocked ? VoyagePayloads.Foe.SYSTEM
                : foe.getHealth() < hull ? pool > 0 && foe.wardUp() && foe.shieldPool() <= 0 ? VoyagePayloads.Foe.SHIELD_BROKE : VoyagePayloads.Foe.HULL
                : foe.shieldPool() < pool ? foe.shieldPool() <= 0 ? VoyagePayloads.Foe.SHIELD_BROKE : VoyagePayloads.Foe.SHIELD : VoyagePayloads.Foe.NOTHING;
        if (!down) Marks.follow(by, from, foe);
        if (!down && !turret && foe instanceof Voids.CorsairEntity c) FightLessons.hit(by, from, c, weapon, event == VoyagePayloads.Foe.SHIELD_BROKE);
        tell(from, foe, event, by);
        return hurt;
    }

    private static int knocked(ShipEntity s) {
        int n = 0;
        for (PowerSystem sys : PowerSystem.values()) n += s.knocked(sys);
        return n;
    }

    /** Particles that players see past the 32 blocks the game shows them at: ships fight from farther off. */
    static void far(ServerLevel level, ParticleOptions what, Vec3 at, int count, double spread) {
        for (ServerPlayer p : level.players())
            if (p.distanceToSqr(at) < AimRules.MARK_RANGE * AimRules.MARK_RANGE) level.sendParticles(p, what, true, at.x, at.y, at.z, count, spread, spread, spread, 0.02);
    }

    /**
     * Tells a ship's crew how the ship they fight is doing, and what their hit just did to it. A gunner with a mark of their own hears of
     * that ship and everyone else of the pilot's; whoever fired ({@code by}) always hears of their hit.
     */
    static void tell(ShipEntity ship, ShipEntity foe, int event, @javax.annotation.Nullable ServerPlayer by) {
        for (Entity e : ship.getPassengers()) {
            if (!(e instanceof ServerPlayer p)) continue;
            var mark = Marks.seen(p, ship);
            if (p == by || mark.map(m -> m.target().equals(foe.getUUID())).orElse(true)) Net.send(p, about(ship, foe, event, mark));
        }
    }

    public static VoyagePayloads.Foe about(ShipEntity ship, ShipEntity foe, int event) {
        return about(ship, foe, event, Marks.of(ship));
    }

    private static VoyagePayloads.Foe about(ShipEntity ship, ShipEntity foe, int event, java.util.Optional<Marks.Mark> mark) {
        FoeState state = FoeState.FIGHTING;
        boolean canDisable = false;
        float strain = 0;
        if (foe instanceof Voids.CorsairEntity c) {
            canDisable = c.canDisable();
            state = FoeState.of(c.leaving(), c.adrift(), c.gaveUp(), c.struck(), c.stance() == ShipMind.Stance.RUN, c.enginesOut(), c.covered(), c.stance() == ShipMind.Stance.MEND);
            strain = c.strain();
        }
        AimRules.Aim aim = mark.filter(m -> m.target().equals(foe.getUUID())).map(Marks.Mark::aim).orElse(AimRules.Aim.HULL);
        return new VoyagePayloads.Foe(foe.getId(), aim.ordinal(), state.ordinal(), foe.wardUp() ? foe.shieldPool() : 0, foe.shieldMax(), canDisable, strain, event);
    }

    /** A hit from a ship's cannon wherever it points, for tests and pictures. */
    public static void forTestsHit(ServerPlayer by, ShipEntity from, ShipEntity foe, float damage) {
        hit(by, from, foe, ShipPart.PULSE_CANNON, damage);
    }
}
