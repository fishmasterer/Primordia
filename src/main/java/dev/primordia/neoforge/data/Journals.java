package dev.primordia.neoforge.data;

import dev.primordia.core.journal.Journal;
import dev.primordia.core.journal.JournalPages;
import dev.primordia.core.journal.PartFind;
import dev.primordia.neoforge.Primordia;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.function.UnaryOperator;

/**
 * Server side of the creature journal: reads and records what a player has met, befriended, hunted and found,
 * and where their DNA came from. Reputation, level and unlocks are read from {@link Evolution}.
 */
public final class Journals {
    private Journals() {}

    public static Journal get(ServerPlayer player) {
        return player.getData(Primordia.JOURNAL);
    }

    public static void update(ServerPlayer player, UnaryOperator<Journal> change) {
        Journal before = get(player);
        Journal after = change.apply(before);
        if (after != before) player.setData(Primordia.JOURNAL, after);
    }

    /**
     * On joining: species a journal from 0.40.1 or before has under their alpha's name get their own back, where the
     * species is known here. One that isn't (a far planet's) gets it when the player next sees one ({@link #spotTick}).
     */
    public static void plainNames(ServerPlayer p) {
        if (get(p).species().values().stream().noneMatch(r -> java.util.Arrays.stream(dev.primordia.core.progress.StageGoals.Rank.values())
                .anyMatch(k -> !k.title.isEmpty() && r.name().startsWith(k.title + " ")))) return;
        var bodies = metBodies(p);
        update(p, j -> {
            for (var e : bodies.entrySet()) j = j.plainName(e.getKey(), e.getValue().name());
            return j;
        });
    }

    private static long day(ServerPlayer p) {
        return dev.primordia.neoforge.clock.WorldClock.day(p.server);
    }

    public static void met(ServerPlayer p, String species, String name) {
        boolean fresh = !get(p).species().containsKey(species);
        update(p, j -> j.meet(species, name, day(p)));
        // Meeting someone new after "meet new species" is the thing that prompt asks for.
        if (fresh) dev.primordia.neoforge.progress.Prompts.doneIfShown(p, dev.primordia.core.journal.InstinctPrompts.Prompt.FRESH_SPECIES);
    }

    public static void befriended(ServerPlayer p, String species, String name) {
        update(p, j -> j.befriend(species, name, day(p)));
        dev.primordia.neoforge.stage.Transitions.award(p, "discover/befriend");
    }

    public static void hunted(ServerPlayer p, String species, String name) {
        update(p, j -> j.hunt(species, name, day(p)));
    }

    public static void foundPart(ServerPlayer p, String partId, PartFind how) {
        update(p, j -> j.foundPart(partId, how, day(p)));
    }

    /** Writes a line in the player's chronicle, dated today. */
    public static void note(ServerPlayer p, dev.primordia.core.journal.Chronicle.Kind kind, String subject, String detail) {
        update(p, j -> j.note(kind, subject, detail, day(p)));
    }

    /** The damage causes the Chronicle can name; any other death is "something". */
    static final java.util.Set<String> CAUSES = java.util.Set.of("fall", "drown", "lava", "inFire", "onFire", "starve", "freeze", "lightningBolt", "cactus");

    /**
     * The player died: a Chronicle line and a count. {@code cause} is the killer's name when {@code byCreature},
     * else a damage type id, kept only when the page has words for it.
     */
    public static void fell(ServerPlayer p, String cause, boolean byCreature) {
        String subject = byCreature ? cause : CAUSES.contains(cause) ? "cause:" + cause : "cause:other";
        update(p, j -> j.note(dev.primordia.core.journal.Chronicle.Kind.FELL, subject, "", day(p))
                .withExtras(j.extras().markUnread(dev.primordia.core.journal.JournalExtras.CHRONICLE).count(dev.primordia.core.journal.JournalExtras.DEATHS, 1)));
    }

    /** One of the player's companions died: a Chronicle line and a count. */
    public static void lost(ServerPlayer p, String name, String species) {
        update(p, j -> j.note(dev.primordia.core.journal.Chronicle.Kind.LOST, name, species.equals(name) ? "" : species, day(p))
                .withExtras(j.extras().markUnread(dev.primordia.core.journal.JournalExtras.CHRONICLE).count(dev.primordia.core.journal.JournalExtras.COMPANIONS_LOST, 1)));
    }

    /** One more of something the journal keeps a running count of ({@link dev.primordia.core.journal.JournalExtras}). */
    public static void tally(ServerPlayer p, String what) {
        count(p, what, 1);
    }

    /** So many more of it. */
    public static void count(ServerPlayer p, String what, int by) {
        update(p, j -> j.withExtras(j.extras().count(what, by)));
    }

