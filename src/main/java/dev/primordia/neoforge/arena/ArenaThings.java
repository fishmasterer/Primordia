package dev.primordia.neoforge.arena;

import dev.primordia.core.arena.ArenaLand;
import dev.primordia.core.arena.ArenaPlan;
import dev.primordia.core.arena.ArenaPlan.Spot;
import dev.primordia.core.arena.ArenaThing;
import dev.primordia.core.arena.ArenaThing.Kind;
import dev.primordia.core.arena.ArenaWorks;
import dev.primordia.core.arena.ArenaWorks.Body;
import dev.primordia.core.arena.ArenaWorks.State;
import dev.primordia.core.arena.ThingBody;
import dev.primordia.core.arena.ThingRule;
import dev.primordia.core.arena.ThingRule.Shape;
import dev.primordia.core.arena.ThingRule.Touch;
import dev.primordia.core.arena.ThingRule.Zone;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The things of one arena at work in the world (docs/arenas.md). {@link ArenaWorks} decides what each does; this moves their blocks, hurts and
 * carries those they take, and shows where they are about to strike. The apex and the companions use them too, when somebody stands right.
 */
public final class ArenaThings implements ArenaHandler, ArenaWorks.Out {
    /** Faster than this over the ground, in blocks a tick, a creature rams what it runs into. */
    private static final double CHARGE = 0.42;
    /** How far a companion or the apex goes for a thing, and how long until it does so again, in ticks. */
    private static final double HANDY = 12, TOUCHES = 2;
    private static final int PACK_REST = 160, APEX_REST = 220;
    /** Blocks that are changed in a tick at the most, where a whole sea comes in. */
    private static final int A_TICK = 700;
    private static final DustParticleOptions WARN = new DustParticleOptions(new Vector3f(1, 0.25f, 0.1f), 1.6f);

    private record Errand(int thing, int until) {}

    private record Change(BlockPos at, BlockState to) {}

    /** A cart on the rails round the ledge, and the way it goes: 1 on, -1 back. */
    private static final class Cart {
        final Minecart body;
        double angle, way;

        Cart(Minecart body, double angle) {
            this.body = body;
            this.angle = angle;
        }
    }

    private Arena arena;
    private ArenaPlan plan;
    private ArenaWorks works;
    private final List<List<Spot>> bodies = new ArrayList<>();
    private final Map<Long, Integer> whose = new HashMap<>();
    private final List<ThingMover> movers = new ArrayList<>();
    private final Deque<Change> changes = new ArrayDeque<>();
    /** Blocks that go back once nobody stands there. */
    private final Deque<Change> back = new ArrayDeque<>();
    private final Map<Integer, Vec3> last = new HashMap<>();
    private final Map<Integer, LivingEntity> there = new HashMap<>();
    private final Map<Integer, Integer> rested = new HashMap<>();
    /** Until which tick somebody who was thrown up comes down softly. */
    private final Map<Integer, Integer> soft = new HashMap<>();
    private final Map<Integer, Cart> carts = new HashMap<>();
    /** Those the apex can't find, and those out of the sun, this tick. */
    private final Set<Integer> hidden = new HashSet<>(), shaded = new HashSet<>();
    /** Who is on their way to which thing, and until when. */
    private final Map<Integer, Errand> errands = new HashMap<>();
    private boolean apexDug;

    private static long key(int x, int y, int z) { return BlockPos.asLong(x, y, z); }

    // ---- from the arena ----------------------------------------------------------------------------------------------

    @Override
    public void start(Arena a) {
        arena = a;
        plan = a.plan();
        works = new ArenaWorks(plan.things(), a.group());
        for (int i = 0; i < plan.things().size(); i++) {
            ArenaThing t = plan.things().get(i);
            List<Spot> body = ThingBody.of(plan, t);
            bodies.add(body);
            for (Spot s : body) whose.put(key(s.x(), s.y(), s.z()), i);
            if (t.kind() == Kind.WINDMILL) sails(t);
            if (t.kind() == Kind.CART && t.ready(a.group())) cart(i, t);
        }
    }

    @Override
    public void tick(Arena a) {
        List<Body> all = who();
        works.tick(all, this);
        for (ThingMover m : List.copyOf(movers)) if (!m.tick()) movers.remove(m);
        carts.forEach(this::ride);
        settle();
        change();
        helpers(all);
        if (a.time() % 4 == 0) warn();
        if (a.time() % 5 == 0) show();
        if (a.land() == ArenaLand.SAVANNA && a.time() % 40 == 0) heat(all);
    }

    @Override
    public void end(Arena a) {
        movers.forEach(ThingMover::stop);
        movers.clear();
        carts.values().forEach(c -> c.body.discard());
        carts.clear();
    }

    @Override
    public boolean used(Arena a, ServerPlayer by, BlockPos at) {
        int i = thing(at);
        if (i < 0 || !works.touch(Touch.USED, i, by.getId(), this)) return false;
        if (carts.containsKey(i)) by.startRiding(carts.get(i).body);
        return true;
    }

