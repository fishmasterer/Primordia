package dev.primordia.neoforge.moment;

import dev.primordia.core.moment.Place;
import dev.primordia.core.moment.Watch;
import dev.primordia.core.progress.CreatureGoals;
import dev.primordia.core.start.Habit;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.entity.Nests;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.WatchPayload;
import dev.primordia.neoforge.start.StartWorld;
import dev.primordia.neoforge.tidepool.TidePool;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The server's side of the day a player is still human (docs/start-valley.md, "The day it watches"): which spot the ship watches, what it
 * answers, what it saw them do most, their goals, and the ground its light keeps safe at night. The ship itself is drawn by each client from the
 * clock ({@link Watch}), and only for players who are still human.
 */
public final class Watching {
    private Watching() {}

    private static final int PERIOD = 10;
    /** Nearer the great bones than this, it answers. */
    private static final int BONES = 20;

    /** What it has answered: the makings of a Nest, a Nest in hand, a Nest that stands, and the bones. */
    private enum Done { MAKINGS, NEST, STANDS, BONES }

    private static final class Seen {
        WatchPayload told = WatchPayload.NONE;
        /** Done things, a bit each; -1 until first looked at, so that what was done before they came back isn't answered again. */
        int done = -1, answers;
        BlockPos nest;
        float turn;
    }

    private static final ServerScoped<Map<UUID, Seen>> SEEN = ServerScoped.perPlayer(HashMap::new); // memory-only: worked out again when they come back

