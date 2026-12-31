package dev.primordia.core.anim;

import dev.primordia.core.battle.BlowKind;
import dev.primordia.core.civ.war.Troop;

import java.util.ArrayList;
import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static dev.primordia.core.anim.FightPose.Ch.*;

/**
 * The ways troops fight, one for each part that marks what they are (docs/troop-moves.md): how it stands ready, guards and charges, and
 * its {@link FightBlow}s.
 */
public enum FightStyle {
    /** No part of its own: a plain bite. */
    BITE(p(LEAN, -0.04, SINK, 0.05, HEAD, 0.1),
            p(SINK, 0.16, REACH, -0.1, HEAD, 0.3, YAW, 0.45, ROLL, 0.2, TAIL, -0.3),
            p(HEAD, 0.12, TAIL, 0.2),
            quick("bite", p(LEAN, 0.14, REACH, -0.1, HEAD, -0.4, JAW, 0.6, TAIL, 0.3),
                    p(LEAN, -0.1, REACH, 0.2, HEAD, 0.2, NECK, 0.8, TAIL, 0.1),
                    p(REACH, 0.08, SINK, 0.08, HEAD, 0.35, YAW, 0.25, ROLL, 0.2)),
            quick("side_bite", p(LEAN, 0.05, REACH, -0.1, HEAD, -0.05, YAW, -0.6, ROLL, -0.4, JAW, 0.6), p(LEAN, -0.08, REACH, 0.22, STEP, 0.06, HEAD, 0.15, YAW, 0.2, ROLL, 0.3, NECK, 0.7), p(REACH, 0.08, HEAD, 0.2, YAW, 0.5, ROLL, 0.3)),
            shove("butt", p(LEAN, 0.06, SINK, 0.14, REACH, -0.16, HEAD, 0.3), p(LEAN, -0.1, REACH, 0.3, STEP, 0.1, HEAD, 0.6, NECK, 0.8), p(LEAN, 0.1, REACH, 0.1, HEAD, -0.2)).low(),
            heavy("rear_bite", p(LEAN, 0.34, SINK, 0.06, REACH, -0.08, HEAD, -0.3, JAW, 0.6, TAIL, -0.1), p(LEAN, -0.14, SINK, 0.08, REACH, 0.24, STEP, 0.08, HEAD, 0.35, NECK, 0.8), p(SINK, 0.12, REACH, 0.08, HEAD, 0.4)).rears(),
            quick("hop_in", p(SINK, 0.24, REACH, -0.16, SPIN, 18, HEAD, -0.1, YAW, -0.3, JAW, 0.3), p(LEAN, -0.04, REACH, 0.2, STEP, 0.24, SPIN, -10, HEAD, 0.25, NECK, 0.6), p(SINK, 0.16, STEP, 0.2, SPIN, -18, HEAD, 0.1, YAW, 0.3)).up(0.2),
            hold("shake", p(SINK, 0.06, REACH, -0.06, HEAD, 0.1, YAW, 0.55, ROLL, 0.6, JAW, 0.7, TAIL, 0.3), p(LEAN, -0.1, REACH, 0.26, STEP, 0.06, HEAD, 0.25, YAW, -0.1, ROLL, -0.2, NECK, 0.8), p(SINK, 0.1, REACH, 0.12, HEAD, 0.3, YAW, -0.5, ROLL, -0.7))),
    /** The shield: held low and wide, and rammed forward and up. */
    SHIELD(p(LEAN, -0.05, SINK, 0.12, HEAD, 0.12, FLARE, 0.3, TAIL, -0.1),
            p(LEAN, -0.03, SINK, 0.26, REACH, 0.08, HEAD, 0.42, FLARE, 1, WORK, 0.9, TAIL, -0.2),
            p(LEAN, -0.06, SINK, 0.06, HEAD, 0.3, FLARE, 0.4, WORK, 0.6),
            shove("ram", p(LEAN, -0.1, SINK, 0.24, REACH, -0.16, HEAD, 0.3, FLARE, -0.3, WORK, -0.35, TAIL, 0.2),
                    p(LEAN, 0.06, SINK, 0.02, REACH, 0.34, STEP, 0.16, HEAD, 0.3, NECK, 0.7, FLARE, 1, WORK, 1),
                    p(LEAN, 0.2, SINK, 0.04, REACH, 0.2, STEP, 0.1, HEAD, -0.3, FLARE, 0.8, WORK, 0.2)),
            quick("hook", p(SINK, 0.14, REACH, -0.08, SPIN, -34, TWIST, -0.1, HEAD, 0.2, YAW, 0.2, FLARE, 0.4), p(LEAN, 0.02, SINK, 0.06, REACH, 0.28, STEP, 0.12, SPIN, 34, TWIST, 0.12, HEAD, 0.3, YAW, -0.3, FLARE, 1, WORK, 0.7), p(REACH, 0.14, STEP, 0.08, SPIN, 46, HEAD, 0.1, YAW, -0.4, FLARE, 0.7, WORK, 0.3)),
            heavy("drop", p(LEAN, 0.36, SINK, 0.05, REACH, -0.06, HEAD, -0.1, FLARE, 1, WORK, -0.4, TAIL, -0.2), p(LEAN, -0.14, SINK, 0.2, REACH, 0.3, STEP, 0.14, HEAD, 0.35, FLARE, 1, WORK, 1), p(LEAN, -0.08, SINK, 0.24, REACH, 0.16, STEP, 0.12, HEAD, 0.4, FLARE, 0.6, WORK, 0.9)).rears(),
            shove("scoop", p(LEAN, -0.16, SINK, 0.28, REACH, -0.06, HEAD, 0.45, FLARE, 0.2, WORK, 1), p(LEAN, 0.2, REACH, 0.32, STEP, 0.12, HEAD, 0, NECK, 0.4, FLARE, 1, WORK, 0.1), p(LEAN, 0.3, REACH, 0.18, STEP, 0.1, HEAD, -0.35, FLARE, 0.9, WORK, -0.3)).low(),
            shove("wall", p(SINK, 0.2, REACH, -0.24, HEAD, 0.35, FLARE, 1, WORK, 0.5), p(LEAN, -0.04, SINK, 0.14, REACH, 0.3, STEP, 0.32, HEAD, 0.4, FLARE, 1.2, WORK, 1), p(SINK, 0.2, REACH, 0.05, STEP, 0.3, HEAD, 0.4, FLARE, 1.1, WORK, 0.8)).forBest()),
    /** The long horn: drawn back high, thrust out level, and tossed up to come free. */
    HORN(p(LEAN, -0.05, SINK, 0.07, HEAD, 0.22, FLARE, 0.4, TAIL, 0.1),
            p(SINK, 0.18, REACH, -0.06, HEAD, 0.12, YAW, -0.35, ROLL, 0.55, FLARE, 1),
            p(LEAN, -0.08, HEAD, 0.5, NECK, 0.8, FLARE, 0.6, TAIL, 0.3),
            quick("thrust", p(LEAN, 0.06, SINK, 0.16, REACH, -0.2, HEAD, -0.12, FLARE, 0.8, TAIL, 0.35),
                    p(LEAN, -0.1, SINK, 0.06, REACH, 0.32, STEP, 0.1, HEAD, 0.5, NECK, 0.9, FLARE, 1, TAIL, 0.2),
                    p(LEAN, 0.1, REACH, 0.14, STEP, 0.05, HEAD, -0.35, NECK, 0.3, FLARE, 0.6)),
            sweep("sweep", p(LEAN, -0.04, SINK, 0.12, REACH, -0.08, SPIN, -12, HEAD, 0.4, YAW, -0.75, ROLL, -0.35, FLARE, 0.7), p(LEAN, -0.06, SINK, 0.06, REACH, 0.28, STEP, 0.08, SPIN, 14, HEAD, 0.45, YAW, 0.35, ROLL, 0.4, NECK, 0.8, FLARE, 1), p(REACH, 0.14, SPIN, 20, HEAD, 0.25, YAW, 0.75, ROLL, 0.5, FLARE, 0.7)),
            quick("hook_up", p(LEAN, -0.18, SINK, 0.2, REACH, -0.08, HEAD, 0.85, FLARE, 0.5, TAIL, 0.4), p(LEAN, 0.18, REACH, 0.3, STEP, 0.1, HEAD, 0.05, NECK, 0.5, FLARE, 1), p(LEAN, 0.32, REACH, 0.2, STEP, 0.08, HEAD, -0.55, FLARE, 1, TAIL, -0.1)).low(),
            heavy("stab_down", p(LEAN, 0.36, SINK, 0.04, REACH, -0.08, HEAD, 0.1, FLARE, 1, TAIL, -0.2), p(LEAN, -0.16, SINK, 0.12, REACH, 0.3, STEP, 0.12, HEAD, 0.72, NECK, 0.7, FLARE, 1), p(LEAN, -0.08, SINK, 0.16, REACH, 0.12, STEP, 0.08, HEAD, 0.55)).rears(),
            heavy("lance", p(LEAN, -0.06, SINK, 0.24, REACH, -0.28, HEAD, 0.45, FLARE, 1, TAIL, 0.5), p(LEAN, -0.1, SINK, 0.08, REACH, 0.34, STEP, 0.34, HEAD, 0.5, NECK, 1, FLARE, 1, TAIL, 0.4), p(LEAN, -0.02, SINK, 0.12, REACH, 0.14, STEP, 0.3, HEAD, 0.4, FLARE, 0.6)).forBest()),
    /** Tusks: scrapes the ground, dips to one side and rips upward. */
    TUSK(p(LEAN, -0.05, SINK, 0.06, HEAD, 0.28, PAW, 1, TAIL, 0.15),
            p(LEAN, -0.08, SINK, 0.2, HEAD, 0.45, ROLL, 0.2, TAIL, -0.1),
            p(LEAN, -0.08, HEAD, 0.55, NECK, 0.8, TAIL, 0.35),
            quick("rip", p(LEAN, -0.14, SINK, 0.18, REACH, -0.1, HEAD, 0.65, YAW, 0.3, ROLL, 0.5, TAIL, 0.4),
                    p(LEAN, 0.12, REACH, 0.26, STEP, 0.1, HEAD, 0.05, YAW, -0.15, ROLL, -0.25, NECK, 0.7, TAIL, 0.2),
                    p(LEAN, 0.24, REACH, 0.18, STEP, 0.08, HEAD, -0.5, YAW, -0.35, ROLL, -0.45)),
            sweep("scythe", p(SINK, 0.14, SPIN, -16, HEAD, 0.4, YAW, -0.7, ROLL, -0.3), p(LEAN, -0.02, SINK, 0.08, REACH, 0.26, STEP, 0.08, SPIN, 18, HEAD, 0.4, YAW, 0.35, ROLL, 0.35, NECK, 0.6), p(REACH, 0.12, SPIN, 26, HEAD, 0.15, YAW, 0.7, ROLL, 0.5)),
            shove("plough", p(LEAN, -0.12, SINK, 0.26, REACH, -0.22, HEAD, 0.7, PAW, 0.4, TAIL, 0.4), p(LEAN, -0.1, SINK, 0.14, REACH, 0.28, STEP, 0.34, HEAD, 0.6, NECK, 0.7, TAIL, 0.3), p(LEAN, 0.14, REACH, 0.12, STEP, 0.3, HEAD, -0.2)).low(),
            heavy("stamp", p(LEAN, 0.4, SINK, 0.03, REACH, -0.04, HEAD, -0.2, TAIL, -0.2), p(LEAN, -0.18, SINK, 0.16, REACH, 0.26, STEP, 0.12, HEAD, 0.45, NECK, 0.5), p(LEAN, -0.1, SINK, 0.2, REACH, 0.1, STEP, 0.1, HEAD, 0.35)).rears(),
            shove("throw", p(LEAN, -0.2, SINK, 0.26, REACH, 0, HEAD, 0.9, ROLL, -0.4, TAIL, 0.5), p(LEAN, 0.2, REACH, 0.3, STEP, 0.14, HEAD, 0, ROLL, 0.3, NECK, 0.6), p(LEAN, 0.42, REACH, 0.2, STEP, 0.12, HEAD, -0.7, YAW, 0.4, ROLL, 0.6)).forBest()),
    /** Great jaws: gapes as it rears, snaps shut on the foe and wrenches it. */
    JAWS(p(LEAN, -0.04, SINK, 0.09, HEAD, 0.05, JAW, 0.2, FLARE, 0.2),
            p(SINK, 0.16, REACH, -0.12, HEAD, 0.2, YAW, 0.45, JAW, 0.45, FLARE, 0.6),
            p(LEAN, -0.06, HEAD, 0.05, JAW, 0.5, NECK, 0.7, FLARE, 0.7),
            quick("snap", p(LEAN, 0.2, REACH, -0.14, HEAD, -0.45, JAW, 0.95, FLARE, 1, TAIL, 0.3),
                    p(LEAN, -0.1, REACH, 0.32, STEP, 0.08, HEAD, 0.12, JAW, 0.05, NECK, 0.85, FLARE, 0),
                    p(LEAN, -0.04, SINK, 0.1, REACH, 0.12, HEAD, 0.25, YAW, 0.45, ROLL, 0.5, NECK, 0.3)),
            quick("side_snap", p(LEAN, 0.04, SINK, 0.08, REACH, -0.1, SPIN, -10, YAW, -0.75, ROLL, -0.6, JAW, 0.9, FLARE, 0.8), p(LEAN, -0.06, REACH, 0.3, STEP, 0.08, SPIN, 8, HEAD, 0.15, YAW, 0.15, ROLL, 0.5, JAW, 0.05, NECK, 0.8), p(REACH, 0.12, SINK, 0.08, HEAD, 0.2, YAW, -0.5, ROLL, -0.4)),
            hold("ankle", p(LEAN, -0.16, SINK, 0.34, REACH, -0.16, HEAD, 0.2, JAW, 0.8, FLARE, 1, TAIL, 0.5), p(LEAN, -0.16, SINK, 0.2, REACH, 0.28, STEP, 0.24, HEAD, 0.3, ROLL, 0.6, JAW, 0.05, NECK, 0.9), p(LEAN, 0.06, SINK, 0.16, REACH, -0.02, STEP, 0.18, HEAD, 0, ROLL, 0.3)).low(),
            heavy("overbite", p(LEAN, 0.38, SINK, 0.04, REACH, -0.08, HEAD, -0.2, JAW, 1, FLARE, 1, TAIL, -0.2), p(LEAN, -0.16, SINK, 0.1, REACH, 0.3, STEP, 0.1, HEAD, 0.5, JAW, 0.05, NECK, 0.7), p(LEAN, -0.1, SINK, 0.18, REACH, 0.12, HEAD, 0.55, YAW, -0.3)).rears(),
            hold("death_roll", p(SINK, 0.16, REACH, -0.2, HEAD, -0.15, ROLL, -0.9, JAW, 1, FLARE, 1), p(LEAN, -0.08, REACH, 0.34, STEP, 0.16, HEAD, 0.15, ROLL, 0.4, JAW, 0.05, NECK, 0.9, TWIST, 0.1), p(LEAN, -0.04, SINK, 0.14, REACH, 0.06, STEP, 0.1, HEAD, 0.2, YAW, 0.5, ROLL, 1.2, TWIST, -0.14)).forBest()),
    /** The tail club: turns away, then whirls right round, and the club comes over whoever stands before it. */
    CLUB(p(LEAN, -0.03, SINK, 0.06, SPIN, 14, YAW, -0.2, TAIL, 0.3, CURL, 0.3),
            p(LEAN, -0.04, SINK, 0.16, SPIN, 48, YAW, -0.75, TAIL, 0.5, CURL, 0.7),
            p(LEAN, -0.05, HEAD, 0.15, TAIL, 0.3),
            sweep("whirl", p(LEAN, -0.06, SINK, 0.16, SPIN, -38, TWIST, 0.12, YAW, 0.6, TAIL, 0.4, CURL, -0.6),
                    p(LEAN, -0.05, SINK, 0.12, SPIN, 135, TWIST, -0.16, YAW, -0.7, TAIL, -0.4, CURL, 0.75, WORK, 1),
                    p(SINK, 0.08, SPIN, 215, TWIST, -0.08, YAW, 0.2, TAIL, -0.3, CURL, 0.4, WORK, 0.8)).up(0.08),
            heavy("hammer", p(LEAN, -0.06, SINK, 0.1, SPIN, 150, YAW, -0.8, TAIL, 0.35), p(LEAN, 0.16, SINK, 0.14, STEP, -0.36, SPIN, 176, YAW, -0.7, TAIL, -0.4, WORK, 1), p(SINK, 0.12, STEP, -0.3, SPIN, 200, YAW, -0.4, TAIL, -0.2, WORK, 0.6)).coiled(-0.04),
            sweep("low_sweep", p(LEAN, -0.04, SINK, 0.32, SPIN, -24, TWIST, 0.14, HEAD, 0.2, YAW, 0.4, TAIL, 0, CURL, -0.9, WORK, 0.5), p(LEAN, -0.04, SINK, 0.26, SPIN, 150, TWIST, -0.16, YAW, -0.6, TAIL, -0.4, CURL, 0.6, WORK, 1), p(SINK, 0.18, SPIN, 240, YAW, 0.2, TAIL, -0.4, CURL, 0.9, WORK, 0.9)).low().up(0),
            quick("feint", p(LEAN, 0.14, REACH, -0.1, HEAD, -0.3, JAW, 0.4, TAIL, 0.4, CURL, 0.4), p(LEAN, -0.1, REACH, 0.32, STEP, 0.12, HEAD, 0.55, NECK, 0.9, TAIL, 0.4, CURL, -0.4), p(REACH, 0.08, SPIN, 20, HEAD, 0.1, YAW, -0.3, TAIL, 0.3, CURL, -0.6)).up(0),
            quick("jab", p(LEAN, 0.04, SINK, 0.22, REACH, 0.14, STEP, -0.4, SPIN, 168, YAW, 0.7, TAIL, -0.1, CURL, 0.5), p(LEAN, 0.05, SINK, 0.1, REACH, -0.24, STEP, -0.3, SPIN, 184, YAW, 0.6, TAIL, -0.35, WORK, 1), p(SINK, 0.1, REACH, -0.05, SPIN, 205, YAW, 0.3, TAIL, -0.1, WORK, 0.5)),
            heavy("overhead", p(LEAN, 0.12, SINK, 0.16, REACH, -0.12, HEAD, 0.1, TAIL, -0.1, WORK, 0.4), p(LEAN, -0.26, SINK, 0.12, REACH, 0.2, STEP, 0.3, HEAD, 0.45, TAIL, 0.3, OVER, 1), p(LEAN, -0.18, SINK, 0.18, REACH, 0.12, STEP, 0.26, HEAD, 0.4, TAIL, 0.3, OVER, 0.8)),
            heavy("uppercut", p(LEAN, 0.2, SINK, 0.2, STEP, -0.3, SPIN, 150, YAW, 0.8, TAIL, -0.45, WORK, 1), p(LEAN, -0.04, SINK, 0.04, STEP, -0.3, SPIN, 180, YAW, 0.7, TAIL, -0.3, WORK, 1), p(LEAN, -0.3, STEP, -0.25, SPIN, 196, YAW, 0.5, TAIL, 0.35, WORK, 0.2)),
            sweep("comet", p(LEAN, -0.1, SINK, 0.36, SPIN, -56, TWIST, 0.16, YAW, 0.8, TAIL, 0.5, CURL, -0.8), p(LEAN, -0.02, SINK, 0.02, SPIN, 160, TWIST, -0.12, YAW, -0.7, TAIL, -0.35, CURL, 0.4, WORK, 1), p(LEAN, -0.06, SINK, 0.24, SPIN, 250, YAW, 0.3, TAIL, -0.3, CURL, 0.8, WORK, 0.8)).forBest().up(0.28)),
    /** Pincers: opened wide, clamped shut, and the foe dragged in. */
    PINCER(p(SINK, 0.1, HEAD, 0.05, WORK, -0.25),
            p(LEAN, 0.05, SINK, 0.18, REACH, -0.04, HEAD, -0.05, WORK, 0.8),
            p(LEAN, -0.05, HEAD, 0.1, NECK, 0.6, WORK, -0.8),
            hold("clamp", p(LEAN, 0.08, SINK, 0.08, REACH, -0.16, HEAD, -0.2, JAW, 0.2, WORK, -1),
                    p(LEAN, -0.08, REACH, 0.32, STEP, 0.08, HEAD, 0.15, NECK, 0.85, WORK, 1),
                    p(LEAN, 0.08, SINK, 0.1, REACH, -0.08, HEAD, 0.05, YAW, 0.2, ROLL, 0.5, WORK, 1)),
            quick("side_nip", p(SINK, 0.08, REACH, -0.1, SPIN, -26, YAW, -0.45, ROLL, -0.3, WORK, -1), p(LEAN, -0.04, REACH, 0.3, STEP, 0.08, SPIN, 14, HEAD, 0.15, YAW, 0.15, ROLL, 0.3, NECK, 0.8, WORK, 1), p(REACH, 0.06, SPIN, 26, HEAD, 0.05, YAW, 0.5, WORK, 1)),
            hold("lift", p(LEAN, -0.16, SINK, 0.26, REACH, -0.06, HEAD, 0.5, WORK, -1), p(LEAN, -0.04, SINK, 0.1, REACH, 0.32, STEP, 0.12, HEAD, 0.25, NECK, 0.7, WORK, 1), p(LEAN, 0.32, REACH, 0.12, STEP, 0.1, HEAD, -0.5, WORK, 1)).low(),
            heavy("smash", p(LEAN, 0.36, SINK, 0.04, REACH, -0.08, HEAD, -0.3, WORK, 0.9), p(LEAN, -0.16, SINK, 0.14, REACH, 0.3, STEP, 0.1, HEAD, 0.5, NECK, 0.6, WORK, 1), p(LEAN, -0.08, SINK, 0.18, REACH, 0.12, HEAD, 0.4, WORK, 0.2)).rears(),
            quick("shears", p(LEAN, 0.04, SINK, 0.2, REACH, -0.26, HEAD, 0.05, WORK, -1.2, TAIL, 0.4), p(LEAN, -0.08, SINK, 0.06, REACH, 0.34, STEP, 0.28, HEAD, 0.2, NECK, 1, WORK, 1.1), p(SINK, 0.1, REACH, 0.1, STEP, 0.24, HEAD, 0.1, WORK, -0.8)).forBest()),
    /** Hackles: a low stalk with the back bristling, and a leap onto the foe. */
    HACKLE(p(LEAN, -0.08, SINK, 0.18, HEAD, 0.05, FLARE, 0.4, TAIL, 0.25),
            p(LEAN, 0.1, SINK, 0.04, REACH, -0.14, HEAD, 0.25, JAW, 0.3, FLARE, 1.2, TAIL, 0.5),
            p(LEAN, -0.05, HEAD, 0.1, FLARE, 0.2, TAIL, 0.3),
            heavy("pounce", p(LEAN, -0.1, SINK, 0.34, REACH, -0.16, HEAD, 0, FLARE, 1, TAIL, 0.6),
                    p(LEAN, -0.12, STEP, 0.32, REACH, 0.14, HOP, 0.12, HEAD, 0.35, JAW, 0.4, NECK, 0.7, FLARE, 1, TAIL, 0.2),
                    p(LEAN, -0.1, SINK, 0.28, STEP, 0.26, REACH, 0.06, HEAD, 0.35, FLARE, 0.7)).up(0.45),
            sweep("rake", p(SINK, 0.2, REACH, -0.08, SPIN, -30, YAW, 0.3, FLARE, 0.9, TAIL, 0.4), p(LEAN, 0.06, STEP, 0.2, REACH, 0.24, SPIN, 26, HEAD, 0.2, ROLL, 0.3, FLARE, 1), p(SINK, 0.16, STEP, 0.16, SPIN, 40, HEAD, 0.15, YAW, -0.5, FLARE, 0.6)).up(0.12),
            quick("dash", p(LEAN, -0.12, SINK, 0.36, REACH, -0.24, HEAD, 0.05, FLARE, 0.2, TAIL, 0.1), p(LEAN, -0.14, SINK, 0.2, STEP, 0.38, REACH, 0.22, HEAD, 0.2, JAW, 0.5, NECK, 0.9, FLARE, 1), p(SINK, 0.24, STEP, 0.34, HEAD, 0.1, YAW, 0.4, FLARE, 1)).low().up(0),
            heavy("maul", p(LEAN, 0.42, SINK, 0.05, REACH, -0.02, HEAD, -0.2, JAW, 0.6, FLARE, 1.2), p(LEAN, -0.12, SINK, 0.12, REACH, 0.28, STEP, 0.16, HEAD, 0.4, JAW, 0.1, NECK, 0.5, FLARE, 1), p(LEAN, -0.06, SINK, 0.2, REACH, 0.1, STEP, 0.12, HEAD, 0.35, YAW, 0.4, ROLL, 0.4, FLARE, 0.6)).rears().up(0),
            heavy("sky_leap", p(LEAN, 0.1, SINK, 0.38, REACH, -0.2, HEAD, -0.2, FLARE, 1.2, TAIL, 0.7), p(LEAN, -0.22, STEP, 0.36, REACH, 0.12, HOP, 0.1, HEAD, 0.4, JAW, 0.5, NECK, 0.7, FLARE, 1.2, TAIL, 0.4), p(LEAN, -0.06, SINK, 0.36, STEP, 0.3, HEAD, 0.3, FLARE, 0.8)).forBest().up(0.7)),
    /** The hump: puts its shoulder into the foe. */
    HUMP(p(LEAN, -0.05, SINK, 0.08, HEAD, 0.22, PAW, 1),
            p(LEAN, -0.04, SINK, 0.22, SPIN, 34, HEAD, 0.4, YAW, -0.5, FLARE, 0.5),
            p(LEAN, -0.1, SPIN, 8, HEAD, 0.45, NECK, 0.6),
            shove("shoulder", p(LEAN, -0.1, SINK, 0.2, REACH, -0.18, SPIN, -18, HEAD, 0.35, YAW, 0.25, TAIL, 0.3),
                    p(LEAN, 0.04, SINK, 0.04, REACH, 0.28, STEP, 0.18, SPIN, 36, HEAD, 0.45, YAW, -0.5, NECK, 0.3, FLARE, 1),
                    p(LEAN, 0.16, REACH, 0.16, STEP, 0.14, SPIN, 22, HEAD, 0.1, YAW, -0.2, FLARE, 0.5)),
            shove("broadside", p(SINK, 0.12, REACH, -0.12, SPIN, 24, TWIST, -0.1, HEAD, 0.2, YAW, -0.3), p(LEAN, 0.02, SINK, 0.08, REACH, 0.08, STEP, 0.36, SPIN, 78, TWIST, 0.1, HEAD, 0.3, YAW, -0.8, FLARE, 1), p(SINK, 0.1, STEP, 0.26, SPIN, 60, YAW, -0.6, FLARE, 0.5)),
            quick("butt", p(LEAN, -0.08, SINK, 0.2, REACH, -0.24, HEAD, 0.5, PAW, 0.5), p(LEAN, -0.1, SINK, 0.05, REACH, 0.34, STEP, 0.16, HEAD, 0.6, NECK, 0.8, FLARE, 0.6), p(LEAN, 0.14, REACH, 0.14, STEP, 0.12, HEAD, -0.15)).low(),
            heavy("fall_on", p(LEAN, 0.4, SINK, 0.03, REACH, -0.02, HEAD, -0.15, FLARE, 0.6), p(LEAN, -0.18, SINK, 0.24, REACH, 0.28, STEP, 0.16, HEAD, 0.3, FLARE, 1), p(LEAN, -0.1, SINK, 0.26, REACH, 0.12, STEP, 0.14, HEAD, 0.3)).rears(),
            heavy("breaker", p(LEAN, -0.1, SINK, 0.28, REACH, -0.28, SPIN, -30, HEAD, 0.4, YAW, 0.4, TAIL, 0.4), p(LEAN, 0.1, SINK, 0.02, REACH, 0.3, STEP, 0.34, SPIN, 50, HEAD, 0.4, YAW, -0.6, FLARE, 1.2), p(LEAN, 0.26, REACH, 0.14, STEP, 0.3, SPIN, 64, HEAD, -0.1, YAW, -0.5, FLARE, 0.8)).forBest()),
    /** The crest: stands proud with it up, pecks down as quick as a bird and is off to the side again. */
    CREST(p(LEAN, 0.06, HEAD, -0.08, FLARE, 0.5, TAIL, 0.15),
            p(LEAN, 0.14, SINK, 0.06, REACH, -0.22, SPIN, -14, HEAD, -0.15, YAW, 0.25, FLARE, 1.1),
            p(LEAN, -0.08, HEAD, 0.3, NECK, 0.8, FLARE, -0.8, TAIL, 0.1),
            quick("peck", p(LEAN, 0.2, REACH, -0.12, HEAD, -0.4, FLARE, 1.1, TAIL, 0.35),
                    p(LEAN, -0.12, REACH, 0.32, STEP, 0.08, HEAD, 0.6, NECK, 0.9, JAW, 0.1, FLARE, 0.1),
                    p(LEAN, 0.05, STEP, 0.04, SPIN, 24, HEAD, 0, YAW, -0.4, FLARE, 1)),
            quick("whip", p(LEAN, 0.08, REACH, -0.08, SPIN, -10, HEAD, -0.1, YAW, -0.8, ROLL, -0.3, FLARE, 1), p(LEAN, -0.06, REACH, 0.3, STEP, 0.06, SPIN, 10, HEAD, 0.25, YAW, 0.25, ROLL, 0.4, NECK, 0.9, FLARE, 0.3), p(REACH, 0.06, SPIN, 18, HEAD, 0, YAW, 0.8, ROLL, 0.3, FLARE, 1)),
            quick("dart", p(LEAN, -0.06, SINK, 0.22, REACH, -0.2, HEAD, 0.05, FLARE, -0.8, TAIL, 0.3), p(LEAN, -0.1, SINK, 0.06, REACH, 0.32, STEP, 0.3, HEAD, 0.25, NECK, 1, FLARE, -0.8), p(LEAN, 0.12, STEP, 0.16, REACH, -0.1, HEAD, -0.2, FLARE, 1.1)).low(),
            shove("kick", p(LEAN, 0.2, SINK, 0.22, REACH, -0.1, HEAD, -0.2, FLARE, 1), p(LEAN, 0.36, REACH, 0.28, STEP, 0.2, HOP, 0.1, HEAD, -0.1, FLARE, 1.1), p(LEAN, 0.04, SINK, 0.16, STEP, 0.16, HEAD, 0.1, FLARE, 0.6)).rears().up(0.3),
            sweep("wheel", p(LEAN, 0.06, SINK, 0.18, SPIN, -40, TWIST, 0.1, YAW, 0.5, FLARE, 1.1, TAIL, 0.3), p(LEAN, -0.1, REACH, 0.3, STEP, 0.12, SPIN, 360, HEAD, 0.5, NECK, 0.9, FLARE, 0.4), p(LEAN, 0.08, STEP, 0.06, SPIN, 384, HEAD, -0.1, YAW, -0.4, FLARE, 1.1)).forBest().up(0.16).coiled(-0.12)),
    /** Quills on the hips: turns its flank, sets them rattling, and flicks them off with a jerk of the hips. */
    QUILL(p(SINK, 0.05, SPIN, 12, YAW, -0.2, FLARE, 0.3),
            p(SINK, 0.14, SPIN, 52, YAW, -0.55, FLARE, 1.1, TAIL, 0.3),
            p(HEAD, 0.1, FLARE, -0.4),
            blow("flick", p(LEAN, -0.18, SINK, 0.1, SPIN, 46, TWIST, -0.1, HEAD, -0.1, YAW, -0.75, FLARE, 1.1, TAIL, 0.3, CURL, 0.3),
                    p(LEAN, -0.22, SINK, 0.05, SPIN, -24, TWIST, 0.12, HEAD, 0.05, YAW, 0.4, FLARE, -0.4, TAIL, 0.6, CURL, -0.5),
                    p(LEAN, -0.04, SINK, 0.08, SPIN, -8, YAW, 0.15, FLARE, -0.2)),
            blow("fan", p(LEAN, -0.24, SINK, 0.12, SPIN, 150, YAW, -0.9, FLARE, 1.2, TAIL, 0.2), p(LEAN, -0.34, SINK, 0.08, SPIN, 178, YAW, -0.8, FLARE, -0.5, TAIL, 0.7), p(LEAN, -0.1, SINK, 0.08, SPIN, 196, YAW, -0.5, FLARE, -0.2)),
            blow("bristle", p(LEAN, 0.1, SINK, 0.16, REACH, -0.12, HEAD, 0.35, FLARE, 1.2), p(LEAN, -0.36, SINK, 0.1, REACH, 0.06, HEAD, -0.25, FLARE, -0.6, TAIL, 0.7), p(LEAN, -0.1, SINK, 0.12, HEAD, 0.1, FLARE, -0.3)).low(),
            blow("whirl_shot", p(SINK, 0.2, SPIN, -40, TWIST, 0.12, YAW, 0.5, FLARE, 1.2), p(LEAN, -0.16, SPIN, 330, TWIST, -0.14, YAW, 0.4, FLARE, -0.5, TAIL, 0.5), p(SINK, 0.1, SPIN, 370, YAW, -0.2, FLARE, -0.2)).forBest().coiled(-0.12)),
    /** The throat sac: fills as the head goes back, and is spat empty. */
    SAC(p(SINK, 0.04, HEAD, -0.05, FLARE, 0.25),
            p(SINK, 0.18, REACH, -0.1, HEAD, 0.25, YAW, 0.45, FLARE, 0.4),
            p(HEAD, 0.1),
            blow("spit", p(LEAN, 0.18, REACH, -0.12, HEAD, -0.5, JAW, 0.05, FLARE, 1, TAIL, 0.2),
                    p(LEAN, -0.08, REACH, 0.16, HEAD, 0.05, JAW, 0.85, NECK, 0.6, FLARE, -0.5),
                    p(REACH, 0.05, SINK, 0.06, HEAD, 0.3, JAW, 0.3, FLARE, -0.3)),
            blow("sling", p(LEAN, 0.06, REACH, -0.08, SPIN, -14, HEAD, -0.2, YAW, -0.8, FLARE, 1), p(LEAN, -0.04, REACH, 0.14, SPIN, 8, HEAD, 0, YAW, 0.1, ROLL, 0.3, JAW, 0.85, NECK, 0.7, FLARE, -0.5), p(SPIN, 14, HEAD, 0.15, YAW, 0.5, JAW, 0.3, FLARE, -0.3)),
            blow("lob", p(LEAN, 0.3, SINK, 0.12, REACH, -0.08, HEAD, 0.2, FLARE, 1.1), p(LEAN, 0.26, SINK, 0.02, REACH, 0.1, HEAD, -0.35, JAW, 0.9, NECK, 0.2, FLARE, -0.5), p(LEAN, 0.06, SINK, 0.08, HEAD, 0.2, JAW, 0.2, FLARE, -0.3)).rears(),
            blow("squirt", p(LEAN, -0.1, SINK, 0.24, REACH, -0.14, HEAD, 0.2, FLARE, 1, TAIL, 0.3), p(LEAN, -0.08, SINK, 0.18, REACH, 0.2, HEAD, -0.05, JAW, 0.7, NECK, 1, FLARE, -0.4), p(SINK, 0.2, REACH, 0.04, HEAD, 0.15, JAW, 0.2, FLARE, -0.2)).low()),
    /** The trunk: takes aim, very still, and is thrown back by its shot. */
    TRUNK(p(SINK, 0.05, HEAD, 0.05, WORK, 0),
            p(SINK, 0.18, REACH, -0.1, HEAD, 0.2, YAW, 0.4, WORK, -1),
            p(HEAD, 0.1, WORK, -0.5),
            blow("aim", p(LEAN, -0.02, SINK, 0.18, HEAD, 0, NECK, 0.3, WORK, 1, TAIL, -0.1),
                    p(LEAN, 0.1, SINK, 0.12, REACH, -0.14, HEAD, -0.22, NECK, 0.2, WORK, 0.9, TAIL, 0.3),
                    p(LEAN, 0.05, SINK, 0.06, REACH, -0.08, HEAD, -0.15, WORK, -0.8)),
            blow("crack", p(LEAN, 0.1, REACH, -0.08, HEAD, -0.3, YAW, -0.3, WORK, -1), p(LEAN, -0.08, REACH, 0.1, HEAD, 0, NECK, 0.4, WORK, 1), p(LEAN, 0.04, HEAD, 0.2, YAW, 0.3, WORK, 0.2)),
            blow("howitzer", p(LEAN, 0.22, SINK, 0.18, REACH, -0.06, HEAD, -0.1, WORK, 0.9), p(LEAN, 0.3, SINK, 0.24, REACH, -0.16, HEAD, -0.3, WORK, 1, TAIL, 0.3), p(LEAN, 0.08, SINK, 0.1, REACH, -0.06, HEAD, 0, WORK, -0.4)).rears(),
            blow("prone", p(LEAN, -0.14, SINK, 0.34, HEAD, -0.1, NECK, 0.8, WORK, 1, TAIL, 0.2), p(LEAN, -0.04, SINK, 0.34, REACH, -0.16, HEAD, -0.25, NECK, 0.6, WORK, 0.9), p(LEAN, -0.08, SINK, 0.28, REACH, -0.06, HEAD, 0, WORK, 0.3)).low()),
    /** Vents on the back: bows down until they point at the foe, and shakes with the blast. */
    VENT(p(LEAN, -0.06, SINK, 0.06, HEAD, -0.05, FLARE, 0.2),
            p(LEAN, -0.1, SINK, 0.22, REACH, -0.08, HEAD, 0.25, YAW, 0.3, FLARE, 0.5),
            p(HEAD, 0.1),
            blow("bow", p(LEAN, -0.34, SINK, 0.14, REACH, 0.04, HEAD, -0.3, FLARE, 1, TAIL, 0.5),
                    p(LEAN, -0.4, SINK, 0.24, REACH, -0.1, HEAD, -0.35, JAW, 0.25, FLARE, -0.6, TAIL, 0.3),
                    p(LEAN, -0.12, SINK, 0.1, REACH, -0.05, HEAD, 0.05, FLARE, -0.2)),
            blow("squat", p(LEAN, -0.06, SINK, 0.36, HEAD, 0.2, FLARE, 1.2, TAIL, 0.2), p(LEAN, -0.3, SINK, 0.1, REACH, 0.02, HEAD, -0.3, JAW, 0.3, FLARE, -0.6, TAIL, 0.6), p(LEAN, -0.08, SINK, 0.16, HEAD, 0.1, FLARE, -0.2)).low(),
            blow("side_blast", p(LEAN, -0.14, SINK, 0.14, SPIN, 44, YAW, -0.7, FLARE, 1.1), p(LEAN, -0.22, SINK, 0.2, REACH, -0.06, SPIN, 30, TWIST, 0.1, YAW, -0.5, JAW, 0.2, FLARE, -0.6), p(LEAN, -0.06, SINK, 0.1, SPIN, 16, YAW, -0.2, FLARE, -0.2))),
    /** Blades or claws on its arms: held before it, and swung from the shoulder, with the whole body behind them. */
    BLADE(p(LEAN, 0.02, SINK, 0.08, SPIN, -10, HEAD, 0.05, ARMS, 1.05, SWAY, 0.22, ELBOW, 0.35, WIDE, 0.15),
            p(LEAN, 0.04, SINK, 0.16, REACH, -0.06, HEAD, 0.15, ARMS, 1.6, ELBOW, 0.75, WIDE, -0.35),
            p(LEAN, -0.1, HEAD, 0.15, ARMS, 0.7, ELBOW, 0.5, WIDE, 0.5),
            quick("cut", p(LEAN, 0.06, SINK, 0.12, REACH, -0.12, SPIN, -34, TWIST, -0.08, HEAD, 0.05, ARMS, 1.5, SWAY, -0.65, ELBOW, 0.5, WIDE, 1.1),
                    p(LEAN, -0.08, SINK, 0.08, REACH, 0.2, STEP, 0.14, SPIN, 20, TWIST, 0.08, HEAD, 0.1, ARMS, 1.35, SWAY, 0.15, ELBOW, -0.85, WIDE, 0.25),
                    p(LEAN, -0.06, SINK, 0.12, REACH, 0.12, STEP, 0.1, SPIN, 42, TWIST, 0.1, ARMS, 0.9, SWAY, 0.5, ELBOW, -0.5, WIDE, 0.7)),
            quick("lunge", p(SINK, 0.2, REACH, -0.22, SPIN, 10, HEAD, 0.05, ARMS, 0.35, SWAY, -0.3, ELBOW, 1.1, WIDE, -0.05),
                    p(LEAN, -0.12, SINK, 0.14, REACH, 0.3, STEP, 0.24, HEAD, 0.15, ARMS, 1.4, SWAY, 0.12, ELBOW, -1, WIDE, -0.2),
                    p(SINK, 0.16, REACH, 0.12, STEP, 0.18, ARMS, 1.1, ELBOW, -0.2)).low(),
            quick("high_cut", p(LEAN, 0.22, REACH, -0.08, HEAD, -0.15, ARMS, 2.6, SWAY, 0.3, ELBOW, 0.7, WIDE, 0.2),
                    p(LEAN, -0.12, SINK, 0.1, REACH, 0.22, STEP, 0.14, HEAD, 0.2, ARMS, 1.15, SWAY, 0.1, ELBOW, -0.8),
                    p(LEAN, -0.12, SINK, 0.18, REACH, 0.12, STEP, 0.1, HEAD, 0.25, ARMS, 0.45, ELBOW, -0.6)),
            quick("rising_cut", p(LEAN, -0.12, SINK, 0.24, REACH, -0.12, HEAD, 0.2, ARMS, -0.3, SWAY, -0.2, ELBOW, 0.3, WIDE, 0.4),
                    p(LEAN, 0.1, SINK, 0.04, REACH, 0.24, STEP, 0.14, HEAD, -0.05, ARMS, 1.5, SWAY, 0.2, ELBOW, -0.8),
                    p(LEAN, 0.2, REACH, 0.14, STEP, 0.1, HEAD, -0.2, ARMS, 2.4, SWAY, 0.3, ELBOW, -0.3)).low(),
            sweep("wide_cut", p(SINK, 0.2, REACH, -0.1, SPIN, -62, TWIST, -0.12, YAW, 0.4, ARMS, 1.4, SWAY, -0.4, ELBOW, -0.2, WIDE, 1.5),
                    p(LEAN, -0.06, SINK, 0.14, REACH, 0.22, STEP, 0.12, SPIN, 36, TWIST, 0.12, ARMS, 1.35, SWAY, 0.2, ELBOW, -1, WIDE, 0.9),
                    p(SINK, 0.16, REACH, 0.08, STEP, 0.08, SPIN, 70, YAW, -0.4, ARMS, 1.1, SWAY, 0.4, ELBOW, -0.7, WIDE, 1.2)),
            heavy("cleave", p(LEAN, 0.38, SINK, 0.03, REACH, -0.08, HEAD, -0.25, JAW, 0.3, ARMS, 2.8, ELBOW, 0.6, WIDE, 0.05),
                    p(LEAN, -0.2, SINK, 0.18, REACH, 0.26, STEP, 0.18, HEAD, 0.25, ARMS, 1.05, ELBOW, -0.85),
                    p(LEAN, -0.22, SINK, 0.26, REACH, 0.14, STEP, 0.16, HEAD, 0.3, ARMS, 0.35, ELBOW, -0.7)).rears(),
            shove("elbows", p(LEAN, 0.08, SINK, 0.2, REACH, -0.2, HEAD, 0.2, ARMS, 1.2, ELBOW, 1.2, WIDE, -0.1), p(LEAN, -0.04, REACH, 0.32, STEP, 0.24, HEAD, 0.25, ARMS, 1.6, ELBOW, 0.2), p(LEAN, 0.04, SINK, 0.1, STEP, 0.18, ARMS, 1.3, ELBOW, 0.4)),
            heavy("falling_cross", p(LEAN, 0.14, SINK, 0.34, REACH, -0.14, HEAD, -0.2, ARMS, 2.7, ELBOW, 0.4, WIDE, 0.8), p(LEAN, -0.22, STEP, 0.34, SINK, 0.1, REACH, 0.14, HEAD, 0.3, ARMS, 1.1, ELBOW, -0.8, WIDE, -0.35), p(LEAN, -0.16, SINK, 0.32, STEP, 0.3, HEAD, 0.3, ARMS, 0.4, ELBOW, -0.5, WIDE, 0.6)).forBest().up(0.4));

