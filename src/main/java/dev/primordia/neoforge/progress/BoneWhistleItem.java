package dev.primordia.neoforge.progress;

import dev.primordia.neoforge.util.Notify;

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
        if (player instanceof ServerPlayer sp && dev.primordia.neoforge.civ.vehicle.Errands.pointed(sp, null)) {
            // A vehicle's crew waits to be shown where to go.
            player.getCooldowns().addCooldown(this, 10);
        } else if (player instanceof ServerPlayer sp && sp.isShiftKeyDown() && dev.primordia.neoforge.tribe.TribeRoles.cycleOrder(sp)) {
            // Sneak-use: the tribe order (Work, Rally, Defend). Plain use still orders the pack.
            player.getCooldowns().addCooldown(this, 10);
        } else if (player instanceof ServerPlayer sp && point(sp)) {
            // Pointing at something within 24 blocks: attack it, or hold the ground there.
            player.getCooldowns().addCooldown(this, 10);
        } else if (player instanceof ServerPlayer sp && (dev.primordia.neoforge.tribe.Party.recall(sp) | PackCommands.recall(sp))) {
            // Plain use (at the sky) with a command standing: the party and the pack fall back in behind you.
            player.getCooldowns().addCooldown(this, 10);
        } else if (player instanceof ServerPlayer sp) {
            orderPack(sp, null);
            player.getCooldowns().addCooldown(this, 10);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /**
     * Orders the pack in earshot: {@code order}, or with null the order after the nearest creature's, so a mixed group
     * gets in step. With none in earshot the whistle calls back every companion that travels with you.
     */
    public static void orderPack(ServerPlayer sp, Order order) {
        List<CreatureEntity> mine = sp.serverLevel().getEntitiesOfClass(CreatureEntity.class,
                new AABB(sp.blockPosition()).inflate(RANGE), c -> c.isOwnedBy(sp) && !c.isDowned()
                        // Your pack only: tribe members take the tribe order instead. A Stay meant for
                        // the pack froze every builder in the village (0.16.0 playtest).
                        && c.groupOwner().isEmpty()
                        // Creatures living at your Nest are only called back one at a time, by clicking them.
                        && c.order().inPack());
        int pets = dev.primordia.neoforge.vanilla.VanillaGameplay.orderPets(sp, order != null ? order
                : mine.isEmpty() ? Order.FOLLOW : mine.get(0).order().groupNext(), RANGE);
        if (mine.isEmpty() && pets > 0) {
            announce(sp, pets == 1 ? Notify.text("progress.bone_whistle_item.your_pet").getString() : pets + " animals", order != null ? order : Order.FOLLOW, "");
            return;
        }
        if (mine.isEmpty()) {
            if (dev.primordia.neoforge.entity.CompanionRecall.recall(sp) == 0)
                sp.displayClientMessage(Notify.text("progress.bone_whistle_item.none_creatures_can_hear"), true);
            return;
        }
        CreatureEntity nearest = mine.stream().min((a, b) -> Double.compare(a.distanceToSqr(sp), b.distanceToSqr(sp))).get();
        Order next = order != null ? order : nearest.order().groupNext();
        mine.forEach(c -> c.setOrder(next));
        announce(sp, mine.size() == 1 ? nearest.getName().getString() : mine.size() + " creatures", next, "");
    }

    /** When each player may next call their team (the Call Horn's 30 second wait, kept off the whistle's own cooldown). */
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<java.util.UUID, Long>> nextTeamCall = dev.primordia.neoforge.util.ServerScoped.of(() -> new java.util.HashMap<>()); // memory-only: a 30 second cooldown

    /**
     * The order wheel's Call your team (the Call Horn, merged into the whistle in cohesion step 8): teammates hear
     * where you are, you glow, your side's pack comes running, and at an allied rival's Totem it asks for a war party.
     * Returns false while the call is resting.
     */
    public static boolean callTeam(ServerPlayer sp) {
        long now = sp.serverLevel().getGameTime();
        Long next = nextTeamCall.get().get(sp.getUUID());
        if (next != null && now < next) {
            Notify.bar(sp, Notify.Tone.NOTE, "progress.bone_whistle_item.call_team_resting", (int) Math.ceil((next - now) / 20.0));
            return false;
        }
        nextTeamCall.get().put(sp.getUUID(), now + dev.primordia.neoforge.goods.CallHornItem.COOLDOWN);
        dev.primordia.neoforge.goods.CallHornItem.call(sp);
        dev.primordia.neoforge.tribe.Alliances.horn(sp);
        return true;
    }

    /** Calls the party and the pack back behind you, or every travelling companion if no command stands. */
    public static void callBack(ServerPlayer sp) {
        if (dev.primordia.neoforge.tribe.Party.recall(sp) | PackCommands.recall(sp)) return;
        if (dev.primordia.neoforge.entity.CompanionRecall.recall(sp) == 0)
            sp.displayClientMessage(Notify.text("progress.bone_whistle_item.none_creatures_can_hear"), true);
    }

    /** Pointing at a block: the party gathers, raids or holds there, and the pack holds there. */
    @Override
    public InteractionResult useOn(net.minecraft.world.item.context.UseOnContext ctx) {
        if (!(ctx.getPlayer() instanceof ServerPlayer sp) || sp.isShiftKeyDown()) return InteractionResult.PASS;
        if (dev.primordia.neoforge.civ.vehicle.Errands.pointed(sp, null)) {
            sp.getCooldowns().addCooldown(this, 10);
            return InteractionResult.CONSUME;
        }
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
        Aim aim = aim(sp);
        if (aim.target() != null) {
            boolean party = !(aim.target() instanceof Player) && dev.primordia.neoforge.tribe.Party.attack(sp, aim.target());
            boolean pack = PackCommands.attack(sp, aim.target()) > 0;
            return party || pack;
        }
        if (aim.block().getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) return false;
        boolean party = dev.primordia.neoforge.tribe.Party.command(sp, aim.block().getBlockPos());
        boolean pack = PackCommands.hold(sp, aim.block().getBlockPos()) > 0;
        return party || pack;
    }

    /** What a player looks at within {@link #RANGE}: a living thing that isn't their own creature (or null), and the block behind it. */
    public record Aim(@org.jetbrains.annotations.Nullable LivingEntity target, net.minecraft.world.phys.BlockHitResult block) {}

    public static Aim aim(ServerPlayer sp) {
        var eye = sp.getEyePosition();
        var look = sp.getViewVector(1).scale(RANGE);
        var end = eye.add(look);
        var block = sp.level().clip(new net.minecraft.world.level.ClipContext(eye, end, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, sp));
        double reach = block.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? RANGE : block.getLocation().distanceTo(eye);
        var hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(sp, eye, eye.add(sp.getViewVector(1).scale(reach)),
                sp.getBoundingBox().expandTowards(look).inflate(1), e -> e instanceof LivingEntity l && l.isAlive() && !e.isSpectator()
                        && !(e instanceof CreatureEntity c && c.isOwnedBy(sp)), reach * reach);
        return new Aim(hit != null && hit.getEntity() instanceof LivingEntity target ? target : null, block);
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (player instanceof ServerPlayer sp && dev.primordia.neoforge.civ.vehicle.Errands.pointed(sp, target)) return InteractionResult.CONSUME;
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
        // Sneak on a tribe member or your own creature: the job wheel, with its skill in each job (job system redesign).
        if (player instanceof ServerPlayer sp && sp.isShiftKeyDown() && !c.isDowned() && dev.primordia.neoforge.job.JobWheel.open(sp, c))
            return InteractionResult.CONSUME;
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
            // Sneak: give it the next job (none, builder, hauler, guard), working around where it stands.
            dev.primordia.core.work.Job job = c.work.job().next();
            dev.primordia.neoforge.work.Work.setJob(c, job);
            sp.displayClientMessage(Notify.text("progress.bone_whistle_item.msg", c.getName().getString())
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
                Notify.bar(sp, Notify.Tone.NOTE, "progress.bone_whistle_item.pack_full_so_stays", max, name);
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
        Notify.bar(sp, Notify.Tone.NEWS, "progress.bone_whistle_item.msg_2", who, what, note);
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
        dev.primordia.neoforge.util.Tooltips.into(lines)
                .summary(Notify.text("progress.bone_whistle_item.point_at_creature_pack"))
                .summary(Notify.text("progress.bone_whistle_item.point_at_ground_pack"))
                .more(Notify.text("progress.bone_whistle_item.point_at_sky_pack"))
                .more(Notify.text("progress.bone_whistle_item.none_in_earshot_calls"))
                .more(Notify.text("progress.bone_whistle_item.follow_stay_hunt_one"))
                .more(Notify.text("progress.bone_whistle_item.sneak_right_click_creature"))
                .more(Notify.text("progress.bone_whistle_item.sneak_right_click_air"))
                .more(Notify.text("progress.bone_whistle_item.work_rally_defend_rally"))
                .more(Notify.text("progress.bone_whistle_item.right_click_tribe_member"))
                .more(Notify.text("progress.bone_whistle_item.job_wheel"))
                .done();
    }
}
