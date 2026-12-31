package dev.primordia.core;

import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.core.voyage.headquarters.HqModels;
import dev.primordia.core.voyage.headquarters.HqPlan;
import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.core.voyage.headquarters.HqSites;
import dev.primordia.core.voyage.headquarters.KeepPlan;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Dependency-free checks for empires' headquarters. Run with {@code ./gradlew headquartersTests}. */
public final class HeadquartersTests {
    private static int passed, failed;

    public static void main(String[] args) {
        kinds();
        models();
        broken();
        keep();
        sites();
        System.out.println("Headquarters tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void kinds() {
        check("a trader has a station and the warlike a city", HqKind.of("trader").orElseThrow().form == HqKind.Form.STATION && HqKind.of("warlike").orElseThrow().form == HqKind.Form.CITY);
        check("the power round the Kiln has none", HqKind.of("hoarder").isEmpty());
        check("a data pack's own temperament has one too, always the same", HqKind.of("bakers").isPresent() && HqKind.of("bakers").equals(HqKind.of("bakers")));
    }

    static void models() {
        for (HqKind k : HqKind.values()) {
            HqModels.Dress dress = new HqModels.Dress("red", 7);
            HqPlan p = HqModels.plan(k, dress);
            List<String> wrong = p.problems();
            check("the model for " + k + " has what the rules need: " + wrong, wrong.isEmpty() && p.form() == k.form);
            StringBuilder a = new StringBuilder(), b = new StringBuilder();
            p.blocks().forEach((x, y, z, id) -> a.append(x).append(y).append(z).append(id));
            HqModels.plan(k, dress).blocks().forEach((x, y, z, id) -> b.append(x).append(y).append(z).append(id));
            check("and comes out the same each time", a.compareTo(b) == 0);
        }
    }

    /** What a model gets wrong is said. */
    static void broken() {
        HqPlan p = HqModels.plan(HqKind.TRADER, new HqModels.Dress("red", 7));
        HqPlan.Spot leader = p.all(HqPlan.Use.LEADER).findFirst().orElseThrow();
        p.blocks().set((int) Math.floor(leader.x()), (int) leader.y(), (int) Math.floor(leader.z()), "minecraft:stone");
        check("a leader in a wall is found", p.problems().stream().anyMatch(s -> s.contains("LEADER")));
        HqPlan q = HqModels.plan(HqKind.TRADER, new HqModels.Dress("red", 7));
        HqPlan airless = new HqPlan(q.form(), q.blocks(), q.spots(), q.places(), q.air().subList(0, 1));
        check("a way with no air is no way", !airless.problems().isEmpty());
        check("a place that is missing is named", new HqPlan(q.form(), q.blocks(), q.spots(), q.places().stream().filter(r -> r.place() != HqPlace.YARD).toList(), q.air()).problems().contains("needs one box for YARD"));
    }

    /** The Keep is the same place however things stand with it, and cheap to have near. */
    static void keep() {
        HqModels.Dress dress = new HqModels.Dress("red", 7);
        HqPlan busy = KeepPlan.plan(dress);
        for (KeepPlan.State state : KeepPlan.State.values()) {
            HqPlan p = KeepPlan.plan(dress, "light_blue", state, state == KeepPlan.State.ATTACKED ? Set.of(0, 1, 2, 3) : Set.of());
            check("the Keep keeps its spots and places when " + state, p.spots().equals(busy.spots()) && p.places().equals(busy.places()));
            // Its gate is shut in an attack, so there one lands, but walks in only once it is over.
            if (state != KeepPlan.State.ATTACKED) check("everyone can be reached when " + state + ": " + p.problems(), p.problems().isEmpty());
        }
        int[] ticking = {0};
        busy.blocks().forEach((x, y, z, b) -> {
            if (b.startsWith("campfire") || b.startsWith("barrel") || b.contains("furnace") || b.startsWith("smoker") || b.contains("_bed") || b.contains("skull") || b.contains("_banner") || b.contains("chest")) ticking[0]++;
        });
        check("the Keep has few blocks that hold data: " + ticking[0], ticking[0] <= 600);
        int[] out = {0}, box = {99, 999, 999, -999, -999, -999};
        KeepPlan.seatAlone(dress, "red", KeepPlan.State.BUSY).forEach((x, y, z, b) -> {
            if (!KeepPlan.SEAT_GROUND.holds(x, y, z)) out[0]++;
            int[] at = {x, y, z};
            for (int i = 0; i < 3; i++) {
                box[i] = Math.min(box[i], at[i]);
                box[i + 3] = Math.max(box[i + 3], at[i]);
            }
        });
        check("the Seat by itself keeps to its ground: " + java.util.Arrays.toString(box), out[0] == 0);
    }

    /** Every empire of a few galaxies has somewhere to put a station, whatever kind it is. */
    static void sites() {
        int none = 0, met = 0, count = 0;
        for (long seed : new long[]{1, 42, 2026}) {
            Galaxy g = Galaxy.generate(seed, Galaxy.DEFAULT_SIZE);
            for (EmpireGen.Realm r : EmpireGen.generate(g, seed, java.util.Map.of()).values()) {
                Star star = g.stars().get(r.home());
                SystemLayout s = SystemLayout.of(star, List.of());
                int index = EmpireLand.raisedPlanet(star);
                String home = index < 0 ? "" : StarPlanets.id(star.address(), index).dimension();
                List<HqSites.Site> at = HqSites.of(s, home);
                count++;
                if (at.isEmpty()) {
                    none++;
                    continue;
                }
                Optional<SystemLayout.Body> world = s.body(home);
                for (HqSites.Site x : at) if (s.bodies().stream().anyMatch(b -> b.distance(x.x(), x.y(), x.z()) < b.air() + 130)) met++;
                if (world.isPresent() && world.get().distance(at.get(0).x(), at.get(0).y(), at.get(0).z()) > world.get().radius() + 600) met++;
            }
        }
        check("every empire has room for a station: " + none + " of " + count + " have none", none == 0 && count > 40);
        check("beside its world and clear of the rest", met == 0);
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}
