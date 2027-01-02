package dev.primordia.neoforge.contest;

import dev.primordia.core.anim.FightMoves;
import dev.primordia.core.anim.FightStyle;
import dev.primordia.core.battle.Arms;
import dev.primordia.core.battle.Battle;
import dev.primordia.core.battle.Blows;
import dev.primordia.core.battle.Bout;
import dev.primordia.core.battle.Fighter;
import dev.primordia.core.battle.Impact;
import dev.primordia.core.battle.Shows;
import dev.primordia.core.companion.EvadeRules;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.contest.Build;
import dev.primordia.core.contest.TrialRules;
import dev.primordia.core.weapon.Design;
import dev.primordia.neoforge.civ.field.FightBodies;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.BlowPayload;
import dev.primordia.neoforge.network.HandsPayloads;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.OwnHands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * A {@link Bout} fought by real bodies: it tells the bout where everyone stands, walks the creatures as it wants them to go, and deals the
 * blows it says have landed. Who may hurt whom, and when somebody has lost, is up to whoever holds the contest.
 */
public final class RingFight {
    /** Ticks before a blow lands on a player that they are warned of it. */
    private static final int GLINT = 6;
    /** Ticks one lies whom a blow knocked down. */
    private static final int KNOCKED = 20;
    /** Blocks from a body's top to another's feet, up or down, that a blow still reaches: from the ground to a top that {@code ColosseumLid} leaves open. */
    private static final double UP = 1.5;
    /** Blocks from its foe beyond which one looks for a way round what stands between them, and ticks between two looks. */
    private static final double FAR = 4;
    private static final int LOOKS = 20;
    /** What a swimmer goes up or down by each tick to a foe above or below, and how soon it comes up to its pace. */
    private static final double SWIMS = 0.03, GAINS = 0.25;
    /** Players this near are told of a blow, in blocks. */
    private static final double TOLD = 64;

    private final ServerLevel level;
    private final Vec3 middle;
    private final Bout bout;
    private final Map<UUID, Fighter> fighters = new HashMap<>();
    private final Map<Fighter, LivingEntity> bodies = new IdentityHashMap<>();
    private final Map<Fighter, Shown> shown = new IdentityHashMap<>();
    /** What kind of blow is being dealt just now. */
    private Impact.Kind lands = Impact.Kind.HIT;
    private boolean on;
    /** In a stand: the body of each, by which a blow pushes it. Null in a fight, where the ring counts for nothing. */
    private Function<LivingEntity, Build> stand;

    /** What one is seen to do, and by which way it goes. */
    private static final class Shown {
        final Shows shows = new Shows();
        Shows.Move is = Shows.Move.NONE;
        Path way;
        int lookedAt = -LOOKS;
    }

    /** In a ring of so many blocks from the middle to its edge, along x and along z. */
    public RingFight(ServerLevel level, Vec3 middle, double wide, double deep, long seed) {
        this.level = level;
        this.middle = middle;
        bout = new Bout(wide, deep, seed);
    }

    /** It is a stand: the creatures go for the ring round the middle and hold it, and a blow pushes whoever is in it by their body. */
    void stand(Function<LivingEntity, Build> builds) { stand = builds; }

    /** What a push is multiplied by for somebody now. */
    double pushed(LivingEntity e) {
        if (stand == null || !inRing(e)) return 1;
        Build b = stand.apply(e);
        return TrialRules.pushed(b.size(), b.grazes());
    }

    /** What the harm of a blow is multiplied by for somebody now. */
    double harmed(LivingEntity e) { return stand == null || !inRing(e) ? 1 : TrialRules.harmed(stand.apply(e).grazes()); }

    boolean inRing(LivingEntity e) { return TrialRules.inRing(e.getX() - middle.x, e.getZ() - middle.z); }

    /** A creature comes in. It does nothing of its own accord from now on. */
    public void add(CreatureEntity c, int side, int tier) {
        if (c.genome().isEmpty()) return;
        Design made = Design.parse(c.weaponDesign()).orElse(null);
        add(c, side, tier, FightStyle.of(c.genome().get(), tier, made == null ? null : made.family()));
    }

    /** One comes in who fights in a way of its own, as a troop does. */
    public void add(CreatureEntity c, int side, int tier, FightStyle.Kit kit) {
        if (c.genome().isEmpty()) return;
        Fighter f = bout.add(side, tier, FightBodies.body(c, null), kit.kinds(), Arms.of(kit));
        c.setBout(tier);
        c.joinCrowd();
        c.goals().removeAllGoals(goal -> true);
        if (!c.isAquatic()) c.goals().addGoal(0, new FloatGoal(c));
        c.setMoveControl(new Legs(c, f));
        fighters.put(c.getUUID(), f);
        bodies.put(f, c);
        shown.put(f, new Shown());
        see(f, c);
    }

