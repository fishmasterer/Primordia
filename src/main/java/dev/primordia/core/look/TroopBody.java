package dev.primordia.core.look;

import java.util.Map;

/**
 * How a troop's body is drawn from its species' ({@link TroopLook}): younger or older than the grown animal, and with the
 * parts of its line sized to it. A sculpted body's art takes no notice of the spine's radii, so the factors are applied to
 * its pieces as they are drawn.
 *
 * @param size  how big the whole animal is drawn beside its species. Past 1 the parts of its line stay as big as they were made, so that the body grows under them
 * @param head  how big the head is, with all that sits on it
 * @param eyes  how big the eyes are, on top of that
 * @param front how thick the chest is; the neck takes half of it
 * @param rear  how thick the hips and the tail are
 * @param level how much of the head's own tilt is taken out, 0 to 1: at 1 the face looks straight ahead however the neck rises
 * @param droop degrees the head hangs
 * @param worn  the parts of its line, by part id, and what each is sized to
 * @param side  the colour of whoever it serves, on the tips of those parts; -1 for the colour they were painted in
 * @param dress what someone of a tribe wears and is painted with
 */
public record TroopBody(double size, double head, double eyes, double front, double rear, double level, double droop, Map<String, Fit> worn, int side, Dress dress) {
    /** Any creature that is no troop: as it was made. */
    public static final TroopBody NONE = new TroopBody(1, 1, 1, 1, 1, 0, 0, Map.of(), -1, Dress.NONE);

    public TroopBody(double size, double head, double eyes, double front, double rear, double level, double droop, Map<String, Fit> worn, int side) {
        this(size, head, eyes, front, rear, level, droop, worn, side, Dress.NONE);
    }

    /** The same, serving someone with this colour. */
    public TroopBody of(int rgb) {
        return new TroopBody(size, head, eyes, front, rear, level, droop, worn, rgb & 0xFFFFFF, dress);
    }

    /** What a part of a troop's line is sized to. */
    public enum Fit {
        /** As wide as the body behind it and a fifth more. */
        SHIELD,
        /** By the head it grows on. */
        HEAD,
        /** By the chest it lies on. */
        CHEST,
        /** By the hips it stands on. */
        HIPS,
        /** By the hips its tail grows from. */
        TAIL,
        /** By the snout, as part of the mouth. */
        NOSE
    }

    /** How thick a piece of the body is drawn ({@link BodyKit}'s groups). */
    double girth(String group) {
        return switch (group) {
            case "head" -> head;
            case "chest" -> front;
            case "neck" -> (1 + front) / 2;
            default -> rear;
        };
    }
}
