package dev.primordia.core;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.PartArt;
import dev.primordia.core.look.SeaFace;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.tidepool.SwimParts;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/** Parts have drawings of their own, and a Spawnling's mouths are drawn for the sea and not as a land animal's snout. */
final class SeaFaceTests {
    private SeaFaceTests() {}

    /** Shown by the hide of the body itself, so they have nothing to draw ({@code Hide}). */
    private static final Set<String> HIDES = Set.of("primordia:body_fur", "primordia:body_shell");

    static void run() {
        var art = RealParts.art();
        Set<String> bare = new TreeSet<>();
        for (String id : RealParts.ALL.keySet()) if (!HIDES.contains(PartTiers.baseOf(id)) && art.get(id).isEmpty()) bare.add(id);
        CoreTests.check("Every part has a drawing, not a plain box: " + bare, bare.isEmpty());

        Set<String> swim = new TreeSet<>(SwimParts.UNLOCK_STEP.keySet());
        swim.addAll(SwimParts.FOUND_ON.keySet());
        for (String mouth : swim) {
            if (!mouth.startsWith("primordia:mouth_")) continue;
            Genome sea = wearing(SwimParts.starter(new UUID(3, 7), "x"), mouth);
            CoreTests.check("A Spawnling has a sea face with " + mouth, SeaFace.of(sea, RealParts.PARTS));
            boolean drawn = art.get(mouth + "_sea").isPresent(); // the sucker is a mouth of the sea wherever it is worn
            PartArt own = art.get(drawn ? mouth + "_sea" : mouth).orElseThrow();
            CoreTests.check(mouth + " is drawn for the sea on a Spawnling", worn(sea, art).contains(own.partId()) && (!drawn || !worn(sea, art).contains(mouth)));
            double out = own.geo().bones().stream().filter(b -> !b.name().startsWith("feeler")).flatMap(b -> b.cubes().stream()).mapToDouble(c -> -c.origin().z()).max().orElse(0);
            CoreTests.check(mouth + " has no snout: it reaches " + out + " pixels ahead of the face", out <= 4);

            Genome land = GenomeEdits.addPart(sea, RealParts.PARTS.get("primordia:leg_stout").orElseThrow());
            CoreTests.check("With legs it has a land face", !SeaFace.of(land, RealParts.PARTS));
            CoreTests.check(mouth + " is as it was on land", worn(land, art).contains(mouth) && !worn(land, art).contains(mouth + "_sea"));
        }
    }

    /** The drawings a body is made with. */
    private static Set<String> worn(Genome g, ArtLookup art) {
        Set<String> out = new TreeSet<>();
        CreatureLook.build(g, RealParts.PARTS, new CreatureRig(g, RealParts.PARTS), id -> {
            var a = art.get(id);
            if (a.isPresent()) out.add(id);
            return a;
        });
        return out;
    }

    private static Genome wearing(Genome g, String mouth) {
        List<PartPlacement> parts = new ArrayList<>(g.parts());
        parts.replaceAll(p -> p.partId().startsWith("primordia:mouth_") ? new PartPlacement(mouth, p.seg(), p.angleDeg(), p.offset(), p.scale(), p.mirror(), p.shape()) : p);
        return g.withParts(parts);
    }
}
