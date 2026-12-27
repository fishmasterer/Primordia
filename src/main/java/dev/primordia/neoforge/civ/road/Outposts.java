package dev.primordia.neoforge.civ.road;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStreets;
import dev.primordia.core.civ.road.WaystationRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Spire;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.KeeperMarket;
import dev.primordia.neoforge.civ.travel.SignalPosts;
import dev.primordia.neoforge.civ.travel.Waystations;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What a Waystation grows into (roads design, step 6), in ordinary blocks beside the post. A rest stop: a lean-to with
 * a bed you can sleep in, a campfire, a well and a hitching rail; caravans rest there at midday. An outpost: a
 * palisade, a small watchtower, a stall selling the route's city's speciality and a Signal Post linked to the town's,
 * with two guards who come to an ambush within 64 blocks.
 */
public final class Outposts {
    private Outposts() {}

    static final String GUARD_TAG = "PrimordiaOutpostGuard";
    /** Where the stall's barrel stands, from the post. */
    static final BlockPos STALL = new BlockPos(-4, 0, -4), SIGNAL = new BlockPos(-2, 0, -2);

    static void register() {
        NeoForge.EVENT_BUS.addListener(Outposts::stallUsed);
    }

    /** The land id an outpost's Signal Post is filed under. */
    public static UUID land(Spire.Stone s) {
        return UUID.nameUUIDFromBytes(("outpost " + s.dim() + " " + s.pos().asLong()).getBytes(StandardCharsets.UTF_8));
    }

    public static boolean isOutpostLand(MinecraftServer server, UUID land) {
        for (Spire.Stone s : Waystations.Data.get(server).posts().keySet()) if (land(s).equals(land)) return true;
        return false;
    }

    public static void removed(MinecraftServer server, Spire.Stone s) {
        SignalPosts.Data.get(server).remove(land(s));
    }

    // ---- building -----------------------------------------------------------------------------------------------