    public void add(ServerPlayer p, int side) {
        Fighter f = bout.add(side, 1, new Battle.Body(p.getMaxHealth(), p.getAttributeValue(Attributes.ATTACK_DAMAGE), 0.2, 2.5, p.getBbWidth()), java.util.Set.of(), Arms.NONE);
        f.played = true;
        Forms.genome(p).ifPresent(g -> f.bulk = FightBodies.bulk(g));
        fighters.put(p.getUUID(), f);
        bodies.put(f, p);
        see(f, p);
    }

    /** Somebody who fights beside them with their own mind, and whom the others go for: a companion, or one who shoots. */
    public void beside(CreatureEntity c, int side) {
        Fighter f = bout.add(side, 1, new Battle.Body(c.getMaxHealth(), c.getAttributeValue(Attributes.ATTACK_DAMAGE), 0.1, 1.5, c.getBbWidth()), java.util.Set.of(), Arms.NONE);
        f.played = true;
        fighters.put(c.getUUID(), f);
        bodies.put(f, c);
        see(f, c);
    }

    /** Whether one is in it, and still up. */
    public boolean has(LivingEntity e) {
        Fighter f = fighters.get(e.getUUID());
        return f != null && f.up();
    }

    /** They have lost, or are gone. */
    public void out(LivingEntity e) {
        Fighter f = fighters.get(e.getUUID());
        if (f != null) bout.out(f);
    }

    /** Whom a creature goes for now; null for nobody. */
    public LivingEntity foe(CreatureEntity c) {
        Fighter f = fighters.get(c.getUUID());
        return f == null || f.foe == null ? null : bodies.get(f.foe);
    }

    /** One tick of it. While {@code goes} is false everybody stands where they are. */
    public void tick(boolean goes) {
        on = goes;
        if (!goes) return;
        for (Fighter f : bout.fighters()) if (f.up()) see(f, bodies.get(f));
        bout.tick();
        for (Fighter f : List.copyOf(bout.fighters())) act(f);
    }

    private void see(Fighter f, LivingEntity body) {
        if (body.isRemoved() || !body.isAlive() || body.level() != level) {
            bout.out(f);
            return;
        }
        f.x = body.getX() - middle.x;
        f.z = body.getZ() - middle.z;
        float turn = (body instanceof ServerPlayer ? body.getYRot() : body.yBodyRot) * Mth.DEG_TO_RAD;
        f.faceX = -Mth.sin(turn);
        f.faceZ = Mth.cos(turn);
        f.health = body.getHealth();
        if (f.played && body instanceof ServerPlayer p) bout.guarding(f, Evade.isBracing(p), OwnHands.braced(p));
    }

    private void act(Fighter f) {
        if (f.up() && bodies.get(f) instanceof ServerPlayer p) {
            OwnHands.fights(p, f, bout.now());
            if (!f.lands) return;
            OwnHands.strikes(p, e -> fighters.get(e.getUUID()) instanceof Fighter o && o.up() && Bout.foes(f, o));
            f.own.done();
            return;
        }
        if (!f.up() || f.played || !(bodies.get(f) instanceof CreatureEntity by)) return;
        int now = bout.now();
        LivingEntity to = f.foe == null || !f.foe.up() ? null : bodies.get(f.foe);
        show(f, by, to, now);
        if (f.thrownX != 0 || f.thrownZ != 0) { // shoved: it slides so far and comes to rest
            double far = FightBodies.SLIDES * pushed(by);
            by.setDeltaMovement(by.getDeltaMovement().add(f.thrownX * far, 0, f.thrownZ * far));
            f.thrownX = f.thrownZ = 0;
        }
        if (to == null || !f.lands) return;
        by.swing(InteractionHand.MAIN_HAND);
        if (!level(by, to)) {
            bout.foiled(f);
            return;
        }
        List<Fighter> swept = new ArrayList<>(bout.swept(f));
        came(f, by, f.foe, to, bout.land(f), now);
        for (Fighter o : swept) if (o.up() && level(by, bodies.get(o))) came(f, by, o, bodies.get(o), bout.sweeps(f, o), now);
    }

    /** Whether neither stands too far over the other. */
    private static boolean level(LivingEntity a, LivingEntity b) {
        return Math.max(b.getY() - a.getY() - a.getBbHeight(), a.getY() - b.getY() - b.getBbHeight()) <= UP;
    }

