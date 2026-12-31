package dev.primordia.neoforge.voyage;

import dev.primordia.core.galaxy.PlanetMinerals;
import dev.primordia.core.galaxy.PlanetMinerals.Mineral;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The planets' minerals ({@link PlanetMinerals}, docs/minerals.md): for each, the seam in the rock, the piece it drops and
 * the blocks made with it. They make captain's gear of the first two tiers and blocks to build with, a World Garden, and stand in for what
 * weapon pieces and the gear of the best troops cost: never more than those buy. No empire buys them. Their textures, models, recipes and loot are written by {@code tools/art/make_minerals.py}.
 */
public final class Minerals {
    private Minerals() {}

    /** One mineral's things. {@code building} holds the four plain blocks: the block, bricks, their stairs and slab, and the lamp. */
    public record Set(DeferredItem<PieceItem> piece, DeferredBlock<SeamBlock> seam, List<DeferredBlock<? extends Block>> building, List<DeferredItem<BlockItem>> items) {}

    private static final Map<Mineral, Set> SETS;

    static {
        Map<Mineral, Set> sets = new EnumMap<>(Mineral.class);
        for (Mineral m : Mineral.values()) sets.put(m, make(m));
        SETS = java.util.Collections.unmodifiableMap(sets); // in the minerals' own order
    }

    public static Set set(Mineral m) {
        return SETS.get(m);
    }

    private static MapColor colour(Mineral m) {
        return switch (m) {
            case MOONPEARL -> MapColor.QUARTZ;
            case CINDERITE -> MapColor.COLOR_ORANGE;
            case SUNSTONE -> MapColor.COLOR_YELLOW;
            case TIDESTONE -> MapColor.WARPED_WART_BLOCK;
            case CARNELITE -> MapColor.COLOR_RED;
            case MOSSJADE -> MapColor.COLOR_GREEN;
            case RIMEGLASS -> MapColor.ICE;
            case VIOLITE -> MapColor.COLOR_PURPLE;
        };
    }

    private static Set make(Mineral m) {
        List<DeferredItem<BlockItem>> items = new ArrayList<>();
        var piece = Voyage.ITEMS.register(m.id, () -> new PieceItem(m, new Item.Properties()));
        BlockBehaviour.Properties rock = BlockBehaviour.Properties.of().mapColor(colour(m)).strength(1.5f, 6f).sound(SoundType.STONE).requiresCorrectToolForDrops();
        // A seam gives off a little light, so a dark cave's wall shows it.
        var seam = Voyage.BLOCKS.register(m.id + "_seam", () -> new SeamBlock(m, BlockBehaviour.Properties.of().mapColor(colour(m)).strength(2.5f, 4f)
                .sound(SoundType.AMETHYST).requiresCorrectToolForDrops().lightLevel(s -> 5)));
        DeferredBlock<Block> block = Voyage.BLOCKS.register(m.id + "_block", () -> new Block(rock));
        DeferredBlock<Block> bricks = Voyage.BLOCKS.register(m.id + "_bricks", () -> new Block(rock));
        DeferredBlock<StairBlock> stairs = Voyage.BLOCKS.register(m.id + "_brick_stairs", () -> new StairBlock(bricks.get().defaultBlockState(), rock));
        DeferredBlock<SlabBlock> slab = Voyage.BLOCKS.register(m.id + "_brick_slab", () -> new SlabBlock(rock));
        DeferredBlock<Block> lamp = Voyage.BLOCKS.register(m.id + "_lamp", () -> new Block(BlockBehaviour.Properties.of().mapColor(colour(m)).strength(0.8f)
                .sound(SoundType.GLASS).lightLevel(s -> 15)));
        List<DeferredBlock<? extends Block>> building = List.of(block, bricks, stairs, slab, lamp);
        items.add(item(seam));
        for (var b : building) items.add(item(b));
        return new Set(piece, seam, building, List.copyOf(items));
    }

    private static DeferredItem<BlockItem> item(DeferredBlock<? extends Block> b) {
        return Voyage.ITEMS.register(b.getId().getPath(), () -> new BlockItem(b.get(), new Item.Properties()));
    }

