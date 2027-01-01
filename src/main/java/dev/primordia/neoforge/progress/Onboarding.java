package dev.primordia.neoforge.progress;


import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.progress.CreatureGoals;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.form.Forms;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.List;

/**
 * The first minutes: the journal and the Nest recipe come on joining, and the goal lines lead to a Nest. The lines themselves, and what
 * hangs in the sky meanwhile, are in {@link dev.primordia.neoforge.moment.Watching}.
 */
public final class Onboarding {
    private Onboarding() {}

    static final ResourceLocation NEST_RECIPE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "nest");

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) welcome(p);
        });
    }

    /** On joining as an unhatched player: the Nest recipe and, once, the journal. */
    public static void welcome(ServerPlayer p) {
        if (Forms.isEvolved(p)) return;
        p.server.getRecipeManager().byKey(NEST_RECIPE).ifPresent(r -> p.awardRecipes(List.of(r)));
        if (!Journals.giveBookOnce(p)) return;
        p.playNotifySound(PrimordiaSounds.INSTINCT_CHIME.get(), SoundSource.PLAYERS, 1.0f, 1.0f);
    }

    /** The goal lines before hatching, the next thing to do first. */
    public static List<CreatureGoals.Goal> goals(ServerPlayer p) {
        return dev.primordia.neoforge.moment.Watching.steps(p);
    }
}
