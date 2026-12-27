package dev.primordia.core.fx;

/** The drawn sheets effects are made of ({@code textures/fx}, by {@code tools/art/make_apex_fx.py}): frames side by side, in the order they are drawn. */
public enum FxSheet {
    MUD_CROWN("mud_crown", 9), MUD_WAVE("mud_wave", 6), MUD_RIPPLE("mud_ripple", 1, true), MUD_SPLAT("mud_splat", 4), MUD_BLOB("mud_blob", 4),
    MIRE_SHADOW("mire_shadow", 1), TONGUE("tongue", 1), SLIME("slime", 1), DROOL("drool", 4),
    MUD_MIST("mud_mist", 8, true), GAS("gas", 8, true), BUBBLE("bubble", 8, true), BUBBLE_POP("bubble_pop", 7, true);

    public final String file;
    public final int frames;
    /** Seen through, so it hides nothing behind it. */
    public final boolean soft;

    FxSheet(String file, int frames) { this(file, frames, false); }

    FxSheet(String file, int frames, boolean soft) {
        this.file = file;
        this.frames = frames;
        this.soft = soft;
    }
}
