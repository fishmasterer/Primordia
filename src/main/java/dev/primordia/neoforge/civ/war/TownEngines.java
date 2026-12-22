package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.war.EngineRules;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.tribe.RivalRaids;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Your own town's siege engines: the ones a rival city has, set on a Guard Post and worked by the guard on it, by the
 * same rules ({@link EngineRules}). They shoot at raiders and at the vehicles of a town besieging yours.
 */
public final class TownEngines {
    private TownEngines() {}

    public static final DeferredItem<Item> BALLISTA = item("ballista"), WALL_CATAPULT = item("wall_catapult"), FIRE_POTS = item("fire_pots");

    private static DeferredItem<Item> item(String id) {
        return GuardPosts.ITEMS.registerItem(id, p -> new Item(p) {
            @Override
            public void appendHoverText(net.minecraft.world.item.ItemStack stack, TooltipContext ctx, java.util.List<net.minecraft.network.chat.Component> lines,
                                        net.minecraft.world.item.TooltipFlag flag) {
                lines.add(net.minecraft.network.chat.Component.translatable("item.primordia." + id + ".tip").withStyle(net.minecraft.ChatFormatting.GRAY));
            }
        }, new Item.Properties().stacksTo(16));
    }

    /** Loads the class, so its items are registered with the Guard Post's. */
    static void register() {}

    /** guard → when the engine it works is loaded again. */
    private static final ServerScoped<Map<UUID, Long>> loaded = ServerScoped.of(HashMap::new); // memory-only: a reload of a few seconds

    /** Whether an engine works where its post stands: a ballista and pots need a wall or tower, a catapult doesn't. */
    static boolean placed(EngineRules.Kind kind, boolean high) {
        return high || kind == EngineRules.Kind.WALL_CATAPULT;
    }

    static boolean busy(CreatureEntity guard) {
        return guard.getServer() != null && WorldClock.now(guard.getServer()) < loaded.get().getOrDefault(guard.getUUID(), 0L);
    }

    /** Raiders on this town, and vehicles of a town besieging it now. */
    static Predicate<LivingEntity> foe(ServerLevel level, Town t) {
        var siege = PlayerSieges.active(level.getServer(), t.id());
        return e -> {
            if (!e.isAlive()) return false;
            if (e instanceof VehicleEntity v) return !v.knockedOut() && siege.isPresent() && siege.get().attacker().equals(v.town());
            return TownRaids.isRaider(e) || RivalRaids.isRaider(e);
        };
    }

    /** The guard on a post works the engine there, if there is one. Returns whether it took aim. */
    static boolean work(ServerLevel level, Town t, GuardPosts.Post post, CreatureEntity guard) {
        BlockPos pos = post.pos();
        BlockState state = level.getBlockState(pos);
        Optional<EngineRules.Kind> engine = state.getOptionalValue(GuardPostBlock.HUNG).flatMap(GuardPostBlock.Hung::engine);
        if (engine.isEmpty() || !placed(engine.get(), GuardPosts.high(level, pos, t.id())) || busy(guard) || !crewed(guard, pos)) return false;
        EngineRules.Kind kind = engine.get();
        Predicate<LivingEntity> foe = foe(level, t);
        Vec3 at = Vec3.atBottomCenterOf(pos);
        Optional<LivingEntity> target = EngineShots.target(level, at, kind.range, foe);
        if (target.isEmpty()) return false;
        Vec3 way = target.get().position().subtract(at).multiply(1, 0, 1);
        // Out past the parapet, toward the target.
        Vec3 from = at.add(0, CityEngines.MUZZLE_UP, 0).add(way.lengthSqr() < 1 || kind == EngineRules.Kind.WALL_CATAPULT ? Vec3.ZERO : way.normalize().scale(1.5));
        if (kind != EngineRules.Kind.WALL_CATAPULT && !EngineShots.clear(level, from, target.get())) return false;
        loaded.get().put(guard.getUUID(), WorldClock.now(level.getServer()) + kind.reload);
        EngineShots.aim(level, kind, guard, from, target.get(), foe, () -> crewed(guard, pos) && level.getBlockState(pos).equals(state), () -> {});
        return true;
    }

    private static boolean crewed(CreatureEntity guard, BlockPos pos) {
        return guard.isAlive() && !guard.isDowned() && Sieges.flat(guard.position(), Vec3.atBottomCenterOf(pos)) <= CityEngines.CREW_REACH;
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    public static boolean forTestsWork(ServerLevel level, Town t, BlockPos post, CreatureEntity guard) {
        return work(level, t, GuardPosts.post(level, post), guard);
    }
}