    public static void earned(ServerPlayer p, String reason, int amount) {
        update(p, j -> j.earned(reason, amount));
    }

    // ---- pages, for the journal screen ---------------------------------------------------------------------

    public static List<JournalPages.SpeciesRow> species(ServerPlayer p) {
        return JournalPages.species(get(p), dev.primordia.neoforge.faction.Relations.speciesStandings(p));
    }

    public static List<JournalPages.PartRow> parts(ServerPlayer p) {
        return JournalPages.parts(get(p), PartDataLoader.INSTANCE.all().values(), Evolution.get(p).unlockedParts());
    }

    public static List<JournalPages.DnaRow> dna(ServerPlayer p) {
        return JournalPages.dna(get(p));
    }

    public static JournalPages.Snapshot snapshot(ServerPlayer p) {
        EvolutionData d = Evolution.get(p);
        return JournalPages.snapshot(get(p), d.lifetimeDna(), dev.primordia.neoforge.faction.Relations.speciesStandings(p), PartDataLoader.INSTANCE.all().values(), d.unlockedParts())
                .withLineage(dev.primordia.neoforge.stage.Lineage.journalRows(p), dev.primordia.neoforge.stage.Lineage.currentLean(p))
                .withGoal(goalPlace(p))
                .withRoad(road(p))
                .withNests(dev.primordia.neoforge.nest.NestLedger.rows(p))
                .withCatalogue(catalogue(p))
                .withCompanions(companions(p))
                .withStage(dev.primordia.neoforge.stage.Stages.current(p), youCard(p))
                .withLedger(ledger(p))
                .withLessonsDone(lessonsDone(p))
                .withChronicle(get(p).chronicle().entries())
                .withBodies(get(p).bodies())
                .withExtras(get(p).extras());
    }

    // ---- the You page by stage and the DNA ledger (journal redesign) -----------------------------------------------

    private static JournalPages.Chip chip(String icon, String label, Object value) {
        return new JournalPages.Chip(icon, label, String.valueOf(value));
    }

    /** The You page's card for a Spawnling, a member of a tribe or a town (their team's counts); NONE in the Creature stage. */
    static JournalPages.YouCard youCard(ServerPlayer p) {
        String stage = dev.primordia.neoforge.stage.Stages.current(p);
        if (dev.primordia.core.stage.Stage.TIDE_POOL.equals(stage) && dev.primordia.neoforge.tidepool.TidePool.isSpawnling(p)) {
            var d = dev.primordia.neoforge.tidepool.TidePool.data(p);
            String name = dev.primordia.neoforge.form.Forms.get(p).genome().map(dev.primordia.core.genome.Genome::name).orElse("");
            int parts = dev.primordia.neoforge.form.Forms.get(p).genome().map(g -> g.parts().size()).orElse(0);
            int dampSecs = d.moisture() / 20;
            String lean = d.food().total() == 0 ? "Eat to grow: your meals pick your first mouth"
                    : "Leaning " + switch (d.food().diet()) {
                        case HERBIVORE -> "plant eater";
                        case CARNIVORE -> "meat eater";
                        default -> "omnivore";
                    } + ": " + d.food().plant() + " plants, " + d.food().meat() + " meat";
            return new JournalPages.YouCard(name, "spawnling", List.of(
                    chip("health", "health", Math.round(dev.primordia.neoforge.tidepool.TidePool.health(d.step()))),
                    chip("level", "size", (d.step() + 1) + "/" + (dev.primordia.core.tidepool.TidePoolRules.STEPS + 1)),
                    chip("diet_plant", "plants", d.food().plant()),
                    chip("diet_meat", "meat", d.food().meat()),
                    chip("speed", "damp", dampSecs + "s"),
                    chip("parts", "parts", parts)), lean, false);
        }
        if (dev.primordia.core.stage.Stage.TRIBE.equals(stage)) {
            var tribe = dev.primordia.neoforge.tribe.Tribes.teamTribe(p);
            if (tribe.isEmpty()) return JournalPages.YouCard.NONE;
            var t = tribe.get();
            java.util.Map<String, Integer> roles = new java.util.HashMap<>();
            for (var m : t.members()) roles.merge(m.role(), 1, Integer::sum);
            int perDay = dev.primordia.core.tribe.TribeRules.upkeep(Math.max(1, t.population()));
            int days = t.food() / perDay;
            var raid = dev.primordia.neoforge.tribe.RivalRaids.raidOn(t.id());
            String today = raid.isPresent() ? "Raid: rivals are at your Totem"
                    : days == 0 ? "Food runs out at dusk" : days == 1 ? "Food for one more day" : "Food for " + days + " more days";
            return new JournalPages.YouCard(t.name(), "chief", List.of(
                    chip("heart_social", "kin", t.population() + "/" + t.cap(dev.primordia.neoforge.tribe.Tribes.maxMembers(p.server, t.id()))),
                    chip("food", "food", t.food()),
                    chip("role_gatherer", "gather", roles.getOrDefault(dev.primordia.core.sim.Roles.GATHERER, 0)),
                    chip("role_builder", "build", roles.getOrDefault(dev.primordia.core.sim.Roles.BUILDER, 0)),
                    chip("role_hunter", "hunt", roles.getOrDefault(dev.primordia.core.sim.Roles.HUNTER, 0)),
                    chip("role_guard", "guard", roles.getOrDefault(dev.primordia.core.sim.Roles.GUARD, 0))), today, raid.isPresent());
        }
        if (dev.primordia.core.stage.Stage.CIVILIZATION.equals(stage)) {
            var town = dev.primordia.neoforge.civ.Towns.teamTown(p);
            if (town.isEmpty()) return JournalPages.YouCard.NONE;
            var t = town.get();
            var tribe = dev.primordia.neoforge.tribe.TribeSavedData.get(p.server).get(t.id());
            int citizens = tribe.map(dev.primordia.core.tribe.Tribe::population).orElse(0);
            int guards = tribe.map(tr -> (int) tr.members().stream().filter(m -> dev.primordia.core.sim.Roles.GUARD.equals(m.role())).count()).orElse(0);
            var ledger = dev.primordia.neoforge.civ.TownSavedData.get(p.server).ledger(t.id());
            int districts = dev.primordia.neoforge.civ.TownWards.of(p.server, t.id()).districts(dev.primordia.neoforge.civ.TownSavedData.get(p.server).buildings(t.id()));
            String raid = dev.primordia.neoforge.civ.war.TownRaids.line(p.server, t);
            boolean alarm = !raid.endsWith("none announced");
            var size = dev.primordia.neoforge.civ.Towns.size(p.server, t);
            return new JournalPages.YouCard(t.name(), size.displayName, List.of(
                    chip("heart_social", "citizens", citizens),
                    chip("food", "food", tribe.map(dev.primordia.core.tribe.Tribe::food).orElse(0)),
                    chip("parts", "materials", ledger.amount(dev.primordia.core.sim.Resource.MATERIALS)),
                    chip("dna", "money", dev.primordia.neoforge.money.Money.fund(p.server, t.id())),
                    chip("level", "districts", districts),
                    chip("role_guard", "guards", guards)), alarm ? raid : "", alarm);
        }
        return JournalPages.YouCard.NONE;
    }