    /** What anyone with a body can do, whatever part it fights with: front feet, hind feet, and its whole weight. */
    static final List<FightBlow> BODILY = List.of(
            shove("stomp", p(LEAN, 0.5, SINK, 0.02, REACH, -0.02, HEAD, 0, FEET, 1, TAIL, 0.25), p(LEAN, -0.12, SINK, 0.16, REACH, 0.24, STEP, 0.26, HEAD, -0.05, FEET, 0), p(LEAN, -0.06, SINK, 0.2, REACH, 0.1, STEP, 0.22, HEAD, 0.15)).rears(),
            shove("back_kick", p(LEAN, -0.1, SINK, 0.2, REACH, 0.12, SPIN, 160, YAW, 0.8, TAIL, 0.3), p(LEAN, -0.34, SINK, 0, REACH, -0.1, STEP, 0.14, SPIN, 180, HEAD, 0.2, YAW, 0.7, TAIL, 0.5, KICK, 1), p(LEAN, -0.12, SINK, 0.08, SPIN, 200, YAW, 0.4, TAIL, 0.3, KICK, 0.2)),
            shove("barge", p(SINK, 0.18, REACH, -0.24, SPIN, 30, HEAD, 0.3, YAW, -0.3), p(LEAN, 0.02, SINK, 0.08, REACH, 0, STEP, 0.4, SPIN, 82, TWIST, 0.1, HEAD, 0.2, YAW, -0.7), p(SINK, 0.1, STEP, 0.32, SPIN, 60, YAW, -0.5)).low());

