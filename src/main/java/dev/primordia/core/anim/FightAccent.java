package dev.primordia.core.anim;

import java.util.Set;

import static dev.primordia.core.anim.FightPose.Ch.*;

/** What the land a troop comes from lends its moves: how it holds itself between them, how it draws back, and how it cheers. */
public enum FightAccent {
    NONE(FightPose.NONE, 0, FightBlow.Suits.ANY, 0),
    /** Low and still, and then all at once. */
    DESERT(FightPose.of(SINK, 0.05, REACH, -0.03), 0.06, FightBlow.Suits.LOW, 1),
    /** Down in the reeds, head swinging. */
    SWAMP(FightPose.of(SINK, 0.08, HEAD, 0.06, ROLL, 0.12), 0.03, FightBlow.Suits.LOW, 2),
    /** Heavy, with its whole weight. */
    SNOW(FightPose.of(LEAN, -0.04, SINK, 0.03, HEAD, 0.08), -0.05, FightBlow.Suits.REARS, 3),
    /** Upright, as on parade. */
    PLAINS(FightPose.of(LEAN, 0.05, HEAD, -0.05), 0, FightBlow.Suits.ANY, 4),
    /** Side-on, from behind a tree. */
    FOREST(FightPose.of(SPIN, 10, YAW, -0.17, SINK, 0.03), 0.02, FightBlow.Suits.ANY, 5),
    /** Head down, looking for trouble. */
    BADLANDS(FightPose.of(LEAN, -0.06, HEAD, 0.12, REACH, 0.03), -0.06, FightBlow.Suits.LOW, 3),
    /** On its toes. */
    SAVANNA(FightPose.of(LEAN, 0.04, TAIL, 0.15, REACH, 0.02), -0.04, FightBlow.Suits.ANY, 0),
    /** Weaving from side to side. */
    JUNGLE(FightPose.of(TWIST, 0.05, YAW, 0.12, SINK, 0.04), 0.04, FightBlow.Suits.REARS, 5),
    /** Rolling with the swell. */
    COAST(FightPose.of(ROLL, 0.1, TWIST, -0.04, HEAD, 0.03), 0, FightBlow.Suits.LOW, 2),
    /** Leaning back against the slope. */
    HILLS(FightPose.of(LEAN, 0.08, REACH, -0.04), -0.02, FightBlow.Suits.REARS, 1);

    final FightPose holds;
    /** More or less of a wind-up spent drawing back. */
    final double coiled;
    final FightBlow.Suits likes;
    /** The cheer most of its troops give, of {@link FightGestures#CHEERS}. */
    final int cheer;

    FightAccent(FightPose holds, double coiled, FightBlow.Suits likes, int cheer) {
        this.holds = holds;
        this.coiled = coiled;
        this.likes = likes;
        this.cheer = cheer;
    }

    /** Of a troop's lands. One of many lands has none of them in particular. */
    static FightAccent of(Set<String> lands) {
        if (lands.size() != 1) return NONE;
        String l = lands.iterator().next();
        for (FightAccent a : values()) if (a.name().equalsIgnoreCase(l)) return a;
        return NONE;
    }
}
