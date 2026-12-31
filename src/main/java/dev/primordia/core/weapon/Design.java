package dev.primordia.core.weapon;

import dev.primordia.core.weapon.Piece.Family;
import dev.primordia.core.weapon.Piece.Slot;

import java.util.List;
import java.util.Optional;

/**
 * Four pieces and the size of each, in percent: what a weapon looks like and how it handles, whoever made it. Saved and sent as one
 * line of text ({@link #code}).
 */
public record Design(Piece blade, Piece knuckle, Piece bone, Piece spur, int bladeSize, int knuckleSize, int boneSize, int spurSize) {
    public static final int MIN_SIZE = 90, MAX_SIZE = 110;

    /** What anyone can make from the start, and what the numbers of every other design are measured against. */
    public static final Design FIRST = new Design(Piece.HOOKED_RAKE, Piece.PLAIN_CUFF, Piece.FOREARM, Piece.NO_SPUR);

    /** The same for a tail. */
    public static final Design FIRST_TAIL = new Design(Piece.FIN_BLADE, Piece.PLAIN_COLLAR, Piece.WHIP_TAIL, Piece.PLAIN_ROOT);

    /** The same for jaws. */
    public static final Design FIRST_JAW = new Design(Piece.NIPPERS, Piece.PLAIN_BROW, Piece.BROAD_JAW, Piece.PLAIN_HINGE);

    /** The same for a shooter. */
    public static final Design FIRST_SHOOTER = new Design(Piece.SPLINTERS, Piece.PLAIN_MUZZLE, Piece.REED_BARREL, Piece.PLAIN_SAC);

    public static Design first(Family family) {
        return switch (family) {
            case CLAW -> FIRST;
            case TAIL -> FIRST_TAIL;
            case JAW -> FIRST_JAW;
            case SHOOTER -> FIRST_SHOOTER;
        };
    }

    /** A simple one with this blade and everything else of its tier. */
    public static Design of(Piece blade) {
        Design d = first(blade.family);
        for (Piece p : d.pieces()) if (p.slot != Slot.BLADE) d = d.with(p.at(blade.tier));
        return d.with(blade);
    }

    public Design {
        if (blade.slot != Slot.BLADE || knuckle.slot != Slot.KNUCKLE || bone.slot != Slot.BONE || spur.slot != Slot.SPUR)
            throw new IllegalArgumentException("Pieces in the wrong places: " + List.of(blade, knuckle, bone, spur));
        if (knuckle.family != blade.family || bone.family != blade.family || spur.family != blade.family)
            throw new IllegalArgumentException("Pieces of two kinds of weapon: " + List.of(blade, knuckle, bone, spur));
        bladeSize = size(bladeSize);
        knuckleSize = size(knuckleSize);
        boneSize = size(boneSize);
        spurSize = size(spurSize);
    }

    public Design(Piece blade, Piece knuckle, Piece bone, Piece spur) { this(blade, knuckle, bone, spur, 100, 100, 100, 100); }

    private static int size(int percent) { return Math.max(MIN_SIZE, Math.min(MAX_SIZE, percent)); }

    public Family family() { return blade.family; }

    public List<Piece> pieces() { return List.of(blade, knuckle, bone, spur); }

    public Piece at(Slot slot) {
        return switch (slot) {
            case BLADE -> blade;
            case KNUCKLE -> knuckle;
            case BONE -> bone;
            case SPUR -> spur;
        };
    }

    public int sizeOf(Slot slot) {
        return switch (slot) {
            case BLADE -> bladeSize;
            case KNUCKLE -> knuckleSize;
            case BONE -> boneSize;
            case SPUR -> spurSize;
        };
    }

    /** With this piece in its own place, at the size of the one it replaces. */
    public Design with(Piece p) {
        return new Design(p.slot == Slot.BLADE ? p : blade, p.slot == Slot.KNUCKLE ? p : knuckle, p.slot == Slot.BONE ? p : bone, p.slot == Slot.SPUR ? p : spur,
                bladeSize, knuckleSize, boneSize, spurSize);
    }

    public Design withSize(Slot slot, int percent) {
        return new Design(blade, knuckle, bone, spur, slot == Slot.BLADE ? percent : bladeSize, slot == Slot.KNUCKLE ? percent : knuckleSize,
                slot == Slot.BONE ? percent : boneSize, slot == Slot.SPUR ? percent : spurSize);
    }

    /** Its tier, 1 to 4, with fractions: the blade counts for half and the bone for most of the rest. */
    public double tier() {
        double sum = 0;
        for (Piece p : pieces()) sum += p.slot.weight * (p == blade ? bladeTier() : p.tier);
        return sum / 200;
    }

    /** The same weapon with nothing over {@code most}: each better piece is the one of that tier with its place and kind, and of its pair the lighter or the heavier as it was. */
    public Design heldTo(int most) {
        Design d = this;
        for (Piece p : pieces()) if (p.tier > most) d = d.with(p.at(most));
        return d;
    }

    /** The blade's tier. One of a giant's bone is as good as the best it is bound with, so it is never outgrown. */
    public int bladeTier() { return blade.giant() ? topTier() : blade.tier; }

    /** The highest tier among its pieces, which is what a place must have opened to make it. */
    public int topTier() { return pieces().stream().mapToInt(p -> p.tier).max().orElse(1); }

    /** Its name: what the blade is made of, and the blade ("Iron long hook"). */
    public String title() { return blade.giant() ? blade.title : Material.of(blade.tier).title + " " + blade.title.toLowerCase(java.util.Locale.ROOT); }

    /** "hooked_rake.100/plain_cuff.100/forearm.100/no_spur.100". */
    public String code() {
        StringBuilder out = new StringBuilder();
        for (Piece p : pieces()) out.append(out.isEmpty() ? "" : "/").append(p.id()).append('.').append(sizeOf(p.slot));
        return out.toString();
    }

    /** Several as one line: all that a body has on. */
    public static String codes(List<Design> designs) { return String.join(";", designs.stream().map(Design::code).toList()); }

    /** The designs of {@link #codes}, without any that can't be read. */
    public static List<Design> parseAll(String codes) { return codes.isEmpty() ? List.of() : java.util.Arrays.stream(codes.split(";")).flatMap(c -> parse(c).stream()).toList(); }

    /** The design a {@link #code} stands for; empty for anything else, such as a piece of a later version. */
    public static Optional<Design> parse(String code) {
        String[] parts = code.split("/", -1);
        if (parts.length != 4) return Optional.empty();
        Piece[] pieces = new Piece[4];
        int[] sizes = new int[4];
        for (int i = 0; i < 4; i++) {
            int dot = parts[i].indexOf('.');
            if (dot < 0 || !parts[i].substring(dot + 1).matches("\\d{1,3}")) return Optional.empty();
            Piece p = Piece.byId(parts[i].substring(0, dot)).orElse(null);
            if (p == null || p.slot != Slot.values()[i] || i > 0 && p.family != pieces[0].family) return Optional.empty();
            pieces[i] = p;
            sizes[i] = Integer.parseInt(parts[i].substring(dot + 1));
        }
        return Optional.of(new Design(pieces[0], pieces[1], pieces[2], pieces[3], sizes[0], sizes[1], sizes[2], sizes[3]));
    }
}
