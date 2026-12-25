package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.fight.AimRules;
import dev.primordia.core.voyage.fight.FoeState;
import dev.primordia.core.voyage.fight.ShipMind;
import dev.primordia.core.voyage.ship.PowerSystem;
import dev.primordia.neoforge.network.Net;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * A ship's weapon hitting something. A hit on another ship is marked, shown where it lands and told to the whole crew
 * ({@link VoyagePayloads.Foe}): a shield takes hits without the ship flinching, so nothing else would say that they count.
 */
public final class Strikes {
    private Strikes() {}

    private static final DustParticleOptions SHIELD = new DustParticleOptions(new Vector3f(0.45f, 0.9f, 1f), 1.6f);

    /** Hits something with a ship's weapon. Whether it was hurt. */
    static boolean hit(ServerPlayer by, ShipEntity from, LivingEntity t, ShipPart weapon, float damage) {
        ShipShot shot = new ShipShot(by.damageSources().playerAttack(by), weapon);
        if (!(t instanceof ShipEntity foe) || !(t.level() instanceof ServerLevel level)) return t.hurt(shot, damage);
        float hull = foe.getHealth(), pool = foe.shieldPool();
        int knocked = knocked(foe);
        boolean hurt = foe.hurt(shot, damage);
        boolean down = foe.isDeadOrDying() || foe.crippled();
        int event = !hurt ? VoyagePayloads.Foe.NOTHING : down ? VoyagePayloads.Foe.DOWN : knocked(foe) > knocked ? VoyagePayloads.Foe.SYSTEM
                : foe.getHealth() < hull ? pool > 0 && foe.wardUp() && foe.shieldPool() <= 0 ? VoyagePayloads.Foe.SHIELD_BROKE : VoyagePayloads.Foe.HULL
                : foe.shieldPool() < pool ? foe.shieldPool() <= 0 ? VoyagePayloads.Foe.SHIELD_BROKE : VoyagePayloads.Foe.SHIELD : VoyagePayloads.Foe.NOTHING;
        if (!down) Marks.follow(by, from, foe);
        show(level, from, foe, event);
        tell(from, foe, event);
        return hurt;
    }

    private static int knocked(ShipEntity s) {
        int n = 0;
        for (PowerSystem sys : PowerSystem.values()) n += s.knocked(sys);
        return n;
    }

    /** Light off a shield, or sparks and smoke off a hull, on the side the shot came from. */
    private static void show(ServerLevel level, ShipEntity from, ShipEntity foe, int event) {
        if (event == VoyagePayloads.Foe.NOTHING) return;
        var box = foe.getBoundingBox();
        Vec3 middle = box.getCenter(), at = box.clip(from.getBoundingBox().getCenter(), middle).orElse(middle);
        boolean shield = event == VoyagePayloads.Foe.SHIELD || event == VoyagePayloads.Foe.SHIELD_BROKE;
        far(level, shield ? SHIELD : ParticleTypes.LAVA, at, shield ? 14 : 5, shield ? 0.7 : 0.3);
        if (event == VoyagePayloads.Foe.SHIELD_BROKE) far(level, ParticleTypes.END_ROD, middle, 30, 1.3);
        else if (!shield) far(level, ParticleTypes.LARGE_SMOKE, at, 4, 0.3);
    }

    /** Particles that players see past the 32 blocks the game shows them at: ships fight from farther off. */
    static void far(ServerLevel level, ParticleOptions what, Vec3 at, int count, double spread) {
        for (ServerPlayer p : level.players())
            if (p.distanceToSqr(at) < AimRules.MARK_RANGE * AimRules.MARK_RANGE) level.sendParticles(p, what, true, at.x, at.y, at.z, count, spread, spread, spread, 0.02);
    }

    /** Tells a ship's crew how the ship they fight is doing, and what their hit just did to it. */
    static void tell(ShipEntity ship, ShipEntity foe, int event) {
        VoyagePayloads.Foe msg = about(ship, foe, event);
        for (Entity e : ship.getPassengers()) if (e instanceof ServerPlayer p) Net.send(p, msg);
    }

    public static VoyagePayloads.Foe about(ShipEntity ship, ShipEntity foe, int event) {
        FoeState state = FoeState.FIGHTING;
        boolean canDisable = false;
        if (foe instanceof Voids.CorsairEntity c) {
            canDisable = c.canDisable();
            state = FoeState.of(c.leaving(), c.adrift(), c.gaveUp(), c.struck(), c.stance() == ShipMind.Stance.RUN, c.enginesOut(), c.stance() == ShipMind.Stance.MEND);
        }
        AimRules.Aim aim = Marks.of(ship).filter(m -> m.target().equals(foe.getUUID())).map(Marks.Mark::aim).orElse(AimRules.Aim.HULL);
        return new VoyagePayloads.Foe(foe.getId(), aim.ordinal(), state.ordinal(), foe.wardUp() ? foe.shieldPool() : 0, foe.shieldMax(), canDisable, event);
    }

    /** A hit from a ship's cannon wherever it points, for tests and pictures. */
    public static void forTestsHit(ServerPlayer by, ShipEntity from, ShipEntity foe, float damage) {
        hit(by, from, foe, ShipPart.PULSE_CANNON, damage);
    }
}
