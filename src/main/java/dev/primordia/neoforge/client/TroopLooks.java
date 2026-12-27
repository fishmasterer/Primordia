package dev.primordia.neoforge.client;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.SquadMarks;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.Dress;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.KinWear;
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

    record Look(Genome of, Genome genome, TroopBody body, CreatureRig rig, long key) {
        /** The body for a small picture that knows nothing of clothes. */
        Genome face() { return body.dress().on() ? of : genome; }
    }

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
        CreaturePortrait.fill(g, l.genome(), l.rig(), l.body(), x + 1, y + 1, x + w - 1, y + h - 1, new FaceInput(0, 0, of.name().hashCode(), false, true));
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

    /** Every part a tribe's people can have on. */
    private static final dev.primordia.core.part.PartLookup PARTS = dev.primordia.core.look.WeaponLook.with(TroopParts.with(PartDataLoader.INSTANCE));
    /** What each of a tribe's people was last drawn in, by entity id, and when anyone's new clothes were last made. */
    private static final Map<Integer, Look> WORE = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, Look> eldest) {
            return size() > MOST;
        }
    };
    private static final long APART_NANOS = 60_000_000L;
    private static long made;

    /**
     * One of a tribe's people in what it wears. New clothes are made one set at a time, a few frames apart, so a camp putting its
     * war paint on doesn't stop the game: until its turn each keeps what it had on.
     */
    private static Look dressed(CreatureEntity c, Genome g, long key) {
        int face = c.belonging() == dev.primordia.core.tribe.Belonging.RIVAL ? Dress.face(new java.util.UUID(key, c.getUUID().hashCode() & 7)) // a rival's few share faces
                : Dress.face(c.getUUID());
        long mixed = key ^ ((c.dress() | (long) face << 32) * 0x94D049BB133111EBL ^ c.weaponDesign().hashCode() * 0xBF58476D1CE4E5B9L | 1);
        Look was = SEEN.get(mixed);
        if (was == null || was.of != g) {
            Look on = WORE.get(c.getId());
            if (on != null && on.of == g && System.nanoTime() - made < APART_NANOS) return on;
            Genome armed = c.weaponDesign().isEmpty() ? g : ClientForms.Shown.of(g, c.weaponDesign()).genome();
            Dress d = Dress.unpack(c.dress(), g.paint().base());
            KinWear.Look looks = d.noble() ? KinWear.dressed(TroopLook.lord(g, d, PartDataLoader.INSTANCE), d) : KinWear.dressed(armed, d.with(face));
            SEEN.put(mixed, was = new Look(g, looks.genome(), looks.body(), new CreatureRig(looks.genome(), PARTS), mixed));
            made = System.nanoTime();
        }
        WORE.put(c.getId(), was);
        return was;
    }

    /** How a creature is drawn now: its own body, unless it is a town's. Null while its design hasn't come. */
    static Look of(CreatureEntity c) {
        Genome g = c.genome().orElse(null);
        if (g == null) return null;
        int marks = c.squadMarks(), body = SquadMarks.body(marks);
        // A line with parts of its own has its side's colour on their tips.
        boolean tips = SquadMarks.troop(marks).filter(t -> !t.parts().isEmpty()).isPresent();
        long key = c.genomeKey();
        if (key != 0 && c.dress() != 0 && (marks == 0 || Dress.unpack(c.dress(), 0).noble())) return dressed(c, g, key);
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
