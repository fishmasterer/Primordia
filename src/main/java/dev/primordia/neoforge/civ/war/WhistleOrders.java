package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.war.WhistleRules;
import dev.primordia.core.civ.war.WhistleRules.Order;
import dev.primordia.core.sim.Roles;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.BoneWhistleItem;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The Bone Whistle's orders to your town's guards (whistle-orders-design.md). An order gives each guard it reaches an
 * anchor and a leash in place of its post's; {@link GuardPosts} and the guard goals read them through
 * {@link #anchor} and {@link #leash}. Orders live in memory and lapse on their own.
 */
public final class WhistleOrders {
    private WhistleOrders() {}

    /** One guard's standing order. {@code at} is unused for Follow, which tracks the giver. */
    public record Command(Order order, BlockPos at, UUID giver, long issued) {}

    static final Map<UUID, Command> commands = new HashMap<>();

    public static void register() {
        WorldClock.every(20, WhistleOrders::tick);
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> commands.clear());
    }

    public static Optional<Command> of(CreatureEntity c) {
        return Optional.ofNullable(commands.get(c.getUUID()));
    }

    /** Where a guard is anchored now: the order's spot, its giver for Follow, else its post. */
    public static Optional<BlockPos> anchor(CreatureEntity c) {
        Command cmd = commands.get(c.getUUID());
        if (cmd == null) return c.work.post();
        if (cmd.order() == Order.FOLLOW) {
            ServerPlayer p = c.getServer() == null ? null : c.getServer().getPlayerList().getPlayer(cmd.giver());
            if (p != null && p.level() == c.level()) return Optional.of(p.blockPosition());
            return c.work.post();
        }
        return Optional.of(cmd.at());
    }

    /** The leash under an order, if the guard has one. */
    public static Optional<Integer> leash(CreatureEntity c) {
        return Optional.ofNullable(commands.get(c.getUUID())).map(cmd -> cmd.order().leash);
    }

    /** Whether the player has a town with a guard in whistle reach (for the orders prompt). */
    public static boolean hasGuardsNear(ServerPlayer p) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        return t.isPresent() && !guardsNear(p, t.get()).isEmpty();
    }

    /** The town's guards within reach of a player, nearest first. */
    static List<CreatureEntity> guardsNear(ServerPlayer p, Town t) {
        var tribe = TribeSavedData.get(p.server).get(t.id());
        if (tribe.isEmpty()) return List.of();
        List<CreatureEntity> out = new ArrayList<>();
        ServerLevel level = p.serverLevel();
        for (var m : tribe.get().members()) {
            if (!m.role().equals(Roles.GUARD)) continue;
            if (level.getEntity(m.id()) instanceof CreatureEntity c && c.isAlive() && !c.isDowned()
                    && c.distanceTo(p) <= WhistleRules.RANGE) out.add(c);
        }
        out.sort(Comparator.comparingDouble(c -> c.distanceToSqr(p)));
        return out;
    }

    /** Gives an order. Returns how many guards heard it. */
    public static int give(ServerPlayer p, Order order) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty()) {
            p.displayClientMessage(Component.literal("You have no town's guards to order.").withStyle(ChatFormatting.GRAY), true);
            return 0;
        }
        if (!(p.getMainHandItem().getItem() instanceof BoneWhistleItem) && !(p.getOffhandItem().getItem() instanceof BoneWhistleItem)) return 0;
        List<CreatureEntity> near = guardsNear(p, t.get());
        int n = WhistleRules.reaches(order, near.size(), t.get().style() == TownStyle.MARTIAL);
        if (n == 0) {
            p.displayClientMessage(Component.literal("None of your guards can hear you (" + WhistleRules.RANGE + " blocks).").withStyle(ChatFormatting.GRAY), true);
            return 0;
        }
        BlockPos at = switch (order) {
            case MOVE, CHARGE -> lookedAt(p);
            default -> p.blockPosition();
        };
        long now = p.server.overworld().getGameTime();
        for (int i = 0; i < n; i++) {
            CreatureEntity c = near.get(i);
            if (order == Order.POSTS) commands.remove(c.getUUID());
            else commands.put(c.getUUID(), new Command(order, order == Order.HOLD ? c.blockPosition() : at, p.getUUID(), now));
            c.setTarget(null);
            c.getNavigation().stop();
        }
        String who = n == 1 ? near.get(0).getName().getString() : n + " guards";
        String what = switch (order) {
            case MOVE -> "move there";
            case FOLLOW -> "follow you";
            case CHARGE -> "charge";
            case HOLD -> "hold where they stand";
            case POSTS -> "back to their posts";
        };
        String capped = n < near.size() ? " (a war party is " + n + ")" : "";
        p.displayClientMessage(Component.literal(who + ": " + what + capped).withStyle(ChatFormatting.GOLD), true);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_FLUTE.get(), SoundSource.PLAYERS, 1f,
                switch (order) { case MOVE -> 1.0f; case FOLLOW -> 1.2f; case CHARGE -> 1.5f; case HOLD -> 0.7f; case POSTS -> 0.55f; });
        dev.primordia.neoforge.progress.Prompts.done(p, dev.primordia.core.journal.InstinctPrompts.Prompt.ORDERS);
        dev.primordia.neoforge.progress.Prompts.meet(p, "orders");
        return n;
    }

    /** The block the player looks at, up to the order's reach, or where they stand. */
    static BlockPos lookedAt(ServerPlayer p) {
        Vec3 eye = p.getEyePosition();
        Vec3 end = eye.add(p.getLookAngle().scale(WhistleRules.REACH));
        BlockHitResult hit = p.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos().above() : p.blockPosition();
    }

    /** Lapsed orders end: after 10 minutes, or once the giver has gone. */
    static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        commands.entrySet().removeIf(e -> {
            ServerPlayer p = server.getPlayerList().getPlayer(e.getValue().giver());
            return !WhistleRules.stands(e.getValue().issued(), now, p != null);
        });
    }

    public static void forTestsClear() {
        commands.clear();
    }
}
