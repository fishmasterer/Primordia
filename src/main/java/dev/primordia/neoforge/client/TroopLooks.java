package dev.primordia.neoforge.client;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.SquadMarks;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.TroopBody;
import dev.primordia.core.look.TroopLook;
import dev.primordia.core.look.TroopParts;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;

import net.minecraft.client.gui.GuiGraphics;

import java.util.LinkedHashMap;
import java.util.Map;

/** The bodies a town's people and troops are drawn with ({@link TroopLook}), one for each species and troop about. */
final class TroopLooks {
    private TroopLooks() {}

    record Look(Genome of, Genome genome, TroopBody body, CreatureRig rig, long key) {}

    private static final int MOST = 256;
    private static final Map<Long, Look> SEEN = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, Look> eldest) {
            return size() > MOST;
        }
    };

    private record Shown(Genome of, String troop, int side) {}

    private static final Map<Shown, Look> CARDS = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Shown, Look> eldest) {
            return size() > 64;
        }
    };

    /** How a species looks as a troop of a town that flies {@code side}, for a card; as a plain citizen without one. */
    static Look card(Genome g, Troop troop, int side) {
        return CARDS.computeIfAbsent(new Shown(g, troop == null ? "" : troop.id(), side), k -> {
            TroopLook.Look looks = TroopLook.of(g, troop, PartDataLoader.INSTANCE);
            return new Look(g, looks.genome(), looks.body().of(side), new CreatureRig(looks.genome(), TroopParts.with(PartDataLoader.INSTANCE)), 0);
        });
    }

    /** Draws a {@link #card} in a box. */
    static void portrait(GuiGraphics g, Genome of, Troop troop, int side, int x, int y, int w, int h) {
        Look l = card(of, troop, side);
        CreaturePortrait.draw(g, l.genome(), l.rig(), l.body(), x + 1, y + 1, x + w - 1, y + h - 1, CreaturePortrait.FRONT, 10, false, new FaceInput(0, 0, of.name().hashCode(), false, true));
    }

    /** A companion with the weapon it wears. */
    private static Look armed(Genome g, String weapon, long key) {
        long mixed = key ^ (weapon.hashCode() * 0xBF58476D1CE4E5B9L | 1);
        Look was = SEEN.get(mixed);
        if (was != null && was.of == g) return was;
        var shown = ClientForms.Shown.of(g, weapon);
        Look now = new Look(g, shown.genome(), TroopBody.NONE, shown.rig(), mixed);
        SEEN.put(mixed, now);
        return now;
    }

    /** How a creature is drawn now: its own body, unless it is a town's. Null while its design hasn't come. */
    static Look of(CreatureEntity c) {
        Genome g = c.genome().orElse(null);
        if (g == null) return null;
        int marks = c.squadMarks(), body = SquadMarks.body(marks);
        // A line with parts of its own has its side's colour on their tips.
        boolean tips = SquadMarks.troop(marks).filter(t -> !t.parts().isEmpty()).isPresent();
        long key = c.genomeKey();
        if (body == 0 && key != 0 && !c.weaponDesign().isEmpty()) return armed(g, c.weaponDesign(), key);
        if (body == 0 || key == 0) return new Look(g, g, TroopBody.NONE, c.rig(), key);
        long mixed = key ^ (tips ? body | (long) SquadMarks.rgb(marks) << 32 : body) * 0x9E3779B97F4A7C15L;
        Look was = SEEN.get(mixed);
        if (was != null && was.of == g) return was;
        TroopLook.Look looks = TroopLook.of(g, SquadMarks.troop(body).orElse(null), PartDataLoader.INSTANCE);
        Look now = new Look(g, looks.genome(), tips ? looks.body().of(SquadMarks.rgb(marks)) : looks.body(), new CreatureRig(looks.genome(), TroopParts.with(PartDataLoader.INSTANCE)), mixed);
        SEEN.put(mixed, now);
        return now;
    }
}
