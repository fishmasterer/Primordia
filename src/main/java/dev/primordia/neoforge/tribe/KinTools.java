package dev.primordia.neoforge.tribe;

import dev.primordia.core.civ.JobBoardRules;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.civ.JobBoards;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.Optional;

/**
 * Giving a member of your tribe a job in the world, beside the Totem's Jobs tab: use a tool on it (Minecraft feel audit,
 * finding 2). The tool says the job, as on a town's job boards ({@link JobBoards#tool}): a hoe for a gatherer, an axe for
 * a builder, a sword for a hunter, and so on, and a shield or a glistering melon for the guard and healer. A tribe without a
 * town has six jobs, so there a fishing rod means a gatherer, a chest a builder and a spyglass a guard. It pins the member to that job just as the tab does; the same tool again unpins it. The
 * tool stays in hand.
 */
public final class KinTools {
    private KinTools() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(KinTools::interact);
    }

    /** The job a tool stands for, if any. */
    public static Optional<String> job(ItemStack s) {
        if (s.is(Items.FISHING_ROD)) return Optional.of(JobCatalogue.FISHER);
        if (s.is(Items.SHIELD)) return Optional.of(Roles.GUARD);
        if (s.is(Items.GLISTERING_MELON_SLICE)) return Optional.of(JobCatalogue.HEALER);
        return JobBoards.tool(s).map(JobBoardRules::role);
    }

    static void interact(PlayerInteractEvent.EntityInteract e) {
        if (e.getHand() != InteractionHand.MAIN_HAND || !(e.getTarget() instanceof CreatureEntity c) || !c.isAlive()) return;
        Optional<String> job = job(e.getItemStack());
        if (job.isEmpty()) return;
        if (e.getLevel().isClientSide) {
            // The server decides; the client only keeps the hand from swinging the tool at the creature for nothing.
            return;
        }
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        Optional<Tribe> tribe = TribeRoles.tribeOf(c);
        if (tribe.isEmpty() || !TribeRoles.mayCommand(p, tribe.get())) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        give(p, tribe.get(), c, job.get());
    }

    /** Pins {@code c} to {@code job}, or unpins it if it is pinned to it already. Returns whether anything changed. */
    public static boolean give(ServerPlayer p, Tribe tribe, CreatureEntity c, String job) {
        if (!TribeRoles.known(tribe, c.getUUID())) {
            Notify.bar(p, Notify.Tone.NOTE, "job.job_wheel.own_choice", c.getName());
            return false;
        }
        job = TribeRoles.folded(p.server, tribe, c, job); // a tribe's gatherers fish, its builders haul, its guards watch
        String pinned = TribeWorkData.get(p.server).of(tribe).pins().getOrDefault(c.getUUID(), "");
        boolean off = pinned.equals(job);
        Component name = Component.translatable("primordia.ui.journal.pack.job." + job);
        if (!TribeRoles.pin(p, tribe.id(), c.getUUID(), off ? "" : job)) {
            Notify.bar(p, Notify.Tone.NOTE, "tribe.kin_tools.locked", name);
            return false;
        }
        p.serverLevel().playSound(null, c.blockPosition(), PrimordiaSounds.STAKE.get(), SoundSource.NEUTRAL, 0.7f, off ? 0.8f : 1.2f);
        Notify.bar(p, Notify.Tone.NEWS, off ? "tribe.kin_tools.unpinned" : "tribe.kin_tools.pinned", c.getDisplayName(), name);
        return true;
    }
}
