package dev.primordia.core;

import com.google.gson.JsonParser;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.arena.LairAura;
import dev.primordia.core.arena.LairDen;
import dev.primordia.core.arena.LairDen.Part;
import dev.primordia.core.arena.LairDen.Spot;
import dev.primordia.core.companion.ArenaRules;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.EyeLights;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.wild.ApexDesign;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static dev.primordia.core.CoreTests.check;

/** What an apex's home is laid as, its air and the light of its eyes. Run by {@link CoreTests}. */
final class LairHomeTests {
    private LairHomeTests() {}

    static void run() throws IOException {
        for (LairAura land : LairAura.values()) for (long seed : new long[]{1, 7, 20261228L, -5}) home(land, seed);
        air();
        eyes();
    }

    private static void home(LairAura land, long seed) {
        Map<Spot, Part> plan = LairDen.plan(land, seed);
        String name = land + " " + seed;
        check(name + " is the same each time", plan.equals(LairDen.plan(land, seed)));
        boolean open = true, clear = true, within = true;
        int high = 0;
        for (var e : plan.entrySet()) {
            Spot s = e.getKey();
            double d = Math.hypot(s.x(), s.z());
            if (e.getValue().floor() != (s.y() == 0)) within = false;
            if (s.y() == 0) continue;
            high = Math.max(high, s.y());
            within &= s.y() <= LairDen.HIGH && d <= LairDen.REACH + 1.5;
            open &= Math.abs(s.x()) > 2 && Math.abs(s.z()) > 2;
            clear &= d > ArenaRules.RADIUS - 1 || s.y() >= LairDen.CLEAR_UNDER || e.getValue() == Part.LIGHT && s.y() == 1 && d > ArenaRules.RADIUS - 3;
        }
        check(name + " keeps to its bounds", within);
        check(name + " leaves the four ways in open", open);
        check(name + " leaves the floor free to walk on", clear);
        check(name + (LairDen.stands(land) ? " stands tall" : " only marks the floor"), LairDen.stands(land) ? high >= 9 : high == 0);
        check(name + " has a bed", plan.get(new Spot(0, 0, 0)) == Part.BED && plan.containsValue(Part.TORN));
        if (!LairDen.stands(land)) return;
        // A lair is found again by its bones: each of them has to stay the top of its column.
        int r = ArenaRules.RADIUS, bones = 0, all = 0;
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            double d = Math.hypot(x, z);
            if (d <= r - 1 || d > r + 0.5 || Math.abs(x) <= 2 || Math.abs(z) <= 2 || !LairDen.bone(x, z)) continue;
            all++;
            Part top = null;
            for (int y = 1; y <= LairDen.HIGH; y++) if (plan.get(new Spot(x, y, z)) != null) top = plan.get(new Spot(x, y, z));
            if (top == Part.BONE) bones++;
        }
        check(name + " shows all of its ring's bones: " + bones + " of " + all, all > 10 && bones == all);
    }

    private static void air() {
        check("its air is full by it and gone far off", LairAura.near(0) == 1 && LairAura.near(LairAura.GONE) == 0 && LairAura.near(40) > 0.2 && LairAura.near(40) < 0.8);
        double most = 0;
        for (double t = 0; t < 400; t += 0.05) most = Math.max(most, Math.abs(LairAura.breath(t + 0.05) - LairAura.breath(t)));
        check("nothing flashes: its glow changes by less than a sixtieth in a tick", most < 1 / 60.0);
        double fastest = 0;
        for (int i = 0; i < LairAura.BANKS; i++) {
            var a = LairAura.bank(i, 100);
            var b = LairAura.bank(i, 101);
            fastest = Math.max(fastest, Math.hypot(a.x() - b.x(), a.z() - b.z()));
            check("mist stays about the floor", Math.hypot(a.x(), a.z()) < ArenaRules.RADIUS && a.thick() > 0 && a.thick() <= 1);
        }
        check("mist drifts slowly: " + fastest, fastest < 0.5);
    }

    private static void eyes() throws IOException {
        var art = RealParts.art();
        int lit = 0;
        for (Path f : Files.list(Path.of("src/main/resources/data/primordia/apex")).sorted().toList()) {
            var g = ApexDesign.read(JsonParser.parseString(Files.readString(f)).getAsJsonObject(), new UUID(1, 2), RealParts.PARTS);
            var rig = new CreatureRig(g, RealParts.PARTS);
            var look = CreatureLook.build(g, RealParts.PARTS, rig, art);
            var still = new CreatureRig.Motion(0, 0, 0, 0);
            var boxes = look.mesh(RealParts.PARTS, rig, rig.pose(still, CreatureRig.FLAT), still, 0, FaceInput.NONE).boxes();
            List<EyeLights.Light> eyes = new EyeLights(look.glow()).of(boxes);
            double front = boxes.stream().mapToDouble(b -> b.center().z()).max().orElseThrow();
            check(g.name() + "'s lights are on its face", eyes.size() <= EyeLights.MOST && eyes.stream().allMatch(l -> l.at().z() > 0 && l.at().z() < front + 1 && l.size() < 1));
            if (!eyes.isEmpty()) lit++;
        }
        check("nearly every apex has eyes that burn: " + lit, lit >= 11);
    }
}
