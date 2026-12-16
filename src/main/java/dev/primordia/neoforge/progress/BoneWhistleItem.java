package dev.primordia.neoforge.progress;

import dev.primordia.core.companion.Order;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * Gives orders to your creatures. Right-click in the air: every creature of yours within 24 blocks switches to
 * the next order (follow, stay, hunt). Right-click a creature: only that one switches.
 */
public class BoneWhistleItem extends Item {
    public static final double RANGE = 24;

    public BoneWhistleItem(Properties props) {
        super(props);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer sp && sp.isShiftKeyDown() && dev.primordia.neoforge.tribe.TribeRoles.cycleOrder(sp)) {
            // Sneak-use: the tribe order (Work, Rally, Defend). Plain use still orders the pack.
            player.getCooldowns().addCooldown(this, 10);
        } else if (player instanceof ServerPlayer sp) {
            List<CreatureEntity> mine = sp.serverLevel().getEntitiesOfClass(CreatureEntity.class,
                    new AABB(sp.blockPosition()).inflate(RANGE), c -> c.isOwnedBy(sp) && !c.isDowned()
                            // Your pack only: tribe members take the tribe order (sneak-use) instead. A Stay meant for
                            // the pack froze every builder in the village (0.16.0 playtest).
                            && c.groupOwner().isEmpty());
            if (mine.isEmpty()) {
                sp.displayClientMessage(Component.literal("None of your creatures can hear you"), true);
            } else {
                // Everyone switches to the order after the nearest creature's, so a mixed group gets in step.
                CreatureEntity nearest = mine.stream().min((a, b) -> Double.compare(a.distanceToSqr(sp), b.distanceToSqr(sp))).get();
                Order next = nearest.order().next();
                mine.forEach(c -> c.setOrder(next));
                announce(sp, mine.size() == 1 ? nearest.getName().getString() : mine.size() + " creatures", next);
            }
            player.getCooldowns().addCooldown(this, 10);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (!(target instanceof CreatureEntity c)) return InteractionResult.PASS;
        // The client can't tell a tribe member's owner (that check is server-only), and a PASS there falls through to
        // use(), which ordered everyone in range (0.16.0 playtest). Clicking any creature is about that creature.
        if (player.level().isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer sp && !sp.isShiftKeyDown() && !c.isDowned()) {
            // A tribe member: pick it to follow you, or let it go back to its role (Spore's tribal stage selection).
            var tribe = dev.primordia.neoforge.tribe.TribeRoles.tribeOf(c)
                    .filter(t -> dev.primordia.neoforge.tribe.TribeRoles.mayCommand(sp, t));
            if (tribe.isPresent()) {
                boolean now = dev.primordia.neoforge.tribe.TribeGoals.toggleFollow(sp, c);
                sp.displayClientMessage(Component.literal(c.getName().getString() + (now ? ": follows you" : ": back to work"))
                        .withStyle(ChatFormatting.GOLD), true);
                sp.serverLevel().playSound(null, sp.blockPosition(), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.PLAYERS,
                        0.8f, now ? 1.2f : 0.8f);
                return InteractionResult.CONSUME;
            }
        }
        if (!c.isOwnedBy(player) || c.isDowned()) return InteractionResult.CONSUME;
        if (player instanceof ServerPlayer sp && sp.isShiftKeyDown()) {
            // Sneak: give it the next job (none, builder, gatherer, guard), working around where it stands.
            dev.primordia.core.work.Job job = c.work.job().next();
            dev.primordia.neoforge.work.Work.setJob(c, job);
            sp.displayClientMessage(Component.literal(c.getName().getString() + ": ")
                    .append(dev.primordia.neoforge.work.Work.describe(job)).withStyle(ChatFormatting.GOLD), true);
            sp.serverLevel().playSound(null, sp.blockPosition(), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS,
                    0.8f, 0.8f + job.ordinal() * 0.2f);
        } else if (player instanceof ServerPlayer sp) {
            Order next = c.order().next();
            c.setOrder(next);
            announce(sp, c.getName().getString(), next);
        }
        return InteractionResult.sidedSuccess(player.level().isClientSide);
    }

    private static void announce(ServerPlayer sp, String who, Order o) {
        String what = switch (o) {
            case FOLLOW -> "follow you";
            case STAY -> "stay here";
            case HUNT -> "hunt hostile mobs";
        };
        sp.displayClientMessage(Component.literal(who + ": " + what).withStyle(ChatFormatting.GOLD), true);
        sp.serverLevel().playSound(null, sp.blockPosition(), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.PLAYERS,
                0.8f, o == Order.FOLLOW ? 1.0f : o == Order.STAY ? 0.7f : 1.4f);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.literal("Right-click: switch your creatures' order").withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("Follow → Stay → Hunt").withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Component.literal("Sneak + right-click a creature: give it a job").withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("Sneak + right-click the air: your tribe's order").withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("Work → Rally → Defend (Rally: the whole tribe follows you)").withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Component.literal("Right-click a tribe member: it follows you (again: back to work)").withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("Builder → Gatherer → Guard → none").withStyle(ChatFormatting.DARK_GRAY));
    }
}
