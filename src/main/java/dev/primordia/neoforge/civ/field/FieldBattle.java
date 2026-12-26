package dev.primordia.neoforge.civ.field;

import dev.primordia.core.anim.SquadMarks;
import dev.primordia.core.battle.Army;
import dev.primordia.core.battle.Battle;
import dev.primordia.core.battle.Blows;
import dev.primordia.core.battle.Fighter;
import dev.primordia.core.battle.Ground;
import dev.primordia.core.battle.Group;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.field.FieldPlan;
import dev.primordia.core.field.FieldRules;
import dev.primordia.core.field.FieldSide;
import dev.primordia.core.field.FieldSize;
import dev.primordia.core.ownership.Owner;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.entity.BattleBodies;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.tribe.ThrownSpear;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The bodies of a battle. {@link Battle} decides what everyone wants; this makes a creature for each fighter, tells the battle where
 * they really are, walks them where they want to go, and has them strike and shoot. Players fight for themselves: the first on a side is its leader.
 * Everything that hurts goes through the game's own damage, and the battle is told of what was really lost.
 */
final class FieldBattle {
    /** Ticks between writing down what squads have learnt. */
    private static final int WRITTEN = 200;
    /** Creatures made a tick, so that an army forming up is no jolt. */
    private static final int PLACED = 4;
    /** Ticks between blows and between shots, and how long a charge or the spikes that stop one keep somebody down. */
    private static final int BLOW = 30, SHOT = 60, KNOCKED = 30, STOPPED = 20;
    /** What a tick's push has to be for a body on the ground to keep up a speed of 1: the ground takes the rest. */
    private static final double DRAG = 0.98 / (1 - 0.546);
    /** Blocks a tick the slowest and fastest species walk at in a battle. */
    private static final double SLOWEST = 0.09, FASTEST = 0.17;
    /** How much higher or lower somebody can stand and still be struck. */
    private static final double UP = 2.5;

    private final FieldLevel level;
    private final FieldPlan plan;
    private final int middle;
    private final Battle battle;
    private final Map<FieldSide, Army> armies = new HashMap<>();
    private final Map<Army, FieldForce> forces = new HashMap<>();
    private final Map<Army, Owner> owners = new HashMap<>();
    private final Map<UUID, Fighter> fighters = new HashMap<>();
    private final Map<Fighter, LivingEntity> bodies = new HashMap<>();
    /** Everyone who is to have a creature, in the order they are made. */
    private final List<Fighter> troops = new ArrayList<>();
    /** What each of them is in their army. */
    private final Map<Fighter, Soldier> soldiers = new HashMap<>();
    /** What each squad has learnt that isn't written down yet. */
    private final Map<UUID, Double> lessons = new HashMap<>();
    private final Map<Fighter, Integer> ready = new HashMap<>();
    private final RandomSource luck = RandomSource.create();
    private int placed;
    private boolean fighting, settled;

    /** @param member who they are in their army, or null for nobody in particular */
    private record Soldier(FieldForce.Unit unit, @Nullable UUID member) {}

    /** @param leaders the player who leads each side, for the sides that have one */
    FieldBattle(FieldLevel level, FieldPlan plan, int middle, FieldSize size, Ground ground, Map<FieldSide, FieldForce> sides, Map<FieldSide, ServerPlayer> leaders) {
        this.level = level;
        this.plan = plan;
        this.middle = middle;
        battle = new Battle(ground, size, luck.nextLong());
        boolean first = true;
        for (FieldSide side : FieldSide.values()) {
            FieldForce force = sides.get(side);
            if (force == null) continue;
            Army army = battle.army(side, first, force.nature());
            first = false;
            armies.put(side, army);
            forces.put(army, force);
            owners.put(army, Owner.settlement(UUID.randomUUID()));
            for (FieldForce.Unit u : force.units()) {
                boolean known = u.members().size() == u.count();
                Group g = battle.group(army, u.troop(), u.count(), body(create(army, new Soldier(u, known ? u.members().getFirst() : null)), known ? u.troop() : null), u.captain());
                for (int i = 0; i < g.members().size(); i++) {
                    Fighter f = g.members().get(i);
                    troops.add(f);
                    soldiers.put(f, new Soldier(u, known ? u.members().get(i) : null));
                }
            }
            ServerPlayer leader = leaders.get(side);
            if (leader != null) {
                Fighter f = battle.leader(army, new Battle.Body(leader.getMaxHealth(), leader.getAttributeValue(Attributes.ATTACK_DAMAGE), 0.2, 2.5, leader.getBbWidth()));
                fighters.put(leader.getUUID(), f);
                bodies.put(f, leader);
            }
        }
        battle.deploy();
    }

