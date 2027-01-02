package dev.primordia.neoforge.contest;

import dev.primordia.core.contest.Build;
import dev.primordia.core.contest.RaceCourse;
import dev.primordia.core.contest.RaceRules;
import dev.primordia.core.contest.RaceRules.Medium;
import dev.primordia.core.contest.RaceRules.Pass;
import dev.primordia.core.contest.RaceRules.Run;
import dev.primordia.neoforge.arena.Scene;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Wings;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.RacePayload;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** A race round the gates of a colosseum ({@link RaceRules}, docs/championships.md): it takes the creatures along their way at the pace of their bodies, and counts the gates everybody passes. */
final class RaceRun {
    /** Blocks in which a racer comes from their own place at the start to the way all of them go, and blocks between two of them side by side. */
    private static final double JOINS = 10, BESIDE = .5;
    /** Blocks a player may be from their place before it starts. */
    private static final double FALSE_START = 2;

    private final Scene scene;
    private final RaceCourse course;
    private final List<Racer> racers = new ArrayList<>();
    private int now;

    private static final class Racer {
        final LivingEntity body;
        final double[] start;
        final RaceCourse.Way way;
        /** How a creature goes: on its wings, through the water or on its feet. */
        final Medium by;
        final double pace, aside;
        Run run;
        double far;

        Racer(LivingEntity body, int number, double[] start, Medium by, RaceCourse.Way way, double pace, double aside, int each) {
            this.body = body;
            this.start = start;
            this.by = by;
            this.way = way;
            this.pace = pace;
            this.aside = aside;
            run = new Run(number, 0, 0, 0, each);
        }
    }

    RaceRun(Scene scene, Medium in, long seed) {
        this.scene = scene;
        course = new RaceCourse(scene.plan(), in, seed);
        scene.lift(in == Medium.AIR);
    }

    /** Where racer {@code i} of {@code n} begins, as {@code ColosseumPlan.start} has it. */
    double[] start(int i, int n) { return course.start(i, n); }

    /** A creature comes in, which does nothing of its own accord from now on. @param each as for a player */
    void add(CreatureEntity c, int number, Build b, double spread, double[] start, int each) {
        c.joinCrowd();
        c.goals().removeAllGoals(g -> true);
        c.setNoGravity(true);
        Medium by = course.in == Medium.AIR && b.air() <= 0 ? Medium.GROUND : course.in;
        racers.add(new Racer(c, number, start, by, course.way(by), b.pace(course.in) * spread, (racers.size() % 4 - 1.5) * BESIDE, each));
    }

    /** @param each the ticks every gate costs them ({@link dev.primordia.core.contest.BodyClass#gate}) */
    void add(ServerPlayer p, int number, double[] start, int each) {
        racers.add(new Racer(p, number, start, null, null, 0, 0, each));
        if (course.in == Medium.AIR) Wings.race(p, true);
    }

    /** One tick of it. While {@code goes} is false everybody stays at their place. */
    void tick(boolean goes) {
        if (goes) now++;
        for (Racer r : racers) {
            if (r.body.isRemoved() || r.body.level() != scene.level()) continue;
            if (r.body instanceof ServerPlayer p) {
                if (goes) passes(r, p);
                else if (scene.inPlan(p.position()).distanceTo(new Vec3(r.start[0], r.start[1], r.start[2])) > FALSE_START) p.teleportTo(scene.level(), at(r.start).x, at(r.start).y, at(r.start).z, (float) r.start[3], 0);
            } else if (goes) goes(r, (CreatureEntity) r.body);
        }
        if (now % 20 == 0) show();
    }

    private Vec3 at(double[] plan) { return scene.at(plan[0], plan[1], plan[2]); }

