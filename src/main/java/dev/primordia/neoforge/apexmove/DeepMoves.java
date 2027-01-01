package dev.primordia.neoforge.apexmove;

import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.tribe.TribeGoals;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The moves of the caves', the reef's and the Nether's apexes ({@link ApexPowers}): Click and Snuff, Bubble and Wave, Grasp and Bone Hands. */
final class DeepMoves {
    private DeepMoves() {}

    static boolean use(ServerPlayer p, ApexMove m) {
        switch (m) {
            case CLICK -> { // their own game shows what the sound finds (client ClickSight)
                ApexPowers.begin(new Lasting(p, m, ApexMove.CLICK_LASTS), 24);
                ApexPowers.cry(p, PrimordiaSounds.APEX_BELLOW_CRY.get(), 1.2f, 1.6f);
                ApexPowers.show(p.serverLevel(), ApexFx.WAVE, Dye.SOUL, p.position(), 1, 12, 10, 0, 0, 0.3);
            }
            case SNUFF -> {
                ApexPowers.begin(new Snuff(p), 30);
                ApexPowers.cry(p, PrimordiaSounds.APEX_BELLOW_DARK.get(), 1.4f, 1);
            }
            case BUBBLE -> {
                ApexPowers.begin(new Bubble(p), 30);
                ApexPowers.cry(p, PrimordiaSounds.APEX_ELDER_BUBBLES.get(), 1.3f, 1);
            }
            case WAVE -> {
                ApexPowers.begin(new Wave(p), 24);
                ApexPowers.cry(p, PrimordiaSounds.APEX_ELDER_SURGE.get(), 1.4f, 1);
            }
            case GRASP -> {
                ApexPowers.begin(new Grasp(p), 24);
                ApexPowers.cry(p, PrimordiaSounds.APEX_RIBWALKER_GRASP.get(), 1.2f, 1.2f);
            }
            case BONE_HANDS -> {
                LivingEntity e = FightingMoves.aimed(p, ApexMove.HANDS_FAR);
                if (e == null) return ApexPowers.refuse(p, "no_foe", (int) ApexMove.HANDS_FAR);
                ApexPowers.begin(new Hands(p, e), 24);
                ApexPowers.cry(p, PrimordiaSounds.APEX_RIBWALKER_GRASP.get(), 1.4f, 1);
            }
            default -> { return false; }
        }
        return true;
    }

    private static class Lasting extends ApexPowers.Run {
        private final int lasts;

        Lasting(ServerPlayer p, ApexMove m, int lasts) {
            super(p, m);
            this.lasts = lasts;
        }

        @Override
        boolean tick(ServerLevel level) { return age < lasts; }
    }

    // ---- Nightbellow: Snuff (Click is all in the player's own game) ----------------------------------------------------------------

    /** Dark round them that only they are safe in: whoever hunted them loses them, until they strike. */
    static final class Snuff extends Lasting {
        boolean struck;

        Snuff(ServerPlayer p) { super(p, ApexMove.SNUFF, ApexMove.SNUFF_LASTS); }

        /** Whether this one can't find them now. */
        boolean blinds(LivingEntity e) { return !struck && !ApexPowers.rooted(e) && !e.getType().is(net.neoforged.neoforge.common.Tags.EntityTypes.BOSSES); }

