package dev.primordia.core.fx;

import java.util.Locale;

/** What an effect is made of. Sheets that come in several colours are drawn once for each ({@code tools/art/make_apex_fx.py}). */
public enum Dye {
    MUD, EARTH, CLAY, SAND, SNOW, DUST, WATER, MAGMA, ASH,
    LEAF, RED_LEAF, STRAW, FEATHER,
    ROOT, VINE, ICE,
    STEEL, GOLD, SOUL, BLOOD, GREEN, FIRE;

    static final Dye[] GROUND = {MUD, EARTH, CLAY, SAND, SNOW, DUST, WATER, MAGMA, ASH}, LEAVES = {LEAF, RED_LEAF, STRAW, FEATHER}, WOOD = {ROOT, VINE, ICE},
            LIGHT = {STEEL, GOLD, SOUL, BLOOD, GREEN, FIRE};

    final String file = "_" + name().toLowerCase(Locale.ROOT);

    /** It gives light of its own. */
    public boolean bright() { return this == GOLD || this == SOUL || this == GREEN || this == FIRE || this == MAGMA; }
}
