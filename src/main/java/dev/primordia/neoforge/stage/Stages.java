package dev.primordia.neoforge.stage;

import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.stage.StageFlow;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.PlayerForm;
import dev.primordia.neoforge.species.SpeciesRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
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
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                recordSpecies(p);
                catchUp(p);
                checkCreatureGoal(p); // records a completion earned before 0.12.0 (announced once)
            }
        });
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
        return Forms.isEvolved(p) && dev.primordia.core.stage.StageRules.allows(Forms.get(p).stage(), f);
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
            String title = Stage.byId(stage).map(Stage::title).orElse(stage);
            String next = Stage.byId(stage).flatMap(Stage::nextStage).map(s -> s.title().toLowerCase(java.util.Locale.ROOT)).orElse("");
            String tail = r.advanced() ? " Welcome to the " + next + " stage." : next.isEmpty() ? "" : " You are ready to found a " + next + ".";
            p.sendSystemMessage(Component.literal(title + " stage complete." + tail).withStyle(ChatFormatting.GREEN));
            p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1.0f, 1.2f);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new dev.primordia.api.event.PlayerProgressEvent.StageCompleted(p, stage, r.current()));
        }
        return r;
    }

    /** Moves the player on past stages they finished before the next one existed. */
    static void catchUp(ServerPlayer p) {
        apply(p, StageFlow.catchUp(current(p), progress(p).completed()));
    }

    private static void apply(ServerPlayer p, StageFlow.Result r) {
        EvolutionData d = Evolution.get(p);
        if (!r.completed().equals(d.stages().completed())) Evolution.set(p, d.withStages(d.stages().withCompleted(r.completed())));
        PlayerForm form = Forms.get(p);
        if (!r.current().equals(form.stage())) {
            p.setData(Primordia.FORM, form.withStage(r.current()));
            recordSpecies(p);
        }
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
