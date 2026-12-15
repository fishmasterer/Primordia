package dev.primordia.core;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.save.Migrations;
import dev.primordia.core.species.Species;
import dev.primordia.core.species.SpeciesBook;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.stage.StageFlow;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Dependency-free checks for the 0.12.0 foundation: save migrations, the species book, stages. Run with {@code ./gradlew foundationTests}. */
public final class FoundationTests {
    private static int passed, failed;

    public static void main(String[] args) {
        migrationsRunInOrder();
        migrationsRefuseGaps();
        stageListIsConsistent();
        finishingTheCreatureStage();
        stagesThatShipLaterCatchUp();
        wildSpeciesAreRecordedOnce();
        playerSpeciesTrackTheirBody();
        System.out.println("Foundation tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    // ---- save migrations -----------------------------------------------------------------------------------

    static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    static Migrations<Map<String, Object>> chain() {
        return Migrations.<Map<String, Object>>of("test")
                .step(0, m -> m)
                .step(1, m -> { // rename "hp" to "health"
                    Map<String, Object> o = new HashMap<>(m);
                    if (o.containsKey("hp")) o.put("health", o.remove("hp"));
                    return o;
                })
                .step(2, m -> { // health is now stored doubled
                    Map<String, Object> o = new HashMap<>(m);
                    o.computeIfPresent("health", (k, v) -> (Integer) v * 2);
                    return o;
                })
                .build();
    }

    static void migrationsRunInOrder() {
        var c = chain();
        check("current is the step count", c.current() == 3);
        check("unversioned data runs every step", c.upgrade(0, map("hp", 5)).equals(map("health", 10)));
        check("v2 data runs only the last step", c.upgrade(2, map("health", 5)).equals(map("health", 10)));
        check("current data is untouched", c.upgrade(3, map("health", 5)).equals(map("health", 5)));
        check("newer data is untouched", c.upgrade(9, map("x", 1)).equals(map("x", 1)) && c.outcome(9) == Migrations.Outcome.NEWER);
        check("outcomes", c.outcome(0) == Migrations.Outcome.UPGRADED && c.outcome(3) == Migrations.Outcome.UP_TO_DATE);
        check("negative versions are treated as 0", c.upgrade(-1, map("hp", 1)).equals(map("health", 2)));
    }

    static void migrationsRefuseGaps() {
        boolean threw = false;
        try {
            Migrations.<String>of("gap").step(0, s -> s).step(2, s -> s);
        } catch (IllegalStateException e) {
            threw = true;
        }
        check("a step out of order is refused", threw);
        check("an empty chain is version 0", Migrations.<String>of("empty").build().current() == 0);
    }

    // ---- stages --------------------------------------------------------------------------------------------

    static void stageListIsConsistent() {
        check("creature is playable", Stage.byId(Stage.CREATURE).map(Stage::playable).orElse(false));
        check("creature leads to tribe", Stage.byId(Stage.CREATURE).flatMap(Stage::nextStage).map(Stage::id).orElse("").equals(Stage.TRIBE));
        check("tide pool is optional and leads to creature",
                Stage.byId(Stage.TIDE_POOL).map(s -> s.optional() && s.next().equals(Stage.CREATURE)).orElse(false));
        check("voyage is last", Stage.byId(Stage.VOYAGE).map(s -> s.next().isEmpty()).orElse(false));
        boolean nextsExist = true;
        for (Stage s : Stage.ALL) if (!s.next().isEmpty() && Stage.byId(s.next()).isEmpty()) nextsExist = false;
        check("every next stage exists", nextsExist);
        check("ids are unique", Stage.ALL.stream().map(Stage::id).distinct().count() == Stage.ALL.size());
        check("none is known but not listed", Stage.known(Stage.NONE) && Stage.byId(Stage.NONE).isEmpty() && !Stage.known("bogus"));
        check("order follows play", Stage.order(Stage.CREATURE) < Stage.order(Stage.TRIBE) && Stage.order(Stage.NONE) == -1);
    }

    static void finishingTheCreatureStage() {
        var r = StageFlow.complete(Stage.CREATURE, Set.of());
        check("finishing records it", r.completed().contains(Stage.CREATURE) && r.finished());
        check("tribe isn't built, so you stay", r.current().equals(Stage.CREATURE) && !r.advanced());
        check("and wait for it", StageFlow.waitingForNext(r.current(), r.completed()));
        var again = StageFlow.complete(r.current(), r.completed());
        check("a second check announces nothing", !again.changed() && again.completed().equals(r.completed()));
        check("players who haven't hatched can't finish", !StageFlow.complete(Stage.NONE, Set.of()).changed());
        check("not waiting before finishing", !StageFlow.waitingForNext(Stage.CREATURE, Set.of()));
    }

    static void stagesThatShipLaterCatchUp() {
        // The tide pool isn't built either, but creature is: finishing it moves you on at once.
        var r = StageFlow.complete(Stage.TIDE_POOL, Set.of());
        check("finishing the tide pool moves you to creature", r.current().equals(Stage.CREATURE) && r.advanced() && r.finished());
        var c = StageFlow.catchUp(Stage.TIDE_POOL, Set.of(Stage.TIDE_POOL));
        check("catch-up moves past finished stages", c.current().equals(Stage.CREATURE) && c.advanced());
        var stay = StageFlow.catchUp(Stage.CREATURE, Set.of(Stage.CREATURE));
        check("catch-up stops before an unbuilt stage", stay.current().equals(Stage.CREATURE) && !stay.changed());
        check("catch-up leaves unfinished stages", !StageFlow.catchUp(Stage.CREATURE, Set.of()).changed());
    }

    // ---- species -------------------------------------------------------------------------------------------

    static void wildSpeciesAreRecordedOnce() {
        SpeciesBook book = new SpeciesBook();
        Genome g = CoreTests.gravelback();
        check("first sighting records it", book.ensureWild(g, "Gravelback"));
        check("later sightings change nothing", !book.ensureWild(GenomeEdits.withName(g, "Other"), "Other"));
        Species s = book.find(g.id()).orElseThrow();
        check("wild species have no founder or owners", s.wild() && s.owners().isEmpty() && s.revision() == 0);
        check("wild species are in the creature stage", s.stage().equals(Stage.CREATURE));
        check("keyed by the genome id", s.id().equals(g.id()) && book.size() == 1);
    }

    static void playerSpeciesTrackTheirBody() {
        SpeciesBook book = new SpeciesBook();
        UUID player = UUID.randomUUID();
        Genome founder = CoreTests.gravelback();
        UUID speciesId = founder.id();
        check("founding records it", book.player(player, speciesId, founder, founder, "Gravelback", Stage.CREATURE));
        Species s = book.find(speciesId).orElseThrow();
        check("founder owns it", s.founder().orElseThrow().equals(player) && s.ownedBy(player) && !s.wild());
        check("revision starts at 0", s.revision() == 0 && s.body().equals(founder) && s.founderBody().equals(founder));
        check("same body changes nothing", !book.player(player, speciesId, founder, founder, "Gravelback", Stage.CREATURE));
        Genome evolved = GenomeEdits.stretch(founder, 1.2);
        check("a new body is recorded", book.player(player, speciesId, founder, evolved, "Gravelback", Stage.CREATURE));
        s = book.find(speciesId).orElseThrow();
        check("revision goes up", s.revision() == 1 && s.body().equals(evolved) && s.founderBody().equals(founder));
        check("a stage change is recorded without a revision",
                book.player(player, speciesId, founder, evolved, "Gravelback", Stage.TRIBE) && book.find(speciesId).orElseThrow().revision() == 1);
        UUID friend = UUID.randomUUID();
        check("sharing adds an owner", book.update(speciesId, x -> x.withOwner(friend)) && book.find(speciesId).orElseThrow().ownedBy(friend));
        check("updating a missing species does nothing", !book.update(UUID.randomUUID(), x -> x.withName("x")));
        check("owners are a snapshot", book.find(speciesId).orElseThrow().owners().equals(Set.of(player, friend)));
        // A body whose own id differs from the species id (an edited copy) still lands on the species.
        Genome copy = new Genome(founder.format(), UUID.randomUUID(), "Copy", founder.author(), founder.segments(),
                founder.spineLength(), founder.parts(), founder.paint(), 2, 10);
        book.player(player, speciesId, founder, copy, "Gravelback", Stage.TRIBE);
        check("keyed by species id, not body id", book.find(speciesId).orElseThrow().body().equals(copy) && book.find(copy.id()).isEmpty());
        check("no duplicate species", book.all().size() == 1 && List.copyOf(book.all()).get(0).id().equals(speciesId));
    }

    static void check(String name, boolean ok) {
        if (ok) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}