    /** DNA to spend and what it buys: found parts you don't wear, and founding a tribe while you are a creature. */
    static JournalPages.Ledger ledger(ServerPlayer p) {
        EvolutionData d = Evolution.get(p);
        java.util.Set<String> worn = new java.util.HashSet<>();
        dev.primordia.neoforge.form.Forms.get(p).genome().ifPresent(g -> g.parts().forEach(pp -> worn.add(pp.partId())));
        String stage = dev.primordia.neoforge.stage.Stages.current(p);
        JournalPages.Buy next = null;
        if (dev.primordia.core.stage.Stage.CREATURE.equals(stage))
            next = new JournalPages.Buy("found_tribe", dev.primordia.core.tribe.TribeRules.FOUNDING_DNA, road(p).ready());
        return JournalPages.ledger(d.dna(), PartDataLoader.INSTANCE.all().values(), d.unlockedParts(), worn, next);
    }

    /**
     * Guide lessons already done: every lesson of a stage you are past, and in your stage the ones your progress
     * shows (hatched, evolved, befriended, levelled and so on). This journal's own page counts as done.
     */
    static java.util.Set<String> lessonsDone(ServerPlayer p) {
        java.util.Set<String> done = new java.util.HashSet<>();
        done.add("journal");
        String stage = dev.primordia.neoforge.stage.Stages.current(p);
        int here = dev.primordia.core.stage.Stage.order(stage);
        for (var c : dev.primordia.core.journal.JournalGuide.CHAPTERS) {
            int o = dev.primordia.core.stage.Stage.order(c.id());
            if (o >= 0 && here > o) done.addAll(c.pages());
        }
        Journal j = get(p);
        EvolutionData d = Evolution.get(p);
        // Field notes met (onboarding step 5) are written, and count as done.
        for (String mark : j.learned()) if (mark.startsWith("page:")) done.add(mark.substring(5));
        if (dev.primordia.neoforge.form.Forms.isEvolved(p)) done.add("nest");
        if (dev.primordia.core.stage.Stage.TIDE_POOL.equals(stage) && dev.primordia.neoforge.tidepool.TidePool.data(p).step() > 0) done.add("tidepool_grow");
        if (dev.primordia.neoforge.form.Forms.get(p).genome().map(g -> g.generation() > 1).orElse(false)) done.add("editor");
        if (j.dnaFrom(dev.primordia.core.journal.DnaSource.EATING) > 0) done.add("diet");
        if (j.totalBefriended() > 0) done.add("social");
        if (j.totalBefriended() > 0 && !companions(p).isEmpty()) done.add("pack");
        if (d.level() >= 2) done.add("growing");
        if (d.goals().apexDealt()) done.add("apex");
        if (dev.primordia.core.stage.Stage.TRIBE.equals(stage)) {
            var tribe = dev.primordia.neoforge.tribe.Tribes.teamTribe(p);
            if (tribe.isPresent()) {
                done.add("tribe");
                if (tribe.get().population() > dev.primordia.core.tribe.TribeRules.FREE_KIN) done.add("kin");
                if (tribe.get().peak() >= dev.primordia.core.tribe.TribeRules.TOWN_MEMBERS
                        && dev.primordia.neoforge.tribe.Rivals.board(p.server, tribe.get().id()).rivalsWon()) done.add("rivals");
            }
        }
        if (dev.primordia.core.stage.Stage.CIVILIZATION.equals(stage) && dev.primordia.neoforge.civ.Towns.teamTown(p).isPresent()) done.add("town");
        if (dev.primordia.core.stage.Stage.VOYAGE.equals(stage)) {
            // Space lessons tick off as the team does what they teach (the same counts as the stage's road).
            var v = dev.primordia.neoforge.voyage.Voyage.guideState(p);
            if (v.ship()) done.add("voyage");
            if (v.landed() > 0) done.add("flight");
            if (v.charted() > 0) done.add("galaxy");
            if (v.surveyed() > 0) done.add("planets");
            if (v.outposts() > 0) done.add("colonies");
            if (v.spiceSold() > 0) done.add("empires");
            if (v.empiresMet() > 0) done.add("hailing");
            if (v.jobsDone() > 0) done.add("empire_jobs");
        }
        return done;
    }

