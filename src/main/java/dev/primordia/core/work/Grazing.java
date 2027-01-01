package dev.primordia.core.work;

/**
 * A grazing mouth eating what grows on the ground (docs/body-work.md). It keeps a body alive and no more: real food fills faster and lasts.
 *
 * @param pos   the block that is eaten, as one number
 * @param since the game tick it was begun on
 * @param last  the tick of the last click: a held button clicks every four
 */
public record Grazing(long pos, long since, long last) {
    /** How long a mouthful takes: as long as eating. */
    public static final int TICKS = 32;
    /** What a mouthful gives. */
    public static final int FOOD = 1;
    public static final float SATURATION = 0.1f;
    /** Minecraft counts saturation as food times this times two. */
    public static final float MODIFIER = SATURATION / (2 * FOOD);
    /** Ticks between two clicks after which the button was let go. */
    public static final int LET_GO = 10;

    /** After one more click on a block: the same mouthful, or a new one for another block or after a pause. */
    public static Grazing click(Grazing was, long pos, long now) {
        return was == null || was.pos != pos || now < was.last || now - was.last > LET_GO ? new Grazing(pos, now, now) : new Grazing(pos, was.since, now);
    }

    public boolean done() { return last - since >= TICKS; }
}
