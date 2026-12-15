package dev.primordia.core;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A contact sheet of every locomotion part (legs, wings, fins, tail tips) on the starter body, posed the way
 * each one is meant to be read: legs mid-stride, wings folded and mid-beat, fins swimming.
 *
 * <p>Usage: ./gradlew locomotionSheet -Pout=/tmp/loco.png [-Pframes=wing_membrane] (frames: an animation strip)
 */
public final class LocomotionSheet {
    private LocomotionSheet() {}

    /** One tile: a label, the parts on the starter body (besides mouth and eyes), and a motion. */
    record Tile(String label, List<PartPlacement> parts, CreatureRig.Motion motion, double yaw, double pitch, double attack) {}

    static CreatureRig.Motion walk(double phase) { return new CreatureRig.Motion(phase, 1.3, 0, 1); }

    static CreatureRig.Motion still(double time) { return new CreatureRig.Motion(0, time, 0, 0); }

    static CreatureRig.Motion air(double time, double glide) { return new CreatureRig.Motion(0, time, 0, 0, 1, 1, 0, 0, 0, glide); }

    static CreatureRig.Motion swim(double time) { return new CreatureRig.Motion(time * 0.8, time, 0, 0.6, 1, 0, 1, 0, 0, 0); }

    static List<PartPlacement> legs(String id) {
        return List.of(LookPreview.p(id, 0.25, 90, true), LookPreview.p(id, 0.75, 90, true));
    }

    static List<PartPlacement> with(List<PartPlacement> base, PartPlacement... extra) {
        List<PartPlacement> out = new ArrayList<>(base);
        out.addAll(List.of(extra));
        return out;
    }

    static PartPlacement at(String id, double seg, double angle, boolean mirror) {
        return new PartPlacement("primordia:" + id, seg, angle, Vec3.ZERO, 1.0, mirror);
    }

    static Genome body(List<PartPlacement> parts, Paint paint) {
        List<PartPlacement> all = new ArrayList<>(parts);
        all.add(LookPreview.p("mouth_basic", 1.0, 0, false));
        all.add(LookPreview.p("eyes_basic", 0.95, 30, true));
        return new Genome(Genome.CURRENT_FORMAT, new UUID(7, 8), "Sheet", new UUID(3, 4),
                List.of(new SpineSegment(0, 0.25, 0), new SpineSegment(0.5, 0.4, -5), new SpineSegment(1, 0.25, 10)), 1.2,
                all, paint, 1, 0);
    }

    static List<Tile> tiles() {
        List<PartPlacement> stout = legs("leg_stout");
        List<Tile> t = new ArrayList<>();
        for (String leg : List.of("leg_stout", "leg_fast", "leg_jumper", "leg_armored", "leg_strider", "leg_paddle")) {
            t.add(new Tile(leg, legs(leg), walk(0.15), 125, 10, 0));
        }
        for (String wing : List.of("wing_membrane", "wing_feather", "wing_stub")) {
            List<PartPlacement> parts = with(stout, at(wing, 0.6, 75, true));
            t.add(new Tile(wing + " (folded)", parts, still(1.0), 75, 20, 0));
            t.add(new Tile(wing + " (beat)", parts, air(0.15, 0), 150, 38, 0));
        }
        t.add(new Tile("fin_dorsal", with(legs("leg_paddle"), at("fin_dorsal", 0.5, 0, false)), swim(0.3), 100, 10, 0));
        t.add(new Tile("fin_side", with(legs("leg_paddle"), at("fin_side", 0.68, 95, true)), swim(0.2), 150, 30, 0));
        t.add(new Tile("fin_tail", with(legs("leg_paddle"), at("fin_tail", 0.0, 0, false)), swim(0.6), 60, 14, 0));
        t.add(new Tile("detail_tail_club", with(legs("leg_armored"), at("detail_tail_club", 0.0, 0, false)), still(0.5), 55, 16, 0));
        t.add(new Tile("wing_membrane (glide)", with(stout, at("wing_membrane", 0.6, 75, true)), air(1.0, 1), 150, 45, 0));
        t.add(new Tile("tail club (slam)", with(legs("leg_armored"), at("detail_tail_club", 0.0, 0, false)), still(0.5), 70, 10, 0.3));
        return t;
    }

    public static void main(String[] args) throws IOException {
        String out = args.length > 0 ? args[0] : "locomotion.png";
        String frames = System.getProperty("frames");
        ArtLookup art = LookPreview.classpathArt();
        Paint paint = new Paint(0x3E7C8C, 0xE8D9A8, 0xD9573B, "stripes");
        List<Tile> tiles = new ArrayList<>(tiles());
        int cols = 6;
        if (frames != null) {
            // An animation strip: twelve moments of one tile's clip.
            Tile base = tiles.stream().filter(x -> x.label().startsWith(frames)).findFirst().orElseThrow();
            tiles.clear();
            for (int i = 0; i < 12; i++) {
                double tm = i / 12.0 * (base.label().contains("beat") ? 1 / 3.0 : 2.0);
                CreatureRig.Motion m = base.motion();
                m = new CreatureRig.Motion(m.cyclePhase() + i / 12.0, m.timeSeconds() + tm, m.bend(), m.moving(), m.stride(), m.airborne(),
                        m.swim(), m.crouch(), m.land(), m.glide());
                tiles.add(new Tile(base.label() + " " + i, base.parts(), m, base.yaw(), base.pitch(), base.attack()));
            }
        }
        int tw = 360, th = 300;
        int rows = (tiles.size() + cols - 1) / cols;
        LookPreview r = new LookPreview(tw * cols, th * rows);
        for (int i = 0; i < tiles.size(); i++) {
            Tile tile = tiles.get(i);
            Genome g = body(tile.parts(), paint);
            CreatureLook look = CreatureLook.build(g, LookPreview.PARTS, new CreatureRig(g, LookPreview.PARTS), art);
            LookPreview.Cam c = LookPreview.Cam.orbit(new Vec3(0, 0.55, 0.0), tile.yaw(), tile.pitch(), 4.5, (i % cols) * tw, (i / cols) * th, tw, th);
            r.clear(0x9CC7F0, 0xD7E8F7, c);
            r.ground(c);
            r.creature(c, g, look, tile.motion(), tile.attack(), FaceInput.NONE);
            System.out.println("tile " + i + ": " + tile.label());
        }
        r.save(out);
    }
}
