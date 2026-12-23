package dev.primordia.core;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.GearMesh;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.voyage.Badges;
import dev.primordia.core.voyage.GearRules;
import dev.primordia.core.voyage.GearRules.Kind;
import dev.primordia.core.voyage.GearRules.Slot;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** Dependency-free checks for captain's gear. Run with {@code ./gradlew gearTests}. */
public final class GearTests {
    private static int passed, failed;

    public static void main(String[] args) {
        kinds();
        numbers();
        shield();
        buying();
        bodies();
        System.out.println("Gear tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void kinds() {
        check("every slot has a piece", Arrays.stream(Slot.values()).allMatch(s -> Arrays.stream(Kind.values()).anyMatch(k -> k.slot == s)));
        for (Kind k : Kind.values()) {
            check(k + " is found by its id", Kind.byId(k.id).equals(Optional.of(k)));
            check(k + " comes from a real badge", Badges.get(k.badge).isPresent() && GearRules.from(k.badge).contains(k));
        }
        check("unknown gear is nothing", Kind.byId("cape").isEmpty() && GearRules.from("spice_sold").isEmpty());
    }

    static void numbers() {
        for (int t = 1; t < GearRules.TIERS; t++) {
            int n = t + 1;
            check("tier " + n + " is no worse than tier " + t, GearRules.shield(n) > GearRules.shield(t) && GearRules.jumps(n) >= GearRules.jumps(t) && GearRules.lift(n) >= GearRules.lift(t)
                    && GearRules.sink(n) < GearRules.sink(t) && GearRules.carry(n) > GearRules.carry(t) && GearRules.stride(n) > GearRules.stride(t) && GearRules.mends(n) > GearRules.mends(t)
                    && GearRules.rally(n) > GearRules.rally(t) && GearRules.rest(Kind.MENDER, n) < GearRules.rest(Kind.MENDER, t) && GearRules.rest(Kind.PACK_CALLER, n) < GearRules.rest(Kind.PACK_CALLER, t));
        }
        check("a second jump tier is a better one", GearRules.lift(2) > GearRules.lift(1) && GearRules.jumps(3) > GearRules.jumps(2));
        check("a tier out of range is the nearest", GearRules.shield(0) == GearRules.shield(1) && GearRules.shield(9) == GearRules.shield(3));
        // Vanilla still matters: a mender gives less over time than a full stomach's half a heart every 4 seconds.
        check("a mender is slower than eating well", GearRules.mends(3) / (GearRules.rest(Kind.MENDER, 3) / 20.0) < 1 / 4.0);
        check("a pack can't be called without end", GearRules.rally(3) < GearRules.rest(Kind.PACK_CALLER, 3));
    }

    static void shield() {
        check("it takes what it can and no more", GearRules.soaks(3, 4, false, false, false) == 3 && GearRules.soaks(10, 4, false, false, false) == 4 && GearRules.soaks(3, 0, false, false, false) == 0);
        check("hunger and magic go past it", GearRules.soaks(3, 4, true, false, true) == 0);
        check("another player's blow only with creature PvP on", GearRules.soaks(3, 4, false, true, false) == 0 && GearRules.soaks(3, 4, false, true, true) == 3);
    }

    static void buying() {
        check("every piece is sold by someone", Arrays.stream(Kind.values()).allMatch(k -> List.of("builder", "devout", "envoy", "hoarder", "minstrel", "scholar", "trader", "warden", "warlike")
                .stream().anyMatch(t -> GearRules.soldBy(t).equals(Optional.of(k)))));
        check("the Gloam sell none", GearRules.soldBy("gloam").isEmpty());
        check("a better tier costs more and takes more standing", GearRules.price(2) > GearRules.price(1) && GearRules.standing(2) > GearRules.standing(1));
        check("the third tier is only earned", GearRules.SOLD < GearRules.TIERS);
    }

    /** On the smallest body and the largest, with legs and with none, each piece touches the body and is about its size. */
    static void bodies() {
        Genome g = LookPreview.starter(Paint.DEFAULT);
        Genome small = GenomeEdits.reshape(g, GenomeEdits.MIN_LENGTH, GenomeEdits.MIN_RADIUS), large = GenomeEdits.reshape(g, GenomeEdits.MAX_LENGTH, GenomeEdits.MAX_RADIUS);
        for (Genome body : List.of(small, large, small.withParts(List.of()), large.withParts(List.of()))) {
            CreatureRig rig = new CreatureRig(body, CoreTests.PARTS);
            CreatureRig.Pose pose = rig.pose(0, CreatureRig.FLAT);
            String who = "a body " + body.spineLength() + " long with " + body.parts().size() + " parts";
            for (Kind k : Kind.values()) for (int t = 1; t <= 3; t++) for (boolean open : new boolean[]{false, true}) {
                List<GearMesh.Piece> made = GearMesh.boxes(k, t, rig, pose, open);
                boolean near = !made.isEmpty();
                for (GearMesh.Piece p : made) {
                    OrientedBox b = p.box();
                    double most = Math.max(b.hx(), Math.max(b.hy(), b.hz())), off = pose.spine().stream().mapToDouble((Vec3 v) -> v.sub(b.center()).length()).min().orElse(99);
                    near &= b.hx() > 0 && b.hy() > 0 && b.hz() > 0 && most < body.maxRadius() * 2 + 0.5 && Double.isFinite(most) && off < body.spineLength() + 3 * body.maxRadius() + 0.5;
                }
                if (!near) check(k + " fits " + who, false);
            }
            check("every piece fits " + who, true);
        }
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}
