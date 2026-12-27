package dev.primordia.neoforge.civ.war;

import dev.primordia.neoforge.util.Notify;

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

    static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Command>> commands = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: guards' standing orders, they go back to their posts after a restart

    public static void register() {
        WorldClock.every(20, WhistleOrders::tick);
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> commands.get().clear());
    }

    public static Optional<Command> of(CreatureEntity c) {
        return Optional.ofNullable(commands.get().get(c.getUUID()));
    }

    /** Where a guard is anchored now: the order's spot, its giver for Follow, else its post. */
    public static Optional<BlockPos> anchor(CreatureEntity c) {
        Command cmd = commands.get().get(c.getUUID());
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
        return Optional.ofNullable(commands.get().get(c.getUUID())).map(cmd -> cmd.order().leash);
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
        for (CreatureEntity c : Muster.standing(t.id()).keySet()) if (c.level() == level && !c.isDowned() && c.distanceTo(p) <= WhistleRules.RANGE) out.add(c);
        out.sort(Comparator.comparingDouble(c -> c.distanceToSqr(p)));
        return out;
    }

    /** Gives an order to all the guards in reach. Returns how many heard it. */
    public static int give(ServerPlayer p, Order order) {
        return give(p, order, Optional.empty());
    }

    /** Gives an order to a town's troops of one group and their leaders, or to every guard. Returns how many heard it. */
    public static int give(ServerPlayer p, Order order, Optional<dev.primordia.core.civ.war.Troop.Group> troops) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.whistle_orders.have_no_town_guards");
            return 0;
        }
        if (!(p.getMainHandItem().getItem() instanceof BoneWhistleItem) && !(p.getOffhandItem().getItem() instanceof BoneWhistleItem)) return 0;
        // Away from home the orders that make sense there are for the army that marches with you.
        Optional<dev.primordia.core.civ.war.Party.State> march = switch (order) {
            case FOLLOW -> Optional.of(dev.primordia.core.civ.war.Party.State.MARCH);
            case HOLD -> Optional.of(dev.primordia.core.civ.war.Party.State.CAMP);
            case POSTS -> Optional.of(dev.primordia.core.civ.war.Party.State.HOME);
            default -> Optional.empty();
        };
        if (march.isPresent() && !home(p, t.get(), p.blockPosition())) {
            int all = Armies.of(p).map(a -> Armies.number(p.server, a)).orElse(0);
            if (Armies.order(p, march.get())) {
                p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_FLUTE.get(), SoundSource.PLAYERS, 1f, 1.1f);
                return all;
            }
        }
        List<CreatureEntity> near = guardsNear(p, t.get());
        if (troops.isPresent()) {
            Map<CreatureEntity, dev.primordia.core.civ.war.Squad> standing = Muster.standing(t.get().id());
            near.removeIf(c -> Optional.ofNullable(standing.get(c)).flatMap(dev.primordia.core.civ.war.Squad::troop).filter(x -> x.role().group() == troops.get()).isEmpty());
        }
        // At home all of them obey; past the town's land only a war party goes, whatever it is made of.
        int n = troops.isPresent() && home(p, t.get(), order == Order.MOVE || order == Order.CHARGE ? lookedAt(p) : p.blockPosition()) ? near.size()
                : WhistleRules.reaches(order, near.size(), t.get().style() == TownStyle.MARTIAL);
        if (n == 0) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.whistle_orders.none_guards_can_hear", WhistleRules.RANGE);
            return 0;
        }
        BlockPos at = switch (order) {
            case MOVE, CHARGE -> lookedAt(p);
            default -> p.blockPosition();
        };
        if (order == Order.CLOSE_UP || order == Order.SPREAD_OUT) at = middle(near.subList(0, n));
        long now = p.server.overworld().getGameTime();
        for (int i = 0; i < n; i++) {
            CreatureEntity c = near.get(i);
            int[] off = order == Order.SPREAD_OUT ? WhistleRules.spread(i) : new int[2];
            if (order == Order.POSTS) commands.get().remove(c.getUUID());
            else commands.get().put(c.getUUID(), new Command(order, order == Order.HOLD ? c.blockPosition() : at.offset(off[0], 0, off[1]), p.getUUID(), now));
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
            case CLOSE_UP -> "close up";
            case SPREAD_OUT -> "spread out";
        };
        String capped = n < near.size() ? " (a war party is " + n + ")" : "";
        Notify.bar(p, Notify.Tone.NEWS, "civ.whistle_orders.order_taken", who, what, capped);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_FLUTE.get(), SoundSource.PLAYERS, 1f,
                switch (order) { case MOVE -> 1.0f; case FOLLOW -> 1.2f; case CHARGE -> 1.5f; case HOLD -> 0.7f; case POSTS -> 0.55f; case CLOSE_UP -> 0.8f; case SPREAD_OUT -> 0.9f; });
        dev.primordia.neoforge.progress.Prompts.done(p, dev.primordia.core.journal.InstinctPrompts.Prompt.ORDERS);
        dev.primordia.neoforge.progress.Prompts.meet(p, "orders");
        return n;
    }

    /** Whether a spot is on the town's own land. */
    private static boolean home(ServerPlayer p, Town t, BlockPos at) {
        return dev.primordia.neoforge.claim.Claims.ownerAt(p.server, p.level().dimension(), at)
                .filter(new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, t.id())::equals).isPresent();
    }

    private static BlockPos middle(List<CreatureEntity> guards) {
        Vec3 sum = Vec3.ZERO;
        for (CreatureEntity c : guards) sum = sum.add(c.position());
        return guards.isEmpty() ? BlockPos.ZERO : BlockPos.containing(sum.scale(1.0 / guards.size()));
    }

    /** The block the player looks at, up to the order's reach, or where they stand. */
    public static BlockPos lookedAt(ServerPlayer p) {
        Vec3 eye = p.getEyePosition();
        Vec3 end = eye.add(p.getLookAngle().scale(WhistleRules.REACH));
        BlockHitResult hit = p.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos().above() : p.blockPosition();
    }

    /** A guard whose whole crew got another order lets go of its own. */
    public static void release(UUID guard) {
        commands.get().remove(guard);
    }

    /** Lapsed orders end: after 10 minutes, or once the giver has gone. */
    static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        commands.get().entrySet().removeIf(e -> {
            ServerPlayer p = server.getPlayerList().getPlayer(e.getValue().giver());
            return !WhistleRules.stands(e.getValue().issued(), now, p != null);
        });
        // A squad that followed its player off the town's land goes on as a war party; the rest turn back.
        Map<UUID, List<UUID>> following = new HashMap<>();
        commands.get().forEach((guard, c) -> { if (c.order() == Order.FOLLOW) following.computeIfAbsent(c.giver(), k -> new ArrayList<>()).add(guard); });
        following.forEach((giver, guards) -> {
            ServerPlayer p = server.getPlayerList().getPlayer(giver);
            Optional<Town> t = p == null ? Optional.empty() : RivalCities.townOf(server, giver);
            if (t.isEmpty()) return;
            int most = WhistleRules.reaches(Order.FOLLOW, guards.size(), t.get().style() == TownStyle.MARTIAL);
            if (most == guards.size() || home(p, t.get(), p.blockPosition())) return;
            guards.sort(Comparator.naturalOrder());
            for (UUID g : guards.subList(most, guards.size())) commands.get().remove(g);
            Notify.bar(p, Notify.Tone.NOTE, "civ.garrison.war_party", most);
        });
    }

    public static void forTestsClear() {
        commands.get().clear();
    }
}