    private void goes(Racer r, CreatureEntity c) {
        r.far += r.pace;
        while (r.run.gates() < RaceRules.ALL && r.far >= r.way.to(r.run.gates())) r.run = r.run.passed(now, course.in == Medium.AIR && r.by == Medium.GROUND ? Pass.UNDER : Pass.THROUGH);
        double[] is = r.way.at(r.far), next = r.way.at(r.far + .5), from = r.way.at(0);
        double left = Math.max(0, 1 - r.far / JOINS), dx = next[0] - is[0], dz = next[2] - is[2], d = Math.max(1e-6, Math.hypot(dx, dz)), side = r.aside * (1 - left);
        Vec3 to = scene.at(is[0] - dz / d * side + (r.start[0] - from[0]) * left, is[1], is[2] + dx / d * side + (r.start[2] - from[2]) * left);
        c.setGliding(r.by == Medium.AIR);
        c.setDeltaMovement(Vec3.ZERO);
        c.setPos(to);
        c.setOnGround(r.by == Medium.GROUND);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        c.setYRot(yaw);
        c.yBodyRot = yaw;
        c.yHeadRot = yaw;
        c.resetFallDistance();
        c.setAirSupply(c.getMaxAirSupply());
    }

    private void passes(Racer r, ServerPlayer p) {
        if (r.run.gates() >= RaceRules.ALL) return;
        double[] gate = course.gate(r.run.next());
        Vec3 is = scene.inPlan(p.position());
        double high = is.y - scene.plan().floor((int) Math.floor(is.x), (int) Math.floor(is.z));
        Pass how = RaceRules.pass(course.in, Math.hypot(is.x - gate[0], is.z - gate[2]), is.y + p.getBbHeight() / 2 - gate[1], high, Wings.isGliding(p));
        if (how == Pass.NO) return;
        r.run = r.run.passed(now, how);
        if (course.in == Medium.AIR) Wings.rested(p);
        p.level().playSound(null, p.blockPosition(), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.NEUTRAL, 1, how == Pass.UNDER ? .7f : 1.4f);
        tell(p);
        show();
    }

    /** Tells a player where they are in it. */
    private void tell(ServerPlayer p) {
        Racer r = racer(p);
        if (r == null) return;
        List<Run> all = runs();
        int place = RaceRules.place(all, r.run.racer()), owes = (r.run.owes() + 19) / 20;
        if (r.run.gates() >= RaceRules.ALL) Notify.bar(p, Notify.Tone.NEWS, "contest.race.home", place, all.size());
        else if (owes > 0) Notify.bar(p, Notify.Tone.HINT, "contest.race.gate_under", r.run.gates(), RaceRules.ALL, place, all.size(), owes);
        else Notify.bar(p, Notify.Tone.HINT, "contest.race.gate", r.run.gates(), RaceRules.ALL, place, all.size());
    }

    /** Shows everybody who is there the gates, and its player the one that is next. */
    private void show() {
        for (ServerPlayer p : scene.level().players()) {
            if (Math.abs(scene.inPlan(p.position()).x) > dev.primordia.core.arena.ColosseumPlan.HALF) continue;
            Racer r = racer(p);
            Net.send(p, payload(r == null || r.run.gates() >= RaceRules.ALL ? -1 : r.run.next()));
            if (now > 0 && now % 20 == 0) tell(p);
        }
    }

    RacePayload payload(int next) {
        List<BlockPos> gates = new ArrayList<>();
        for (int i = 0; i < RaceRules.GATES; i++) gates.add(BlockPos.containing(at(course.gate(i))));
        return new RacePayload(gates, next, 0, course.in == Medium.AIR);
    }

    private Racer racer(LivingEntity e) {
        for (Racer r : racers) if (r.body == e) return r;
        return null;
    }

    List<Run> runs() { return racers.stream().map(r -> r.run).toList(); }

    boolean over(int through) { return RaceRules.over(runs(), through, now); }

    Medium in() { return course.in; }

    Vec3 gate(int i) { return at(course.gate(i)); }

    /** It is over, or broken off: the lid goes back on, wings stay shut and the gates go. */
    void end() {
        scene.lift(false);
        for (Racer r : racers) if (r.body instanceof ServerPlayer p) Wings.race(p, false);
        clear(scene);
    }

    static void clear(Scene scene) {
        for (ServerPlayer p : scene.level().players()) if (Math.abs(scene.inPlan(p.position()).x) <= dev.primordia.core.arena.ColosseumPlan.HALF) Net.send(p, RacePayload.OVER);
    }
}
