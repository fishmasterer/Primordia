package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.BondPerks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

import java.util.Comparator;
import java.util.Optional;

/**
 * Server side of what each bond tier unlocks in a fight ({@link BondPerks}): follow up, cover, and standing over a
 * downed owner. The Devoted recharge lives in {@link AllyMoves}.
 */
public final class BondFights {
    private BondFights() {}

    /** You hit an open target: each Familiar (or closer) pack creature near it adds one hit of its own. */
    public static void followUp(ServerPlayer p, LivingEntity victim) {
        long now = p.level().getGameTime();
        for (CreatureEntity c : PackCommands.members(p)) {
            if (c == victim || !BondPerks.followsUp(c.bond.tier()) || c.combat().busy() || !c.canAttack(victim)
                    || c.distanceTo(victim) > BondPerks.FOLLOW_UP_RANGE || !c.allyMoves().followUpReady(now)) continue;
            c.allyMoves().followedUp(now);
            c.getLookControl().setLookAt(victim, 60, 60);
            c.swing(InteractionHand.MAIN_HAND);
            c.doHurtTarget(victim);
            if (c.getTarget() == null) c.setTarget(victim);
        }
    }

    /** A heavy move hit you: the nearest Trusted (or closer) pack creature draws that attacker's attention. */
    public static void cover(ServerPlayer p, LivingEntity attacker) {
        if (!(attacker instanceof Mob)) return;
        PackCommands.members(p).stream()
                .filter(c -> BondPerks.covers(c.bond.tier()) && c.canAttack(attacker) && c.distanceTo(p) <= BondPerks.COVER_RANGE)
                .min(Comparator.comparingDouble(c -> c.distanceToSqr(attacker)))
                .ifPresent(c -> {
                    AllyMoves.taunt(attacker, c, BondPerks.COVER_TICKS);
                    c.setTarget(attacker);
                    dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.ROAR);
                });
    }

    /**
     * A hit would kill {@code p} with no teammate near: a Loyal (or closer) pack creature within range stands over
     * them, once per in-game day. Returns that creature, or empty when none can (or today's is used up).
     */
    public static Optional<CreatureEntity> standOver(ServerPlayer p) {
        long today = p.level().getDayTime() / 24000;
        var tag = p.getPersistentData();
        long last = tag.contains(STOOD_OVER_DAY) ? tag.getLong(STOOD_OVER_DAY) : -1;
        if (!BondPerks.standOverReady(last, today)) return Optional.empty();
        Optional<CreatureEntity> guard = PackCommands.members(p).stream()
                .filter(c -> BondPerks.standsOver(c.bond.tier()) && c.distanceTo(p) <= BondPerks.STAND_OVER_RANGE)
                .max(Comparator.comparingInt(c -> c.bond.value()));
        guard.ifPresent(c -> {
            tag.putLong(STOOD_OVER_DAY, today);
            c.hold(p.blockPosition());
            p.sendSystemMessage(Component.literal(c.getName().getString() + " stands over you. It gets you up in "
                    + BondPerks.STAND_OVER_REVIVE_TICKS / 20 + " seconds if it's still standing.").withStyle(ChatFormatting.GOLD));
        });
        return guard;
    }

    /** While it stands over you: it stays by you and draws whatever was after you. Returns false once it can't. */
    public static boolean guarding(ServerPlayer p, CreatureEntity c) {
        if (!c.isAlive() || c.isDowned() || c.distanceTo(p) > BondPerks.STAND_OVER_RANGE) return false;
        if (c.tickCount % 10 == 0) {
            for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(12), m -> m.getTarget() == p && c.canAttack(m))) {
                AllyMoves.taunt(m, c, 40);
                if (c.getTarget() == null) c.setTarget(m);
            }
            if (p.level() instanceof net.minecraft.server.level.ServerLevel sl)
                sl.sendParticles(ParticleTypes.HEART, c.getX(), c.getY() + c.getBbHeight() + 0.3, c.getZ(), 1, 0.2, 0.1, 0.2, 0);
        }
        return true;
    }

    /** Whether a pack creature is standing over this downed player now. */
    public static boolean isStoodOver(ServerPlayer p) {
        return PackCommands.members(p).stream().anyMatch(c -> p.getUUID().equals(c.standingOver()));
    }

    static final String STOOD_OVER_DAY = "PrimordiaStoodOverDay";

    /** Test hook: forget today's use. */
    public static void resetStandOver(ServerPlayer p) {
        p.getPersistentData().remove(STOOD_OVER_DAY);
    }
}
