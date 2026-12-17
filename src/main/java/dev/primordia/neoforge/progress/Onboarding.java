package dev.primordia.neoforge.progress;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.progress.CreatureGoals;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.form.Forms;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.List;

/**
 * The first minutes (0.17.2): before you hatch there was no message, no journal and no HUD, and the Nest needed an
 * egg and a hay block. Now the journal and the Nest recipe come on joining, and the goal line says "Craft a Nest"
 * until you have one, then "Place your Nest" until you hatch. Cobblemon asks you to pick a starter straight away;
 * this is the same idea.
 */
public final class Onboarding {
    private Onboarding() {}

    static final ResourceLocation NEST_RECIPE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "nest");

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) welcome(p);
        });
    }

    /** On joining as an unhatched player: the journal (once), the Nest recipe and, the first time, a short hello. */
    public static void welcome(ServerPlayer p) {
        if (Forms.isEvolved(p)) return;
        p.server.getRecipeManager().byKey(NEST_RECIPE).ifPresent(r -> p.awardRecipes(List.of(r)));
        if (!Journals.giveBookOnce(p)) return;
        p.sendSystemMessage(Component.literal("You are not yet a creature. ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal("Craft a Nest from 2 sticks and 2 seeds (break grass for seeds), place it by water and right-click it to hatch. "
                        + "The journal in your bag explains the rest.").withStyle(ChatFormatting.GRAY)));
        p.playNotifySound(PrimordiaSounds.INSTINCT_CHIME.get(), SoundSource.PLAYERS, 1.0f, 1.0f);
    }

    /** The goal line before hatching. */
    public static List<CreatureGoals.Goal> goals(ServerPlayer p) {
        boolean hasNest = FoundingSteps.count(p, s -> s.is(Primordia.NEST_ITEM.get())) > 0;
        return List.of(hasNest ? new CreatureGoals.Goal("Place your Nest by water and right-click it to hatch", 0, 0)
                : new CreatureGoals.Goal("Craft a Nest: 2 sticks and 2 seeds", 0, 0));
    }
}
