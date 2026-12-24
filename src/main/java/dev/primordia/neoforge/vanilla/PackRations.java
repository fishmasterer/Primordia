package dev.primordia.neoforge.vanilla;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

/**
 * Pack Rations (vanilla bridges audit, idea 7, after Farmer's Delight's dog food): a mash of raw meat, bone meal and a
 * crop, cooked on a campfire or in a smoker, that any pack creature eats whatever its diet. It heals and does nothing
 * else: no buff (Sky's call: heal only for now), no DNA, no bond, and it never gets a downed creature up.
 */
public final class PackRations {
    private PackRations() {}

    /** Hearts of health a ration gives back (8 health), and the wait between two. */
    public static final float HEAL = 8f;
    public static final int COOLDOWN_TICKS = 20;

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);
    public static final DeferredItem<Item> MASH = ITEMS.registerSimpleItem("ration_mash");
    public static final DeferredItem<RationItem> RATION = ITEMS.registerItem("pack_ration", RationItem::new, new Item.Properties().stacksTo(16));

    public static void registerMod(IEventBus modBus) {
        ITEMS.register(modBus);
    }

    /** Whether a ration may go to this creature now: yours, up, and hurt. */
    public static boolean mayFeed(Player p, CreatureEntity c) {
        return c.isAlive() && c.isTame() && c.isOwnedBy(p) && !c.isDowned() && !c.isKnockedOut() && c.genome().isPresent()
                && c.getHealth() < c.getMaxHealth();
    }

    public static class RationItem extends Item {
        public RationItem(Properties props) {
            super(props);
        }

        @Override
        public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
            if (!(target instanceof CreatureEntity c) || !mayFeed(player, c)) return InteractionResult.PASS;
            if (player.level().isClientSide) return InteractionResult.SUCCESS;
            c.heal(HEAL);
            c.playEat();
            player.level().broadcastEntityEvent(c, (byte) 7);
            player.getCooldowns().addCooldown(this, COOLDOWN_TICKS);
            stack.consume(1, player);
            return InteractionResult.CONSUME;
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            lines.add(Notify.text("vanilla.pack_rations.tooltip", (int) (HEAL / 2)).withStyle(ChatFormatting.GRAY));
        }
    }
}
