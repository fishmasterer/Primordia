package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.EvadeRules;
import dev.primordia.core.companion.EvadeRules.Build;
import dev.primordia.core.companion.Might;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.companion.PackAnswers;
import dev.primordia.core.companion.PackAnswers.Answer;
import dev.primordia.core.companion.PackPlaces;
import dev.primordia.core.companion.PackPlaces.Place;
import dev.primordia.core.companion.PackPlays.Command;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.nest.PackSkills;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tribe.Party;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * One pack creature's part in a fight beyond its own bites: its answer to a wild creature's wind-up ({@link PackAnswers})
 * and its place around a boss ({@link PackPlaces}). {@link AnswerGoal} and {@link PlaceGoal} move it. Not saved.
 */
public final class PackFight {
    private static final long NEVER = Long.MIN_VALUE / 2;

    private final CreatureEntity c;
    /** What its body does for it, worked out again when the body changes. */
    private Build build = Build.PLAIN;
    private Might.Word word = Might.Word.STRIKER;
    private long bodyKey;
    private boolean known;

    private boolean fallingBack;
    @Nullable private Place forced;
    @Nullable private CreatureEntity attacker;
    private Answer answer = Answer.NONE;
    private long answeredAt = NEVER, braceUntil = NEVER;

    PackFight(CreatureEntity c) { this.c = c; }

    private long now() { return c.level().getGameTime(); }

    private void look() {
        if (known && bodyKey == c.genomeKey()) return;
        known = true;
        bodyKey = c.genomeKey();
        c.genome().ifPresent(g -> {
            build = Build.of(g, PartDataLoader.INSTANCE);
            word = Might.word(StatCalculator.profile(g, PartDataLoader.INSTANCE));
        });
    }

    // ---- answers --------------------------------------------------------------------------------------------

    /**
     * A wild creature has begun a wind-up: every pack creature near enough makes up its mind. A besieged city's defenders
     * do the same about a companion's signature move.
     */
    static void windUp(CreatureEntity wild) {
        for (CreatureEntity m : wild.level().getEntitiesOfClass(CreatureEntity.class, wild.getBoundingBox().inflate(PackAnswers.NOTICE),
                m -> m != wild && m.isAlive() && (wild.isTame() ? Sieges.watchesMoves(m) : m.isTame()))) m.packFight().see(wild);
    }

    private void see(CreatureEntity wild) {
        if (c.isDowned() || c.isBaby() || c.isOrderedToSit() || c.isPassenger() || c.combat().busy() || c.isAlliedTo(wild)) return;
        look();
        if (attacker == wild) forget(); // its last move is over
        Kind k = wild.combat().kind();
        if (k == Kind.QUAKE || k == Kind.FURY || ApexMoves.harmless(k)) return; // a quake only shakes columns, where there is nowhere to step to, and the roar and the rest harm nobody
        boolean target = wild.combat().attackingTarget() == c;
        // It still turns with its target for a while: whoever is nearly inside already steps out too.
        double r = wild.getBbWidth() / 2, own = c.getBbWidth() / 2 + PackAnswers.CLEAR;
        LivingEntity t = wild.combat().attackingTarget();
        double yaw = t == null ? wild.getYRot() : aim(wild, t, k);
        boolean inside = Math.abs(c.getY() - wild.getY()) < 3 && PackAnswers.inside(k, yaw, c.getX() - wild.getX(), c.getZ() - wild.getZ(), r, own);
        boolean ready = now() - answeredAt >= PackAnswers.every(c.bond.tier());
        if (!target && !ready && wild.isTame()) return; // with a whole war party on it a defender can't step out of everything
        Answer a = PackAnswers.answer(k, target, inside, build, tooBig(wild), ready);
        if (a == Answer.NONE) return;
        attacker = wild;
        answer = a;
        if (target || wild.isTame()) answeredAt = now();
    }

    /** The way a move will strike: at its target, its rear first for a tail slam. */
    private static double aim(CreatureEntity wild, LivingEntity t, Kind k) {
        double yaw = MoveRules.yawToward(t.getX() - wild.getX(), t.getZ() - wild.getZ());
        return MoveRules.shape(k).area() == MoveRules.Area.REAR_ARC ? yaw + 180 : yaw;
    }

