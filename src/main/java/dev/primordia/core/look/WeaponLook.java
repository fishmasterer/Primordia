package dev.primordia.core.look;

import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.Stats;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Piece;
import dev.primordia.core.weapon.Piece.Slot;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Draws a body with a weapon on ({@link Design}). The weapon takes the place of its first pair of arms in the picture only: the genome drawn has a
 * part id there that stands for the design, which these lookups know and no other does, so it can never be saved, sent or grown.
 * The art of the four pieces (tools/art/redesign/weapons.py) is put together here.
 */
public final class WeaponLook {
    private WeaponLook() {}

    private static final String PREFIX = "primordia:weapon/", ART = "primordia:weapon_";
    /** Where every blade begins, in the hand's space. */
    private static final Vec3 BLADE_ROOT = new Vec3(0, -3, 0);

    static boolean is(String partId) { return partId.startsWith(PREFIX); }

    static Optional<Design> design(String partId) { return is(partId) ? Design.parse(partId.substring(PREFIX.length())) : Optional.empty(); }

    /** Which of a body's parts a weapon goes on: its first arms; -1 for a body that has none. */
    public static int arms(Genome g, PartLookup parts) {
        for (int i = 0; i < g.parts().size(); i++) if (parts.get(g.parts().get(i).partId()).filter(d -> d.slot().is(PartSlot.ARM)).isPresent()) return i;
        return -1;
    }

    /** {@code g} as it is drawn with the weapon on, or itself if it has no arms. Only for drawing. */
    public static Genome on(Genome g, Design d, PartLookup parts) {
        int at = arms(g, parts);
        if (at < 0) return g;
        List<PartPlacement> now = new ArrayList<>(g.parts());
        PartPlacement p = now.get(at);
        now.set(at, new PartPlacement(PREFIX + d.code(), p.seg(), p.angleDeg(), p.offset(), p.scale(), p.mirror(), p.shape()));
        return g.withParts(now);
    }

    /** The same parts, and weapons as well. */
    public static PartLookup with(PartLookup parts) {
        return id -> is(id) ? design(id).map(d -> new PartDefinition(id, PartSlot.ARM, 0, 0, Stats.ZERO, Set.of(), reach(d))) : parts.get(id);
    }

    /** Shoulder to wrist, in blocks: a longer bone is a longer arm. */
    static double reach(Design d) { return .35 + .567 * d.bone().size * d.boneSize() / 100; }

    /** The same art, and weapons put together from their pieces'. */
    public static ArtLookup artWith(ArtLookup art) {
        return id -> is(id) ? design(id).flatMap(d -> build(id, d, art)) : art.get(id);
    }

    private static Optional<PartArt> build(String id, Design d, ArtLookup art) {
        PartArt all = art.get(ART + d.bone().id()).orElse(null), blade = art.get(ART + d.blade().id()).orElse(null), knuckle = art.get(ART + d.knuckle().id()).orElse(null);
        if (all == null || blade == null || knuckle == null) return Optional.empty();
        PartArt spur = d.spur() == Piece.NO_SPUR ? null : art.get(ART + d.spur().id()).orElse(null);
        // Their bones already have the names an arm's have, so each finds its own place.
        if (spur != null) all = all.joined(spur, "");
        all = all.joined(knuckle, "").joined(blade, "");
        return Optional.of(new PartArt(id, all.geo(), all.texture(), all.mask(), all.glow(), blade.anim()));
    }

    /** Which piece each of these boxes of a weapon drawn on {@code g} belongs to, told by where on the weapon's sheet its skin is; null for a box of anything else. */
    public static List<Slot> slots(CreatureLook look, Genome g, List<OrientedBox> boxes, ArtLookup art) {
        String id = g.parts().stream().map(PartPlacement::partId).filter(WeaponLook::is).findFirst().orElse(null);
        Design d = id == null ? null : design(id).orElse(null);
        int[] at = id == null ? null : look.sheetAt(id);
        List<Slot> out = new ArrayList<>();
        int[] ends = new int[SHEETS.size()];
        if (d != null && at != null) for (int i = 0, end = at[1]; i < ends.length; i++) {
            Piece p = d.at(SHEETS.get(i));
            ends[i] = end += p == Piece.NO_SPUR ? 0 : art.get(ART + p.id()).map(a -> a.texture().h()).orElse(0);
        }
        for (OrientedBox b : boxes) {
            Slot s = null;
            if (b.skin() != null && at != null) {
                float v = b.skin().uv()[13], u = b.skin().uv()[12];
                if (v >= at[1] && u >= at[0]) for (int i = 0; i < ends.length && s == null; i++) if (v < ends[i]) s = SHEETS.get(i);
            }
            out.add(s);
        }
        return out;
    }

    /** The order the pieces' pictures lie in on a weapon's sheet, from the top ({@link #build}). */
    private static final List<Slot> SHEETS = List.of(Slot.BONE, Slot.SPUR, Slot.KNUCKLE, Slot.BLADE);

    /** How big its blade is drawn, and where that grows from; null for any other part. */
    static CreatureLook.Shrunk blade(String partId) {
        return design(partId).map(d -> new CreatureLook.Shrunk("grip_", d.sizeOf(Slot.BLADE) / 100.0, BLADE_ROOT)).orElse(null);
    }
}