    static void register(IEventBus modBus) {
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            for (Mineral m : Mineral.values()) {
                Set s = set(m);
                if (e.getTabKey() == CreativeModeTabs.INGREDIENTS) e.accept(s.piece().get());
                if (e.getTabKey() == CreativeModeTabs.NATURAL_BLOCKS) e.accept(s.items().getFirst().get());
                if (e.getTabKey() == CreativeModeTabs.BUILDING_BLOCKS) for (var i : s.items().subList(1, s.items().size())) e.accept(i.get());
            }
        });
        NeoForge.EVENT_BUS.addListener(Minerals::broken);
    }

    /** The mineral of the planet this world is. Safe on the threads that make ground. */
    public static Optional<Mineral> of(ServerLevel level) {
        if (level instanceof PlanetLevel made) return PlanetMinerals.of(made.recipe());
        return Planets.entryAt(level).flatMap(e -> PlanetMinerals.ofStory(e.getValue().dimension()));
    }

    /**
     * What a colony's kin dig up beside its goods, by the dimension it stands in: a galaxy planet's own mineral. The story
     * planets have goods of their own, so there it is only for those who go down and mine it.
     */
    public static Optional<Mineral> dug(net.minecraft.server.MinecraftServer server, String dim) {
        return dev.primordia.neoforge.worldgen.RuntimePlanets.recipe(server, dim).flatMap(PlanetMinerals::of);
    }

    // ---- in the hand ------------------------------------------------------------------------------------------------

    /** How many pieces of any mineral somebody carries. */
    public static int count(Player p) {
        int n = 0;
        for (Set s : SETS.values()) n += p.getInventory().countItem(s.piece().get());
        return n;
    }

    /** Takes so many pieces, each time of the kind there is most of, so that a set of all eight lasts the longest. */
    public static void take(Player p, int n) {
        for (int i = 0; i < n; i++) {
            Item most = SETS.values().stream().map(s -> (Item) s.piece().get()).max(java.util.Comparator.comparingInt(x -> p.getInventory().countItem(x))).orElseThrow();
            p.getInventory().clearOrCountMatchingItems(s -> s.is(most), 1, p.inventoryMenu.getCraftSlots());
        }
    }

    /** Whether somebody carries one of each. */
    public static boolean hasSet(Player p) {
        return p.hasInfiniteMaterials() || SETS.values().stream().allMatch(s -> p.getInventory().countItem(s.piece().get()) > 0);
    }

    public static void takeSet(Player p) {
        if (!p.hasInfiniteMaterials()) for (Set s : SETS.values()) p.getInventory().clearOrCountMatchingItems(x -> x.is(s.piece().get()), 1, p.inventoryMenu.getCraftSlots());
    }

    /** The set back again, for a garden called off. */
    public static void giveSet(Player p) {
        if (!p.hasInfiniteMaterials()) for (Set s : SETS.values()) p.getInventory().placeItemBackInInventory(new ItemStack(s.piece().get()));
    }

    /** The first seam a captain breaks on a planet that has it goes in the journal. */
    private static void broken(BlockEvent.BreakEvent e) {
        if (!(e.getPlayer() instanceof ServerPlayer p) || p.isCreative() || !(e.getState().getBlock() instanceof SeamBlock b)) return;
        if (of(p.serverLevel()).filter(m -> m == b.mineral).isEmpty()) return;
        Planets.entryAt(p.serverLevel()).ifPresent(here -> {
            if (!PlanetLife.first(p, here.getKey(), here.getValue(), PlanetMinerals.FIRST)) return;
            Item piece = set(b.mineral).piece().get();
            Notify.Toast.of("planet_firsts").title("voyage.mineral.found").detail(piece.getDescription()).icon(piece).send(p);
        });
    }

    /** A mineral in the rock. */
    public static final class SeamBlock extends Block {
        public final Mineral mineral;

        SeamBlock(Mineral mineral, Properties props) {
            super(props);
            this.mineral = mineral;
        }
    }

    /** A piece of a mineral, which says where more of it is. */
    public static final class PieceItem extends Item {
        public final Mineral mineral;

        PieceItem(Mineral mineral, Properties props) {
            super(props);
            this.mineral = mineral;
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> out, TooltipFlag flag) {
            out.add(Component.translatable("primordia.mineral.from." + mineral.id).withStyle(ChatFormatting.GRAY));
            out.add(Component.translatable("primordia.mineral.where").withStyle(ChatFormatting.DARK_GRAY));
            out.add(Component.translatable("primordia.mineral.uses").withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