    /** Native designs by world seed, biome and index; each is generated once (they never change for a world). */
    private static final java.util.Map<String, dev.primordia.core.genome.Genome> NATIVES = java.util.Collections.synchronizedMap(
            new java.util.LinkedHashMap<>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, dev.primordia.core.genome.Genome> e) {
                    return size() > 600;
                }
            });

    /** The species catalogue: the native species of every overworld biome you visited, and anything met or seen elsewhere. */
    /** The bodies of the species a player has met, by id, as the Species tab shows them. */
    public static java.util.Map<String, dev.primordia.core.genome.Genome> metBodies(ServerPlayer p) {
        java.util.Map<String, dev.primordia.core.genome.Genome> out = new java.util.HashMap<>();
        for (var e : catalogue(p)) if (e.known() == JournalPages.Known.MET) e.body().ifPresent(b -> out.put(e.id(), b));
        return out;
    }

    static List<JournalPages.CatalogueEntry> catalogue(ServerPlayer p) {
        Journal j = get(p);
        ServerLevel overworld = p.server.overworld();
        var biomes = overworld.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
        List<JournalPages.CatalogueEntry> natives = new java.util.ArrayList<>();
        for (String biomeId : new java.util.TreeSet<>(Evolution.get(p).visitedBiomes())) {
            var loc = net.minecraft.resources.ResourceLocation.tryParse(biomeId);
            if (loc == null) continue;
            var holder = biomes.getHolder(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BIOME, loc));
            if (holder.isEmpty() || !holder.get().is(net.minecraft.tags.BiomeTags.IS_OVERWORLD)) continue;
            String pretty = loc.getPath().replace('_', ' ');
            var niches = dev.primordia.neoforge.wild.spawn.NicheSpecies.resolve(overworld, holder.get()).niches();
            for (int i = 0; i < dev.primordia.neoforge.progress.WildSpawns.SPECIES_PER_BIOME; i++) {
                int index = i;
                var g = NATIVES.computeIfAbsent(overworld.getSeed() + "/" + biomeId + "/" + i,
                        k -> dev.primordia.neoforge.progress.WildSpawns.designFor(overworld, biomeId, holder.get(), index));
                String habit = niches.stream().filter(n -> n.slot() == index).findFirst()
                        .map(n -> JournalPages.habit(n.bucket().id(), n.times().stream().sorted().map(t -> t.id()).toList(), n.herdMin(), n.herdMax(),
                                dev.primordia.core.dwell.Dwelling.of(n.context()).id()))
                        .orElse("");
                natives.add(new JournalPages.CatalogueEntry(g.id().toString(), g.name(), pretty, JournalPages.Known.UNKNOWN,
                        java.util.Optional.of(g), habit));
            }
        }
        // Met or seen species that aren't native to a visited biome: wild player designs, or seen across a border.
        java.util.Map<String, JournalPages.CatalogueEntry> elsewhere = new java.util.HashMap<>();
        var registry = dev.primordia.neoforge.species.SpeciesRegistry.get(p.server);
        java.util.Set<String> known = new java.util.HashSet<>(j.species().keySet());
        known.addAll(j.seen());
        for (String id : known) {
            var sp = registry.find(id);
            var rec = j.species().get(id);
            String name = rec != null ? rec.name() : sp.map(dev.primordia.core.species.Species::name).orElse("");
            elsewhere.put(id, new JournalPages.CatalogueEntry(id, name, "", JournalPages.Known.UNKNOWN,
                    sp.map(dev.primordia.core.species.Species::body)));
        }
        return JournalPages.catalogue(natives, elsewhere, j);
    }

    /** How near a wild creature must come to be "seen" in the catalogue. */
    static final double SEE_RANGE = 20;

    /**
     * Every couple of seconds: species near you that you haven't met become "seen" (a silhouette in the catalogue),
     * and a met species' page notes where and when it was last seen.
     */
    public static void spotTick(ServerPlayer p) {
        if (dev.primordia.neoforge.arena.TestFights.in(p)) return; // a test counts for nothing
        Journal j = get(p);
        java.util.Set<String> spotted = new java.util.HashSet<>();
        java.util.Map<String, net.minecraft.core.BlockPos> sighted = new java.util.HashMap<>();
        java.util.Map<String, String> names = new java.util.HashMap<>();
        for (var c : p.serverLevel().getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class,
                p.getBoundingBox().inflate(SEE_RANGE), c -> c.isAlive() && !c.isTame() && c.genome().isPresent())) {
            String id = dev.primordia.neoforge.social.Social.species(c);
            if (id.isEmpty()) continue;
            if (j.hasMet(id)) {
                sighted.putIfAbsent(id, c.blockPosition());
                names.putIfAbsent(id, c.speciesName());
            } else if (!j.hasSeen(id)) spotted.add(id);
        }
        if (spotted.isEmpty() && sighted.isEmpty()) return;
        long day = day(p);
        String dimension = p.serverLevel().dimension().location().toString();
        // update() only saves when something changed: a herd you stand among is written once a day.
        update(p, jj -> {
            for (String id : spotted) jj = jj.see(id);
            for (var e : names.entrySet()) jj = jj.plainName(e.getKey(), e.getValue());
            for (var e : sighted.entrySet()) jj = jj.sighted(e.getKey(), day, e.getValue().getX(), e.getValue().getZ(), dimension);
            return jj;
        });
    }

    /** Where the Goal Scent would lead now, for the You page's compass (only in the Creature stage, where the scent works). */
    /**
     * The player's own companions, loaded or not, from the ownership roster: live values for those in a loaded chunk,
     * their last saved form for the rest.
     */
    public static List<JournalPages.CompanionRow> companions(ServerPlayer p) {
        var rows = new java.util.ArrayList<JournalPages.CompanionRow>();
        var listed = new java.util.HashSet<java.util.UUID>();
        // Loaded ones near the player first (a fresh tame is only in the roster once it has been unloaded).
        for (var c : p.serverLevel().getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(dev.primordia.neoforge.entity.CreatureEntity.class),
                c -> c.isAlive() && c.isTame() && c.groupOwner().isEmpty() && c.isOwnedBy(p))) {
            if (listed.add(c.getUUID())) rows.add(liveRow(c));
        }
        var roster = dev.primordia.neoforge.ownership.OwnershipData.get(p.server).roster();
        for (var e : roster.byOwner(dev.primordia.core.ownership.Owner.player(p.getUUID()))) {
            if (!listed.add(e.entity())) continue;
            ServerLevel level = null;
            for (ServerLevel l : p.server.getAllLevels())
                if (l.dimension().location().toString().equals(e.dimension())) level = l;
            var live = level == null ? null : level.getEntity(e.entity());
            if (live instanceof dev.primordia.neoforge.entity.CreatureEntity c && c.isAlive()) {
                rows.add(liveRow(c));
                continue;
            }
            var tag = e.data() == null ? new net.minecraft.nbt.CompoundTag() : e.data();
            var saved = dev.primordia.neoforge.entity.CreatureRecord.summary(tag);
            var bond = new dev.primordia.core.companion.Bond();
            bond.load(saved.bondTimes(), saved.want(), saved.favourite());
            java.util.Optional<dev.primordia.core.genome.Genome> body = saved.genome()
                    .flatMap(g -> GenomeCodecs.GENOME.parse(net.minecraft.nbt.NbtOps.INSTANCE, g).result());
            rows.add(new JournalPages.CompanionRow(e.entity().toString(), e.name(), body,
                    dev.primordia.core.companion.Order.parse(saved.order()).id(),
                    dev.primordia.core.work.Job.parse(saved.job()).id(), -1, -1, saved.downedTicks() > 0,
                    bond.value(), bond.wantId(), 0, bond.favourite(), e.dimension(), (int) Math.floor(e.x()), (int) Math.floor(e.y()),
                    (int) Math.floor(e.z()), false));
        }
        rows.sort(JournalPages.CompanionRow.ORDER);
        return rows;
    }

    private static JournalPages.CompanionRow liveRow(dev.primordia.neoforge.entity.CreatureEntity c) {
        long now = c.level().getGameTime();
        var want = c.bond.want();
        return new JournalPages.CompanionRow(c.getUUID().toString(), c.getName().getString(), c.genome(), c.order().id(),
                c.work.job().id(), c.getHealth(), c.getMaxHealth(), c.isDowned(), c.bond.value(), want == null ? "" : want.id(),
                (int) (c.bond.wantTicksLeft(now) / 20), c.bond.favourite(), c.level().dimension().location().toString(),
                c.getBlockX(), c.getBlockY(), c.getBlockZ(), true);
    }

    static JournalPages.GoalPlace goalPlace(ServerPlayer p) {
        String tracking = dev.primordia.neoforge.progress.GoalScent.tracked(p);
        var tracked = dev.primordia.neoforge.progress.GoalScent.trackedTarget(p);
        if (tracked != null) return new JournalPages.GoalPlace(true, tracked.pos().getX(), tracked.pos().getY(), tracked.pos().getZ(),
                tracked.what(), "social", tracking);
        if (!dev.primordia.neoforge.progress.LoopGoals.inCreatureStage(p) || !dev.primordia.neoforge.form.Forms.isEvolved(p))
            return JournalPages.GoalPlace.NONE.withTracking(tracking);
        for (dev.primordia.core.progress.CreatureGoals.Goal g : dev.primordia.neoforge.progress.LoopGoals.goals(p)) {
            var t = dev.primordia.neoforge.progress.GoalScent.targetFor(p, g);
            if (t != null) return new JournalPages.GoalPlace(true, t.pos().getX(), t.pos().getY(), t.pos().getZ(), t.what(),
                    JournalPages.GoalPlace.lessonFor(g.where().name()), tracking);
        }
        return JournalPages.GoalPlace.NONE.withTracking(tracking);
    }

    /** The road out of the player's current stage: Tide Pool, Creature, Tribe or Civilization. */
    static JournalPages.StageRoad road(ServerPlayer p) {
        String stage = dev.primordia.neoforge.stage.Stages.current(p);
        if (dev.primordia.core.stage.Stage.TIDE_POOL.equals(stage) && dev.primordia.neoforge.tidepool.TidePool.isSpawnling(p))
            return JournalPages.StageRoad.tidePool(dev.primordia.neoforge.tidepool.TidePool.data(p).step(), dev.primordia.core.tidepool.TidePoolRules.STEPS);
        if (dev.primordia.core.stage.Stage.CREATURE.equals(stage)) {
            EvolutionData d = Evolution.get(p);
            return JournalPages.StageRoad.creature(d.level(), dev.primordia.core.progress.DnaRewards.MAX_LEVEL, d.goals().apexDealt());
        }
        if (dev.primordia.core.stage.Stage.TRIBE.equals(stage)) {
            var tribe = dev.primordia.neoforge.tribe.Tribes.teamTribe(p);
            if (tribe.isEmpty()) return JournalPages.StageRoad.NONE;
            var board = dev.primordia.neoforge.tribe.Rivals.board(p.server, tribe.get().id());
            List<JournalPages.Rival> rivals = new java.util.ArrayList<>();
            for (var r : board.rivals())
                rivals.add(new JournalPages.Rival(r.name(), r.won() ? "won" : r.mood().name().toLowerCase(java.util.Locale.ROOT),
                        r.route().map(x -> x.name().toLowerCase(java.util.Locale.ROOT)).orElse(""), r.progress(), r.target()));
            return JournalPages.StageRoad.tribe(tribe.get().name(), tribe.get().population(), board.won(), board.needed(),
                    tribe.get().peak(), dev.primordia.core.tribe.TribeRules.TOWN_MEMBERS, rivals);
        }
        if (dev.primordia.core.stage.Stage.CIVILIZATION.equals(stage)) {
            var town = dev.primordia.neoforge.civ.Towns.teamTown(p);
            if (town.isEmpty()) return JournalPages.StageRoad.NONE;
            var t = town.get();
            var cities = dev.primordia.neoforge.civ.rival.RivalCityData.get(p.server);
            List<JournalPages.Rival> rows = new java.util.ArrayList<>();
            int won = 0;
            for (java.util.UUID id : cities.stageAtlas(t.id())) {
                var c = cities.get(id);
                if (c.isEmpty()) continue;
                var st = cities.existing(id, t.id());
                String state = st.flatMap(dev.primordia.core.civ.rival.CityStanding::held)
                        .map(h -> h.kind().name().toLowerCase(java.util.Locale.ROOT))
                        .orElse(st.map(x -> x.met() ? "met" : "unknown").orElse("unknown"));
                var row = new JournalPages.Rival(c.get().name(), state, "", st.map(dev.primordia.core.civ.rival.CityStanding::footing).orElse(0), 100);
                if (row.won()) won++;
                rows.add(row);
            }
            int citizens = dev.primordia.neoforge.tribe.TribeSavedData.get(p.server).get(t.id()).map(dev.primordia.core.tribe.Tribe::population).orElse(0);
            return JournalPages.StageRoad.civilization(t.name(), citizens, dev.primordia.neoforge.civ.Towns.size(p.server, t).ordinal(),
                    won, rows.size(), rows);
        }
        return JournalPages.StageRoad.NONE;
    }

    /**
     * The Tribe or Town tab (cohesion design, proposal D): what the Totem or Town Hall shows, read-only. The town page
     * wins once the player has one (their team's counts); a tribe without a town sees the tribe page.
     */
    public static dev.primordia.core.journal.HomePage home(ServerPlayer p) {
        var town = dev.primordia.neoforge.civ.Towns.teamTown(p);
        if (town.isPresent()) {
            var t = town.get();
            var tribe = dev.primordia.neoforge.tribe.TribeSavedData.get(p.server).get(t.id());
            var towns = dev.primordia.neoforge.civ.TownSavedData.get(p.server);
            var ledger = towns.ledger(t.id());
            var cities = dev.primordia.neoforge.civ.rival.RivalCityData.get(p.server);
            List<dev.primordia.core.journal.HomePage.Rival> rivals = new java.util.ArrayList<>();
            int won = 0, total = 0;
            for (java.util.UUID id : cities.stageAtlas(t.id())) {
                var c = cities.get(id);
                if (c.isEmpty()) continue;
                total++;
                var st = cities.existing(id, t.id());
                if (st.isEmpty() || !st.get().met()) continue;
                String state = st.get().held().map(h -> h.kind().name().toLowerCase(java.util.Locale.ROOT)).orElse("met");
                if (!state.equals("met")) won++;
                int meter = dev.primordia.neoforge.civ.rival.Opinions.of(p.server, id, t.id());
                int relation = dev.primordia.core.civ.rival.RivalCityRules.relation(meter, dev.primordia.neoforge.civ.rival.RivalCities.standing(p.server, c.get(), t));
                rivals.add(new dev.primordia.core.journal.HomePage.Rival(c.get().name(), relation, state,
                        c.get().size().displayName + ", " + dev.primordia.core.civ.rival.AtlasView.footing(st.get())));
            }
            int guards = tribe.map(tr -> (int) tr.members().stream().filter(m -> dev.primordia.core.sim.Roles.GUARD.equals(m.role())).count()).orElse(0);
            return new dev.primordia.core.journal.HomePage("town", t.name(), dev.primordia.neoforge.civ.Towns.size(p.server, t).displayName, List.of(
                    new dev.primordia.core.journal.HomePage.Fact("level", String.valueOf(t.level())),
                    new dev.primordia.core.journal.HomePage.Fact("name", dev.primordia.neoforge.civ.rival.TownNames.known(p.server, t.id())),
                    new dev.primordia.core.journal.HomePage.Fact("citizens", String.valueOf(tribe.map(dev.primordia.core.tribe.Tribe::population).orElse(0))),
                    new dev.primordia.core.journal.HomePage.Fact("guards", String.valueOf(guards)),
                    new dev.primordia.core.journal.HomePage.Fact("food", String.valueOf(tribe.map(dev.primordia.core.tribe.Tribe::food).orElse(0))),
                    new dev.primordia.core.journal.HomePage.Fact("materials", String.valueOf(ledger.amount(dev.primordia.core.sim.Resource.MATERIALS))),
                    new dev.primordia.core.journal.HomePage.Fact("money", dev.primordia.neoforge.money.Money.number(dev.primordia.neoforge.money.Money.fund(p.server, t.id()))),
                    new dev.primordia.core.journal.HomePage.Fact("districts", String.valueOf(dev.primordia.neoforge.civ.TownWards.of(p.server, t.id()).districts(towns.buildings(t.id())))),
                    new dev.primordia.core.journal.HomePage.Fact("style", t.style().displayName),
                    new dev.primordia.core.journal.HomePage.Fact("cities", won + " / " + total),
                    new dev.primordia.core.journal.HomePage.Fact("raids", dev.primordia.neoforge.civ.war.TownRaids.line(p.server, t))), rivals);
        }
        var tribe = dev.primordia.neoforge.tribe.Tribes.teamTribe(p);
        if (tribe.isEmpty()) return dev.primordia.core.journal.HomePage.NONE;
        var t = tribe.get();
        var board = dev.primordia.neoforge.tribe.Rivals.board(p.server, t.id());
        List<dev.primordia.core.journal.HomePage.Rival> rivals = new java.util.ArrayList<>();
        for (var r : board.rivals())
            rivals.add(new dev.primordia.core.journal.HomePage.Rival(r.name(), r.meter(), r.won() ? "won" : "met",
                    r.route().map(x -> x.name().toLowerCase(java.util.Locale.ROOT) + " " + r.progress() + "/" + r.target()).orElse("")
                            + (r.members() > 0 ? (r.route().isPresent() ? ", " : "") + r.members() + " members" : "")));
        java.util.Map<String, Integer> roles = new java.util.HashMap<>();
        for (var m : t.members()) roles.merge(m.role(), 1, Integer::sum);
        int perDay = dev.primordia.core.tribe.TribeRules.upkeep(Math.max(1, t.population()));
        return new dev.primordia.core.journal.HomePage("tribe", t.name(), "chief", List.of(
                new dev.primordia.core.journal.HomePage.Fact("kin", t.population() + " / " + t.cap(dev.primordia.neoforge.tribe.Tribes.maxMembers(p.server, t.id()))),
                new dev.primordia.core.journal.HomePage.Fact("food", t.food() + " / " + t.foodCap()),
                new dev.primordia.core.journal.HomePage.Fact("days", String.valueOf(t.food() / perDay)),
                new dev.primordia.core.journal.HomePage.Fact("huts", String.valueOf(t.finishedHuts())),
                new dev.primordia.core.journal.HomePage.Fact("gatherers", String.valueOf(roles.getOrDefault(dev.primordia.core.sim.Roles.GATHERER, 0))),
                new dev.primordia.core.journal.HomePage.Fact("builders", String.valueOf(roles.getOrDefault(dev.primordia.core.sim.Roles.BUILDER, 0))),
                new dev.primordia.core.journal.HomePage.Fact("hunters", String.valueOf(roles.getOrDefault(dev.primordia.core.sim.Roles.HUNTER, 0))),
                new dev.primordia.core.journal.HomePage.Fact("guards", String.valueOf(roles.getOrDefault(dev.primordia.core.sim.Roles.GUARD, 0))),
                new dev.primordia.core.journal.HomePage.Fact("rivals", board.won() + " / " + board.needed()),
                new dev.primordia.core.journal.HomePage.Fact("peak", t.peak() + " / " + dev.primordia.core.tribe.TribeRules.TOWN_MEMBERS)), rivals);
    }

    /** Sends the journal's pages to the player and asks their client to open it. */
    public static void open(ServerPlayer p) {
        dev.primordia.neoforge.network.Net.send(p, new dev.primordia.neoforge.network.SyncHomePayload(home(p)));
        dev.primordia.neoforge.network.Net.send(p, new dev.primordia.neoforge.network.SyncRulersPayload(dev.primordia.neoforge.civ.rival.Rulers.page(p)));
        dev.primordia.neoforge.network.Net.send(p, new dev.primordia.neoforge.voyage.VoyagePayloads.PlanetPages(
                dev.primordia.neoforge.voyage.PlanetLife.writeWithRelics(p)));
        dev.primordia.neoforge.voyage.Deeds.send(p);
        dev.primordia.neoforge.progress.Crowns.send(p);
        var pages = snapshot(p);
        dev.primordia.neoforge.network.Net.send(p, new dev.primordia.neoforge.network.SyncStatsPayload(dev.primordia.neoforge.progress.PlayerStats.page(p, pages)));
        dev.primordia.neoforge.network.Net.send(p, new dev.primordia.neoforge.network.SyncJournalPayload(pages));
    }

    /** Gives the journal book once: on first joining, or on hatching for saves from before 0.17.2. Returns true if it was given now. */
    public static boolean giveBookOnce(ServerPlayer p) {
        if (get(p).bookGiven()) return false;
        update(p, Journal::giveBook);
        net.minecraft.world.item.ItemStack book = new net.minecraft.world.item.ItemStack(Primordia.JOURNAL_ITEM.get());
        if (!p.getInventory().add(book)) p.drop(book, false);
        return true;
    }

    public static JournalPages.StageProgress progress(ServerPlayer p) {
        EvolutionData d = Evolution.get(p);
        return JournalPages.progress(get(p), d.lifetimeDna(), dev.primordia.neoforge.faction.Relations.speciesStandings(p), PartDataLoader.INSTANCE.all().values(), d.unlockedParts());
    }
}
