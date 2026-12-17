package dev.primordia.neoforge.progress;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.companion.Order;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.PackCommands;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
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
 * Gives orders to your creatures. Point it at a creature or mob within 24 blocks: your pack attacks it, opening
 * with its signature moves. Point it at the ground: the pack holds there. Point it at the sky: the pack comes
 * back to you, or, with nothing to call back, every creature of yours within 24 blocks switches to the next order
 * (follow, stay, hunt). Right-click a creature: only that one switches, and its cycle also has
 * "live at the Nest" (see {@link dev.primordia.neoforge.entity.NestKeeping}), so you choose who stays home.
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
        } else if (player instanceof ServerPlayer sp && point(sp)) {
            // Pointing at something within 24 blocks: attack it, or hold the ground there.
            player.getCooldowns().addCooldown(this, 10);
        } else if (player instanceof ServerPlayer sp && (dev.primordia.neoforge.tribe.Party.recall(sp) | PackCommands.recall(sp))) {
            // Plain use (at the sky) with a command standing: the party and the pack fall back in behind you.
            player.getCooldowns().addCooldown(this, 10);
        } else if (player instanceof ServerPlayer sp) {
            List<CreatureEntity> mine = sp.serverLevel().getEntitiesOfClass(CreatureEntity.class,
                    new AABB(sp.blockPosition()).inflate(RANGE), c -> c.isOwnedBy(sp) && !c.isDowned()
                            // Your pack only: tribe members take the tribe order (sneak-use) instead. A Stay meant for
                            // the pack froze every builder in the village (0.16.0 playtest).
                            && c.groupOwner().isEmpty()
                            // Creatures living at your Nest are only called back one at a time, by clicking them.
                            && c.order().inPack());
            if (mine.isEmpty()) {
                // None in earshot: the whistle carries to every companion that travels with you, wherever it is.
                if (dev.primordia.neoforge.entity.CompanionRecall.recall(sp) == 0)
                    sp.displayClientMessage(Component.literal("None of your creatures can hear you"), true);
            } else {
                // Everyone switches to the order after the nearest creature's, so a mixed group gets in step.
                CreatureEntity nearest = mine.stream().min((a, b) -> Double.compare(a.distanceToSqr(sp), b.distanceToSqr(sp))).get();
                Order next = nearest.order().groupNext();
                mine.forEach(c -> c.setOrder(next));
                announce(sp, mine.size() == 1 ? nearest.getName().getString() : mine.size() + " creatures", next, "");
            }
            player.getCooldowns().addCooldown(this, 10);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /** Pointing at a block: the party gathers, raids or holds there, and the pack holds there. */
    @Override
    public InteractionResult useOn(net.minecraft.world.item.context.UseOnContext ctx) {
        if (!(ctx.getPlayer() instanceof ServerPlayer sp) || sp.isShiftKeyDown()) return InteractionResult.PASS;
        boolean party = dev.primordia.neoforge.tribe.Party.command(sp, ctx.getClickedPos());
        boolean pack = PackCommands.hold(sp, ctx.getClickedPos()) > 0;
        if (!party && !pack) return InteractionResult.PASS;
        sp.getCooldowns().addCooldown(this, 10);
        return InteractionResult.CONSUME;
    }

    /**
     * Pointing the whistle further than arm's reach (plan A1): at a creature or mob within {@link #RANGE}, the pack
     * (and a party following you) attacks it; at the ground, both hold there. Returns false when it points at the sky.
     */
    static boolean point(ServerPlayer sp) {
        var eye = sp.getEyePosition();
        var look = sp.getViewVector(1).scale(RANGE);
        var end = eye.add(look);
        var block = sp.level().clip(new net.minecraft.world.level.ClipContext(eye, end, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, sp));
        double reach = block.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? RANGE : block.getLocation().distanceTo(eye);
        var hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(sp, eye, eye.add(sp.getViewVector(1).scale(reach)),
                sp.getBoundingBox().expandTowards(look).inflate(1), e -> e instanceof LivingEntity l && l.isAlive() && !e.isSpectator()
                        && !(e instanceof CreatureEntity c && c.isOwnedBy(sp)), reach * reach);
        if (hit != null && hit.getEntity() instanceof LivingEntity target) {
            boolean party = !(target instanceof Player) && dev.primordia.neoforge.tribe.Party.attack(sp, target);
            boolean pack = PackCommands.attack(sp, target) > 0;
            return party || pack;
        }
        if (block.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) return false;
        boolean party = dev.primordia.neoforge.tribe.Party.command(sp, block.getBlockPos());
        boolean pack = PackCommands.hold(sp, block.getBlockPos()) > 0;
        return party || pack;
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (!(target instanceof CreatureEntity c)) {
            // An animal or monster: your party hunts or fights it.
            if (player instanceof ServerPlayer sp && !sp.isShiftKeyDown()
                    && (dev.primordia.neoforge.tribe.Party.attack(sp, target) | PackCommands.attack(sp, target) > 0))
                return InteractionResult.CONSUME;
            return player.level().isClientSide ? InteractionResult.SUCCESS : InteractionResult.PASS;
        }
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
                sp.serverLevel().playSound(null, sp.blockPosition(), PrimordiaSounds.TRIBE_FLUTE.get(), SoundSource.PLAYERS,
                        0.8f, now ? 1.2f : 0.8f);
                return InteractionResult.CONSUME;
            }
        }
        // Someone else's creature (a rival's member, a wild beast): your party fights it.
        if (!c.isOwnedBy(player) && player instanceof ServerPlayer sp && !sp.isShiftKeyDown() && !c.isDowned()
                && dev.primordia.neoforge.tribe.TribeRoles.tribeOf(c).filter(t -> dev.primordia.neoforge.tribe.TribeRoles.mayCommand(sp, t)).isEmpty()
                && (dev.primordia.neoforge.tribe.Party.attack(sp, c) | PackCommands.attack(sp, c) > 0)) return InteractionResult.CONSUME;
        if (!c.isOwnedBy(player) || c.isDowned()) return InteractionResult.CONSUME;
        if (player instanceof ServerPlayer sp && sp.isShiftKeyDown()) {
            // Sneak: give it the next job (none, builder, gatherer, guard), working around where it stands.
            dev.primordia.core.work.Job job = c.work.job().next();
            dev.primordia.neoforge.work.Work.setJob(c, job);
            sp.displayClientMessage(Component.literal(c.getName().getString() + ": ")
                    .append(dev.primordia.neoforge.work.Work.describe(job)).withStyle(ChatFormatting.GOLD), true);
            sp.serverLevel().playSound(null, sp.blockPosition(), PrimordiaSounds.TRIBE_CHIME.get(), SoundSource.PLAYERS,
                    0.8f, 0.8f + job.ordinal() * 0.2f);
        } else if (player instanceof ServerPlayer sp) {
            whistleAt(sp, c);
        }
        return InteractionResult.sidedSuccess(player.level().isClientSide);
    }

    /** One creature's next order: follow, stay, hunt, then live at your Nest, then back to following you. */
    public static void whistleAt(ServerPlayer sp, CreatureEntity c) {
        String name = c.getName().getString();
        if (c.order() == Order.NEST) {
            // Back into the pack, if there's a slot for it.
            int max = CreatureEntity.packLimit(sp);
            if (CreatureEntity.packSize(sp) >= max) {
                sp.displayClientMessage(Component.literal("Your pack is full (" + max + "), so " + name + " stays at the Nest.")
                        .withStyle(ChatFormatting.GRAY), true);
                return;
            }
            c.setOrder(Order.FOLLOW);
            announce(sp, name, Order.FOLLOW, "");
            return;
        }
        Order next = c.order().next();
        if (next == Order.NEST) {
            String why = dev.primordia.neoforge.entity.NestKeeping.send(sp, c);
            if (why != null) { // no Nest to go to: the cycle carries on to following
                c.setOrder(Order.FOLLOW);
                announce(sp, name, Order.FOLLOW, " (can't live at the Nest: " + why + ")");
                return;
            }
        } else c.setOrder(next);
        announce(sp, name, next, "");
    }

    private static void announce(ServerPlayer sp, String who, Order o, String note) {
        String what = switch (o) {
            case FOLLOW -> "follow you";
            case STAY -> "stay here";
            case HUNT -> "hunt hostile mobs";
            case NEST -> "live at your Nest and guard it";
        };
        sp.displayClientMessage(Component.literal(who + ": " + what + note).withStyle(ChatFormatting.GOLD), true);
        sp.serverLevel().playSound(null, sp.blockPosition(), PrimordiaSounds.TRIBE_FLUTE.get(), SoundSource.PLAYERS,
                0.8f, switch (o) {
                    case FOLLOW -> 1.0f;
                    case STAY -> 0.7f;
                    case HUNT -> 1.4f;
                    case NEST -> 0.55f;
                });
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.literal("Point at a creature: your pack attacks it").withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("Point at the ground: your pack holds there").withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("Point at the sky: your pack comes back, or switches order").withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("None in earshot: calls lost companions back from anywhere").withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("Follow → Stay → Hunt (one creature: → Live at your Nest)").withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Component.literal("Sneak + right-click a creature: give it a job").withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("Sneak + right-click the air: your tribe's order").withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("Work → Rally → Defend (Rally: the whole tribe follows you)").withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Component.literal("Right-click a tribe member: it follows you (again: back to work)").withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("Builder → Gatherer → Guard → none").withStyle(ChatFormatting.DARK_GRAY));
    }
}
