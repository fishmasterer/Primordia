package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.war.LadderLean;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import javax.annotation.Nullable;

/**
 * Those who carry siege ladders to the wall: a few of the besiegers fetch one, walk it over between them and swing it up. It knows nothing of whose
 * assault it is ({@link Stock}), so a player's troops and a lord's both do it like this. Somebody who falls or runs is let go with
 * {@link #release}, and with nobody left the ladder drops where it is.
 */
final class LadderCrews {
    /** How many carry one at most, and how few still can. */
    static final int HANDS = 4, LEAST = 2;
    /** How near a ladder, or its place at the wall, the first of them has to be, how fast they go, and ticks until they give up on the way. */
    private static final double NEAR = 3, AT_WALL = 2.2, HURRY = 1.15, BURDENED = 0.95;
    private static final int LATE = 2400;

    /** Where ladders come from and go to. */
    interface Stock {
        /** The nearest place where one lies, or null. */
        @Nullable
        Vec3 nearest(ServerLevel level, Vec3 to);

        /** Takes one that lies there. Returns whether there was one. */
        boolean take(ServerLevel level, Vec3 at);

        /** One is left on the ground there. */
        void drop(ServerLevel level, Vec3 at);

        /** One is swung up at its place. Returns false if it can't stand there any more. */
        boolean raise(ServerLevel level, SiegeLadders.Ladder to);
    }

    private static final class Crew {
        final SiegeLadders.Ladder to;
        final List<CreatureEntity> hands;
        final Vec3 from;
        int ticks;
        /** What is seen of the ladder as they carry it, and where its hind end is. */
        @Nullable
        SiegeLadderEntity carried;
        Vec3 behind;
        boolean raising;

        Crew(SiegeLadders.Ladder to, List<CreatureEntity> hands, Vec3 from) {
            this.to = to;
            this.hands = hands;
            this.from = from;
        }
    }

    private final Stock stock;
    private final List<Crew> crews = new ArrayList<>();

    LadderCrews(Stock stock) {
        this.stock = stock;
    }

    boolean has(CreatureEntity c) {
        return crews.stream().anyMatch(w -> w.hands.contains(c));
    }

    Stock stock() {
        return stock;
    }

    int count() {
        return crews.size();
    }

    /** The places they are on their way to. */
    List<SiegeLadders.Ladder> places() {
        return crews.stream().map(c -> c.to).toList();
    }

    /** These fetch a ladder and raise it there. Returns false if none lies about, or they are too few. */
    boolean send(ServerLevel level, SiegeLadders.Ladder to, List<CreatureEntity> hands) {
        if (hands.size() < LEAST) return false;
        Vec3 from = stock.nearest(level, hands.getFirst().position());
        if (from == null) return false;
        List<CreatureEntity> four = new ArrayList<>(hands.stream().sorted(Comparator.comparingDouble(c -> c.position().distanceToSqr(from))).limit(HANDS).toList());
        four.forEach(c -> c.setTarget(null));
        crews.add(new Crew(to, four, from));
        return true;
    }

    /** Lets go at once: somebody who runs, falls, or is sent elsewhere. */
    void release(CreatureEntity c) {
        for (Crew w : crews) if (w.hands.remove(c)) c.getNavigation().stop();
    }

    /** One tick of all of them. */
    void tick(ServerLevel level) {
        for (Crew w : List.copyOf(crews)) {
            w.hands.removeIf(c -> c.isRemoved() || !c.isAlive() || c.isDowned());
            w.ticks++;
            if (w.raising) {
                if (w.to.phase != SiegeLadders.Phase.RISES || w.hands.isEmpty()) crews.remove(w);
                else for (CreatureEntity c : w.hands) c.getLookControl().setLookAt(w.to.on(w.to.rise()));
                continue;
            }
            if (w.hands.size() < LEAST || w.ticks > LATE) {
                leave(level, w);
                continue;
            }
            CreatureEntity first = w.hands.getFirst();
            if (w.carried == null) fetch(level, w, first);
            else carry(level, w, first);
        }
    }

    private void fetch(ServerLevel level, Crew w, CreatureEntity first) {
        for (CreatureEntity c : w.hands) go(c, w.from, HURRY, NEAR - 1);
        if (Sieges.flat(first.position(), w.from) > NEAR) return;
        if (!stock.take(level, w.from)) { // somebody else was quicker
            crews.remove(w);
            return;
        }
        Vec3 out = Vec3.atLowerCornerOf(w.to.facing.getNormal());
        w.behind = first.position().add(out.scale(length(w)));
        w.carried = SiegeLadders.make(level, first.position(), w.to.facing.toYRot());
        if (w.carried == null) leave(level, w);
    }

    private static double length(Crew w) {
        return LadderLean.length(w.to.rise(), w.to.lean);
    }

    /** The first leads, its foot on their shoulder, and its hind end follows as a cart would. The others walk along it on both sides. */
    private void carry(ServerLevel level, Crew w, CreatureEntity first) {
        Vec3 foot = Vec3.atBottomCenterOf(w.to.foot), front = first.position();
        double length = length(w), high = 0.75 * Math.min(1.6, first.getBbHeight());
        Vec3 back = w.behind.subtract(front).multiply(1, 0, 1);
        back = back.lengthSqr() < 1e-4 ? Vec3.atLowerCornerOf(w.to.facing.getNormal()) : back.normalize();
        w.behind = front.add(back.scale(length));
        w.carried.moveTo(front.x, front.y + high, front.z, (float) Math.toDegrees(Math.atan2(-back.x, back.z)), 0);
        w.carried.set(length, LadderLean.FLAT, false);
        go(first, foot, BURDENED, AT_WALL - 0.7);
        Vec3 side = new Vec3(-back.z, 0, back.x);
        for (int i = 1; i < w.hands.size(); i++) {
            Vec3 at = front.add(back.scale(length * i / (w.hands.size() - 0.5))).add(side.scale(i % 2 == 0 ? 0.6 : -0.6));
            CreatureEntity c = w.hands.get(i);
            go(c, at, c.position().distanceTo(at) > 3 ? HURRY * 1.2 : BURDENED, 0.7);
        }
        if (Sieges.flat(front, foot) > AT_WALL) return;
        if (!stock.raise(level, w.to)) {
            leave(level, w);
            return;
        }
        w.carried.discard();
        w.carried = null;
        w.raising = true;
        for (CreatureEntity c : w.hands) c.getNavigation().stop();
    }

    /** They stop, and what they carried is on the ground. */
    private void leave(ServerLevel level, Crew w) {
        crews.remove(w);
        if (w.carried == null) return;
        Vec3 at = w.carried.position();
        w.carried.discard();
        w.carried = null;
        stock.drop(level, at);
    }

    /** All of them stop. */
    void clear(ServerLevel level) {
        for (Crew w : List.copyOf(crews)) leave(level, w);
    }

    private static void go(CreatureEntity c, Vec3 to, double speed, double near) {
        PathNavigation way = c.getNavigation();
        if (c.position().distanceTo(to) <= near) {
            way.stop();
            return;
        }
        BlockPos on = way.getTargetPos();
        if (on == null || way.isDone() || c.tickCount % 10 == 0 && on.distToCenterSqr(to) > 1) way.moveTo(to.x, to.y, to.z, speed);
        way.setSpeedModifier(speed);
    }
}
