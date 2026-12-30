package dev.primordia.core;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.remains.Skeleton;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;

/** Bodies above, and the bones each leaves below, drawn without the game: {@code ./gradlew bonesSheet -Pout=/tmp/bones.png}. */
public final class BonesSheet {
    /** Every part's slot, length and loot family, from its own file: all the bones need. */
    static final dev.primordia.core.part.PartLookup PARTS = id -> {
        try {
            String json = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/data/primordia/parts/" + id.substring(id.indexOf(':') + 1) + ".json"));
            return java.util.Optional.of(new dev.primordia.core.part.PartDefinition(id, dev.primordia.core.part.PartSlot.valueOf(find(json, "\"slot\"\\s*:\\s*\"([^\"]+)\"", "detail")), 1, 1,
                    new dev.primordia.core.part.Stats(0, 0, 0, 0, 0, 0), java.util.Set.of(), Double.parseDouble(find(json, "\"reach\"\\s*:\\s*([0-9.]+)", "0.3")),
                    null, null, null, null, null, find(json, "\"family\"\\s*:\\s*\"([^\"]+)\"", "")));
        } catch (java.io.IOException e) {
            return java.util.Optional.empty();
        }
    };

    private static String find(String json, String what, String or) {
        var m = java.util.regex.Pattern.compile(what).matcher(json);
        return m.find() ? m.group(1) : or;
    }

    /** A home body or none, and the parts it wears. */
    private static final String[][] DESIGNS = {
            {"", "leg_stout", "mouth_basic", "eyes_basic", "horn_single"},
            {"kit_home_grazer", "leg_stout", "mouth_grazer", "eyes_basic", "detail_antlers"},
            {"kit_home_stalker", "leg_fast", "mouth_fangs", "eyes_slit", "arm_claw", "spikes_back"},
            {"kit_home_longneck", "leg_stout", "mouth_beak", "eyes_basic", "wing_membrane"},
            {"kit_home_tank", "leg_armored", "mouth_tusks", "eyes_basic", "horns_ram", "detail_tail_club"},
            {"kit_home_ape", "leg_stout", "mouth_basic", "eyes_basic", "arm_ape"},
            {"kit_home_swimmer", "mouth_fangs", "eyes_basic", "fin_side", "fin_dorsal"}};

    static List<Genome> bodies() {
        return java.util.Arrays.stream(DESIGNS).map(d -> {
            Genome g = LookPreview.starter(Paint.DEFAULT).withParts(List.of());
            for (int i = 1; i < d.length; i++) g = dev.primordia.core.genome.GenomeEdits.addPart(g, PARTS.get("primordia:" + d[i]).orElseThrow());
            String kit = java.util.Arrays.stream(d[0].split("\\|")).map(k -> "primordia:" + k).filter(k -> PARTS.get(k).isPresent()).findFirst().orElse("");
            return kit.isEmpty() ? g : dev.primordia.core.part.HomeBodies.wear(g, kit, PARTS);
        }).toList();
    }

    public static void main(String[] args) throws Exception {
        var ids = java.util.Arrays.stream(new File("src/main/resources/assets/primordia/parts").list()).toList();
        var art = LookPreview.classpathArt(ids);
        List<Genome> all = bodies();
        String[] want = args.length > 1 && !args[1].isEmpty() ? args[1].split(",") : new String[]{"0", "1", "2", "3", "4", "5", "6"};
        int cw = 420, ch = 380, cols = want.length;
        LookPreview r = new LookPreview(cw * cols, ch * 2);
        for (int k = 0; k < cols; k++) {
            Genome g = all.get(Integer.parseInt(want[k]) % all.size());
            CreatureRig rig = new CreatureRig(g, PARTS);
            CreatureLook look = CreatureLook.build(g, PARTS, rig, art);
            double far = Math.max(2.6, 2.4 * rig.viewSize());
            var c = LookPreview.Cam.orbit(new Vec3(0, 0.35 * rig.viewSize(), 0), 140, 16, far, k * cw, 0, cw, ch);
            r.clear(0x9CC7F0, 0xD7E8F7, c);
            r.ground(c);
            r.creature(c, g, PARTS, look, new CreatureRig.Motion(0, 1, 0, 0), 0, FaceInput.NONE);
            Genome pale = Skeleton.bleached(g);
            CreatureLook hard = CreatureLook.build(pale, PARTS, new CreatureRig(pale, PARTS), art);
            var laid = Skeleton.lay(pale, PARTS, rig, hard);
            c = LookPreview.Cam.orbit(new Vec3(0, 0.1, 0), 130, 30, laid.length() * 2.1, k * cw, ch, cw, ch);
            r.clear(0x9CC7F0, 0xD7E8F7, c);
            r.ground(c);
            for (OrientedBox b : laid.boxes()) r.box(c, b, hard.atlas(), Skeleton.colour(b.paint()), false);
            System.out.println(want[k] + " " + g.name() + " boxes " + laid.boxes().size() + " " + laid.length() + " x " + laid.width());
        }
        BufferedImage bi = new BufferedImage(r.w, r.h, BufferedImage.TYPE_INT_RGB);
        bi.setRGB(0, 0, r.w, r.h, r.rgb, 0, r.w);
        ImageIO.write(bi, "png", new File(args[0]));
    }
}
