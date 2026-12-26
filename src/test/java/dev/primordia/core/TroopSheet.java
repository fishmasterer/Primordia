package dev.primordia.core;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.SquadMarks;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.civ.war.TroopTypes;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.TroopLook;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Troops at their four tiers, one species a row: {@code TroopSheet out.png [world:row:index[:branch] ...]}. Without species it finds two of each line. */
public final class TroopSheet {
    public static void main(String[] a) throws Exception {
        List<String> picks = new ArrayList<>(List.of(a).subList(1, a.length));
        if (picks.isEmpty()) {
            Map<String, Integer> n = new TreeMap<>();
            for (int w = 1; picks.size() < 12 && w < 400; w++) {
                int row = w % WildSheet.BIOMES.length;
                Troop k = TroopTypes.of(RealParts.species(w, row, w % 4), RealParts.PARTS, "").first().orElseThrow();
                if (n.merge(k.id(), 1, Integer::sum) <= 3) picks.add(w + ":" + row + ":" + w % 4);
            }
        }
        ArtLookup art = RealParts.art();
        int cw = 360, ch = 290;
        LookPreview r = new LookPreview(cw * 5, ch * picks.size());
        for (int row = 0; row < picks.size(); row++) {
            String[] s = picks.get(row).split(":");
            Genome g = RealParts.species(Long.parseLong(s[0]), Integer.parseInt(s[1]), Integer.parseInt(s[2]));
            TroopTypes.Fit fit = TroopTypes.of(g, RealParts.PARTS, "");
            int branch = s.length > 3 ? Integer.parseInt(s[3]) : 1;
            System.out.println(picks.get(row) + " " + g.name() + " " + fit + " " + g.parts().stream().map(p -> p.partId().substring(10)).toList());
            Troop troop = null;
            for (int t = 0; t <= 4; t++) {
                if (t == 1) troop = fit.first().orElseThrow();
                else if (t > 1) troop = troop.next().get(Math.min(troop.next().size(), branch) - 1);
                Genome b = t == 0 ? g : TroopLook.of(g, troop, RealParts.PARTS);
                CreatureRig rig = new CreatureRig(b, RealParts.PARTS);
                CreatureLook look = CreatureLook.build(b, RealParts.PARTS, rig, art);
                LookPreview.Cam c = LookPreview.Cam.orbit(new Vec3(0, 0.86, 0.0), 145, 12, 6.8, t * cw, row * ch, cw, ch);
                r.clear(0x9CC7F0, 0xD7E8F7, c);
                r.ground(c);
                CreatureRig.Motion still = new CreatureRig.Motion(0, 1, 0, 0);
                r.creature(c, b, RealParts.PARTS, look, still, 0, FaceInput.NONE);
                int marks = t == 0 ? 0 : SquadMarks.of(0xB5473C, false, troop);
                if (t > 0) for (OrientedBox box : SquadMarks.boxes(marks, rig, rig.pose(still, CreatureRig.FLAT))) r.box(c, box, null, SquadMarks.colour(marks, box.paint()), false);
            }
        }
        r.save(a[0]);
    }
}
