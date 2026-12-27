package dev.primordia.core.wild;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.BodyBuild;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.PartShape;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.core.look.ApexLook;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Reads an apex's design file: a name, body length, paint and part list. A design may also name a sculpted
 * {@code "body"} ({@link ApexLook}) and give the {@code "spine"} it was drawn on (rows of place, girth, bend), its
 * {@code "build"} (depth, head width, head height), where its pairs of {@code "legs"} and {@code "arms"} go, and a {@code "size"} for all of that
 * at once, since every apex stands at twice its design.
 */
public final class ApexDesign {
    private ApexDesign() {}

    /** The spine of a design that gives none. */
    private static final List<SpineSegment> SPINE = List.of(new SpineSegment(0, 0.26, 0), new SpineSegment(0.5, 0.42, 0), new SpineSegment(1, 0.24, 8));

    /** @param id the species id, which is the design's author too */
    public static Genome read(JsonObject json, UUID id, PartLookup lookup) {
        String name = json.get("name").getAsString();
        JsonObject p = json.getAsJsonObject("paint");
        Paint paint = new Paint(Integer.parseInt(p.get("base").getAsString(), 16), Integer.parseInt(p.get("accent").getAsString(), 16),
                Integer.parseInt(p.get("detail").getAsString(), 16), p.get("pattern").getAsString());
        double size = json.has("size") ? json.get("size").getAsDouble() : 1;
        List<SpineSegment> spine = SPINE;
        if (json.has("spine")) {
            spine = new ArrayList<>();
            for (JsonElement e : json.getAsJsonArray("spine")) {
                double[] r = numbers(e.getAsJsonArray());
                spine.add(new SpineSegment(r[0], r[1] * size, r[2]));
            }
        }
        Genome g = new Genome(Genome.CURRENT_FORMAT, id, name, id, List.copyOf(spine), json.get("length").getAsDouble() * size, List.of(), paint, 1, 0);
        if (json.has("build")) {
            double[] b = numbers(json.getAsJsonArray("build"));
            g = g.withBuild(new BodyBuild(b[0], b[1], b[2]));
        }
        for (var e : json.getAsJsonArray("parts")) {
            g = GenomeEdits.addPart(g, lookup.get(e.getAsString())
                    .orElseThrow(() -> new IllegalStateException("Apex " + name + " names an unknown part " + e.getAsString())));
        }
        if (json.has("legs")) g = limbs(g, PartSlot.LEG, json.getAsJsonObject("legs"), size, lookup);
        if (json.has("arms")) g = limbs(g, PartSlot.ARM, json.getAsJsonObject("arms"), size, lookup);
        if (json.has("body")) {
            List<PartPlacement> parts = new ArrayList<>(g.parts());
            parts.add(new PartPlacement(ApexLook.body(json.get("body").getAsString()), 0.5, 0, Vec3.ZERO, size, false));
            g = g.withParts(parts);
        }
        return g;
    }

    /** Puts its pairs of legs or arms, in the order they are listed, at the places in {@code "at"}, all of one size. */
    private static Genome limbs(Genome g, PartSlot slot, JsonObject limbs, double size, PartLookup lookup) {
        double[] at = numbers(limbs.getAsJsonArray("at"));
        double angle = limbs.has("angle") ? limbs.get("angle").getAsDouble() : 90, bend = limbs.has("bend") ? limbs.get("bend").getAsDouble() : 0;
        PartShape shape = PartShape.DEFAULT.withLength(limbs.get("length").getAsDouble()).withBend(bend);
        List<PartPlacement> parts = new ArrayList<>(g.parts());
        int pair = 0;
        for (int i = 0; i < parts.size() && pair < at.length; i++) {
            PartPlacement p = parts.get(i);
            if (lookup.get(p.partId()).filter(d -> d.slot().is(slot)).isEmpty()) continue;
            parts.set(i, new PartPlacement(p.partId(), at[pair++], angle, Vec3.ZERO, limbs.get("scale").getAsDouble() * size, true, shape));
        }
        return g.withParts(parts);
    }

    private static double[] numbers(JsonArray row) {
        return row.asList().stream().mapToDouble(JsonElement::getAsDouble).toArray();
    }
}