    final FightPose ready, guard, charge;
    /** The ways it strikes or shoots with this part, the plainest first. */
    final List<FightBlow> blows;

    FightStyle(FightPose ready, FightPose guard, FightPose charge, FightBlow... blows) {
        this.ready = ready.with(ON, 1);
        this.guard = guard.with(ON, 1);
        this.charge = charge.with(ON, 1);
        this.blows = List.of(blows);
    }

    /** A shot. The others are blows, by what they do. */
    private static FightBlow blow(String id, FightPose coil, FightPose hit, FightPose follow) {
        return FightBlow.of(id, null, coil, hit, follow);
    }

    private static FightBlow quick(String id, FightPose coil, FightPose hit, FightPose follow) {
        return FightBlow.of(id, BlowKind.QUICK, coil, hit, follow);
    }

    private static FightBlow sweep(String id, FightPose coil, FightPose hit, FightPose follow) {
        return FightBlow.of(id, BlowKind.SWEEP, coil, hit, follow);
    }

    private static FightBlow heavy(String id, FightPose coil, FightPose hit, FightPose follow) {
        return FightBlow.of(id, BlowKind.HEAVY, coil, hit, follow);
    }

    private static FightBlow shove(String id, FightPose coil, FightPose hit, FightPose follow) {
        return FightBlow.of(id, BlowKind.SHOVE, coil, hit, follow);
    }

