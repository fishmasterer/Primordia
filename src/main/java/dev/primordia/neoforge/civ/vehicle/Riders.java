package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.anim.BodyFit;
import dev.primordia.core.craft.CraftRules;
import dev.primordia.core.craft.Rider;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.Movement;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** What the bodies aboard are to the vehicle or ship they ride ({@link CraftRules}; docs/vehicles.md, "Built around your body"). */
public final class Riders {
    private Riders() {}

    /** The last bodies worked out, by their design: the same design is the same rider, whoever has it and on either side. */
    private static final int KEPT = 128;
    private static final Map<Genome, Rider> KNOWN = Collections.synchronizedMap(new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Genome, Rider> e) {
            return size() > KEPT;
        }
    });
    private static volatile Object parts;

    public static Rider of(Genome g) {
        Object now = PartDataLoader.INSTANCE.rawParts();
        if (now != parts) { // the parts were loaded again
            KNOWN.clear();
            parts = now;
        }
        return KNOWN.computeIfAbsent(g, x -> Rider.of(x, PartDataLoader.INSTANCE));
    }

    public static Rider of(Entity e) {
        Optional<Genome> g = e instanceof Player p ? Forms.genome(p) : e instanceof CreatureEntity c ? c.genome() : Optional.empty();
        return g.map(Riders::of).orElse(Rider.PERSON);
    }

    /** How high somebody is drawn, whatever their hitbox. */
    static double height(LivingEntity e) {
        return Math.min(Movement.drawnHeight(e), BodyFit.MAX_HEIGHT * 2);
    }

    // ---- getting out of a wreck --------------------------------------------------------------------------------

    private static final int DRIFT = 1200, BREATH = 600, UNDER = 160;

    /** Everybody aboard gets out of one that breaks up as their body can, with what the air or the water asks of any of them. */
    static void escape(ServerLevel level, VehicleEntity v) {
        boolean aloft = v.aloft(), water = !aloft && v.isInWater();
        for (Entity e : java.util.List.copyOf(v.getPassengers())) {
            if (!(e instanceof LivingEntity l)) continue;
            Set<String> can = e instanceof ServerPlayer p ? Forms.abilities(p) : e instanceof CreatureEntity c ? c.abilities() : Set.of();
            // Whoever rode one that breaks up in the air comes down softly.
            if (aloft) give(l, MobEffects.SLOW_FALLING, DRIFT);
            CraftRules.Escape how = CraftRules.escape(can, aloft, water);
            switch (how) {
                case GLIDES -> {
                    Vec3 ahead = l.getLookAngle().multiply(1, 0, 1).normalize().scale(0.9);
                    push(l, new Vec3(ahead.x, 0.5, ahead.z));
                }
                case SWIMS -> {
                    give(l, MobEffects.WATER_BREATHING, BREATH);
                    give(l, MobEffects.DOLPHINS_GRACE, UNDER);
                    push(l, new Vec3(0, 0.5, 0));
                }
                case DIGS -> {
                    give(l, MobEffects.INVISIBILITY, UNDER);
                    for (Mob m : level.getEntitiesOfClass(Mob.class, l.getBoundingBox().inflate(24), m -> m.getTarget() == l)) m.setTarget(null);
                }
                case WALKS -> { }
            }
            if (how != CraftRules.Escape.WALKS && e instanceof ServerPlayer p) Notify.bar(p, Notify.Tone.NOTE, "civ.vehicles.escape." + how.name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    private static void give(LivingEntity l, net.minecraft.core.Holder<MobEffect> what, int ticks) {
        l.addEffect(new MobEffectInstance(what, ticks, 0, false, false));
    }

    private static void push(LivingEntity l, Vec3 by) {
        l.setDeltaMovement(l.getDeltaMovement().add(by));
        l.hurtMarked = true;
    }
}
