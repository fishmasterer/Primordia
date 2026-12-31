package dev.primordia.neoforge.progress;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.journal.SpeciesRecord;
import dev.primordia.core.progress.StudyLadder;
import dev.primordia.core.progress.StudyLadder.Rung;
import dev.primordia.neoforge.data.Journals;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;

/**
 * The study ladder on the server (0.18): marks a species' rung in the journal the first time it is reached and pays
 * its DNA. Rules live in {@link StudyLadder}. Only a creature-stage player studies; a rung reached later in the
 * Tribe stage is neither marked nor paid.
 */
public final class StudyLadders {
    private StudyLadders() {}

    /** First meeting with a species: journals it and pays the Meet rung. */
    public static void met(ServerPlayer p, String species, String name) {
        if (dev.primordia.neoforge.arena.TestFights.in(p)) return; // a test counts for nothing
        Journals.met(p, species, name);
        reach(p, species, name, Rung.MEET);
    }

    /** Marks a rung reached for this species, paying it (and the whole-ladder bonus) the first time. */
    public static void reach(ServerPlayer p, String species, String name, Rung rung) {
        if (species == null || species.isEmpty() || dev.primordia.neoforge.arena.TestFights.in(p) || !LoopGoals.inCreatureStage(p)) return;
        if (!dev.primordia.neoforge.form.Forms.isEvolved(p)) return;
        SpeciesRecord r = Journals.get(p).species().get(species);
        if (r == null) {
            Journals.met(p, species, name);
            r = Journals.get(p).species().get(species);
            if (r == null) return;
            if (rung != Rung.MEET) reach(p, species, name, Rung.MEET);
            r = Journals.get(p).species().get(species);
        }
        if (r.studied(rung)) return;
        int pay = StudyLadder.pay(r.study(), rung);
        Journals.update(p, j -> j.study(species, rung));
        int count = StudyLadder.count(r.study() | rung.bit());
        String shown = r.name().isEmpty() ? name : r.name();
        // "new species: X" keeps the Meet rung under New species on the journal's DNA page.
        String reason = rung == Rung.MEET ? "new species: " + shown : "studied the " + shown;
        if (pay > 0) Progression.giveDna(p, pay, reason);
        if (rung != Rung.MEET) {
            Notify.event(p, "creature", "progress.study_ladders.study", rung.verb, shown, count, StudyLadder.RUNGS);
        }
        if (count == StudyLadder.RUNGS) {
            dev.primordia.neoforge.util.Notify.event(p, "creature", Notify.text("progress.study_ladders.know_inside_out", shown).withStyle(ChatFormatting.GOLD)
                    .append(Notify.text("progress.study_ladders.study_ladder_complete").withStyle(ChatFormatting.GRAY)));
            p.playNotifySound(PrimordiaSounds.GOAL_COMPLETE.get(), SoundSource.PLAYERS, 0.6f, 1.3f);
        }
    }
}