        @Override
        boolean tick(ServerLevel level) {
            if (age % 10 == 1) {
                level.sendParticles(ParticleTypes.SQUID_INK, p.getX(), p.getY(0.5), p.getZ(), 24, 1.6, 0.8, 1.6, 0.02);
                double r = ApexMove.SNUFF_ROUND;
                for (Mob e : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(r), e -> e.getTarget() == p && blinds(e))) {
                    e.setTarget(null);
                    e.getNavigation().stop();
                }
            }
            if (age == 1) ApexPowers.show(level, ApexFx.CLOUD, Dye.ASH, p.position(), 5, 60);
            return !struck && super.tick(level);
        }
    }

    // ---- Tidecrown Elder: Bubble and Wave ----------------------------------------------------------------------------------------------

    /** Breath for them, their team and whoever travels with them; on land it also lifts them and theirs. */
    private static final class Bubble extends ApexPowers.Run {
        private final List<LivingEntity> up = new ArrayList<>();

        Bubble(ServerPlayer p) { super(p, ApexMove.BUBBLE); }

        @Override
        boolean tick(ServerLevel level) {
            if (age == 1) {
                List<LivingEntity> all = new ArrayList<>(List.of(p));
                all.addAll(level.getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(ApexMove.BUBBLE_ROUND),
                        c -> c.isAlive() && !c.isPassenger() && (c.isOwnedBy(p) && c.travelsWithOwner() || Ownership.allied(c, p) && TribeGoals.follows(c))));
                for (LivingEntity e : all) if (!e.isInWater()) up.add(e);
                for (ServerPlayer o : level.players()) if (o != p && !o.isSpectator() && o.distanceTo(p) <= ApexMove.BUBBLE_ROUND && Teams.allied(p.server, p.getUUID(), o.getUUID())) all.add(o); // breath only: nobody lifts another player
                for (LivingEntity e : all) {
                    e.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, ApexMove.BUBBLE_BREATH, 0, false, false, true));
                    ApexPowers.show(level, ApexFx.POP, Dye.WATER, e.position(), 0);
                }
                for (LivingEntity e : up) e.addEffect(new MobEffectInstance(MobEffects.LEVITATION, ApexMove.BUBBLE_RISES, 3, false, false, true));
            }
            if (up.isEmpty()) return false;
            if (age % 3 == 0) for (LivingEntity e : up) level.sendParticles(ParticleTypes.BUBBLE_POP, e.getX(), e.getY(0.5), e.getZ(), 6, e.getBbWidth() * 0.6, e.getBbHeight() * 0.4, e.getBbWidth() * 0.6, 0.01);
            return age < ApexMove.BUBBLE_RISES;
        }

        @Override
        void end() { for (LivingEntity e : up) if (e.isAlive()) e.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, ApexMove.BUBBLE_SINKS, 0, false, false, true)); }
    }

    private static final class Wave extends ApexPowers.Run {
        Wave(ServerPlayer p) { super(p, ApexMove.WAVE); }

        @Override
        boolean tick(ServerLevel level) {
            if (age < 5) return true;
            double half = p.getBbWidth() / 2, r = ApexMove.WAVE_ROUND + half;
            ApexPowers.show(level, ApexFx.WAVE, Dye.WATER, p.position(), half + 0.5, r, 8, 0, 0, 1.4);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(r, 2, r), e -> ApexPowers.foe(p, e, true))) {
                Vec3 way = e.position().subtract(p.position()).multiply(1, 0, 1);
                if (way.length() - e.getBbWidth() / 2 > r || !p.hasLineOfSight(e) || !FightingMoves.strikes(p, e, ApexMove.WAVE_DAMAGE, ApexMove.WAVE_TIMES)) continue;
                way = way.lengthSqr() < 1e-4 ? Vec3.directionFromRotation(0, p.getYRot()) : way.normalize();
                ApexPowers.carry(e, way.scale(ApexMove.WAVE_BACK), 10);
                ApexPowers.down(e, ApexMove.WAVE_DOWN);
            }
            return false;
        }
    }

    // ---- Ashen Ribwalker: Grasp and Bone Hands --------------------------------------------------------------------------------------------

    private static final class Grasp extends Lasting {
        private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "grasp");

        Grasp(ServerPlayer p) {
            super(p, ApexMove.GRASP, ApexMove.GRASP_LASTS);
            var reach = p.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
            if (reach != null) reach.addOrUpdateTransientModifier(new AttributeModifier(ID, ApexMove.GRASP_REACH, AttributeModifier.Operation.ADD_VALUE));
        }

        @Override
        void end() {
            var reach = p.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
            if (reach != null) reach.removeModifier(ID);
        }
    }

    private static final class Hands extends ApexPowers.Run {
        private final LivingEntity first;

        Hands(ServerPlayer p, LivingEntity first) {
            super(p, ApexMove.BONE_HANDS);
            this.first = first;
        }

        @Override
        boolean tick(ServerLevel level) {
            if (age < 6) return true;
            Vec3 at = first.position();
            List<LivingEntity> held = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(ApexMove.HANDS_ROUND),
                    e -> e == first ? ApexPowers.foe(p, e, false) : ApexPowers.foe(p, e, true) && e.distanceToSqr(at) <= ApexMove.HANDS_ROUND * ApexMove.HANDS_ROUND));
            held.sort(Comparator.comparingDouble(e -> e.distanceToSqr(at)));
            for (LivingEntity e : held.subList(0, Math.min(held.size(), ApexMove.HANDS_MOST))) {
                ApexPowers.show(level, ApexFx.HAND, Dye.SOUL, e.position(), Math.max(0.8, e.getBbWidth() * 0.8));
                if (FightingMoves.strikes(p, e, ApexMove.HANDS_DAMAGE, ApexMove.HANDS_TIMES)) ApexPowers.down(e, ApexMove.HANDS_HOLD);
            }
            return false;
        }
    }
}
