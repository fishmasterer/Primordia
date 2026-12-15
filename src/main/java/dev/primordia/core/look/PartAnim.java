package dev.primordia.core.look;

import dev.primordia.core.anim.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A part's animation clips, read from its anim.json (Bedrock animation format, as Blockbench exports it). Only bone
 * rotation keyframes are used, sampled with linear blending. Clips are named animation.primordia.&lt;part&gt;.&lt;clip&gt;
 * and looked up by the last word: bite, idle, flare, grip and so on.
 *
 * <p>Rotations are degrees about the model's X, Y and Z axes, the same convention as cube rotations in
 * {@link GeoModel}: +X tips a bone's front (-Z) up, so a jaw opens with a negative X. Clips are additive to the
 * part's rest pose and only animate the part's own bones.
 */
public record PartAnim(Map<String, Clip> clips) {
    public static final PartAnim NONE = new PartAnim(Map.of());

    /** One bone's rotation keyframes, times in seconds, sorted. */
    public record Track(double[] times, Vec3[] values) {
        Vec3 at(double t) {
            if (times.length == 0) return Vec3.ZERO;
            if (t <= times[0]) return values[0];
            for (int i = 1; i < times.length; i++) {
                if (t <= times[i]) {
                    double k = (t - times[i - 1]) / Math.max(1e-9, times[i] - times[i - 1]);
                    Vec3 a = values[i - 1], b = values[i];
                    return a.add(b.sub(a).scale(k));
                }
            }
            return values[values.length - 1];
        }
    }

    /** A clip: its length in seconds, whether it loops, and its bone tracks. */
    public record Clip(double length, boolean loop, Map<String, Track> bones) {
        /** Every animated bone's rotation at time t (seconds), clamped or wrapped to the clip. */
        public Map<String, Vec3> sample(double t) {
            if (loop && length > 0) t = ((t % length) + length) % length;
            else t = Math.max(0, Math.min(length, t));
            Map<String, Vec3> out = new HashMap<>();
            for (var e : bones.entrySet()) out.put(e.getKey(), e.getValue().at(t));
            return out;
        }

        /** The pose at a fraction 0..1 of the clip. */
        public Map<String, Vec3> sampleFraction(double f) {
            return sample(Math.max(0, Math.min(1, f)) * length);
        }
    }

    public Clip clip(String name) { return clips.get(name); }

    public boolean has(String name) { return clips.containsKey(name); }

    @SuppressWarnings("unchecked")
    public static PartAnim parse(String json) {
        Map<String, Object> root = (Map<String, Object>) Json.parse(json);
        Map<String, Object> anims = (Map<String, Object>) root.getOrDefault("animations", Map.of());
        Map<String, Clip> clips = new HashMap<>();
        for (var e : anims.entrySet()) {
            String full = e.getKey();
            String name = full.substring(full.lastIndexOf('.') + 1);
            Map<String, Object> a = (Map<String, Object>) e.getValue();
            double len = a.containsKey("animation_length") ? ((Number) a.get("animation_length")).doubleValue() : 0;
            boolean loop = Boolean.TRUE.equals(a.get("loop"));
            Map<String, Track> tracks = new HashMap<>();
            Map<String, Object> bones = (Map<String, Object>) a.getOrDefault("bones", Map.of());
            for (var b : bones.entrySet()) {
                Object rot = ((Map<String, Object>) b.getValue()).get("rotation");
                if (rot == null) continue;
                List<double[]> keys = new ArrayList<>();
                if (rot instanceof List<?> fixed) {
                    keys.add(new double[]{0, num(fixed.get(0)), num(fixed.get(1)), num(fixed.get(2))});
                } else {
                    for (var k : ((Map<String, Object>) rot).entrySet()) {
                        Object v = k.getValue();
                        if (v instanceof Map<?, ?> m) v = m.containsKey("post") ? m.get("post") : m.get("pre");
                        List<Object> l = (List<Object>) v;
                        keys.add(new double[]{Double.parseDouble(k.getKey()), num(l.get(0)), num(l.get(1)), num(l.get(2))});
                    }
                }
                keys.sort((x, y) -> Double.compare(x[0], y[0]));
                double[] times = new double[keys.size()];
                Vec3[] values = new Vec3[keys.size()];
                for (int i = 0; i < keys.size(); i++) {
                    times[i] = keys.get(i)[0];
                    values[i] = new Vec3(keys.get(i)[1], keys.get(i)[2], keys.get(i)[3]);
                }
                tracks.put(b.getKey(), new Track(times, values));
            }
            clips.put(name, new Clip(len, loop, Map.copyOf(tracks)));
        }
        return new PartAnim(Map.copyOf(clips));
    }

    private static double num(Object o) { return o instanceof Number n ? n.doubleValue() : Double.parseDouble(o.toString()); }
}