    private static FightBlow hold(String id, FightPose coil, FightPose hit, FightPose follow) {
        return FightBlow.of(id, BlowKind.HOLD, coil, hit, follow);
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
     * @param grand   whether it knows the great blows of its parts
     * @param accent  what the land it comes from lends its moves
     */
    public record Kit(FightStyle stance, List<FightStyle> strikes, List<FightStyle> shots, double bold, boolean grand, FightAccent accent) {
        /** The blows, or the shots, it knows. */
        List<FightBlow> knows(boolean shoots) {
            List<FightBlow> own = (shoots ? shots : strikes).stream().flatMap(s -> s.blows.stream()).filter(b -> grand || !b.grand()).toList();
            if (shoots) return own;
            // A part whose own blows already include a stamp or a barge doesn't get a second, plainer one.
            boolean stamps = has(own, "stamp", "fall_on"), barges = has(own, "broadside", "shoulder");
            return java.util.stream.Stream.concat(own.stream(), BODILY.stream().filter(b -> !(stamps && b.id().equals("stomp") || barges && b.id().equals("barge")))).toList();
        }

        /** The kinds of blow it can choose from. */
        public Set<BlowKind> kinds() {
            Set<BlowKind> out = EnumSet.noneOf(BlowKind.class);
            for (FightBlow b : knows(false)) if (b.kind() != null) out.add(b.kind());
            return out;
        }

        /** What one of its blows does, by its name; null for a shot or one it hasn't. */
        public @Nullable BlowKind kind(String blow) {
            return knows(false).stream().filter(b -> b.id().equals(blow)).map(FightBlow::kind).findFirst().orElse(null);
        }

        private static boolean has(List<FightBlow> blows, String... ids) {
            return blows.stream().anyMatch(b -> List.of(ids).contains(b.id()));
        }
    }

    /** The tier from which a troop knows the great blows. */
    private static final int GRAND = 4;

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
        return new Kit(stance, List.copyOf(strikes), List.copyOf(shots), 0.85 + 0.05 * t.tier() + (grand ? 0.1 : 0), grand || t.tier() >= GRAND, FightAccent.of(t.lands()));
    }