    /** Builds each post's grown stage once its land is loaded. */
    static void pass(MinecraftServer server) {
        if (!Roads.enabled()) return;
        Waystations.Data d = Waystations.Data.get(server);
        for (var e : Map.copyOf(d.posts()).entrySet()) {
            Spire.Stone s = e.getKey();
            int stage = d.stage(s).ordinal();
            if (d.built(s) >= stage) continue;
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.dim())));
            if (level == null || !level.isLoaded(s.pos())) continue;
            for (int st = d.built(s) + 1; st <= stage; st++) build(level, s, WaystationRules.Stage.of(st));
            d.markBuilt(s, stage);
        }
    }

    /** Columns of any road (and its rails) near a post: nothing is built on them, so the road stays open. */
    private static java.util.Set<Long> keepClear = java.util.Set.of();
    /** Nor on land someone other than the post's town has claimed. */
    private static java.util.function.Predicate<BlockPos> may = at -> true;

    public static void build(ServerLevel level, Spire.Stone s, WaystationRules.Stage stage) {
        BlockPos p = s.pos();
        java.util.Set<Long> clear = new java.util.HashSet<>();
        for (Roads.Road r : Roads.Data.get(level.getServer()).all()) {
            var cols = r.columns();
            for (int i = 0; i < cols.size(); i++) {
                var c = cols.get(i);
                if (Math.abs(c.x() - p.getX()) > 10 || Math.abs(c.z() - p.getZ()) > 10) continue;
                for (int sd = -RoadLayer.STAKE_SIDE; sd <= RoadLayer.STAKE_SIDE; sd++) clear.add(dev.primordia.core.civ.road.RouteLine.side(cols, i, sd).key());
            }
        }
        keepClear = clear;
        UUID town = Waystations.Data.get(level.getServer()).posts().get(s);
        may = at -> dev.primordia.neoforge.claim.Claims.ownerAt(level.getServer(), level.dimension(), at).map(o -> o.id().equals(town)).orElse(true);
        try {
            buildStage(level, s, p, stage);
        } finally {
            keepClear = java.util.Set.of();
            may = at -> true;
        }
    }

    static void buildStage(ServerLevel level, Spire.Stone s, BlockPos p, WaystationRules.Stage stage) {
        if (stage == WaystationRules.Stage.REST_STOP) {
            // Lean-to with a bed under it.
            for (int x : new int[]{3, 5}) for (int z : new int[]{-1, 1}) for (int y = 0; y <= 1; y++) put(level, p.offset(x, y, z), Blocks.SPRUCE_FENCE.defaultBlockState());
            for (int x = 3; x <= 5; x++) for (int z = -1; z <= 1; z++) put(level, p.offset(x, 2, z), Blocks.SPRUCE_SLAB.defaultBlockState());
            BlockState foot = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH).setValue(BedBlock.PART, BedPart.FOOT);
            if (free(level, p.offset(4, 0, -1)) && free(level, p.offset(4, 0, 0))) {
                put(level, p.offset(4, 0, -1), foot);
                put(level, p.offset(4, 0, 0), foot.setValue(BedBlock.PART, BedPart.HEAD));
            }
            put(level, p.offset(2, 0, 3), Blocks.CAMPFIRE.defaultBlockState());
            // A well: a ring of cobblestone round a block of water.
            for (int x = -3; x <= -1; x++) for (int z = 2; z <= 4; z++)
                if (x != -2 || z != 3) put(level, p.offset(x, 0, z), Blocks.COBBLESTONE.defaultBlockState());
            BlockPos water = p.offset(-2, 0, 3);
            boolean ringed = level.getBlockState(water.below()).isSolid();
            for (Direction side : Direction.Plane.HORIZONTAL) ringed &= level.getBlockState(water.relative(side)).isSolid();
            if (ringed) put(level, water, Blocks.WATER.defaultBlockState()); // a gap in the ring (the road, a neighbour's land): a dry well
            put(level, p.offset(-3, 1, 2), Blocks.OAK_FENCE.defaultBlockState());
            put(level, p.offset(-1, 1, 4), Blocks.OAK_FENCE.defaultBlockState());
            // A hitching rail.
            for (int x = 1; x <= 3; x++) put(level, p.offset(x, 0, -3), Blocks.OAK_FENCE.defaultBlockState());
        } else if (stage == WaystationRules.Stage.OUTPOST) {
            // A palisade with a gap on each side for the road.
            for (int i = -7; i <= 7; i++) {
                if (Math.abs(i) <= 1) continue;
                for (int y = 0; y <= 1; y++) {
                    put(level, p.offset(i, y, -7), Blocks.SPRUCE_LOG.defaultBlockState());
                    put(level, p.offset(i, y, 7), Blocks.SPRUCE_LOG.defaultBlockState());
                    put(level, p.offset(-7, y, i), Blocks.SPRUCE_LOG.defaultBlockState());
                    put(level, p.offset(7, y, i), Blocks.SPRUCE_LOG.defaultBlockState());
                }
            }
            // A watchtower in the south-east corner.
            for (int x : new int[]{4, 6}) for (int z : new int[]{4, 6}) for (int y = 0; y <= 3; y++) put(level, p.offset(x, y, z), Blocks.SPRUCE_LOG.defaultBlockState());
            for (int x = 4; x <= 6; x++) for (int z = 4; z <= 6; z++) put(level, p.offset(x, 4, z), Blocks.SPRUCE_PLANKS.defaultBlockState());
            for (int x = 4; x <= 6; x++) for (int z = 4; z <= 6; z++)
                if (x != 5 || z != 5) put(level, p.offset(x, 5, z), Blocks.SPRUCE_FENCE.defaultBlockState());
            for (int y = 0; y <= 4; y++) put(level, p.offset(5, y, 3), Blocks.LADDER.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.LadderBlock.FACING, Direction.NORTH));
            // The stall: a barrel under an awning.
            put(level, p.offset(STALL), Blocks.BARREL.defaultBlockState());
            for (int x = -5; x <= -3; x++) put(level, p.offset(x, 2, -4), Blocks.RED_WOOL.defaultBlockState());
            put(level, p.offset(-5, 0, -4), Blocks.SPRUCE_FENCE.defaultBlockState());
            put(level, p.offset(-5, 1, -4), Blocks.SPRUCE_FENCE.defaultBlockState());
            put(level, p.offset(-3, 0, -4), Blocks.SPRUCE_FENCE.defaultBlockState());
            put(level, p.offset(-3, 1, -4), Blocks.SPRUCE_FENCE.defaultBlockState());
            // A Signal Post linked to the town's.
            BlockPos sig = p.offset(SIGNAL);
            if (free(level, sig)) {
                put(level, sig, SignalPosts.SIGNAL_POST.get().defaultBlockState());
                SignalPosts.Data.get(level.getServer()).putPost(new SignalPosts.Post(land(s), false, s.dim(), sig));
            }
        }
    }

    static boolean free(ServerLevel level, BlockPos at) {
        BlockState s = level.getBlockState(at);
        return s.isAir() || s.canBeReplaced() && s.getFluidState().isEmpty();
    }

    /** Places a block on air, plants or natural ground (the well and posts sit in it); never over a player's build. */
    static void put(ServerLevel level, BlockPos at, BlockState state) {
        if (keepClear.contains(new dev.primordia.core.civ.road.RouteLine.Point(at.getX(), at.getZ()).key())) return;
        if (!may.test(at)) return;
        BlockState s = level.getBlockState(at);
        String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
        if (free(level, at) || RoadLayer.wild(id)) {
            level.setBlock(at, state, 3);
            CrewWork.mark(level, at, true);
        }
    }

    // ---- the stall ----------------------------------------------------------------------------------------------

    /** Using an outpost's stall buys a lot of its route city's speciality, as at that city's market keeper. */
    static void stallUsed(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || e.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND) return;
        Waystations.Data d = Waystations.Data.get(p.server);
        String dim = p.level().dimension().location().toString();
        for (var entry : d.posts().entrySet()) {
            Spire.Stone s = entry.getKey();
            if (!s.dim().equals(dim) || d.stage(s) != WaystationRules.Stage.OUTPOST || !s.pos().offset(STALL).equals(e.getPos())
                    || !e.getLevel().getBlockState(e.getPos()).is(Blocks.BARREL)) continue;
            e.setCanceled(true);
            Optional<Town> t = TownSavedData.get(p.server).get(entry.getValue());
            Optional<Town> mine = dev.primordia.neoforge.civ.rival.RivalCities.townOf(p.server, p.getUUID());
            if (t.isEmpty() || mine.isEmpty() || !mine.get().id().equals(t.get().id())) {
                Notify.bar(p, Notify.Tone.NOTE, "civ.waystations.stall_not_yours");
                return;
            }
            var city = Waystations.routeCity(p.server, t.get(), s);
            if (city.isEmpty()) {
                Notify.bar(p, Notify.Tone.NOTE, "civ.waystations.stall_no_route");
                return;
            }
            KeeperMarket.buy(p, city.get(), t.get());
            return;
        }
    }

    // ---- guards -------------------------------------------------------------------------------------------------

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, List<CreatureEntity>>> guards = dev.primordia.neoforge.util.ServerScoped.of(HashMap::new); // memory-only: guards out at an ambush, gone when it ends

    /** Robbers sprang an ambush at {@code spot}: each outpost of the town within reach sends its two guards. */
    public static void ambush(ServerLevel level, Town town, BlockPos spot) {
        Optional<Genome> body = TribeSavedData.get(level.getServer()).get(town.id()).map(t -> t.copy().body());
        if (body.isEmpty()) return;
        List<CreatureEntity> out = guards.get().computeIfAbsent(town.id(), k -> new ArrayList<>());
        for (Spire.Stone s : Waystations.outposts(level.getServer(), town.id())) {
            if (!s.dim().equals(level.dimension().location().toString())) continue;
            if (Math.hypot(s.pos().getX() - spot.getX(), s.pos().getZ() - spot.getZ()) > WaystationRules.GUARD_REACH || !level.isLoaded(s.pos())) continue;
            for (int i = 0; i < WaystationRules.GUARDS; i++) {
                CreatureEntity g = Primordia.CREATURE.get().create(level);
                if (g == null) continue;
                g.setGenome(body.get());
                g.setGroupOwner(Owner.settlement(town.id()));
                g.moveTo(s.pos().getX() + 0.5 + i, s.pos().getY(), s.pos().getZ() + 1.5, 0, 0);
                g.addTag(GUARD_TAG);
                g.addTag(GUARD_TAG + ":" + town.id());
                g.setCustomName(Component.translatable("primordia.ui.road.guard_name"));
                if (!level.addFreshEntity(g)) continue;
                g.addTag(dev.primordia.neoforge.nest.Raids.RAIDER_TAG); // keeps plant-eaters from fleeing people
                out.add(g);
            }
        }
    }

    /** Each guard goes for the nearest robber still standing. */
    public static void step(UUID town, List<? extends LivingEntity> robbers) {
        List<CreatureEntity> gs = guards.get().get(town);
        if (gs == null) return;
        for (CreatureEntity g : gs) {
            if (!g.isAlive() || g.getTarget() != null && g.getTarget().isAlive()) continue;
            LivingEntity best = null;
            for (LivingEntity r : robbers) if (r.isAlive() && (best == null || r.distanceToSqr(g) < best.distanceToSqr(g))) best = r;
            g.setTarget(best);
            if (best != null) g.getNavigation().moveTo(best, 1.1);
        }
    }

    /** The ambush is over: the guards go back to their posts. */
    public static void dismiss(UUID town) {
        List<CreatureEntity> gs = guards.get().remove(town);
        if (gs != null) for (CreatureEntity g : gs) if (!g.isRemoved()) g.discard();
    }

    public static boolean isGuard(Entity e) {
        return e.getTags().contains(GUARD_TAG);
    }

    public static boolean isGuardOf(Entity e, UUID town) {
        return e.getTags().contains(GUARD_TAG + ":" + town);
    }

    public static void forTestsPass(MinecraftServer server) {
        pass(server);
    }

    public static List<CreatureEntity> forTestsGuards(UUID town) {
        return guards.get().getOrDefault(town, List.of());
    }
}
