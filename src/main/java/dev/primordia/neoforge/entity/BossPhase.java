package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.BossPhases;
import dev.primordia.core.companion.BossPhases.Plan;
import dev.primordia.core.companion.BossPhases.Signature;
import dev.primordia.core.companion.EvadeRules;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.voice.Voice;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.network.CombatFeedbackPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.voice.Voices;
import dev.primordia.neoforge.wild.HerdLives;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * How far one boss's fight has come (rules in {@link BossPhases}): its phase, the roar that starts a new one, and an
 * alpha's call to its herd. A phase lasts until the boss is whole again. Not saved: one loaded in the middle of a fight
 * roars again.
 */
public final class BossPhase {
    /** The apexes with a signature of their own, by the species their design makes. */
    private static final Map<UUID, Signature> SIGNATURES = Map.of(
            ApexDesigns.idOf(ApexDesigns.BADLANDS), Signature.CHARGES,
            ApexDesigns.idOf(ApexDesigns.JUNGLE), Signature.QUILLS_POUNCE,
            ApexDesigns.idOf(ApexDesigns.SNOWY), Signature.RINGS_SWEEP,
            ApexDesigns.idOf(ApexDesigns.SOUL_SAND), Signature.HOWL_LEAP);
    /** Undertow swims and Highwing flies, and neither has the moves for phases yet. */
    private static final Set<UUID> PLAIN = Set.of(
            ApexDesigns.idOf(ResourceLocation.fromNamespaceAndPath("primordia", "apex/selke.json")),
            ApexDesigns.idOf(ResourceLocation.fromNamespaceAndPath("primordia", "apex/loft.json")));

    private final CreatureEntity boss;
    private int phase = 1;
    /** Its health calls for a later phase than it is in. */
    private boolean due;
    private boolean called;

    BossPhase(CreatureEntity boss) { this.boss = boss; }

    /** The phase it is in, from 1. */
    public int now() { return phase; }

    Plan plan() {
        return switch (boss.rank()) {
            case ALPHA -> Plan.ALPHA;
            case GIANT -> Plan.GIANT;
            case APEX -> boss.genome().filter(g -> PLAIN.contains(g.id())).isPresent() ? Plan.PLAIN : Plan.APEX;
            default -> Plan.PLAIN;
        };
    }

    Signature signature() { return boss.genome().map(g -> SIGNATURES.get(g.id())).orElse(Signature.HEAVIEST); }

    /** Whether a new phase waits for its roar, which comes before any other move. */
    boolean due() { return due; }

    /** Whole again. */
    void reset() {
        phase = 1;
        due = called = false;
    }

    /** Every server tick. */
    void tick() {
        if (!boss.recovery().fighting()) {
            due = false;
            return;
        }
        double health = boss.getHealth() / Math.max(1, boss.getMaxHealth());
        due = BossPhases.phase(plan(), health) > phase;
        if (called || plan() != Plan.ALPHA || health > BossPhases.ALPHA_CALLS || !(boss.getTarget() instanceof LivingEntity foe)) return;
        called = true;
        HerdLives.calledBy(boss, foe, BossPhases.CALL_RANGE);
    }

    /** Winds up the roar. Knocked down before it is out, it tries again once it is up. */
    void roar() { boss.combat().tell(Kind.FURY, this::strike); }

    private void strike() {
        phase = BossPhases.phase(plan(), boss.getHealth() / Math.max(1, boss.getMaxHealth()));
        due = false;
        boss.clearStagger();
        Voices.say(boss, Voice.Utterance.ROAR);
        ServerLevel level = (ServerLevel) boss.level();
        double reach = boss.getBbWidth() / 2 + MoveRules.shape(Kind.FURY).reach();
        for (int i = 0; i < 32; i++) {
            double a = i * Math.PI * 2 / 32, x = Math.cos(a), z = Math.sin(a), r = boss.getBbWidth() / 2;
            level.sendParticles(ParticleTypes.POOF, boss.getX() + x * r, boss.getY() + 0.3, boss.getZ() + z * r, 0, x, 0.05, z, 0.7);
        }
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(reach), e -> boss.partMoves().isFoe(e) && e.distanceTo(boss) <= reach)) {
            if (Evade.slips(e) || e instanceof CreatureEntity c && c.isDodging()) continue;
            push(e);
            if (e instanceof ServerPlayer p) Net.send(p, CombatFeedbackPayload.shake(0.6));
        }
        boss.combat().strikeDone();
    }

    /** Off its feet and away, less for a body that is hard to move. */
    private void push(LivingEntity e) {
        double gives = 1 - Math.min(1, e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
        if (gives <= 0) return;
        Vec3 away = e.position().subtract(boss.position()).multiply(1, 0, 1);
        if (away.lengthSqr() < 1e-4) away = Vec3.directionFromRotation(0, boss.getYRot());
        double v = EvadeRules.stepSpeed(BossPhases.ROAR_PUSH * gives, BossPhases.ROAR_LIFT, e.onGround());
        away = away.normalize().scale(v);
        e.setDeltaMovement(away.x, BossPhases.ROAR_LIFT * gives, away.z);
        e.hurtMarked = true;
    }
}