    /**
     * How a body that is no troop fights: with the parts it has, whatever they are, up to three of them, and with its jaws if it has nothing else.
     *
     * @param tier how well it fights, 1 to 6
     * @param made the kind of weapon it wears, which it then fights with before anything else; null for none
     */
    public static Kit of(dev.primordia.core.genome.Genome body, int tier, @Nullable dev.primordia.core.weapon.Piece.Family made) {
        Set<FightStyle> has = java.util.EnumSet.noneOf(FightStyle.class);
        for (dev.primordia.core.genome.PartPlacement p : body.parts()) {
            FightStyle s = grown(p.partId());
            if (s != null) has.add(s);
        }
        List<FightStyle> strikes = new ArrayList<>(has.stream().sorted(java.util.Comparator.comparingInt(OWN::indexOf)).limit(3).toList());
        FightStyle with = made == null ? null : switch (made) {
            case CLAW -> BLADE;
            case TAIL -> CLUB;
            case JAW -> JAWS;
            case SHOOTER -> null;
        };
        if (with != null) strikes = List.of(with); // that is what it is there for
        if (strikes.isEmpty()) strikes = List.of(BITE);
        return new Kit(strikes.getFirst(), List.copyOf(strikes), List.of(), 0.9 + 0.05 * tier, tier >= GRAND, FightAccent.NONE);
    }

