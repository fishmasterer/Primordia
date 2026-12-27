package dev.primordia.core.anim;

import dev.primordia.core.civ.war.Troop;

import java.util.ArrayList;
import java.util.List;

import static dev.primordia.core.anim.FightPose.Ch.*;

/**
 * The ways troops fight, one for each part that marks what they are (docs/troop-moves.md). A blow goes from the pose it stands
 * ready in through {@code coil}, where it is wound up, to {@code hit}, which is where it lands, and by way of {@code follow} back.
 * A shot goes the same way and is loosed at {@code hit}.
 */
public enum FightStyle {
    /** No part of its own: a plain bite. */
    BITE(p(LEAN, -0.04, SINK, 0.05, HEAD, 0.1),
            p(LEAN, 0.14, REACH, -0.1, HEAD, -0.4, JAW, 0.6, TAIL, 0.3),
            p(LEAN, -0.1, REACH, 0.2, HEAD, 0.2, NECK, 0.8, TAIL, 0.1),
            p(REACH, 0.08, SINK, 0.08, HEAD, 0.35, YAW, 0.25, ROLL, 0.2),
            p(SINK, 0.16, REACH, -0.1, HEAD, 0.3, YAW, 0.45, ROLL, 0.2, TAIL, -0.3),
            p(HEAD, 0.12, TAIL, 0.2)),
    /** The shield: held low and wide, and rammed forward and up. */
    SHIELD(p(LEAN, -0.05, SINK, 0.12, HEAD, 0.12, FLARE, 0.3, TAIL, -0.1),
            p(LEAN, -0.1, SINK, 0.24, REACH, -0.16, HEAD, 0.3, FLARE, -0.3, WORK, -0.35, TAIL, 0.2),
            p(LEAN, 0.06, SINK, 0.02, REACH, 0.34, STEP, 0.16, HEAD, 0.3, NECK, 0.7, FLARE, 1, WORK, 1),
            p(LEAN, 0.2, SINK, 0.04, REACH, 0.2, STEP, 0.1, HEAD, -0.3, FLARE, 0.8, WORK, 0.2),
            p(LEAN, -0.03, SINK, 0.26, REACH, 0.08, HEAD, 0.42, FLARE, 1, WORK, 0.9, TAIL, -0.2),
            p(LEAN, -0.06, SINK, 0.06, HEAD, 0.3, FLARE, 0.4, WORK, 0.6)),
    /** The long horn: drawn back high, thrust out level, and tossed up to come free. */
    HORN(p(LEAN, -0.05, SINK, 0.07, HEAD, 0.22, FLARE, 0.4, TAIL, 0.1),
            p(LEAN, 0.06, SINK, 0.16, REACH, -0.2, HEAD, -0.12, FLARE, 0.8, TAIL, 0.35),
            p(LEAN, -0.1, SINK, 0.06, REACH, 0.32, STEP, 0.1, HEAD, 0.5, NECK, 0.9, FLARE, 1, TAIL, 0.2),
            p(LEAN, 0.1, REACH, 0.14, STEP, 0.05, HEAD, -0.35, NECK, 0.3, FLARE, 0.6),
            p(SINK, 0.18, REACH, -0.06, HEAD, 0.12, YAW, -0.35, ROLL, 0.55, FLARE, 1),
            p(LEAN, -0.08, HEAD, 0.5, NECK, 0.8, FLARE, 0.6, TAIL, 0.3)),
    /** Tusks: scrapes the ground, dips to one side and rips upward. */
    TUSK(p(LEAN, -0.05, SINK, 0.06, HEAD, 0.28, PAW, 1, TAIL, 0.15),
            p(LEAN, -0.14, SINK, 0.18, REACH, -0.1, HEAD, 0.65, YAW, 0.3, ROLL, 0.5, TAIL, 0.4),
            p(LEAN, 0.12, REACH, 0.26, STEP, 0.1, HEAD, 0.05, YAW, -0.15, ROLL, -0.25, NECK, 0.7, TAIL, 0.2),
            p(LEAN, 0.24, REACH, 0.18, STEP, 0.08, HEAD, -0.5, YAW, -0.35, ROLL, -0.45),
            p(LEAN, -0.08, SINK, 0.2, HEAD, 0.45, ROLL, 0.2, TAIL, -0.1),
            p(LEAN, -0.08, HEAD, 0.55, NECK, 0.8, TAIL, 0.35)),
    /** Great jaws: gapes as it rears, snaps shut on the foe and wrenches it. */
    JAWS(p(LEAN, -0.04, SINK, 0.09, HEAD, 0.05, JAW, 0.2, FLARE, 0.2),
            p(LEAN, 0.2, REACH, -0.14, HEAD, -0.45, JAW, 0.95, FLARE, 1, TAIL, 0.3),
            p(LEAN, -0.1, REACH, 0.32, STEP, 0.08, HEAD, 0.12, JAW, 0.05, NECK, 0.85, FLARE, 0),
            p(LEAN, -0.04, SINK, 0.1, REACH, 0.12, HEAD, 0.25, YAW, 0.45, ROLL, 0.5, NECK, 0.3),
            p(SINK, 0.16, REACH, -0.12, HEAD, 0.2, YAW, 0.45, JAW, 0.45, FLARE, 0.6),
            p(LEAN, -0.06, HEAD, 0.05, JAW, 0.5, NECK, 0.7, FLARE, 0.7)),
    /** The tail club: turns away, then whirls right round, and the club comes over whoever stands before it. */
    CLUB(p(LEAN, -0.03, SINK, 0.06, SPIN, 14, YAW, -0.2, TAIL, 0.3, CURL, 0.3),
            p(LEAN, -0.06, SINK, 0.16, SPIN, -38, TWIST, 0.12, YAW, 0.6, TAIL, 0.4, CURL, -0.6),
            p(LEAN, -0.05, SINK, 0.12, SPIN, 135, TWIST, -0.16, YAW, -0.7, TAIL, -0.4, CURL, 0.75, WORK, 1),
            p(SINK, 0.08, SPIN, 215, TWIST, -0.08, YAW, 0.2, TAIL, -0.3, CURL, 0.4, WORK, 0.8),
            p(LEAN, -0.04, SINK, 0.16, SPIN, 48, YAW, -0.75, TAIL, 0.5, CURL, 0.7),
            p(LEAN, -0.05, HEAD, 0.15, TAIL, 0.3)),
    /** Pincers: opened wide, clamped shut, and the foe dragged in. */
    PINCER(p(SINK, 0.1, HEAD, 0.05, WORK, -0.25),
            p(LEAN, 0.08, SINK, 0.08, REACH, -0.16, HEAD, -0.2, JAW, 0.2, WORK, -1),
            p(LEAN, -0.08, REACH, 0.32, STEP, 0.08, HEAD, 0.15, NECK, 0.85, WORK, 1),
            p(LEAN, 0.08, SINK, 0.1, REACH, -0.08, HEAD, 0.05, YAW, 0.2, ROLL, 0.5, WORK, 1),
            p(LEAN, 0.05, SINK, 0.18, REACH, -0.04, HEAD, -0.05, WORK, 0.8),
            p(LEAN, -0.05, HEAD, 0.1, NECK, 0.6, WORK, -0.8)),
    /** Hackles: a low stalk with the back bristling, and a leap onto the foe. */
    HACKLE(p(LEAN, -0.08, SINK, 0.18, HEAD, 0.05, FLARE, 0.4, TAIL, 0.25),
            p(LEAN, -0.1, SINK, 0.34, REACH, -0.16, HEAD, 0, FLARE, 1, TAIL, 0.6),
            p(LEAN, -0.12, STEP, 0.32, REACH, 0.14, HOP, 0.12, HEAD, 0.35, JAW, 0.4, NECK, 0.7, FLARE, 1, TAIL, 0.2),
            p(LEAN, -0.1, SINK, 0.28, STEP, 0.26, REACH, 0.06, HEAD, 0.35, FLARE, 0.7),
            p(LEAN, 0.1, SINK, 0.04, REACH, -0.14, HEAD, 0.25, JAW, 0.3, FLARE, 1.2, TAIL, 0.5),
            p(LEAN, -0.05, HEAD, 0.1, FLARE, 0.2, TAIL, 0.3)),
    /** The hump: puts its shoulder into the foe. */
    HUMP(p(LEAN, -0.05, SINK, 0.08, HEAD, 0.22, PAW, 1),
            p(LEAN, -0.1, SINK, 0.2, REACH, -0.18, SPIN, -18, HEAD, 0.35, YAW, 0.25, TAIL, 0.3),
            p(LEAN, 0.04, SINK, 0.04, REACH, 0.28, STEP, 0.18, SPIN, 36, HEAD, 0.45, YAW, -0.5, NECK, 0.3, FLARE, 1),
            p(LEAN, 0.16, REACH, 0.16, STEP, 0.14, SPIN, 22, HEAD, 0.1, YAW, -0.2, FLARE, 0.5),
            p(LEAN, -0.04, SINK, 0.22, SPIN, 34, HEAD, 0.4, YAW, -0.5, FLARE, 0.5),
            p(LEAN, -0.1, SPIN, 8, HEAD, 0.45, NECK, 0.6)),
    /** The crest: stands proud with it up, pecks down as quick as a bird and is off to the side again. */
    CREST(p(LEAN, 0.06, HEAD, -0.08, FLARE, 0.5, TAIL, 0.15),
            p(LEAN, 0.2, REACH, -0.12, HEAD, -0.4, FLARE, 1.1, TAIL, 0.35),
            p(LEAN, -0.12, REACH, 0.32, STEP, 0.08, HEAD, 0.6, NECK, 0.9, JAW, 0.1, FLARE, 0.1),
            p(LEAN, 0.05, STEP, 0.04, SPIN, 24, HEAD, 0, YAW, -0.4, FLARE, 1),
            p(LEAN, 0.14, SINK, 0.06, REACH, -0.22, SPIN, -14, HEAD, -0.15, YAW, 0.25, FLARE, 1.1),
            p(LEAN, -0.08, HEAD, 0.3, NECK, 0.8, FLARE, -0.8, TAIL, 0.1)),
    /** Quills on the hips: turns its flank, sets them rattling, and flicks them off with a jerk of the hips. */
    QUILL(p(SINK, 0.05, SPIN, 12, YAW, -0.2, FLARE, 0.3),
            p(LEAN, -0.18, SINK, 0.1, SPIN, 46, TWIST, -0.1, HEAD, -0.1, YAW, -0.75, FLARE, 1.1, TAIL, 0.3, CURL, 0.3),
            p(LEAN, -0.22, SINK, 0.05, SPIN, -24, TWIST, 0.12, HEAD, 0.05, YAW, 0.4, FLARE, -0.4, TAIL, 0.6, CURL, -0.5),
            p(LEAN, -0.04, SINK, 0.08, SPIN, -8, YAW, 0.15, FLARE, -0.2),
            p(SINK, 0.14, SPIN, 52, YAW, -0.8, FLARE, 1.2, TAIL, 0.3),
            p(HEAD, 0.1, FLARE, -0.4)),
    /** The throat sac: fills as the head goes back, and is spat empty. */
    SAC(p(SINK, 0.04, HEAD, -0.05, FLARE, 0.25),
            p(LEAN, 0.18, REACH, -0.12, HEAD, -0.5, JAW, 0.05, FLARE, 1, TAIL, 0.2),
            p(LEAN, -0.08, REACH, 0.16, HEAD, 0.05, JAW, 0.85, NECK, 0.6, FLARE, -0.5),
            p(REACH, 0.05, SINK, 0.06, HEAD, 0.3, JAW, 0.3, FLARE, -0.3),
            p(SINK, 0.18, REACH, -0.1, HEAD, 0.25, YAW, 0.45, FLARE, 0.4),
            p(HEAD, 0.1)),
    /** The trunk: takes aim, very still, and is thrown back by its shot. */
    TRUNK(p(SINK, 0.05, HEAD, 0.05, WORK, 0),
            p(LEAN, -0.02, SINK, 0.18, HEAD, 0, NECK, 0.3, WORK, 1, TAIL, -0.1),
            p(LEAN, 0.1, SINK, 0.12, REACH, -0.14, HEAD, -0.22, NECK, 0.2, WORK, 0.9, TAIL, 0.3),
            p(LEAN, 0.05, SINK, 0.06, REACH, -0.08, HEAD, -0.15, WORK, -0.8),
            p(SINK, 0.18, REACH, -0.1, HEAD, 0.2, YAW, 0.4, WORK, -1),
            p(HEAD, 0.1, WORK, -0.5)),
    /** Vents on the back: bows down until they point at the foe, and shakes with the blast. */
    VENT(p(LEAN, -0.06, SINK, 0.06, HEAD, -0.05, FLARE, 0.2),
            p(LEAN, -0.34, SINK, 0.14, REACH, 0.04, HEAD, -0.3, FLARE, 1, TAIL, 0.5),
            p(LEAN, -0.4, SINK, 0.24, REACH, -0.1, HEAD, -0.35, JAW, 0.25, FLARE, -0.6, TAIL, 0.3),
            p(LEAN, -0.12, SINK, 0.1, REACH, -0.05, HEAD, 0.05, FLARE, -0.2),
            p(LEAN, -0.1, SINK, 0.22, REACH, -0.08, HEAD, 0.25, YAW, 0.3, FLARE, 0.5),
            p(HEAD, 0.1));