    private void show(Fighter f, CreatureEntity c, LivingEntity to, int now) {
        Shown s = shown.get(f);
        Shows.Move is = s.shows.of(f, now);
        if (f.landsIn(now) == GLINT && to instanceof ServerPlayer) c.glintBlow(f.blow == null || f.blow.guarded());
        if (is == s.is) return;
        s.is = is;
        if (is.phase() == MoveRules.Phase.TELL && to instanceof ServerPlayer p) Net.send(p, new HandsPayloads.Comes(c.getId(), is.ticks(), is.side() == null ? null : is.side().across(), is.blow() != null && !is.blow().guarded()));
        c.showMove(MoveRules.Kind.SNAP, is.phase(), is.ticks(), is.blow(), is.side());
    }

    /** What a blow came to for one it was dealt to. */
    private void came(Fighter f, CreatureEntity by, Fighter foe, LivingEntity to, Battle.Blow blow, int now) {
        switch (blow.met()) {
            case STOPPED, GUARDED -> guarded(f, foe);
            case DODGED -> felt(f, foe, Impact.Kind.MISSED, 0);
            case HIT, BROKEN -> {
                if (blow.knocks() && to instanceof CreatureEntity c) down(foe, c, now);
                if (foe.played && bout.crossed(f, foe)) {
                    guarded(f, foe);
                    return;
                }
                boolean safe = to.invulnerableTime > 10; // a player just hit by somebody else
                lands = blow.met() == Battle.Met.BROKEN ? Impact.Kind.BROKEN : Impact.Kind.HIT;
                if (to instanceof CreatureEntity) to.invulnerableTime = 0; // blows from many sides all count
                boolean hurt = to.hurt(by.damageSources().mobAttack(by), (float) (f.damage * blow.times() * Bout.TELLS));
                lands = Impact.Kind.HIT;
                if (hurt && blow.shoves() > 0 && to instanceof ServerPlayer p) p.knockback(blow.shoves() * 0.5, f.x - foe.x, f.z - foe.z);
                if (hurt || safe) return;
                EvadeRules.Result met = to instanceof ServerPlayer p ? Evade.met(p) : EvadeRules.Result.THROUGH;
                if (met == EvadeRules.Result.STOPPED || met == EvadeRules.Result.PARRIED) bout.stopped(f, met == EvadeRules.Result.PARRIED);
                else bout.foiled(f); // a shield, or a step aside
            }
        }
    }

    private void down(Fighter f, CreatureEntity c, int now) {
        f.downUntil = now + KNOCKED;
        c.knockDown(KNOCKED);
    }

    private void guarded(Fighter by, Fighter to) {
        if (shown.get(to) != null) shown.get(to).shows.jolted(bout.now());
        felt(by, to, Impact.Kind.GUARDED, by.damage);
    }

    /** Tells whoever is near of a blow, for their clients to show. */
    private void felt(Fighter by, Fighter to, Impact.Kind kind, double damage) {
        LivingEntity a = bodies.get(by), b = bodies.get(to);
        BlowPayload msg = new BlowPayload(b.getId(), a.getId(), (float) Math.atan2(to.z - by.z, to.x - by.x), Impact.of(by, to, kind, damage), b instanceof CreatureEntity c ? c.lastHit() : MoveRules.HitKind.PLAIN);
        for (ServerPlayer p : level.players()) if (p.distanceToSqr(b) < TOLD * TOLD) Net.send(p, msg);
    }

    /** A blow at one of them that the contest allows: a player's may be turned aside, and does more to one who couldn't. */
    public void struck(LivingIncomingDamageEvent e) {
        Fighter to = fighters.get(e.getEntity().getUUID()), by = e.getSource().getEntity() == null ? null : fighters.get(e.getSource().getEntity().getUUID());
        if (by == null || to == null || !by.played || to.played || !(e.getEntity() instanceof CreatureEntity c)) return;
        if (e.getAmount() <= 0 || e.getSource().getDirectEntity() != e.getSource().getEntity() || e.getSource().is(DamageTypes.THORNS)) return;
        if (!bout.mayStrike(by)) {
            e.setCanceled(true);
            return;
        }
        c.invulnerableTime = 0; // one whom another has just struck is no safer from a player
        Battle.Blow blow = bout.played(by, to);
        if (blow.met() == Battle.Met.GUARDED) {
            e.setCanceled(true);
            guarded(by, to);
            return;
        }
        e.setAmount((float) (e.getAmount() * blow.times() * (by.own.lands() ? by.own.makes() : 1)));
        if (blow.knocks()) down(to, c, bout.now());
    }

