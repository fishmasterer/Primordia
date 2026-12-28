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

    /** The starter with a crafted claw or jaw on, as the game draws it. */
    static Worn armed(dev.primordia.core.weapon.Design d) {
        Genome body = dev.primordia.core.look.WeaponLook.ready(LookPreview.starter(Paint.DEFAULT), d.family(), RealParts.PARTS).orElseThrow();
        // A body with arms shows those, so jaws are looked at without.
        if (d.family() == dev.primordia.core.weapon.Piece.Family.JAW)
            body = body.withParts(body.parts().stream().filter(p -> !RealParts.PARTS.get(p.partId()).orElseThrow().slot().is(PartSlot.ARM)).toList());
        Genome g = dev.primordia.core.look.WeaponLook.on(body, d, RealParts.PARTS);
        CreatureLook look = CreatureLook.build(g, WeaponSheet.PARTS, new CreatureRig(g, WeaponSheet.PARTS), WeaponSheet.ART);
        PartPlacement arm = FirstPersonLook.armOf(look, WeaponSheet.PARTS);
        return new Worn(look, arm != null ? arm : FirstPersonLook.mouthOf(look, WeaponSheet.PARTS), WeaponSheet.PARTS);
    }

    static List<OrientedBox> boxes(Worn w, double swing) {
        return w.part().equals(FirstPersonLook.armOf(w.look(), w.parts())) ? FirstPersonLook.arm(w.look(), w.part(), swing, 0) : FirstPersonLook.mouth(w.look(), w.part(), swing, 0);
    }

    static LookPreview.Cam view(int ox, int oy, int w, int h) {
        return new LookPreview.Cam(Vec3.ZERO, new Vec3(1, 0, 0), Vec3.UP, new Vec3(0, 0, -1), h / 2.0 / Math.tan(Math.toRadians(35)), ox, oy, w, h);
    }

    /**
     * Minecraft's own right arm at the same moment, as {@code ItemInHandRenderer.renderPlayerArm} (1.21.1) places it with nothing
     * held: the size every part here is held to.
     */
    static OrientedBox vanillaArm(double swing) {
        double root = Math.sqrt(swing), s = Math.sin(Math.PI * root);
        Affine m = new Affine(new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1), Vec3.ZERO)
                .move(-0.3 * s + 0.64, 0.4 * Math.sin(2 * Math.PI * root) - 0.6, -0.4 * Math.sin(Math.PI * swing) - 0.72)
                .turnY(45).turnY(70 * s).turnZ(-20 * Math.sin(Math.PI * swing * swing))
                .move(-1, 3.6, 3.5).turnZ(120).turnX(200).turnY(-135).move(5.6, 0, 0)
                .move(-5 / 16.0, 2 / 16.0, 0).turnZ(Math.toDegrees(0.1)); // the arm's joint, and the model's idle lean
        return new OrientedBox(m.at(-1 / 16.0, 4 / 16.0, 0), m.x, m.y, m.z, 2 / 16.0, 6 / 16.0, 2 / 16.0, OrientedBox.Paint.BASE);
    }

    /** A pose, turned and moved in its own axes as a PoseStack is. */
    private record Affine(Vec3 x, Vec3 y, Vec3 z, Vec3 o) {
        Vec3 at(double a, double b, double c) { return o.add(x.scale(a)).add(y.scale(b)).add(z.scale(c)); }
        Affine move(double a, double b, double c) { return new Affine(x, y, z, at(a, b, c)); }
        private static Vec3 mix(Vec3 a, double c, Vec3 b, double s) { return a.scale(c).add(b.scale(s)); }
        Affine turnX(double deg) { double c = Math.cos(Math.toRadians(deg)), s = Math.sin(Math.toRadians(deg)); return new Affine(x, mix(y, c, z, s), mix(z, c, y, -s), o); }
        Affine turnY(double deg) { double c = Math.cos(Math.toRadians(deg)), s = Math.sin(Math.toRadians(deg)); return new Affine(mix(x, c, z, -s), y, mix(z, c, x, s), o); }
        Affine turnZ(double deg) { double c = Math.cos(Math.toRadians(deg)), s = Math.sin(Math.toRadians(deg)); return new Affine(mix(x, c, y, s), mix(y, c, x, -s), z, o); }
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
                draw(r, view(k * w, i * h, w, h), worn.look(), boxes(worn, SWINGS[k]));
        }
        r.save(args[0]);
        System.out.println(ids);
    }
}
