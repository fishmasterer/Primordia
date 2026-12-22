package dev.primordia.neoforge.progress;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.neoforge.data.PartDataLoader;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;

/**
 * Adds Genetic Samples to the loot tables named by parts' "loot" unlocks. Runs on every loot table and checks
 * the part list, so datapack parts can name any table without another modifier file.
 */
public class PartSampleLootModifier extends LootModifier {
    public static final MapCodec<PartSampleLootModifier> CODEC =
            RecordCodecBuilder.mapCodec(i -> codecStart(i).apply(i, PartSampleLootModifier::new));

    public PartSampleLootModifier(LootItemCondition[] conditions) {
        super(conditions);
    }

    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext ctx) {
        String table = ctx.getQueriedLootTableId().toString();
        for (PartDefinition def : PartDataLoader.INSTANCE.all().values()) {
            UnlockRule r = def.unlock();
            if (r.type() == UnlockRule.Type.LOOT && r.where().equals(table) && ctx.getRandom().nextDouble() < r.chance()) {
                // Straight into the finder's part list; an item only when no hatched creature is there to take it.
                var finder = finder(ctx);
                if (finder != null) Samples.give(finder, def.id(), null);
                else loot.add(GeneticSampleItem.of(def.id()));
            }
        }
        return loot;
    }

    /** The hatched player who opened, killed or fished for this loot, or null. */
    private static net.minecraft.server.level.ServerPlayer finder(LootContext ctx) {
        for (var param : java.util.List.of(net.minecraft.world.level.storage.loot.parameters.LootContextParams.THIS_ENTITY,
                net.minecraft.world.level.storage.loot.parameters.LootContextParams.LAST_DAMAGE_PLAYER,
                net.minecraft.world.level.storage.loot.parameters.LootContextParams.ATTACKING_ENTITY)) {
            if (ctx.hasParam(param) && ctx.getParam(param) instanceof net.minecraft.server.level.ServerPlayer p
                    && dev.primordia.neoforge.form.Forms.isEvolved(p)) return p;
        }
        return null;
    }

    @Override
    public MapCodec<? extends IGlobalLootModifier> codec() {
        return CODEC;
    }
}
