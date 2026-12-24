package dev.primordia.core;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FirstPersonLook;
import dev.primordia.core.look.GeoModel;
import dev.primordia.core.look.PartAnim;
import dev.primordia.core.look.PartArt;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.Stats;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Every arm and mouth as its owner sees it in first person ({@link FirstPersonLook}), one row each: at rest, then
 * through a strike. Software rasteriser, at the game's 70 degree hand view.
 *
 * <p>Usage: java -cp ... dev.primordia.core.FirstPersonPreview out.png arm|mouth [part,part]
 */
public final class FirstPersonPreview {
    static final double[] SWINGS = {0, 0.15, 0.35, 0.6, 0.85};
    private static final Path PARTS = Path.of("src/main/resources/data/primordia/parts"), ART = Path.of("src/main/resources/assets/primordia/parts");

    /** The part ids of a slot that have art, read from the data files. */
    static List<String> ids(PartSlot slot) throws IOException {
        List<String> out = new ArrayList<>();
        try (var files = Files.list(PARTS)) {
            for (Path f : files.sorted().toList()) {
                String id = f.getFileName().toString().replace(".json", "");
                if (Files.readString(f).matches("(?s).*\"slot\"\\s*:\\s*\"" + slot.id() + "\".*") && Files.exists(ART.resolve(id).resolve("geo.json"))) out.add(id);
            }
        }
        return out;
    }

    static PartArt art(String id) throws IOException {
        Path anim = ART.resolve(id).resolve("anim.json");
        String base = "/assets/primordia/parts/" + id + "/";
        return new PartArt("primordia:" + id, GeoModel.parse(Files.readString(ART.resolve(id).resolve("geo.json"))), LookPreview.png(base + "texture.png"),
                LookPreview.png(base + "mask.png"), LookPreview.png(base + "glow.png"), Files.exists(anim) ? PartAnim.parse(Files.readString(anim)) : PartAnim.NONE);
    }

    record Worn(CreatureLook look, PartPlacement part, PartLookup parts) {}

    /** The starter wearing one arm or mouth, in the given paint. */
    static Worn wear(String id, PartSlot slot, Paint paint) throws IOException {
        Genome s = LookPreview.starter(paint);
        PartDefinition def = new PartDefinition("primordia:" + id, slot, 8, 50, new Stats(0, 0, 0, 0, 0, 0), Set.of(), 0.6);
        PartLookup parts = q -> q.equals(def.id()) ? java.util.Optional.of(def) : LookPreview.PARTS.get(q);
        List<PartPlacement> worn = new ArrayList<>();
        for (PartPlacement p : s.parts()) if (!parts.get(p.partId()).orElseThrow().slot().is(slot)) worn.add(p);
        PartPlacement p = slot.is(PartSlot.ARM) ? LookPreview.p(id, 0.72, 100, true) : LookPreview.p(id, 1, 0, false);
        worn.add(p);
        Genome g = new Genome(Genome.CURRENT_FORMAT, new UUID(id.hashCode(), 2), id, new UUID(3, 4), s.segments(), s.spineLength(), worn, paint, 1, 0);
        Map<String, PartArt> map = new HashMap<>();
        map.put("primordia:" + id, art(id));
        ArtLookup rest = LookPreview.classpathArt();
        return new Worn(CreatureLook.build(g, parts, new CreatureRig(g, parts), q -> map.containsKey(q) ? java.util.Optional.of(map.get(q)) : rest.get(q)), p, parts);
    }

    static LookPreview.Cam view(int ox, int oy, int w, int h) {
        return new LookPreview.Cam(Vec3.ZERO, new Vec3(1, 0, 0), Vec3.UP, new Vec3(0, 0, -1), h / 2.0 / Math.tan(Math.toRadians(35)), ox, oy, w, h);
    }

    static void draw(LookPreview r, LookPreview.Cam c, CreatureLook look, List<OrientedBox> boxes) {
        r.clear(0x9CC7F0, 0x4F8A38, c);
        for (OrientedBox b : boxes) r.box(c, b, look.atlas(), 0, false);
        if (look.glows()) for (OrientedBox b : boxes) if (b.skin().glow()) r.box(c, b, look.glow(), 0, true);
    }

    public static void main(String[] args) throws IOException {
        PartSlot slot = args[1].equals("mouth") ? PartSlot.MOUTH : PartSlot.ARM;
        List<String> ids = args.length > 2 && !args[2].isEmpty() ? List.of(args[2].split(",")) : ids(slot);
        int w = 384, h = 216; // 16:9
        LookPreview r = new LookPreview(w * SWINGS.length, h * ids.size());
        Paint paint = new Paint(0xB9C6D2, 0x24467A, 0xE0A33A, "solid");
        for (int i = 0; i < ids.size(); i++) {
            Worn worn = wear(ids.get(i), slot, paint);
            for (int k = 0; k < SWINGS.length; k++)
                draw(r, view(k * w, i * h, w, h), worn.look(), slot.is(PartSlot.ARM) ? FirstPersonLook.arm(worn.look(), worn.part(), SWINGS[k], 0)
                        : FirstPersonLook.mouth(worn.look(), worn.part(), SWINGS[k], 0));
        }
        r.save(args[0]);
        System.out.println(ids);
    }
}