    final FightPose ready, coil, hit, follow, guard, charge;

    FightStyle(FightPose ready, FightPose coil, FightPose hit, FightPose follow, FightPose guard, FightPose charge) {
        this.ready = ready.with(ON, 1);
        this.coil = coil.with(ON, 1);
        this.hit = hit.with(ON, 1);
        this.follow = follow.with(ON, 1);
        this.guard = guard.with(ON, 1);
        this.charge = charge.with(ON, 1);
    }

    private static FightPose p(Object... v) {
        return FightPose.of(v);
    }

    /** Whether it shoots or throws rather than strikes. */
    public boolean shoots() {
        return this == QUILL || this == SAC || this == TRUNK || this == VENT;
    }

    /**
     * What one troop fights with.
     *
     * @param stance  how it stands, and guards
     * @param strikes its blows, taken in turn
     * @param shots   its shots, the same way; none if it doesn't shoot
     * @param bold    how big it does all of it: more at each tier, and most in the rare lines
     */
    public record Kit(FightStyle stance, List<FightStyle> strikes, List<FightStyle> shots, double bold) {}

    /** How a troop fights: by the parts its line grows, or if it has none by what it does. */
    public static Kit of(Troop t) {
        FightStyle shield = null;
        List<FightStyle> strikes = new ArrayList<>(), shots = new ArrayList<>();
        boolean grand = false;
        for (String part : t.parts().keySet()) {
            FightStyle s = marks(part);
            if (part.startsWith("mantle")) grand = true;
            if (s == null) continue;
            if (s == SHIELD) shield = s;
            else if (!s.shoots()) strikes.add(s);
            else shots.add(s);
        }
        if (t.role().range() == 0) shots.clear();
        else if (shots.isEmpty()) shots.add(t.role().has(Troop.Trait.THROWER) ? QUILL : SAC);
        if (shield != null) strikes.add(shield);
        else if (strikes.isEmpty()) strikes.add(!shots.isEmpty() ? BITE : plain(t.role()));
        FightStyle stance = shield != null ? shield : !shots.isEmpty() ? shots.get(0) : strikes.get(0);
        return new Kit(stance, List.copyOf(strikes), List.copyOf(shots), 0.85 + 0.05 * t.tier() + (grand ? 0.1 : 0));
    }

    /** What a part, by its name in {@link Troop#parts}, is fought with. Null for one that only stands out. */
    private static FightStyle marks(String part) {
        return switch (part.substring(0, part.indexOf('_'))) {
            case "shield" -> SHIELD;
            case "horn" -> HORN;
            case "tusk" -> TUSK;
            case "jaws" -> JAWS;
            case "club" -> CLUB;
            case "pincer" -> PINCER;
            case "hackle" -> HACKLE;
            case "hump" -> HUMP;
            case "crest" -> CREST;
            case "quill" -> QUILL;
            case "sac" -> SAC;
            case "tube" -> TRUNK;
            case "gland", "stack" -> VENT;
            default -> null;
        };
    }

    private static FightStyle plain(Troop.Role r) {
        return r.has(Troop.Trait.SHIELDED) ? SHIELD : r.has(Troop.Trait.BRACED) ? HORN : r.has(Troop.Trait.HEAVY) ? TUSK : r.has(Troop.Trait.FAST) ? CREST : r.has(Troop.Trait.SHOCK) ? JAWS : BITE;
    }
}
