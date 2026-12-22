package dev.primordia.neoforge.progress;

import dev.primordia.core.progress.DnaRewards;
import dev.primordia.neoforge.Primordia;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Part finds go straight into the editor's part list (Sky, 22 Dec 2026: "the physical items at this point are just
 * a hassle"). A creature that finds a part unlocks it at once, or refines it, or is paid DNA if there is nothing
 * left to learn, with the usual toast. Only a player who hasn't hatched still gets a Genetic Sample item, to keep
 * for later. Samples left over from older versions turn into finds on their own: in the inventory, in any
 * container a creature opens (chests, Nest stores, the ender chest), and when picked up from the ground.
 */
public final class Samples {
    private Samples() {}

    /** How often the inventory is checked for old samples, in ticks. */
    private static final int SWEEP_TICKS = 40;

    public static void register() {
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.PlayerTickEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p && p.tickCount % SWEEP_TICKS == 0) sweepInventory(p);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Open e) -> {
            if (e.getEntity() instanceof ServerPlayer p) sweepMenu(p, e.getContainer());
        });
    }

    /**
     * {@code player} finds {@code partId}: unlocked (or refined, or DNA) at once. A player who hasn't hatched gets
     * the sample as an item instead: dropped at {@code dropAt} when given, otherwise put in their inventory.
     */
    public static void give(ServerPlayer player, String partId, Entity dropAt) {
        if (dev.primordia.neoforge.form.Forms.isEvolved(player)) {
            take(player, partId, 1);
            return;
        }
        ItemStack stack = GeneticSampleItem.of(partId);
        if (dropAt != null) dropAt.spawnAtLocation(stack);
        else if (!player.getInventory().add(stack)) player.drop(stack, false);
    }

    /** Takes in {@code count} samples of a part: each unlocks or refines it, or pays DNA once there's nothing left to learn. */
    static void take(ServerPlayer player, String partId, int count) {
        for (int i = 0; i < count; i++)
            if (!Progression.unlockPart(player, partId, dev.primordia.core.journal.PartFind.SAMPLE))
                Progression.giveDna(player, DnaRewards.DUPLICATE_SAMPLE, "duplicate sample");
    }

    /** Old samples in a creature's inventory become finds. */
    static void sweepInventory(ServerPlayer p) {
        if (!dev.primordia.neoforge.form.Forms.isEvolved(p)) return;
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            String part = partOf(s);
            if (part == null) continue;
            int n = s.getCount();
            inv.setItem(i, ItemStack.EMPTY);
            take(p, part, n);
        }
    }

    /** Old samples in a container a creature opens become that creature's finds. */
    static void sweepMenu(ServerPlayer p, net.minecraft.world.inventory.AbstractContainerMenu menu) {
        if (!dev.primordia.neoforge.form.Forms.isEvolved(p)) return;
        boolean any = false;
        for (var slot : menu.slots) {
            ItemStack s = slot.getItem();
            String part = partOf(s);
            if (part == null || !slot.mayPickup(p)) continue;
            int n = s.getCount();
            slot.set(ItemStack.EMPTY);
            take(p, part, n);
            any = true;
        }
        if (any) menu.broadcastChanges();
    }

    private static String partOf(ItemStack s) {
        return s.is(Primordia.GENETIC_SAMPLE.get()) ? s.get(Primordia.SAMPLE_PART.get()) : null;
    }

    /** For game tests. */
    public static void forTestsSweep(ServerPlayer p) {
        sweepInventory(p);
    }

    public static void forTestsSweep(ServerPlayer p, net.minecraft.world.inventory.AbstractContainerMenu menu) {
        sweepMenu(p, menu);
    }
}
