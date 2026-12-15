package dev.primordia.neoforge.form;

import dev.primordia.core.companion.ActiveAbility;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Server side of the ability keys. */
public final class ActiveAbilities {
    private ActiveAbilities() {}

    private static final Map<UUID, long[]> lastUsed = new HashMap<>();

    /** Returns true if the ability fired. */
    public static boolean use(ServerPlayer p, int slot) {
        var ability = ActiveAbility.slot(slot).orElse(null);
        if (ability == null || !Forms.isEvolved(p) || Forms.isDowned(p) || p.isSpectator()) return false;
        if (!ability.availableWith(Forms.abilities(p))) {
            p.displayClientMessage(Component.literal(ability.displayName + " needs a part with "
                    + ability.requires.substring(ability.requires.indexOf(':') + 1) + "."), true);
            return false;
        }
        long now = p.level().getGameTime();
        long[] used = lastUsed.computeIfAbsent(p.getUUID(), k -> new long[]{-100000, -100000, -100000});
        if (ability.cooldownLeft(used[slot], now) > 0) return false;
        used[slot] = now;
        switch (ability) {
            case LUNGE -> lunge(p);
            case ROAR -> roar(p);
            case DASH -> {
                p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 40, 2, false, true));
                p.level().playSound(null, p.blockPosition(), SoundEvents.HORSE_GALLOP, SoundSource.PLAYERS, 0.8f, 1.2f);
            }
        }
        return true;
    }

    private static void lunge(ServerPlayer p) {
        Vec3 look = p.getLookAngle();
        p.setDeltaMovement(look.x * 1.1, Math.max(0.3, look.y * 0.6), look.z * 1.1);
        p.hurtMarked = true;
        p.level().playSound(null, p.blockPosition(), SoundEvents.EVOKER_FANGS_ATTACK, SoundSource.PLAYERS, 0.8f, 1.2f);
        Vec3 eye = p.getEyePosition();
        AABB area = p.getBoundingBox().expandTowards(look.scale(3)).inflate(0.6);
        p.level().getEntitiesOfClass(LivingEntity.class, area, e -> e != p && e.isAlive() && !(e instanceof CreatureEntity c && c.isOwnedBy(p)))
                .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(eye)))
                .ifPresent(target -> target.hurt(p.damageSources().playerAttack(p), (float) (p.getAttributeValue(Attributes.ATTACK_DAMAGE) * 1.5)));
    }

    private static void roar(ServerPlayer p) {
        p.level().playSound(null, p.blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.PLAYERS, 1.0f, 1.3f);
        for (Monster m : p.level().getEntitiesOfClass(Monster.class, p.getBoundingBox().inflate(8))) {
            m.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100, 1));
            m.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 1));
        }
    }
}