    Answer answer() { return answer; }

    /** Whether it is answering a wind-up. */
    public boolean answers() { return answer != Answer.NONE; }

    /** Whether it should be acting on its answer now; forgets the answer once the move is over. */
    boolean acting() {
        if (answer == Answer.NONE) return false;
        if (attacker == null || !attacker.isAlive() || c.isDowned() || c.isOrderedToSit()) return forget();
        CombatState move = attacker.combat();
        boolean told = move.phase() == Phase.TELL, struck = move.phase() == Phase.STRIKE;
        if (!told && !struck && now() >= braceUntil) return forget();
        return switch (answer) {
            case STEP_OUT, BACK_AWAY -> told || struck;
            case BRACE -> !told || move.ticksLeft() <= PackAnswers.BRACE_BEFORE;
            case SIDESTEP -> comesAtIt(move.kind()) ? struck && c.distanceTo(attacker) - (c.getBbWidth() + attacker.getBbWidth()) / 2 <= PackAnswers.SIDESTEP_GAP
                    : struck || move.ticksLeft() <= PackAnswers.SIDESTEP_BEFORE;
            case NONE -> false;
        };
    }

    private int responding;

    /**
     * One tick of its answer, for a goal that owns the whole body and so keeps {@link AnswerGoal} out (a siege's defender).
     * Returns whether it is answering.
     */
    public boolean respond() {
        if (c.combat().busy() || !acting()) {
            responding = 0;
            return false;
        }
        act(responding++);
        return true;
    }

    private boolean forget() {
        answer = Answer.NONE;
        attacker = null;
        return false;
    }

    /** Moves that carry the attacker to its target after the strike begins. */
    private static boolean comesAtIt(Kind k) { return k == Kind.CHARGE || k == Kind.LUNGE || k == Kind.POUNCE; }