    // ---- making them ------------------------------------------------------------------------------------------

    private CreatureEntity create(Army army, Soldier s) {
        FieldForce force = forces.get(army);
        if (force.party() != null && s.member() != null) {
            CreatureEntity known = Armies.fighter(level, force.party(), s.member()).orElse(null);
            if (known != null) return known;
        }
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        c.setGroupOwner(owners.get(army)); // before its body: whoever belongs to somebody has their parts' own numbers
        c.setGenome(force.body());
        return c;
    }

    /**
     * What a species' body is worth in a battle.
     *
     * @param has the troop whose numbers it already has, which a battle puts on by itself; null for none
     */
    private static Battle.Body body(CreatureEntity c, @Nullable Troop has) {
        double s = c.getAttributeValue(Attributes.MOVEMENT_SPEED) / (has == null ? 1 : has.role().speed());
        return new Battle.Body(c.getMaxHealth() / (has == null ? 1 : has.health()), c.getAttributeValue(Attributes.ATTACK_DAMAGE) / (has == null ? 1 : has.damage()), Mth.clamp(DRAG * s * s, SLOWEST, FASTEST),
                Math.max(1.4, c.getBbWidth() / 2 + 0.9), c.getBbWidth());
    }

    /** Makes the next few. True once everyone stands on the field. */
    boolean place() {
        for (int i = 0; i < PLACED && placed < troops.size(); i++) place(troops.get(placed++));
        return placed == troops.size();
    }

