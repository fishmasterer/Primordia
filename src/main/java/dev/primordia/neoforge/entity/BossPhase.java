package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.BossPhases;
import dev.primordia.core.companion.BossPhases.Plan;
import dev.primordia.core.companion.BossPhases.Signature;
import dev.primordia.core.companion.ChampionRules;
import dev.primordia.core.companion.EvadeRules;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.voice.Voice;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.network.CombatFeedbackPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tribe.RivalCamps;
import dev.primordia.neoforge.voice.Voices;
import dev.primordia.neoforge.wild.HerdLives;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * How far one boss's fight has come (rules in {@link BossPhases}): its phase, the roar that starts a new one, and an
 * alpha's call to its herd. A phase lasts until the boss is whole again. Not saved: one loaded in the middle of a fight
 * roars again.
 */
public final class BossPhase {
    /** The apexes with a signature of their own, by the species their design makes. */
    private static final Map<UUID, Signature> SIGNATURES = Map.ofEntries(
            Map.entry(ApexDesigns.idOf(ApexDesigns.BADLANDS), Signature.CHARGES),
            Map.entry(ApexDesigns.idOf(ApexDesigns.JUNGLE), Signature.AMBUSH),
            Map.entry(ApexDesigns.idOf(ApexDesigns.SNOWY), Signature.WHITEOUT),
            Map.entry(ApexDesigns.idOf(ApexDesigns.SOUL_SAND), Signature.DEATH_GLIDE),
            Map.entry(ApexDesigns.idOf(ApexDesigns.SELKE), Signature.PULL_BITE),
            Map.entry(ApexDesigns.idOf(ApexDesigns.REEF), Signature.OLD_TIDE),
            Map.entry(ApexDesigns.idOf(ApexDesigns.CAVES), Signature.NIGHTFALL),
            Map.entry(ApexDesigns.idOf(ApexDesigns.LOFT), Signature.STORMCIRCLE),
            Map.entry(ApexDesigns.idOf(ApexDesigns.HUSH), Signature.LIGHTS_OUT),
            Map.entry(ApexDesigns.idOf(ApexDesigns.SCALD), Signature.ERUPTION),
            Map.entry(ApexDesigns.idOf(ApexDesigns.BRUMAL), Signature.HERD_MEMORY),
            Map.entry(ApexDesigns.idOf(ApexDesigns.VERDANCE), Signature.FALSE_LIGHTS),
            Map.entry(ApexDesigns.idOf(ApexDesigns.KILN), Signature.REFORGED),
            Map.entry(ApexDesigns.idOf(ApexDesigns.DESERT), Signature.SINKHOLE),
            Map.entry(ApexDesigns.idOf(ApexDesigns.FOREST), Signature.OLD_GROWTH),
            Map.entry(ApexDesigns.idOf(ApexDesigns.SWAMP), Signature.DEEP_CROAK),
            Map.entry(ApexDesigns.idOf(ApexDesigns.PLAINS), Signature.HARVEST),
            Map.entry(ApexDesigns.idOf(ApexDesigns.SAVANNA), Signature.HIGH_NOON),
            Map.entry(ApexDesigns.idOf(ApexDesigns.COAST), Signature.ABANDON_SHIP),
            Map.entry(ApexDesigns.idOf(ApexDesigns.HILLS), Signature.LANDSLIDE));

    private final CreatureEntity boss;
    private int phase = 1;
    /** Its health calls for a later phase than it is in. */
    private boolean due;
    private boolean called;

    BossPhase(CreatureEntity boss) { this.boss = boss; }

    /** The phase it is in, from 1. */
    public int now() { return phase; }

    Plan plan() {
        if (boss.champion().on()) return boss.champion().kind().twoPhases() ? Plan.CITY_CHAMPION : Plan.TRIBE_CHAMPION;
        return switch (boss.rank()) {
            case ALPHA -> Plan.ALPHA;
            case GIANT -> Plan.GIANT;
            case APEX -> Plan.APEX;
            default -> Plan.PLAIN;
        };
    }

    Signature signature() { return boss.genome().map(g -> SIGNATURES.get(g.id())).orElse(Signature.HEAVIEST); }

    @javax.annotation.Nullable private BossPhases.Temper temperForTest;

    /** Tests: it fights as a land this hard does, outside an arena. */
    void temperForTest(BossPhases.Temper t) { temperForTest = t; }

    /** How it fights in its arena, by its land; as every apex does anywhere else. */
    BossPhases.Temper temper() {
        if (temperForTest != null) return temperForTest;
        var step = boss.arena() == null ? null : boss.arena().step();
        return step == null ? BossPhases.Temper.USUAL : step.temper;
    }

