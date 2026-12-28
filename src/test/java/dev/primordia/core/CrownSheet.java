package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.CrownMesh;
import dev.primordia.core.anim.GearMesh;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.progress.StageGoals.Style;
import dev.primordia.core.wild.BodyPlan;
import dev.primordia.core.wild.WildDesigns;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** The three crests of a King of creatures and the crown of the King of the world on six body plans, to look at. Usage: java -cp ... dev.primordia.core.CrownSheet out.png */
public final class CrownSheet {
    public static void main(String[] args) throws IOException {
        List<PartDefinition> starters = new ArrayList<>();
        try (var files = Files.list(Path.of("src/main/resources/data/primordia/parts"))) {
            for (Path f : files.sorted().toList())
                if (Files.readString(f).matches("(?s).*\"type\"\\s*:\\s*\"starter\".*")) LookPreview.PARTS.get("primordia:" + f.getFileName().toString().replace(".json", "")).ifPresent(starters::add);
        }
        ArtLookup art = LookPreview.classpathArt();
        Style[] kinds = {Style.KINDRED, Style.ADAPTIVE, Style.HUNTER};
        int cw = 360, ch = 320, cols = 6;
        LookPreview r = new LookPreview(cw * cols, ch * (kinds.length + 1));
        for (int i = 0; i < cols; i++) {
            Genome g = WildDesigns.generate(new Random(77 + i), i * BodyPlan.ALL.size() / cols, starters, List.of(), LookPreview.PARTS);
            CreatureRig rig = new CreatureRig(g, LookPreview.PARTS);
            CreatureLook look = CreatureLook.build(g, LookPreview.PARTS, rig, art);
            var m = new CreatureRig.Motion(0, 1, 0, 0);
            var pose = rig.pose(m, CreatureRig.FLAT);
            var built = BodyMesher.built(g, LookPreview.PARTS, rig, pose, m, 0, look, FaceInput.NONE);
            Vec3 head = pose.spine().get(pose.spine().size() - 1);
            for (int k = 0; k <= kinds.length; k++) {
                LookPreview.Cam c = LookPreview.Cam.orbit(head.add(new Vec3(0, 0.1, -0.1)), 145, 22, 2.6 + g.maxRadius() * 3, i * cw, k * ch, cw, ch);
                r.clear(0x9CC7F0, 0xD7E8F7, c);
                r.ground(c);
                r.creature(c, g, look, m, 0, FaceInput.NONE);
                for (GearMesh.Piece p : k == kinds.length ? CrownMesh.world(rig, pose, built.boxes(), built.mesh().bodyBoxes())
                        : CrownMesh.boxes(kinds[k], rig, pose, built.boxes(), built.mesh().bodyBoxes())) r.box(c, p.box(), null, p.rgb(), false);
            }
        }
        BufferedImage bi = new BufferedImage(r.w, r.h, BufferedImage.TYPE_INT_RGB);
        bi.setRGB(0, 0, r.w, r.h, r.rgb, 0, r.w);
        ImageIO.write(bi, "png", new File(args.length > 0 ? args[0] : "crowns.png"));
    }
}
