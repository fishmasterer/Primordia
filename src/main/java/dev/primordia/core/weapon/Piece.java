package dev.primordia.core.weapon;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * The pieces weapons are made of, as a sword is made of blade, guard, handle and pommel in Bannerlord. Four of one {@link Family} go into a
 * weapon, one of each {@link Slot}. {@code size} is a blade's or a bone's length in blocks, and how much a knuckle guards (0 to 1.1).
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
    ANVIL_SPUR("Anvil spur", Slot.SPUR, 4, 1.6, 0),

    FIN_BLADE(Family.TAIL, "Fin blade", Slot.BLADE, 1, 1.0, .45, Kind.CUT),
    SCYTHE_TAIL(Family.TAIL, "Scythe tail", Slot.BLADE, 2, 1.5, .75, Kind.CUT),
    FANTAIL(Family.TAIL, "Fantail", Slot.BLADE, 3, 2.0, .80, Kind.CUT),
    REAPER(Family.TAIL, "Reaper", Slot.BLADE, 4, 2.6, .95, Kind.CUT),
    STING(Family.TAIL, "Sting", Slot.BLADE, 1, .8, .55, Kind.PIERCE),
    BARBED_STING(Family.TAIL, "Barbed sting", Slot.BLADE, 2, 1.2, .75, Kind.PIERCE),
    PIKE(Family.TAIL, "Pike", Slot.BLADE, 3, 1.6, 1.10, Kind.PIERCE),
    TRIDENT(Family.TAIL, "Trident", Slot.BLADE, 4, 2.2, 1.10, Kind.PIERCE),
    TAIL_KNOT(Family.TAIL, "Tail knot", Slot.BLADE, 1, 1.9, .35, Kind.BLUNT),
    TAIL_MACE(Family.TAIL, "Tail mace", Slot.BLADE, 2, 2.3, .45, Kind.BLUNT),
    MAUL_TAIL(Family.TAIL, "Maul tail", Slot.BLADE, 3, 2.9, .50, Kind.BLUNT),
    STAR_MACE(Family.TAIL, "Star mace", Slot.BLADE, 4, 3.4, .60, Kind.BLUNT),

    PLAIN_COLLAR(Family.TAIL, "Plain collar", Slot.KNUCKLE, 1, .4, .2),
    WRAPPED_COLLAR(Family.TAIL, "Wrapped collar", Slot.KNUCKLE, 1, .5, .3),
    RING_COLLAR(Family.TAIL, "Ring collar", Slot.KNUCKLE, 2, .5, .4),
    RIDGE_COLLAR(Family.TAIL, "Ridge collar", Slot.KNUCKLE, 2, .7, .5),
    SPIKED_COLLAR(Family.TAIL, "Spiked collar", Slot.KNUCKLE, 3, .8, .8),
    PLATE_COLLAR(Family.TAIL, "Plate collar", Slot.KNUCKLE, 3, 1.3, 1.0),
    CAGE_COLLAR(Family.TAIL, "Cage collar", Slot.KNUCKLE, 4, .9, .95),
    CROWN_COLLAR(Family.TAIL, "Crown collar", Slot.KNUCKLE, 4, 1.2, 1.1),

    SHORT_TAIL(Family.TAIL, "Short tail", Slot.BONE, 1, .5, .35),
    WHIP_TAIL(Family.TAIL, "Whip tail", Slot.BONE, 1, .7, .45),
    SLIM_TAIL(Family.TAIL, "Slim tail", Slot.BONE, 2, .6, .50),
    STOUT_TAIL(Family.TAIL, "Stout tail", Slot.BONE, 2, 1.2, .45),
    BRACED_TAIL(Family.TAIL, "Braced tail", Slot.BONE, 3, 1.1, .55),
    LONG_TAIL(Family.TAIL, "Long tail", Slot.BONE, 3, .9, .65),
    HOLLOW_TAIL(Family.TAIL, "Hollow tail", Slot.BONE, 4, .5, .60),
    GREAT_TAIL(Family.TAIL, "Great tail", Slot.BONE, 4, 1.4, .75),

    PLAIN_ROOT(Family.TAIL, "Plain root", Slot.SPUR, 1, .1, 0),
    STUB_ROOT(Family.TAIL, "Stub root", Slot.SPUR, 1, .3, 0),
    FIN_ROOT(Family.TAIL, "Fin root", Slot.SPUR, 2, .4, 0),
    DISC_ROOT(Family.TAIL, "Disc root", Slot.SPUR, 2, .6, 0),
    HOOK_ROOT(Family.TAIL, "Hook root", Slot.SPUR, 3, .7, 0),
    WEIGHT_ROOT(Family.TAIL, "Weight root", Slot.SPUR, 3, 1.0, 0),
    TWIN_ROOT(Family.TAIL, "Twin root", Slot.SPUR, 4, 1.3, 0),
    ANVIL_ROOT(Family.TAIL, "Anvil root", Slot.SPUR, 4, 1.6, 0),

    NIPPERS(Family.JAW, "Nippers", Slot.BLADE, 1, 1.0, .45, Kind.CUT),
    SHEARS(Family.JAW, "Shears", Slot.BLADE, 2, 1.5, .6, Kind.CUT),
    SABRES(Family.JAW, "Sabres", Slot.BLADE, 3, 2.0, .8, Kind.CUT),
    GUILLOTINE(Family.JAW, "Guillotine", Slot.BLADE, 4, 2.7, .8, Kind.CUT),
    NEEDLE_TEETH(Family.JAW, "Needle teeth", Slot.BLADE, 1, .8, .5, Kind.PIERCE),
    FANGS(Family.JAW, "Fangs", Slot.BLADE, 2, 1.3, .65, Kind.PIERCE),
    LONG_FANGS(Family.JAW, "Long fangs", Slot.BLADE, 3, 1.6, .9, Kind.PIERCE),
    WAR_TUSKS(Family.JAW, "War tusks", Slot.BLADE, 4, 2.2, 1.0, Kind.PIERCE),
    GRINDERS(Family.JAW, "Grinders", Slot.BLADE, 1, 1.8, .35, Kind.BLUNT),
    CRACKERS(Family.JAW, "Crackers", Slot.BLADE, 2, 2.2, .4, Kind.BLUNT),
    ANVIL_JAW(Family.JAW, "Anvil jaw", Slot.BLADE, 3, 2.9, .5, Kind.BLUNT),
    VICE(Family.JAW, "Vice", Slot.BLADE, 4, 3.4, .6, Kind.BLUNT),

    PLAIN_BROW(Family.JAW, "Plain brow", Slot.KNUCKLE, 1, .4, .2),
    WRAPPED_BROW(Family.JAW, "Wrapped brow", Slot.KNUCKLE, 1, .5, .3),
    RIDGE_BROW(Family.JAW, "Ridge brow", Slot.KNUCKLE, 2, .5, .4),
    HORN_BROW(Family.JAW, "Horn brow", Slot.KNUCKLE, 2, .7, .5),
    SPIKED_BROW(Family.JAW, "Spiked brow", Slot.KNUCKLE, 3, .8, .8),
    PLATE_BROW(Family.JAW, "Plate brow", Slot.KNUCKLE, 3, 1.3, 1.0),
    CAGE_BROW(Family.JAW, "Cage brow", Slot.KNUCKLE, 4, .9, .95),
    CROWN_BROW(Family.JAW, "Crown brow", Slot.KNUCKLE, 4, 1.2, 1.1),

    SHORT_JAW(Family.JAW, "Short jaw", Slot.BONE, 1, .5, .35),
    BROAD_JAW(Family.JAW, "Broad jaw", Slot.BONE, 1, .7, .45),
    SLIM_JAW(Family.JAW, "Slim jaw", Slot.BONE, 2, .6, .5),
    STOUT_JAW(Family.JAW, "Stout jaw", Slot.BONE, 2, 1.2, .45),
    BRACED_JAW(Family.JAW, "Braced jaw", Slot.BONE, 3, 1.1, .55),
    LONG_JAW(Family.JAW, "Long jaw", Slot.BONE, 3, .9, .65),
    HOLLOW_JAW(Family.JAW, "Hollow jaw", Slot.BONE, 4, .5, .6),
    GREAT_JAW(Family.JAW, "Great jaw", Slot.BONE, 4, 1.4, .75),

    PLAIN_HINGE(Family.JAW, "Plain hinge", Slot.SPUR, 1, .1, 0),
    STUB_HINGE(Family.JAW, "Stub hinge", Slot.SPUR, 1, .3, 0),
    THORN_HINGE(Family.JAW, "Thorn hinge", Slot.SPUR, 2, .4, 0),
    DISC_HINGE(Family.JAW, "Disc hinge", Slot.SPUR, 2, .6, 0),
    HOOK_HINGE(Family.JAW, "Hook hinge", Slot.SPUR, 3, .7, 0),
    WEIGHT_HINGE(Family.JAW, "Weight hinge", Slot.SPUR, 3, 1.0, 0),
    TWIN_HINGE(Family.JAW, "Twin hinge", Slot.SPUR, 4, 1.3, 0),
    ANVIL_HINGE(Family.JAW, "Anvil hinge", Slot.SPUR, 4, 1.6, 0),

    SPLINTERS(Family.SHOOTER, "Splinters", Slot.BLADE, 1, 1.0, 0.45, Kind.CUT),
    SHARD_FAN(Family.SHOOTER, "Shard fan", Slot.BLADE, 2, 1.5, 0.6, Kind.CUT),
    RAZOR_FAN(Family.SHOOTER, "Razor fan", Slot.BLADE, 3, 2.0, 0.75, Kind.CUT),
    BLADE_STORM(Family.SHOOTER, "Blade storm", Slot.BLADE, 4, 2.6, 0.85, Kind.CUT),
    THORN_DART(Family.SHOOTER, "Thorn dart", Slot.BLADE, 1, 0.8, 0.5, Kind.PIERCE),
    BARBED_DART(Family.SHOOTER, "Barbed dart", Slot.BLADE, 2, 1.2, 0.7, Kind.PIERCE),
    LONG_DART(Family.SHOOTER, "Long dart", Slot.BLADE, 3, 1.6, 0.95, Kind.PIERCE),
    HARPOON(Family.SHOOTER, "Harpoon", Slot.BLADE, 4, 2.2, 1.05, Kind.PIERCE),
    PELLET(Family.SHOOTER, "Pellet", Slot.BLADE, 1, 1.8, 0.35, Kind.BLUNT),
    KNUCKLE_SHOT(Family.SHOOTER, "Knuckle shot", Slot.BLADE, 2, 2.2, 0.4, Kind.BLUNT),
    RAM_SHOT(Family.SHOOTER, "Ram shot", Slot.BLADE, 3, 2.8, 0.5, Kind.BLUNT),
    WRECKER(Family.SHOOTER, "Wrecker", Slot.BLADE, 4, 3.4, 0.6, Kind.BLUNT),

    PLAIN_MUZZLE(Family.SHOOTER, "Plain muzzle", Slot.KNUCKLE, 1, 0.4, 0.2),
    WRAPPED_MUZZLE(Family.SHOOTER, "Wrapped muzzle", Slot.KNUCKLE, 1, 0.5, 0.3),
    RING_MUZZLE(Family.SHOOTER, "Ring muzzle", Slot.KNUCKLE, 2, 0.5, 0.4),
    RIDGE_MUZZLE(Family.SHOOTER, "Ridge muzzle", Slot.KNUCKLE, 2, 0.7, 0.5),
    FLARED_MUZZLE(Family.SHOOTER, "Flared muzzle", Slot.KNUCKLE, 3, 0.8, 0.8),
    PLATE_MUZZLE(Family.SHOOTER, "Plate muzzle", Slot.KNUCKLE, 3, 1.3, 1.0),
    CAGE_MUZZLE(Family.SHOOTER, "Cage muzzle", Slot.KNUCKLE, 4, 0.9, 0.95),
    CROWN_MUZZLE(Family.SHOOTER, "Crown muzzle", Slot.KNUCKLE, 4, 1.2, 1.1),

    SHORT_BARREL(Family.SHOOTER, "Short barrel", Slot.BONE, 1, 0.5, 0.35),
    REED_BARREL(Family.SHOOTER, "Reed barrel", Slot.BONE, 1, 0.7, 0.45),
    SLIM_BARREL(Family.SHOOTER, "Slim barrel", Slot.BONE, 2, 0.6, 0.5),
    STOUT_BARREL(Family.SHOOTER, "Stout barrel", Slot.BONE, 2, 1.2, 0.45),
    BRACED_BARREL(Family.SHOOTER, "Braced barrel", Slot.BONE, 3, 1.1, 0.55),
    LONG_BARREL(Family.SHOOTER, "Long barrel", Slot.BONE, 3, 0.9, 0.65),
    HOLLOW_BARREL(Family.SHOOTER, "Hollow barrel", Slot.BONE, 4, 0.5, 0.6),
    GREAT_BARREL(Family.SHOOTER, "Great barrel", Slot.BONE, 4, 1.4, 0.75),

    PLAIN_SAC(Family.SHOOTER, "Plain sac", Slot.SPUR, 1, 0.1, 0),
    SMALL_SAC(Family.SHOOTER, "Small sac", Slot.SPUR, 1, 0.3, 0),
    RIBBED_SAC(Family.SHOOTER, "Ribbed sac", Slot.SPUR, 2, 0.4, 0),
    ROUND_SAC(Family.SHOOTER, "Round sac", Slot.SPUR, 2, 0.6, 0),
    HOOKED_SAC(Family.SHOOTER, "Hooked sac", Slot.SPUR, 3, 0.7, 0),
    HEAVY_SAC(Family.SHOOTER, "Heavy sac", Slot.SPUR, 3, 1.0, 0),
    TWIN_SAC(Family.SHOOTER, "Twin sac", Slot.SPUR, 4, 1.3, 0),
    GREAT_SAC(Family.SHOOTER, "Great sac", Slot.SPUR, 4, 1.6, 0),

    // Of a giant's bone (docs/giant-bone.md): one blade for each family. Their tier is that of the rest of the weapon (Design#bladeTier).
    GIANT_CLAWS(Family.CLAW, "Giant's claws", Slot.BLADE, 1, 1.7, .7, Kind.CUT),
    GIANT_KNUCKLE(Family.TAIL, "Giant's knuckle", Slot.BLADE, 1, 2.3, .45, Kind.BLUNT),
    GIANT_FANGS(Family.JAW, "Giant's fangs", Slot.BLADE, 1, 1.4, .65, Kind.PIERCE),
    GIANT_SHOT(Family.SHOOTER, "Giant's shot", Slot.BLADE, 1, 2.2, .4, Kind.BLUNT);

    /** The kinds of weapon. Each is worn on its own part of the body, and pieces of two never go together. */
    public enum Family {
        CLAW(Way.BLOW), TAIL(Way.HEAVY), JAW(Way.BLOW), SHOOTER(Way.SHOT);

        /** The one of the body's moves it takes the place of. */
        public final Way way;

        Family(Way way) { this.way = way; }

        public String id() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    /** A way of attacking. A player wears one weapon for each: claws or jaws, a tail, and a shooter. */
    public enum Way { BLOW, HEAVY, SHOT }

    /** Where a piece sits (named for a claw's: a tail has its tip, collar, tail bones and root there, and jaws their teeth, brow guard, jaw bone and hinge, and a shooter its dart, muzzle, barrel and sac), and {@code weight}, what it counts for in a weapon's tier, out of 200. */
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

        /** Damage left after {@code armour} points, as the game works it out, with what this kind ignores taken off first. */
        public double through(double damage, double armour) {
            double a = armour * (1 - ignoresArmour);
            return damage * (1 - Math.min(20, Math.max(a / 5, a - damage / 2)) / 25);
        }
    }

    public final Family family;
    public final String title;
    public final Slot slot;
    public final int tier;
    public final double weight, size;
    /** A blade's kind; null for every other piece. */
    public final Kind kind;

    Piece(String title, Slot slot, int tier, double weight, double size) { this(title, slot, tier, weight, size, null); }

    Piece(String title, Slot slot, int tier, double weight, double size, Kind kind) { this(Family.CLAW, title, slot, tier, weight, size, kind); }

    Piece(Family family, String title, Slot slot, int tier, double weight, double size) { this(family, title, slot, tier, weight, size, null); }

    Piece(Family family, String title, Slot slot, int tier, double weight, double size, Kind kind) {
        this.family = family;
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

    /** A family's pieces of a slot, lowest tier first within a kind. */
    public static List<Piece> of(Family family, Slot slot) { return Arrays.stream(values()).filter(p -> p.family == family && p.slot == slot && !p.giant()).toList(); }

    /** Whether it is made of a giant's bone. No list of a family's pieces has these, so no prize, order or lesson is ever one. */
    public boolean giant() { return this == GIANT_CLAWS || this == GIANT_KNUCKLE || this == GIANT_FANGS || this == GIANT_SHOT; }

    /** A family's blade of a giant's bone. */
    public static Piece giant(Family family) {
        return switch (family) {
            case CLAW -> GIANT_CLAWS;
            case TAIL -> GIANT_KNUCKLE;
            case JAW -> GIANT_FANGS;
            case SHOOTER -> GIANT_SHOT;
        };
    }

    /** The piece of another tier that stands where this one does: of its kind, or the lighter or heavier of the two as this one is. */
    Piece at(int tier) { return at(family, tier); }

    /** The same in another family. */
    Piece at(Family family, int tier) {
        if (giant()) return giant(family);
        java.util.Comparator<Piece> lightest = java.util.Comparator.comparingDouble(p -> p.weight);
        List<Piece> mine = of(this.family, slot).stream().filter(p -> p.kind == kind && p.tier == this.tier).sorted(lightest).toList();
        return of(family, slot).stream().filter(p -> p.kind == kind && p.tier == tier).sorted(lightest).toList().get(mine.indexOf(this));
    }

    public static List<Piece> blades(Family family, Kind kind) { return Arrays.stream(values()).filter(p -> p.family == family && p.kind == kind && !p.giant()).toList(); }
}
