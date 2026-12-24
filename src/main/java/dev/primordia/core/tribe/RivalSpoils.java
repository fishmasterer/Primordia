package dev.primordia.core.tribe;

import dev.primordia.core.progress.Diet;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * What a won rival hands over, on any route (Spore: a tribe dealt with gives its tools and its outfit): one of its huts,
 * as a stake that costs no food, and one beaded Hide piece. Its diet and seed settle the hut, so the chief can read it
 * before the win. The choices are invented, test at checkpoint.
 */
public final class RivalSpoils {
    private RivalSpoils() {}

    /** Food handed over instead when the tribe already has every hut it may. */
    public static final int FOOD_INSTEAD = 30;

    /** The huts a rival of this diet knows, in order. Never a Den: room for members is a win's own prize. */
    static List<HutKind> crafts(Diet diet) {
        return switch (diet) {
            case CARNIVORE -> List.of(HutKind.RACK_AXE, HutKind.RACK_SPEAR, HutKind.RACK_CLUB, HutKind.WATCH_POST);
            case HERBIVORE -> List.of(HutKind.LARDER, HutKind.MENDER, HutKind.DRUM_CIRCLE, HutKind.RACK_CLUB);
            case OMNIVORE -> List.of(HutKind.DRUM_CIRCLE, HutKind.RACK_SPEAR, HutKind.MENDER, HutKind.LARDER);
            case NONE -> List.of(HutKind.MENDER, HutKind.DRUM_CIRCLE, HutKind.WATCH_POST);
        };
    }

    /**
     * The hut a rival hands over: the first of its own, from a place its seed picks, that the tribe has {@code room} for;
     * then any other but the Den. Empty when the tribe has them all.
     */
    public static Optional<HutKind> hut(Diet diet, long seed, Predicate<HutKind> room) {
        List<HutKind> own = crafts(diet);
        int from = (int) Math.floorMod(seed, (long) own.size());
        for (int i = 0; i < own.size(); i++) {
            HutKind k = own.get((from + i) % own.size());
            if (room.test(k)) return Optional.of(k);
        }
        for (HutKind k : HutKind.values()) if (k != HutKind.DEN && room.test(k)) return Optional.of(k);
        return Optional.empty();
    }

    /** Which outfit piece (0 head to 3 feet): the first four rivals make a set. */
    public static int piece(int index) {
        return Math.floorMod(index, OutfitRules.PIECES);
    }

    /** The bead on it. */
    public static OutfitRules.Stat bead(Diet diet) {
        return switch (diet) {
            case CARNIVORE -> OutfitRules.Stat.PROWESS;
            case HERBIVORE -> OutfitRules.Stat.GATHERING;
            default -> OutfitRules.Stat.CHARISMA;
        };
    }

    /** The bead's grade, by the size the rival started at. */
    public static int grade(int size) {
        return MusicRules.kinds(size);
    }
}
