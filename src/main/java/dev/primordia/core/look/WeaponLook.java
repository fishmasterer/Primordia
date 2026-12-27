package dev.primordia.core.look;

import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.Stats;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Piece;
import dev.primordia.core.weapon.Piece.Family;
import dev.primordia.core.weapon.Piece.Slot;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Draws a body with weapons on ({@link Design}). Claws take the place of its first pair of arms, a tail that of its first tail weapon, jaws that of its mouth and a shooter that of the part it shoots from, in the
 * picture only: the genome drawn has a part id there that stands for the design, which these lookups know and no other does, so it can never be saved, sent or grown.
 * The art of the four pieces (tools/art/redesign/weapons.py) is put together here.
 */
public final class WeaponLook {
    private WeaponLook() {}

    private static final String PREFIX = "primordia:weapon/", ART = "primordia:weapon_", MOUTH = "primordia:mouth_basic", SPITTER = "primordia:mouth_spitter";
    /** Where every blade begins, in the hand's space. */
    private static final Vec3 BLADE_ROOT = new Vec3(0, -3, 0);

    /** Between the prefix and the design of a shooter on a mouth; it is worn on backs too, which are drawn otherwise. */
    private static final String ON_MOUTH = "mouth/";

    static boolean is(String partId) { return partId.startsWith(PREFIX); }

    static Optional<Design> design(String partId) { return is(partId) ? Design.parse(partId.substring(PREFIX.length() + (partId.startsWith(ON_MOUTH, PREFIX.length()) ? ON_MOUTH.length() : 0))) : Optional.empty(); }

