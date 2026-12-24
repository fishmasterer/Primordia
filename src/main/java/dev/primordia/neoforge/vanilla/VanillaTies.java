package dev.primordia.neoforge.vanilla;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.core.voyage.Relics;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.progress.GeneticSampleItem;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.RelicHunt;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.village.WandererTradesEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Small bridges from Minecraft's own systems into Primordia's, each one a way in beside what is already there, never in
 * place of it (Minecraft feel audit, finding 4):
 * <ul>
 *   <li>Minecraft's structure chests can hold a Waymark Rubbing ({@link RubbingFinds}, tables and chance in
 *       {@code data/primordia/loot_modifiers/vanilla_rubbings.json}). Genetic Samples were already there: a part's
 *       "loot" unlock names the chest it is found in ({@code PartSampleLootModifier}), and that stays the one way.</li>
 *   <li>The Waymark Rubbing names a story planet whose Waymark still holds a relic for the reader's team.</li>
 *   <li>The wandering trader sometimes sells a Waymark Rubbing, and rarely a Genetic Sample.</li>
 * </ul>
 */
public final class VanillaTies {
    private VanillaTies() {}

    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);
    static final DeferredRegister<MapCodec<? extends IGlobalLootModifier>> LOOT_MODIFIERS =
            DeferredRegister.create(NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, Primordia.MODID);

    public static final DeferredItem<WaymarkRubbing> WAYMARK_RUBBING = ITEMS.register("waymark_rubbing",
            () -> new WaymarkRubbing(new Item.Properties().stacksTo(16)));
    public static final DeferredHolder<MapCodec<? extends IGlobalLootModifier>, MapCodec<RubbingFinds>> RUBBING_FINDS =
            LOOT_MODIFIERS.register("waymark_rubbings", () -> RubbingFinds.CODEC);

    /** What the wandering trader asks, in emeralds, and how often it sells each before it runs out. */
    static final int RUBBING_PRICE = 6, SAMPLE_PRICE = 14, RUBBING_STOCK = 3, SAMPLE_STOCK = 1;

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        LOOT_MODIFIERS.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) e.accept(WAYMARK_RUBBING.get());
        });
        NeoForge.EVENT_BUS.addListener(VanillaTies::trades);
    }

    static void trades(WandererTradesEvent e) {
        e.getGenericTrades().add((trader, random) ->
                new MerchantOffer(new ItemCost(Items.EMERALD, RUBBING_PRICE), new ItemStack(WAYMARK_RUBBING.get()), RUBBING_STOCK, 1, 0.05f));
        e.getRareTrades().add((trader, random) -> foundPart(random)
                .map(part -> new MerchantOffer(new ItemCost(Items.EMERALD, SAMPLE_PRICE), GeneticSampleItem.of(part), SAMPLE_STOCK, 1, 0.05f))
                .orElse(null));
    }

    /**
     * A random part of those already found in Minecraft's chests (a "loot" unlock), never one bought with DNA or earned
     * another way, so the trader adds no shortcut past the parts a creature works for.
     */
    public static Optional<String> foundPart(RandomSource random) {
        List<String> found = PartDataLoader.INSTANCE.all().values().stream()
                .filter(d -> d.unlock().type() == UnlockRule.Type.LOOT).map(PartDefinition::id).sorted().toList();
        return found.isEmpty() ? Optional.empty() : Optional.of(found.get(random.nextInt(found.size())));
    }

    // ---- Minecraft's chests -------------------------------------------------------------------------------------

    /** Puts a Waymark Rubbing into the named loot tables, with a chance. Which tables is data. */
    public static final class RubbingFinds extends LootModifier {
        public static final MapCodec<RubbingFinds> CODEC = RecordCodecBuilder.mapCodec(i -> codecStart(i).and(i.group(
                Codec.STRING.listOf().fieldOf("tables").forGetter(m -> m.tables),
                Codec.DOUBLE.fieldOf("chance").forGetter(m -> m.chance))).apply(i, RubbingFinds::new));

        final List<String> tables;
        final double chance;

        public RubbingFinds(LootItemCondition[] conditions, List<String> tables, double chance) {
            super(conditions);
            this.tables = tables;
            this.chance = chance;
        }

        @Override
        protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext ctx) {
            if (tables.contains(ctx.getQueriedLootTableId().toString()) && ctx.getRandom().nextDouble() < chance)
                loot.add(new ItemStack(WAYMARK_RUBBING.get()));
            return loot;
        }

        @Override
        public MapCodec<? extends IGlobalLootModifier> codec() {
            return CODEC;
        }
    }

    // ---- the Waymark Rubbing ------------------------------------------------------------------------------------

    /**
     * A rubbing taken from an old Waymark's marks. Read once (use it), it names a story planet whose Waymark still
     * holds a relic for the reader's team, and keeps that written on it, as an explorer map keeps its place.
     */
    public static final class WaymarkRubbing extends Item {
        public WaymarkRubbing(Properties props) {
            super(props);
        }

        static CompoundTag data(ItemStack s) {
            return s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack stack = player.getItemInHand(hand);
            if (!(player instanceof ServerPlayer p)) return InteractionResultHolder.success(stack);
            CompoundTag t = data(stack);
            if (!t.contains("Planet")) {
                List<Map.Entry<String, String>> left = RelicHunt.waymarksLeft(p);
                if (left.isEmpty()) {
                    Notify.bar(p, Notify.Tone.NOTE, "vanilla.rubbing.none");
                    return InteractionResultHolder.fail(stack);
                }
                Map.Entry<String, String> pick = left.get(p.getRandom().nextInt(left.size()));
                ItemStack read = stack.split(1);
                CompoundTag w = new CompoundTag();
                w.putString("Planet", pick.getKey());
                w.putString("Relic", pick.getValue());
                read.set(DataComponents.CUSTOM_DATA, CustomData.of(w));
                t = w;
                if (stack.isEmpty()) player.setItemInHand(hand, read);
                else if (!player.getInventory().add(read)) player.drop(read, false);
                p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 1f);
            }
            Notify.chat(p, Notify.Tone.HINT, "vanilla.rubbing.points", setName(t.getString("Relic")), t.getString("Planet"));
            return InteractionResultHolder.consume(player.getItemInHand(hand));
        }

        static Component setName(String relic) {
            return Relics.setOf(relic).<Component>map(set -> Component.translatable("primordia.relic.set." + set.id()))
                    .orElse(Component.translatable("primordia.msg.vanilla.rubbing.a_relic"));
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            CompoundTag t = data(stack);
            if (t.contains("Planet"))
                lines.add(Component.translatable("item.primordia.waymark_rubbing.read", setName(t.getString("Relic")), t.getString("Planet")).withStyle(ChatFormatting.GOLD));
            else lines.add(Component.translatable("item.primordia.waymark_rubbing.tip").withStyle(ChatFormatting.GRAY));
        }
    }
}