    @Override
    public void struck(Arena a, @Nullable Entity by, BlockPos at) {
        int i = thing(at), who = by == null ? -1 : by.getId();
        if (i < 0) return;
        if (works.touch(Touch.STRUCK, i, who, this) || works.touch(Touch.SHOT, i, who, this)) hit(i, at);
    }

    @Override
    public void slammed(Arena a, Vec3 at, double reach) { shaken(at, reach); }

    @Override
    public void roared(Arena a, Vec3 at, double reach) { shaken(at, reach); }

    private void shaken(Vec3 at, double reach) {
        Vec3 p = arena.inPlan(at);
        works.over(Touch.SHAKEN, p.x, p.z, reach, apexId(), this);
    }

    @Override
    public void burned(Arena a, Vec3 at) {
        Vec3 p = a.inPlan(at);
        works.over(Touch.BURNT, p.x, p.z, 1, -1, this);
    }

    /** Whether something that digs can't come up here: the stone floors of the temple. */
    @Override
    public boolean floored(Arena a, Vec3 world) {
        Vec3 p = arena.inPlan(world);
        return plan.things().stream().anyMatch(t -> t.kind() == Kind.STONE_FLOOR && Math.hypot(p.x - t.x(), p.z - t.z()) <= t.reach() + 1);
    }

    /** Told each tick the apex is under the ground. */
    @Override
    public void dug(Arena a, boolean under) { apexDug = under; }

    /** What state each thing is in, for tests. */
    public ArenaWorks works() { return works; }

    private int thing(BlockPos at) {
        BlockPos p = arena.inPlan(at);
        return whose.getOrDefault(key(p.getX(), p.getY(), p.getZ()), -1);
    }

    private int apexId() { return arena.apex() == null ? -1 : arena.apex().getId(); }

    // ---- who is where ------------------------------------------------------------------------------------------------

    private List<Body> who() {
        there.clear();
        hidden.clear();
        shaded.clear();
        List<Body> out = new ArrayList<>();
        for (ServerPlayer p : arena.players()) if (!Forms.isDowned(p)) out.add(body(p, false, false));
        for (CreatureEntity c : arena.packs()) if (!c.isDowned()) out.add(body(c, false, true));
        CreatureEntity apex = arena.apex();
        if (apex != null) out.add(body(apex, true, true));
        last.keySet().retainAll(there.keySet());
        return out;
    }

    private Body body(LivingEntity e, boolean apex, boolean rams) {
        there.put(e.getId(), e);
        Vec3 now = e.position(), was = last.put(e.getId(), now), at = arena.inPlan(now);
        double fast = was == null ? 0 : now.subtract(was).horizontalDistance();
        return new Body(e.getId(), apex, at.x, at.y, at.z, e.getBbWidth() / 2, rams && fast > CHARGE && fast < 4, e.isCrouching(), apex && apexDug);
    }

    /**
     * Companions set off what would take the apex, and the apex what would take one of them. Neither does it to its own side. They walk up to
     * what is a little further off, and leave it when it would not help any more.
     */
    private void helpers(List<Body> all) {
        if (arena.befriending()) return;
        int now = arena.time();
        errands.values().removeIf(e -> e.until() < now);
        for (Body b : all) {
            if (!(there.get(b.id()) instanceof CreatureEntity c)) continue;
            Errand on = errands.get(b.id());
            if (on == null && now % 10 == 0 && rested.getOrDefault(b.id(), 0) <= now && !c.midMove()) on = errand(b, all, now);
            if (on == null) continue;
            ArenaThing t = works.things().get(on.thing());
            if (off(b, t) > t.reach() + b.wide() + TOUCHES) {
                if (now % 5 != 0) continue;
                Vec3 to = arena.at(t.x() + 0.5, t.y(), t.z() + 0.5);
                c.getNavigation().moveTo(to.x, plan.ground(t.x(), t.z()) + to.y - t.y(), to.z, 1.25);
                continue;
            }
            errands.remove(b.id());
            if (!worth(on.thing(), b, all) || !works.touch(Touch.STRUCK, on.thing(), b.id(), this) && !works.touch(Touch.USED, on.thing(), b.id(), this)) continue;
            c.swing(InteractionHand.MAIN_HAND);
            rested.put(b.id(), now + (b.apex() ? APEX_REST : PACK_REST));
        }
    }

    /** The nearest thing somebody would set off now, or null. */
    @Nullable
    private Errand errand(Body b, List<Body> all, int now) {
        int best = -1;
        double least = HANDY + b.wide();
        for (int i = 0; i < works.things().size(); i++) {
            ArenaThing t = works.things().get(i);
            var by = ThingRule.of(t.kind()).by();
            double far = off(b, t) - t.reach();
            if (far >= least || Math.abs(b.y() - t.y()) > 9 || !by.contains(Touch.STRUCK) && !by.contains(Touch.USED) || !worth(i, b, all)) continue;
            best = i;
            least = far;
        }
        if (best < 0) return null;
        Errand e = new Errand(best, now + 50);
        errands.put(b.id(), e);
        return e;
    }

