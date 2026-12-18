package dev.primordia.core;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.save.Migrations;
import dev.primordia.core.species.Species;
import dev.primordia.core.species.SpeciesBook;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.stage.StageFlow;
import dev.primordia.core.stage.StageRules;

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
        actStagesWaitForTheirAct();
        stageIsTheFurthestReached();
        foundingATown();
        holdingsSwitchSystems();
        wildSpeciesAreRecordedOnce();
        playerSpeciesTrackTheirBody();
        claimsKnowTheirOwners();
        claimChecksFollowThePolicy();
        claimantsRoundTrip();
        scheduleRunsJobsInOrder();
        cooldownsWaitAndClear();
        calendarSeesNightAndDay();
        everySaveIsVersioned();
        everyWorldFileIsAStore();
        dnaNeverWrapsOrGoesNegative();
        stageCompleteLinesFitTheNextStage();
        scopedStateEndsWithTheServer();
        noStaticServerState();
        backupsHoldOurFilesAndKeepTheNewestTen();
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
        check("tribe waits for its Totem, so you stay", r.current().equals(Stage.CREATURE) && !r.advanced());
        check("and may found one", StageFlow.readyToEnter(r.current(), r.completed()) && !StageFlow.waitingForNext(r.current(), r.completed()));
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
        check("catch-up stops before an ACT stage", stay.current().equals(Stage.CREATURE) && !stay.changed());
        check("catch-up leaves unfinished stages", !StageFlow.catchUp(Stage.CREATURE, Set.of()).changed());
    }

    /** The stage list as it will be once Tribe ships: playable, entered by placing a Totem. */
    static java.util.List<Stage> tribeShipped() {
        java.util.List<Stage> out = new java.util.ArrayList<>();
        for (Stage s : Stage.ALL) out.add(s.id().equals(Stage.TRIBE) ? new Stage(s.id(), s.title(), s.next(), true, s.optional(), s.entry()) : s);
        return out;
    }

    static void actStagesWaitForTheirAct() {
        var stages = tribeShipped();
        check("tribe is entered by an act", Stage.byId(Stage.TRIBE).map(s -> s.entry() == Stage.Entry.ACT).orElse(false));
        check("creature starts on its own", Stage.byId(Stage.CREATURE).map(s -> s.entry() == Stage.Entry.AUTO).orElse(false));
        var login = StageFlow.catchUp(Stage.CREATURE, Set.of(Stage.CREATURE), stages);
        check("shipping tribe moves no one at login", login.current().equals(Stage.CREATURE) && !login.changed());
        var done = StageFlow.complete(Stage.CREATURE, Set.of(), stages);
        check("finishing the creature stage only unlocks tribe", done.current().equals(Stage.CREATURE) && done.finished() && !done.advanced());
        check("and you are ready to found", StageFlow.readyToEnter(done.current(), done.completed(), stages));
        check("not ready before finishing", !StageFlow.readyToEnter(Stage.CREATURE, Set.of(), stages));
        var founded = StageFlow.enter(Stage.CREATURE, Set.of(Stage.CREATURE), Stage.TRIBE, stages);
        check("placing a Totem enters tribe", founded.current().equals(Stage.TRIBE) && founded.advanced());
        check("the act needs the gate", !StageFlow.enter(Stage.CREATURE, Set.of(), Stage.TRIBE, stages).advanced());
        check("civilization is built, so a finished chief may found a town",
                StageFlow.readyToEnter(Stage.TRIBE, Set.of(Stage.CREATURE, Stage.TRIBE), stages)
                        && !StageFlow.waitingForNext(Stage.TRIBE, Set.of(Stage.CREATURE, Stage.TRIBE)));
        check("no skipping ahead", !StageFlow.enter(Stage.CREATURE, Set.of(Stage.CREATURE), Stage.CIVILIZATION, stages).advanced());
        var again = StageFlow.enter(Stage.TRIBE, Set.of(Stage.CREATURE), Stage.TRIBE, stages);
        check("a second Totem never moves you back", again.current().equals(Stage.TRIBE) && !again.changed());
        check("the tide pool still crawls ashore on its own",
                StageFlow.complete(Stage.TIDE_POOL, Set.of(), stages).current().equals(Stage.CREATURE));
    }

    /** Tribe to Civilization: the gate, the act, the land and the style (core.civ). */
    static void foundingATown() {
        var login = StageFlow.catchUp(Stage.TRIBE, Set.of(Stage.CREATURE, Stage.TRIBE));
        check("shipping civilization moves no chief at login", login.current().equals(Stage.TRIBE) && !login.changed());
        var done = StageFlow.complete(Stage.TRIBE, Set.of(Stage.CREATURE));
        check("finishing the tribe stage only unlocks the town", done.current().equals(Stage.TRIBE) && done.finished() && !done.advanced());
        check("not ready before the gate", !StageFlow.readyToEnter(Stage.TRIBE, Set.of(Stage.CREATURE)));
        var entered = StageFlow.enter(Stage.TRIBE, Set.of(Stage.CREATURE, Stage.TRIBE), Stage.CIVILIZATION);
        check("raising the Town Hall enters civilization", entered.current().equals(Stage.CIVILIZATION) && entered.advanced());
        check("no town without the gate", !StageFlow.enter(Stage.TRIBE, Set.of(Stage.CREATURE), Stage.CIVILIZATION).advanced());
        check("voyage has shipped, so a finished town leader may launch",
                StageFlow.readyToEnter(Stage.CIVILIZATION, Set.of(Stage.CREATURE, Stage.TRIBE, Stage.CIVILIZATION))
                        && !StageFlow.waitingForNext(Stage.CIVILIZATION, Set.of(Stage.CREATURE, Stage.TRIBE, Stage.CIVILIZATION)));
        check("finishing civilization moves nobody: voyage waits for the Launch Pad",
                StageFlow.catchUp(Stage.CIVILIZATION, Set.of(Stage.CREATURE, Stage.TRIBE, Stage.CIVILIZATION)).current().equals(Stage.CIVILIZATION));
        check("placing the pad enters voyage", StageFlow.enter(Stage.CIVILIZATION, Set.of(Stage.CREATURE, Stage.TRIBE, Stage.CIVILIZATION),
                Stage.VOYAGE).current().equals(Stage.VOYAGE));
        check("no voyage before civilization is done",
                !StageFlow.enter(Stage.CIVILIZATION, Set.of(Stage.CREATURE, Stage.TRIBE), Stage.VOYAGE).advanced());
        check("a town keeps the land systems", StageRules.allows(Stage.CIVILIZATION, StageRules.Feature.PACK)
                && !StageRules.allows(Stage.CIVILIZATION, StageRules.Feature.CREATURE_GOALS));

        UUID tribeId = UUID.randomUUID();
        var tribe = new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, tribeId);
        var neighbour = new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, UUID.randomUUID());
        // Tribe land: the 5x5 around chunk (0,0). A neighbour holds chunk (3,0); a stranger's Nest sits in (-3,-3).
        java.util.function.Function<dev.primordia.core.claim.ChunkRef, java.util.Optional<dev.primordia.core.claim.Claimant>> owners = c ->
                Math.abs(c.x()) <= 2 && Math.abs(c.z()) <= 2 ? java.util.Optional.of(tribe)
                        : c.x() == 3 && c.z() == 0 ? java.util.Optional.of(neighbour) : java.util.Optional.empty();
        java.util.function.Predicate<dev.primordia.core.claim.ChunkRef> home = c -> c.x() == -3 && c.z() == -3;
        var ready = new dev.primordia.core.civ.TownFounding.Site(true, java.util.Optional.of(tribe), false, owners, tribe::equals, home);
        var onLand = new dev.primordia.core.claim.ChunkRef("o", 1, 1);
        var offLand = new dev.primordia.core.claim.ChunkRef("o", 5, 5);
        check("a ready chief may found on tribe land", dev.primordia.core.civ.TownFounding.placeRefusal(ready, onLand).isEmpty());
        check("the Hall must stand on tribe land", dev.primordia.core.civ.TownFounding.placeRefusal(ready, offLand)
                .equals(java.util.Optional.of(dev.primordia.core.civ.TownFounding.Refusal.OUTSIDE_LAND)));
        check("a neighbour's chunk is not tribe land", dev.primordia.core.civ.TownFounding.placeRefusal(ready, new dev.primordia.core.claim.ChunkRef("o", 3, 0)).isPresent());
        var early = new dev.primordia.core.civ.TownFounding.Site(false, java.util.Optional.of(tribe), false, owners, tribe::equals, home);
        check("the gate comes first", dev.primordia.core.civ.TownFounding.placeRefusal(early, onLand)
                .equals(java.util.Optional.of(dev.primordia.core.civ.TownFounding.Refusal.GATE)));
        var noTribe = new dev.primordia.core.civ.TownFounding.Site(true, java.util.Optional.empty(), false, owners, x -> false, home);
        check("a town grows from a tribe", dev.primordia.core.civ.TownFounding.placeRefusal(noTribe, onLand)
                .equals(java.util.Optional.of(dev.primordia.core.civ.TownFounding.Refusal.NO_TRIBE)));
        var twice = new dev.primordia.core.civ.TownFounding.Site(true, java.util.Optional.of(tribe), true, owners, tribe::equals, home);
        check("one town per tribe", dev.primordia.core.civ.TownFounding.placeRefusal(twice, onLand)
                .equals(java.util.Optional.of(dev.primordia.core.civ.TownFounding.Refusal.HAS_TOWN)));

        var growth = dev.primordia.core.civ.TownFounding.growth(ready, "o", 8, 8);
        check("the town adds the 7x7 ring around the 5x5, less a neighbour and a stranger's home",
                growth.size() == 49 - 25 - 2 && !growth.contains(new dev.primordia.core.claim.ChunkRef("o", 3, 0))
                        && !growth.contains(new dev.primordia.core.claim.ChunkRef("o", -3, -3))
                        && growth.contains(new dev.primordia.core.claim.ChunkRef("o", 3, 3)));
        var carry = dev.primordia.core.civ.TownFounding.carryover(14, 4, 2, dev.primordia.core.civ.TownStyle.HEARTHBOUND);
        check("members become citizens, land 5x5 to 7x7", carry.citizens() == 14 && carry.claimFrom() == 5 && carry.claimTo() == 7);

        check("raids make a martial town", dev.primordia.core.civ.TownStyle.of(java.util.Optional.of(dev.primordia.core.tribe.TribeCard.AGGRESSIVE))
                == dev.primordia.core.civ.TownStyle.MARTIAL);
        check("trials make a hearthbound town", dev.primordia.core.civ.TownStyle.of(java.util.Optional.of(dev.primordia.core.tribe.TribeCard.FRIENDLY))
                == dev.primordia.core.civ.TownStyle.HEARTHBOUND);
        check("no card is mercantile, Spore's mixed outcome", dev.primordia.core.civ.TownStyle.of(java.util.Optional.empty())
                == dev.primordia.core.civ.TownStyle.MERCANTILE);
        check("a style makes its buildings 20% cheaper", dev.primordia.core.civ.TownStyle.HEARTHBOUND.cost("house", 30) == 24
                && dev.primordia.core.civ.TownStyle.HEARTHBOUND.cost("market", 30) == 30);
        check("and says so in one line", dev.primordia.core.civ.TownStyle.HEARTHBOUND.perk().equals("Houses and temples 20% cheaper"));
    }

    static void stageIsTheFurthestReached() {
        check("a new generation's Spawnling has reached creature",
                StageFlow.furthest(Stage.TIDE_POOL, Set.of(Stage.TIDE_POOL, Stage.CREATURE)).equals(Stage.CREATURE));
        check("a chief stays in tribe", StageFlow.furthest(Stage.TRIBE, Set.of(Stage.CREATURE)).equals(Stage.TRIBE));
        check("nothing finished, nothing gained", StageFlow.furthest(Stage.CREATURE, Set.of()).equals(Stage.CREATURE));
    }

    static void holdingsSwitchSystems() {
        var chief = new StageRules.Holdings(Stage.TRIBE, false, true, true);
        var lapsed = new StageRules.Holdings(Stage.TRIBE, false, false, true);
        var ready = new StageRules.Holdings(Stage.CREATURE, false, false, true);
        var young = new StageRules.Holdings(Stage.CREATURE, false, false, false);
        var spawnling = new StageRules.Holdings(Stage.CREATURE, true, false, true);
        check("a chief has no Nest raids", !StageRules.allows(chief, StageRules.Feature.NEST_RAIDS));
        check("a chief has no migration", !StageRules.allows(chief, StageRules.Feature.MIGRATION));
        check("a chief keeps the pack", StageRules.allows(chief, StageRules.Feature.PACK));
        check("a chief leads", StageRules.allows(chief, StageRules.Feature.TRIBE_CHIEF));
        check("a lapsed chief gets Nest raids back", StageRules.allows(lapsed, StageRules.Feature.NEST_RAIDS));
        check("a lapsed chief leads nothing", !StageRules.allows(lapsed, StageRules.Feature.TRIBE_CHIEF));
        check("a lapsed chief has no creature goal", !StageRules.allows(lapsed, StageRules.Feature.CREATURE_GOALS));
        check("ready players keep the goal tracker", StageRules.allows(ready, StageRules.Feature.CREATURE_GOALS));
        check("any land player may live in a tribe", StageRules.allows(young, StageRules.Feature.TRIBE_LIVE));
        check("commanding needs the creature stage done", !StageRules.allows(young, StageRules.Feature.TRIBE_COMMAND)
                && StageRules.allows(ready, StageRules.Feature.TRIBE_COMMAND));
        check("a Spawnling gets the pool's rules", StageRules.allows(spawnling, StageRules.Feature.SWIM_EDITOR)
                && !StageRules.allows(spawnling, StageRules.Feature.PACK) && !StageRules.allows(spawnling, StageRules.Feature.TRIBE_LIVE));
        check("unhatched get nothing", !StageRules.allows(StageRules.Holdings.of(Stage.NONE), StageRules.Feature.TRIBE_LIVE));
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

    // ---- claims --------------------------------------------------------------------------------------------

    static final String OW = "minecraft:overworld";

    static void claimsKnowTheirOwners() {
        var map = new dev.primordia.core.claim.ClaimMap();
        var a = dev.primordia.core.claim.Claimant.player(UUID.randomUUID());
        var b = dev.primordia.core.claim.Claimant.team(UUID.randomUUID());
        var c0 = new dev.primordia.core.claim.ChunkRef(OW, 0, 0);
        var far = new dev.primordia.core.claim.ChunkRef(OW, -100000, 31250);
        var nether = new dev.primordia.core.claim.ChunkRef("minecraft:the_nether", 0, 0);
        check("claim a free chunk", map.claim(c0, a, 0) == dev.primordia.core.claim.ClaimMap.Result.CLAIMED);
        check("claiming again is a no-op", map.claim(c0, a, 0) == dev.primordia.core.claim.ClaimMap.Result.ALREADY_YOURS);
        check("someone else's chunk is taken", map.claim(c0, b, 0) == dev.primordia.core.claim.ClaimMap.Result.TAKEN);
        check("dimensions are separate", map.claim(nether, b, 0) == dev.primordia.core.claim.ClaimMap.Result.CLAIMED);
        check("far, negative chunks pack and unpack", map.claim(far, a, 0) == dev.primordia.core.claim.ClaimMap.Result.CLAIMED
                && map.ownerAt(far).orElseThrow().equals(a) && dev.primordia.core.claim.ChunkRef.unpack(OW, far.packed()).equals(far));
        check("limit", map.claim(new dev.primordia.core.claim.ChunkRef(OW, 1, 0), a, 2) == dev.primordia.core.claim.ClaimMap.Result.LIMIT_REACHED);
        check("block to chunk", dev.primordia.core.claim.ChunkRef.ofBlock(OW, -1, 17).equals(new dev.primordia.core.claim.ChunkRef(OW, -1, 1)));
        check("counts", map.count(a) == 2 && map.count(b) == 1 && map.total() == 3);
        check("only the owner unclaims", !map.unclaim(c0, b) && map.unclaim(c0, a) && map.ownerAt(c0).isEmpty() && map.count(a) == 1);
        var tribe = new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, UUID.randomUUID());
        check("transfer", map.transfer(a, tribe) == 1 && map.ownerAt(far).orElseThrow().equals(tribe) && map.count(a) == 0);
        check("release all", map.releaseAll(tribe) == 1 && map.total() == 1);
    }

    static void claimChecksFollowThePolicy() {
        var map = new dev.primordia.core.claim.ClaimMap();
        UUID owner = UUID.randomUUID(), friend = UUID.randomUUID(), stranger = UUID.randomUUID(), enemy = UUID.randomUUID();
        var land = new dev.primordia.core.claim.ChunkRef(OW, 3, 3);
        var wild = new dev.primordia.core.claim.ChunkRef(OW, 4, 3);
        var mine = dev.primordia.core.claim.Claimant.player(owner);
        map.claim(land, mine, 0);
        dev.primordia.core.claim.ClaimRules.Relations rel = (p, o) -> p.equals(friend) ? dev.primordia.core.claim.Relation.ALLY
                : p.equals(enemy) ? dev.primordia.core.claim.Relation.HOSTILE : null;
        var BREAK = dev.primordia.core.claim.ClaimAction.BREAK;
        var USE = dev.primordia.core.claim.ClaimAction.USE;
        check("wild land allows everything", dev.primordia.core.claim.ClaimRules.check(map, wild, stranger, BREAK, rel).allowed());
        check("owner may break", dev.primordia.core.claim.ClaimRules.check(map, land, owner, BREAK, rel).allowed());
        check("ally may use, not break", dev.primordia.core.claim.ClaimRules.check(map, land, friend, USE, rel).allowed()
                && !dev.primordia.core.claim.ClaimRules.check(map, land, friend, BREAK, rel).allowed());
        check("outsider may do nothing", !dev.primordia.core.claim.ClaimRules.check(map, land, stranger, USE, rel).allowed());
        map.setPolicy(mine, map.policy(mine).with(dev.primordia.core.claim.Relation.OUTSIDER, USE, true));
        check("open to outsiders", dev.primordia.core.claim.ClaimRules.check(map, land, stranger, USE, rel).allowed());
        check("but never to enemies", !dev.primordia.core.claim.ClaimRules.check(map, land, enemy, USE, rel).allowed()
                && dev.primordia.core.claim.ClaimRules.check(map, land, enemy, USE, rel).relation() == dev.primordia.core.claim.Relation.HOSTILE);
        check("decision names the owner", dev.primordia.core.claim.ClaimRules.check(map, land, stranger, BREAK, rel).owner().orElseThrow().equals(mine));
        var R = dev.primordia.core.claim.Relation.class;
        check("membership beats war", dev.primordia.core.claim.Relation.MEMBER.combine(dev.primordia.core.claim.Relation.HOSTILE) == dev.primordia.core.claim.Relation.MEMBER);
        check("war beats alliance", dev.primordia.core.claim.Relation.ALLY.combine(dev.primordia.core.claim.Relation.HOSTILE) == dev.primordia.core.claim.Relation.HOSTILE);
        check("alliance beats outsider", dev.primordia.core.claim.Relation.OUTSIDER.combine(dev.primordia.core.claim.Relation.ALLY) == dev.primordia.core.claim.Relation.ALLY && R != null);
    }

    static void claimantsRoundTrip() {
        var c = new dev.primordia.core.claim.Claimant("Settlement", UUID.randomUUID());
        check("kind is lower case", c.kind().equals("settlement"));
        check("key round trip", dev.primordia.core.claim.Claimant.parse(c.key()).orElseThrow().equals(c));
        check("bad keys parse to nothing", dev.primordia.core.claim.Claimant.parse("nope").isEmpty()
                && dev.primordia.core.claim.Claimant.parse("player/not-a-uuid").isEmpty());
    }

    // ---- world clock ---------------------------------------------------------------------------------------

    static void scheduleRunsJobsInOrder() {
        var s = new dev.primordia.core.clock.Schedule<String>();
        s.schedule("raid", "grace:a", 100, "a");
        s.schedule("festival", "town1", 50, "f");
        s.schedule("raid", "grace:b", 100, "b");
        s.schedule("alliance", "x|y", 200, "x");
        check("nothing due early", s.takeDue(49).isEmpty() && s.size() == 4);
        check("remaining", s.remaining("alliance", "x|y", 150) == 50 && s.remaining("alliance", "none", 0) == -1);
        var due = s.takeDue(100);
        check("due jobs come earliest first, then in the order made", due.size() == 3 && due.get(0).payload().equals("f")
                && due.get(1).payload().equals("a") && due.get(2).payload().equals("b"));
        check("taken jobs are gone", s.size() == 1 && s.find("raid", "grace:a").isEmpty());
        s.schedule("alliance", "x|y", 300, "moved");
        check("scheduling the same name moves it", s.size() == 1 && s.find("alliance", "x|y").orElseThrow().due() == 300);
        s.schedule("raid", "grace:c", 10, "c");
        s.schedule("raid", "other", 10, "o");
        check("cancel by prefix", s.cancelAll("raid", "grace:") == 1 && s.size() == 2);
        var restored = new dev.primordia.core.clock.Schedule<String>();
        for (var j : s.all()) restored.restore(j.seq(), j.kind(), j.key(), j.due(), j.payload());
        restored.schedule("late", "k", 10, "new");
        var all = restored.takeDue(1000);
        check("restored jobs keep their order and new ones go after", all.size() == 3 && all.get(0).payload().equals("o")
                && all.get(1).payload().equals("new"));
    }

    static void cooldownsWaitAndClear() {
        var c = new dev.primordia.core.clock.Cooldowns();
        UUID p = UUID.randomUUID(), q = UUID.randomUUID();
        String roar = dev.primordia.core.clock.Cooldowns.key("display_roar", p);
        check("ready at first, even at tick 0", c.tryUse(roar, 0, 100));
        check("then waits", !c.tryUse(roar, 50, 100) && c.left(roar, 50) == 50);
        check("then ready again", c.tryUse(roar, 100, 100));
        c.start(dev.primordia.core.clock.Cooldowns.key("display_roar", q), 0, 100);
        c.start(dev.primordia.core.clock.Cooldowns.key("style", p), 0, 100);
        c.clearWho(p);
        check("clear one player", c.size() == 1 && !c.ready(dev.primordia.core.clock.Cooldowns.key("display_roar", q), 10));
        c.clearKind("display_roar");
        check("clear one kind", c.size() == 0);
        c.start("x:1", 0, 10);
        c.prune(10);
        check("prune drops finished waits", c.size() == 0);
    }

    static void calendarSeesNightAndDay() {
        var W = dev.primordia.core.clock.WorldCalendar.class;
        check("dusk is night", dev.primordia.core.clock.WorldCalendar.isNight(13000) && !dev.primordia.core.clock.WorldCalendar.isNight(12999));
        check("night fell", dev.primordia.core.clock.WorldCalendar.between(12999, 13000) == dev.primordia.core.clock.WorldCalendar.Change.NIGHT_FELL);
        check("sleeping counts as dawn", dev.primordia.core.clock.WorldCalendar.between(18000, 24000) == dev.primordia.core.clock.WorldCalendar.Change.DAY_BROKE);
        check("new day after a sleep", dev.primordia.core.clock.WorldCalendar.newDay(18000, 24000)
                && !dev.primordia.core.clock.WorldCalendar.newDay(1000, 2000) && W != null);
        check("raids use the same night", dev.primordia.core.nest.RaidRules.isNight(20000) == dev.primordia.core.clock.WorldCalendar.isNight(20000));
    }

    /**
     * Every world file is a {@code WorldStore}: a new {@code SavedData} subclass, or a {@code setDirty()} call
     * outside the save package, fails the build. The store marks itself dirty on every change and versions its file,
     * so a hand-written one can't forget either (rival absorptions changed data after their last setDirty). The one exception
     * is the read-only view of the 0.11 raid species file, which is imported once and never written.
     */
    static void everyWorldFileIsAStore() {
        java.nio.file.Path src = java.nio.file.Path.of("src/main/java/dev/primordia/neoforge");
        java.util.Set<String> readOnly = java.util.Set.of("LegacyRaidSpecies");
        List<String> handWritten = new java.util.ArrayList<>(), dirtied = new java.util.ArrayList<>();
        var sub = java.util.regex.Pattern.compile("class (\\w+)(?:<[^>]*>)? extends (?:[\\w.]+\\.)?SavedData\\b");
        var dirty = java.util.regex.Pattern.compile("\\bsetDirty\\(\\s*\\)");
        try (var files = java.nio.file.Files.walk(src)) {
            for (java.nio.file.Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String rel = src.relativize(f).toString().replace('\\', '/');
                if (rel.startsWith("save/")) continue;
                String s = java.nio.file.Files.readString(f);
                var m = sub.matcher(s);
                while (m.find()) if (!readOnly.contains(m.group(1))) handWritten.add(rel + " (" + m.group(1) + ")");
                if (!rel.startsWith("test/") && dirty.matcher(s).find()) dirtied.add(rel);
            }
        } catch (java.io.IOException e) {
            check("sources readable", false);
            return;
        }
        check("no SavedData outside WorldStore " + handWritten, handWritten.isEmpty());
        check("no setDirty() outside the save package " + dirtied, dirtied.isEmpty());
    }

    /**
     * Every world file and player attachment goes through a {@code SaveFormats} chain, so a later format change has
     * an upgrade step to hang on. Until the shared-core pass, 21 tribe and civilization files and the Tide Pool
     * attachment had none. Reads the sources, like the lang-key check in {@code CoreTests}.
     */
    static void everySaveIsVersioned() {
        java.nio.file.Path src = java.nio.file.Path.of("src/main/java/dev/primordia/neoforge");
        List<String> unversioned = new java.util.ArrayList<>();
        int savedData = 0, attachments = 0;
        try (var files = java.nio.file.Files.walk(src)) {
            for (java.nio.file.Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String s = java.nio.file.Files.readString(f);
                String name = f.getFileName().toString();
                // A world file is a WorldStore, whose base reads through the chain and stamps the version (see everyWorldFileIsAStore).
                if (java.util.regex.Pattern.compile("class \\w+ extends WorldStore<").matcher(s).find()) savedData++;
                // A player attachment: its codec must be a Versioned one, wherever it is declared.
                var m = java.util.regex.Pattern.compile("\\.serialize\\(([\\w.]+)\\)").matcher(s);
                while (m.find()) {
                    String codec = m.group(1);
                    if (codec.contains("GlobalPos")) continue; // the home Nest: a plain list of positions, no format of its own
                    attachments++;
                    String owner = codec.substring(0, codec.lastIndexOf('.'));
                    owner = owner.substring(owner.lastIndexOf('.') + 1);
                    String field = codec.substring(codec.lastIndexOf('.') + 1);
                    java.nio.file.Path decl;
                    try (var all = java.nio.file.Files.walk(src)) {
                        String o = owner;
                        decl = all.filter(p -> p.getFileName().toString().equals(o + ".java")).findFirst().orElse(null);
                    }
                    String body = decl == null ? "" : java.nio.file.Files.readString(decl);
                    boolean ok = java.util.regex.Pattern.compile(field + " = [\\w.]*Versioned\\.codec\\(").matcher(body).find();
                    if (!ok) unversioned.add(codec);
                }
            }
        } catch (java.io.IOException e) {
            check("sources readable", false);
            return;
        }
        check("every world store and player attachment is versioned (" + savedData + " files, " + attachments
                + " attachments; unversioned " + unversioned + ")", unversioned.isEmpty() && savedData > 20 && attachments >= 5);
    }

    static void dnaNeverWrapsOrGoesNegative() {
        check("dna adds", dev.primordia.core.progress.DnaBalance.add(10, 5) == 15);
        check("dna caps instead of wrapping", dev.primordia.core.progress.DnaBalance.add(2_000_000_000, 2_000_000_000) == Integer.MAX_VALUE);
        check("dna floors at 0", dev.primordia.core.progress.DnaBalance.add(3, -10) == 0);
        check("lifetime ignores spending", dev.primordia.core.progress.DnaBalance.lifetimeAfter(100, -40) == 100);
        check("lifetime caps", dev.primordia.core.progress.DnaBalance.lifetimeAfter(Integer.MAX_VALUE - 1, 50) == Integer.MAX_VALUE);
        check("spend pays", dev.primordia.core.progress.DnaBalance.spend(50, 30).getAsInt() == 20);
        check("spend exact", dev.primordia.core.progress.DnaBalance.spend(30, 30).getAsInt() == 0);
        check("spend refuses short", dev.primordia.core.progress.DnaBalance.spend(29, 30).isEmpty());
        check("negative cost refunds", dev.primordia.core.progress.DnaBalance.spend(10, -5).getAsInt() == 15);
        check("free costs nothing", dev.primordia.core.progress.DnaBalance.spend(0, 0).getAsInt() == 0);
    }

    static void stageCompleteLinesFitTheNextStage() {
        var toCreature = StageFlow.complete(Stage.TIDE_POOL, Set.of());
        check("tide pool welcomes to creature", StageFlow.completionLine(Stage.TIDE_POOL, toCreature).equals("Tide Pool stage complete. Welcome to the creature stage."));
        var creature = StageFlow.complete(Stage.CREATURE, Set.of(Stage.TIDE_POOL));
        check("creature is ready to found a tribe", StageFlow.completionLine(Stage.CREATURE, creature).equals("Creature stage complete. You are ready to found a tribe."));
        var civ = StageFlow.complete(Stage.CIVILIZATION, Set.of(Stage.CREATURE, Stage.TRIBE));
        String line = StageFlow.completionLine(Stage.CIVILIZATION, civ);
        check("civilization points at the Launch Pad (" + line + ")",
                line.equals("Civilization stage complete. You are ready to launch: craft a Launch Pad from your Star Core."));
    }

    // ---- server-scoped state -------------------------------------------------------------------------------

    /** State held in a {@code Scoped} is gone after a server stops and another starts, and a leaving player's entry with it. */
    static void scopedStateEndsWithTheServer() {
        var raids = dev.primordia.core.util.Scoped.<Map<UUID, Integer>>of(HashMap::new);
        var seen = dev.primordia.core.util.Scoped.<Set<UUID>>perPlayer(java.util.HashSet::new);
        Object first = new Object(), second = new Object();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        raids.get(first).put(a, 3);
        seen.get(first).add(a);
        seen.get(first).add(b);
        check("a holder keeps its value for the same server", raids.get(first).get(a) == 3 && !raids.isEmpty());

        dev.primordia.core.util.Scoped.left(a);
        check("a leaving player's entry is dropped from per-player holders", !seen.get(first).contains(a) && seen.get(first).contains(b));
        check("holders that aren't per-player keep entries keyed by that player", raids.get(first).containsKey(a));

        dev.primordia.core.util.Scoped.stopped();
        check("a stop empties every holder", dev.primordia.core.util.Scoped.all().stream().allMatch(dev.primordia.core.util.Scoped::isEmpty));
        check("the next server starts with nothing", raids.get(second).isEmpty() && seen.get(second).isEmpty());

        raids.get(second).put(b, 1);
        check("a different server never sees another's state", raids.get(first).isEmpty());
        dev.primordia.core.util.Scoped.stopped();
    }

    /**
     * Static fields holding a mutable collection, in server code. Each one outlives the world it was filled in, so
     * it belongs in a {@code ServerScoped}. The few allowed are registries filled once at start-up, true constants,
     * or caches keyed only by things that can't differ between worlds; each says why.
     */
    static final Map<String, String> STATIC_ALLOWED = Map.ofEntries(
            Map.entry("ActiveAbilities.EFFECTS", "registry: ability effects registered at start-up"),
            Map.entry("Claims.extraRelations", "registry: relation hooks registered at start-up"),
            Map.entry("Claims.kindRelations", "registry: relation hooks registered at start-up"),
            Map.entry("Claims.kindNames", "registry: names registered at start-up"),
            Map.entry("WorldClock.repeating", "registry: jobs registered at start-up"),
            Map.entry("WorldClock.perPlayer", "registry: jobs registered at start-up"),
            Map.entry("WorldClock.handlers", "registry: handlers registered at start-up"),
            Map.entry("TrophyRackBlockEntity.BONUS", "constant table"),
            Map.entry("SaveFiles.WORLD", "registry: the list of save files"),
            Map.entry("SaveFiles.PLAYER", "registry: the list of save files"),
            Map.entry("SaveFiles.ENTITY", "registry: the list of save files"),
            Map.entry("TribeHuts.TOOLS", "constant table"),
            Map.entry("Building.STATES", "constant table"),
            Map.entry("Building.ORDERS", "constant table"),
            Map.entry("NicheSpecies.CACHE", "cache keyed by world seed, so worlds never share an entry"),
            Map.entry("Journals.NATIVES", "cache keyed by world seed, so worlds never share an entry"),
            Map.entry("TownWallLayer.WORK", "cache keyed by palette and size only"),
            Map.entry("ClientGenomes.GENOMES", "client: genomes this client was sent, cleared on logout"),
            Map.entry("ClientGenomes.RIGS", "client: derived from GENOMES"));

    static void noStaticServerState() {
        java.nio.file.Path src = java.nio.file.Path.of("src/main/java/dev/primordia/neoforge");
        var field = java.util.regex.Pattern.compile(
                "^\\s*(?:(?:private|public|protected)\\s+)?static\\s+(?:final\\s+)?[\\w.<>,\\s\\[\\]?]+?\\s+(\\w+)\\s*=\\s*"
                        + "(?:new\\s+[\\w.]*(?:Map|Set|List|Deque|Queue|LinkedList)\\s*[<(]"
                        + "|[\\w.]*\\b(?:Maps|Sets|Lists|Collections)\\.(?:new\\w+|synchronized\\w+)\\s*\\()",
                java.util.regex.Pattern.MULTILINE);
        var scoped = java.util.regex.Pattern.compile("ServerScoped\\.(?:of|perPlayer)\\([^\\n]*$", java.util.regex.Pattern.MULTILINE);
        List<String> loose = new java.util.ArrayList<>(), unexplained = new java.util.ArrayList<>();
        java.util.Set<String> allowedSeen = new java.util.HashSet<>();
        int held = 0;
        try (var files = java.nio.file.Files.walk(src)) {
            for (java.nio.file.Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String rel = src.relativize(f).toString().replace('\\', '/');
                if (rel.startsWith("client/") || rel.startsWith("test/")) continue; // client state and dev-only test tools
                String s = java.nio.file.Files.readString(f);
                String cls = f.getFileName().toString().replace(".java", "");
                var m = field.matcher(s);
                while (m.find()) {
                    String key = cls + "." + m.group(1);
                    if (STATIC_ALLOWED.containsKey(key)) allowedSeen.add(key);
                    else loose.add(key);
                }
                var h = scoped.matcher(cls.equals("ServerScoped") ? "" : s); // its javadoc shows an example
                while (h.find()) {
                    held++;
                    String rest = h.group();
                    if (!rest.contains("// memory-only") && !rest.contains("// should be saved")) unexplained.add(cls + ": " + rest);
                }
            }
        } catch (java.io.IOException e) {
            check("server sources readable: " + e, false);
            return;
        }
        check("no static mutable collections in server code outside ServerScoped: " + loose, loose.isEmpty());
        check("every ServerScoped field says if it is memory-only or should be saved: " + unexplained, unexplained.isEmpty());
        check("the scan finds the server-scoped holders (" + held + ")", held >= 100);
        var stale = new java.util.TreeSet<>(STATIC_ALLOWED.keySet());
        stale.removeAll(allowedSeen);
        check("every allowed static still exists: " + stale, stale.isEmpty());
    }

    /** A backup zips the world data and player files (nothing else) and only the newest ten zips are kept. */
    static void backupsHoldOurFilesAndKeepTheNewestTen() {
        try {
            java.nio.file.Path world = java.nio.file.Files.createTempDirectory("primordia-backup-test");
            java.nio.file.Files.createDirectories(world.resolve("data"));
            java.nio.file.Files.createDirectories(world.resolve("playerdata"));
            java.nio.file.Files.createDirectories(world.resolve("region"));
            java.nio.file.Files.writeString(world.resolve("data/primordia_towns.dat"), "towns");
            java.nio.file.Files.writeString(world.resolve("data/raids.dat"), "vanilla");
            java.nio.file.Files.writeString(world.resolve("playerdata/abc.dat"), "player");
            java.nio.file.Files.writeString(world.resolve("region/r.0.0.mca"), "chunks");
            java.nio.file.Path first = null;
            for (int i = 0; i < 12; i++) {
                java.nio.file.Path zip = dev.primordia.core.save.Backups.write(world, String.format("primordia-2026-01-%02d", i + 1),
                        dev.primordia.core.save.Backups::isPrimordiaFile, dev.primordia.core.save.Backups.KEEP);
                if (first == null) first = zip;
            }
            java.util.Set<String> entries = new java.util.TreeSet<>();
            try (var z = new java.util.zip.ZipFile(world.resolve("primordia-backups/primordia-2026-01-12.zip").toFile())) {
                z.stream().forEach(e -> entries.add(e.getName()));
                check("a backup keeps the file's bytes", new String(z.getInputStream(z.getEntry("data/primordia_towns.dat")).readAllBytes()).equals("towns"));
            }
            check("a backup holds the world data and player files only: " + entries,
                    entries.equals(java.util.Set.of("data/primordia_towns.dat", "playerdata/abc.dat")));
            long zips;
            try (var s = java.nio.file.Files.list(world.resolve("primordia-backups"))) {
                zips = s.filter(p -> p.toString().endsWith(".zip")).count();
            }
            check("only the newest ten backups are kept (" + zips + ")", zips == 10 && !java.nio.file.Files.exists(first));
            check("an older backup is not swept into a newer one", !entries.stream().anyMatch(e -> e.startsWith("primordia-backups")));
        } catch (java.io.IOException e) {
            check("backups write: " + e, false);
        }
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
