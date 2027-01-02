package dev.primordia.core.look;

import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.skill.Bearing;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillParts;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The marks that use leaves on a body (docs/skills.md, "Practice shows"): what it hits with grows paler, as if polished, and chipped,
 * and the hide of a body that has met many blows has scars. Only paint on a copy of its skin: no box moves and no number changes.
 */
public final class UseMarks {
    private UseMarks() {}

    /** The skills that leave marks, and the order they have in {@link #of}. */
    private static final List<Skill> MARKING = List.of(Skill.TAIL, Skill.CLAWS, Skill.EVADING);
    /** By stage: how far toward {@link #IVORY} a polished spot goes, the share of spots that are chipped, and how many scars there are. */
    private static final double[] POLISH = {0, 0.08, 0.2, 0.32}, CHIPS = {0, 0.03, 0.07, 0.12};
    private static final int[] SCARS = {0, 1, 3, 5};
    private static final int IVORY = 0xFFF6DF, SCAR = 0xE0BFAE;
    /** How dark a chip is, and how pale a scar and how dark its lower edge. */
    private static final double CHIP = 0.58, PALE = 0.55, EDGE = 0.72;

    /** What of a body's bearing ({@link Bearing#pack}) leaves marks: 0 for a body with none, and the same for every body that has the same marks. */
    public static int of(int bearing) {
        int out = 0;
        for (int i = 0; i < MARKING.size(); i++) out |= Bearing.in(bearing, MARKING.get(i)).orElse(Bearing.CLUMSY).ordinal() << 2 * i;
        return out;
    }

    private static int stage(int marks, Skill s) { return marks >> 2 * MARKING.indexOf(s) & 3; }

    /** The skill that wears a part: Tail and horns what its own Heavy moves are made with, Claws and jaws any other mouth or arm. */
    public static Optional<Skill> wornBy(PartDefinition part) {
        if (part.moves().stream().anyMatch(m -> MoveRules.Kind.byId(m).filter(SkillParts.TAIL::contains).isPresent())) return Optional.of(Skill.TAIL);
        return part.slot().is(PartSlot.MOUTH) || part.slot().is(PartSlot.ARM) ? Optional.of(Skill.CLAWS) : Optional.empty();
    }

    /**
     * A body's skin with its marks.
     *
     * @param skin  the look's atlas as it is drawn, shaded or not; it isn't changed
     * @param rest  the look's mesh as it stands at rest
     * @param marks {@link #of}
     */
    public static Img on(CreatureLook look, Img skin, CreatureLook.Mesh rest, PartLookup parts, int marks) {
        Img out = new Img(skin.w(), skin.h(), skin.argb().clone());
        boolean[] done = new boolean[out.argb().length];
        List<PartPlacement> placed = look.genome().parts();
        for (int i = 0; i < rest.boxes().size(); i++) {
            int owner = i < rest.owners().size() ? rest.owners().get(i) : -1;
            OrientedBox b = rest.boxes().get(i);
            if (owner < 0 || owner >= placed.size() || b.skin() == null) continue;
            String id = placed.get(owner).partId();
            if (WeaponLook.is(id)) continue; // a made thing, which its owner swaps for another
            int stage = parts.get(id).flatMap(UseMarks::wornBy).map(s -> stage(marks, s)).orElse(0);
            if (stage > 0) wear(look, out, done, b.skin(), id, stage);
        }
        scars(look, out, rest, SCARS[stage(marks, Skill.EVADING)]);
        return out;
    }

    // ---- polish and chips ----------------------------------------------------------------------------------------

    private static void wear(CreatureLook look, Img out, boolean[] done, Skin skin, String id, int stage) {
        PartArt art = look.art(id);
        int[] at = look.sheetAt(id);
        if (art == null || at == null) return;
        boolean bone = bony(art);
        for (int f = 0; f < 6; f++) {
            int[] r = face(out, skin, f);
            for (int y = r[1]; y < r[3]; y++) for (int x = r[0]; x < r[2]; x++) {
                int k = y * out.w() + x, sx = x - at[0], sy = y - at[1];
                if (done[k] || sx < 0 || sy < 0 || sx >= art.texture().w() || sy >= art.texture().h()) continue;
                int c = look.atlas().get(x, y);
                if (Img.alpha(c) < 128 || lit(look, x, y) || !(bone ? art.channel(sx, sy) == 3 && bone(c) : art.channel(sx, sy) == 2)) continue;
                done[k] = true;
                boolean edge = x == r[0] || y == r[1] || x == r[2] - 1 || y == r[3] - 1;
                double chipped = Quirks.hash(look.seed(), sx, sy, 71);
                int was = out.get(x, y);
                // Edges break first, and are rubbed palest.
                out.set(x, y, chipped < CHIPS[stage] * (edge ? 1.6 : 0.5) ? dark(was, CHIP) : to(was, IVORY, POLISH[stage] * (edge ? 1.25 : 1)));
            }
        }
    }

