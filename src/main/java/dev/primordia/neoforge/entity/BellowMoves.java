package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.core.voice.Voice;
import dev.primordia.neoforge.network.CombatFeedbackPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.voice.Voices;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

/**
 * Server side: the Nightbellow's roar ({@link ApexMoves}). It lays Minecraft's own Darkness on everyone near, and while
 * that lasts nobody's glow lights anything and no Echo comes back ({@code dwell.PlayerElements}, {@code client.ElementsClient}).
 */
final class BellowMoves {
    private final CreatureEntity boss;
    /** Until when, in game time, it is dark: as long as that its eyes are lit, and it bellows as it winds up. */
    private long darkUntil;

    private static final int BELLOW_EVERY = 5;

    BellowMoves(CreatureEntity boss) { this.boss = boss; }

    boolean strikes(Kind k) {
        if (k != Kind.SNUFF) return false;
        Voices.say(boss, Voice.Utterance.ROAR);
        if (boss.arena() != null) boss.arena().roared(boss.position(), ApexMoves.SNUFF_RANGE);
        if (boss.level() instanceof ServerLevel level) {
            darkUntil = level.getGameTime() + ApexMoves.SNUFF_TICKS;
            double r = boss.getBbWidth() / 2;
            for (int i = 0; i < 40; i++) {
                double a = i * Math.PI * 2 / 40, x = Math.cos(a), z = Math.sin(a);
                level.sendParticles(ParticleTypes.SQUID_INK, boss.getX() + x * r, boss.getY(0.6), boss.getZ() + z * r, 0, x, 0.05, z, 0.9);
            }
            for (ServerPlayer p : level.players()) {
                if (p.isSpectator() || p.distanceTo(boss) > ApexMoves.SNUFF_RANGE) continue;
                p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, ApexMoves.SNUFF_TICKS, 0, false, false));
                Net.send(p, CombatFeedbackPayload.shake(0.6));
            }
        }
        boss.combat().strikeDone();
        return true;
    }

    void tick() {
        CombatState combat = boss.combat();
        if (combat.phase() == Phase.TELL && combat.kind() == Kind.SNUFF && boss.tickCount % 6 == 0) ApexShow.once(boss, ApexFx.BURST, ApexShow.ground(boss), boss.position(), 1.4);
        if (boss.level().getGameTime() < darkUntil) inTheDark(combat);
    }

    /** What tells whoever can't see it where it is and what it does: its eyes, red from when its aim locks, and a bellow that rises until then. */
    private void inTheDark(CombatState combat) {
        boolean tells = combat.phase() == Phase.TELL, comes = combat.phase() == Phase.STRIKE || tells && combat.aimLocked();
        if (tells && !comes && combat.left() % BELLOW_EVERY == 0) boss.playSound(PrimordiaSounds.APEX_BELLOW_DARK.get(), 2.2f, (float) Math.max(0.6, 1.3 - 0.03 * combat.left()));
        if (boss.tickCount % 2 != 0) return;
        double yaw = Math.toRadians(boss.yHeadRot), r = boss.getBbWidth() * 0.6;
        ApexShow.lasts(boss, 2, ApexFx.EYES, Dye.GOLD, boss.position().add(-Math.sin(yaw) * r, boss.getBbHeight() * 0.65, Math.cos(yaw) * r), comes ? 1 : 0);
    }
}
