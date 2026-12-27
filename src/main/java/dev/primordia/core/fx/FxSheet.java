package dev.primordia.core.fx;

import java.util.List;

/** The drawn sheets effects are made of ({@code textures/fx}, by {@code tools/art/make_apex_fx.py}): frames side by side, in the order they are drawn. */
public enum FxSheet {
    CROWN("crown", 9, false, Dye.GROUND), WAVE("wave", 6, false, Dye.GROUND), RIPPLE("ripple", 1, false, Dye.GROUND), CRACK("crack", 1, false, Dye.EARTH, Dye.CLAY, Dye.SAND, Dye.DUST, Dye.FIRE),
    SPIRAL("spiral", 1, false, Dye.SAND, Dye.DUST, Dye.WATER), SPLAT("splat", 4, false, Dye.GROUND), BLOB("blob", 4, false, Dye.GROUND), LEAF("leaf", 8, false, Dye.LEAVES), ROOT("root", 4, false, Dye.WOOD),
    MIRE_SHADOW("mire_shadow", 1, false), TONGUE("tongue", 1, false), SLIME("slime", 1, false), DROOL("drool", 4, false), FLAKE("flake", 4, false),
    EMBER("ember", 4, false), CAP("cap", 2, false), PLUME("plume", 1, false),
    MIST("mist", 8, true, Dye.GROUND), GAS("gas", 8, true), BUBBLE("bubble", 8, true), BUBBLE_POP("bubble_pop", 7, true),
    SLASH("slash", 1, true, Dye.LIGHT), CLAWS("claws", 1, true, Dye.LIGHT), GLOW("glow", 2, true, Dye.LIGHT), EYES("eyes", 2, true),
    FLAME("flame", 8, true, Dye.FIRE, Dye.SOUL), HAND("hand", 3, true), BEAM("beam", 1, true, Dye.GOLD, Dye.SOUL, Dye.GREEN), RAY("ray", 1, true), MAMMOTH("mammoth", 4, true), MAMMOTH_FRONT("mammoth_front", 4, true);

    private final String file;
    public final int frames;
    /** Seen through, so it hides nothing behind it. */
    public final boolean soft;
    /** The colours it comes in, or none if it has only its own. */
    public final List<Dye> dyes;

    FxSheet(String file, int frames, boolean soft, Dye... dyes) {
        this.file = file;
        this.frames = frames;
        this.soft = soft;
        this.dyes = List.of(dyes);
    }

    /** Its file's name in this colour; one it doesn't come in gives its first. */
    public String file(Dye dye) { return dyes.isEmpty() ? file : file + (dyes.contains(dye) ? dye : dyes.get(0)).file; }
}
