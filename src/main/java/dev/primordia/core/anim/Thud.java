package dev.primordia.core.anim;

/** What a blow sounds like, by the part that strikes. */
public enum Thud {
    /** A plain bite. */ BITE,
    /** Jaws or pincers shut on it. */ CRUNCH,
    /** A horn or a tusk goes in. */ GORE,
    /** Claws, or a beak in passing. */ RAKE,
    /** A tail club. */ SLAM,
    /** A shield, a shoulder, a hind foot. */ BLUNT,
    /** Front feet, with all its weight on them. */ STOMP;

    /**
     * @param style the part it struck with, or null for its body
     * @param blow  the blow's name
     */
    static Thud of(FightStyle style, String blow) {
        if (blow.equals("stomp") || blow.equals("stamp") || blow.equals("fall_on")) return STOMP;
        if (style == null) return BLUNT;
        return switch (style) {
            case JAWS, PINCER -> CRUNCH;
            case HORN, TUSK -> GORE;
            case HACKLE, CREST -> RAKE;
            case BLADE -> RAKE;
            case CLUB -> SLAM;
            case SHIELD, HUMP -> BLUNT;
            default -> BITE;
        };
    }
}
