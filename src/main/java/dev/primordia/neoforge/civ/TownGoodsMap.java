package dev.primordia.neoforge.civ;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.TownGoods;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.Primordia;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

import java.util.Optional;

/**
 * The {@code primordia:town_goods} item data map: what each item is worth in a Town Chest. A datapack file
 * {@code data/<ns>/data_maps/item/town_goods.json} maps items or item tags to
 * {@code {"good": "materials"|"wealth", "amount": n, "per": items}} ({@code per} defaults to 1). Food items need no
 * entry: they go to the tribe's food store at their hunger value, as on the Totem.
 */
public final class TownGoodsMap {
    private TownGoodsMap() {}

    static final Codec<Resource> GOOD = Codec.STRING.comapFlatMap(
            s -> Resource.byId(s).filter(TownGoods::chestGood).map(DataResult::success)
                    .orElseGet(() -> DataResult.error(() -> "A Town Chest good is materials or wealth, not " + s)),
            Resource::id);

    public static final Codec<TownGoods.Value> CODEC = RecordCodecBuilder.create(i -> i.group(
            GOOD.fieldOf("good").forGetter(TownGoods.Value::good),
            ExtraCodecs.POSITIVE_INT.fieldOf("amount").forGetter(TownGoods.Value::amount),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("per", 1).forGetter(TownGoods.Value::per)
    ).apply(i, TownGoods.Value::new));

    public static final DataMapType<Item, TownGoods.Value> TYPE = DataMapType
            .builder(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "town_goods"), Registries.ITEM, CODEC)
            .synced(CODEC, false) // the Town Chest's screen shows what each item is worth
            .build();

    public static void register(IEventBus modBus) {
        modBus.addListener((RegisterDataMapTypesEvent e) -> e.register(TYPE));
    }

    /** Whether a Town Chest takes this item: a good in the data map, or food the tribe's store takes. */
    public static boolean accepts(ItemStack stack) {
        return of(stack).isPresent() || foodValue(stack) > 0;
    }

    /** Food points one item is worth in the tribe's store, as on the Totem; 0 for anything inedible or harmful to eat. */
    public static int foodValue(ItemStack stack) {
        net.minecraft.world.food.FoodProperties food = stack.getFoodProperties(null);
        if (stack.isEmpty() || food == null) return 0;
        boolean harmful = food.effects().stream().anyMatch(e -> e.effect().getEffect().value().getCategory()
                == net.minecraft.world.effect.MobEffectCategory.HARMFUL);
        return dev.primordia.core.tribe.TribeRules.foodValue(food.nutrition(), food.saturation(), harmful);
    }

    /** What one stack's item is worth in a Town Chest, if anything. */
    public static Optional<TownGoods.Value> of(ItemStack stack) {
        if (stack.isEmpty()) return Optional.empty();
        return Optional.ofNullable(stack.getItemHolder().getData(TYPE));
    }
}
