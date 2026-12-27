package dev.primordia.core;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.WeaponLook;
import dev.primordia.core.part.HomeBodies;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Piece;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Draws every weapon piece on an arm to one picture. Run: {@code ./gradlew weaponSheet -Pout=/tmp/weapons.png}, or only some designs with
 * {@code -Pdesigns=<code>,<code>}. Shooters are on a mouth, and every other design of a list of them on a back. */
public final class WeaponSheet {
    static final PartLookup PARTS = WeaponLook.with(RealParts.PARTS);
    static final ArtLookup ART = WeaponLook.artWith(id -> java.util.Optional.ofNullable(RealParts.art(id, id)));

    /** A sculpted body with clawed arms and a bladed tail. */
    static Genome body(String kit) {
        Genome g = new Genome(Genome.CURRENT_FORMAT, new UUID(1, 2), "Rinlop", new UUID(1, 2),
                List.of(new SpineSegment(0, .22, 0), new SpineSegment(.5, .34, 0), new SpineSegment(1, .24, 8)), 1.3, List.of(), new Paint(0x8A6A48, 0xE2C99A, 0x4A3A34, "none"), 1, 0);
        for (String p : List.of("eyes_basic", "mouth_basic", "leg_strider", "arm_claw", "tail_blade")) g = GenomeEdits.addPart(g, RealParts.PARTS.get("primordia:" + p).orElseThrow());
        return kit == null ? g : HomeBodies.wear(g, "primordia:" + kit, RealParts.PARTS);
    }

    /** The same with a part that shoots: a spitter mouth, or an acid sac on its back. */
    static Genome shooting(Genome g, boolean back) {
        List<PartPlacement> parts = new ArrayList<>(g.parts());
        if (back) parts.add(new PartPlacement("primordia:acid_sac", .5, 0, Vec3.ZERO, 1, false));
        else parts.replaceAll(p -> p.partId().equals("primordia:mouth_basic") ? new PartPlacement("primordia:mouth_spitter", p.seg(), p.angleDeg(), p.offset(), p.scale(), p.mirror(), p.shape()) : p);
        return g.withParts(parts);
    }

    static CreatureLook.Mesh mesh(Genome shown, CreatureLook look, CreatureRig rig) {
        CreatureRig.Motion m = new CreatureRig.Motion(0, 1, 0, 0);
        return look.mesh(PARTS, rig, rig.pose(m, CreatureRig.FLAT), m, 0, FaceInput.NONE);
    }

    static final List<Design> DESIGNS = new ArrayList<>();

    static {
        for (Piece p : Piece.values()) DESIGNS.add(Design.first(p.family).with(p));
    }

    public static void main(String[] args) throws IOException {
        if (args.length > 1) {
            DESIGNS.clear();
            for (String code : args[1].split(",")) DESIGNS.add(Design.parse(code).orElseThrow());
        }
        int cw = 220, ch = 240, cols = Math.min(12, DESIGNS.size()), rows = (DESIGNS.size() + cols - 1) / cols;
        LookPreview r = new LookPreview(cw * cols, ch * rows);
        Genome plain = body(null);
        CreatureRig rig = new CreatureRig(plain, RealParts.PARTS);
        for (int i = 0; i < DESIGNS.size(); i++) {
            boolean shooter = DESIGNS.get(i).family() == Piece.Family.SHOOTER, back = shooter && args.length > 1 && i % 2 == 1;
            Genome body = shooter ? shooting(plain, back) : plain;
            Genome shown = WeaponLook.on(body, DESIGNS.get(i), RealParts.PARTS);
            boolean claw = DESIGNS.get(i).family() == dev.primordia.core.weapon.Piece.Family.CLAW, tail = DESIGNS.get(i).family() == dev.primordia.core.weapon.Piece.Family.TAIL;
            int on = WeaponLook.place(body, DESIGNS.get(i).family(), RealParts.PARTS);
            CreatureLook look = CreatureLook.build(shown, PARTS, rig, ART);
            CreatureLook.Mesh mesh = mesh(shown, look, rig);
            Vec3 middle = Vec3.ZERO;
            int n = 0;
            for (int b = 0; b < mesh.boxes().size(); b++) if (mesh.owners().get(b) == on && (!claw || mesh.boxes().get(b).center().x() > 0)) {
                middle = middle.add(mesh.boxes().get(b).center());
                n++;
            }
            LookPreview.Cam cam = LookPreview.Cam.orbit(middle.scale(1.0 / Math.max(1, n)), tail ? 60 : claw ? 112 : shooter ? 118 : 130, 10, tail ? 3.4 : claw ? 2.6 : shooter ? 2.3 : 1.9, i % cols * cw, i / cols * ch, cw, ch);
            r.clear(0x3A2A22, 0x6B4C36, cam);
            for (int b0 = 0; b0 < mesh.boxes().size(); b0++) {
                OrientedBox b = mesh.boxes().get(b0);
                if (mesh.owners().get(b0) != on || claw && b.center().x() <= 0) continue;
                r.box(cam, b, look.atlas(), switch (b.paint()) {
                    case BASE -> shown.paint().base();
                    case ACCENT -> shown.paint().accent();
                    case DETAIL -> shown.paint().detail();
                    case WHITE -> 0xF2EFE6;
                }, false);
            }
        }
        BufferedImage out = new BufferedImage(r.w, r.h, BufferedImage.TYPE_INT_RGB);
        out.setRGB(0, 0, r.w, r.h, r.rgb, 0, r.w);
        ImageIO.write(out, "png", new File(args[0]));
    }
}
