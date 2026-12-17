package dev.primordia.neoforge.goods;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.faction.Side;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.tribe.Tribes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BundleItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/**
 * A wrapped gift. Fill it like a bundle (click items onto it in your inventory), then use it on someone:
 * <ul>
 *   <li>another player: they get the whole bundle, marked with your name. It raises the meter between you, and
 *       between your tribes if you both lead one. Spore's tribal gifts, made player-to-player.</li>
 *   <li>a wild creature: its herd eats the food in it, which counts as a gift to that species.</li>
 *   <li>a rival tribe's Totem (as its rival chief): each food item counts as a gift, up to {@link #MAX_RIVAL_FOOD}.</li>
 * </ul>
 * Using it in the air opens it: the contents go into your inventory and the empty bundle can be wrapped again.
 */
public class GiftBundleItem extends BundleItem {
    /** The most food items one bundle counts as gifts to a rival tribe, so a bundle is worth a few hand-fed gifts. */
    public static final int MAX_RIVAL_FOOD = 4;

    public GiftBundleItem(Properties props) {
        super(props);
    }

    public static boolean isEmpty(ItemStack stack) {
        BundleContents c = stack.get(DataComponents.BUNDLE_CONTENTS);
        return c == null || c.isEmpty();
    }

    /** Items in the bundle, counted by stack size. */
    public static int count(ItemStack stack) {
        BundleContents c = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (c == null) return 0;
        int n = 0;
        for (ItemStack s : c.items()) n += s.getCount();
        return n;
    }

    /** Takes up to {@code max} food items out of the bundle and returns how many were taken. */
    public static int takeFood(ItemStack stack, int max) {
        BundleContents c = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (c == null) return 0;
        List<ItemStack> kept = new ArrayList<>();
        int taken = 0;
        for (ItemStack s : c.itemsCopy()) {
            if (s.has(DataComponents.FOOD) && taken < max) {
                int t = Math.min(s.getCount(), max - taken);
                taken += t;
                s.shrink(t);
            }
            if (!s.isEmpty()) kept.add(s);
        }
        stack.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(kept));
        if (kept.isEmpty()) stack.remove(Goods.GIFT_FROM.get());
        return taken;
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (!(target instanceof Player) && !(target instanceof CreatureEntity)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer from) {
            ItemStack held = from.getItemInHand(hand); // the real stack, not a creative-mode copy
            if (isEmpty(held)) {
                from.displayClientMessage(Component.literal("The bundle is empty. Click items onto it in your inventory first."), true);
            } else if (target instanceof ServerPlayer to) {
                give(from, to, held);
            } else if (target instanceof CreatureEntity c) {
                feedHerd(from, c, held);
            }
        }
        return InteractionResult.sidedSuccess(player.level().isClientSide);
    }

    /** Hands the whole bundle to another player and moves the meters. */
    public static void give(ServerPlayer from, ServerPlayer to, ItemStack held) {
        int worth = count(held);
        ItemStack gift = held.copy();
        gift.set(Goods.GIFT_FROM.get(), new Goods.GiftFrom(from.getUUID(), from.getScoreboardName()));
        held.setCount(0);
        if (!to.getInventory().add(gift)) to.drop(gift, false);
        if (!Teams.allied(from, to)) {
            Relations.gift(from.server, Side.player(from.getUUID()), Side.player(to.getUUID()), worth);
            var a = Tribes.ledBy(from);
            var b = Tribes.ledBy(to);
            if (a.isPresent() && b.isPresent()) Relations.gift(from.server, Side.tribe(a.get().id()), Side.tribe(b.get().id()), worth);
        }
        from.level().playSound(null, to.blockPosition(), PrimordiaSounds.GOODS_DROP.get(), SoundSource.PLAYERS, 0.8f, 1.2f);
        if (from.level() instanceof ServerLevel sl)
            sl.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, to.getX(), to.getY() + 1.8, to.getZ(), 6, 0.3, 0.3, 0.3, 0);
        from.displayClientMessage(Component.literal("You gave " + to.getScoreboardName() + " a gift."), true);
        to.sendSystemMessage(Component.literal(from.getScoreboardName() + " gave you a gift. Use it to open it.").withStyle(ChatFormatting.GREEN));
    }

    /** A wild creature's herd eats the bundle's food: a gift to its species. */
    private static void feedHerd(ServerPlayer from, CreatureEntity c, ItemStack held) {
        if (c.isTame()) {
            from.displayClientMessage(Component.literal("Give gifts to wild creatures, players or rival tribes."), true);
            return;
        }
        String species = dev.primordia.neoforge.social.Social.species(c);
        int food = takeFood(held, 64);
        if (food == 0 || species.isEmpty()) {
            from.displayClientMessage(Component.literal(c.getName().getString() + " only wants food."), true);
            return;
        }
        Relations.gift(from.server, Relations.of(from), Side.species(species), food);
        c.level().broadcastEntityEvent(c, (byte) 7); // hearts
        from.displayClientMessage(Component.literal("The " + c.getName().getString() + " herd shares your gift."), true);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        BundleContents c = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (c == null || c.isEmpty()) return InteractionResultHolder.fail(stack);
        if (!level.isClientSide) {
            Goods.GiftFrom from = stack.get(Goods.GIFT_FROM.get());
            for (ItemStack s : c.itemsCopy()) if (!player.getInventory().add(s)) player.drop(s, false);
            stack.set(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY);
            stack.remove(Goods.GIFT_FROM.get());
            level.playSound(null, player.blockPosition(), PrimordiaSounds.GOODS_DROP.get(), SoundSource.PLAYERS, 0.8f, 1.0f);
            if (from != null && !from.id().equals(player.getUUID()))
                player.displayClientMessage(Component.literal("You opened " + from.name() + "'s gift."), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        Goods.GiftFrom from = stack.get(Goods.GIFT_FROM.get());
        if (from != null) lines.add(Component.literal("A gift from " + from.name()).withStyle(ChatFormatting.GREEN));
        super.appendHoverText(stack, context, lines, flag);
        lines.add(Component.literal("Click items onto it to wrap them.").withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("Use on a player, a wild creature or a rival Totem to give it.").withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("Use in the air to open it.").withStyle(ChatFormatting.GRAY));
    }
}
