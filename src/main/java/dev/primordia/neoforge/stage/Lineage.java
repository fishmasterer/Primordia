package dev.primordia.neoforge.stage;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.api.event.PlayerProgressEvent;
import dev.primordia.core.lineage.LineageRules;
import dev.primordia.core.lineage.LineageRules.Mark;
import dev.primordia.core.lineage.YourPast;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.DnaRewards;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tidepool.FoodLog;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.form.Forms;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The player's Lineage (0.17): one mark per finished stage, saved with the body at that moment, and the small
 * effect the last mark has in the stage after it. Rules: {@link LineageRules}. Rows live in
 * {@link StageProgress#lineage()}.
 */
public final class Lineage {
    private Lineage() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(Lineage::onStageCompleted);
    }

    // ---- recording -------------------------------------------------------------------------------------------

    /** Crawling ashore: the Tide Pool mark from what the Spawnling ate. Called before the food log is cleared. */
    public static void tidePoolDone(ServerPlayer p, FoodLog food) {
        record(p, Stage.TIDE_POOL, LineageRules.tidePool(food), LineageRules.tidePoolDetail(food));
    }

    /** Rekindling the Kiln: Voyage's mark, kept the first time. */
    public static void voyageDone(ServerPlayer p, boolean calmedKeeper) {
        record(p, Stage.VOYAGE, Mark.KINDLER, calmedKeeper ? "Rekindled the Kiln, calmed the Keeper" : "Rekindled the Kiln, defeated the Keeper");
    }

    static void onStageCompleted(PlayerProgressEvent.StageCompleted e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        EvolutionData d = Evolution.get(p);
        switch (e.getStage()) {
            case Stage.CREATURE -> {
                if (rows(p).stream().noneMatch(r -> r.stage().equals(Stage.TIDE_POOL)))
                    record(p, Stage.TIDE_POOL, Mark.LANDBORN, "Hatched on land", Optional.empty());
                StageGoals.Style s = d.goals().parsedStyle() != StageGoals.Style.NONE ? d.goals().parsedStyle()
                        : StageGoals.style(d.socialActs(), d.predatorActs());
                String detail = LineageRules.creatureDetail(d.socialActs(), d.predatorActs());
                record(p, Stage.CREATURE, LineageRules.creature(s), d.goals().apexCalmed() ? detail + ", calmed the apex" : detail);
            }
            case Stage.TRIBE -> dev.primordia.neoforge.tribe.TribeCards.of(p.server, p.getUUID()).active()
                    .flatMap(c -> LineageRules.tribe(c.name()))
                    .ifPresent(m -> record(p, Stage.TRIBE, m, "Won every rival tribe, " + m.displayName.toLowerCase(java.util.Locale.ROOT)));
            case Stage.CIVILIZATION -> {
                var cities = dev.primordia.neoforge.voyage.Deeds.cities(p);
                var path = dev.primordia.core.voyage.Philosophy.civilization(cities);
                record(p, Stage.CIVILIZATION, LineageRules.civilization(path), LineageRules.civilizationDetail(cities.size(), path));
            }
            default -> { }
        }
    }

    /**
     * The Civilization mark for somebody who was in Space before that stage left one: from the paths that were settled then, and said
     * nothing about, since it brings nothing new.
     */
    public static void missed(ServerPlayer p, List<dev.primordia.core.lineage.Path> settled) {
        int at = dev.primordia.core.voyage.Philosophy.STAGES.indexOf(Stage.CIVILIZATION);
        if (settled.size() <= at) return;
        EvolutionData d = Evolution.get(p);
        StageProgress after = d.stages().withLineage(new LineageEntry(Stage.CIVILIZATION, LineageRules.civilization(settled.get(at)).name(), "", -1, 1, Optional.empty()));
        if (after != d.stages()) Evolution.set(p, d.withStages(after));
    }

    /** Ticks between a mark and its recap card: the length of the stage title. */
    static final int RECAP_DELAY = 100;

    static void record(ServerPlayer p, String stage, Mark mark, String detail) {
        record(p, stage, mark, detail, Forms.genome(p));
    }

    static void record(ServerPlayer p, String stage, Mark mark, String detail, Optional<dev.primordia.core.genome.Genome> body) {
        EvolutionData d = Evolution.get(p);
        int generation = Forms.genome(p).map(g -> g.generation()).orElse(1);
        LineageEntry e = new LineageEntry(stage, mark.name(), detail, dev.primordia.neoforge.clock.WorldClock.day(p.server), generation, body);
        StageProgress before = d.stages(), after = before.withLineage(e);
        if (after == before) return;
        Evolution.set(p, d.withStages(after));
        dev.primordia.neoforge.data.Journals.note(p, dev.primordia.core.journal.Chronicle.Kind.STAGE, stage, mark.displayName);
        dev.primordia.neoforge.util.Notify.event(p, "creature", Notify.text("stage.lineage.lineage_mark", mark.displayName).withStyle(ChatFormatting.GOLD)
                .append(Notify.text("stage.lineage.in_next_stage", mark.effect).withStyle(ChatFormatting.GRAY)));
        // The recap card (cohesion step 9), once the stage title has had its five seconds.
        var recap = new dev.primordia.neoforge.network.RecapPayload(mark.name(), detail);
        int breath = Stage.TIDE_POOL.equals(stage) ? dev.primordia.core.tidepool.PoolSenses.BREATH_TICKS : 0; // that title waits a beat
        Transitions.later(p.server, RECAP_DELAY + breath, () -> {
            if (!p.hasDisconnected()) dev.primordia.neoforge.network.Net.send(p, recap);
        });
    }

    // ---- reading ---------------------------------------------------------------------------------------------

    public static List<LineageRules.Row> rows(ServerPlayer p) {
        List<LineageRules.Row> out = new ArrayList<>();
        for (LineageEntry e : Evolution.get(p).stages().lineage()) e.row().ifPresent(out::add);
        return out;
    }

    /** The mark whose effect is live now: the one from the stage before the current one. */
    public static Optional<Mark> active(ServerPlayer p) {
        return LineageRules.active(rows(p), Stages.current(p));
    }

    /** The Tribe mark, once the Tribe stage is finished (for the town style). */
    public static Optional<Mark> tribeMark(ServerPlayer p) {
        return rows(p).stream().filter(r -> r.stage().equals(Stage.TRIBE)).map(LineageRules.Row::mark).findFirst();
    }

    /** The finished stages as the journal shows them, in the order of the stages, each with all that it gave. */
    public static List<dev.primordia.core.journal.JournalPages.LineageRow> journalRows(ServerPlayer p) {
        List<dev.primordia.core.journal.JournalPages.LineageRow> out = new ArrayList<>();
        YourPast.Now now = now(p);
        for (LineageEntry e : Evolution.get(p).stages().lineage())
            e.row().ifPresent(r -> out.add(new dev.primordia.core.journal.JournalPages.LineageRow(r.stage(), stageTitle(r.stage()), r.mark().displayName,
                    r.mark().effect, r.detail(), r.day(), r.generation(), e.body(),
                    YourPast.gifts(r.stage(), r.mark(), dev.primordia.core.skill.SkillParts.fights(e.body(), dev.primordia.neoforge.data.PartDataLoader.INSTANCE), now))));
        out.sort(java.util.Comparator.comparingInt(r -> Stage.order(r.id())));
        return out;
    }

    private static YourPast.Now now(ServerPlayer p) {
        var led = dev.primordia.neoforge.tribe.Tribes.ledBy(p);
        var town = dev.primordia.neoforge.voyage.Voyage.town(p);
        return new YourPast.Now(Stages.current(p), led.map(t -> t.copy().effectiveStyle()).orElseGet(() -> Evolution.get(p).goals().parsedStyle()),
                town.map(dev.primordia.core.civ.Town::style), led.map(t -> t.copy().diet()).orElseGet(() -> Forms.diet(p)),
                Stage.TRIBE.equals(Stages.current(p)) && led.isPresent() && town.isEmpty(), dev.primordia.neoforge.voyage.Deeds.philosophy(p).isPresent());
    }

    /** The mark the current stage is heading for and why, such as "Grazer: 40 plants, 3 meat" ("" if none). */
    public static String currentLean(ServerPlayer p) {
        String stage = Stages.current(p);
        if (Stage.TIDE_POOL.equals(stage) && Stages.isSpawnling(p)) {
            FoodLog food = dev.primordia.neoforge.tidepool.TidePool.data(p).food();
            return LineageRules.tidePool(food).displayName + ": " + LineageRules.tidePoolDetail(food);
        }
        if (Stage.CREATURE.equals(stage) && !Evolution.get(p).stages().finished(Stage.CREATURE)) {
            EvolutionData d = Evolution.get(p);
            return LineageRules.creature(StageGoals.style(d.socialActs(), d.predatorActs())).displayName + ": "
                    + LineageRules.creatureDetail(d.socialActs(), d.predatorActs());
        }
        return "";
    }

    public static String stageTitle(String id) {
        return Stage.byId(id).map(Stage::title).orElse(id);
    }

    static boolean is(ServerPlayer p, Mark m) {
        return active(p).filter(m::equals).isPresent();
    }

    // ---- the effects -----------------------------------------------------------------------------------------

    /** DNA for a new biome: a Forager gets more. */
    public static int biomeDna(ServerPlayer p) {
        return is(p, Mark.FORAGER) ? LineageRules.FORAGER_BIOME_DNA : DnaRewards.NEW_BIOME;
    }

    /** DNA from a fossil: a Landborn gets more. */
    public static int fossilDna(ServerPlayer p, int dna) {
        return is(p, Mark.LANDBORN) ? (int) Math.round(dna * LineageRules.LANDBORN_FOSSIL) : dna;
    }

    /** Share of a lunge's cooldown that applies: a Stalker's is shorter. */
    public static double lungeCooldown(ServerPlayer p) {
        return is(p, Mark.STALKER) ? LineageRules.STALKER_LUNGE_COOLDOWN : 1.0;
    }

    /** Standing a Grazer starts with when meeting a wild species that eats plants (0 for anyone else). */
    public static int firstMeetingStanding(ServerPlayer p, Diet speciesDiet) {
        return speciesDiet.eatsPlants() && !speciesDiet.eatsMeat() && is(p, Mark.GRAZER) ? LineageRules.GRAZER_STANDING : 0;
    }
}