    /** What a blow really took. */
    public void took(LivingDamageEvent.Post e) {
        Fighter to = fighters.get(e.getEntity().getUUID()), by = e.getSource().getEntity() == null ? null : fighters.get(e.getSource().getEntity().getUUID());
        if (by == null || to == null || !to.up() || !Bout.foes(by, to)) return;
        to.health = e.getEntity().getHealth();
        bout.struck(by, to, e.getNewDamage());
        felt(by, to, lands == Impact.Kind.HIT && to.broken(bout.now()) ? Impact.Kind.BROKEN : lands, e.getNewDamage());
    }

    /** Walks a body the way its fighter wants to go, and turns it, sideways or backwards if need be. */
    private final class Legs extends MoveControl {
        private final Fighter f;

        Legs(CreatureEntity c, Fighter f) {
            super(c);
            this.f = f;
        }

        @Override
        public void tick() {
            boolean goes = on && f.up() && bout.now() >= f.downUntil;
            double[] to = goes ? round() : new double[] {0, 0};
            if (goes && (f.lookX != 0 || f.lookZ != 0)) {
                float turn = Mth.approachDegrees(mob.getYRot(), (float) Math.toDegrees(Math.atan2(-f.lookX, f.lookZ)), 9 + 2 * f.tier);
                mob.setYRot(turn);
                mob.yBodyRot = turn;
                mob.yHeadRot = turn;
            }
            double go = Math.hypot(to[0], to[1]), walk = go > 1e-6 ? f.pace * f.speed / go : 0, push = Math.hypot(f.pushX, f.pushZ), pressed = goes && push > 0.005 ? Math.min(1, FightBodies.PRESSED / push) : 0;
            double x = to[0] * walk + f.pushX * pressed, z = to[1] * walk + f.pushZ * pressed, pace = Math.hypot(x, z);
            mob.setZza(0);
            mob.setXxa(0);
            if (goes && mob.isInWater()) {
                swim(x, z);
                return;
            }
            mob.setSpeed((float) (pace / FightBodies.DRAG));
            if (pace < 1e-6) return;
            float yaw = mob.getYRot() * Mth.DEG_TO_RAD;
            mob.setZza((float) ((z * Mth.cos(yaw) - x * Mth.sin(yaw)) / pace));
            mob.setXxa((float) ((x * Mth.cos(yaw) + z * Mth.sin(yaw)) / pace));
            if (mob.horizontalCollision && mob.onGround()) mob.getJumpControl().jump();
        }

        private void swim(double x, double z) {
            Vec3 now = mob.getDeltaMovement();
            LivingEntity foe = f.foe == null ? null : bodies.get(f.foe);
            double up = foe == null || Math.abs(foe.getY() - mob.getY()) <= 1 ? 0 : Math.signum(foe.getY() - mob.getY()) * SWIMS;
            mob.setDeltaMovement(now.x + (x - now.x) * GAINS, now.y + up, now.z + (z - now.z) * GAINS);
        }

        /** Where it wants to go, or round what stands in the way of that while it is far. In a stand that is into the ring first. */
        private double[] round() {
            double[] straight = {f.goX, f.goZ};
            Shown s = shown.get(f);
            LivingEntity foe = f.foe == null ? null : bodies.get(f.foe);
            boolean home = stand != null && !TrialRules.keeps(f.x, f.z);
            if (stand != null) straight = TrialRules.holds(f.x, f.z, straight);
            if (home && f.pace < 1) f.pace = 1;
            Vec3 to = home ? middle : foe == null ? null : foe.position();
            if (to == null || !home && f.landsAt() || Math.hypot(to.x - middle.x - f.x, to.z - middle.z - f.z) < FAR && !mob.horizontalCollision && s.way == null) {
                s.way = null;
                return straight;
            }
            if (bout.now() - s.lookedAt >= LOOKS) {
                s.lookedAt = bout.now();
                s.way = mob.horizontalCollision || (home ? !clear(to) : !mob.hasLineOfSight(foe)) || Math.abs(to.y - mob.getY()) > 1 ? mob.getNavigation().createPath(BlockPos.containing(to), 1) : null;
            }
            while (s.way != null && !s.way.isDone() && s.way.getNextEntityPos(mob).subtract(mob.position()).horizontalDistance() < 0.8) s.way.advance();
            if (s.way == null || s.way.isDone()) return straight;
            Vec3 next = s.way.getNextEntityPos(mob).subtract(mob.position());
            if (f.pace < 0.6) f.pace = 1;
            return new double[] {next.x, next.z};
        }

        private boolean clear(Vec3 to) {
            return level.clip(new ClipContext(mob.getEyePosition(), to.add(0, 1, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob)).getType() == HitResult.Type.MISS;
        }
    }
}
