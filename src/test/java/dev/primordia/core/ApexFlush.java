package dev.primordia.core;

import com.google.gson.JsonParser;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.ApexLook;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.GeoModel;
import dev.primordia.core.look.PartArt;
import dev.primordia.core.look.Skin;
import dev.primordia.core.wild.ApexDesign;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Works out how much bigger to draw some cubes of each apex, so that no two of its faces lie in one place and flicker through each
 * other ({@link FlushFaces}). It prints a line for each: the part, the cube's number in its file, and its "inflate" in pixels, which
 * tools/art/redesign/unflush.py writes into the part's geo.json. Run that after drawing an apex anew.
 */
final class ApexFlush {
    private ApexFlush() {}

    /** How much bigger a cube is made at a time, in pixels, how often, and how near two faces may come: a little stricter than the test. */
    private static final double STEP = 0.07, NEAR = FlushFaces.NEAR * 1.3;
    private static final int ROUNDS = 25;
    /** The poses looked at: standing and walking, as its loose pieces sway. */
    private static final int POSES = 16;

    public static void main(String[] args) throws IOException {
        ArtLookup art = RealParts.art();
        Map<String, double[]> bigger = new TreeMap<>();
        for (Path f : Files.list(Path.of("src/main/resources/data/primordia/apex")).sorted().toList()) {
            Genome g = ApexDesign.read(JsonParser.parseString(Files.readString(f)).getAsJsonObject(), new UUID(1, 2), RealParts.PARTS);
            CreatureRig rig = new CreatureRig(g, RealParts.PARTS);
            List<String[]> from = from(g, rig, art);
            int left = 1;
            for (int round = 0; round < ROUNDS && left > 0; round++) {
                left = 0;
                var poses = poses(g, rig, with(art, bigger));
                Set<String> grow = new TreeSet<>();
                for (FlushFaces.Shared s : FlushFaces.lasting(poses, legs(from), NEAR, OFTEN - 1)) {
                    String[] a = from.get(s.a()), b = from.get(s.b());
                    if (a == null && b == null || a != null && b != null && name(a).equals(name(b))) {
                        System.err.println(f.getFileName() + ": nothing to make bigger for " + s);
                        continue;
                    }
                    left++;
                    if (round == ROUNDS - 1) System.err.println(f.getFileName() + ": left " + s + " " + Arrays.toString(a) + Arrays.toString(b));
                    // Always the same one of two, and never both at once, or they would stay level.
                    String one = a == null || b != null && name(a).compareTo(name(b)) < 0 ? name(b) : name(a), other = a == null || b == null ? "" : one.equals(name(a)) ? name(b) : name(a);
                    if (!grow.contains(other)) grow.add(one);
                }
                for (String s : grow) {
                    String[] c = s.split(" ");
                    bigger.computeIfAbsent(c[0], k -> new double[cubes(art.get(k).orElseThrow())])[Integer.parseInt(c[1])] += STEP;
                }
            }
            System.err.println(f.getFileName() + ": " + (left == 0 ? "clear" : left + " left"));
        }
        for (var e : bigger.entrySet()) for (int i = 0; i < e.getValue().length; i++)
            if (e.getValue()[i] > 0) System.out.printf(java.util.Locale.ROOT, "%s %d %.2f%n", e.getKey().substring(e.getKey().indexOf(':') + 1), i, e.getValue()[i]);
    }

    /** A cube's name, in the order of its file. */
    private static String name(String[] cube) { return cube[0] + " " + "0".repeat(4 - cube[1].length()) + cube[1]; }

    /** In how many of the poses two faces must share a place to flicker. */
    static final int OFTEN = 3;

    /** What {@link FlushFaces} finds on an apex as its files draw it. */
    static List<FlushFaces.Shared> shared(Genome g, ArtLookup art) {
        CreatureRig rig = new CreatureRig(g, RealParts.PARTS);
        return FlushFaces.lasting(poses(g, rig, art), legs(from(g, rig, art)), FlushFaces.NEAR, OFTEN);
    }

