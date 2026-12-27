package dev.primordia.core.anim;

/**
 * What a body is busy with, for animation only. The server sets it on creatures (a synced byte); jobs, the Totem and
 * other stage code pick one, and the renderer blends toward its pose. Ids are saved nowhere, but they are sent as a
 * byte, so append new values rather than reorder.
 */
public enum Activity {
    /** Free: walking, standing, the usual idles. */
    NONE,
    /** Working a job: a rhythmic forward chop or peck (builders, gatherers, later tribe crafts). */
    WORK,
    /** Celebrating: hops, head up, happy eyes and a fast tail wag (befriending, founding, feasts at the Totem). */
    CELEBRATE,
    /** Resting: lies down with eyes shut and slow breaths (told to stay, sleeping). */
    REST,
    /** Fishing with a spear: leans over the water, waits, and stabs. */
    FISH,
    /** A catch: the stab that lands, and the fish held up. */
    CATCH,
    /** Bent over a crop or a bush: plucks and puts it over the shoulder. */
    HARVEST,
    /** Hammering at a block. */
    HAMMER,
    /** Swinging at a tree or a rock face from the side. */
    HEW;

    public static Activity of(int id) {
        Activity[] v = values();
        return id >= 0 && id < v.length ? v[id] : NONE;
    }
}
