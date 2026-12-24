package dev.primordia.neoforge.civ;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.civ.TownBuilding;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * The Town Blueprint (section 10, fix 3: "blueprints are items with an in-world ghost preview"). Right-click the air
 * to open the building card, which shows the finished building in 3D and picks which one; right-click the ground on a
 * plot to place it. While held, the finished building shows as a see-through ghost on the plot you look at.
 */
public class TownBlueprintItem extends Item {
    public TownBlueprintItem(Properties props) {
        super(props);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) dev.primordia.neoforge.client.ClientHooks.openBlueprintCard(TownBuildings.kindOf(stack));
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (!(ctx.getPlayer() instanceof ServerPlayer sp) || !(ctx.getLevel() instanceof ServerLevel level))
            return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
        BlockPos ground = ctx.getClickedFace() == Direction.UP ? ctx.getClickedPos().above() : ctx.getClickedPos().relative(ctx.getClickedFace());
        ItemStack stack = ctx.getItemInHand();
        TownBuilding kind = TownBuildings.kindOf(stack);
        if (sp.isShiftKeyDown()) {
            if (SellBack.building(sp, ctx.getClickedPos(), stack)) return InteractionResult.SUCCESS;
            // On a building: pack it up to move it, or cancel it if it is still a plan. On an empty plot: turn it.
            if (!TownBuildings.packUpClick(sp, level, ground, stack)) TownBuildings.turnClick(sp, stack);
            TownBuildings.refresh(sp, stack);
            return InteractionResult.SUCCESS;
        }
        // On a building of this kind that stands: ask, then raise it. The block clicked may be over the street beside its plot.
        if (stack.get(TownBuildings.PACKED.get()) == null
                && (TownRefits.raiseClick(sp, level, ctx.getClickedPos(), kind) || TownRefits.raiseClick(sp, level, ground, kind))) return InteractionResult.SUCCESS;
        boolean packed = kind.id.equals(stack.get(TownBuildings.PACKED.get()));
        // On a free plot with a building put up by hand and this kind's work block in it: that building counts.
        if (!packed && HandBuilts.count(sp, level, kind, ctx.getClickedPos()) != HandBuilts.Result.NOT_HERE) {
            TownBuildings.refresh(sp, stack);
            return InteractionResult.SUCCESS;
        }
        if (TownBuildings.place(sp, level, kind, ground, packed, TownBuildings.turnOf(stack), TownBuildings.packedLevel(stack)).isPresent() && packed) {
            stack.remove(TownBuildings.PACKED.get());
            stack.remove(TownBuildings.PACKED_LEVEL.get());
        }
        TownBuildings.refresh(sp, ctx.getItemInHand());
        return InteractionResult.SUCCESS;
    }

    /** Keeps the held blueprint's plan (Hall, grid size, taken plots) up to date for the client's ghost. */
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity holder, int slot, boolean selected) {
        if (!selected || !(holder instanceof ServerPlayer sp)) return;
        hint(sp, stack);
        if (!dev.primordia.neoforge.util.Ticks.every(sp, 20)) return;
        TownBuildings.refresh(sp, stack);
    }

    /** Ticks between two reminders while it stays in hand; taking it up again always tells. */
    static final int HINT_EVERY = 600;
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<java.util.UUID, long[]>> HELD =
            dev.primordia.neoforge.util.ServerScoped.perPlayer(java.util.HashMap::new); // memory-only: when each player was last told and last held it

    /**
     * Says on the action bar how to pick another building (playtest 24 Dec: "not clear that the blueprint is used while
     * looking at the sky"): when it is taken in hand, and every half minute while it stays there.
     */
    static void hint(ServerPlayer sp, ItemStack stack) {
        long now = sp.server.getTickCount();
        long[] seen = HELD.get().computeIfAbsent(sp.getUUID(), k -> new long[]{Long.MIN_VALUE / 2, Long.MIN_VALUE / 2});
        boolean taken = now - seen[1] > 1;
        seen[1] = now;
        if (!taken && now - seen[0] < HINT_EVERY) return;
        seen[0] = now;
        Notify.bar(sp, Notify.Tone.HINT, "civ.town_blueprint_item.held", TownBuildings.kindOf(stack).displayName);
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable("item.primordia.town_blueprint.named", TownBuildings.kindOf(stack).displayName);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        TownBuilding k = TownBuildings.kindOf(stack);
        lines.add(Component.literal(k.effect).withStyle(ChatFormatting.GREEN));
        lines.add(Notify.text("civ.town_blueprint_item.materials_from_stockpile", k.materials, (k.money() > 0 ? net.minecraft.network.chat.Component.literal(", ").append(dev.primordia.neoforge.money.Money.text(k.money())) : ""))
                .withStyle(ChatFormatting.GRAY));
        lines.add(Notify.text("civ.town_blueprint_item.right_click_air_see").withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Notify.text("civ.town_blueprint_item.right_click_plot_build").withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Notify.text("civ.town_blueprint_item.hand_built").withStyle(ChatFormatting.DARK_GRAY));
        if (dev.primordia.core.civ.BuildingLevels.has(k)) lines.add(Notify.text("civ.town_blueprint_item.use_house_raise").withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Notify.text("civ.town_blueprint_item.sneak_use_building_move").withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Notify.text("civ.town_blueprint_item.sneak_use_turn_cancel").withStyle(ChatFormatting.DARK_GRAY));
        String packed = stack.get(TownBuildings.PACKED.get());
        int raised = TownBuildings.packedLevel(stack);
        if (packed != null) lines.add(Notify.text("civ.town_blueprint_item.carries_packed",
                TownBuilding.byId(packed).map(b -> b.displayName).orElse(packed) + (raised > 1 ? " (level " + raised + ")" : "")).withStyle(ChatFormatting.GOLD));
        if (packed != null) lines.add(Notify.text("civ.sell.how").withStyle(ChatFormatting.DARK_GRAY));
    }
}
