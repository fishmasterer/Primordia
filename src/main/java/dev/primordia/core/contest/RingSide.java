package dev.primordia.core.contest;

/**
 * The colours the sides of a colosseum's fight wear, the same on the bodies, over their heads and in the list before the fight. The player's own
 * side is always the first, so whoever plays learns one colour and not a new one each round.
 */
public enum RingSide {
    NONE(0),
    /** The player's own side. */
    BLUE(0x3D9BFF),
    RED(0xF0483E),
    YELLOW(0xF5C52B),
    PINK(0xF06CDC),
    /** Everybody for themselves, as in practice. */
    ALONE(0xFF8A3C);

    public final int rgb;

    RingSide(int rgb) { this.rgb = rgb; }

    /** The number a fighter's colour is told to the players' games by; {@link #of(int)} turns it back. */
    public int number() { return ordinal(); }

    public static RingSide of(int number) { return number > 0 && number < values().length ? values()[number] : NONE; }

    /** What side {@code side} of a match wears, when the player is on {@code mine}. */
    public static RingSide of(int side, int mine) { return side == mine ? BLUE : values()[RED.ordinal() + (side < mine ? side : side - 1) % 3]; }

    /** Whether this is the player's own side, which gets a mark of its own beside the colour, for those who can't tell the colours apart. */
    public boolean ours() { return this == BLUE; }

    public String key() { return name().toLowerCase(java.util.Locale.ROOT); }
}
