package dev.primordia.neoforge.vanilla;

import com.google.common.collect.ImmutableSet;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.village.VillagerTradesEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;
import java.util.Optional;

/**
 * The Paleontologist, a villager who works at a Fossil Bench (vanilla bridges audit, idea 8, after Immersive
 * Engineering's villager professions and Quark's cartographer that sells a way to a biome). Buys bones; sells blank
 * Species Cards, brushes, Seam Picks and, at master level, a Lair Rumour. Never DNA and never part samples: the
 * wandering trader stays the one villager way to a sample. The rumour honours the lair map's own gate: it works only
 * for a player at the level a fossil would give the map, who has no lair yet.
 */
public final class Paleontology {
    private Paleontology() {}

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);
    private static final DeferredRegister<PoiType> POIS = DeferredRegister.create(Registries.POINT_OF_INTEREST_TYPE, Primordia.MODID);
    private static final DeferredRegister<VillagerProfession> PROFESSIONS = DeferredRegister.create(Registries.VILLAGER_PROFESSION, Primordia.MODID);

    public static final DeferredBlock<Block> FOSSIL_BENCH = BLOCKS.register("fossil_bench", () -> new Block(BlockBehaviour.Properties.of()
            .mapColor(MapColor.WOOD).strength(2.5f).sound(SoundType.WOOD)));
    public static final DeferredItem<BlockItem> FOSSIL_BENCH_ITEM = ITEMS.registerSimpleBlockItem("fossil_bench", FOSSIL_BENCH);
    public static final DeferredItem<LairRumourItem> LAIR_RUMOUR = ITEMS.registerItem("lair_rumour", LairRumourItem::new, new Item.Properties().stacksTo(1));

    public static final DeferredHolder<PoiType, PoiType> BENCH_POI = POIS.register("fossil_bench",
            () -> new PoiType(ImmutableSet.copyOf(FOSSIL_BENCH.get().getStateDefinition().getPossibleStates()), 1, 1));
    public static final DeferredHolder<VillagerProfession, VillagerProfession> PALEONTOLOGIST = PROFESSIONS.register("paleontologist",
            () -> new VillagerProfession("paleontologist", h -> h.is(BENCH_POI.getKey()), h -> h.is(BENCH_POI.getKey()),
                    ImmutableSet.of(), ImmutableSet.of(), SoundEvents.BRUSH_GENERIC));

    public static void registerMod(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        POIS.register(modBus);
        PROFESSIONS.register(modBus);
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(Paleontology::trades);
    }

    /** Emerald prices. Bones are bought as cheaply as a butcher buys meat; the rumour costs as much as a master's map. */
    public static final int BONES_FOR_EMERALD = 22, BONE_BLOCKS_FOR_EMERALD = 8, CARDS_PRICE = 1, BRUSH_PRICE = 3,
            SEAM_PICK_PRICE = 6, RUMOUR_PRICE = 20;

    private static void trades(VillagerTradesEvent e) {
        if (e.getType() != PALEONTOLOGIST.get()) return;
        var t = e.getTrades();
        t.get(1).add(buy(Items.BONE, BONES_FOR_EMERALD, 16, 2));
        t.get(1).add(sell(new ItemStack(Primordia.SPECIES_CARD.get(), 2), CARDS_PRICE, 12, 1));
        t.get(2).add(sell(new ItemStack(Items.BRUSH), BRUSH_PRICE, 8, 5));
        t.get(3).add(buy(Items.BONE_BLOCK, BONE_BLOCKS_FOR_EMERALD, 12, 10));
        t.get(4).add(sell(new ItemStack(Primordia.SEAM_PICK.get()), SEAM_PICK_PRICE, 4, 15));
        t.get(5).add(sell(new ItemStack(LAIR_RUMOUR.get()), RUMOUR_PRICE, 1, 30));
    }

    private static VillagerTrades.ItemListing buy(Item what, int count, int uses, int xp) {
        return (trader, random) -> new MerchantOffer(new ItemCost(what, count), new ItemStack(Items.EMERALD), uses, xp, 0.05f);
    }

    private static VillagerTrades.ItemListing sell(ItemStack what, int emeralds, int uses, int xp) {
        return (trader, random) -> new MerchantOffer(new ItemCost(Items.EMERALD, emeralds), Optional.empty(), what.copy(), uses, xp, 0.05f);
    }

    /**
     * A Lair Rumour: read, it becomes the apex lair map a fossil would give, by the same rule
     * ({@code Goals.giveLairMap}). Too early, or with a lair already known, it says so and stays in hand.
     */
    public static class LairRumourItem extends Item {
        public LairRumourItem(Properties props) {
            super(props);
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack stack = player.getItemInHand(hand);
            if (!(player instanceof ServerPlayer sp)) return InteractionResultHolder.success(stack);
            if (!mayRead(sp)) {
                Notify.bar(sp, Notify.Tone.NOTE, "vanilla.lair_rumour.not_yet", dev.primordia.core.progress.StageGoals.LAIR_MAP_LEVEL);
                return InteractionResultHolder.fail(stack);
            }
            if (!dev.primordia.neoforge.progress.Goals.giveLairMap(sp)) return InteractionResultHolder.fail(stack);
            stack.consume(1, sp);
            return InteractionResultHolder.consume(stack);
        }

        /** The lair map's own gate: the level a fossil gives it at, no lair known, and the apex not yet dealt with. */
        public static boolean mayRead(ServerPlayer p) {
            var d = dev.primordia.neoforge.data.Evolution.get(p);
            return d.level() >= dev.primordia.core.progress.StageGoals.LAIR_MAP_LEVEL && !d.goals().hasLair() && !d.goals().apexDealt();
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            lines.add(Notify.text("vanilla.lair_rumour.tooltip", dev.primordia.core.progress.StageGoals.LAIR_MAP_LEVEL).withStyle(ChatFormatting.GRAY));
        }
    }
}
