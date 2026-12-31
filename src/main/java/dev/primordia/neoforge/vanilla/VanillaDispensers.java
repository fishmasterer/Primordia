package dev.primordia.neoforge.vanilla;

import dev.primordia.core.claim.ClaimAction;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.breeding.EggBlockEntity;
import dev.primordia.neoforge.breeding.EggData;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.core.dispenser.DispenseItemBehavior;
import net.minecraft.core.dispenser.OptionalDispenseItemBehavior;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;

/**
 * Dispensers that handle Primordia's things (vanilla bridges audit, idea 4, after Quark's dispensers that place and
 * plant, and Ars Nouveau's spell turret): a dispenser sets down a creature egg, feeds a hurt tame creature in front of
 * it, and blows a Bone Whistle to call a pack to it. Each does one thing a pulse, never more than a hand would, and
 * never touches wild creatures, so befriending by display and courting food stay hand-only. No DNA, no bond, no
 * samples come from a dispenser.
 */
public final class VanillaDispensers {
    private VanillaDispensers() {}

    /** How far a dispensed egg looks for its keeper, and how far a dispensed whistle carries. */
    public static final int KEEPER_RANGE = 16, WHISTLE_RANGE = 16;

    public static void registerMod(IEventBus modBus) {
        modBus.addListener((net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent e) -> e.enqueueWork(VanillaDispensers::behaviours));
    }

    private static void behaviours() {
        DispenserBlock.registerBehavior(Primordia.CREATURE_EGG_ITEM.get(), new OptionalDispenseItemBehavior() {
            @Override
            protected ItemStack execute(BlockSource src, ItemStack stack) {
                setSuccess(placeEgg(src.level(), front(src), stack));
                return stack;
            }
        });
        DispenserBlock.registerBehavior(Primordia.BONE_WHISTLE.get(), new OptionalDispenseItemBehavior() {
            @Override
            protected ItemStack execute(BlockSource src, ItemStack stack) {
                setSuccess(whistle(src.level(), src.pos()) > 0);
                return stack;
            }
        });
        // Every food that has no dispenser use of its own: feed a hurt tame creature in front, else throw it out as before.
        for (Item item : BuiltInRegistries.ITEM) {
            if (!item.components().has(DataComponents.FOOD) || hasOwn(item)) continue;
            DispenserBlock.registerBehavior(item, new DefaultDispenseItemBehavior() {
                @Override
                protected ItemStack execute(BlockSource src, ItemStack stack) {
                    if (feed(src.level(), front(src), stack)) {
                        stack.shrink(1);
                        return stack;
                    }
                    return super.execute(src, stack);
                }
            });
        }
    }

    /** Whether a vanilla or other mod's dispenser use is already set for the item (bone meal is not food; this keeps any that is). */
    private static boolean hasOwn(Item item) {
        DispenseItemBehavior b = DispenserBlock.DISPENSER_REGISTRY.get(item);
        return b != null && b.getClass() != DefaultDispenseItemBehavior.class;
    }

    private static BlockPos front(BlockSource src) {
        Direction d = src.state().getValue(DispenserBlock.FACING);
        return src.pos().relative(d);
    }

    /**
     * Sets a creature egg down in front, as a player would. Whoever raises the hatchling is the nearest player within
     * {@link #KEEPER_RANGE} who may build there, so it hatches tame to someone who could have set it down by hand;
     * with nobody near, the dispenser does nothing.
     */
    public static boolean placeEgg(ServerLevel level, BlockPos pos, ItemStack stack) {
        EggData data = stack.get(Primordia.EGG_DATA.get());
        if (data == null || !level.getBlockState(pos).canBeReplaced()) return false;
        BlockState state = Primordia.CREATURE_EGG.get().defaultBlockState();
        if (!state.canSurvive(level, pos)) return false;
        ServerPlayer keeper = keeper(level, pos);
        if (keeper == null) return false;
        level.setBlock(pos, state, 3);
        if (level.getBlockEntity(pos) instanceof EggBlockEntity egg) egg.setDown(stack, data, keeper);
        level.playSound(null, pos, PrimordiaSounds.EGG_LAY.get(), SoundSource.BLOCKS, 1.0f, 1.0f);
        stack.shrink(1);
        return true;
    }

    @Nullable
    static ServerPlayer keeper(ServerLevel level, BlockPos pos) {
        return level.getEntitiesOfClass(ServerPlayer.class, new AABB(pos).inflate(KEEPER_RANGE),
                        p -> !p.isSpectator() && Claims.may(p, level.dimension(), pos, ClaimAction.PLACE))
                .stream().min(Comparator.comparingDouble(p -> p.distanceToSqr(pos.getCenter()))).orElse(null);
    }

    /**
     * Feeds a hurt tame creature standing in front, if it eats that food: it heals by the food's worth and a young one
     * grows a little, as when fed by hand. No DNA, no bond and no courting, which stay with the owner's own hand.
     */
    public static boolean feed(ServerLevel level, BlockPos pos, ItemStack stack) {
        FoodProperties food = stack.get(DataComponents.FOOD);
        if (food == null) return false;
        List<CreatureEntity> there = level.getEntitiesOfClass(CreatureEntity.class, new AABB(pos),
                c -> c.isAlive() && c.isTame() && !c.isDowned() && !c.isKnockedOut() && c.genome().isPresent()
                        && c.getHealth() < c.getMaxHealth() && c.diet().accepts(CreatureEntity.isMeat(stack)));
        if (there.isEmpty()) return false;
        CreatureEntity c = there.get(0);
        if (c.isBaby()) c.setAge(dev.primordia.core.breeding.BreedingRules.fedAge(c.getAge()));
        c.heal(food.nutrition());
        c.playEat();
        level.broadcastEntityEvent(c, (byte) 7);
        return true;
    }

    /**
     * Blows a Bone Whistle: the tame creatures of the nearest player who may build here, within
     * {@link #WHISTLE_RANGE}, walk to the dispenser. A doorbell for the pack; it gives no order and calls no wild one.
     *
     * @return how many came
     */
    public static int whistle(ServerLevel level, BlockPos at) {
        ServerPlayer owner = keeper(level, at);
        if (owner == null) return 0;
        level.playSound(null, at, net.minecraft.sounds.SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(0).value(), SoundSource.BLOCKS, 0.6f, 1.6f);
        List<CreatureEntity> pack = level.getEntitiesOfClass(CreatureEntity.class, new AABB(at).inflate(WHISTLE_RANGE),
                c -> c.isAlive() && c.isTame() && c.isOwnedBy(owner) && !c.isDowned() && c.getTarget() == null && !c.isOrderedToSit());
        for (CreatureEntity c : pack) c.getNavigation().moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 1.0);
        return pack.size();
    }
}
