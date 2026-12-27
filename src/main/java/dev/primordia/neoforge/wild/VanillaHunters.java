package dev.primordia.neoforge.wild;

import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NonTameRandomTargetGoal;
import net.minecraft.world.entity.animal.Fox;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * Vanilla's side of the shared food chain ({@code wildVanillaLife} setting, after Alex's Mobs, whose animals live
 * inside vanilla's food web): wild wolves and foxes hunt small wild plant-eaters as they hunt sheep and rabbits, a
 * herd bitten by one calls the alarm, and grazing herds crop grass as sheep do. {@link FoodChains} holds the other
 * side, wild meat-eaters taking vanilla prey.
 */
public final class VanillaHunters {
    private VanillaHunters() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(VanillaHunters::joined);
    }

    private static void joined(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide()) return;
        if (e.getEntity() instanceof Wolf w) // after vanilla's own sheep, rabbit and fox target, at the same priority
            w.targetSelector.addGoal(5, new NonTameRandomTargetGoal<>(w, CreatureEntity.class, false, t -> prey(w, t)));
        else if (e.getEntity() instanceof Fox f) // as vanilla's chicken and rabbit target
            f.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(f, CreatureEntity.class, 10, false, false,
                    t -> prey(f, t) && !f.isSleeping()));
    }

    /**
     * A wild creature a vanilla wolf or fox may go for: free wildlife that eats only plants and is no bigger than the
     * hunter, so packs of grazers are thinned and never a meat-eater, a pet or a giant.
     */
    public static boolean prey(LivingEntity hunter, LivingEntity target) {
        return FoodChains.vanillaLife() && target instanceof CreatureEntity c && FoodChains.inChain(c) && !c.isAquatic()
                && !c.diet().eatsMeat() && c.getMaxHealth() <= hunter.getMaxHealth();
    }

    /** A wild wolf or fox: its bite sends a herd running like a wild hunter's. */
    public static boolean hunter(net.minecraft.world.entity.Entity e) {
        return FoodChains.vanillaLife() && (e instanceof Wolf w ? !w.isTame() : e instanceof Fox);
    }

    /**
     * A grazing wild plant-eater crops what it stands on, as a sheep does: short grass at its feet goes, or a grass
     * block under it turns to dirt (and grows back as grass does). Only with {@code mobGriefing} on, and never on
     * claimed land.
     */
    public static void graze(CreatureEntity c) {
        if (!FoodChains.vanillaLife() || !(c.level() instanceof ServerLevel level) || !FoodChains.inChain(c)) return;
        if (!level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) return;
        BlockPos at = c.blockPosition();
        if (dev.primordia.neoforge.claim.Claims.ownerAt(level.getServer(), level.dimension(), at).isPresent()) return;
        BlockState here = level.getBlockState(at);
        if (here.is(Blocks.SHORT_GRASS)) {
            level.destroyBlock(at, false);
        } else if (level.getBlockState(at.below()).is(Blocks.GRASS_BLOCK)) {
            level.levelEvent(2001, at.below(), Block.getId(Blocks.GRASS_BLOCK.defaultBlockState()));
            level.setBlock(at.below(), Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }
}