    /** Whether a part has horn, claw or tooth of its own to wear; one that has none, such as a pincer, wears where it is painted in the body's third colour. */
    private static boolean bony(PartArt art) {
        int bone = 0, detail = 0;
        for (int y = 0; y < art.texture().h(); y++) for (int x = 0; x < art.texture().w(); x++) {
            int ch = art.channel(x, y);
            if (ch == 2) detail++;
            else if (ch == 3 && bone(art.texture().get(x, y))) bone++;
        }
        return bone * 5 >= detail;
    }

    /** The warm pale colours that horn, claws and teeth are drawn in, and neither gums nor the dark of a mouth. */
    static boolean bone(int c) {
        int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
        return r >= 0x60 && r >= g && g > b && r - g < 40;
    }

    // ---- scars ---------------------------------------------------------------------------------------------------

    /** One that there is room for: where it starts on the skin, how long it is, and whether it slants the other way. */
    private record Scar(int x, int y, int length, boolean back) {
        int at(int k) { return back ? x + length - 1 - k : x + k; }
    }

    /** Scars lie on the two flanks in turn, each where all of it can be seen. A body keeps those it has and gets more. */
    private static void scars(CreatureLook look, Img out, CreatureLook.Mesh rest, int many) {
        if (many == 0) return;
        List<List<Scar>> flanks = List.of(new ArrayList<>(), new ArrayList<>());
        List<int[]> sides = new ArrayList<>();
        List<OrientedBox> boxes = rest.boxes(), solid = new ArrayList<>();
        for (int i = 0; i < boxes.size(); i++) if (i >= rest.bodyBoxes() || boxes.get(i).skin() == null || !coat(out, boxes.get(i).skin())) solid.add(boxes.get(i));
        for (int i = 0; i < Math.min(rest.bodyBoxes(), boxes.size()); i++) {
            OrientedBox b = boxes.get(i);
            if (b.skin() == null || !solid.contains(b) || i >= rest.headFrom() && i < rest.headTo() || i < rest.owners().size() && rest.owners().get(i) >= 0) continue;
            for (int f = 0; f < 2; f++) {
                if (Math.abs(b.faceNormal(f).x()) < 0.6) continue;
                int[] r = face(out, b.skin(), f);
                int w = r[2] - r[0], h = r[3] - r[1];
                if (w < SHORT || h <= SHORT) continue;
                sides.add(r);
                boolean[] seen = new boolean[w * h];
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) seen[y * w + x] = Img.alpha(out.get(r[0] + x, r[1] + y)) >= 128 && !hidden(solid, b, f, (x + 0.5) / w, (y + 0.5) / h);
                for (int length = SHORT; length <= Math.min(LONG, Math.min(w, h - 1)); length++) for (int y = 0; y + length < h; y++) for (int x = 0; x + length <= w; x++) for (boolean back : new boolean[]{false, true}) {
                    Scar s = new Scar(x, y, length, back);
                    boolean all = true;
                    for (int k = 0; k < length; k++) all &= seen[(y + k) * w + s.at(k)];
                    if (all) flanks.get(b.faceNormal(f).x() < 0 ? 0 : 1).add(new Scar(r[0] + x, r[1] + y, length, back));
                }
            }
        }
        for (int n = 0; n < many; n++) {
            List<Scar> room = flanks.get(n & 1).isEmpty() ? flanks.get(1 - (n & 1)) : flanks.get(n & 1);
            if (room.isEmpty()) return;
            Scar s = room.get((int) (room.size() * Quirks.hash(look.seed(), n, 1, 72)));
            for (int k = 0; k < s.length; k++) {
                // A dark edge under it, and on no other side's picture.
                for (int[] r : sides) if (s.x >= r[0] && s.x < r[2] && s.y >= r[1] && s.y < r[3]) paint(look, out, r, s.at(k), s.y + k + 1, 0);
                paint(look, out, null, s.at(k), s.y + k, 1);
            }
            for (List<Scar> l : flanks) l.removeIf(o -> o.x < s.x + s.length + 1 && s.x < o.x + o.length + 1 && o.y < s.y + s.length + 1 && s.y < o.y + o.length + 1);
        }
    }

    private static final int SHORT = 3, LONG = 5;

    /** Whether a box of the body is fur or a pattern over another: its picture is clear in places. */
    private static boolean coat(Img img, Skin skin) {
        int clear = 0, all = 0;
        for (int f = 0; f < 2; f++) {
            int[] r = face(img, skin, f);
            for (int y = r[1]; y < r[3]; y++) for (int x = r[0]; x < r[2]; x++) {
                all++;
                if (Img.alpha(img.get(x, y)) < 128) clear++;
            }
        }
        return clear * 8 > all;
    }

    /** Whether a spot on a flank lies inside something else: {@code u} and {@code v} from the left and the top of its picture, 0 to 1 ({@link Skin#at}). */
    private static boolean hidden(List<OrientedBox> solid, OrientedBox b, int f, double u, double v) {
        Vec3 at = b.center().add(b.faceNormal(f).scale(b.hx() + 0.01)).add(b.ay().scale((1 - 2 * v) * b.hy())).add(b.az().scale((f == 0 ? 1 - 2 * u : 2 * u - 1) * b.hz()));
        for (OrientedBox o : solid) if (o != b && holds(o, at)) return true;
        return false;
    }

    private static void paint(CreatureLook look, Img out, int[] r, int x, int y, int pale) {
        if (r != null && (x < r[0] || y < r[1] || x >= r[2] || y >= r[3]) || Img.alpha(out.get(x, y)) < 128 || lit(look, x, y)) return;
        out.set(x, y, pale == 1 ? to(out.get(x, y), SCAR, PALE) : dark(out.get(x, y), EDGE));
    }

    private static boolean holds(OrientedBox b, Vec3 p) {
        Vec3 d = p.sub(b.center());
        return Math.abs(d.dot(b.ax())) < b.hx() && Math.abs(d.dot(b.ay())) < b.hy() && Math.abs(d.dot(b.az())) < b.hz();
    }

    // ---- pixels --------------------------------------------------------------------------------------------------

    /** Left, top, right and bottom of a side's picture. */
    private static int[] face(Img img, Skin skin, int f) {
        float[] uv = skin.uv();
        float u0 = Math.min(uv[f * 4], uv[f * 4 + 2]), u1 = Math.max(uv[f * 4], uv[f * 4 + 2]), v0 = Math.min(uv[f * 4 + 1], uv[f * 4 + 3]), v1 = Math.max(uv[f * 4 + 1], uv[f * 4 + 3]);
        return new int[]{Math.max(0, (int) Math.floor(u0 + 0.01)), Math.max(0, (int) Math.floor(v0 + 0.01)), Math.min(img.w(), (int) Math.ceil(u1 - 0.01)), Math.min(img.h(), (int) Math.ceil(v1 - 0.01))};
    }

    /** Whether a spot glows: that is drawn over the skin, and would hide a mark. */
    private static boolean lit(CreatureLook look, int x, int y) {
        Img glow = look.glows() ? look.glow() : null;
        return glow != null && x < glow.w() && y < glow.h() && (glow.get(x, y) & 0xFFFFFF) != 0;
    }

    private static int to(int c, int rgb, double k) {
        int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
        return c & 0xFF000000 | (int) (r + ((rgb >> 16 & 255) - r) * k) << 16 | (int) (g + ((rgb >> 8 & 255) - g) * k) << 8 | (int) (b + ((rgb & 255) - b) * k);
    }

    private static int dark(int c, double k) {
        return c & 0xFF000000 | (int) ((c >> 16 & 255) * k) << 16 | (int) ((c >> 8 & 255) * k) << 8 | (int) ((c & 255) * k);
    }
}
