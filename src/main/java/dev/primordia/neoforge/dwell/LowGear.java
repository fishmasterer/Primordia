package dev.primordia.neoforge.dwell;

import dev.primordia.core.tribe.StoneTrade;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

/**
 * Three things to carry that let a body stay a while where it isn't at home (docs/elements.md): an Air Sac under water, a
 * Kelp Wrap ashore for one of the sea, and a Glow Jar in the dark. The tribes of the sea and the caves sell them.
 */
public final class LowGear {
    private LowGear() {}

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);
    private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, Primordia.MODID);

    public static final DeferredHolder<MobEffect, MobEffect> WRAPPED = EFFECTS.register("kelp_wrap", () -> new MobEffect(MobEffectCategory.BENEFICIAL, 0x4F7A3A) {});

    public static final DeferredItem<Item> AIR_SAC = ITEMS.register("air_sac", () -> new Worn("air_sac"));
    public static final DeferredItem<Item> KELP_WRAP = ITEMS.register("kelp_wrap", () -> new Worn("kelp_wrap"));
    public static final DeferredBlock<Block> GLOW_JAR = BLOCKS.register("glow_jar", () -> new Jar(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_LIGHT_GREEN).strength(0.3f).sound(SoundType.GLASS).lightLevel(s -> 12).noOcclusion().pushReaction(PushReaction.DESTROY)));

    static { ITEMS.registerSimpleBlockItem(GLOW_JAR); }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        EFFECTS.register(modBus);
        modBus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() != net.minecraft.world.item.CreativeModeTabs.TOOLS_AND_UTILITIES) return;
            e.accept(AIR_SAC.get());
            e.accept(KELP_WRAP.get());
            e.accept(GLOW_JAR.get());
        });
    }

    /** Whether somebody holds a light that keeps the Dark away. */
    public static boolean litBy(LivingEntity e) {
        Item jar = GLOW_JAR.get().asItem();
        return e.getMainHandItem().is(jar) || e.getOffhandItem().is(jar);
    }

    /** Puts a Kelp Wrap on, or wets the one that is worn. */
    static void soak(LivingEntity e) {
        e.addEffect(new MobEffectInstance(WRAPPED, StoneTrade.KELP_WRAP_SECONDS * 20, 0, false, false, true));
    }

    /** One that is used up as it is put on. */
    private static final class Worn extends Item {
        private final String id;

        Worn(String id) {
            super(new Properties().stacksTo(16));
            this.id = id;
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player p, InteractionHand hand) {
            ItemStack held = p.getItemInHand(hand);
            boolean air = id.equals("air_sac");
            if (!air && PlayerElements.body(p).wetSeconds(false) == 0) { // it would do nothing for them
                if (p instanceof ServerPlayer sp) Notify.bar(sp, Notify.Tone.NOTE, "elements.kelp_wrap.no_need");
                return InteractionResultHolder.fail(held);
            }
            if (!level.isClientSide) {
                if (air) {
                    p.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, StoneTrade.AIR_SAC_SECONDS * 20, 0, false, false, true));
                    p.setAirSupply(p.getMaxAirSupply());
                } else soak(p);
                level.playSound(null, p.blockPosition(), air ? SoundEvents.PUFFER_FISH_BLOW_UP : SoundEvents.WET_GRASS_PLACE, SoundSource.PLAYERS, 0.8f, 1f);
                p.awardStat(Stats.ITEM_USED.get(this));
                held.consume(1, p);
            }
            return InteractionResultHolder.sidedSuccess(held, level.isClientSide);
        }

        @Override
        public void appendHoverText(ItemStack s, TooltipContext c, List<Component> lines, TooltipFlag f) {
            lines.add(Notify.text("elements." + id + ".what", (id.equals("air_sac") ? StoneTrade.AIR_SAC_SECONDS : StoneTrade.KELP_WRAP_SECONDS) / 60).withStyle(ChatFormatting.GRAY));
        }
    }

    private static final class Jar extends Block {
        private static final VoxelShape SHAPE = Block.box(5, 0, 5, 11, 9, 11);

        Jar(Properties p) { super(p); }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext c) { return SHAPE; }
    }
}