    private static double off(Body b, ArenaThing t) { return Math.hypot(b.x() - t.x(), b.z() - t.z()); }

    /** Whether a thing would take somebody of the other side now, and nobody of this one. */
    private boolean worth(int i, Body b, List<Body> all) {
        ArenaThing t = works.things().get(i);
        if (t.kind() == Kind.BALE || t.kind() == Kind.BARREL) { // they go away from whoever strikes them
            for (Body q : all) if (q.apex() != b.apex() && !ahead(b, t, q)) return false;
            return all.stream().anyMatch(q -> q.apex() != b.apex() && off(q, t) < 9);
        }
        if (ThingRule.of(t.kind()).shape() == Shape.NEAREST) {
            Body first = all.stream().min(Comparator.comparingDouble(q -> off(q, t))).orElse(b);
            return first.apex() != b.apex() && works.wouldTake(i, first);
        }
        boolean foe = false;
        for (Body q : all) if (works.wouldTake(i, q)) {
            if (q.apex() == b.apex()) return false;
            foe = true;
        }
        return foe;
    }

    /** Whether somebody is on the far side of a thing, in line with whoever stands at it. */
    private static boolean ahead(Body b, ArenaThing t, Body q) {
        double ax = t.x() - b.x(), az = t.z() - b.z(), bx = q.x() - t.x(), bz = q.z() - t.z(), l = Math.hypot(ax, az) * Math.hypot(bx, bz);
        return l > 0.01 && (ax * bx + az * bz) / l > 0.9;
    }

    // ---- what a thing does to somebody -------------------------------------------------------------------------------

