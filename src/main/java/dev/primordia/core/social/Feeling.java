package dev.primordia.core.social;

import dev.primordia.core.civ.mood.TownMood;

/**
 * The five faces a feeling is shown as in the Civilization stage: how a city feels about your town, and how a town's
 * citizens feel. A face and its word are what a screen shows; the number and its reasons wait on hover
 * (docs/glossary.md, "Relationship meters"). Coldest first.
 */
public enum Feeling {
    FURIOUS, UPSET, CALM, PLEASED, DELIGHTED;

    /** The 9x9 icon's sprite name without the "icon_" prefix. */
    public final String icon = "face_" + name().toLowerCase(java.util.Locale.ROOT);

    /** The colour of the band it stands for. */
    public int colour() {
        return Reputation.Band.values()[ordinal()].colour;
    }

    /** The face for a -100..100 standing or relation. */
    public static Feeling of(int relation) {
        return values()[Reputation.band(relation).ordinal()];
    }

    /** The face for a town's mood: Joyful, the first band, is the happiest. */
    public static Feeling of(TownMood.Band mood) {
        return values()[values().length - 1 - mood.ordinal()];
    }
}
