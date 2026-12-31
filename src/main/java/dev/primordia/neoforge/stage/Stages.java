package dev.primordia.neoforge.stage;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.stage.StageFlow;
import dev.primordia.core.stage.StageRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.PlayerForm;
import dev.primordia.neoforge.species.SpeciesRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * The stage framework, server side: which stage a player is in ({@code PlayerForm.stage}), which they've
 * finished ({@link StageProgress}), the step from one to the next ({@link StageFlow}), and keeping their species
 * in the {@link SpeciesRegistry} up to date.
 */
public final class Stages {
    private Stages() {}

    public static void register() {
        Transitions.register();
        Lineage.register();
        TeamStages.register();
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) loggedIn(p);
        });
    }

    /** The stage work done when a player logs in: record their species, catch up on shipped stages, check the goal. */
    public static void loggedIn(ServerPlayer p) {
        recordSpecies(p);
        dev.primordia.neoforge.data.Journals.plainNames(p);
        catchUp(p);
        checkCreatureGoal(p); // records a completion earned before 0.12.0 (announced once)
    }

    public static String current(ServerPlayer p) {
        return Forms.get(p).stage();
    }

    public static StageProgress progress(ServerPlayer p) {
        return Evolution.get(p).stages();
    }

    /**
     * Whether the player's stage allows a system ({@link dev.primordia.core.stage.StageRules}). Unhatched players are
     * allowed nothing, so this also replaces "is the player hatched" checks.
     */
    public static boolean allows(net.minecraft.world.entity.player.Player p, dev.primordia.core.stage.StageRules.Feature f) {
        return Forms.isEvolved(p) && dev.primordia.core.stage.StageRules.allows(holdings(p), f);
    }

    /**
     * What the player holds ({@link StageRules.Holdings}): furthest stage, body kind, tribe, and whether they finished
     * the creature stage. On the client, where finished stages aren't known, the stage they are in stands for both.
     */
    public static StageRules.Holdings holdings(net.minecraft.world.entity.player.Player p) {
        String stage = Forms.get(p).stage();
        if (!(p instanceof ServerPlayer sp)) return StageRules.Holdings.of(stage);
        var done = progress(sp).completed();
        return new StageRules.Holdings(furthest(sp), StageRules.isSpawnling(stage), leadsTribe(sp),
                done.contains(Stage.CREATURE) || Stage.order(furthest(sp)) > Stage.order(Stage.CREATURE));
    }

    /** Whether the player leads a tribe now. */
    public static boolean leadsTribe(ServerPlayer p) {
        return dev.primordia.neoforge.tribe.Tribes.leadsTribe(p);
    }

    /** Whether the player has finished their stage and may do the act that starts the next ("Ready to found a tribe"). */
    public static boolean readyToEnter(ServerPlayer p) {
        return StageFlow.readyToEnter(current(p), progress(p).completed());
    }

    /**
     * The act that starts an ACT stage (placing a Totem starts Tribe). Moves the player only if they may enter it
     * ({@link StageFlow#enter}); returns whether they did.
     */
    public static boolean enter(ServerPlayer p, String target) {
        StageFlow.Result r = StageFlow.enter(current(p), progress(p).completed(), target);
        if (!r.advanced()) return false;
        apply(p, r);
        Transitions.entered(p, target);
        return true;
    }

    /**
     * Records a stage as finished without moving the player (Voyage, the last stage, is finished by waking five
     * of the Gloam's worlds; there is nowhere to move on to).
     */
    public static void markCompleted(ServerPlayer p, String stage) {
        EvolutionData d = Evolution.get(p);
        if (d.stages().completed().contains(stage)) return;
        java.util.Set<String> done = new java.util.HashSet<>(d.stages().completed());
        done.add(stage);
        Evolution.set(p, d.withStages(d.stages().withCompleted(done)));
    }

    /**
     * The furthest stage a player has reached ({@link StageFlow#furthest}). The Kindler mark says Voyage: the Starseed it
     * comes with can put someone back in the Tide Pool before they have finished that stage.
     */
    public static String furthest(ServerPlayer p) {
        String far = StageFlow.furthest(current(p), progress(p).completed());
        if (far.equals(Stage.VOYAGE)) return far;
        return Lineage.rows(p).stream().anyMatch(r -> r.mark() == dev.primordia.core.lineage.LineageRules.Mark.KINDLER) ? Stage.VOYAGE : far;
    }

    /**
     * Puts a player back in the furthest stage they have reached ({@link #furthest}). A Starseed generation
     * crawls ashore out of the Tide Pool long after it came to Voyage: it goes back there, not to the creature stage.
     */
    public static void restoreFurthest(ServerPlayer p) {
        String far = furthest(p);
        if (far.equals(current(p))) return;
        p.setData(Primordia.FORM, Forms.get(p).withStage(far));
        recordSpecies(p);
        Forms.sync(p);
    }

    /** Whether the player is a Spawnling in the Tide Pool. */
    public static boolean isSpawnling(net.minecraft.world.entity.player.Player p) {
        return Forms.isEvolved(p) && dev.primordia.core.stage.StageRules.isSpawnling(Forms.get(p).stage());
    }

    /** Whether the player has finished their stage and is waiting for the next one to ship. */
    public static boolean waitingForNext(ServerPlayer p) {
        return StageFlow.waitingForNext(current(p), progress(p).completed());
    }

    /** Checks the creature-stage goal ({@link StageGoals#complete}) and finishes the stage the first time it's met. */
    public static void checkCreatureGoal(ServerPlayer p) {
        EvolutionData d = Evolution.get(p);
        if (Stage.CREATURE.equals(current(p)) && StageGoals.complete(d.level(), d.goals().apexDealt())) completeCurrent(p);
    }

    /** The transition step: the player's current stage goal is met. Safe to call more than once. */
    public static StageFlow.Result completeCurrent(ServerPlayer p) {
        String stage = current(p);
        StageFlow.Result r = StageFlow.complete(stage, progress(p).completed());
        apply(p, r);
        if (r.finished()) {
            dev.primordia.neoforge.util.Notify.event(p, "creature", TeamStages.completionLine(p, stage).orElseGet(() -> Component.literal(StageFlow.completionLine(stage, r))).withStyle(ChatFormatting.GREEN));
            p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.STAGE_ADVANCE.get(), SoundSource.PLAYERS, 1.0f, 1.2f);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new dev.primordia.api.event.PlayerProgressEvent.StageCompleted(p, stage, r.current()));
        }
        return r;
    }

    /** Moves the player on past stages they finished before the next one existed. */
    static void catchUp(ServerPlayer p) {
        // A new generation is back in the Tide Pool it finished long ago; it leaves by crawling ashore, not on login.
        // Catching up here would make it a creature in a hatchling's body.
        if (dev.primordia.neoforge.tidepool.TidePool.data(p).newGeneration()) return;
        apply(p, StageFlow.catchUp(current(p), progress(p).completed()));
    }

    private static void apply(ServerPlayer p, StageFlow.Result r) {
        EvolutionData d = Evolution.get(p);
        if (!r.completed().equals(d.stages().completed())) Evolution.set(p, d.withStages(d.stages().withCompleted(r.completed())));
        PlayerForm form = Forms.get(p);
        if (!r.current().equals(form.stage())) {
            p.setData(Primordia.FORM, form.withStage(r.current()));
            // Whoever founds something is told a lot at once: no creature takes them for a friend to be won until they ask for it.
            if (dev.primordia.neoforge.social.Social.inStance(p)) dev.primordia.neoforge.social.Social.setStance(p, false);
            recordSpecies(p);
            Forms.sync(p); // the player's own game goes by the stage it was told
        }
        dev.primordia.neoforge.weapon.Weapons.refresh(p);
    }

    /** Puts the player's species (body, stage, owner) into the world registry. Called whenever their body changes. */
    public static void recordSpecies(ServerPlayer p) {
        PlayerForm f = Forms.get(p);
        if (f.genome().isEmpty() || f.speciesId().isEmpty()) return;
        var body = f.genome().get();
        SpeciesRegistry.get(p.server).player(p.getUUID(), f.speciesId().get(), f.founderGenome().orElse(body), body,
                f.founderGenome().orElse(body).name(), f.stage());
    }
}