    /** How well a tribe's people fight, of 1 to 6: they know every blow but the great ones. */
    private static final int TRIBE_TIER = 3;

    /**
     * How one of a tribe's people fights: with the weapon it holds, or else with the parts it has. A tool is swung by the arms, or by the
     * head of a body that carries it in its jaws, which stay shut.
     */
    public static Kit of(dev.primordia.core.genome.Genome body, @Nullable dev.primordia.core.tribe.Weapon held) {
        Kit own = of(body, TRIBE_TIER, null);
        if (held == null) return own;
        FightStyle with = body.parts().stream().anyMatch(p -> grown(p.partId()) == BLADE) ? BLADE : held == dev.primordia.core.tribe.Weapon.SPEAR ? HORN : TUSK;
        return new Kit(with, List.of(with), List.of(), own.bold(), false, own.accent());
    }

    /** What a body fights with first, of all it has. */
    private static final List<FightStyle> OWN = List.of(BLADE, HORN, TUSK, CLUB, HACKLE, CREST, JAWS, HUMP, BITE);

    /** What a body part, by its id, is fought with. Null for one that is no weapon. */
    private static FightStyle grown(String id) {
        String part = id.substring(id.indexOf(':') + 1);
        if (part.equals("warden_horns")) return null; // they listen
        for (String[] of : PARTS) for (int i = 1; i < of.length; i++) if (part.contains(of[i])) return valueOf(of[0]);
        return null;
    }

    /** The parts each way of fighting is made with, by what their ids have in them. */
    private static final String[][] PARTS = {{"BLADE", "arm_"}, {"CLUB", "tail_club", "tail_spikes", "tail_blade", "bee_stinger"}, {"TUSK", "tusks", "horns_ram", "horns_goat", "detail_antlers"},
            {"HORN", "horn", "snout_barb", "head_casque"}, {"HACKLE", "talon", "leg_prowler"}, {"CREST", "beak", "proboscis"},
            {"JAWS", "fangs", "crusher", "mandibles", "abyssal_jaws", "grinder", "lithic_maw"}, {"HUMP", "torso_hump", "body_shell", "torso_shell", "leg_pillar"}};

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
