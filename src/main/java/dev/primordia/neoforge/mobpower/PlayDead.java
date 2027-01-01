package dev.primordia.neoforge.mobpower;

import dev.primordia.core.companion.MobPower;
import dev.primordia.neoforge.apexmove.ApexPowers;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/** Axolotl gills: you drop, whoever hunted you loses interest, and you heal while you lie there. A blow ends it, and nothing great is fooled. */
final class PlayDead extends MobPowers.Run {
    private boolean spoilt, hurt;

    private final Vec3 lay;

    private PlayDead(ServerPlayer p) {
        super(p, MobPower.PLAY_DEAD);
        lay = p.position();
    }

    static MobPowers.Run start(ServerPlayer p) {
        String why = p.isPassenger() ? "riding" : p.isOnFire() || p.isInLava() ? "on_fire" : !p.onGround() && !p.isInWater() ? "in_the_air" : null;
        if (why != null) {
            MobPowers.refuse(p, why);
            return null;
        }
        MobPowers.slow(p, 0, 0);
        p.setSprinting(false);
        ApexPowers.cry(p, SoundEvents.AXOLOTL_HURT, 0.9f, 0.9f);
        return new PlayDead(p);
    }

    @Override
    boolean takesAll() { return true; }

    @Override
    boolean afoot() { return true; }

    @Override
    int rests() { return spoilt ? MobPower.DEAD_SPOILT : power.rests; }

    @Override
    int lasts() { return MobPower.DEAD_TELL + MobPower.DEAD_LASTS; }

    private int down() { return age - MobPower.DEAD_TELL; }

    /** Whether nobody may pick them as a target now. */
    boolean fools() { return down() >= 0 && !hurt; }

    @Override
    boolean tick() {
        int d = down();
        if (p.position().subtract(lay).horizontalDistance() > MobPower.DEAD_DRIFT) return false; // whoever gets about isn't dead
        if (d < 0) return true;
        if (d == 0) for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(MobPower.DEAD_ROUND),
                m -> m.getTarget() == p && !ApexPowers.great(m) && MobPowers.apart(p.getBoundingBox(), m.getBoundingBox()) <= MobPower.DEAD_ROUND)) MobPowers.turn(m, null);
        if (MobPower.heals(d)) {
            p.heal(1);
            level.sendParticles(ParticleTypes.HEART, p.getX(), p.getY(0.6), p.getZ(), 1, 0.3, 0.2, 0.3, 0);
        }
        return d < MobPower.DEAD_LASTS;
    }

    @Override
    boolean press() {
        if (down() < MobPower.DEAD_LEAST) return false;
        MobPowers.finish(this);
        return true;
    }

    /** Anything that hurts them ends it. */
    void hurt() {
        hurt = true;
        spoilt = down() < 0;
        MobPowers.finish(this);
    }

    @Override
    void end() {
        MobPowers.slow(p, 1, 1);
        if (!hurt && p.isAlive()) MobPowers.grace(p);
        ApexPowers.cry(p, hurt ? SoundEvents.AXOLOTL_HURT : SoundEvents.AXOLOTL_IDLE_AIR, 0.8f, 1.1f);
    }
}