    public static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && !Forms.isEvolved(p) && p.getStats().getValue(Stats.CUSTOM.get(Stats.LEAVE_GAME)) == 0
                    && p.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) == 0) {
                look(p);
                Net.send(p, seen(p).told.waking());
            }
        });
        bus.addListener((PlayerTickEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p && p.tickCount % PERIOD == 0) tick(p);
        });
        bus.addListener((MobSpawnEvent.PositionCheck e) -> {
            if (e.getSpawnType() == MobSpawnType.NATURAL && e.getEntity() instanceof Enemy && lit(e.getLevel().getLevel(), new Vec3(e.getX(), e.getY(), e.getZ()), Watch.SAFE))
                e.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
        });
        bus.addListener((LivingChangeTargetEvent e) -> {
            if (e.getEntity() instanceof Enemy && e.getNewAboutToBeSetTarget() instanceof ServerPlayer p && inLight(p)) e.setCanceled(true);
        });
    }

    private static Seen seen(ServerPlayer p) { return SEEN.get().computeIfAbsent(p.getUUID(), u -> new Seen()); }

    /** Whether the ship watches this player: still human, in the overworld, and not being taken. */
    private static boolean watched(ServerPlayer p) {
        return !Forms.isEvolved(p) && !p.isSpectator() && p.isAlive() && p.serverLevel().dimension() == Level.OVERWORLD;
    }

    /** Public for game tests. */
    public static void tick(ServerPlayer p) {
        if (!watched(p)) {
            Seen s = SEEN.get().get(p.getUUID());
            if (s != null && s.told.there() && Net.send(p, WatchPayload.NONE)) s.told = WatchPayload.NONE;
            return;
        }
        Seen s = seen(p);
        WatchPayload before = s.told;
        look(p);
        if (!s.told.equals(before)) Net.send(p, s.told);
        spot(p).ifPresent(at -> under(p, at));
    }

    /** Works out the spot, and what there is to answer. Nothing is sent from here. */
    private static void look(ServerPlayer p) {
        Seen s = seen(p);
        ServerLevel level = p.serverLevel();
        BlockPos nest = nest(p);
        var valley = StartWorld.valley(level);
        int done = done(p, nest, valley.map(f -> new BlockPos(f.site().x(), f.site().y(), f.site().z())));
        if (s.done >= 0 && (done & ~s.done) != 0) s.answers++;
        s.done = Math.max(0, s.done) | done;
        if (nest != null && Openings.openSky(level, nest)) {
            if (!nest.equals(s.nest)) {
                s.nest = nest;
                s.turn = TidePool.findPool(level, nest).map(w -> turn(nest, w.getX(), w.getZ())).orElse(0f);
            }
            s.told = new WatchPayload(true, nest, s.turn, valley.map(f -> f.yaw()).orElse((float) Math.toDegrees(-s.turn) + 180), s.answers, false);
        } else if (valley.isPresent()) {
            var f = valley.get();
            BlockPos at = new BlockPos(f.nest().x(), f.nest().y(), f.nest().z());
            s.told = new WatchPayload(true, at, turn(at, f.water().x(), f.water().z()), f.yaw(), s.answers, false);
        } else s.told = WatchPayload.NONE;
    }

    private static float turn(BlockPos from, int x, int z) {
        return (float) new Place(from.getX(), 0, from.getZ(), x, 0, z, 0).turn();
    }

    /** The player's own Nest here, or null. */
    private static BlockPos nest(ServerPlayer p) {
        var home = p.getData(Primordia.HOME);
        if (home.isEmpty() || home.getFirst().dimension() != p.serverLevel().dimension()) return null;
        BlockPos at = home.getFirst().pos();
        if (!p.serverLevel().isLoaded(at)) return at; // it stood there when they went off
        return p.serverLevel().getBlockEntity(at) instanceof NestBlockEntity n && n.isOwner(p) ? at : null;
    }

    private static int done(ServerPlayer p, BlockPos nest, Optional<BlockPos> bones) {
        int out = 0;
        if (count(p, Items.STICK) >= NEEDS && seeds(p) >= NEEDS) out |= 1 << Done.MAKINGS.ordinal();
        if (held(p) > 0) out |= 1 << Done.NEST.ordinal();
        if (nest != null) out |= 1 << Done.STANDS.ordinal();
        if (bones.isPresent() && p.blockPosition().closerThan(bones.get(), BONES)) out |= 1 << Done.BONES.ordinal();
        return out;
    }

    /** The spot the ship watches this player over, if it does. */
    public static Optional<BlockPos> spot(ServerPlayer p) {
        Seen s = SEEN.get().get(p.getUUID());
        return s == null || !s.told.there() || !watched(p) ? Optional.empty() : Optional.of(s.told.spot());
    }

    // ---- its light ----------------------------------------------------------------------------------------------------

    /** Whether the ship hangs low over the Nest here with its light on, for this player. */
    static boolean over(ServerPlayer p, BlockPos nest) { return Watch.lights(p.serverLevel().getDayTime()) && spot(p).filter(nest::equals).isPresent(); }

    /** Whether the ship's light is on within {@code range} of here, for anyone. */
    public static boolean lit(ServerLevel level, Vec3 at, double range) {
        if (SEEN.get().isEmpty() || level.dimension() != Level.OVERWORLD || !Watch.lights(level.getDayTime())) return false;
        for (ServerPlayer p : level.players()) if (spot(p).filter(s -> s.getCenter().distanceToSqr(at) <= range * range).isPresent()) return true;
        return false;
    }

    /** Whether this player stands in the ship's light, where nothing hunts them. */
    public static boolean inLight(ServerPlayer p) {
        return Watch.lights(p.serverLevel().getDayTime()) && spot(p).filter(s -> s.getBottomCenter().distanceToSqr(p.position()) <= Watch.LIGHT * Watch.LIGHT).isPresent();
    }

    /** As it comes down, animals stop and look up. In its light, whatever was after the player lets go. */
    private static void under(ServerPlayer p, BlockPos at) {
        ServerLevel level = p.serverLevel();
        long hour = level.getDayTime() % Watch.DAY;
        if (hour > Watch.DOWN + 500 && hour < Watch.BEAM + 160 && level.getDayTime() > Watch.DAY && p.blockPosition().closerThan(at, 96) && !p.serverLevel().isRaining()) {
            double up = at.getY() + Watch.stand(level.getDayTime()).up();
            for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(at).inflate(48, 24, 48), m -> m instanceof CreatureEntity || m instanceof Animal)) {
                if (m.getTarget() != null || m instanceof OwnableEntity o && o.getOwnerUUID() != null) continue;
                m.getNavigation().stop();
                m.getLookControl().setLookAt(at.getX() + 0.5, up, at.getZ() + 0.5, 12, 60);
            }
        }
        if (inLight(p)) for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(24), m -> m instanceof Enemy && m.getTarget() == p)) m.setTarget(null);
    }

    // ---- what it saw --------------------------------------------------------------------------------------------------

    /** What this player did most while they were human, from the game's own counts. */
    public static Optional<Habit> habit(ServerPlayer p) {
        var stats = p.getStats();
        int plants = 0, earth = 0;
        for (Block b : BuiltInRegistries.BLOCK) {
            if (!Stats.BLOCK_MINED.contains(b)) continue; // never counted for anybody
            int n = stats.getValue(Stats.BLOCK_MINED.get(b));
            if (n <= 0) continue;
            BlockState st = b.defaultBlockState();
            if (st.is(BlockTags.MINEABLE_WITH_PICKAXE) || st.is(BlockTags.MINEABLE_WITH_SHOVEL)) earth += n;
            else if (st.is(BlockTags.LOGS) || st.is(BlockTags.LEAVES) || st.is(BlockTags.FLOWERS) || st.is(BlockTags.CROPS) || st.is(BlockTags.SWORD_EFFICIENT) || st.is(BlockTags.REPLACEABLE)) plants += n;
        }
        double swum = 0, walked = 0;
        for (var s : List.of(Stats.SWIM_ONE_CM, Stats.WALK_ON_WATER_ONE_CM, Stats.WALK_UNDER_WATER_ONE_CM)) swum += stats.getValue(Stats.CUSTOM.get(s)) / 100.0;
        for (var s : List.of(Stats.WALK_ONE_CM, Stats.SPRINT_ONE_CM)) walked += stats.getValue(Stats.CUSTOM.get(s)) / 100.0;
        return Habit.most(Habit.points(stats.getValue(Stats.CUSTOM.get(Stats.MOB_KILLS)), plants, earth, swum, walked));
    }

    /** What it saw, said once they have their new body and can read it. */
    public static void tell(ServerPlayer p) {
        habit(p).ifPresent(h -> Notify.news(p, Notify.Tone.NOTE, "watch.habit." + h.id()));
    }

    // ---- the goals of the day -------------------------------------------------------------------------------------------

    /** Sticks and seeds a Nest takes, each. */
    private static final int NEEDS = 2;
    /** Within this many blocks of the spot, a Nest in hand is to be put down and not carried. */
    private static final int NEAR = 14;

    private static int count(ServerPlayer p, net.minecraft.world.item.Item item) { return p.getInventory().countItem(item); }

    private static int seeds(ServerPlayer p) {
        int n = 0;
        for (ItemStack s : p.getInventory().items) if (s.is(Tags.Items.SEEDS)) n += s.getCount();
        return n;
    }

    private static int held(ServerPlayer p) { return count(p, Primordia.NEST_ITEM.get()); }

    /** The line that stays: the point of the day, and after dark the way to the light. */
    public static CreatureGoals.Goal day(ServerPlayer p) {
        boolean dark = spot(p).isPresent() && Watch.lights(p.serverLevel().getDayTime());
        return line(Nests.hasHome(p) ? "stands" : dark && !inLight(p) ? "dark" : dark ? "light" : "day", 0, 0);
    }

    /** What to do next, then what comes after it. */
    public static List<CreatureGoals.Goal> steps(ServerPlayer p) {
        if (Nests.hasHome(p)) return List.of(line("use", 0, 0));
        if (held(p) > 0) return List.of(line(spot(p).filter(s -> !s.closerThan(p.blockPosition(), NEAR)).isPresent() ? "carry" : "place", 0, 0));
        List<CreatureGoals.Goal> out = new ArrayList<>();
        int sticks = count(p, Items.STICK), seeds = seeds(p);
        if (sticks < NEEDS) out.add(line("sticks", sticks, NEEDS));
        if (seeds < NEEDS) out.add(line("seeds", seeds, NEEDS));
        out.add(line("craft", 0, 0));
        return out;
    }

    private static CreatureGoals.Goal line(String key, int have, int need) { return new CreatureGoals.Goal(Notify.text("watch.goal." + key).getString(), have, need); }
}