    /** Which leg each box is of, or -1: a leg's cubes are drawn in the order of its file, one leg after another. */
    private static int[] legs(List<String[]> from) {
        int[] out = new int[from.size()];
        int leg = -1;
        for (int i = 0; i < out.length; i++) {
            String[] f = from.get(i);
            boolean on = f != null && f[0].contains(":leg_");
            if (on && f[1].equals("0")) leg++;
            out[i] = on ? leg : -1;
        }
        return out;
    }

    private static List<List<OrientedBox>> poses(Genome g, CreatureRig rig, ArtLookup art) {
        CreatureLook look = CreatureLook.build(g, RealParts.PARTS, rig, art);
        List<List<OrientedBox>> out = new ArrayList<>();
        for (int i = 0; i < POSES; i++) {
            CreatureRig.Motion m = new CreatureRig.Motion(i % 2 == 0 ? 0 : i / 7.0, 0.37 * i, 0, i % 2);
            out.add(look.mesh(RealParts.PARTS, rig, rig.pose(m, CreatureRig.FLAT), m, 0, new FaceInput(0, 0, 0, false, false)).boxes());
        }
        return out;
    }

    /** The part and cube each box is drawn from, by its picture's place on the creature's sheet; null for one that isn't an apex's own. */
    @SuppressWarnings("unchecked")
    private static List<String[]> from(Genome g, CreatureRig rig, ArtLookup art) {
        CreatureLook look = CreatureLook.build(g, RealParts.PARTS, rig, art);
        Map<String, int[]> sheets;
        try {
            var field = CreatureLook.class.getDeclaredField("sheetAt");
            field.setAccessible(true);
            sheets = (Map<String, int[]>) field.get(look);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        Map<String, String[]> cubes = new HashMap<>();
        for (var e : sheets.entrySet()) {
            // A leg's art goes by the name of the part it stands in for; the drawing it was taken from is told by its cubes.
            String id = apexArt(e.getKey(), g, art);
            if (id == null) continue;
            int n = 0;
            for (GeoModel.Bone b : art.get(id).orElseThrow().geo().bones()) for (GeoModel.Cube c : b.cubes()) {
                float[] uv = Skin.box(e.getValue()[0] + c.u(), e.getValue()[1] + c.v(), c.px().x(), c.px().y(), c.px().z(), false).uv();
                if (cubes.put(Arrays.toString(uv), new String[]{id, String.valueOf(n++)}) != null) System.err.println(id + ": two cubes share a picture, " + (n - 1));
            }
        }
        List<String[]> out = new ArrayList<>();
        for (OrientedBox b : poses(g, rig, art).get(0)) out.add(b.skin() == null ? null : cubes.get(Arrays.toString(b.skin().uv())));
        return out;
    }

    private static String apexArt(String id, Genome g, ArtLookup art) {
        if (id.contains("_apex_")) return id;
        var def = RealParts.PARTS.get(id).orElse(null);
        if (def == null || ApexLook.covers(def)) return null;
        String limb = ApexLook.limb(ApexLook.of(g), def);
        return art.get(limb).isPresent() ? limb : null;
    }

    private static int cubes(PartArt art) { return art.geo().bones().stream().mapToInt(b -> b.cubes().size()).sum(); }

    /** The art with some cubes made bigger, over what its files say. */
    private static ArtLookup with(ArtLookup art, Map<String, double[]> bigger) {
        return id -> {
            double[] by = bigger.get(id);
            if (by == null) return art.get(id);
            PartArt a = art.get(id).orElseThrow();
            int[] n = {0};
            GeoModel geo = a.geo();
            var bones = geo.bones().stream().map(b -> new GeoModel.Bone(b.name(), b.parent(), b.pivot(), b.rotation(), b.cubes().stream().map(c ->
                    new GeoModel.Cube(c.origin(), c.size(), c.u(), c.v(), by[n[0]++], c.pivot(), c.rotation(), c.px())).toList(), b.held())).toList();
            return Optional.of(new PartArt(a.partId(), new GeoModel(geo.textureWidth(), geo.textureHeight(), bones, geo.frameU(), geo.frameV()), a.texture(), a.mask(), a.glow(), a.anim()));
        };
    }
}
