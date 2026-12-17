package dev.primordia.neoforge.work;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.work.Blueprint;
import dev.primordia.core.work.WorkBoard;
import dev.primordia.core.work.WorkOrder;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Building Plans: pick a blueprint and mark where it goes; your builders do the rest with materials from chests and
 * barrels next to the site.
 * <ul>
 *   <li>Sneak + right-click in the air: next blueprint.</li>
 *   <li>Right-click a block: plan the blueprint there, its front facing you.</li>
 *   <li>Sneak + right-click a block: cancel your nearest plan within 8 blocks.</li>
 *   <li>Right-click in the air: what your open plans still need.</li>
 * </ul>
 */
public class BuildingPlansItem extends Item {
    public BuildingPlansItem(Properties props) {
        super(props);
    }

    public static String blueprintOf(ItemStack stack) {
        String id = stack.get(Work.PLANS_BLUEPRINT.get());
        if (id != null && Blueprints.get(id).isPresent()) return id;
        List<String> ids = Blueprints.ids();
        return ids.isEmpty() ? "" : ids.contains("primordia:hut") ? "primordia:hut" : ids.get(0);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(player instanceof ServerPlayer sp)) return InteractionResultHolder.success(stack);
        if (sp.isShiftKeyDown()) {
            List<String> ids = Blueprints.ids();
            if (ids.isEmpty()) return InteractionResultHolder.fail(stack);
            String next = ids.get((ids.indexOf(blueprintOf(stack)) + 1) % ids.size());
            stack.set(Work.PLANS_BLUEPRINT.get(), next);
            Blueprint bp = Blueprints.get(next).get();
            sp.displayClientMessage(Component.literal("Plans: " + bp.name() + " (" + bp.sizeX() + "×" + bp.sizeZ() + ", "
                    + total(bp.cost()) + " blocks)").withStyle(ChatFormatting.GOLD), true);
            sp.playNotifySound(PrimordiaSounds.PAGE_TURN.get(), SoundSource.PLAYERS, 1, 1);
        } else {
            report(sp);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (!(ctx.getPlayer() instanceof ServerPlayer sp) || !(ctx.getLevel() instanceof ServerLevel level))
            return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
        WorkBoard board = WorkData.get(level.getServer()).board();
        Owner me = Owner.player(sp.getUUID());
        if (sp.isShiftKeyDown()) {
            Optional<WorkOrder> near = board.open(me).stream()
                    .filter(o -> o.dimension().equals(level.dimension().location().toString()))
                    .filter(o -> o.distanceSq(ctx.getClickedPos().getX(), ctx.getClickedPos().getY(), ctx.getClickedPos().getZ()) < 64)
                    .min(Comparator.comparingDouble(o -> o.distanceSq(ctx.getClickedPos().getX(), ctx.getClickedPos().getY(), ctx.getClickedPos().getZ())));
            if (near.isEmpty()) {
                sp.displayClientMessage(Component.literal("No plan of yours here to cancel"), true);
            } else {
                near.get().cancel();
                WorkData.get(level.getServer()).setDirty();
                sp.displayClientMessage(Component.literal("Plan cancelled").withStyle(ChatFormatting.GRAY), true);
            }
            return InteractionResult.SUCCESS;
        }
        String id = blueprintOf(ctx.getItemInHand());
        Optional<Blueprint> bp = Blueprints.get(id);
        if (bp.isEmpty()) {
            sp.displayClientMessage(Component.literal("No blueprints are loaded"), true);
            return InteractionResult.FAIL;
        }
        BlockPos origin = ctx.getClickedFace() == Direction.UP ? ctx.getClickedPos().above() : ctx.getClickedPos().relative(ctx.getClickedFace());
        Work.plan(sp, level, id, bp.get(), origin, Work.turnsToFace(sp.getDirection().getOpposite()), sp.isCreative());
        return InteractionResult.SUCCESS;
    }

    static int total(Map<String, Integer> cost) {
        return cost.values().stream().mapToInt(Integer::intValue).sum();
    }

    /** Lists the player's open plans and what each is waiting for. */
    static void report(ServerPlayer sp) {
        List<WorkOrder> open = WorkData.get(sp.server).board().open(Owner.player(sp.getUUID()));
        if (open.isEmpty()) {
            sp.sendSystemMessage(Component.literal("No open plans. Right-click a block with the plans to start one.").withStyle(ChatFormatting.GRAY));
            return;
        }
        for (WorkOrder o : open) {
            Blueprint bp = Blueprints.get(o.blueprint()).orElse(null);
            String name = bp == null ? o.blueprint() : bp.name();
            int pct = bp == null ? 0 : (int) Math.round(100 * o.progress(Building.steps(bp, o.turns()).size()));
            Component line = Component.literal(name + " at " + o.x() + ", " + o.y() + ", " + o.z() + ": " + pct + "%")
                    .withStyle(ChatFormatting.GOLD);
            if (o.status() == WorkOrder.Status.WAITING) {
                line = line.copy().append(Component.literal(", needs ").withStyle(ChatFormatting.YELLOW))
                        .append(Component.translatable(BuiltInRegistries.ITEM.get(ResourceLocation.parse(o.waitingFor())).getDescriptionId())
                                .withStyle(ChatFormatting.YELLOW));
            }
            sp.sendSystemMessage(line);
        }
    }

    /** Marks a plan's corners with sparkles so the player sees where it goes. */
    static void outline(ServerLevel level, Blueprint bp, BlockPos origin, int turns) {
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (Blueprint.Placement p : Building.steps(bp, turns)) {
            minX = Math.min(minX, p.x()); maxX = Math.max(maxX, p.x());
            minZ = Math.min(minZ, p.z()); maxZ = Math.max(maxZ, p.z());
        }
        if (minX > maxX) return;
        int[][] corners = {{minX, minZ}, {maxX, minZ}, {minX, maxZ}, {maxX, maxZ}};
        for (int[] c : corners) {
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, origin.getX() + c[0] + 0.5, origin.getY() + 0.5,
                    origin.getZ() + c[1] + 0.5, 8, 0.2, 0.4, 0.2, 0);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        String id = blueprintOf(stack);
        Blueprints.get(id).ifPresent(bp -> {
            lines.add(Component.literal(bp.name()).withStyle(ChatFormatting.GOLD));
            bp.cost().entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(6)
                    .forEach(e -> lines.add(Component.literal(e.getValue() + " × ")
                            .append(Component.translatable(BuiltInRegistries.BLOCK.get(ResourceLocation.parse(e.getKey())).getDescriptionId()))
                            .withStyle(ChatFormatting.DARK_GRAY)));
        });
        lines.add(Component.literal("Right-click a block: plan it here").withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("Sneak + right-click air: next blueprint").withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("Builders use chests and barrels near the site").withStyle(ChatFormatting.DARK_GRAY));
    }

    static UUID newId() { return UUID.randomUUID(); }
}
