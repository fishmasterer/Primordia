package dev.primordia.neoforge.entity;

import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.companion.CompanionRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;

import java.util.Set;

/**
 * Reactions a body's parts have when it is hit (0.12.0, "one hook per part"): quills prick whoever lands a melee
 * hit, and a tail club swipes an attacker standing behind. Shared by wild creatures, companions and evolved players.
 */
public final class PartHooks {
    private PartHooks() {}

    static final String SWIPE_AT = "primordia:tail_swipe_at";

    /** Call after {@code victim} took a hit from {@code source}. */
    public static void onHurt(LivingEntity victim, Set<String> abilities, DamageSource source) {
        if (victim.level().isClientSide || !victim.isAlive()) return;
        // Melee only: the attacker struck directly, not with an arrow or spell, and it isn't a reflected hit.
        if (!(source.getEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != attacker || attacker == victim) return;
        if (source.is(DamageTypes.THORNS) || source.is(DamageTypeTags.IS_EXPLOSION)) return;
        ServerLevel level = (ServerLevel) victim.level();
        if (abilities.contains(Abilities.THORNS)) {
            attacker.hurt(victim.damageSources().thorns(victim), CompanionRules.THORNS_DAMAGE);
            level.sendParticles(Motes.HIT.type(), attacker.getX(), attacker.getY(0.5), attacker.getZ(), 6, 0.2, 0.2, 0.2, 0.1);
        }
        // A wild creature's tail weapon is a told move now (the tail slam: lift, then slam), never an instant swipe.
        boolean wild = victim instanceof CreatureEntity ce && !ce.isTame();
        if (!wild && abilities.contains(Abilities.TAIL_SWIPE)
                && CompanionRules.isBehind(victim.getYRot(), attacker.getX() - victim.getX(), attacker.getZ() - victim.getZ())) {
            long now = level.getGameTime();
            long last = victim.getPersistentData().getLong(SWIPE_AT);
            if (now - last >= CompanionRules.TAIL_SWIPE_COOLDOWN_TICKS || last == 0) {
                victim.getPersistentData().putLong(SWIPE_AT, now);
                attacker.hurt(victim instanceof CreatureEntity c ? Stuns.flick(c) : victim.damageSources().mobAttack(victim), CompanionRules.TAIL_SWIPE_DAMAGE);
                attacker.knockback(CompanionRules.TAIL_SWIPE_KNOCKBACK, victim.getX() - attacker.getX(), victim.getZ() - attacker.getZ());
                attacker.hurtMarked = true;
                level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), PrimordiaSounds.SWING.get(), SoundSource.HOSTILE, 0.9f, 0.9f);
                level.sendParticles(Motes.CLAW.type(), attacker.getX(), attacker.getY(0.5), attacker.getZ(), 1, 0, 0, 0, 0);
            }
        }
    }
}
