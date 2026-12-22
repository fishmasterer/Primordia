package dev.primordia.neoforge.wild;

import dev.primordia.core.wild.HerdLife;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.wild.spawn.HerdRhythmGoal;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;

/**
 * Family life in wild herds (rules in {@link HerdLife}): grown members stand up for their young, and a herd that
 * loses its alpha scatters and later follows its strongest member. The young themselves are in {@link YoungGoal}.
 */
public final class HerdLives {
    private HerdLives() {}

    /** A wild creature living free in a herd (not a loner, a pet, a tribe or city member, a giant or the apex). */
    public static boolean inHerd(CreatureEntity c) {
        return c.isAlive() && HerdRhythmGoal.livesFree(c) && HerdRhythmGoal.herdKey(c) != null;
    }

    /** The grown member of its herd nearest to {@code young} within {@code range}, or null. */
    @Nullable
    public static CreatureEntity guardian(CreatureEntity young, double range) {
        return FoodChains.herd(young, range).stream().filter(m -> m != young && !m.isBaby() && !m.isDowned())
                .min(Comparator.comparingDouble(m -> m.distanceToSqr(young))).orElse(null);
    }

    /**
     * A young herd member was hurt by {@code by}: every grown member close by turns on whoever did it, plant-eaters
     * too, and without the usual warning.
     *
     * @return how many came to its defence
     */
    public static int youngHurt(CreatureEntity young, LivingEntity by) {
        if (!young.isBaby() || !inHerd(young) || !by.isAlive()) return 0;
        if (by instanceof ServerPlayer p && (p.gameMode.isCreative() || p.isSpectator())) return 0;
        if (by instanceof CreatureEntity c && FoodChains.sameHerd(young, c)) return 0;
        int n = 0;
        for (CreatureEntity m : FoodChains.herd(young, HerdLife.GUARD_RANGE)) {
            if (m.isBaby() || m.isDowned() || !m.canAttack(by)) continue;
            if (by instanceof ServerPlayer p) {
                m.provoke(p);
                dev.primordia.neoforge.social.Memories.note(m, p, dev.primordia.core.social.Memory.HURT_YOUNG);
            }
            m.setAwakeUntil(m.level().getGameTime() + dev.primordia.core.wild.spawn.HerdRhythm.CALM_TICKS);
            m.setTarget(by);
            n++;
        }
        return n;
    }

    /** An alpha losing a fight calls: the grown ones of its herd who hear it come for {@code foe}. */
    public static void calledBy(CreatureEntity alpha, LivingEntity foe, double range) {
        dev.primordia.neoforge.voice.Voices.say(alpha, dev.primordia.core.voice.Voice.Utterance.CALL);
        if (!inHerd(alpha)) return;
        for (CreatureEntity m : FoodChains.herd(alpha, range)) {
            if (m == alpha || m.isBaby() || m.isDowned() || !m.canAttack(foe)) continue;
            if (foe instanceof ServerPlayer p) m.provoke(p);
            m.setAwakeUntil(m.level().getGameTime() + dev.primordia.core.wild.spawn.HerdRhythm.CALM_TICKS);
            m.setTarget(foe);
        }
    }

    /** A herd's alpha died: the herd scatters from whoever killed it, and its strongest grown member is next in line. */
    public static void alphaFell(CreatureEntity alpha, @Nullable LivingEntity killer) {
        if (!alpha.isAlpha() || !HerdRhythmGoal.livesFree(alpha) || HerdRhythmGoal.herdKey(alpha) == null) return;
        List<CreatureEntity> rest = FoodChains.herd(alpha, 24).stream().filter(m -> m != alpha && m.isAlive()).toList();
        for (CreatureEntity m : rest) {
            if (killer != null && killer.isAlive() && m.getTarget() == null) FoodChains.spook(m, killer);
        }
        rest.stream().filter(m -> !m.isBaby()).max(Comparator.comparingDouble(CreatureEntity::getMaxHealth)
                        .thenComparing(CreatureEntity::getUUID))
                .ifPresent(m -> m.foodChain().leadsFrom = m.level().getGameTime() + HerdLife.SUCCESSION_TICKS);
    }

    /** The heir's time has come: it becomes the alpha, unless the herd has found one meanwhile. */
    static void succeed(CreatureEntity heir) {
        heir.foodChain().leadsFrom = 0;
        if (!inHerd(heir) || heir.isBaby() || heir.isAlpha()) return;
        if (FoodChains.herd(heir, 24).stream().anyMatch(CreatureEntity::isAlpha)) return;
        if (!(heir.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        heir.makeAlpha(dev.primordia.neoforge.progress.WildSpawns.nativeParts(dev.primordia.neoforge.voyage.TerraChunks.nativeBiome(level, heir.blockPosition())));
        dev.primordia.neoforge.voice.Voices.say(heir, dev.primordia.core.voice.Voice.Utterance.ROAR);
    }
}
