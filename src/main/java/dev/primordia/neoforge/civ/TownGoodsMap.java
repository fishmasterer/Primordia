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

import java.util.List;
import java.util.Optional;

/**
 * The {@code primordia:town_goods} item data map: what each item is worth in a Town Chest. A datapack file
 * {@code data/<ns>/data_maps/item/town_goods.json} maps items or item tags to
 * {@code {"good": "materials"|"money", "amount": n, "per": items}} ({@code per} defaults to 1). Food items need no
 * entry: they go to the tribe's food store at their hunger value, as on the Totem.
 */
public final class TownGoodsMap {
    private TownGoodsMap() {}

    /** What {@code good} may say. {@code wealth} is from before a town had one money: one of it is {@link #OLD_WEALTH} money. */
    static final Codec<String> GOOD = Codec.STRING.validate(s -> List.of("materials", "money", "wealth").contains(s) ? DataResult.success(s)
            : DataResult.error(() -> "A Town Chest good is materials or money, not " + s));
    static final int OLD_WEALTH = dev.primordia.core.civ.WellspringRules.MONEY_A_GOOD;

    private static TownGoods.Value value(String good, int amount, int per) {
        return new TownGoods.Value(good.equals("materials") ? Resource.MATERIALS : Resource.WEALTH, good.equals("wealth") ? amount * OLD_WEALTH : amount, per);
    }

    public static final Codec<TownGoods.Value> CODEC = RecordCodecBuilder.create(i -> i.group(
            GOOD.fieldOf("good").forGetter(v -> v.good() == Resource.MATERIALS ? "materials" : "money"),
            ExtraCodecs.POSITIVE_INT.fieldOf("amount").forGetter(TownGoods.Value::amount),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("per", 1).forGetter(TownGoods.Value::per)
    ).apply(i, TownGoodsMap::value));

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