    private void place(Fighter f) {
        Soldier s = soldiers.get(f);
        CreatureEntity c = create(f.army, s);
        Group g = f.group();
        c.setSquadMarks(SquadMarks.of(forces.get(f.army).colour(), g.members().getFirst() == f, s.unit().troop()));
        var health = c.getAttribute(Attributes.MAX_HEALTH);
        health.setBaseValue(health.getBaseValue() * f.whole / health.getValue());
        c.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.8); // or a line would be pushed apart by the first blows
        c.setHealth(c.getMaxHealth());
        c.setPersistenceRequired();
        c.enterBattle(f.tier, forces.get(f.army).healer(level.getServer()), true);
        c.setNoAi(false); // whatever stood still at home
        float turn = turn(f.faceX, f.faceZ);
        c.moveTo(middle + f.x, top(f.x, f.z), f.z, turn, 0);
        c.yBodyRot = c.yHeadRot = turn;
        c.joinCrowd(); // a crowd's light shoving, and none of a creature's own goals
        c.goals().removeAllGoals(goal -> true);
        c.goals().addGoal(1, new FloatGoal(c));
        c.setMoveControl(new Legs(c, f));
        fighters.put(c.getUUID(), f);
        bodies.put(f, c);
        if (!level.place(c)) {
            fighters.remove(c.getUUID());
            bodies.remove(f);
            battle.fell(f, true);
        }
    }

    private double top(double x, double z) {
        return Math.max(plan.ground(Mth.floor(x), Mth.floor(z)), FieldPlan.WATER) + 1;
    }

    private static float turn(double x, double z) {
        return (float) Math.toDegrees(Math.atan2(-x, z));
    }

    // ---- each tick --------------------------------------------------------------------------------------------

    /** The horn has sounded. */
    void begin() {
        while (!place());
        fighting = true;
    }

    void tick() {
        for (var e : bodies.entrySet()) see(e.getKey(), e.getValue());
        battle.tick();
        for (Fighter f : troops) if (f.away() && bodies.get(f) instanceof CreatureEntity c && !c.isRemoved()) c.discard(); // it got off the field
        if (battle.now() % WRITTEN == 0) writeDown();
        if (battle.over()) return;
        int from = luck.nextInt(troops.size()); // nobody always strikes first
        for (int i = 0; i < troops.size(); i++) act(troops.get((from + i) % troops.size()));
    }

    /** Tells the battle how one really stands. */
    private void see(Fighter f, LivingEntity body) {
        if (!f.up()) return;
        if (body.isRemoved() || !body.isAlive() || body.level() != level) {
            fallen(f, null, true); // gone some other way
            return;
        }
        f.x = body.getX() - middle;
        f.z = body.getZ();
        float turn = (body instanceof ServerPlayer ? body.getYRot() : body.yBodyRot) * Mth.DEG_TO_RAD;
        f.faceX = -Mth.sin(turn);
        f.faceZ = Mth.cos(turn);
        f.health = body.getHealth();
    }

    private void act(Fighter f) {
        int now = battle.now();
        if (!f.up() || f.foe == null || !f.foe.up() || now < f.downUntil || now < ready.getOrDefault(f, 0)) return;
        if (!(bodies.get(f) instanceof CreatureEntity by) || !by.isAlive()) return;
        LivingEntity to = bodies.get(f.foe);
        if (to == null || !to.isAlive()) return;
        if (f.shoots) {
            ready.put(f, now + SHOT + luck.nextInt(20));
            by.swing(InteractionHand.MAIN_HAND);
            ThrownSpear.launchFar(by, to, f.damage);
            battle.loosed(f);
            return;
        }
        if (!f.reaches(f.foe) || Math.abs(by.getY() - to.getY()) > UP) return;
        strike(f, by, f.foe, to, now);
    }

    private void strike(Fighter f, CreatureEntity by, Fighter foe, LivingEntity to, int now) {
        ready.put(f, now + BLOW + luck.nextInt(8));
        by.swing(InteractionHand.MAIN_HAND);
        double run = f.run();
        boolean charge = f.has(Troop.Trait.FAST) && run >= Blows.RUN_LEAST;
        f.spend();
        if (charge && Blows.stops(foe, f)) { // it runs onto the spikes
            down(f, by, now + STOPPED);
            hurt(to, by, foe.damage * 1.5);
            return;
        }
        if (Blows.front(foe, f.x, f.z) && now >= foe.downUntil && to instanceof CreatureEntity && luck.nextDouble() < 0.25 + 0.05 * foe.tier) return; // turned aside
        if (charge && Blows.knocks(f, run) && to instanceof CreatureEntity c) down(foe, c, now + KNOCKED);
        hurt(by, to, f.damage * Blows.blow(f, foe, run) * (0.8 + 0.4 * luck.nextDouble()));
    }

    private void down(Fighter f, CreatureEntity c, int until) {
        f.downUntil = until;
        c.knockDown(until - battle.now());
    }

    private static void hurt(LivingEntity by, LivingEntity to, double damage) {
        if (to instanceof CreatureEntity) to.invulnerableTime = 0; // blows from many sides all count. A player keeps the moment of safety they always have
        to.hurt(by.damageSources().mobAttack(by), (float) damage);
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
            boolean goes = fighting && f.up() && !battle.over() && battle.now() >= f.downUntil;
            if (goes && (f.lookX != 0 || f.lookZ != 0)) {
                float turn = Mth.approachDegrees(mob.getYRot(), turn(f.lookX, f.lookZ), 9 + 2 * f.tier);
                mob.setYRot(turn);
                mob.yBodyRot = turn;
                mob.yHeadRot = turn;
            }
            double way = Math.hypot(f.goX, f.goZ), pace = goes && way > 1e-6 ? f.pace * f.speed : 0;
            mob.setSpeed((float) (pace / DRAG));
            if (pace == 0) {
                mob.setZza(0);
                mob.setXxa(0);
                return;
            }
            float yaw = mob.getYRot() * Mth.DEG_TO_RAD;
            double x = f.goX / way, z = f.goZ / way;
            mob.setZza((float) (z * Mth.cos(yaw) - x * Mth.sin(yaw)));
            mob.setXxa((float) (x * Mth.cos(yaw) + z * Mth.sin(yaw)));
            if (mob.horizontalCollision && mob.onGround()) mob.getJumpControl().jump();
        }
    }

    // ---- being hurt -------------------------------------------------------------------------------------------

    boolean has(Entity e) {
        return fighters.containsKey(e.getUUID());
    }

    /** Whether a shot by one may hit the other. Empty when it is no matter of this battle. */
    Optional<Boolean> foes(Entity a, Entity b) {
        Fighter x = fighters.get(a.getUUID()), y = fighters.get(b.getUUID());
        return x == null || y == null ? Optional.empty() : Optional.of(x.army != y.army);
    }

    /** Before a blow lands: nothing before the horn or after the end, nothing from one's own side, and a shot counts for what it hits. */
    void struck(LivingIncomingDamageEvent e) {
        Fighter to = fighters.get(e.getEntity().getUUID()), by = by(e.getSource().getEntity());
        if (!fighting || battle.over() || by != null && by.army == to.army && by != to) {
            e.setCanceled(true);
            return;
        }
        if (by != null && !by.leader() && e.getSource().getDirectEntity() instanceof Projectile) e.setAmount(e.getAmount() * (float) Blows.shot(by, to, battle.ground));
    }

    /** After it has: what it really took. */
    void took(LivingDamageEvent.Post e) {
        Fighter to = fighters.get(e.getEntity().getUUID()), by = by(e.getSource().getEntity());
        to.health = e.getEntity().getHealth();
        if (by != null && by.army != to.army) teach(by, to, e.getNewDamage() / to.whole, false);
        if (by != null && by.army != to.army) battle.struck(by, to, e.getNewDamage(), e.getSource().getDirectEntity() instanceof Projectile);
    }

    /** A troop or a player is down. What fells a troop decides whether it lives (docs/knock-outs.md). */
    void fell(Entity e, @Nullable Entity to, boolean killed) {
        Fighter f = fighters.get(e.getUUID());
        if (f != null && f.up()) fallen(f, by(to), !killed);
    }

    private void fallen(Fighter f, @Nullable Fighter by, boolean lives) {
        battle.fell(f, lives);
        if (by != null && by.army != f.army) teach(by, f, 0, true);
        Soldier s = soldiers.get(f);
        if (s != null && s.member() != null) forces.get(f.army).fell(level.getServer(), s.member(), !lives);
    }

    /** A squad learns from the blows its own land. */
    private void teach(Fighter by, Fighter to, double share, boolean felled) {
        Soldier s = soldiers.get(by);
        if (s != null && s.unit().squad() != null) lessons.merge(s.unit().squad(), SquadRules.lesson(by.tier, to.tier, share, felled), Double::sum);
    }

    private void writeDown() {
        for (var e : forces.entrySet()) for (FieldForce.Unit u : e.getValue().units()) {
            Double xp = u.squad() == null ? null : lessons.remove(u.squad());
            if (xp != null) for (var o : forces.entrySet()) if (o.getKey() != e.getKey()) e.getValue().learnt(level.getServer(), u.squad(), xp, o.getValue());
        }
    }

    /** Writes down how it ended for the armies that are real, once. One whose players all left it has lost, unless it had already won. */
    void settle() {
        if (settled || !fighting) return;
        settled = true;
        writeDown();
        for (var e : forces.entrySet()) e.getValue().fought(level.getServer(), battle.won() == e.getKey());
    }

    @Nullable
    private Fighter by(@Nullable Entity e) {
        return e == null ? null : fighters.get(e.getUUID());
    }

    // ---- what it has come to ----------------------------------------------------------------------------------

    boolean over() {
        return battle.over();
    }

    /** Whether a side won; empty for a draw. */
    Optional<FieldSide> won() {
        return Optional.ofNullable(battle.won()).map(a -> a.home);
    }

    /** The nerve a side has left, 0 to 1. */
    float nerve(FieldSide side) {
        return (float) Mth.clamp(armies.get(side).nerve() / 100, 0, 1);
    }

    void clear() {
        for (LivingEntity b : bodies.values()) if (b instanceof CreatureEntity) b.discard();
        BattleBodies.clear(level, AABB.ofSize(new Vec3(middle, 0, 0), FieldRules.APART / 2.0, 2 * level.getHeight(), FieldRules.APART / 2.0));
    }
}
