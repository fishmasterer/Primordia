package dev.primordia.core.anim;

import dev.primordia.core.battle.BlowKind;

import javax.annotation.Nullable;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * One blow or shot of a {@link FightStyle}: wound up at {@code coil}, landing or loosed at {@code hit}, and by way of {@code follow} back.
 *
 * @param index  its place among all blows, for the poses shared far off
 * @param kind   what it does, or null for a shot
 * @param up     how high it leaps between the two, of the body's height
 * @param coiled more or less of the wind-up spent drawing back than others
 * @param suits  the bodies it comes most naturally to
 * @param grand  whether only the better troops know it
 */
record FightBlow(int index, String id, @Nullable BlowKind kind, FightPose coil, FightPose hit, FightPose follow, double up, double coiled, Suits suits, boolean grand) {
    /** What kind of body does a thing best. Everyone can do everything, but does more of what suits it. */
    enum Suits { ANY, LOW, REARS }

    private static final AtomicInteger COUNT = new AtomicInteger();

    static FightBlow of(String id, @Nullable BlowKind kind, FightPose coil, FightPose hit, FightPose follow) {
        return new FightBlow(COUNT.getAndIncrement(), id, kind, coil.with(FightPose.Ch.ON, 1), hit.with(FightPose.Ch.ON, 1), follow.with(FightPose.Ch.ON, 1), 0, 0, Suits.ANY, false);
    }

    FightBlow up(double by) {
        return new FightBlow(index, id, kind, coil, hit, follow, by, coiled, suits, grand);
    }

    FightBlow coiled(double by) {
        return new FightBlow(index, id, kind, coil, hit, follow, up, by, suits, grand);
    }

    /** From below: for the short-legged. */
    FightBlow low() {
        return new FightBlow(index, id, kind, coil, hit, follow, up, coiled, Suits.LOW, grand);
    }

    /** Up on its hind legs and down on the foe: for the long-legged. */
    FightBlow rears() {
        return new FightBlow(index, id, kind, coil, hit, follow, up, coiled, Suits.REARS, grand);
    }

    FightBlow forBest() {
        return new FightBlow(index, id, kind, coil, hit, follow, up, coiled, suits, true);
    }
}
