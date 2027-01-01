package dev.primordia.neoforge.mobpower;

import dev.primordia.core.companion.MobPower;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.neoforge.apexmove.ApexPowers;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;

/** Blaze rods: four of them circle you and burn whoever is near, and each press throws one. Nothing is set alight. */
final class RodRing extends MobPowers.Run {
    private final MobPowers.Done done = new MobPowers.Done(tier);
    private int rods = MobPower.RODS, thrown = -MobPower.ROD_APART;

    private RodRing(ServerPlayer p) { super(p, MobPower.ROD_RING); }

    static MobPowers.Run start(ServerPlayer p) {
        if (p.isEyeInFluid(net.minecraft.tags.FluidTags.WATER)) {
            MobPowers.refuse(p, "under_water", MobPowers.name(MobPower.ROD_RING));
            return null;
        }
        RodRing ring = new RodRing(p);
        MobPowers.spend(p, MobPower.ROD_RING, MobPower.RING_TELL + MobPower.RING_LASTS + ring.rest());
        ApexPowers.cry(p, SoundEvents.BLAZE_AMBIENT, 0.9f, 0.9f);
        return ring;
    }

    @Override
    int count() { return rods; }

    @Override
    int lasts() { return MobPower.RING_TELL + MobPower.RING_LASTS; }

    @Override
    boolean tick() {
        if (p.isEyeInFluid(net.minecraft.tags.FluidTags.WATER)) {
            ApexPowers.cry(p, SoundEvents.FIRE_EXTINGUISH, 0.6f, 1);
            return false;
        }
        int up = age - MobPower.RING_TELL;
        if (up > 0 && up % MobPower.BURN_EVERY == 0) burn();
        if (up > 0 && up % 40 == 1) ApexPowers.cry(p, SoundEvents.BLAZE_BURN, 0.5f, 1);
        return up < MobPower.RING_LASTS;
    }

    private void burn() {
        List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(MobPower.BURN_REACH),
                e -> ApexPowers.foe(p, e, true) && MobPowers.apart(p.getBoundingBox(), e.getBoundingBox()) <= MobPower.BURN_REACH && p.hasLineOfSight(e));
        near.sort(Comparator.comparingDouble(e -> MobPowers.apart(p.getBoundingBox(), e.getBoundingBox())));
        for (LivingEntity e : near.subList(0, Math.min(near.size(), MobPower.BURN_FOES)))
            if (MobPowers.hit(p, e, MobPower.BURN, done)) ApexPowers.show(level, ApexFx.SPARKS, Dye.FIRE, e.position().add(0, e.getBbHeight() * 0.5, 0), 0.35);
    }

    @Override
    boolean press() {
        if (age < MobPower.RING_TELL || rods == 0 || age - thrown < MobPower.ROD_APART) return false;
        LivingEntity at = MobPowers.ahead(p, MobPower.ROD_REACH);
        Vec3 from = p.getEyePosition().add(0, -0.2, 0);
        Vec3 way = at == null ? p.getLookAngle() : at.getBoundingBox().getCenter().subtract(from).normalize();
        level.addFreshEntity(new ThrownRod(p, from, way, done));
        ApexPowers.cry(p, SoundEvents.BLAZE_SHOOT, 0.6f, 1.3f);
        MobPowers.acted(p);
        thrown = age;
        if (--rods == 0) MobPowers.finish(this);
        else MobPowers.show(p);
        return true;
    }

    /** The bare back lasts as long as the wait does. */
    @Override
    void end() { MobPowers.spend(p, power, rest()); }
}
