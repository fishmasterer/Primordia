package dev.primordia.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.Seated;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.civ.vehicle.VehicleParts;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.GeoModel;
import dev.primordia.core.look.PartAnim;
import dev.primordia.core.look.PartArt;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.Stats;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;
import dev.primordia.core.wild.BodyPlan;
import dev.primordia.core.wild.WildDesigns;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

/** Dependency-free checks that riders of any body sit on the seats of vehicles. Run with {@code ./gradlew seatedTests}. */
public final class SeatedTests {
    private static int passed, failed;
    static final PartLookup PARTS = parts();
    private static final Map<String, Optional<PartArt>> DRAWN = new HashMap<>();
    static final ArtLookup ART = id -> DRAWN.computeIfAbsent(id, SeatedTests::art);

    private static PartLookup parts() {
        Map<String, PartDefinition> out = new HashMap<>();
        try (var files = Files.list(Path.of("src/main/resources/data/primordia/parts"))) {
            for (Path f : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                JsonObject o = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
                String id = "primordia:" + f.getFileName().toString().replace(".json", "");
                out.put(id, new PartDefinition(id, PartSlot.valueOf(o.get("slot").getAsString().toUpperCase(Locale.ROOT)), 4, 10, new Stats(0, 0, 0, 0, 0, 0), Set.of(),
                        o.has("reach") ? o.get("reach").getAsDouble() : 0.3));
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return PartLookup.of(out);
    }

    private static Optional<PartArt> art(String id) {
        String base = "/assets/primordia/parts/" + id.substring(id.indexOf(':') + 1) + "/";
        try (var geo = SeatedTests.class.getResourceAsStream(base + "geo.json"); var anim = SeatedTests.class.getResourceAsStream(base + "anim.json")) {
            if (geo == null) return Optional.empty();
            return Optional.of(new PartArt(id, GeoModel.parse(new String(geo.readAllBytes(), StandardCharsets.UTF_8)), LookPreview.png(base + "texture.png"), LookPreview.png(base + "mask.png"),
                    LookPreview.png(base + "glow.png"), anim == null ? PartAnim.NONE : PartAnim.parse(new String(anim.readAllBytes(), StandardCharsets.UTF_8))));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    /** One animal of every plan the wild has: on two legs, four, six and none much alike. */
    static List<Genome> bodies() {
        List<PartDefinition> common = new ArrayList<>();
        for (String id : List.of("leg_stout", "leg_fast", "mouth_basic", "eyes_basic", "mouth_grazer")) PARTS.get("primordia:" + id).ifPresent(common::add);
        List<Genome> out = new ArrayList<>();
        for (int i = 0; i < BodyPlan.ALL.size(); i++) out.add(WildDesigns.generate(new Random(40 + i), i, common, List.of(), PARTS));
        Genome eel = out.get(0);
        for (int i : new int[]{9, 1}) { // on two legs, with arms
            List<dev.primordia.core.genome.PartPlacement> with = new ArrayList<>(out.get(i).parts());
            with.add(new dev.primordia.core.genome.PartPlacement(i == 1 ? "primordia:arm_claw" : "primordia:arm_ape", 0.7, 100, Vec3.ZERO, 1, true));
            out.add(out.get(i).withParts(with));
        }
        out.add(eel.withParts(eel.parts().stream().filter(p -> !p.partId().contains("leg_")).toList()));
        return out;
    }

    /** How big a player's body is drawn: as {@code ClientForms.Form.drawScale}. */
    static double scale(Genome g, CreatureRig rig) {
        return 1.8 / Math.max(0.2, rig.bodyHeight() + g.maxRadius());
    }

    /** A cart with this seat on it. */
    static ShipLayout cart(String seat) {
        List<Placed> all = new ArrayList<>();
        for (int z = 1; z < 4; z++) all.add(new Placed("v_plank_floor", 2, 1, z));
        all.removeIf(p -> VehicleParts.get(p.id()).isEmpty());
        if (all.isEmpty()) for (int z = 1; z < 4; z++) all.add(new Placed("v_beam", 2, 1, z));
        all.add(new Placed(seat, 2, 2, 2));
        return new ShipLayout("Cart", all, List.of(), ShipLayout.STOCK, ShipLayout.STOCK);
    }

    private static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }

    public static void main(String[] args) {
        places();
        for (Genome g : bodies()) {
            sits(g);
            drives(g);
        }
        System.out.println("Seated tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void sits(Genome g) {
        CreatureRig rig = new CreatureRig(g, PARTS);
        int legs = rig.plan().legs().size();
        String on = g.name() + " on " + legs + " legs: ";
        for (double scale : new double[]{0.4, scale(g, rig), 2.5}) for (Seated.Seat seat : List.of(new Seated.Seat(0.42, 0.77, 2.2, 1.35), new Seated.Seat(0.42, 0.77, 2.2, 0.87), new Seated.Seat(0.42, 0.68, 0.8, 0.87))) {
            Seated.Sitting s = Seated.sit(rig, new CreatureRig.Motion(0.3, 5, 0.4, 1), seat, scale);
            double k = scale * s.size();
            List<Vec3> spine = s.pose().spine();
            int n = spine.size() - 1;
            double low = 9, top = 0;
            for (int i = 0; i <= n; i++) {
                low = Math.min(low, spine.get(i).y() - 0.9 * rig.radiusAt(i / (double) n));
                top = Math.max(top, spine.get(i).y());
            }
            check(on + "it rests on the seat, not over it or in it: " + low, Math.abs(low) < 1e-6);
            check(on + "it fits, or is as small as they get: " + top * k, top * k <= seat.room() + 1e-6 || s.size() < 0.351);
            check(on + "its head is over its rump", spine.get(n).y() > spine.get(Math.max(1, n / 4)).y());
            check(on + "every leg is there", s.pose().legs().size() == legs);
            for (CreatureRig.LegPose leg : s.pose().legs()) {
                double bone = 0.55 * leg.leg().reach();
                check(on + "its bones keep their length", Math.abs(leg.hip().distanceTo(leg.knee()) - bone) < 1e-3 && Math.abs(leg.knee().distanceTo(leg.foot()) - bone) < 1e-3);
                check(on + "no foot goes through the floor: " + leg.foot().y() * k, leg.foot().y() * k >= -seat.floor() - 0.02);
                check(on + "or through the seat: " + leg.foot(), leg.foot().y() >= -1e-6 || leg.foot().z() * k > seat.edge() * 0.8);
            }
            check(on + "it sits still", !spine.isEmpty() && Seated.sit(rig, new CreatureRig.Motion(0.8, 5, -0.4, 1), seat, scale).pose().equals(s.pose()));
        }
    }

    /** Whoever drives has the bar in reach and turns it the way they go, and all aboard lean, duck and cheer without coming apart. */
    private static void drives(Genome g) {
        CreatureRig rig = new CreatureRig(g, PARTS);
        String on = g.name() + " drives: ";
        CreatureRig.Motion m = new CreatureRig.Motion(0, 5, 0, 0);
        boolean armed = Seated.armed(g, PARTS);
        for (double scale : new double[]{0.4, scale(g, rig), 2.5}) {
            Seated.Seat seat = new Seated.Seat(0.42, 0.77, 2.2, 1.35);
            Seated.Sitting rest = Seated.sit(rig, m, seat, scale);
            check(on + "one that only rides has no controls", rest.helm() == null);
            for (double turn : new double[]{-1, 0, 1}) for (double brace : new double[]{0, 1}) for (double cheer : new double[]{0, 1}) {
                Seated.Sitting s = Seated.sit(rig, m, seat, scale, new Seated.Ride(true, turn, brace, cheer), g, PARTS);
                check(on + "it stays as big as it is", s.size() == rest.size());
                Vec3 head = s.pose().spine().getLast(), was = rest.pose().spine().getLast();
                if (turn != 0) check(on + "it leans into the turn", (head.x() - was.x()) * turn > 0);
                if (brace > 0) check(on + "it ducks", head.y() < was.y());
                Seated.Helm h = s.helm();
                if (turn != 0) check(on + "the bar's end comes back on the side it turns to", h.end(1).z() * turn < h.end(-1).z() * turn);
                for (CreatureRig.LegPose leg : s.pose().legs()) {
                    double bone = 0.55 * leg.leg().reach();
                    check(on + "its bones keep their length", Math.abs(leg.hip().distanceTo(leg.knee()) - bone) < 1e-3 && Math.abs(leg.knee().distanceTo(leg.foot()) - bone) < 1e-3);
                }
                if (cheer > 0 || armed) continue;
                double first = s.pose().legs().stream().mapToDouble(l -> l.leg().seg()).max().orElse(0), hind = s.pose().legs().stream().mapToDouble(l -> l.leg().seg()).min().orElse(0);
                if (first - hind > 0.12) for (CreatureRig.LegPose leg : s.pose().legs())
                    if (leg.leg().seg() == first) check(on + "its front feet are on the bar: " + leg.foot().distanceTo(h.end(leg.leg().side())), leg.foot().distanceTo(h.end(leg.leg().side())) < 0.4 * leg.leg().reach());
            }
        }
        if (!armed) return;
        CreatureRig.Pose pose = Seated.sit(rig, m, new Seated.Seat(0.42, 0.77, 2.2, 1.35), 1).pose();
        var ahead = dev.primordia.core.anim.BodyMesher.holdPoint(g, PARTS, rig, pose, Seated.still(m, new Seated.Ride(true, 0, 0, 0)), 0).at();
        var right = dev.primordia.core.anim.BodyMesher.holdPoint(g, PARTS, rig, pose, Seated.still(m, new Seated.Ride(true, 1, 0, 0)), 0).at();
        var left = dev.primordia.core.anim.BodyMesher.holdPoint(g, PARTS, rig, pose, Seated.still(m, new Seated.Ride(true, -1, 0, 0)), 0).at();
        check(on + "its hands go round with the bar", (left.z() - right.z()) * ahead.x() > 0);
        check(on + "its hands are before it", ahead.z() > pose.spine().get(pose.spine().size() / 2).z());
    }

    /** Every seat there is says where it is sat on, in the parts and in the vehicles from before them. */
    private static void places() {
        int seats = 0;
        for (String id : VehicleParts.ids()) {
            int n = VehicleParts.get(id).orElseThrow().does().seats();
            if (n == 0) continue;
            List<FrameStats.Place> all = FrameStats.seats(cart(id));
            check(id + " has a place for each", all.size() == n);
            for (FrameStats.Place p : all) {
                seats++;
                check(id + " is sat on where its cushion is: " + p, p.stands() ? id.equals("v_stirrup") || p.pull() > 0 : p.floor() > 0.3 && p.floor() <= 14 / 16.0 * 1.5);
                check(id + " has room over it: " + p.room(), p.room() > 0.6);
            }
        }
        check("all of them were asked", seats > 40);
        FrameStats.Place bench = FrameStats.seats(cart("v_bench")).get(0), saddle = FrameStats.seats(cart("v_saddle")).get(0);
        check("a bench is higher than a saddle by a cushion: " + (bench.y() - saddle.y()), Math.abs(bench.y() - saddle.y() - 1.5 / 16) < 1e-6);
        for (VehiclePart c : List.of(VehiclePart.CART, VehiclePart.WAGON, VehiclePart.SKIFF, VehiclePart.BARGE)) {
            VehicleDesign d = VehicleDesign.of("Old", c, List.of(), VehicleLooks.DEFAULT);
            check("an old " + c.title + " seats as many as ever, each apart", FrameStats.seats(d).size() == dev.primordia.core.civ.vehicle.VehicleRules.stats(d).seats()
                    && FrameStats.seats(d).stream().map(p -> List.of(p.x(), p.z())).distinct().count() == FrameStats.seats(d).size());
        }
    }
}
