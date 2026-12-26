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
import dev.primordia.core.look.TroopBody;
import dev.primordia.core.look.TroopLook;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Troops at each tier, one species a row: {@code TroopSheet out.png [world:row:index[:branches] ...]}. The branches are which of
 * the next troops is taken at each upgrade, as {@code 1.2.1}; {@code land=desert} first makes them that land's troops, and
 * {@code e} before the branches those born to its best line. Without species it finds some of each line.
 */
public final class TroopSheet {
    public static void main(String[] a) throws Exception {
        List<String> picks = new ArrayList<>(List.of(a).subList(1, a.length));
        String land = !picks.isEmpty() && picks.get(0).startsWith("land=") ? picks.remove(0).substring(5) : "";
        if (picks.isEmpty()) {
            Map<String, Integer> n = new TreeMap<>();
            for (int w = 1; picks.size() < 12 && w < 400; w++) {
                int row = w % WildSheet.BIOMES.length;
                Troop k = TroopTypes.of(RealParts.species(w, row, w % 4), RealParts.PARTS, land).first().orElseThrow();
                if (n.merge(k.id(), 1, Integer::sum) <= 3) picks.add(w + ":" + row + ":" + w % 4);
            }
        }
        ArtLookup art = RealParts.art();
        var parts = dev.primordia.core.look.TroopParts.with(RealParts.PARTS);
        int cw = 360, ch = 290;
        LookPreview r = new LookPreview(cw * 7, ch * picks.size());
        for (int row = 0; row < picks.size(); row++) {
            String[] s = picks.get(row).split(":");
            Genome g = RealParts.species(Long.parseLong(s[0]), Integer.parseInt(s[1]), Integer.parseInt(s[2]));
            TroopTypes.Fit fit = TroopTypes.of(g, RealParts.PARTS, land);
            boolean elite = s.length > 3 && s[3].startsWith("e");
            String[] way = s.length > 3 ? s[3].replace("e", "").split("\\.") : new String[]{""};
            System.out.println(picks.get(row) + " " + g.name() + " " + fit + " " + g.parts().stream().map(p -> p.partId().substring(10)).toList());
            Troop troop = null;
            for (int t = 0; t <= 6; t++) {
                if (t == 1) troop = Troop.all().stream().filter(x -> x.first() && x.elite() == elite && x.lands().contains(land)).findFirst().or(fit::first).orElseThrow();
                else if (t > 1 && troop.next().isEmpty()) break;
                else if (t > 1) troop = troop.next().get(t - 2 < way.length && !way[t - 2].isEmpty() ? Math.min(troop.next().size(), Integer.parseInt(way[t - 2])) - 1 : 0);
                TroopLook.Look of = t == 0 ? new TroopLook.Look(g, TroopBody.NONE) : TroopLook.of(g, troop, RealParts.PARTS);
                Genome b = of.genome();
                CreatureRig rig = new CreatureRig(b, parts);
                CreatureLook look = CreatureLook.build(b, parts, rig, art, t == 0 ? of.body() : of.body().of(0x3C6FB5));
                LookPreview.Cam c = LookPreview.Cam.orbit(new Vec3(0, 0.86, 0.0), 145, 12, 6.8, t * cw, row * ch, cw, ch);
                r.clear(0x9CC7F0, 0xD7E8F7, c);
                r.ground(c);
                CreatureRig.Motion still = new CreatureRig.Motion(0, 1, 0, 0);
                r.creature(c, b, parts, look, still, 0, FaceInput.NONE);
                int marks = t == 0 ? 0 : SquadMarks.of(0xB5473C, false, troop);
                if (t > 0) for (OrientedBox box : SquadMarks.boxes(marks, rig, rig.pose(still, CreatureRig.FLAT))) r.box(c, box, null, SquadMarks.colour(marks, box.paint()), false);
            }
        }
        r.save(a[0]);
    }
}
