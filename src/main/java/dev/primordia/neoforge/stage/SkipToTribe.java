package dev.primordia.neoforge.stage;

import dev.primordia.core.progress.DnaRewards;
import dev.primordia.core.tidepool.TidePoolRules;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.tidepool.TidePool;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Debug (op): {@code /primordia skip ready_tribe} puts a player where the Tribe stage starts, for testing it without
 * playing the earlier stages. It hatches them if needed, crawls a Spawnling ashore, gives the level and apex the
 * creature stage asks for (so the stage completes the normal way), tops DNA up to the founding price, and hands
 * over a Totem (and a Nest if none is near). Founding itself stays the real act: place the Totem by your Nest.
 */
public final class SkipToTribe {
    private SkipToTribe() {}

    public static int run(ServerPlayer p) {
        if (prepare(p) == 0) return 0;
        p.getInventory().placeItemBackInInventory(new ItemStack(Primordia.TOTEM_ITEM.get()));
        boolean nest = NestBlock.nestNear(p.level(), p.blockPosition());
        if (!nest) p.getInventory().placeItemBackInInventory(new ItemStack(Primordia.NEST_ITEM.get()));
        p.sendSystemMessage(Component.literal("Skipped to the Tribe stage: creature stage complete, " + Evolution.get(p).dna() + " DNA. "
                + (nest ? "Place the Totem near your Nest" : "Place the Nest, then the Totem near it") + " to found your tribe.")
                .withStyle(ChatFormatting.GREEN));
        return 1;
    }

    /** Hatches, crawls ashore and finishes the creature stage with the founding DNA, but gives no items. 0 if the player leads a tribe. */
    public static int prepare(ServerPlayer p) {
        if (!Forms.isEvolved(p)) NestBlock.hatch(p);
        if (Stages.isSpawnling(p)) {
            TidePool.set(p, TidePool.data(p).withGrowth(TidePoolRules.fullGrowth()));
            TidePool.crawlAshore(p);
        }
        if (Stages.leadsTribe(p)) {
            p.sendSystemMessage(Component.literal("You already lead a tribe."));
            return 0;
        }
        EvolutionData d = Evolution.get(p);
        int toMax = Math.max(0, DnaRewards.LEVEL_DNA[DnaRewards.MAX_LEVEL - 1] - d.lifetimeDna());
        d = d.addDna(toMax);
        d = d.withGoals(d.goals().withApexDealt());
        if (d.dna() < TribeRules.FOUNDING_DNA) d = d.withDna(TribeRules.FOUNDING_DNA);
        Evolution.set(p, d);
        Stages.checkCreatureGoal(p);
        return 1;
    }
}