    @Override
    public void strike(int i, ArenaThing t, Body who, int by) {
        ThingRule r = ThingRule.of(t.kind());
        LivingEntity e = there.get(who.id()), from = by == who.id() ? null : there.get(by);
        if (e == null) return;
        if (who.apex()) {
            if (r.apex() > 0) arena.hurtApex(r.apex() / 100, from);
            if (r.daze() + r.hold() > 0) arena.dazeApex(Math.max(r.daze(), r.hold()));
            return;
        }
        if (r.others() > 0) {
            e.invulnerableTime = 0;
            e.hurt(from != null && from == arena.apex() ? e.damageSources().mobAttack(from) : e.damageSources().generic(), (float) (e.getMaxHealth() * r.others() / 100));
        }
        if (r.hold() > 0) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, r.hold(), 6, false, false));
        if (r.push() > 0) {
            double[] way = ArenaWorks.way(t);
            double dx = who.x() - t.x(), dz = who.z() - t.z(), l = Math.max(0.1, Math.hypot(dx, dz));
            if (r.shape() == Shape.ROUND) way = new double[]{dx / l, dz / l};
            throwTo(e, new Vec3(way[0] * r.push(), 0.35, way[1] * r.push()));
        }
    }

    private static void throwTo(LivingEntity e, Vec3 v) {
        e.setDeltaMovement(v);
        e.hurtMarked = true;
    }

    /** How somebody moves now: a player's own game knows it, not the server. */
    private static Vec3 moves(LivingEntity e) { return e instanceof ServerPlayer p ? p.getKnownMovement() : e.getDeltaMovement(); }

    private boolean every(int ticks) { return arena.time() % ticks == 0; }

    private static void heal(LivingEntity e, double share) { if (e.getHealth() < e.getMaxHealth()) e.heal((float) (e.getMaxHealth() * share)); }

    @Override
    public void zone(int i, ArenaThing t, Zone zone, Body who) {
        LivingEntity e = there.get(who.id());
        if (e == null) return;
        boolean apex = who.apex();
        double[] way = ArenaWorks.way(t);
        switch (zone) {
            case WARM -> {
                e.setTicksFrozen(0);
                if (!apex && every(20)) heal(e, 0.02);
            }
            case LIFT -> { if (!apex) lift(e, 0.6); }
            case RIDE -> { // the sails go up past the hub; the cart is ridden and does this itself
                if (t.kind() == Kind.WINDMILL && !apex && Math.abs(who.z() - t.z()) < 2.5 && Math.abs(who.x() - t.x()) < 5 && who.y() < t.y()) lift(e, 0.45);
            }
            case SINK -> {
                if (apex) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20, 2, false, false));
                else {
                    e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 10, 3, false, false));
                    if (every(20) && moves(e).horizontalDistance() < 0.03) e.hurt(e.damageSources().generic(), e.getMaxHealth() * 0.03f);
                }
            }
            case CARRY -> {
                Vec3 v = moves(e);
                if (v.x * way[0] + v.z * way[1] < 0.55) throwTo(e, v.add(way[0] * 0.09, 0, way[1] * 0.09));
            }
            case BOUNCE -> {
                if (apex || e.isCrouching() || !e.onGround() || Math.abs(who.y() - t.y()) > 1.2) return;
                Vec3 v = moves(e);
                throwTo(e, new Vec3(v.x, 1.25, v.z));
                soft.put(e.getId(), arena.time() + 100);
                sound(t, SoundEvents.SLIME_BLOCK_FALL, 1.2f, 0.8f);
            }
            case HIDE -> { if (ArenaWorks.hides(who) && !apex) hidden.add(who.id()); }
            case QUENCH -> e.clearFire();
            case COOL -> {
                shaded.add(who.id());
                if (!apex && every(40)) heal(e, 0.02);
            }
            case BREATHE -> { if (!apex) e.setAirSupply(e.getMaxAirSupply()); }
            case BURN -> {
                if (!every(20)) return;
                if (apex) arena.hurtApex(0.015, there.get(works.by(i)));
                else e.hurt(e.damageSources().inFire(), e.getMaxHealth() * 0.06f);
            }
            case HEAL -> { if (apex && every(40)) arena.healApex(0.01); }
            case LURE -> {
                if (!apex || !(e instanceof CreatureEntity c) || arena.befriending() || !every(10)) return;
                arena.apexLoses(40);
                Vec3 to = arena.at(t.x() + 0.5, t.y(), t.z() + 0.5);
                c.getNavigation().moveTo(to.x, to.y, to.z, 1.2);
            }
            case FLOOD -> { if (apex && every(20)) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 40, 0, false, false)); }
            case FLOOR, DRAIN -> {}
        }
    }

    private void lift(LivingEntity e, double most) {
        Vec3 v = moves(e);
        throwTo(e, new Vec3(v.x, Math.min(most, Math.max(0, v.y) + 0.14), v.z));
        soft.put(e.getId(), arena.time() + 100);
    }

    /** After all zones have been told of: who comes down softly, and whom the apex has lost. */
    private void settle() {
        soft.values().removeIf(until -> until < arena.time());
        for (int id : soft.keySet()) if (there.get(id) != null) there.get(id).fallDistance = 0;
        CreatureEntity apex = arena.apex();
        if (apex != null && apex.getTarget() != null && hidden.contains(apex.getTarget().getId()) && apex.distanceTo(apex.getTarget()) > 5) arena.apexLoses(40);
    }

    /** The noon sun over the savanna: it wears out whoever is not in the shade or the water. */
    private void heat(List<Body> all) {
        for (Body b : all) if (!b.apex() && !shaded.contains(b.id()) && there.get(b.id()) instanceof ServerPlayer p && !p.isInWater()) p.causeFoodExhaustion(1);
    }

    // ---- its blocks --------------------------------------------------------------------------------------------------

    private BlockState look(Spot s) { return ArenaChunks.state(plan.block(s.x(), s.y(), s.z())); }

    private BlockPos world(Spot s) { return arena.at(s.x(), s.y(), s.z()); }

    private Vec3 middle(ArenaThing t, double up) { return arena.at(t.x() + 0.5, t.y() + up, t.z() + 0.5); }

    /** Takes blocks away. Under water, water is left. */
    private void gone(ArenaThing t, List<Spot> blocks) {
        BlockState left = (arena.land() == ArenaLand.CITY || t.kind() == Kind.THIN_ICE ? Blocks.WATER : Blocks.AIR).defaultBlockState();
        for (Spot s : blocks) arena.change(world(s), left);
    }

    private void restore(List<Spot> blocks) { for (Spot s : blocks) back.add(new Change(world(s), look(s))); }

    private void change() {
        for (int n = 0; n < A_TICK && !changes.isEmpty(); n++) {
            Change c = changes.poll();
            arena.change(c.at(), c.to());
        }
        for (int n = Math.min(A_TICK, back.size()); n > 0; n--) {
            Change c = back.poll();
            AABB box = new AABB(c.at());
            if (!c.to().getCollisionShape(arena.level(), c.at()).isEmpty() && there.values().stream().anyMatch(e -> e.getBoundingBox().intersects(box))) back.add(c); // not on top of anybody
            else arena.change(c.at(), c.to());
        }
    }

    @Override
    public void state(int i, ArenaThing t, State now) {
        List<Spot> body = bodies.get(i);
        ThingBody.Motion motion = ThingBody.motion(t.kind());
        boolean first = arena.time() <= 1 && now == State.SPENT; // a smaller group finds it used up
        if (first) {
            if (motion != ThingBody.Motion.STAY && motion != ThingBody.Motion.SHUT || t.kind() == Kind.DRY_GRASS) gone(t, body);
            else if (t.kind() == Kind.CRYSTAL) dark(body);
            return;
        }
        switch (now) {
            case WARNING -> {
                t = aim(i, t);
                sound(t, warns(t.kind()), 2, 0.7f);
                start(t, body, motion, Math.max(1, ThingRule.of(t.kind()).warn()));
            }
            case ACTING -> act(i, t, body);
            case RESTING, SPENT -> struck(t, body, motion, now);
            case READY -> {
                if (motion == ThingBody.Motion.CRUMBLE || motion == ThingBody.Motion.ROLL || t.kind() == Kind.CRYSTAL) restore(body);
                ArenaThing was = plan.things().get(i);
                works.move(i, was.x(), was.y(), was.z(), was.turn());
            }
        }
    }

    /** What rolls goes away from whoever touched it, and what topples comes down on them. */
    private ArenaThing aim(int i, ArenaThing t) {
        LivingEntity by = there.get(works.by(i));
        boolean away = t.kind() == Kind.BALE || t.kind() == Kind.BARREL, onto = t.kind() == Kind.STACK || t.kind() == Kind.COLUMN;
        if (by == null || !away && !onto) return t;
        Vec3 d = by.position().subtract(middle(t, 0)).scale(away ? -1 : 1);
        works.move(i, t.x(), t.y(), t.z(), (int) Math.round(Math.toDegrees(Math.atan2(-d.x, d.z))));
        return works.things().get(i);
    }

    private void start(ArenaThing t, List<Spot> body, ThingBody.Motion motion, int warn) {
        float dx = (float) ArenaWorks.way(t)[0], dz = (float) ArenaWorks.way(t)[1];
        switch (motion) {
            case SWING -> {
                gone(t, body);
                move(body, middle(t, 5), 90, 2, (k, turn) -> {
                    double a = k < warn * 0.6 ? -28 * Math.sin(k / (warn * 0.6) * Math.PI / 2) : 78 * Math.cos((k - warn * 1.35) * 0.16) * Math.exp(-(k - warn * 0.6) / 32);
                    turn.rotationAxis((float) Math.toRadians(a), -dz, 0, dx);
                    return new Vector3f();
                }, () -> restore(body));
            }
            case FALL -> {
                gone(t, body);
                int low = body.stream().mapToInt(Spot::y).min().orElse(t.y());
                float drop = Math.max(0, low - plan.ground(t.x(), t.z()));
                int falls = Math.min(warn, 10);
                move(body, middle(t, 0), warn + 30, 2, (k, turn) -> {
                    double f = Math.clamp((k - warn + falls) / falls, 0, 1);
                    return f > 0 ? new Vector3f(0, (float) (-drop * f * f), 0) : new Vector3f(k % 4 < 2 ? 0.12f : -0.12f, 0, 0);
                }, () -> crumble(body, -drop));
            }
            case TOPPLE -> {
                gone(t, body);
                move(body, middle(t, 0), warn + 40, 2, (k, turn) -> {
                    double f = Math.min(1, k / warn);
                    turn.rotationAxis((float) (Math.PI / 2 * f * f), dz, 0, -dx);
                    return new Vector3f();
                }, () -> puff(t, 20));
            }
            case ROLL -> {
                gone(t, body);
                List<Spot> goes = t.kind() == Kind.PEN ? body.stream().filter(s -> !plan.block(s.x(), s.y(), s.z()).contains("log")).toList() : body;
                boolean barrel = t.kind() == Kind.BARREL;
                double speed = barrel ? 0.3 : 0.9, reach = barrel ? warn * speed : ArenaWorks.LINE, high = barrel ? 0.5 : 1.5;
                int wait = barrel ? 0 : warn / 2, lasts = barrel ? warn : wait + (int) (reach / speed);
                move(goes, middle(t, high), lasts, 2, (k, turn) -> {
                    double far = Math.clamp((k - wait) * speed, 0, reach);
                    int x = (int) Math.round(t.x() + dx * far), z = (int) Math.round(t.z() + dz * far);
                    turn.rotationAxis((float) (far / high), dz, 0, -dx);
                    return new Vector3f((float) (dx * far), far < 0.5 ? 0 : plan.ground(x, z) - t.y(), (float) (dz * far));
                }, () -> { if (!barrel) puff(t, 4); });
            }
            case SHUT -> shut(t, body, warn);
            case TIP, CRUMBLE, STAY -> {}
        }
        if (t.kind() == Kind.BARREL) for (int i = 0; i < works.things().size(); i++) if (works.things().get(i).equals(t)) { // it bursts where it has rolled to
            double far = warn * 0.3;
            int x = (int) Math.round(t.x() + dx * far), z = (int) Math.round(t.z() + dz * far);
            works.move(i, x, plan.ground(x, z), z, t.turn());
            break;
        }
    }

    /** The lobes of a snapjaw fold up from both sides, and the lid of a clam comes down. */
    private void shut(ArenaThing t, List<Spot> body, int warn) {
        if (t.kind() == Kind.CLAM) {
            gone(t, body);
            move(body, middle(t, 0).add(0, 0, -2), warn + 50, 2, (k, turn) -> {
                turn.rotationX((float) Math.toRadians(95 * folded(k, warn)));
                return new Vector3f();
            }, () -> restore(body));
            return;
        }
        for (int side = -1; side <= 1; side += 2) {
            int s = side;
            move(body.stream().filter(q -> (q.x() - t.x()) * s > 0).toList(), middle(t, 0).add(s * 3.5, 0, 0), warn + 50, 2, (k, turn) -> {
                turn.rotationZ((float) Math.toRadians(-s * 72 * folded(k, warn)));
                return new Vector3f();
            }, () -> {});
        }
    }

    /** How far shut it is: at once when it strikes, and slowly open again. */
    private static double folded(double k, int warn) { return k < warn ? Math.pow(k / warn, 3) : k < warn + 30 ? 1 : Math.max(0, 1 - (k - warn - 30) / 20); }

    private void move(List<Spot> body, Vec3 pivot, int lasts, int every, ThingMover.Way way, Runnable then) { movers.add(new ThingMover(arena, body, this::look, pivot, lasts, every, way, then)); }

    /** It goes on for a while. */
    private void act(int i, ArenaThing t, List<Spot> body) {
        switch (t.kind()) {
            case TIDE -> sea(true);
            case DRY_GRASS -> {
                for (Spot s : body) changes.add(new Change(world(s), plan.block(s.x(), s.y(), s.z()).contains("lower") ? Blocks.FIRE.defaultBlockState() : Blocks.AIR.defaultBlockState()));
                sound(t, SoundEvents.FIRECHARGE_USE, 2, 0.8f);
            }
            case SCARECROW -> sound(t, SoundEvents.VILLAGER_HURT, 2, 0.6f);
            case CART -> {
                Cart c = carts.get(i);
                if (c != null) c.way = c.angle > FROM + LONG / 2 ? -1 : 1;
            }
            default -> {}
        }
    }

    /** It has struck, or what it did is over. */
    private void struck(ArenaThing t, List<Spot> body, ThingBody.Motion motion, State now) {
        switch (t.kind()) {
            case TIDE -> sea(false);
            case DRY_GRASS -> { for (Spot s : body) changes.add(new Change(world(s), Blocks.AIR.defaultBlockState())); }
            case CRYSTAL -> {
                particles(ParticleTypes.FLASH, middle(t, 2), 3, 0.3);
                dark(body);
            }
            case BARREL, CANNON, GAS -> {
                particles(ParticleTypes.EXPLOSION_EMITTER, middle(t, 1), 1, 0);
                if (t.kind() == Kind.CANNON) for (double d = 2; d < ArenaWorks.LINE; d += 1.5) particles(ParticleTypes.LARGE_SMOKE, middle(t, 1).add(ArenaWorks.way(t)[0] * d, 0, ArenaWorks.way(t)[1] * d), 3, 0.15);
            }
            case HIVE -> particles(ParticleTypes.FALLING_HONEY, middle(t, -4), 40, 2);
            case DAM -> drain();
            default -> {}
        }
        if (motion == ThingBody.Motion.TIP) {
            gone(t, body);
            move(body, middle(t, 0), 60, 2, (k, turn) -> {
                turn.rotationX((float) Math.toRadians(38 * Math.sin(Math.min(1, k / 12) * Math.PI / 2) * (k < 40 ? 1 : (60 - k) / 20)));
                return new Vector3f(0, k < 40 ? -0.4f : 0, 0);
            }, () -> restore(body));
        } else if (motion == ThingBody.Motion.CRUMBLE) {
            crumble(t.kind() == Kind.DAM ? body.stream().filter(s -> s.y() < 8).toList() : body, 0);
            gone(t, t.kind() == Kind.DAM ? body.stream().filter(s -> s.y() < 8).toList() : body);
        }
        if (ThingRule.of(t.kind()).shape() != Shape.NONE) sound(t, strikes(t.kind()), 3, 0.8f);
    }

    private void dark(List<Spot> body) { for (Spot s : body) arena.change(world(s), Blocks.GRAY_STAINED_GLASS.defaultBlockState()); }

    /** The tide over the beach, or off it again: every free block up to its height, from the bottom up, or the top down. */
    private void sea(boolean in) {
        int low = plan.things().stream().filter(t -> t.kind() == Kind.TIDE).findFirst().orElseThrow().y() + 1;
        BlockState to = (in ? Blocks.WATER : Blocks.AIR).defaultBlockState();
        for (int k = 0; k < DEEP; k++) for (int x = -SEA; x <= SEA; x++) for (int z = -SEA; z <= SEA; z++) {
            int y = in ? low + k : low + DEEP - 1 - k;
            if (x * x + z * z <= SEA * SEA && plan.number(x, y, z) == 0) changes.add(new Change(arena.at(x, y, z), to));
        }
    }

    /** How many blocks the tide rises, and how far out from the middle it is seen to. */
    private static final int DEEP = 3, SEA = 70;

    /** The hollow runs dry, from the top down, and what lay on the water with it. */
    private void drain() {
        for (int y = 0; y >= ArenaPlan.LOW; y--) for (int x = -56; x <= 56; x++) for (int z = -36; z <= 56; z++) {
            String b = plan.number(x, y, z) == 0 ? "" : plan.block(x, y, z);
            if (b.equals("water") && y > -6 || b.equals("lily_pad")) changes.add(new Change(arena.at(x, y, z), Blocks.AIR.defaultBlockState()));
        }
    }

    // ---- the sails and the carts -------------------------------------------------------------------------------------

    /** The sails of the windmill are no blocks of the plan: they turn round its hub all the time. */
    private void sails(ArenaThing t) {
        List<Spot> all = new ArrayList<>();
        for (int r = 2; r <= t.reach(); r++) for (int w = 0; w <= (r < 4 ? 0 : 1); w++) {
            all.add(new Spot(t.x() + r, t.y() + 1 + w, t.z()));
            all.add(new Spot(t.x() - r, t.y() + 1 - w, t.z()));
            all.add(new Spot(t.x() - w, t.y() + 1 + r, t.z()));
            all.add(new Spot(t.x() + w, t.y() + 1 - r, t.z()));
        }
        BlockState wood = Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState(), cloth = Blocks.WHITE_WOOL.defaultBlockState();
        movers.add(new ThingMover(arena, all, s -> s.x() == t.x() || s.y() == t.y() + 1 ? wood : cloth, middle(t, 1.5), -1, 10, (k, turn) -> {
            turn.rotationZ((float) Math.toRadians(k * 1.4));
            return new Vector3f();
        }, () -> {}));
    }

    /** Where the rails begin, how far round they go, and how far out ({@code MesaLand.rails}). */
    private static final double FROM = 2.25, LONG = Math.PI * 2 - 1.36, OUT = 45;

    private void cart(int i, ArenaThing t) {
        Minecart m = EntityType.MINECART.create(arena.level());
        if (m == null) return;
        Vec3 at = middle(t, 0.1);
        m.moveTo(at.x, at.y, at.z);
        m.setInvulnerable(true);
        m.setNoGravity(true);
        double a = Math.atan2(t.z(), t.x());
        while (a < FROM) a += Math.PI * 2;
        if (arena.place(m)) carts.put(i, new Cart(m, Math.min(a, FROM + LONG)));
    }

    private void ride(int i, Cart c) {
        ArenaThing t = works.things().get(i);
        if (works.state(i) == State.READY && c.body.getFirstPassenger() instanceof LivingEntity e) works.touch(Touch.USED, i, e.getId(), this);
        if (works.state(i) != State.ACTING) return;
        c.angle = Math.clamp(c.angle + c.way * 0.72 / OUT, FROM, FROM + LONG);
        Vec3 to = arena.at(Math.cos(c.angle) * OUT + 0.5, t.y() + 0.1, Math.sin(c.angle) * OUT + 0.5);
        c.body.setYRot((float) Math.toDegrees(c.angle) + 90);
        c.body.setPos(to);
        c.body.setDeltaMovement(Vec3.ZERO);
        works.move(i, (int) Math.round(Math.cos(c.angle) * OUT), t.y(), (int) Math.round(Math.sin(c.angle) * OUT), t.turn());
        if (every(6)) arena.level().playSound(null, to.x, to.y, to.z, SoundEvents.MINECART_RIDING, SoundSource.BLOCKS, 0.4f, 1.2f);
        if (c.angle <= FROM || c.angle >= FROM + LONG) c.body.ejectPassengers();
    }

    // ---- what is seen and heard --------------------------------------------------------------------------------------

    private void particles(ParticleOptions what, Vec3 at, int n, double wide) { arena.level().sendParticles(what, at.x, at.y, at.z, n, wide, wide, wide, 0.02); }

    private void sound(ArenaThing t, SoundEvent s, float loud, float pitch) {
        Vec3 at = middle(t, 1);
        arena.level().playSound(null, at.x, at.y, at.z, s, SoundSource.BLOCKS, loud, pitch);
    }

    private void crumble(List<Spot> body, double down) {
        int step = Math.max(1, body.size() / 30);
        for (int i = 0; i < body.size(); i += step) particles(new BlockParticleOption(ParticleTypes.BLOCK, look(body.get(i))), Vec3.atCenterOf(world(body.get(i))).add(0, down, 0), 6, 0.4);
    }

    private void puff(ArenaThing t, int n) { particles(ParticleTypes.CAMPFIRE_COSY_SMOKE, middle(t, 1), n, 1.5); }

    private void hit(int i, BlockPos at) {
        BlockState s = arena.level().getBlockState(at);
        if (s.isAir()) return;
        particles(new BlockParticleOption(ParticleTypes.BLOCK, s), Vec3.atCenterOf(at), 12, 0.4);
        arena.level().playSound(null, at, s.getSoundType().getHitSound(), SoundSource.BLOCKS, 1, 0.8f);
    }

    /** Red dust over the ground where something is about to strike. */
    private void warn() {
        for (int i = 0; i < works.things().size(); i++) {
            ArenaThing t = works.things().get(i);
            ThingRule r = ThingRule.of(t.kind());
            if (works.state(i) != State.WARNING || r.others() < 10) continue;
            if (r.shape() == Shape.LINE) {
                double[] way = ArenaWorks.way(t);
                double from = t.kind() == Kind.LOG ? -ArenaWorks.SWING : 0, to = t.kind() == Kind.LOG ? ArenaWorks.SWING : t.kind() == Kind.MAST ? t.reach() : ArenaWorks.LINE;
                for (double d = from; d <= to; d += 2) for (int s = -1; s <= 1; s += 2) dust(t.x() + way[0] * d - way[1] * s * ArenaWorks.HALF_WIDE, t.z() + way[1] * d + way[0] * s * ArenaWorks.HALF_WIDE);
            } else if (r.shape() == Shape.ROUND || r.shape() == Shape.UNDER) {
                int n = 8 + t.reach() * 3;
                for (int k = 0; k < n; k++) dust(t.x() + Math.cos(Math.PI * 2 * k / n) * t.reach(), t.z() + Math.sin(Math.PI * 2 * k / n) * t.reach());
            }
        }
    }

    private void dust(double x, double z) {
        Vec3 at = arena.at(x + 0.5, plan.ground((int) Math.round(x), (int) Math.round(z)) + 0.15, z + 0.5);
        arena.level().sendParticles(WARN, at.x, at.y, at.z, 1, 0.1, 0, 0.1, 0);
    }

    /** Winds, vents and currents can be seen, and what can be used near a player glints now and then. */
    private void show() {
        List<Vec3> eyes = arena.players().stream().map(p -> arena.inPlan(p.position())).toList();
        for (int i = 0; i < works.things().size(); i++) {
            ArenaThing t = works.things().get(i);
            double near = eyes.stream().mapToDouble(e -> Math.hypot(e.x - t.x(), e.z - t.z())).min().orElse(99);
            if (near > 40 || works.state(i) != State.READY) continue;
            switch (t.kind()) {
                case WIND -> particles(ParticleTypes.CLOUD, middle(t, arena.level().random.nextInt(24)), 2, 1.2);
                case GAS -> particles(ParticleTypes.BUBBLE_POP, middle(t, 0.5), 6, 1);
                case CURRENT -> particles(ParticleTypes.BUBBLE, middle(t, 0), 6, 2);
                case HOT_POOL -> particles(ParticleTypes.CAMPFIRE_COSY_SMOKE, middle(t, 1), 1, 1);
                default -> { if (near < 12 && every(40) && !ThingRule.of(t.kind()).by().isEmpty()) particles(ParticleTypes.WAX_ON, middle(t, 1.5), 5, 0.8); }
            }
        }
    }

    private static SoundEvent warns(Kind k) {
        return switch (k) {
            case LOG, MAST, PEN, BRIDGE -> SoundEvents.CROSSBOW_LOADING_MIDDLE.value();
            case SHELF, THIN_ICE -> SoundEvents.GLASS_BREAK;
            case CANNON, BARREL, GAS, DRY_GRASS -> SoundEvents.TNT_PRIMED;
            case TIDE, DAM -> SoundEvents.CONDUIT_ACTIVATE;
            case HIVE -> SoundEvents.BEEHIVE_WORK;
            case CART -> SoundEvents.MINECART_INSIDE;
            default -> SoundEvents.POINTED_DRIPSTONE_FALL;
        };
    }

    private static SoundEvent strikes(Kind k) {
        return switch (k) {
            case CANNON, BARREL, GAS -> SoundEvents.GENERIC_EXPLODE.value();
            case GONG -> SoundEvents.BELL_BLOCK;
            case CRYSTAL -> SoundEvents.AMETHYST_CLUSTER_BREAK;
            case SNAPJAW, CLAM -> SoundEvents.EVOKER_FANGS_ATTACK;
            case THIN_ICE, PILLAR -> SoundEvents.GLASS_BREAK;
            case SHELF -> SoundEvents.POWDER_SNOW_BREAK;
            case HIVE -> SoundEvents.BEE_LOOP_AGGRESSIVE;
            case LOG, MAST, ROOT_WALL, BRIDGE, DAM, HEART_ROOT, WINDMILL -> SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR;
            case LILY_PAD, BALE -> SoundEvents.GRASS_BREAK;
            default -> SoundEvents.ANVIL_LAND;
        };
    }
}
