package dev.primordia.core.look;

import dev.primordia.core.anim.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A part's Bedrock geometry (format 1.12.0, as Blockbench exports it): bones with pivots and box-UV cubes, in
 * pixels. Only what parts use is read: bone name, parent, pivot, rotation; cube origin, size, uv, inflate.
 *
 * <p>Model space: the part faces north (-Z), up is +Y, +X is outward for side parts. The rig places the socket
 * bone's origin on the body and mirrors side parts.
 *
 * <p>Eye parts may set "primordia:frames": [u, v] in the description: how far apart (pixels) the expression frames
 * sit across the sheet, and the pupil rows down it. Without it the stride is the eye cube's own box-UV block.
 */
public record GeoModel(int textureWidth, int textureHeight, List<Bone> bones, int frameU, int frameV, Map<String, Bone> byName) {
    public GeoModel(int textureWidth, int textureHeight, List<Bone> bones) {
        this(textureWidth, textureHeight, bones, 0, 0);
    }

    /** {@code byName} is made here from the bones: bodies ask for bones by name many times a frame, and a search of the list each time cost a tenth of a frame in a town. */
    public GeoModel(int textureWidth, int textureHeight, List<Bone> bones, int frameU, int frameV) {
        this(textureWidth, textureHeight, bones, frameU, frameV, index(bones));
    }

    /** Each name's first bone, as a search of the list from its start finds it. */
    private static Map<String, Bone> index(List<Bone> bones) {
        Map<String, Bone> by = new HashMap<>(bones.size() * 2);
        for (Bone b : bones) by.putIfAbsent(b.name, b);
        return by;
    }

    /**
     * @param pivot    point the cube turns about (pixels); only used when rotation isn't zero
     * @param rotation degrees about the model's X, then Y, then Z axes, right-handed: +X tips the top toward +Z
     *                 (the back), so a positive X rotation leans a spike backwards
     * @param px       its size on the texture, in the sheet's pixels: more than {@code size} in a part drawn finer (primordia:grain)
     */
    public record Cube(Vec3 origin, Vec3 size, int u, int v, double inflate, Vec3 pivot, Vec3 rotation, Vec3 px) {
        /** A cube drawn at one pixel of its sheet to each of its own. */
        public Cube(Vec3 origin, Vec3 size, int u, int v, double inflate, Vec3 pivot, Vec3 rotation) {
            this(origin, size, u, v, inflate, pivot, rotation, size);
        }

        public Vec3 centre() { return origin.add(size.scale(0.5)); }
    }

    /**
     * @param held for a piece of skin ("primordia:skin"), the three corners that hold it, each a point of the resting model carried by a bone:
     *             its flat cubes are pulled along with them, so a wing's skin stretches and folds between the fingers. Empty for any other bone
     */
    public record Bone(String name, String parent, Vec3 pivot, Vec3 rotation, List<Cube> cubes, List<Corner> held) {
        public Bone(String name, String parent, Vec3 pivot, Vec3 rotation, List<Cube> cubes) { this(name, parent, pivot, rotation, cubes, List.of()); }
    }

    /** A point of the resting model, in pixels, that goes where a bone goes. */
    public record Corner(String bone, Vec3 at) {}

    /** The whole model {@code k} times as big about its origin and then moved. Its texture stays as it was. */
    GeoModel placed(double k, Vec3 by) {
        return new GeoModel(textureWidth, textureHeight, bones.stream().map(b -> new Bone(b.name, b.parent, b.pivot.scale(k).add(by), b.rotation,
                b.cubes.stream().map(c -> new Cube(c.origin.scale(k).add(by), c.size.scale(k), c.u, c.v, c.inflate * k, c.pivot.scale(k).add(by), c.rotation, c.px)).toList(),
                b.held.stream().map(h -> new Corner(h.bone, h.at.scale(k).add(by))).toList())).toList(), frameU, frameV);
    }

    /** True if this bone is {@code name} or sits under it. */
    public boolean under(Bone b, String name) {
        for (Bone c = b; c != null; c = c.parent == null ? null : byName.get(c.parent)) if (c.name.equals(name)) return true;
        return false;
    }

    public Optional<Bone> bone(String name) {
        return Optional.ofNullable(byName.get(name));
    }

    @SuppressWarnings("unchecked")
    public static GeoModel parse(String json) {
        Map<String, Object> root = (Map<String, Object>) Json.parse(json);
        Map<String, Object> g = (Map<String, Object>) ((List<Object>) root.get("minecraft:geometry")).get(0);
        Map<String, Object> desc = (Map<String, Object>) g.get("description");
        // A finer part is drawn at more pixels than one to a model pixel: its numbers count the sheet's pixels.
        double fine = desc.get("primordia:grain") instanceof Number n ? 1 / n.doubleValue() : 1;
        List<Bone> bones = new ArrayList<>();
        for (Object e : (List<Object>) g.get("bones")) {
            Map<String, Object> b = (Map<String, Object>) e;
            List<Cube> cubes = new ArrayList<>();
            if (b.containsKey("cubes")) for (Object ce : (List<Object>) b.get("cubes")) {
                Map<String, Object> c = (Map<String, Object>) ce;
                if (!(c.get("uv") instanceof List<?> uv)) throw new IllegalArgumentException("cube in bone " + b.get("name") + " must use box UV");
                // A cube can be a little smaller than its whole pixels, about the same middle: plates that meet round a soft shape.
                Vec3 whole = vec(c, "size"), size = c.containsKey("primordia:size") ? vec(c, "primordia:size") : whole;
                cubes.add(new Cube(vec(c, "origin").add(whole.sub(size).scale(0.5)).scale(fine), size.scale(fine), ((Number) uv.get(0)).intValue(), ((Number) uv.get(1)).intValue(),
                        c.containsKey("inflate") ? ((Number) c.get("inflate")).doubleValue() : 0, vec(c, "pivot").scale(fine), vec(c, "rotation"), whole));
            }
            List<Corner> held = new ArrayList<>();
            if (b.get("primordia:skin") instanceof List<?> skin) for (Object s : skin) {
                List<Object> corner = (List<Object>) s;
                held.add(new Corner((String) corner.get(0), vec(Map.of("at", corner.get(1)), "at").scale(fine)));
            }
            if (!held.isEmpty() && held.size() != 3) throw new IllegalArgumentException("skin " + b.get("name") + " must have three corners");
            bones.add(new Bone((String) b.get("name"), (String) b.get("parent"), vec(b, "pivot").scale(fine), vec(b, "rotation"), List.copyOf(cubes), List.copyOf(held)));
        }
        int fu = 0, fv = 0;
        if (desc.get("primordia:frames") instanceof List<?> f) {
            fu = ((Number) f.get(0)).intValue();
            fv = ((Number) f.get(1)).intValue();
        }
        return new GeoModel(((Number) desc.get("texture_width")).intValue(), ((Number) desc.get("texture_height")).intValue(), List.copyOf(bones), fu, fv);
    }

    @SuppressWarnings("unchecked")
    private static Vec3 vec(Map<String, Object> o, String key) {
        if (!o.containsKey(key)) return Vec3.ZERO;
        List<Object> a = (List<Object>) o.get(key);
        return new Vec3(((Number) a.get(0)).doubleValue(), ((Number) a.get(1)).doubleValue(), ((Number) a.get(2)).doubleValue());
    }
}
