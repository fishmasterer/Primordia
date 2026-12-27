package dev.primordia.core.weapon;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * The pieces a claw is made of, as a sword is made of blade, guard, handle and pommel in Bannerlord. Four go into a weapon, one of
 * each {@link Slot}. {@code size} is a blade's or a bone's length in blocks, and how much a knuckle guards (0 to 1.1).
 */
public enum Piece {
    HOOKED_RAKE("Hooked rake", Slot.BLADE, 1, 1.0, .45, Kind.CUT),
    LONG_HOOK("Long hook", Slot.BLADE, 2, 1.5, .75, Kind.CUT),
    TWIN_SICKLE("Twin sickle", Slot.BLADE, 3, 1.9, .85, Kind.CUT),
    CLEAVER("Cleaver", Slot.BLADE, 4, 2.6, .85, Kind.CUT),
    FANG_SPIKE("Fang spike", Slot.BLADE, 1, .9, .60, Kind.PIERCE),
    BARBED_SPIKE("Barbed spike", Slot.BLADE, 2, 1.3, .75, Kind.PIERCE),
    LANCE_SPINE("Lance spine", Slot.BLADE, 3, 1.6, 1.05, Kind.PIERCE),
    TWIN_LANCE("Twin lance", Slot.BLADE, 4, 2.1, 1.15, Kind.PIERCE),
    KNOB("Knob", Slot.BLADE, 1, 1.9, .35, Kind.BLUNT),
    RAM_FIST("Ram fist", Slot.BLADE, 2, 2.2, .40, Kind.BLUNT),
    MAUL_FIST("Maul fist", Slot.BLADE, 3, 2.8, .45, Kind.BLUNT),
    CRUSHER("Crusher", Slot.BLADE, 4, 3.4, .65, Kind.BLUNT),

    PLAIN_CUFF("Plain cuff", Slot.KNUCKLE, 1, .4, .2),
    WRAPPED_CUFF("Wrapped cuff", Slot.KNUCKLE, 1, .5, .3),
    HORN_RING("Horn ring", Slot.KNUCKLE, 2, .5, .4),
    RIDGE_CUFF("Ridge cuff", Slot.KNUCKLE, 2, .7, .5),
    CROSS_SPURS("Cross spurs", Slot.KNUCKLE, 3, .8, .8),
    PLATE_FIST("Plate fist", Slot.KNUCKLE, 3, 1.3, 1.0),
    BASKET_GUARD("Basket guard", Slot.KNUCKLE, 4, .9, .95),
    THORN_CROWN("Thorn crown", Slot.KNUCKLE, 4, 1.2, 1.1),

    SHORT_BONE("Short bone", Slot.BONE, 1, .5, .35),
    FOREARM("Forearm", Slot.BONE, 1, .7, .45),
    SLIM_BONE("Slim bone", Slot.BONE, 2, .6, .50),
    STOUT_BONE("Stout bone", Slot.BONE, 2, 1.2, .45),
    BRACED_BONE("Braced bone", Slot.BONE, 3, 1.1, .55),
    LONG_BONE("Long bone", Slot.BONE, 3, .9, .65),
    HOLLOW_BONE("Hollow bone", Slot.BONE, 4, .5, .60),
    GREAT_BONE("Great bone", Slot.BONE, 4, 1.4, .75),

    NO_SPUR("No spur", Slot.SPUR, 1, 0, 0),
    STUB_SPUR("Stub spur", Slot.SPUR, 1, .2, 0),
    THORN_SPUR("Thorn spur", Slot.SPUR, 2, .4, 0),
    DISC_SPUR("Disc spur", Slot.SPUR, 2, .6, 0),
    HOOK_SPUR("Hook spur", Slot.SPUR, 3, .7, 0),
    WEIGHT_SPUR("Weight spur", Slot.SPUR, 3, 1.0, 0),
    TWIN_SPUR("Twin spur", Slot.SPUR, 4, 1.3, 0),
    ANVIL_SPUR("Anvil spur", Slot.SPUR, 4, 1.6, 0);

    /** Where a piece sits, and {@code weight}, what it counts for in a weapon's tier, out of 200. */
    public enum Slot {
        BLADE("Blade", 100), KNUCKLE("Knuckle", 20), BONE("Bone", 60), SPUR("Spur", 20);

        public final String title;
        final int weight;

        Slot(String title, int weight) { this.title = title; this.weight = weight; }
    }

    /** What a blade does: its share of a blow's damage, and how much of the armour it ignores. */
    public enum Kind {
        CUT("Cut", 1, 0), PIERCE("Pierce", .93, .2), BLUNT("Blunt", .96, 0);

        public final String title;
        public final double damage, ignoresArmour;

        Kind(String title, double damage, double ignoresArmour) { this.title = title; this.damage = damage; this.ignoresArmour = ignoresArmour; }
    }

    public final String title;
    public final Slot slot;
    public final int tier;
    public final double weight, size;
    /** A blade's kind; null for every other piece. */
    public final Kind kind;

    Piece(String title, Slot slot, int tier, double weight, double size) { this(title, slot, tier, weight, size, null); }

    Piece(String title, Slot slot, int tier, double weight, double size, Kind kind) {
        this.title = title;
        this.slot = slot;
        this.tier = tier;
        this.weight = weight;
        this.size = size;
        this.kind = kind;
    }

    /** What saves and packets call it. Never change one. */
    public String id() { return name().toLowerCase(java.util.Locale.ROOT); }

    public static Optional<Piece> byId(String id) { return Arrays.stream(values()).filter(p -> p.id().equals(id)).findFirst(); }

    /** The pieces of a slot, lowest tier first within a kind. */
    public static List<Piece> of(Slot slot) { return Arrays.stream(values()).filter(p -> p.slot == slot).toList(); }

    /** The piece of another tier that stands where this one does: of its kind, or the lighter or heavier of the two as this one is. */
    Piece at(int tier) {
        java.util.Comparator<Piece> lightest = java.util.Comparator.comparingDouble(p -> p.weight);
        List<Piece> mine = of(slot).stream().filter(p -> p.kind == kind && p.tier == this.tier).sorted(lightest).toList();
        return of(slot).stream().filter(p -> p.kind == kind && p.tier == tier).sorted(lightest).toList().get(mine.indexOf(this));
    }

    public static List<Piece> blades(Kind kind) { return Arrays.stream(values()).filter(p -> p.kind == kind).toList(); }
}