    /**
     * Which of a body's parts a weapon of this family can go on: arms, those that slam its tail, mouths that don't shoot, or those it shoots from. None
     * of the last when its shot is one of the Space stage's.
     */
    public static List<Integer> places(Genome g, Family family, PartLookup parts) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < g.parts().size(); i++) if (parts.get(g.parts().get(i).partId()).filter(d -> switch (family) {
            case CLAW -> d.slot().is(PartSlot.ARM);
            case TAIL -> d.moves().contains(MoveRules.Kind.TAIL_SLAM.id());
            case JAW -> d.slot().is(PartSlot.MOUTH) && !d.abilities().contains(Abilities.SPIT_GLAND);
            case SHOOTER -> Shot.isRanged(d.abilities());
        }).isPresent()) {
            boolean space = family == Family.SHOOTER && Shot.of(parts.get(g.parts().get(i).partId()).orElseThrow().abilities()).filter(Shot::fromSpace).isPresent();
            if (space && out.isEmpty()) return out;
            if (!space) out.add(i);
        }
        return out;
    }

    /** The one it does go on: the first of them, or -1 for a body that has none. */
    public static int place(Genome g, Family family, PartLookup parts) {
        List<Integer> all = places(g, family, parts);
        return all.isEmpty() ? -1 : all.getFirst();
    }

    /** The body, with a part for a weapon of this family to be drawn on if it has none; empty if it can't take one. A mouth takes the place of the one it has: a body shows only one. */
    public static Optional<Genome> ready(Genome body, Family family, PartLookup parts) {
        if (place(body, family, parts) >= 0) return Optional.of(body);
        PartDefinition d = parts.get(switch (family) {
            case CLAW -> "primordia:arm_claw";
            case TAIL -> "primordia:tail_blade";
            case JAW -> MOUTH;
            case SHOOTER -> SPITTER;
        }).orElse(null);
        if (d == null) return Optional.empty();
        Genome bare = d.slot().is(PartSlot.MOUTH) ? body.withParts(body.parts().stream().filter(p -> parts.get(p.partId()).filter(x -> x.slot().is(PartSlot.MOUTH)).isEmpty()).toList()) : body;
        return Optional.of(GenomeEdits.addPart(bare, d)).filter(g -> place(g, family, parts) >= 0);
    }

    /** {@code g} as it is drawn with all of these on. Only for drawing. */
    public static Genome on(Genome g, List<Design> all, PartLookup parts) {
        for (Design d : all) g = on(g, d, parts);
        return g;
    }

    /** {@code g} as it is drawn with the weapon on, or itself if it has nothing to wear it on. Only for drawing. */
    public static Genome on(Genome g, Design d, PartLookup parts) {
        int at = place(g, d.family(), parts);
        if (at < 0) return g;
        List<PartPlacement> now = new ArrayList<>(g.parts());
        PartPlacement p = now.get(at);
        now.set(at, new PartPlacement(PREFIX + (d.family() == Family.SHOOTER && parts.get(p.partId()).filter(x -> x.slot().is(PartSlot.MOUTH)).isPresent() ? ON_MOUTH : "") + d.code(), p.seg(), p.angleDeg(), p.offset(), p.scale(), p.mirror(), p.shape()));
        return g.withParts(now);
    }

    /** The same parts, and weapons as well. */
    public static PartLookup with(PartLookup parts) {
        return id -> is(id) ? design(id).map(d -> new PartDefinition(id, switch (d.family()) {
            case CLAW -> PartSlot.ARM;
            case TAIL -> PartSlot.DETAIL;
            case JAW -> PartSlot.MOUTH;
            case SHOOTER -> id.startsWith(ON_MOUTH, PREFIX.length()) ? PartSlot.MOUTH : PartSlot.DETAIL;
        }, 0, 0, Stats.ZERO, Set.of(), reach(d))) : parts.get(id);
    }

    /** Shoulder to wrist, in blocks: a longer bone is a longer arm. */
    static double reach(Design d) { return .35 + .567 * d.bone().size * d.boneSize() / 100; }

    /** The same art, and weapons put together from their pieces'. */
    public static ArtLookup artWith(ArtLookup art) {
        return id -> is(id) ? design(id).flatMap(d -> build(id, d, art)) : art.get(id);
    }

    private static Optional<PartArt> build(String id, Design d, ArtLookup art) {
        return switch (d.family()) {
            case CLAW -> claw(id, d, art);
            case TAIL -> tail(id, d, art);
            case JAW -> jaws(id, d, art);
            case SHOOTER -> shooter(id, d, art);
        };
    }

    /**
     * A tail grows out of the body's own: its bones as long as their size, and the collar and tip put where they end, which is where the art of the
     * bones has its {@code collar} bone.
     */
    private static Optional<PartArt> tail(String id, Design d, ArtLookup art) {
        PartArt bone = art.get(ART + d.bone().id()).orElse(null), root = art.get(ART + d.spur().id()).orElse(null), collar = art.get(ART + d.knuckle().id()).orElse(null), tip = art.get(ART + d.blade().id()).orElse(null);
        if (bone == null || root == null || collar == null || tip == null) return Optional.empty();
        PartArt all = placed(bone, d.boneSize() / 100.0, Vec3.ZERO);
        Vec3 end = all.geo().bone("collar").map(GeoModel.Bone::pivot).orElse(Vec3.ZERO);
        all = all.joined(root, "").joined(placed(collar, 1, end), "").joined(placed(tip, 1, end), "");
        return Optional.of(new PartArt(id, all.geo(), all.texture(), all.mask(), all.glow(), all.anim()));
    }

    /** Jaws: both of them as big as their size, and the teeth put at the front, which is where the art of the bones has its {@code lip}. They bite as any mouth does. */
    private static Optional<PartArt> jaws(String id, Design d, ArtLookup art) {
        PartArt bone = art.get(ART + d.bone().id()).orElse(null), hinge = art.get(ART + d.spur().id()).orElse(null), brow = art.get(ART + d.knuckle().id()).orElse(null), teeth = art.get(ART + d.blade().id()).orElse(null), mouth = art.get(MOUTH).orElse(null);
        if (bone == null || hinge == null || brow == null || teeth == null || mouth == null) return Optional.empty();
        PartArt all = placed(bone, d.boneSize() / 100.0, Vec3.ZERO);
        Vec3 lip = all.geo().bone("lip").map(GeoModel.Bone::pivot).orElse(Vec3.ZERO);
        all = all.joined(hinge, "").joined(brow, "").joined(placed(teeth, 1, lip), "");
        return Optional.of(new PartArt(id, all.geo(), all.texture(), all.mask(), all.glow(), mouth.anim()));
    }

    /** A shooter: a barrel as long as its size, with the muzzle and the dart put at its end, which is where its art has the bone {@code end}. It jerks as a spitter's does. */
    private static Optional<PartArt> shooter(String id, Design d, ArtLookup art) {
        PartArt barrel = art.get(ART + d.bone().id()).orElse(null), sac = art.get(ART + d.spur().id()).orElse(null), muzzle = art.get(ART + d.knuckle().id()).orElse(null), dart = art.get(ART + d.blade().id()).orElse(null), spitter = art.get(SPITTER).orElse(null);
        if (barrel == null || sac == null || muzzle == null || dart == null || spitter == null) return Optional.empty();
        PartArt all = placed(barrel, d.boneSize() / 100.0, Vec3.ZERO);
        Vec3 end = all.geo().bone("end").map(GeoModel.Bone::pivot).orElse(Vec3.ZERO);
        all = all.joined(sac, "").joined(placed(muzzle, 1, end), "").joined(placed(dart, 1, end), "");
        return Optional.of(new PartArt(id, all.geo(), all.texture(), all.mask(), all.glow(), spitter.anim()));
    }

    private static PartArt placed(PartArt a, double k, Vec3 by) { return new PartArt(a.partId(), a.geo().placed(k, by), a.texture(), a.mask(), a.glow(), a.anim()); }

    private static Optional<PartArt> claw(String id, Design d, ArtLookup art) {
        PartArt all = art.get(ART + d.bone().id()).orElse(null), blade = art.get(ART + d.blade().id()).orElse(null), knuckle = art.get(ART + d.knuckle().id()).orElse(null);
        if (all == null || blade == null || knuckle == null) return Optional.empty();
        PartArt spur = d.spur() == Piece.NO_SPUR ? null : art.get(ART + d.spur().id()).orElse(null);
        // Their bones already have the names an arm's have, so each finds its own place.
        if (spur != null) all = all.joined(spur, "");
        all = all.joined(knuckle, "").joined(blade, "");
        return Optional.of(new PartArt(id, all.geo(), all.texture(), all.mask(), all.glow(), blade.anim()));
    }

    /** Which piece each of these boxes of a {@code family}'s weapon drawn on {@code g} belongs to, told by where on the weapon's sheet its skin is; null for a box of anything else. */
    public static List<Slot> slots(CreatureLook look, Genome g, Family family, List<OrientedBox> boxes, ArtLookup art) {
        String id = g.parts().stream().map(PartPlacement::partId).filter(p -> design(p).filter(d -> d.family() == family).isPresent()).findFirst().orElse(null);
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
    static CreatureLook.Shrunk blade(String partId, GeoModel geo) {
        return design(partId).map(d -> {
            double by = d.sizeOf(Slot.BLADE) / 100.0;
            return switch (d.family()) {
                case CLAW -> new CreatureLook.Shrunk("grip_", by, BLADE_ROOT);
                case TAIL -> new CreatureLook.Shrunk("tip_", by, root(geo, "tip_0"));
                case JAW -> new CreatureLook.Shrunk("teeth_", by, root(geo, "teeth_0"));
                case SHOOTER -> new CreatureLook.Shrunk("dart_", by, root(geo, "dart_0"));
            };
        }).orElse(null);
    }

    private static Vec3 root(GeoModel geo, String bone) { return geo.bone(bone).map(GeoModel.Bone::pivot).orElse(Vec3.ZERO); }
}