    /** One tick of {@link AnswerGoal}. */
    void act(int tick) {
        CreatureEntity by = attacker;
        if (by == null) return;
        Kind k = by.combat().kind();
        switch (answer) {
            case STEP_OUT, BACK_AWAY -> {
                if (tick % 5 != 0) return;
                LivingEntity t = by.combat().attackingTarget();
                double yaw = t == null || by.combat().phase() == Phase.STRIKE ? by.combat().lockedYaw() : aim(by, t, k);
                double dx = c.getX() - by.getX(), dz = c.getZ() - by.getZ(), r = by.getBbWidth() / 2;
                if (answer == Answer.STEP_OUT && !PackAnswers.inside(k, yaw, dx, dz, r, c.getBbWidth() / 2 + PackAnswers.CLEAR)) {
                    c.getNavigation().stop(); // out: waits for the strike to pass
                    return;
                }
                double[] to = answer == Answer.STEP_OUT ? PackAnswers.wayOut(k, yaw, dx, dz, r, c.getBbWidth() / 2) : away(dx, dz, r + MoveRules.shape(k).reach() + 2);
                c.getNavigation().moveTo(by.getX() + to[0], c.getY(), by.getZ() + to[1], 1.4);
            }
            case SIDESTEP -> {
                // Across the way it strikes, to a side with ground to land on; straight away from a ring.
                double yaw = Math.toRadians(MoveRules.yawToward(c.getX() - by.getX(), c.getZ() - by.getZ()));
                Vec3 out = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw)), side = new Vec3(Math.cos(yaw), 0, Math.sin(yaw));
                Vec3 dir = MoveRules.shape(k).area() == MoveRules.Area.RING ? out : side(side);
                c.moves().sidestep(build.step(), dir, PackAnswers.untouchable(build.step(), k));
                forget();
            }
            case BRACE -> {
                c.getNavigation().stop();
                float yaw = (float) MoveRules.yawToward(by.getX() - c.getX(), by.getZ() - c.getZ());
                c.setYRot(yaw);
                c.setYBodyRot(yaw);
                c.setYHeadRot(yaw);
                Phase phase = by.combat().phase();
                int more = phase == Phase.TELL ? Shot.isShot(k) ? PackAnswers.BRACE_SHOT_TICKS : 2 : phase == Phase.STRIKE && !Shot.isShot(k) ? 2 : 0;
                braceUntil = Math.max(braceUntil, now() + more); // once the blow has passed it is not held any longer
            }
            case NONE -> {}
        }
    }

    /** This side or the other: each creature has one it likes better, and takes the other if that one ends in a drop or a wall. */
    private Vec3 side(Vec3 one) {
        Vec3 likes = (c.getId() & 1) == 0 ? one : one.scale(-1), other = likes.scale(-1);
        return lands(likes) || !lands(other) ? likes : other;
    }

    private boolean lands(Vec3 dir) {
        return !c.moves().dropAhead(dir) && c.level().noCollision(c, c.getBoundingBox().inflate(-0.05).move(dir.scale(1.5)).move(0, 0.6, 0));
    }

    private static double[] away(double dx, double dz, double distance) {
        double d = Math.max(1e-3, Math.hypot(dx, dz));
        return new double[] {dx / d * distance, dz / d * distance};
    }

    private boolean tooBig(CreatureEntity by) { return EvadeRules.tooBig(by.getBbHeight(), c.getBbHeight()); }

    /** The share of this hit that lands: less than 1 from the creature it is braced against, on a side the brace covers. */
    double braced(DamageSource source) {
        if (now() > braceUntil || source.getEntity() == null || source.getEntity() != attacker || source.getDirectEntity() == null
                || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) ) return 1;
        if (!build.covers(MoveRules.yawToward(attacker.getX() - c.getX(), attacker.getZ() - c.getZ()) - c.yBodyRot)) return 1;
        double lands = PackAnswers.braced(attacker.combat().kind(), build, tooBig(attacker));
        if (lands >= 1) return 1;
        c.playSound(PrimordiaSounds.BRACE.get(), 0.8f, 0.9f);
        ((ServerLevel) c.level()).sendParticles(Motes.HIT.type(), c.getX(), c.getY(0.6), c.getZ(), 6, 0.3, 0.2, 0.3, 0.1);
        return lands;
    }

    // ---- places ---------------------------------------------------------------------------------------------

    /** The boss it is fighting, if it is one the pack takes places around. */
    @Nullable
    CreatureEntity boss() {
        return c.isTame() && !c.isDowned() && c.getTarget() instanceof CreatureEntity t && t.isAlive() && t.fightsAsBoss()
                && (c.groupOwner().isEmpty() || t.champion().on()) && leader() != null ? t : null;
    }

    /** How often a tribe member looks up whom it follows. */
    private static final int LEADER_TICKS = 20;
    @Nullable private LivingEntity led;
    private long ledAt = NEVER;

    /** Whose side it fights on: its owner, or for a member of a tribe the player it follows. */
    @Nullable
    LivingEntity leader() {
        LivingEntity owner = c.getOwner();
        if (owner != null || c.groupOwner().isEmpty()) return owner;
        if (now() - ledAt >= LEADER_TICKS) {
            ledAt = now();
            led = Party.leader(c);
        }
        return led;
    }

    /** The same, while the pack keeps its places: not once its owner has sent it all in or called it back. */
    @Nullable
    CreatureEntity placeBoss() {
        Command told = PackPlan.command(c);
        return told == Command.ALL_IN || told == Command.FALL_BACK ? null : boss();
    }

    /** Badly hurt and on its way out of the fight ({@link RetreatGoal}), not merely called back. */
    public boolean fallingBack() { return fallingBack; }

    public void fallingBack(boolean on) { fallingBack = on; }

    boolean calledBack() { return PackPlan.command(c) == Command.FALL_BACK; }

    /** Every server tick of a pack creature: called back, it lets go of anything that isn't at its owner's throat. */
    void tick() {
        LivingEntity t = c.getTarget();
        if (t != null && calledBack() && !PackPlan.defends(c, t)) c.setTarget(null);
    }

    Place place() {
        if (forced != null) return forced;
        look();
        return PackPlaces.of(word, PackSkills.skill(c).is(JobCatalogue.HEALER));
    }

    /** Tests: stands here whatever its body says. */
    public void placeForTest(Place p) { forced = p; }

    @Nullable public CreatureEntity bossForTest() { return boss(); }
    /** Test hook. */
    public Answer answerForTest() { return answer; }
}
