package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.neoforge.form.EarthClod;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/**
 * Server side: the Frostmane Colossus's own moves ({@link ApexMoves}): snow rolling out from its fists, ice it throws, a
 * hug a pack can break, and a blizzard to slam in. Nothing it throws or calls down leaves a block. Not saved.
 */
final class ColossusMoves {
    private final CreatureEntity boss;
    /** How far the snow has rolled past its body, or negative for none; whom it has passed. */
    private double snow = -1;
    private final Set<LivingEntity> passed = new HashSet<>();
    private final Grip hug;
    private int blizzard;
    /** Where it was when the snow began to blow. */
    private Vec3 middle = Vec3.ZERO;

    ColossusMoves(CreatureEntity boss) {
        this.boss = boss;
        hug = new Grip(boss, Kind.HUG, ApexMoves.HUG_TICKS, e -> {
            ApexShow.once(boss, ApexFx.BURST, Dye.SNOW, e.position().add(0, e.getBbHeight() * 0.4, 0), 0.8);
            boss.playSound(PrimordiaSounds.APEX_COLOSSUS_HUG.get(), 1, 1);
        });
    }

    boolean strikes(Kind k) {
        switch (k) {
            case AVALANCHE -> {
                snow = 0;
                passed.clear();
                double body = boss.getBbWidth() / 2;
                ApexShow.once(boss, ApexFx.WAVE, Dye.SNOW, boss.position(), body, body + ApexMoves.AVALANCHE_REACH, ApexMoves.AVALANCHE_REACH / ApexMoves.AVALANCHE_SPEED, 0, 0, 1.3);
                ApexShow.once(boss, ApexFx.SPLASH, Dye.SNOW, boss.position(), body, body + 1.5);
                boss.playSound(PrimordiaSounds.APEX_COLOSSUS_AVALANCHE.get(), 2.5f, 1);
            }
            case BOULDER -> {
                LivingEntity at = boss.combat().aim();
                if (at != null && at.isAlive() && boss.canAttack(at)) EarthClod.launchIce(boss, at.position().add(0, at.getBbHeight() * 0.5, 0));
                boss.playSound(PrimordiaSounds.APEX_COLOSSUS_HURL.get(), 2, 1);
                boss.combat().strikeDone();
            }
            case HUG -> hug.take();
            case WHITEOUT -> {
                blizzard = ApexMoves.BLIZZARD_TICKS;
                middle = boss.position();
                boss.playSound(PrimordiaSounds.APEX_COLOSSUS_AVALANCHE.get(), 2.5f, 1);
                boss.combat().strikeDone();
            }
            default -> { return false; }
        }
        return true;
    }

    void tick(ServerLevel level) {
        CombatState combat = boss.combat();
        Kind now = combat.phase() == Phase.STRIKE ? combat.kind() : null;
        if (snow >= 0) {
            if (now == Kind.AVALANCHE) roll(level);
            else snow = -1;
        }
        hug.tick();
        if (blizzard > 0) blow(level);
        if (combat.phase() == Phase.TELL && (combat.kind() == Kind.BOULDER || combat.kind() == Kind.AVALANCHE)) {
            if (boss.tickCount % 6 == 0) ApexShow.once(boss, ApexFx.BURST, Dye.SNOW, boss.position(), 1.4);
            if (combat.kind() == Kind.AVALANCHE && boss.tickCount % 3 == 0) ApexShow.lasts(boss, 0, ApexFx.REACH, Dye.SNOW, boss.position(), boss.getBbWidth() / 2 + ApexMoves.AVALANCHE_REACH, 0, 0, 0);
        }
    }

    void hurt(DamageSource source, float amount) { hug.hurt(source, amount); }

    void ownIce(DamageSource source) {
        boss.combat().stun(ApexMoves.BOULDER_STUN_TICKS); // open first, so it can't bounce off its front
        boss.hurt(source, (float) (boss.getAttributeValue(Attributes.ATTACK_DAMAGE) * MoveRules.shape(Kind.BOULDER).damage()));
    }

    // ---- the avalanche --------------------------------------------------------------------------------------

    private void roll(ServerLevel level) {
        snow = Math.min(snow + ApexMoves.AVALANCHE_SPEED, ApexMoves.AVALANCHE_REACH);
        double front = boss.getBbWidth() / 2 + snow;
        // It passes each of them once, whether they jumped it or not.
        boss.partMoves().area(Kind.AVALANCHE, e -> Math.hypot(e.getX() - boss.getX(), e.getZ() - boss.getZ()) - e.getBbWidth() / 2 > front || !passed.add(e));
        if (snow < ApexMoves.AVALANCHE_REACH) return;
        snow = -1;
        boss.combat().strikeDone();
    }

    // ---- the blizzard ---------------------------------------------------------------------------------------

    /** Thick snow round every player near it, and frost at the edges of what they see; it never freezes anyone. */
    private void blow(ServerLevel level) {
        blizzard--;
        if (!boss.isAlive()) blizzard = 0;
        for (ServerPlayer p : level.players()) {
            if (p.distanceTo(boss) > ApexMoves.BLIZZARD_RANGE) continue;
            if (blizzard % 3 == 0) dev.primordia.neoforge.network.ApexFxPayload.showTo(p, ApexFx.BLIZZARD, Dye.SNOW, boss.getId() * 16 + 1, middle, Math.min(1, blizzard / 20.0));
            if (blizzard > 30) p.setTicksFrozen(Math.max(p.getTicksFrozen(), Math.min(p.getTicksFrozen() + 6, p.getTicksRequiredToFreeze() - 10)));
        }
    }
}
