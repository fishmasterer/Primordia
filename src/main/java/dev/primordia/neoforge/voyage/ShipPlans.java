package dev.primordia.neoforge.voyage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipStats;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.util.Notify;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;
import java.util.Optional;

/**
 * Ship Plans: a ship's share code on paper. Written in the Shipyard, copied by crafting with more paper, and used on a pad to
 * open the Shipyard on that ship. A plan builds nothing by itself, and the code on it is never trusted: it is read and
 * checked as a pasted one is.
 */
public final class ShipPlans {
    private ShipPlans() {}

    /** What is on the paper: the share code and who wrote it. */
    public record Plan(String code, String author) {
        public static final Codec<Plan> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.string(0, ShipLayout.MAX_CODE).fieldOf("code").forGetter(Plan::code),
                Codec.string(0, 64).optionalFieldOf("author", "").forGetter(Plan::author)).apply(i, Plan::new));
        public static final StreamCodec<ByteBuf, Plan> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(ShipLayout.MAX_CODE), Plan::code, ByteBufCodecs.stringUtf8(64), Plan::author, Plan::new);
    }

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);
    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Primordia.MODID);
    private static final DeferredRegister<RecipeSerializer<?>> RECIPES = DeferredRegister.create(Registries.RECIPE_SERIALIZER, Primordia.MODID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Plan>> ON_PAPER = COMPONENTS.registerComponentType("ship_plan",
            b -> b.persistent(Plan.CODEC).networkSynchronized(Plan.STREAM_CODEC).cacheEncoding());
    public static final DeferredItem<PlanItem> PLAN = ITEMS.register("ship_plan", () -> new PlanItem(new Item.Properties().stacksTo(16)));
    static final DeferredHolder<RecipeSerializer<?>, SimpleCraftingRecipeSerializer<Copying>> COPYING =
            RECIPES.register("ship_plan_copying", () -> new SimpleCraftingRecipeSerializer<>(Copying::new));

    static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        COMPONENTS.register(modBus);
        RECIPES.register(modBus);
    }

    /** The ship on a plan, if there is one and its code can be read. */
    public static Optional<ShipLayout> read(ItemStack s) {
        Plan plan = s.get(ON_PAPER.get());
        return plan == null || plan.code().isEmpty() ? Optional.empty() : ShipLayout.decode(plan.code());
    }

    public static ItemStack of(ShipLayout l, String author) {
        ItemStack s = new ItemStack(PLAN.get());
        s.set(ON_PAPER.get(), new Plan(l.encode(), author.length() > 64 ? author.substring(0, 64) : author));
        return s;
    }

    /** Writes a layout from the Shipyard on a sheet of paper from the player's inventory. */
    public static boolean write(ServerPlayer p, String code) {
        return write(p, code, p.getGameProfile().getName());
    }

    /** As {@link #write(ServerPlayer, String)}, under the name of whoever designed the ship. */
    static boolean write(ServerPlayer p, String code, String author) {
        Optional<ShipLayout> l = ShipLayout.decode(code).filter(x -> !x.modules().isEmpty() && x.encode().length() <= ShipLayout.MAX_CODE);
        if (l.isEmpty()) return false;
        if (!p.getAbilities().instabuild) {
            ItemStack paper = p.getInventory().items.stream().filter(s -> s.is(Items.PAPER)).findFirst().orElse(ItemStack.EMPTY);
            if (paper.isEmpty()) {
                Notify.bar(p, Notify.Tone.NOTE, "voyage.plan.no_paper");
                return false;
            }
            paper.shrink(1);
        }
        p.getInventory().placeItemBackInInventory(of(l.get(), author));
        Notify.bar(p, Notify.Tone.NEWS, "voyage.plan.written", l.get().name());
        return true;
    }

    /** A plan used on a pad: the Shipyard opens with it as the ship being worked on. Whether it did. */
    public static boolean usedOnPad(ServerPlayer p, BlockPos pos, ItemStack s) {
        Optional<ShipLayout> l = read(s);
        if (l.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.plan.unreadable");
            return false;
        }
        if (!Voyage.atPad(p, pos) || !Voyage.mayBuild(p)) {
            Notify.bar(p, Notify.Tone.NOTE, Voyage.atPad(p, pos) ? "voyage.pad.finish_civilization" : "voyage.pad.not_your_town");
            return false;
        }
        if (DryDock.open(p, p.getUUID())) return false;
        if (Voyage.Data.get(p.server).ship(p.getUUID()).isPresent()) {
            Optional<String> no = Hangars.stuck(p, pos);
            if (no.isPresent()) {
                Notify.bar(p, Notify.Tone.NOTE, no.get());
                return false;
            }
        }
        Voyage.openEditor(p, pos, p.getUUID(), l.get().encode());
        return true;
    }

    /** Ship Plan. */
    public static class PlanItem extends Item {
        /** The last plan read for a tooltip, which is asked for every frame. */
        private static Plan last;
        private static Optional<ShipLayout> lastShip = Optional.empty();

        public PlanItem(Properties props) {
            super(props);
        }

        private static synchronized Optional<ShipLayout> ship(ItemStack s) {
            Plan plan = s.get(ON_PAPER.get());
            if (plan == null) return Optional.empty();
            if (!plan.equals(last)) {
                last = plan;
                lastShip = read(s);
            }
            return lastShip;
        }

        @Override
        public Component getName(ItemStack s) {
            return ship(s).<Component>map(l -> Component.translatable("item.primordia.ship_plan.of", l.name())).orElseGet(() -> super.getName(s));
        }

        @Override
        public void appendHoverText(ItemStack s, TooltipContext ctx, List<Component> out, TooltipFlag flag) {
            Optional<ShipLayout> l = ship(s);
            if (l.isEmpty()) {
                out.add(Component.translatable(s.has(ON_PAPER.get()) ? "item.primordia.ship_plan.bad" : "item.primordia.ship_plan.blank").withStyle(ChatFormatting.GRAY));
                return;
            }
            ShipStats n = ShipStats.of(l.get());
            out.add(Component.translatable("item.primordia.ship_plan.class", l.get().shipClass().name()).withStyle(ChatFormatting.GOLD));
            out.add(Component.translatable("item.primordia.ship_plan.room", n.seats(), n.cargo()).withStyle(ChatFormatting.GRAY));
            out.add(Component.translatable("item.primordia.ship_plan.flight", n.speed(), n.reach()).withStyle(ChatFormatting.GRAY));
            String author = s.get(ON_PAPER.get()).author();
            if (!author.isEmpty()) out.add(Component.translatable("item.primordia.ship_plan.author", author).withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    /** One plan and any sheets of paper make that many copies more, as maps are copied. */
    public static class Copying extends CustomRecipe {
        public Copying(CraftingBookCategory category) {
            super(category);
        }

        @Override
        public boolean matches(CraftingInput in, Level level) {
            return !assemble(in, level.registryAccess()).isEmpty();
        }

        @Override
        public ItemStack assemble(CraftingInput in, HolderLookup.Provider reg) {
            ItemStack plan = ItemStack.EMPTY;
            int paper = 0;
            for (int i = 0; i < in.size(); i++) {
                ItemStack s = in.getItem(i);
                if (s.isEmpty()) continue;
                if (s.is(Items.PAPER)) paper++;
                else if (s.is(PLAN.get()) && s.has(ON_PAPER.get()) && plan.isEmpty()) plan = s;
                else return ItemStack.EMPTY;
            }
            return plan.isEmpty() || paper == 0 ? ItemStack.EMPTY : plan.copyWithCount(paper + 1);
        }

        @Override
        public boolean canCraftInDimensions(int w, int h) {
            return w * h >= 2;
        }

        @Override
        public RecipeSerializer<?> getSerializer() {
            return COPYING.get();
        }
    }
}