    /** Whether a new phase waits for its roar, which comes before any other move. */
    boolean due() { return due && (boss.arena() == null || boss.arena().trial() == null || boss.arena().trial().fights()); }

    /** Whether it has called its herd or its guards. */
    public boolean called() { return called; }

    /** Whether it has its {@link #signature} yet: an apex in its last phase, a champion once it has rallied or changed. */
    boolean signs() { return plan() == Plan.APEX && phase >= temper().signsFrom() || plan() == Plan.CITY_CHAMPION && phase >= 2 || plan() == Plan.TRIBE_CHAMPION && called; }

    /** What is left of its health, from 1 to 0. While it is being befriended, of its mistrust. */
    private double left() {
        var trial = boss.arena() == null ? null : boss.arena().trial();
        return trial != null ? 1 - trial.trust() : boss.getHealth() / Math.max(1, boss.getMaxHealth());
    }

    /** Whole again, which means nothing while it is being befriended. */
    void reset() {
        if (boss.arena() != null && boss.arena().trial() != null) return;
        phase = 1;
        due = called = false;
        boss.ground().reset();
    }

    /** A captain whose body was put away is back in the phase it was in, and doesn't call twice. */
    public void carryOn(int phase, boolean called) {
        this.phase = phase;
        this.called = called;
    }

    /** Every server tick. */
    void tick() {
        if (!boss.recovery().fighting() && (boss.arena() == null || boss.arena().trial() == null)) {
            due = false;
            return;
        }
        double health = left();
        due = BossPhases.phase(plan(), health) > phase;
        if (plan() == Plan.TRIBE_CHAMPION && !called && health <= ChampionRules.RALLY_AT) {
            called = true;
            if (boss.champion().kind() == ChampionRules.Kind.CAPTAIN) dev.primordia.neoforge.voyage.PrizeCrew.rally(boss);
            else RivalCamps.rally(boss);
        }
        if (called || plan() != Plan.ALPHA || health > BossPhases.ALPHA_CALLS || !(boss.getTarget() instanceof LivingEntity foe)) return;
        called = true;
        HerdLives.calledBy(boss, foe, BossPhases.CALL_RANGE);
    }

    /** Winds up the roar. Knocked down before it is out, it tries again once it is up. */
    void roar() { boss.combat().tell(Kind.FURY, this::strike); }

    private void strike() {
        phase = BossPhases.phase(plan(), left());
        due = false;
        boss.clearStagger();
        if (boss.rush().flies()) boss.playSound(PrimordiaSounds.WING_BEAT.get(), 1.6f, 0.5f); // a gust from its wings
        Voices.say(boss, Voice.Utterance.ROAR);
        ServerLevel level = (ServerLevel) boss.level();
        double reach = boss.getBbWidth() / 2 + MoveRules.shape(Kind.FURY).reach();
        for (int i = 0; i < 32; i++) {
            double a = i * Math.PI * 2 / 32, x = Math.cos(a), z = Math.sin(a), r = boss.getBbWidth() / 2;
            level.sendParticles(ParticleTypes.POOF, boss.getX() + x * r, boss.getY() + 0.3, boss.getZ() + z * r, 0, x, 0.05, z, 0.7);
        }
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(reach), e -> boss.partMoves().isFoe(e) && e.distanceTo(boss) <= reach)) {
            if (Evade.slips(e) || e instanceof CreatureEntity c && c.isDodging()) continue;
            shove(e, boss.position(), BossPhases.ROAR_PUSH);
            if (e instanceof ServerPlayer p) Net.send(p, CombatFeedbackPayload.shake(0.6));
        }
        if (boss.arena() != null) boss.arena().roared(boss.position(), reach);
        boss.combat().strikeDone();
        boss.ground().movedOn(phase);
    }

    /** Off its feet and this many blocks away from {@code point}, or towards it if that is negative; less for a body that is hard to move. */
    static void shove(LivingEntity e, Vec3 point, double blocks) {
        double gives = 1 - Math.min(1, e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
        if (gives <= 0 || blocks == 0) return;
        Vec3 away = e.position().subtract(point).multiply(1, 0, 1);
        away = away.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : away.normalize();
        away = away.scale(EvadeRules.stepSpeed(blocks * gives, BossPhases.ROAR_LIFT, e.onGround()));
        e.setDeltaMovement(away.x, BossPhases.ROAR_LIFT * gives, away.z);
        e.hurtMarked = true;
    }
}
