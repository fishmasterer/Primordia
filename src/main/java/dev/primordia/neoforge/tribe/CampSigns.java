package dev.primordia.neoforge.tribe;

import dev.primordia.core.civ.CityKit;
import dev.primordia.core.tribe.CampPlan;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.work.Building;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AbstractBannerBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BannerPatterns;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * A rival camp shows at its gate how it feels about the player's tribe (docs/tribe-camps.md): a friendly one flies the tribe's
 * colour on the post beside its own, and an angry one shuts its gate. The gate is only a sign: anyone can open it by hand, and it
 * stands open as soon as there is a fight or the tribe's kin come up to it, so nobody is ever kept in or out by it.
 */
final class CampSigns {
    private CampSigns() {}

    /** How near the gate the tribe's kin have to come for it to be thrown open, blocks. */
    static final int KIN_NEAR = 10;

    static void show(ServerLevel level, RivalTribe r, List<CreatureEntity> people) {
        show(level, r, r.won() ? RivalRules.Mood.FRIENDLY : RivalRules.mood(Rivals.meter(level.getServer(), r)), people);
    }

    static void show(ServerLevel level, RivalTribe r, RivalRules.Mood mood, List<CreatureEntity> people) {
        Optional<Tribe> tribe = TribeSavedData.get(level.getServer()).get(r.tribe());
        if (tribe.isEmpty()) return;
        int turns = RivalCampBuilder.turns(r);
        BlockPos fire = RivalLife.fire(r).below(CampPlan.TOTEM[1]); // the plan counts from the ground under it

        RivalTotemBlock.carve(level, r); // one saved before the heads gets its own
        BlockPos hearth = fire.above();
        if (level.isLoaded(hearth)) CampLand.burn(level, hearth, CampLand.dark(level));

        String colour = mood == RivalRules.Mood.FRIENDLY ? CityKit.nearestColour(TribeView.colour(tribe.get())) : CampPlan.colour(r.index());
        BlockPos flag = at(fire, CampPlan.turned(CampPlan.GUEST_FLAG, turns));
        // Only a flag that hangs there is changed: one that was taken down stays down.
        if (level.isLoaded(flag) && level.getBlockState(flag).getBlock() instanceof AbstractBannerBlock)
            fly(level, flag, CampPlan.turn("minecraft:" + colour + "_wall_banner[facing=south]", turns), mood == RivalRules.Mood.FRIENDLY ? tribe.get() : null);

        BlockPos middle = at(fire, CampPlan.turned(CampPlan.GAP.get(1), turns));
        boolean shut = mood == RivalRules.Mood.HOSTILE && !fighting(r, people) && level.getEntitiesOfClass(CreatureEntity.class,
                new AABB(middle).inflate(KIN_NEAR), c -> tribe.get().has(c.getUUID())).isEmpty();
        List<BlockPos> gap = CampPlan.GAP.stream().map(p -> at(fire, CampPlan.turned(p, turns))).toList();
        if (!gap.stream().allMatch(p -> level.isLoaded(p) && (level.getBlockState(p).isAir() || level.getBlockState(p).getBlock() instanceof FenceGateBlock))) return;
        String gate = CampPlan.turn(CampPlan.gate(RivalCampBuilder.land(level, RivalCamps.campPos(r))), turns);
        for (BlockPos p : gap) {
            boolean hung = level.getBlockState(p).getBlock() instanceof FenceGateBlock;
            if (shut && !hung && level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new AABB(p)).isEmpty()) put(level, p, gate);
            else if (!shut && hung) level.removeBlock(p, false);
        }
    }

    /** Hangs the flag: the camp's own plain, a guest's with its second colour as a mark, as its own huts fly it. */
    private static void fly(ServerLevel level, BlockPos at, String banner, @Nullable Tribe guest) {
        put(level, at, banner);
        if (!(level.getBlockEntity(at) instanceof BannerBlockEntity flag)) return;
        BannerPatternLayers marks = BannerPatternLayers.EMPTY;
        if (guest != null) marks = new BannerPatternLayers.Builder().add(level.registryAccess().registryOrThrow(Registries.BANNER_PATTERN).getHolderOrThrow(BannerPatterns.CIRCLE_MIDDLE),
                DyeColor.byName(CityKit.nearestColour(TribeView.accent(guest)), DyeColor.WHITE)).build();
        if (flag.getPatterns().equals(marks)) return;
        ItemStack cloth = new ItemStack(level.getBlockState(at).getBlock());
        cloth.set(DataComponents.BANNER_PATTERNS, marks);
        flag.applyComponentsFromItemStack(cloth);
        flag.setChanged();
        level.sendBlockUpdated(at, level.getBlockState(at), level.getBlockState(at), Block.UPDATE_CLIENTS);
    }

    private static boolean fighting(RivalTribe r, List<CreatureEntity> people) {
        return r.raid().guardsDefeated() > 0 || people.stream().anyMatch(c -> c.getTarget() != null);
    }

    private static BlockPos at(BlockPos fire, CampPlan.Pos p) { return fire.offset(p.x(), p.y(), p.z()); }

    /** Puts this there unless there is one already. */
    private static void put(ServerLevel level, BlockPos at, String block) {
        Optional<BlockState> s = Building.stateOf(block);
        if (s.isPresent() && !level.getBlockState(at).is(s.get().getBlock())) level.setBlock(at, s.get(), Block.UPDATE_CLIENTS);
    }
}
